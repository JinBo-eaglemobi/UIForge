package com.uiforge.service

import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.uiforge.data.remote.NetworkClient
import com.uiforge.model.chat.TrafficDirection
import com.uiforge.utils.AppLogger
import com.uiforge.utils.SecretRedactor
import com.uiforge.utils.looseJson

/**
 * 统一的 Gemini AI 通信客户端
 * 
 * 本类负责封装与 Google Gemini API 的底层 HTTP 通信。
 * 核心功能包括：
 * 1. **流式与非流式调用**：支持基于 Server-Sent Events (SSE) 的流式响应以及普通的一键式请求。
 * 2. **数据解析统一化**：兼容 Gemini 的 `candidates` 数据结构，自动提取有效文本。
 * 3. **日志脱敏与跟踪**：自动拦截并替换请求中庞大的 Base64 图片数据，保持控制台与磁盘日志的整洁。
 * 4. **超时与异常处理**：内置合理的请求超时配置，并对网络异常进行统一捕获与抛出。
 */
class GeminiClient {
    private val TAG = "GeminiClient"

    /**
     * 执行流式生成内容请求 (Stream Generate Content)
     * 
     * 该方法使用 Ktor 的 `preparePost` 建立长连接，并逐行读取 Server-Sent Events (SSE) 格式的数据。
     * 主要用于耗时较长的文本生成、代码生成等场景，允许 UI 实时打字机式展示进度。
     *
     * @param url 请求的 API 完整路径
     * @param requestBody 序列化后的 JSON 请求体字符串
     * @param onLog 外部传入的日志回调，用于实时向 UI 或调用方输出执行阶段日志
     * @param onRawData 当解析到有效 JSON 块时触发，暴露原始 [JsonElement]，可用于手动提取非文本数据（如内联的生图 Base64 结果）
     * @param onChunk 当提取到有效的纯文本片段时触发，供外部拼接最终文本
     * @throws Exception 网络断开或 HTTP 状态码非 200 时抛出异常
     */
    suspend fun streamGenerateContent(
        url: String,
        requestBody: String,
        onLog: (String) -> Unit = {},
        onRawData: (JsonElement) -> Unit = {}, 
        onChunk: (String) -> Unit = {},
        onRawTraffic: ((direction: TrafficDirection, url: String, body: String) -> Unit)? = null
    ) {
        val client = NetworkClient.shared
        // ★ 原始档案通道：在任何脱敏/截断前捕获完整请求原文（仅 URL 中的密钥脱敏）
        onRawTraffic?.invoke(TrafficDirection.REQ, SecretRedactor.redactUrl(url), requestBody)
        // 打印脱敏后的请求体日志，避免 Base64 刷屏
        logRequest(url, requestBody, onLog)

        try {
            client.preparePost(url) {
                contentType(ContentType.Application.Json)
                setBody(requestBody)
                // 配置长连接超时：流式生成可能耗时达数分钟
                timeout { 
                    requestTimeoutMillis = 300_000L // 总请求超时: 5分钟
                    connectTimeoutMillis = 30_000L  // 建立连接超时: 30秒
                }
            }.execute { response ->
                if (response.status.isSuccess()) {
                    val channel = response.bodyAsChannel()
                    val rawResponses = mutableListOf<String>()
                    // 持续读取直到通道关闭
                    while (!channel.isClosedForRead) {
                        // 替换已废弃的 readUTF8Line()，改用官方推荐的 readLine()
                        val line = channel.readLine() ?: break
                        
                        // 过滤掉非 SSE 的空行，只处理以 "data: " 开头的标准负载
                        if (line.startsWith("data: ")) {
                            val dataJson = line.substringAfter("data: ").trim()
                            
                            // 忽略流结束标记
                            if (dataJson.isEmpty() || dataJson == "[DONE]") continue
                            rawResponses.add(dataJson)
                            
                            try {
                                val jsonElement = looseJson.parseToJsonElement(dataJson)
                                onRawData(jsonElement) // 向外抛出完整的响应结构，方便外部高度自定义(如图文混合)
                                
                                val textChunk = extractText(jsonElement)
                                if (textChunk != null) {
                                    onChunk(textChunk)
                                }
                            } catch (_: Exception) {
                                // 忽略单次 JSON 块解析错误，避免中断整个流
                            }
                        }
                    }

                    // 流式读取完成后，将聚合的原始完整响应原文回调归档
                    if (rawResponses.isNotEmpty()) {
                        val fullRawResp = if (rawResponses.size == 1) rawResponses.first() else "[\n" + rawResponses.joinToString(",\n") + "\n]"
                        onRawTraffic?.invoke(TrafficDirection.RESP, SecretRedactor.redactUrl(url), fullRawResp)
                    }
                } else {
                    // HTTP 非 20x 时，记录详细的错误 Body 并向上抛出
                    val errorBody = response.bodyAsText()
                    onRawTraffic?.invoke(TrafficDirection.RESP, SecretRedactor.redactUrl(url), errorBody)
                    AppLogger.e(TAG, "API 响应失败: ${response.status}\n${SecretRedactor.redact(errorBody)}")
                    throw Exception("API 失败: ${response.status} - ${SecretRedactor.redact(errorBody)}")
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.e(TAG, "流式通信异常", e)
            throw e
        }
    }

    /**
     * 从 API 响应的 JsonElement 中智能提取文本内容（自动过滤内部思考链，仅返回最终正文）
     * 
     * @param jsonElement Ktor 解析出的顶层 JSON 节点
     * @return 提取到的字符串（文本或 Base64），若无匹配格式则返回 null
     */
    private fun extractText(jsonElement: JsonElement): String? {
        val candidates = jsonElement.jsonObject["candidates"]?.jsonArray
            ?: jsonElement.jsonObject["predictions"]?.jsonArray
        
        candidates?.firstOrNull()?.jsonObject?.let { candidate ->
            // 1. 尝试匹配常规 Gemini 文本节点
            val parts = candidate["content"]?.jsonObject?.get("parts")?.jsonArray
            if (parts != null) {
                // 仅提取正式正文部分（过滤掉内部思考草稿 thought: true）
                val normalParts = parts.filter { it.jsonObject["thought"]?.jsonPrimitive?.booleanOrNull != true }
                return normalParts.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.content ?: "" }
            }
        }
        return null
    }

    /**
     * 从响应节点中提取思维链思考内容 (thought) 与 Google 官方密码学思考指纹 (thoughtSignature)
     */
    fun extractThoughtInfo(jsonElement: JsonElement): Pair<String?, String?> {
        val candidates = jsonElement.jsonObject["candidates"]?.jsonArray ?: return null to null
        candidates.firstOrNull()?.jsonObject?.let { candidate ->
            val parts = candidate["content"]?.jsonObject?.get("parts")?.jsonArray ?: return null to null
            var thoughtText: String? = null
            var signature: String? = null
            for (p in parts) {
                val pObj = p.jsonObject
                if (pObj["thought"]?.jsonPrimitive?.booleanOrNull == true) {
                    val t = pObj["text"]?.jsonPrimitive?.contentOrNull
                    if (!t.isNullOrBlank()) {
                        thoughtText = (thoughtText ?: "") + t
                    }
                }
                val sig = pObj["thoughtSignature"]?.jsonPrimitive?.contentOrNull
                if (!sig.isNullOrBlank()) {
                    signature = sig
                }
            }
            return thoughtText to signature
        }
        return null to null
    }

    /**
     * 过滤日志中臃肿的 Base64 图片数据并统一输出 HTTP 请求日志
     * 
     * 该方法使用正则替换，防止巨型图片的 Base64 编码 (可达数MB) 污染控制台和磁盘日志文件。
     */
    private fun logRequest(url: String, requestBody: String, onLog: (String) -> Unit) {
        val sanitizedBody = requestBody
            // 替换 inlineData 中的 data 节点
            .replace(Regex("\"data\"\\s*:\\s*\"[^\"]+\""), "\"data\": \"<BASE64_IMAGE_DATA_OMITTED>\"")

        val safeUrl = SecretRedactor.redactUrl(url)
        val logMessage = "---- [AI REQUEST] ----\nURL: $safeUrl\nBody: \n$sanitizedBody\n------------------------"
        // onLog 面向 UI 状态栏与任务详情，仅回传单行摘要；完整报文只落本地日志
        onLog("[AI REQUEST] POST $safeUrl (body=${requestBody.length} chars)")
        AppLogger.i(TAG, logMessage)
    }

    /**
     * 清理 AI 返回文本中可能携带的 Markdown JSON 代码块格式
     * 
     * 当要求 AI 严格输出 JSON 时，大模型常常会自动包裹 ` ```json `。
     * 该方法去除这些无关字符，使之能够被 kotlinx.serialization 直接解析。
     */
    fun cleanJson(text: String): String {
        return text.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }

    /**
     * 发起 Interactions API 请求 (返回完整的 InteractionResponse JSON 字符串)
     *
     * @param url 请求的 API 完整路径 (如 ApiConfig.getInteractionsEndpoint(apiKey))
     * @param requestBody 序列化后的 JSON 请求体字符串
     * @param onLog 外部传入的日志回调
     * @param onRawTraffic 原始报文监控回调
     * @return 响应原始 JSON 字符串
     */
    suspend fun postInteraction(
        url: String,
        requestBody: String,
        onLog: (String) -> Unit = {},
        onRawTraffic: ((direction: TrafficDirection, url: String, body: String) -> Unit)? = null
    ): String {
        val client = NetworkClient.shared
        onRawTraffic?.invoke(TrafficDirection.REQ, SecretRedactor.redactUrl(url), requestBody)
        logRequest(url, requestBody, onLog)

        try {
            val response = client.post(url) {
                contentType(ContentType.Application.Json)
                setBody(requestBody)
                timeout {
                    requestTimeoutMillis = 300_000L
                    connectTimeoutMillis = 30_000L
                }
            }

            val respBody = response.bodyAsText()
            onRawTraffic?.invoke(TrafficDirection.RESP, SecretRedactor.redactUrl(url), respBody)

            if (response.status.isSuccess()) {
                return respBody
            } else {
                AppLogger.e(TAG, "Interactions API 响应失败: ${response.status}\n$respBody")
                throw Exception("Interactions API 失败: ${response.status} - $respBody")
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.e(TAG, "Interactions 通信异常", e)
            throw e
        }
    }

    /**
     * 通过 SSE 长连接流式调用 Google Gemini Interactions API。
     *
     * 遵循 Google Interactions API 官方流式规范：
     * 1. 请求 Header 携带 `Accept: text/event-stream`；
     * 2. 逐行读取 `data: ` 开头的 Server-Sent Events；
     * 3. 实时提取 step、delta、thought 与 interactionId。
     */
    suspend fun streamInteraction(
        url: String,
        requestBody: String,
        onLog: (String) -> Unit = {},
        onRawData: (JsonElement) -> Unit = {},
        onChunk: (String) -> Unit = {},
        onRawTraffic: ((direction: TrafficDirection, url: String, body: String) -> Unit)? = null
    ) {
        val client = NetworkClient.shared
        onRawTraffic?.invoke(TrafficDirection.REQ, SecretRedactor.redactUrl(url), requestBody)
        logRequest(url, requestBody, onLog)

        try {
            client.preparePost(url) {
                contentType(ContentType.Application.Json)
                header("Accept", "text/event-stream")
                setBody(requestBody)
                timeout {
                    requestTimeoutMillis = 300_000L
                    connectTimeoutMillis = 30_000L
                }
            }.execute { response ->
                if (response.status.isSuccess()) {
                    val channel = response.bodyAsChannel()
                    val rawResponses = mutableListOf<String>()

                    while (!channel.isClosedForRead) {
                        val line = channel.readLine() ?: break
                        val trimmed = line.trim()
                        if (trimmed.isEmpty()) continue

                        val dataJson = if (trimmed.startsWith("data: ")) {
                            trimmed.substringAfter("data: ").trim()
                        } else if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                            trimmed
                        } else {
                            null
                        }

                        if (dataJson.isNullOrEmpty() || dataJson == "[DONE]") continue
                        rawResponses.add(dataJson)

                        try {
                            val jsonElement = looseJson.parseToJsonElement(dataJson)
                            onRawData(jsonElement)

                            val textChunk = extractInteractionText(jsonElement)
                            if (!textChunk.isNullOrEmpty()) {
                                onChunk(textChunk)
                            }
                        } catch (e: Exception) {
                            AppLogger.w(TAG, "解析 Interactions payload 异常: ${e.message}")
                        }
                    }

                    if (rawResponses.isNotEmpty()) {
                        val fullRawResp = if (rawResponses.size == 1) rawResponses.first() else "[\n" + rawResponses.joinToString(",\n") + "\n]"
                        onRawTraffic?.invoke(TrafficDirection.RESP, SecretRedactor.redactUrl(url), fullRawResp)
                    }
                } else {
                    val errorBody = response.bodyAsText()
                    onRawTraffic?.invoke(TrafficDirection.RESP, SecretRedactor.redactUrl(url), errorBody)
                    AppLogger.e(TAG, "Interactions API 流式响应失败: ${response.status}\n${SecretRedactor.redact(errorBody)}")
                    throw Exception("Interactions API 失败: ${response.status} - ${SecretRedactor.redact(errorBody)}")
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.e(TAG, "Interactions 流式通信异常", e)
            throw e
        }
    }

    /**
     * 从 Interactions API 单次流式分块中提取输出文本
     */
    fun extractInteractionText(jsonElement: JsonElement): String? {
        val obj = jsonElement.jsonObject

        // 1. 尝试匹配 delta 格式
        obj["delta"]?.jsonObject?.let { delta ->
            val text = delta["text"]?.jsonPrimitive?.contentOrNull
                ?: delta["content"]?.jsonPrimitive?.contentOrNull
            if (!text.isNullOrEmpty()) return text
        }

        // 2. 尝试匹配单个 step 格式
        obj["step"]?.jsonObject?.let { step ->
            if (step["type"]?.jsonPrimitive?.contentOrNull == "model_output") {
                val content = step["content"]
                val text = when (content) {
                    is JsonArray -> content.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull ?: "" }
                    is JsonObject -> content["text"]?.jsonPrimitive?.contentOrNull
                    is JsonPrimitive -> content.contentOrNull
                    else -> null
                }
                if (!text.isNullOrEmpty()) return text
            }
        }

        // 3. 尝试匹配 steps 数组中的 model_output
        obj["steps"]?.jsonArray?.let { steps ->
            val texts = steps.mapNotNull { stepElem ->
                val step = stepElem.jsonObject
                if (step["type"]?.jsonPrimitive?.contentOrNull == "model_output") {
                    val content = step["content"]
                    when (content) {
                        is JsonArray -> content.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull ?: "" }
                        is JsonObject -> content["text"]?.jsonPrimitive?.contentOrNull
                        is JsonPrimitive -> content.contentOrNull
                        else -> null
                    }
                } else null
            }.filter { it.isNotBlank() }
            if (texts.isNotEmpty()) return texts.joinToString("\n\n")
        }

        // 4. 尝试匹配 outputs
        obj["outputs"]?.jsonArray?.lastOrNull()?.jsonObject?.let { out ->
            val text = out["text"]?.jsonPrimitive?.contentOrNull
            if (!text.isNullOrEmpty()) return text
        }

        return null
    }

    /**
     * 从 Interactions API 分块中提取思维链与签名
     */
    fun extractInteractionThought(jsonElement: JsonElement): Pair<String?, String?> {
        val obj = jsonElement.jsonObject
        var thought: String? = null
        var signature: String? = null

        // 1. 检查流式 delta 增量 (官方 Interactions SSE 规范:
        //    明文思考通过 delta.type == "thought_summary" 增量推送,
        //    密码学签名通过 delta.type == "thought_signature" 下发)
        val delta = obj["delta"]?.jsonObject
        if (delta != null) {
            val deltaType = delta["type"]?.jsonPrimitive?.contentOrNull
            if (deltaType == "thought_summary") {
                thought = delta["text"]?.jsonPrimitive?.contentOrNull
                    ?: delta["summary"]?.jsonPrimitive?.contentOrNull
                    ?: delta["content"]?.let { c ->
                        when (c) {
                            is JsonArray -> c.joinToString("") { 
                                it.jsonObject["text"]?.jsonPrimitive?.contentOrNull 
                                    ?: it.jsonObject["summary"]?.jsonPrimitive?.contentOrNull 
                                    ?: "" 
                            }
                            is JsonObject -> c["text"]?.jsonPrimitive?.contentOrNull
                                ?: c["summary"]?.jsonPrimitive?.contentOrNull
                            is JsonPrimitive -> c.contentOrNull
                        }
                    }
            } else if (deltaType == "thought_signature") {
                signature = delta["signature"]?.jsonPrimitive?.contentOrNull
                    ?: delta["thought_signature"]?.jsonPrimitive?.contentOrNull
            }
        }

        // 2. 检查 step / steps 节点 (兼容全量步骤与非流式结构)
        val checkStep: (JsonObject) -> Unit = { step ->
            if (step["type"]?.jsonPrimitive?.contentOrNull == "thought") {
                val t = step["thought"]?.jsonPrimitive?.contentOrNull
                    ?: step["summary"]?.jsonPrimitive?.contentOrNull
                    ?: step["content"]?.let { c ->
                        when (c) {
                            is JsonArray -> c.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull ?: "" }
                            is JsonObject -> c["text"]?.jsonPrimitive?.contentOrNull
                            is JsonPrimitive -> c.contentOrNull
                        }
                    }
                if (!t.isNullOrBlank()) {
                    thought = t
                }
                val sig = step["signature"]?.jsonPrimitive?.contentOrNull
                    ?: step["thought_signature"]?.jsonPrimitive?.contentOrNull
                if (!sig.isNullOrBlank()) {
                    signature = sig
                }
            }
        }

        obj["step"]?.jsonObject?.let { checkStep(it) }
        obj["steps"]?.jsonArray?.forEach { checkStep(it.jsonObject) }

        return thought to signature
    }
}
