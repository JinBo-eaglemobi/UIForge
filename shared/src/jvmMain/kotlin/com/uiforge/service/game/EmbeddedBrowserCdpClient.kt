package com.uiforge.service.game

import com.uiforge.utils.AppLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.time.Duration
import java.util.ArrayDeque
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicLong

/**
 * 控制台日志条目
 */
data class ConsoleLogEntry(
    val timestamp: Long = System.currentTimeMillis(),
    val level: String,
    val message: String,
    val source: String? = null,
    val url: String? = null,
    val line: Int? = null
)

/**
 * 网络请求条目
 */
data class NetworkLogEntry(
    val requestId: String,
    val url: String,
    val method: String,
    val status: Int? = null,
    val statusText: String? = null,
    val mimeType: String? = null,
    val type: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val error: String? = null
)

/**
 * 基于 Java 11+ 标准 HttpClient/WebSocket 实现的轻量 Chromium DevTools Protocol (CDP) 客户端。
 *
 * 零新增第三方依赖，支持：
 * 1. 自动探测与连接 Chromium 146 CDP WebSocket；
 * 2. 线程安全自增 ID 与 CompletableDeferred 异步指令配对；
 * 3. 自动使能 Runtime / Console / Log / Network / Page 域；
 * 4. 环形缓冲容量为 500 条的控制台与网络请求历史；
 * 5. 自动重连与超时容错机制。
 */
class EmbeddedBrowserCdpClient {

