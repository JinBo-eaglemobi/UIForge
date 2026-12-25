package com.uiforge.service.game

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsParameters
import com.sun.net.httpserver.HttpsServer
import com.uiforge.service.cert.LocalSslCertManager
import com.uiforge.service.mcp.PreviewRuntimeRegistry
import com.uiforge.utils.AppLogger
import java.io.File
import java.io.IOException
import java.net.BindException
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLEngine

/**
 * 内置 Web 预览服务单例。
 * 基于 JDK 自带的 [HttpServer] 实现零外部依赖的轻量 HTTP 静态资源服务，
 * 专职为游戏工程 Web 预览、CEF 离屏/窗体加载提供安全的局部回环跨域访问与动态目录挂载支持。
 */
object LocalPreviewServer {

    private const val TAG = "LocalPreviewServer"

    /** 实例生命周期互斥锁 */
    private val lock = Any()

    /** 底层 HTTP 服务器实例 */
    private var server: HttpServer? = null

    /** 动态绑定的 HTTP 回环端口 */
    private var port: Int = 0

    /** 底层 HTTPS 服务器实例 */
    private var httpsServer: HttpsServer? = null

    /** 动态绑定的 HTTPS 回环端口 */
    private var httpsPort: Int = 0

    /** 偏好指定的 HTTP 回环端口（0 表示由系统分配随机端口） */
    private var preferredHttpPort: Int = 0

    /** 偏好指定的 HTTPS 回环端口（0 表示由系统分配随机端口） */
    private var preferredHttpsPort: Int = 0

    /** HTTP 端口是否因被占用而回退至随机端口 */
    private var httpPortFallback: Boolean = false

    /** HTTPS 端口是否因被占用而回退至随机端口 */
    private var httpsPortFallback: Boolean = false

    /** 守护工作线程池 */
    private var executor: ExecutorService? = null

    /** JVM 退出钩子是否已注册 */
    private var shutdownHookRegistered: Boolean = false

    /** 线程命名递增计数器 */
    private val threadCounter = AtomicInteger(1)

    /** 多工程根目录挂载映射表：Key 为 SHA-256(canonicalRoot) 前 12 位，Value 为规范化根目录 */
    private val mountedRoots = ConcurrentHashMap<String, File>()

    /**
     * 规范化端口号，仅允许非特权范围 [1024..65535]，非法或 0 均返回 0（随机分配）。
     */
    private fun normalizePreferredPort(raw: Int): Int = if (raw in 1024..65535) raw else 0

