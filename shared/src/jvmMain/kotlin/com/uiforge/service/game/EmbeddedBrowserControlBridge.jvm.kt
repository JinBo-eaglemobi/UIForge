package com.uiforge.service.game

import com.uiforge.manager.ConfigManager
import com.uiforge.model.export.PreviewBrowserMode
import com.uiforge.service.CefEnvironment
import com.uiforge.service.mcp.PreviewRuntimeRegistry
import com.uiforge.utils.AppLogger
import com.uiforge.viewmodel.AppSettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import org.cef.browser.CefBrowser
import java.io.File
import java.lang.ref.WeakReference
import java.util.Base64

/**
 * JVM 平台嵌入式浏览器运行态全局注册中心。
 *
 * 供宿主 UI 组件（如 GameHtmlPreview）跨线程/跨组件绑定活跃的 CefBrowser 实例与事件，
 * 并向外部 CDP 客户端提供连接凭证。
 */
object JvmEmbeddedBrowserRegistry {
    private const val TAG = "JvmEmbeddedBrowserRegistry"

    @Volatile
    var cdpPort: Int = 0

    @Volatile
    private var activeBrowserRef: WeakReference<CefBrowser>? = null

    @Volatile
    var currentUrl: String? = null
        private set

    val activeBrowser: CefBrowser?
        get() = activeBrowserRef?.get()

    fun bindBrowser(browser: CefBrowser, url: String) {
        activeBrowserRef = WeakReference(browser)
        currentUrl = url
        AppLogger.i(TAG, "已绑定活跃嵌入式浏览器: url=$url, browser=$browser")
    }

    fun unbindBrowser(browser: CefBrowser) {
        if (activeBrowserRef?.get() == browser) {
            activeBrowserRef = null
            AppLogger.i(TAG, "已解绑嵌入式浏览器: $browser")
        }
    }

    fun updateUrl(url: String) {
        currentUrl = url
        AppLogger.d(TAG, "更新嵌入式浏览器当前 URL: $url")
    }

    fun recordConsole(level: String, message: String, source: String, line: Int) {
        EmbeddedBrowserCdpClient.sharedInstance.recordConsoleMessage(
            level = level,
            message = message,
            source = source,
            line = line
        )
    }

    fun hasActiveBrowser(): Boolean = activeBrowser != null

    @Volatile
    var previewWindowLauncher: ((url: String) -> Boolean)? = null

    fun launchPreviewWindow(url: String): Boolean = previewWindowLauncher?.invoke(url) ?: false

    fun resolveCdpPort(): Int {
        if (cdpPort > 0) return cdpPort
        val envPort = try {
            CefEnvironment.activeCdpPort
        } catch (_: Throwable) {
            null
        }
        return if (envPort != null && envPort > 0) envPort else 19222
    }
}

/**
 * JVM 平台内置浏览器控制桥接实现。
 */