    companion object {
        private const val TAG = "EmbeddedBrowserCdpClient"
        private const val MAX_BUFFER_SIZE = 500

        val sharedInstance: EmbeddedBrowserCdpClient by lazy { EmbeddedBrowserCdpClient() }
    }

    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(3))
        .build()

    private val idCounter = AtomicLong(1000)
    private val pendingRequests = ConcurrentHashMap<Long, CompletableDeferred<String>>()
    private val connectionMutex = Mutex()

    @Volatile
    private var activeWebSocket: WebSocket? = null

    @Volatile
    private var activePort: Int = 0

    @Volatile
    private var activeWsUrl: String? = null

    private val consoleBuffer = ArrayDeque<ConsoleLogEntry>(MAX_BUFFER_SIZE)
    private val networkBuffer = ArrayDeque<NetworkLogEntry>(MAX_BUFFER_SIZE)
    private val networkEntryMap = ConcurrentHashMap<String, NetworkLogEntry>()

    fun isConnected(): Boolean {
        val ws = activeWebSocket ?: return false
        return !ws.isInputClosed && !ws.isOutputClosed
    }

    fun getConsoleCount(): Int = synchronized(consoleBuffer) { consoleBuffer.size }
    fun getNetworkCount(): Int = synchronized(networkBuffer) { networkBuffer.size }

    /**
     * 连接或确保连接到指定端口的 CDP 服务
     */
    suspend fun ensureConnected(port: Int, targetUrl: String? = null): Boolean {
        if (isConnected() && activePort == port) {
            return true
        }
        return connectionMutex.withLock {
            if (isConnected() && activePort == port) {
                return@withLock true
            }
            connectInternal(port, targetUrl)
        }
    }

    private fun connectInternal(port: Int, targetUrl: String?): Boolean {
        disconnectInternal()
        activePort = port

        val wsUrl = resolveWebSocketDebuggerUrl(port, targetUrl) ?: run {
            AppLogger.w(TAG, "未能在端口 $port 上解析到有效的 webSocketDebuggerUrl")
            return false
        }
        activeWsUrl = wsUrl

        return try {
            val listener = CdpWebSocketListener()
            val ws = httpClient.newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .buildAsync(URI.create(wsUrl), listener)
                .get(5, TimeUnit.SECONDS)

            activeWebSocket = ws
            AppLogger.i(TAG, "已成功建立 CDP WebSocket 连接: $wsUrl")

            // 自动开启事件域监听
            CoroutineScope(Dispatchers.IO).launch {
                enableDomains()
            }
            true
        } catch (e: Exception) {
            AppLogger.e(TAG, "连接 CDP WebSocket 失败: ${e.message}", e)
            false
        }
    }

    private fun resolveWebSocketDebuggerUrl(port: Int, targetUrl: String?): String? {
        val endpoints = listOf("http://127.0.0.1:$port/json/list", "http://127.0.0.1:$port/json")
        for (ep in endpoints) {
            try {
                val req = HttpRequest.newBuilder()
                    .uri(URI.create(ep))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build()
                val resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString())
                if (resp.statusCode() == 200) {
                    val jsonArray = Json.parseToJsonElement(resp.body()).jsonArray
                    var fallbackPageUrl: String? = null

                    for (item in jsonArray) {
                        val obj = item.jsonObject
                        val type = obj["type"]?.jsonPrimitive?.contentOrNull
                        val wsUrl = obj["webSocketDebuggerUrl"]?.jsonPrimitive?.contentOrNull ?: continue

                        if (type == "page") {
                            val pageUrl = obj["url"]?.jsonPrimitive?.contentOrNull ?: ""
                            if (!targetUrl.isNullOrBlank() && (pageUrl.contains(targetUrl) || targetUrl.contains(pageUrl))) {
                                return wsUrl
                            }
                            if (fallbackPageUrl == null) {
                                fallbackPageUrl = wsUrl
                            }
                        }
                    }
                    if (fallbackPageUrl != null) {
                        return fallbackPageUrl
                    }
                }
            } catch (e: Exception) {
                AppLogger.d(TAG, "从 $ep 获取 target 列表失败: ${e.message}")
            }
        }
        return null
    }

    private suspend fun enableDomains() {
        val domains = listOf("Runtime.enable", "Console.enable", "Log.enable", "Network.enable", "Page.enable")
        for (domain in domains) {
            try {
                sendCommand(domain, null, timeoutMs = 3000L)
            } catch (e: Exception) {
                AppLogger.d(TAG, "使能域 $domain 异常 (可忽略): ${e.message}")
            }
        }
    }

    /**
     * 发送 CDP 指令并异步挂起等待响应
     */
    suspend fun sendCommand(method: String, paramsJson: String? = null, timeoutMs: Long = 10_000L): String {
        val ws = activeWebSocket
        if (ws == null || !isConnected()) {
            throw IllegalStateException("CDP WebSocket 尚未连接，当前端口: $activePort")
        }

        val id = idCounter.incrementAndGet()
        val deferred = CompletableDeferred<String>()
        pendingRequests[id] = deferred

        val jsonPayload = buildString {
            append("{\"id\":").append(id).append(",\"method\":\"").append(method).append("\"")
            if (!paramsJson.isNullOrBlank()) {
                append(",\"params\":").append(paramsJson.trim())
            }
            append("}")
        }

        return try {
            ws.sendText(jsonPayload, true)
            withTimeout(timeoutMs) {
                deferred.await()
            }
        } catch (e: TimeoutCancellationException) {
            pendingRequests.remove(id)
            throw TimeoutException("CDP 指令 [$method] 执行超时 (${timeoutMs}ms)")
        } catch (e: Exception) {
            pendingRequests.remove(id)
            throw e
        }
    }

    fun recordConsoleMessage(level: String, message: String, source: String, line: Int) {
        addConsoleEntry(
            ConsoleLogEntry(
                timestamp = System.currentTimeMillis(),
                level = level,
                message = message,
                source = source,
                line = line
            )
        )
    }

    private fun addConsoleEntry(entry: ConsoleLogEntry) {
        synchronized(consoleBuffer) {
            if (consoleBuffer.size >= MAX_BUFFER_SIZE) {
                consoleBuffer.removeFirst()
            }
            consoleBuffer.addLast(entry)
        }
    }

    private fun addOrUpdateNetworkEntry(entry: NetworkLogEntry) {
        networkEntryMap[entry.requestId] = entry
        synchronized(networkBuffer) {
            if (networkBuffer.size >= MAX_BUFFER_SIZE) {
                val oldest = networkBuffer.removeFirst()
                networkEntryMap.remove(oldest.requestId)
            }
            networkBuffer.addLast(entry)
        }
    }

    private fun updateNetworkResponse(requestId: String, status: Int?, statusText: String?, mimeType: String?, type: String?) {
        val existing = networkEntryMap[requestId]
        val updated = if (existing != null) {
            existing.copy(
                status = status ?: existing.status,
                statusText = statusText ?: existing.statusText,
                mimeType = mimeType ?: existing.mimeType,
                type = type ?: existing.type
            )
        } else {
            NetworkLogEntry(
                requestId = requestId,
                url = "",
                method = "GET",
                status = status,
                statusText = statusText,
                mimeType = mimeType,
                type = type
            )
        }
        addOrUpdateNetworkEntry(updated)
    }

    private fun updateNetworkError(requestId: String, errorText: String) {
        val existing = networkEntryMap[requestId]
        val updated = if (existing != null) {
            existing.copy(error = errorText)
        } else {
            NetworkLogEntry(
                requestId = requestId,
                url = "",
                method = "GET",
                error = errorText
            )
        }
        addOrUpdateNetworkEntry(updated)
    }

    fun getConsoleLogs(level: String? = null, clear: Boolean = false, limit: Int = 100): List<ConsoleLogEntry> {
        return synchronized(consoleBuffer) {
            val filtered = if (!level.isNullOrBlank()) {
                consoleBuffer.filter { it.level.equals(level, ignoreCase = true) }
            } else {
                consoleBuffer.toList()
            }
            val result = filtered.takeLast(limit.coerceAtLeast(1))
            if (clear) {
                consoleBuffer.clear()
            }
            result
        }
    }

    fun getNetworkEntries(filter: String? = null, requestId: String? = null, clear: Boolean = false, limit: Int = 100): List<NetworkLogEntry> {
        return synchronized(networkBuffer) {
            var stream = networkBuffer.asSequence()
            if (!requestId.isNullOrBlank()) {
                stream = stream.filter { it.requestId == requestId }
            }
            if (!filter.isNullOrBlank()) {
                stream = stream.filter {
                    it.url.contains(filter, ignoreCase = true) ||
                            (it.mimeType?.contains(filter, ignoreCase = true) == true) ||
                            (it.type?.contains(filter, ignoreCase = true) == true)
                }
            }
            val result = stream.toList().takeLast(limit.coerceAtLeast(1))
            if (clear) {
                networkBuffer.clear()
                networkEntryMap.clear()
            }
            result
        }
    }

    fun disconnect() {
        disconnectInternal()
    }

    private fun disconnectInternal() {
        val ws = activeWebSocket
        activeWebSocket = null
        try {
            ws?.sendClose(WebSocket.NORMAL_CLOSURE, "Close")
        } catch (_: Exception) {}
        pendingRequests.forEach { (_, deferred) ->
            deferred.cancel()
        }
        pendingRequests.clear()
    }

    private inner class CdpWebSocketListener : WebSocket.Listener {
        private val messageBuilder = StringBuilder()

        override fun onOpen(webSocket: WebSocket) {
            webSocket.request(1)
        }

        override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
            messageBuilder.append(data)
            if (last) {
                val fullMessage = messageBuilder.toString()
                messageBuilder.setLength(0)
                handleIncomingMessage(fullMessage)
            }
            webSocket.request(1)
            return null
        }

        override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String): CompletionStage<*>? {
            AppLogger.d(TAG, "CDP WebSocket 连接断开: code=$statusCode, reason=$reason")
            activeWebSocket = null
            return null
        }

        override fun onError(webSocket: WebSocket, error: Throwable) {
            AppLogger.w(TAG, "CDP WebSocket 错误: ${error.message}")
        }
    }

    private fun handleIncomingMessage(rawJson: String) {
        try {
            val root = Json.parseToJsonElement(rawJson).jsonObject
            val id = root["id"]?.jsonPrimitive?.longOrNull
            if (id != null) {
                val deferred = pendingRequests.remove(id)
                deferred?.complete(rawJson)
                return
            }

            val method = root["method"]?.jsonPrimitive?.contentOrNull
            val params = root["params"]?.jsonObject
            if (method != null && params != null) {
                handleCdpEvent(method, params)
            }
        } catch (e: Exception) {
            AppLogger.d(TAG, "解析 CDP 消息失败: ${e.message}")
        }
    }

    private fun handleCdpEvent(method: String, params: JsonObject) {
        when (method) {
            "Runtime.consoleAPICalled" -> {
                val type = params["type"]?.jsonPrimitive?.contentOrNull ?: "log"
                val args = params["args"]?.jsonArray
                val messageText = args?.joinToString(" ") { arg ->
                    try {
                        val argObj = arg.jsonObject
                        argObj["value"]?.jsonPrimitive?.contentOrNull
                            ?: argObj["description"]?.jsonPrimitive?.contentOrNull
                            ?: arg.toString()
                    } catch (_: Exception) {
                        arg.toString()
                    }
                } ?: ""
                val stack = params["stackTrace"]?.jsonObject
                val firstFrame = stack?.get("callFrames")?.jsonArray?.firstOrNull()?.jsonObject
                val url = firstFrame?.get("url")?.jsonPrimitive?.contentOrNull
                val line = firstFrame?.get("lineNumber")?.jsonPrimitive?.intOrNull
                addConsoleEntry(
                    ConsoleLogEntry(
                        level = type,
                        message = messageText,
                        source = "consoleAPI",
                        url = url,
                        line = line
                    )
                )
            }
            "Log.entryAdded" -> {
                val entry = params["entry"]?.jsonObject ?: return
                val level = entry["level"]?.jsonPrimitive?.contentOrNull ?: "info"
                val text = entry["text"]?.jsonPrimitive?.contentOrNull ?: ""
                val source = entry["source"]?.jsonPrimitive?.contentOrNull
                val url = entry["url"]?.jsonPrimitive?.contentOrNull
                val line = entry["lineNumber"]?.jsonPrimitive?.intOrNull
                addConsoleEntry(
                    ConsoleLogEntry(
                        level = level,
                        message = text,
                        source = source,
                        url = url,
                        line = line
                    )
                )
            }
            "Console.messageAdded" -> {
                val msg = params["message"]?.jsonObject ?: return
                val level = msg["level"]?.jsonPrimitive?.contentOrNull ?: "log"
                val text = msg["text"]?.jsonPrimitive?.contentOrNull ?: ""
                val source = msg["source"]?.jsonPrimitive?.contentOrNull
                val url = msg["url"]?.jsonPrimitive?.contentOrNull
                val line = msg["line"]?.jsonPrimitive?.intOrNull
                addConsoleEntry(
                    ConsoleLogEntry(
                        level = level,
                        message = text,
                        source = source,
                        url = url,
                        line = line
                    )
                )
            }
            "Network.requestWillBeSent" -> {
                val reqId = params["requestId"]?.jsonPrimitive?.contentOrNull ?: return
                val request = params["request"]?.jsonObject
                val url = request?.get("url")?.jsonPrimitive?.contentOrNull ?: ""
                val httpMethod = request?.get("method")?.jsonPrimitive?.contentOrNull ?: "GET"
                val type = params["type"]?.jsonPrimitive?.contentOrNull
                addOrUpdateNetworkEntry(
                    NetworkLogEntry(
                        requestId = reqId,
                        url = url,
                        method = httpMethod,
                        type = type
                    )
                )
            }
            "Network.responseReceived" -> {
                val reqId = params["requestId"]?.jsonPrimitive?.contentOrNull ?: return
                val response = params["response"]?.jsonObject
                val status = response?.get("status")?.jsonPrimitive?.intOrNull
                val statusText = response?.get("statusText")?.jsonPrimitive?.contentOrNull
                val mimeType = response?.get("mimeType")?.jsonPrimitive?.contentOrNull
                val type = params["type"]?.jsonPrimitive?.contentOrNull
                updateNetworkResponse(reqId, status, statusText, mimeType, type)
            }
            "Network.loadingFailed" -> {
                val reqId = params["requestId"]?.jsonPrimitive?.contentOrNull ?: return
                val errorText = params["errorText"]?.jsonPrimitive?.contentOrNull ?: "Failed"
                updateNetworkError(reqId, errorText)
            }
        }
    }
}