    /**
     * 确保服务已启动并挂载目标运行根目录，返回指定的 HTML 预览入口文件的本地 URL。
     *
     * @param htmlFile HTML 预览入口文件
     * @param rootDir 运行与资源根目录（htmlFile 必须在其内部）
     * @param useHttps 是否启用 HTTPS 双模预览（若证书未就绪则自动安全回退至 HTTP）
     * @param preferredHttpPort 偏好 HTTP 端口（0 表示随机端口）
     * @param preferredHttpsPort 偏好 HTTPS 端口（0 表示随机端口）
     * @return 完整预览 URL
     * @throws IllegalArgumentException 当 htmlFile 不在 rootDir 目录内时抛出
     */
    fun ensureStartedAndGetUrl(
        htmlFile: File,
        rootDir: File,
        useHttps: Boolean = false,
        preferredHttpPort: Int = 0,
        preferredHttpsPort: Int = 0
    ): String {
        val canonicalRoot = rootDir.canonicalFile
        val canonicalHtml = htmlFile.canonicalFile

        if (!canonicalHtml.toPath().startsWith(canonicalRoot.toPath())) {
            throw IllegalArgumentException("预览入口文件不在运行根目录内: $canonicalHtml")
        }

        val (currentHttpPort, currentHttpsPort) = synchronized(lock) {
            ensureStartedLocked(preferredHttpPort)
            val activeHttpsPort = if (useHttps) ensureHttpsStartedLocked(preferredHttpsPort) else 0
            PreviewRuntimeRegistry.updateServerState(
                httpPort = port,
                httpsPort = httpsPort,
                preferredHttpPort = this.preferredHttpPort,
                preferredHttpsPort = this.preferredHttpsPort,
                httpPortFallback = httpPortFallback,
                httpsPortFallback = httpsPortFallback
            )
            port to activeHttpsPort
        }

        val rootKey = sha256Hex(canonicalRoot.absolutePath).take(12)
        mountedRoots[rootKey] = canonicalRoot

        val relPath = canonicalRoot.toPath().relativize(canonicalHtml.toPath()).toString().replace('\\', '/')
        val encodedRelPath = relPath.split('/')
            .filter { it.isNotEmpty() }
            .joinToString("/") { seg ->
                URLEncoder.encode(seg, Charsets.UTF_8.name()).replace("+", "%20")
            }

        val resultUrl = if (useHttps && currentHttpsPort > 0) {
            "https://127.0.0.1:$currentHttpsPort/preview/$rootKey/$encodedRelPath"
        } else {
            if (useHttps) {
                AppLogger.w(TAG, "HTTPS 证书未就绪或加载失败，安全回退至 HTTP 预览")
            }
            "http://127.0.0.1:$currentHttpPort/preview/$rootKey/$encodedRelPath"
        }

        PreviewRuntimeRegistry.recordMountedPreview(
            gameRootDirPath = canonicalRoot.absolutePath,
            rootKey = rootKey,
            rawUrl = relPath,
            fullPreviewUrl = resultUrl,
            useHttps = useHttps && currentHttpsPort > 0
        )

        return resultUrl
    }