class JvmEmbeddedBrowserControlBridge(
    private val cdpClient: EmbeddedBrowserCdpClient = EmbeddedBrowserCdpClient.sharedInstance
) : EmbeddedBrowserControlBridge {

    companion object {
        private const val TAG = "JvmEmbeddedBrowserControlBridge"
    }

    override fun isPlatformSupported(): Boolean = true

    override fun registerPreviewWindowLauncher(launcher: ((url: String) -> Boolean)?) {
        JvmEmbeddedBrowserRegistry.previewWindowLauncher = launcher
    }

    private suspend fun getPreviewBrowserMode(): String {
        return try {
            val raw = ConfigManager().loadKey(AppSettingsViewModel.KEY_PREVIEW_BROWSER_MODE)
            PreviewBrowserMode.entries.firstOrNull { it.name == raw }?.name ?: PreviewBrowserMode.EMBEDDED.name
        } catch (_: Throwable) {
            PreviewBrowserMode.EMBEDDED.name
        }
    }

    private fun isKernelReady(): Boolean {
        return try {
            CefEnvironment.isExtracted()
        } catch (_: Throwable) {
            false
        }
    }

    private suspend fun launchPreviewAndWait(targetUrl: String): Boolean {
        if (!isKernelReady()) return false
        val launched = JvmEmbeddedBrowserRegistry.launchPreviewWindow(targetUrl)
        if (!launched) return false

        val maxAttempts = 40 // 40 * 250ms = 10s
        for (i in 0 until maxAttempts) {
            delay(250)
            if (JvmEmbeddedBrowserRegistry.hasActiveBrowser()) {
                ensureCdpReady()
                return true
            }
        }
        return false
    }

    private suspend fun ensureCdpReady(): Boolean {
        val port = JvmEmbeddedBrowserRegistry.resolveCdpPort()
        val url = JvmEmbeddedBrowserRegistry.currentUrl
        return cdpClient.ensureConnected(port, url)
    }

    override suspend fun getStatus(): String {
        val port = JvmEmbeddedBrowserRegistry.resolveCdpPort()
        val hasBrowser = JvmEmbeddedBrowserRegistry.hasActiveBrowser()
        val url = JvmEmbeddedBrowserRegistry.currentUrl ?: ""
        val connected = cdpClient.isConnected()
        val consoleCount = cdpClient.getConsoleCount()
        val networkCount = cdpClient.getNetworkCount()
        val kernelReady = isKernelReady()
        val browserMode = getPreviewBrowserMode()
        val guidance = when {
            !kernelReady -> "Embedded browser kernel is not installed. Please download CEF kernel first or reuse the LocalPreviewServer previewUrl (do NOT start a standalone http.server)."
            !hasBrowser -> "Embedded browser is not active (current preview mode: $browserMode). Do NOT start a standalone http.server. You can call open_preview or goto to launch the preview window on demand."
            else -> "Embedded browser is active and ready for inspection."
        }

        return buildJsonObject {
            put("supported", true)
            put("hasActiveBrowser", hasBrowser)
            put("kernelReady", kernelReady)
            put("previewBrowserMode", browserMode)
            put("currentUrl", url)
            put("cdpPort", port)
            put("cdpConnected", connected)
            put("consoleBufferCount", consoleCount)
            put("networkBufferCount", networkCount)
            put("guidance", guidance)
        }.toString()
    }

    override suspend fun navigate(action: String, url: String?, ignoreCache: Boolean): String {
        val browser = JvmEmbeddedBrowserRegistry.activeBrowser
        ensureCdpReady()

        return when (action.lowercase()) {
            "goto" -> {
                if (url.isNullOrBlank()) {
                    return """{"success":false,"error":"Missing required parameter: url"}"""
                }
                if (!JvmEmbeddedBrowserRegistry.hasActiveBrowser()) {
                    if (!isKernelReady()) {
                        return buildJsonObject {
                            put("success", false)
                            put("errorType", "KERNEL_NOT_READY")
                            put("previewUrl", url)
                            put("guidance", "Embedded browser kernel is not installed. Reuse the LocalPreviewServer previewUrl (do NOT start a standalone http.server).")
                        }.toString()
                    }
                    val launched = launchPreviewAndWait(url)
                    if (launched) {
                        return buildJsonObject {
                            put("success", true)
                            put("action", "goto")
                            put("url", url)
                            put("launchedPreviewWindow", true)
                        }.toString()
                    } else {
                        return buildJsonObject {
                            put("success", false)
                            put("errorType", "NO_ACTIVE_BROWSER")
                            put("url", url)
                            put("guidance", "No active embedded browser found and failed to launch preview window on demand. Ensure UI host is active.")
                        }.toString()
                    }
                }
                JvmEmbeddedBrowserRegistry.updateUrl(url)
                try {
                    cdpClient.sendCommand("Page.navigate", """{"url":"$url"}""")
                } catch (e: Exception) {
                    AppLogger.w(TAG, "CDP Page.navigate 失败，回退原生 loadURL: ${e.message}")
                    browser?.loadURL(url)
                }
                """{"success":true,"action":"goto","url":"$url"}"""
            }
            "reload" -> {
                try {
                    cdpClient.sendCommand("Page.reload", """{"ignoreCache":$ignoreCache}""")
                } catch (e: Exception) {
                    AppLogger.w(TAG, "CDP Page.reload 失败，回退原生 reload: ${e.message}")
                    if (ignoreCache) browser?.reloadIgnoreCache() else browser?.reload()
                }
                """{"success":true,"action":"reload","ignoreCache":$ignoreCache}"""
            }
            "back" -> {
                browser?.goBack()
                """{"success":true,"action":"back"}"""
            }
            "forward" -> {
                browser?.goForward()
                """{"success":true,"action":"forward"}"""
            }
            else -> """{"success":false,"error":"Unknown navigation action: $action"}"""
        }
    }

    override suspend fun evalJs(expression: String, awaitPromise: Boolean): String {
        ensureCdpReady()
        val params = buildJsonObject {
            put("expression", expression)
            put("includeCommandLineAPI", true)
            put("generatePreview", true)
            put("awaitPromise", awaitPromise)
            put("returnByValue", true)
        }.toString()

        return try {
            cdpClient.sendCommand("Runtime.evaluate", params)
        } catch (e: Exception) {
            """{"error":"${e.message?.replace("\"", "\\\"")}"}"""
        }
    }

    override suspend fun sendCdp(method: String, paramsJson: String?): String {
        ensureCdpReady()
        return try {
            cdpClient.sendCommand(method, paramsJson)
        } catch (e: Exception) {
            """{"error":"${e.message?.replace("\"", "\\\"")}"}"""
        }
    }

    override suspend fun snapshot(maxNodes: Int): String {
        ensureCdpReady()
        val script = """
            (function(limit) {
                function getCssSelector(el) {
                    if (!el) return '';
                    if (el.id) return '#' + el.id;
                    let path = [];
                    while (el && el.nodeType === Node.ELEMENT_NODE) {
                        let selector = el.nodeName.toLowerCase();
                        if (el.id) {
                            selector += '#' + el.id;
                            path.unshift(selector);
                            break;
                        } else {
                            let sib = el, nth = 1;
                            while (sib = sib.previousElementSibling) {
                                if (sib.nodeName.toLowerCase() === selector) nth++;
                            }
                            if (nth > 1) selector += ':nth-of-type(' + nth + ')';
                        }
                        path.unshift(selector);
                        el = el.parentElement;
                    }
                    return path.join(' > ');
                }

                const elements = Array.from(document.querySelectorAll(
                    'button, a, input, select, textarea, canvas, [role="button"], [onclick], h1, h2, h3, h4, p, span, div'
                ));

                const results = [];
                for (const el of elements) {
                    if (results.length >= limit) break;
                    const rect = el.getBoundingClientRect();
                    const style = window.getComputedStyle(el);
                    const visible = rect.width > 0 && rect.height > 0 && style.display !== 'none' && style.visibility !== 'hidden' && style.opacity !== '0';
                    const text = (el.innerText || el.textContent || el.value || '').trim().substring(0, 100);
                    const isInteractive = ['BUTTON', 'A', 'INPUT', 'SELECT', 'TEXTAREA', 'CANVAS'].includes(el.tagName) || el.getAttribute('role') === 'button' || el.hasAttribute('onclick');
                    if (!isInteractive && !text) continue;

                    results.push({
                        tag: el.tagName.toLowerCase(),
                        id: el.id || undefined,
                        className: el.className || undefined,
                        text: text || undefined,
                        selector: getCssSelector(el),
                        rect: {
                            x: Math.round(rect.x),
                            y: Math.round(rect.y),
                            width: Math.round(rect.width),
                            height: Math.round(rect.height)
                        },
                        visible: visible,
                        interactive: isInteractive
                    });
                }
                return results;
            })($maxNodes)
        """.trimIndent()

        val evalResult = evalJs(script, awaitPromise = true)
        return try {
            val root = Json.parseToJsonElement(evalResult).jsonObject
            val value = root["result"]?.jsonObject?.get("result")?.jsonObject?.get("value")
            value?.toString() ?: evalResult
        } catch (_: Exception) {
            evalResult
        }
    }

    override suspend fun interact(
        action: String,
        selector: String?,
        text: String?,
        key: String?,
        x: Double?,
        y: Double?,
        endX: Double?,
        endY: Double?,
        deltaY: Double?
    ): String {
        ensureCdpReady()
        return try {
            when (action.lowercase()) {
                "click", "double_click" -> {
                    var targetX = x
                    var targetY = y
                    if ((targetX == null || targetY == null) && !selector.isNullOrBlank()) {
                        val coordsScript = """
                            (function() {
                                const el = document.querySelector('${selector.replace("'", "\\'")}');
                                if (!el) return null;
                                el.scrollIntoView({ block: 'center', inline: 'center' });
                                const r = el.getBoundingClientRect();
                                return { x: r.x + r.width / 2, y: r.y + r.height / 2 };
                            })()
                        """.trimIndent()
                        val res = evalJs(coordsScript)
                        val resJson = Json.parseToJsonElement(res).jsonObject
                        val valObj = resJson["result"]?.jsonObject?.get("result")?.jsonObject?.get("value")?.jsonObject
                        targetX = valObj?.get("x")?.jsonPrimitive?.doubleOrNull
                        targetY = valObj?.get("y")?.jsonPrimitive?.doubleOrNull
                    }

                    if (targetX != null && targetY != null) {
                        val clickCount = if (action.lowercase() == "double_click") 2 else 1
                        val pressParams = """{"type":"mousePressed","x":$targetX,"y":$targetY,"button":"left","clickCount":$clickCount}"""
                        val releaseParams = """{"type":"mouseReleased","x":$targetX,"y":$targetY,"button":"left","clickCount":$clickCount}"""
                        cdpClient.sendCommand("Input.dispatchMouseEvent", pressParams)
                        cdpClient.sendCommand("Input.dispatchMouseEvent", releaseParams)
                        """{"success":true,"action":"$action","x":$targetX,"y":$targetY}"""
                    } else if (!selector.isNullOrBlank()) {
                        val clickScript = "document.querySelector('${selector.replace("'", "\\'")}').click()"
                        evalJs(clickScript)
                        """{"success":true,"action":"$action","selector":"$selector"}"""
                    } else {
                        """{"success":false,"error":"Either coordinates (x, y) or selector must be provided for click"}"""
                    }
                }
                "hover" -> {
                    val hx = x ?: 0.0
                    val hy = y ?: 0.0
                    cdpClient.sendCommand("Input.dispatchMouseEvent", """{"type":"mouseMoved","x":$hx,"y":$hy}""")
                    """{"success":true,"action":"hover","x":$hx,"y":$hy}"""
                }
                "fill", "type_text" -> {
                    val inputText = text ?: ""
                    if (!selector.isNullOrBlank()) {
                        val fillScript = """
                            (function() {
                                const el = document.querySelector('${selector.replace("'", "\\'")}');
                                if (!el) return { success: false, error: 'Element not found' };
                                el.focus();
                                el.value = '${inputText.replace("'", "\\'")}';
                                el.dispatchEvent(new Event('input', { bubbles: true }));
                                el.dispatchEvent(new Event('change', { bubbles: true }));
                                return { success: true };
                            })()
                        """.trimIndent()
                        evalJs(fillScript)
                    } else {
                        cdpClient.sendCommand("Input.insertText", """{"text":"${inputText.replace("\"", "\\\"")}"}""")
                    }
                    """{"success":true,"action":"$action","textLength":${inputText.length}}"""
                }
                "press_key" -> {
                    val k = key ?: return """{"success":false,"error":"Parameter 'key' is required"}"""
                    cdpClient.sendCommand("Input.dispatchKeyEvent", """{"type":"keyDown","key":"$k","text":"$k"}""")
                    cdpClient.sendCommand("Input.dispatchKeyEvent", """{"type":"keyUp","key":"$k"}""")
                    """{"success":true,"action":"press_key","key":"$k"}"""
                }
                "scroll" -> {
                    val sx = x ?: 100.0
                    val sy = y ?: 100.0
                    val dy = deltaY ?: 100.0
                    cdpClient.sendCommand("Input.dispatchMouseEvent", """{"type":"mouseWheel","x":$sx,"y":$sy,"deltaX":0,"deltaY":$dy}""")
                    """{"success":true,"action":"scroll","deltaY":$dy}"""
                }
                "drag" -> {
                    val sx = x ?: return """{"success":false,"error":"x and y are required for drag"}"""
                    val sy = y ?: return """{"success":false,"error":"x and y are required for drag"}"""
                    val ex = endX ?: return """{"success":false,"error":"endX and endY are required for drag"}"""
                    val ey = endY ?: return """{"success":false,"error":"endX and endY are required for drag"}"""
                    cdpClient.sendCommand("Input.dispatchMouseEvent", """{"type":"mousePressed","x":$sx,"y":$sy,"button":"left"}""")
                    cdpClient.sendCommand("Input.dispatchMouseEvent", """{"type":"mouseMoved","x":$ex,"y":$ey,"button":"left"}""")
                    cdpClient.sendCommand("Input.dispatchMouseEvent", """{"type":"mouseReleased","x":$ex,"y":$ey,"button":"left"}""")
                    """{"success":true,"action":"drag","from":{"x":$sx,"y":$sy},"to":{"x":$ex,"y":$ey}}"""
                }
                else -> """{"success":false,"error":"Unsupported interaction action: $action"}"""
            }
        } catch (e: Exception) {
            """{"success":false,"error":"${e.message?.replace("\"", "\\\"")}"}"""
        }
    }

    override suspend fun screenshot(selector: String?, fullPage: Boolean, savePath: String?): String {
        ensureCdpReady()
        return try {
            val paramsObj = buildJsonObject {
                put("format", "png")
                put("quality", 100)
                if (!selector.isNullOrBlank()) {
                    val rectScript = """
                        (function() {
                            const el = document.querySelector('${selector.replace("'", "\\'")}');
                            if (!el) return null;
                            const r = el.getBoundingClientRect();
                            return { x: r.x, y: r.y, width: r.width, height: r.height, scale: 1 };
                        })()
                    """.trimIndent()
                    val res = evalJs(rectScript)
                    val resJson = Json.parseToJsonElement(res).jsonObject
                    val valObj = resJson["result"]?.jsonObject?.get("result")?.jsonObject?.get("value")?.jsonObject
                    if (valObj != null) {
                        put("clip", valObj)
                    }
                } else if (fullPage) {
                    put("captureBeyondViewport", true)
                }
            }

            val cdpResp = cdpClient.sendCommand("Page.captureScreenshot", paramsObj.toString())
            val root = Json.parseToJsonElement(cdpResp).jsonObject
            val base64Data = root["result"]?.jsonObject?.get("data")?.jsonPrimitive?.contentOrNull
                ?: return """{"success":false,"error":"Failed to retrieve screenshot base64 data from CDP response"}"""

            val bytes = Base64.getDecoder().decode(base64Data)
            val destFile = if (!savePath.isNullOrBlank()) {
                File(savePath)
            } else {
                val tmpDir = File(System.getProperty("java.io.tmpdir"), "uiforge_screenshots")
                tmpDir.mkdirs()
                File(tmpDir, "screenshot_${System.currentTimeMillis()}.png")
            }
            destFile.parentFile?.mkdirs()
            destFile.writeBytes(bytes)

            buildJsonObject {
                put("success", true)
                put("path", destFile.absolutePath)
                put("sizeBytes", bytes.size)
                put("selector", selector)
                put("fullPage", fullPage)
            }.toString()
        } catch (e: Exception) {
            """{"success":false,"error":"${e.message?.replace("\"", "\\\"")}"}"""
        }
    }

    override suspend fun getConsole(level: String?, clear: Boolean, limit: Int): String {
        val entries = cdpClient.getConsoleLogs(level, clear, limit)
        return buildJsonArray {
            entries.forEach { entry ->
                add(buildJsonObject {
                    put("timestamp", entry.timestamp)
                    put("level", entry.level)
                    put("message", entry.message)
                    entry.source?.let { put("source", it) }
                    entry.url?.let { put("url", it) }
                    entry.line?.let { put("line", it) }
                })
            }
        }.toString()
    }

    override suspend fun getNetwork(filter: String?, requestId: String?, clear: Boolean, limit: Int): String {
        val entries = cdpClient.getNetworkEntries(filter, requestId, clear, limit)
        return buildJsonArray {
            entries.forEach { entry ->
                add(buildJsonObject {
                    put("requestId", entry.requestId)
                    put("url", entry.url)
                    put("method", entry.method)
                    entry.status?.let { put("status", it) }
                    entry.statusText?.let { put("statusText", it) }
                    entry.mimeType?.let { put("mimeType", it) }
                    entry.type?.let { put("type", it) }
                    put("timestamp", entry.timestamp)
                    entry.error?.let { put("error", it) }
                })
            }
        }.toString()
    }

    override suspend fun storage(action: String, scope: String, key: String?, value: String?): String {
        ensureCdpReady()
        val normScope = scope.lowercase()
        return try {
            when (normScope) {
                "localstorage", "sessionstorage" -> {
                    val objName = if (normScope == "localstorage") "window.localStorage" else "window.sessionStorage"
                    when (action.lowercase()) {
                        "list" -> {
                            evalJs("JSON.stringify(Object.fromEntries(Object.entries($objName)))")
                        }
                        "get" -> {
                            val k = key ?: return """{"error":"Missing key parameter"}"""
                            evalJs("$objName.getItem('${k.replace("'", "\\'")}')")
                        }
                        "set" -> {
                            val k = key ?: return """{"error":"Missing key parameter"}"""
                            val v = value ?: ""
                            evalJs("$objName.setItem('${k.replace("'", "\\'")}', '${v.replace("'", "\\'")}')")
                            """{"success":true,"action":"set","scope":"$scope","key":"$k"}"""
                        }
                        "remove" -> {
                            val k = key ?: return """{"error":"Missing key parameter"}"""
                            evalJs("$objName.removeItem('${k.replace("'", "\\'")}')")
                            """{"success":true,"action":"remove","scope":"$scope","key":"$k"}"""
                        }
                        "clear" -> {
                            evalJs("$objName.clear()")
                            """{"success":true,"action":"clear","scope":"$scope"}"""
                        }
                        else -> """{"error":"Unknown storage action: $action"}"""
                    }
                }
                "cookies" -> {
                    when (action.lowercase()) {
                        "list", "get" -> {
                            cdpClient.sendCommand("Network.getCookies")
                        }
                        "clear" -> {
                            cdpClient.sendCommand("Network.clearBrowserCookies")
                            """{"success":true,"action":"clear","scope":"cookies"}"""
                        }
                        else -> """{"error":"Unsupported action for cookies: $action (supported: list, clear)"}"""
                    }
                }
                else -> """{"error":"Unsupported storage scope: $scope"}"""
            }
        } catch (e: Exception) {
            """{"error":"${e.message?.replace("\"", "\\\"")}"}"""
        }
    }

    override suspend fun performance(): String {
        ensureCdpReady()
        val jsPerfScript = """
            (function() {
                return {
                    fps: window.__lastFps || 60,
                    memory: window.performance && window.performance.memory ? {
                        usedJSHeapSize: window.performance.memory.usedJSHeapSize,
                        totalJSHeapSize: window.performance.memory.totalJSHeapSize,
                        jsHeapSizeLimit: window.performance.memory.jsHeapSizeLimit
                    } : null,
                    domNodeCount: document.getElementsByTagName('*').length
                };
            })()
        """.trimIndent()

        val perfJsonStr = evalJs(jsPerfScript)
        val cdpMetrics = try {
            cdpClient.sendCommand("Performance.getMetrics")
        } catch (_: Exception) {
            null
        }

        return buildJsonObject {
            put("jsMetrics", try {
                val root = Json.parseToJsonElement(perfJsonStr).jsonObject
                root["result"]?.jsonObject?.get("result")?.jsonObject?.get("value") ?: JsonPrimitive(perfJsonStr)
            } catch (_: Exception) {
                JsonPrimitive(perfJsonStr)
            })
            if (cdpMetrics != null) {
                put("cdpMetrics", try { Json.parseToJsonElement(cdpMetrics) } catch (_: Exception) { JsonPrimitive(cdpMetrics) })
            }
        }.toString()
    }

    override suspend fun layaInspect(action: String, nodeId: String?, propName: String?, propValue: String?): String {
        ensureCdpReady()
        return try {
            when (action.lowercase()) {
                "status" -> {
                    val script = """
                        (function() {
                            if (typeof Laya === 'undefined') {
                                return { engine: 'none', detected: false, note: 'Laya is not defined on window' };
                            }
                            return {
                                engine: 'LayaAir',
                                detected: true,
                                version: Laya.version || 'unknown',
                                stage: Laya.stage ? {
                                    width: Laya.stage.width,
                                    height: Laya.stage.height,
                                    scaleMode: Laya.stage.scaleMode,
                                    numChildren: Laya.stage.numChildren
                                } : null
                            };
                        })()
                    """.trimIndent()
                    val res = evalJs(script)
                    extractJsResult(res)
                }
                "tree" -> {
                    val script = """
                        (function() {
                            if (typeof Laya === 'undefined' || !Laya.stage) {
                                return { error: 'Laya.stage is not available' };
                            }
                            function dumpNode(node, depth, maxDepth) {
                                if (!node || depth > maxDepth) return null;
                                return {
                                    id: String(node.${'$'}_GID || node.id || node.name || 'node'),
                                    name: node.name || '',
                                    type: node.constructor ? node.constructor.name : 'Node',
                                    x: Math.round(node.x || 0),
                                    y: Math.round(node.y || 0),
                                    width: Math.round(node.width || 0),
                                    height: Math.round(node.height || 0),
                                    visible: node.visible !== false,
                                    numChildren: node.numChildren || (node._children ? node._children.length : 0),
                                    children: (node._children || []).slice(0, 30).map(c => dumpNode(c, depth + 1, maxDepth)).filter(Boolean)
                                };
                            }
                            return dumpNode(Laya.stage, 0, 4);
                        })()
                    """.trimIndent()
                    val res = evalJs(script)
                    extractJsResult(res)
                }
                "get_prop" -> {
                    val targetId = nodeId ?: return """{"error":"Missing required parameter: nodeId"}"""
                    val prop = propName ?: return """{"error":"Missing required parameter: propName"}"""
                    val script = """
                        (function(targetId, prop) {
                            if (typeof Laya === 'undefined' || !Laya.stage) return { error: 'Laya not found' };
                            function findNode(node) {
                                if (!node) return null;
                                if (String(node.${'$'}_GID) === targetId || String(node.id) === targetId || node.name === targetId) return node;
                                for (const c of (node._children || [])) {
                                    const found = findNode(c);
                                    if (found) return found;
                                }
                                return null;
                            }
                            const target = findNode(Laya.stage);
                            if (!target) return { error: 'Node not found: ' + targetId };
                            return { id: targetId, prop: prop, value: target[prop] };
                        })('${targetId.replace("'", "\\'")}', '${prop.replace("'", "\\'")}')
                    """.trimIndent()
                    val res = evalJs(script)
                    extractJsResult(res)
                }
                "set_prop" -> {
                    val targetId = nodeId ?: return """{"error":"Missing required parameter: nodeId"}"""
                    val prop = propName ?: return """{"error":"Missing required parameter: propName"}"""
                    val valStr = propValue ?: return """{"error":"Missing required parameter: propValue"}"""
                    val script = """
                        (function(targetId, prop, valStr) {
                            if (typeof Laya === 'undefined' || !Laya.stage) return { error: 'Laya not found' };
                            function findNode(node) {
                                if (!node) return null;
                                if (String(node.${'$'}_GID) === targetId || String(node.id) === targetId || node.name === targetId) return node;
                                for (const c of (node._children || [])) {
                                    const found = findNode(c);
                                    if (found) return found;
                                }
                                return null;
                            }
                            const target = findNode(Laya.stage);
                            if (!target) return { error: 'Node not found: ' + targetId };
                            let parsedVal = valStr;
                            try { parsedVal = JSON.parse(valStr); } catch(e) {}
                            target[prop] = parsedVal;
                            return { success: true, id: targetId, prop: prop, newValue: target[prop] };
                        })('${targetId.replace("'", "\\'")}', '${prop.replace("'", "\\'")}', '${valStr.replace("'", "\\'")}')
                    """.trimIndent()
                    val res = evalJs(script)
                    extractJsResult(res)
                }
                else -> """{"error":"Unknown layaInspect action: $action"}"""
            }
        } catch (e: Exception) {
            """{"error":"${e.message?.replace("\"", "\\\"")}"}"""
        }
    }

    override suspend fun tabControl(action: String, url: String?): String {
        val actionLower = action.lowercase()
        if (actionLower == "open_preview" || (actionLower == "new" && !JvmEmbeddedBrowserRegistry.hasActiveBrowser())) {
            val targetUrl = url?.takeIf { it.isNotBlank() }
                ?: PreviewRuntimeRegistry.current().activePreviewUrl
                ?: JvmEmbeddedBrowserRegistry.currentUrl
                ?: ""
            if (!isKernelReady()) {
                return buildJsonObject {
                    put("success", false)
                    put("errorType", "KERNEL_NOT_READY")
                    put("previewUrl", targetUrl)
                    put("guidance", "Embedded browser kernel is not installed. Reuse the LocalPreviewServer previewUrl (do NOT start a standalone http.server).")
                }.toString()
            }
            if (targetUrl.isBlank()) {
                return """{"success":false,"error":"Missing required parameter: url (no active previewUrl found in PreviewRuntimeRegistry)"}"""
            }
            if (JvmEmbeddedBrowserRegistry.hasActiveBrowser() && JvmEmbeddedBrowserRegistry.currentUrl == targetUrl) {
                return buildJsonObject {
                    put("success", true)
                    put("action", "open_preview")
                    put("url", targetUrl)
                    put("alreadyActive", true)
                }.toString()
            }
            val launched = launchPreviewAndWait(targetUrl)
            val port = JvmEmbeddedBrowserRegistry.resolveCdpPort()
            val hasActive = JvmEmbeddedBrowserRegistry.hasActiveBrowser()
            return buildJsonObject {
                put("success", launched)
                put("action", "open_preview")
                put("url", targetUrl)
                put("cdpPort", port)
                put("hasActiveBrowser", hasActive)
                if (!launched) {
                    put("errorType", "LAUNCH_FAILED")
                    put("guidance", "Failed to launch embedded preview window or wait timed out.")
                }
            }.toString()
        }

        ensureCdpReady()
        return try {
            when (actionLower) {
                "list", "status" -> {
                    val port = JvmEmbeddedBrowserRegistry.resolveCdpPort()
                    val listReq = java.net.http.HttpRequest.newBuilder()
                        .uri(java.net.URI.create("http://127.0.0.1:$port/json/list"))
                        .GET()
                        .build()
                    val resp = java.net.http.HttpClient.newHttpClient().send(listReq, java.net.http.HttpResponse.BodyHandlers.ofString())
                    resp.body()
                }
                "new" -> {
                    val targetUrl = url ?: "about:blank"
                    cdpClient.sendCommand("Target.createTarget", """{"url":"${targetUrl.replace("\"", "\\\"")}"}""")
                }
                "close" -> {
                    cdpClient.sendCommand("Target.closeTarget", "{}")
                }
                "activate" -> {
                    cdpClient.sendCommand("Target.activateTarget", "{}")
                }
                else -> """{"error":"Unknown tabControl action: $action"}"""
            }
        } catch (e: Exception) {
            """{"error":"${e.message?.replace("\"", "\\\"")}"}"""
        }
    }

    private fun extractJsResult(evalResult: String): String {
        return try {
            val root = Json.parseToJsonElement(evalResult).jsonObject
            val value = root["result"]?.jsonObject?.get("result")?.jsonObject?.get("value")
            value?.toString() ?: evalResult
        } catch (_: Exception) {
            evalResult
        }
    }
}

private val bridgeInstance: EmbeddedBrowserControlBridge by lazy { JvmEmbeddedBrowserControlBridge() }

actual fun createEmbeddedBrowserControlBridge(): EmbeddedBrowserControlBridge = bridgeInstance