    /**
     * 锁保护下确保 HTTP 服务器已启动并注册 ShutdownHook。
     */
    private fun ensureStartedLocked(targetPort: Int = 0) {
        val normalizedTarget = normalizePreferredPort(targetPort)

        if (server != null && normalizedTarget > 0 && port != normalizedTarget && !(preferredHttpPort == normalizedTarget && httpPortFallback)) {
            AppLogger.i(TAG, "检测到偏好 HTTP 端口变更 ($port -> $normalizedTarget)，正在重启 HTTP 预览服务...")
            try {
                server?.stop(0)
            } catch (e: Throwable) {
                AppLogger.w(TAG, "停止旧 HTTP 服务器异常: ${e.message}")
            }
            server = null
            port = 0
        }

        if (server != null) return

        val pool = executor ?: run {
            val threadFactory = ThreadFactory { runnable ->
                Thread(runnable, "uiforge-preview-server-${threadCounter.getAndIncrement()}").apply {
                    isDaemon = true
                }
            }
            Executors.newCachedThreadPool(threadFactory).also { executor = it }
        }

        val (newServer, fallback) = if (normalizedTarget > 0) {
            try {
                HttpServer.create(InetSocketAddress("127.0.0.1", normalizedTarget), 0) to false
            } catch (e: BindException) {
                AppLogger.w(TAG, "偏好 HTTP 端口 $normalizedTarget 被占用 (${e.message})，自动回退至随机端口")
                HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0) to true
            } catch (e: Throwable) {
                AppLogger.w(TAG, "偏好 HTTP 端口 $normalizedTarget 绑定异常 (${e.message})，自动回退至随机端口")
                HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0) to true
            }
        } else {
            HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0) to false
        }

        newServer.executor = pool
        newServer.createContext("/preview/") { exchange ->
            handleRequest(exchange)
        }
        newServer.start()

        server = newServer
        port = newServer.address.port
        preferredHttpPort = normalizedTarget
        httpPortFallback = fallback
        executor = pool

        if (!shutdownHookRegistered) {
            try {
                Runtime.getRuntime().addShutdownHook(Thread({
                    stop()
                }, "uiforge-preview-server-shutdown"))
                shutdownHookRegistered = true
            } catch (e: Throwable) {
                AppLogger.w(TAG, "注册预览服务器 ShutdownHook 失败: ${e.message}")
            }
        }

        AppLogger.i(TAG, "内置本地 Web 预览服务已启动，监听地址: http://127.0.0.1:$port/preview/")
    }

    /**
     * 锁保护下确保 HTTPS 服务器已启动。
     */
    private fun ensureHttpsStartedLocked(targetPort: Int = 0): Int {
        val normalizedTarget = normalizePreferredPort(targetPort)

        if (httpsServer != null && normalizedTarget > 0 && httpsPort != normalizedTarget && !(preferredHttpsPort == normalizedTarget && httpsPortFallback)) {
            AppLogger.i(TAG, "检测到偏好 HTTPS 端口变更 ($httpsPort -> $normalizedTarget)，正在重启 HTTPS 预览服务...")
            try {
                httpsServer?.stop(0)
            } catch (e: Throwable) {
                AppLogger.w(TAG, "停止旧 HTTPS 服务器异常: ${e.message}")
            }
            httpsServer = null
            httpsPort = 0
        }

        if (httpsServer != null && httpsPort > 0) return httpsPort

        val sslContext = try {
            LocalSslCertManager.loadServerSslContext()
        } catch (e: Throwable) {
            AppLogger.w(TAG, "加载本地证书 SSLContext 异常: ${e.message}")
            null
        }

        if (sslContext == null) {
            AppLogger.w(TAG, "本地 SSL 证书未就绪或加载失败，无法启动 HTTPS 预览服务")
            return 0
        }

        val pool = executor ?: run {
            val threadFactory = ThreadFactory { runnable ->
                Thread(runnable, "uiforge-preview-server-${threadCounter.getAndIncrement()}").apply {
                    isDaemon = true
                }
            }
            Executors.newCachedThreadPool(threadFactory).also { executor = it }
        }

        return try {
            val (newHttpsServer, fallback) = if (normalizedTarget > 0) {
                try {
                    HttpsServer.create(InetSocketAddress("127.0.0.1", normalizedTarget), 0) to false
                } catch (e: BindException) {
                    AppLogger.w(TAG, "偏好 HTTPS 端口 $normalizedTarget 被占用 (${e.message})，自动回退至随机端口")
                    HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0) to true
                } catch (e: Throwable) {
                    AppLogger.w(TAG, "偏好 HTTPS 端口 $normalizedTarget 绑定异常 (${e.message})，自动回退至随机端口")
                    HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0) to true
                }
            } else {
                HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0) to false
            }

            newHttpsServer.httpsConfigurator = object : HttpsConfigurator(sslContext) {
                override fun configure(params: HttpsParameters) {
                    try {
                        val engine: SSLEngine = sslContext.createSSLEngine()
                        params.needClientAuth = false
                        params.wantClientAuth = false
                        params.cipherSuites = engine.enabledCipherSuites
                        params.protocols = engine.enabledProtocols
                        val defaultSSLParameters = sslContext.defaultSSLParameters
                        params.setSSLParameters(defaultSSLParameters)
                    } catch (ex: Exception) {
                        AppLogger.w(TAG, "配置 HTTPS 参数异常: ${ex.message}")
                    }
                }
            }
            newHttpsServer.executor = pool
            newHttpsServer.createContext("/preview/") { exchange ->
                handleRequest(exchange)
            }
            newHttpsServer.start()

            httpsServer = newHttpsServer
            httpsPort = newHttpsServer.address.port
            preferredHttpsPort = normalizedTarget
            httpsPortFallback = fallback
            executor = pool
            AppLogger.i(TAG, "内置本地 Web HTTPS 预览服务已启动，监听地址: https://127.0.0.1:$httpsPort/preview/")
            httpsPort
        } catch (e: Throwable) {
            AppLogger.w(TAG, "启动 HTTPS 服务器失败: ${e.message}")
            httpsServer = null
            httpsPort = 0
            0
        }
    }

    /**
     * 当本地证书更新后，若当前 HTTPS 服务正在运行则热重载新证书。
     */
    fun reloadHttpsServerIfRunning() {
        synchronized(lock) {
            if (httpsServer != null) {
                AppLogger.i(TAG, "检测到本地证书更新，正在热重载 HTTPS 预览服务...")
                try {
                    httpsServer?.stop(0)
                } catch (e: Throwable) {
                    AppLogger.w(TAG, "停止旧 HTTPS 服务器异常: ${e.message}")
                }
                httpsServer = null
                httpsPort = 0
                ensureHttpsStartedLocked(preferredHttpsPort)
                PreviewRuntimeRegistry.updateServerState(
                    httpPort = port,
                    httpsPort = httpsPort,
                    preferredHttpPort = preferredHttpPort,
                    preferredHttpsPort = preferredHttpsPort,
                    httpPortFallback = httpPortFallback,
                    httpsPortFallback = httpsPortFallback
                )
            }
        }
    }

    /**
     * 停止 HTTP 与 HTTPS 预览服务，清空挂载目录并释放线程池资源。
     */
    fun stop() {
        synchronized(lock) {
            try {
                server?.stop(0)
            } catch (e: Throwable) {
                AppLogger.w(TAG, "停止 HTTP 服务器异常: ${e.message}")
            }
            server = null
            port = 0

            try {
                httpsServer?.stop(0)
            } catch (e: Throwable) {
                AppLogger.w(TAG, "停止 HTTPS 服务器异常: ${e.message}")
            }
            httpsServer = null
            httpsPort = 0

            preferredHttpPort = 0
            preferredHttpsPort = 0
            httpPortFallback = false
            httpsPortFallback = false
            PreviewRuntimeRegistry.clear()

            mountedRoots.clear()

            try {
                executor?.shutdownNow()
            } catch (e: Throwable) {
                AppLogger.w(TAG, "关闭预览服务器线程池异常: ${e.message}")
            }
            executor = null

            AppLogger.i(TAG, "内置本地 Web 预览服务已安全停止")
        }
    }

    /**
     * 处理进入 `/preview/` 上下文的 HTTP 请求。
     */
    private fun handleRequest(exchange: HttpExchange) {
        try {
            // 统一注入基础 CORS 跨域响应头
            exchange.responseHeaders.apply {
                set("Access-Control-Allow-Origin", "*")
                set("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
                set("Access-Control-Allow-Headers", "*")
            }

            val method = exchange.requestMethod.uppercase()

            // 预检请求直接返回 204
            if (method == "OPTIONS") {
                exchange.sendResponseHeaders(204, -1)
                return
            }

            // 仅允许 GET 与 HEAD 静态资源读取请求
            if (method != "GET" && method != "HEAD") {
                exchange.sendResponseHeaders(405, -1)
                return
            }

            val rawPath = exchange.requestURI.rawPath ?: ""
            if (!rawPath.startsWith("/preview/")) {
                exchange.sendResponseHeaders(404, -1)
                return
            }

            // 拆出 <rootKey> 与 <rawRelPath>
            val subPath = rawPath.removePrefix("/preview/")
            val slashIndex = subPath.indexOf('/')
            val (rootKey, rawRelPath) = if (slashIndex != -1) {
                subPath.substring(0, slashIndex) to subPath.substring(slashIndex + 1)
            } else {
                subPath to ""
            }

            val canonicalRoot = mountedRoots[rootKey]
            if (canonicalRoot == null) {
                exchange.sendResponseHeaders(404, -1)
                return
            }

            // 逐段解码相对路径并做严格路径穿越审查
            val segments = rawRelPath.split('/')
            val decodedSegments = ArrayList<String>(segments.size)
            for (seg in segments) {
                if (seg.isEmpty()) continue
                val decoded = try {
                    URLDecoder.decode(seg, Charsets.UTF_8.name())
                } catch (_: Throwable) {
                    exchange.sendResponseHeaders(400, -1)
                    return
                }

                // 拒绝任何目录穿越或斜杠字符注入
                if (decoded == ".." || decoded == "." || decoded.contains('/') || decoded.contains('\\')) {
                    exchange.sendResponseHeaders(403, -1)
                    return
                }
                decodedSegments.add(decoded)
            }

            if (decodedSegments.isEmpty()) {
                exchange.sendResponseHeaders(403, -1)
                return
            }

            var targetFile = canonicalRoot
            for (seg in decodedSegments) {
                targetFile = File(targetFile, seg)
            }
            val canonicalTarget = targetFile.canonicalFile

            // 越界保护校验
            if (!canonicalTarget.toPath().startsWith(canonicalRoot.toPath())) {
                exchange.sendResponseHeaders(403, -1)
                return
            }

            // 拒绝列目录
            if (canonicalTarget.isDirectory) {
                exchange.sendResponseHeaders(403, -1)
                return
            }

            // 文件不存在
            if (!canonicalTarget.exists() || !canonicalTarget.isFile) {
                exchange.sendResponseHeaders(404, -1)
                return
            }

            // 识别 Content-Type 并设置缓存策略（对齐 S3/CloudFront：.bin 及未知二进制类型不发送 Content-Type，避免被 IDM 等下载器按 octet-stream 劫持）
            val contentType = resolveContentType(canonicalTarget)
            if (contentType != null) {
                exchange.responseHeaders.set("Content-Type", contentType)
            }
            exchange.responseHeaders.set("Cache-Control", "no-cache")

            val fileLength = canonicalTarget.length()
            if (method == "HEAD") {
                exchange.responseHeaders.set("Content-Length", fileLength.toString())
                exchange.sendResponseHeaders(200, -1)
            } else {
                exchange.sendResponseHeaders(200, fileLength)
                canonicalTarget.inputStream().use { input ->
                    input.copyTo(exchange.responseBody)
                }
                exchange.responseBody.flush()
            }
        } catch (e: IOException) {
            // 客户端主动取消加载或关闭页面所致的连接中断，记为调试日志
            AppLogger.d(TAG, "客户端主动中断预览连接: ${e.message}")
        } catch (e: Throwable) {
            AppLogger.w(TAG, "处理预览请求异常: ${e.message}")
            try {
                exchange.sendResponseHeaders(500, -1)
            } catch (_: Throwable) {
            }
        } finally {
            try {
                exchange.close()
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * 根据文件扩展名解析标准 MIME 类型，支持所有主流 Web 资产与音视频/字体格式。
     * 对 `.bin` 与未知二进制类型返回 `null`（不发送 `Content-Type` 头），避免触发 IDM 等下载器拦截。
     */
    private fun resolveContentType(file: File): String? {
        return when (file.extension.lowercase()) {
            "html", "htm" -> "text/html; charset=utf-8"
            "js", "mjs" -> "application/javascript; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "json" -> "application/json; charset=utf-8"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "svg" -> "image/svg+xml"
            "webp" -> "image/webp"
            "ico" -> "image/x-icon"
            "xml" -> "application/xml; charset=utf-8"
            "wasm" -> "application/wasm"
            "bin" -> null
            "atlas" -> "text/plain; charset=utf-8"
            "txt" -> "text/plain; charset=utf-8"
            "fnt" -> "text/plain; charset=utf-8"
            "mp3" -> "audio/mpeg"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            "map" -> "application/json; charset=utf-8"
            else -> {
                try {
                    Files.probeContentType(file.toPath())
                        ?.takeUnless { it.equals("application/octet-stream", ignoreCase = true) }
                } catch (_: Throwable) {
                    null
                }
            }
        }
    }

    /**
     * 计算输入字符串的 SHA-256 十六进制摘要。
     */
    private fun sha256Hex(input: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }
}
