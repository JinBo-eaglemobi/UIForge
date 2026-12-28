package com.uiforge.service.ai

import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import com.uiforge.data.remote.NetworkClient
import com.uiforge.manager.CloudAssetManager
import com.uiforge.manager.ConfigManager
import com.uiforge.model.app.ApiFlavor
import com.uiforge.model.chat.TrafficDirection
import com.uiforge.getCurrentTimeMillis
import com.uiforge.service.GeminiClient
import com.uiforge.service.tool.ai.AiToolExecutionDispatcher
import com.uiforge.utils.AppLogger
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.Duration.Companion.milliseconds

/**
 * 全局统一 Gemini 聊天与推理核心引擎 (GeminiChatEngine)
 *
 * 核心特性与架构职责：
 * 1. 【全参数强类型对齐】：全面支持 Google Gemini 官方 `generateContent` 与 `Interactions API` 完整可选参数；
 * 2. 【Google File API 自动打通】：基于 [CloudAssetManager] 自动上传云端并组装为 `fileData` / `file_uri`，支持 Base64 安全降级；
 * 3. 【协议严格合规】：系统指令一律使用官方合规的独立字段（`systemInstruction` / `system_instruction`），严禁与用户输入混淆；
 * 4. 【多协议流式与通信归档】：无缝对接 SSE 流式打字机与 [TrafficDirection] 报文持久化；
 * 5. 【数据保真】：严格遵循用户指示，保留 Markdown 代码块供上层 Markdown 渲染器解析。
 */
class GeminiChatEngine(
    private val geminiClient: GeminiClient = GeminiClient(),
    private val configManager: ConfigManager = ConfigManager(),
    private val cloudAssetManager: CloudAssetManager = CloudAssetManager(configManager)
) {
    private val TAG = "GeminiChatEngine"
    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true; prettyPrint = false }
    private val CLOUD_UPLOAD_THRESHOLD_BYTES = 5 * 1024 * 1024L

    /**
     * 解析生效的 API Key (优先显式入参，其次配置中心，最后全局环境变量)
     */
    suspend fun resolveEffectiveApiKey(explicitKey: String? = null): String {
        return explicitKey?.ifBlank { null }
            ?: configManager.loadKey("GEMINI_API_KEY")?.ifBlank { null }
            ?: configManager.loadGlobalGeminiKey()?.ifBlank { null }
            ?: ""
    }

    /**
     * 解析生效的 API Base URL
     */
    suspend fun resolveEffectiveBaseUrl(explicitUrl: String? = null): String {
        val raw = explicitUrl?.ifBlank { null }
            ?: configManager.loadKey("GEMINI_BASE_URL")?.ifBlank { null }
            ?: "https://generativelanguage.googleapis.com"
        return raw.trimEnd('/')
    }

    /**
     * 解析生效的最大重试次数 (优先配置中心，出厂默认 10 次，不设人为上限)
     */
    suspend fun resolveEffectiveMaxRetryCount(): Int {
        val raw = configManager.loadKey("AI_MAX_RETRY_COUNT")
        return raw?.toIntOrNull()?.coerceAtLeast(0) ?: 10
    }

    /**
     * 远端 Interaction 实体当前状态快照
     */
    data class InteractionRemoteState(
        val id: String,
        val status: String,
        val text: String = "",
        val thoughtText: String? = null,
        val functionCalls: List<GeminiFunctionCallRecord> = emptyList(),
        val rawJson: String = ""
    )

    /**
     * 向 Google 官方 Interactions API 查询远端交互实体状态 (GET /v1beta/interactions/{id})
     *
     * @param interactionId 交互实体 ID（支持含或不含 `interactions/` 前缀）
     * @param explicitKey 可选显式 API Key
     * @param explicitBaseUrl 可选 Base URL
     * @return 远端状态快照；参数无效、鉴权缺失、404 或网络/解析异常时返回 null
     */
    suspend fun getInteraction(
        interactionId: String,
        explicitKey: String? = null,
        explicitBaseUrl: String? = null
    ): InteractionRemoteState? {
        if (interactionId.isBlank()) return null
        val apiKey = resolveEffectiveApiKey(explicitKey)
        if (apiKey.isBlank()) return null
        val baseUrl = resolveEffectiveBaseUrl(explicitBaseUrl)
        val normalizedId = interactionId.removePrefix("interactions/")
        val url = "$baseUrl/v1beta/interactions/$normalizedId?key=$apiKey"
        return try {
            val response = NetworkClient.shared.get(url) {
                headers.append("x-goog-api-key", apiKey)
            }
            if (!response.status.isSuccess()) {
                AppLogger.w(TAG, "⚠️ 查询远端交互实体失败: $normalizedId -> ${response.status}")
                return null
            }
            val rawJson = response.bodyAsText()
            val obj = jsonParser.parseToJsonElement(rawJson).jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: normalizedId
            val status = obj["status"]?.jsonPrimitive?.contentOrNull ?: "completed"

            val textBuilder = StringBuilder()
            val thoughtBuilder = StringBuilder()
            val functionCalls = mutableListOf<GeminiFunctionCallRecord>()

            val itemsArray = obj["outputs"]?.jsonArray ?: obj["steps"]?.jsonArray
            itemsArray?.forEach { element ->
                val itemObj = element as? JsonObject ?: return@forEach
                when (itemObj["type"]?.jsonPrimitive?.contentOrNull) {
                    "function_result" -> {
                        // GET /v1beta/interactions/{id} 的 steps 包含本轮传入的 function_result 输入，
                        // 重置缓冲以确保仅收集最后一次工具结果之后的模型最新输出。
                        textBuilder.clear()
                        thoughtBuilder.clear()
                        functionCalls.clear()
                    }
                    "text" -> {
                        itemObj["text"]?.jsonPrimitive?.contentOrNull?.let { textBuilder.append(it) }
                    }
                    "thought" -> {
                        val summaryElement = itemObj["summary"]
                        when (summaryElement) {
                            is JsonPrimitive -> summaryElement.contentOrNull?.let { thoughtBuilder.append(it) }
                            is JsonArray -> summaryElement.forEach { part ->
                                when (part) {
                                    is JsonPrimitive -> part.contentOrNull?.let { thoughtBuilder.append(it) }
                                    is JsonObject -> part["text"]?.jsonPrimitive?.contentOrNull?.let { thoughtBuilder.append(it) }
                                    else -> Unit
                                }
                            }
                            is JsonObject -> summaryElement["text"]?.jsonPrimitive?.contentOrNull?.let { thoughtBuilder.append(it) }
                            else -> Unit
                        }
                        itemObj["text"]?.jsonPrimitive?.contentOrNull?.let { thoughtBuilder.append(it) }
                    }
                    "function_call" -> {
                        val name = itemObj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (name.isNotBlank()) {
                            val argsElement = itemObj["arguments"]
                            val argsJson = when (argsElement) {
                                null, is JsonNull -> "{}"
                                is JsonPrimitive -> argsElement.contentOrNull ?: "{}"
                                else -> argsElement.toString()
                            }
                            val callId = itemObj["id"]?.jsonPrimitive?.contentOrNull
                            functionCalls += GeminiFunctionCallRecord(
                                name = name,
                                argsJson = argsJson,
                                callId = callId
                            )
                        }
                    }
                }
            }

            InteractionRemoteState(
                id = id,
                status = status,
                text = textBuilder.toString(),
                thoughtText = thoughtBuilder.toString().ifBlank { null },
                functionCalls = functionCalls,
                rawJson = rawJson
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.w(TAG, "⚠️ 调用 getInteraction 异常: $normalizedId -> ${e.message}")
            null
        }
    }

    /**
     * 向 Google 官方 Interactions API 发送物理注销请求 (DELETE /v1beta/interactions/{id})
     * 用于单轮撤销或会话删除时同步销毁云端状态与上下文分支。
     *
     * @param interactionId 待销毁的交互实体 ID
     * @param explicitKey 可选显式 API Key
     * @param explicitBaseUrl 可选 Base URL
     * @return 是否成功注销（远端返回 200/204/空实体或 404 已不存在均视为注销成功）
     */
    suspend fun deleteInteraction(
        interactionId: String,
        explicitKey: String? = null,
        explicitBaseUrl: String? = null
    ): Boolean {
        if (interactionId.isBlank()) return true
        val apiKey = resolveEffectiveApiKey(explicitKey)
        if (apiKey.isBlank()) return false
        val baseUrl = resolveEffectiveBaseUrl(explicitBaseUrl)
        val normalizedId = if (interactionId.startsWith("interactions/")) {
            interactionId.removePrefix("interactions/")
        } else {
            interactionId
        }
        AppLogger.d(TAG, "[注销交互实体] 开始注销云端交互实体: interactionId=$normalizedId")
        val url = "$baseUrl/v1beta/interactions/$normalizedId?key=$apiKey"
        return try {
            val response = NetworkClient.shared.delete(url) {
                headers.append("x-goog-api-key", apiKey)
            }
            // 200..299 成功，404 说明远端早已淘汰或已被删除，均视为清理完成
            val isSuccess = response.status.isSuccess() || response.status.value == 404
            if (isSuccess) {
                AppLogger.d(TAG, "[注销交互实体] 云端交互实体注销成功: interactionId=$normalizedId, statusCode=${response.status.value}")
            } else {
                AppLogger.w(TAG, "[注销交互实体] 云端交互实体注销返回非预期状态: interactionId=$normalizedId, statusCode=${response.status.value}")
            }
            isSuccess
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.w(TAG, "[注销交互实体] 调用 deleteInteraction 异常: interactionId=$normalizedId, error=${e.message}")
            false
        }
    }

    /**
     * 判断错误是否属于可自动重试的瞬态网络/服务异常
     */
    private fun isRetryableError(errorMessage: String?): Boolean {
        if (errorMessage.isNullOrBlank()) return false
        val lower = errorMessage.lowercase()
        return lower.contains("unresolvedaddress") ||
                lower.contains("connectexception") ||
                lower.contains("sockettimeout") ||
                lower.contains("timeoutexception") ||
                lower.contains("connection refused") ||
                lower.contains("connection reset") ||
                lower.contains("broken pipe") ||
                lower.contains("failed to connect") ||
                lower.contains("503") ||
                lower.contains("502") ||
                lower.contains("504") ||
                lower.contains("429") ||
                lower.contains("resource_exhausted") ||
                lower.contains("unavailable") ||
                lower.contains("timeout") ||
                lower.contains("dns") ||
                lower.contains("网络通信异常")
    }

    /**
     * 一次性执行聊天推理 (底层复用 [streamChat])
     */
    suspend fun executeChat(
        request: GeminiChatRequest,
        onChunk: (String) -> Unit = {},
        onThought: ((thought: String, signature: String?) -> Unit)? = null,
        onStatusLog: (String) -> Unit = {},
        onRawTraffic: ((direction: TrafficDirection, url: String, body: String) -> Unit)? = null
    ): GeminiChatResult {
        AppLogger.d(TAG, "[执行对话推理] 触发对话推理: model=${request.model.modelName}, historyCount=${request.history.size}, attachmentsCount=${request.attachments.size}, apiFlavor=${request.apiFlavor}")
        return streamChat(
            request = request,
            onChunk = onChunk,
            onThought = onThought,
            onStatusLog = onStatusLog,
            onRawTraffic = onRawTraffic
        )
    }

    /**
     * 核心流式对话管道 (Stream Chat)
     *
     * @param request 请求参数对象
     * @param onChunk 流式文本片段回调 (用于打字机效果)
     * @param onThought 思维链思考过程回调
     * @param onStatusLog 阶段状态进度日志
     * @param onRawTraffic 网络层原始报文拦截归档回调
     * @return 最终聚合的 [GeminiChatResult]
     */
    suspend fun streamChat(
        request: GeminiChatRequest,
        onChunk: (String) -> Unit = {},
        onThought: ((thought: String, signature: String?) -> Unit)? = null,
        onStatusLog: (String) -> Unit = {},
        onRawTraffic: ((direction: TrafficDirection, url: String, body: String) -> Unit)? = null
    ): GeminiChatResult {
        val totalPromptBytes = request.effectivePrompt.encodeToByteArray().size
        AppLogger.i(TAG, "[流式对话] 开始流式对话: model=${request.model.modelName}, prevInteractionId=${request.previousInteractionId ?: "none"}, historyCount=${request.history.size}, promptBytes=$totalPromptBytes, apiFlavor=${request.apiFlavor}")
        val apiKey = resolveEffectiveApiKey(request.apiKey)
        if (apiKey.isBlank()) {
            return GeminiChatResult(
                text = "",
                isSuccess = false,
                errorMessage = "未配置 Gemini API Key，请先在设置中填写有效密钥"
            )
        }
        val baseUrl = resolveEffectiveBaseUrl(request.baseUrl)

        // 发送前 Token 守卫 (两条协议路径共用)：估算超出模型上下文阈值则先剥离内嵌图像与超长文本，仍超限则不发送
        var effectiveRequest = request
        var sanitizedOnce = false
        if (InteractionsInputSanitizer.isOverLimit(effectiveRequest)) {
            effectiveRequest = InteractionsInputSanitizer.sanitizeRequest(effectiveRequest)
            sanitizedOnce = true
            onStatusLog("🧹 输入超出模型上下文上限阈值，已自动剥离内嵌图像数据与超长文本")
            if (InteractionsInputSanitizer.isOverLimit(effectiveRequest)) {
                return GeminiChatResult(
                    text = "",
                    isSuccess = false,
                    errorMessage = "输入内容超出模型上下文上限（估算 ${InteractionsInputSanitizer.estimateInputTokens(effectiveRequest)} tokens），已自动剥离图像数据仍未达标，请精简素材数量或拆分任务"
                )
            }
        }

        // 1. 处理附件上传：若开启 preferCloudUpload 则优先通过 Google File API 同步
        val processedAttachments = processAttachments(request.attachments, request.preferCloudUpload, apiKey, onStatusLog)

        val maxRetries = resolveEffectiveMaxRetryCount()
        var currentAttempt = 0
        var lastResult = GeminiChatResult(text = "", isSuccess = false, errorMessage = "未发起网络请求")
        var toolOverride = ServerSideToolOverride.AUTO

        while (true) {
            lastResult = executeSingleStreamAttempt(
                effectiveRequest = effectiveRequest,
                apiKey = apiKey,
                baseUrl = baseUrl,
                processedAttachments = processedAttachments,
                toolOverride = toolOverride,
                onChunk = onChunk,
                onThought = onThought,
                onStatusLog = onStatusLog,
                onRawTraffic = onRawTraffic
            )

            if (lastResult.isSuccess) {
                return lastResult
            }

            // 400 自愈：服务端判定输入 token 超限时剥离内嵌图像与超长文本后重发一次 (不计入网络重试次数)
            if (!sanitizedOnce && InteractionsInputSanitizer.isInputTokenExceeded(lastResult.errorMessage, lastResult.rawResponseJson)) {
                sanitizedOnce = true
                onStatusLog("🧹 检测到输入超出模型上下文上限，正在剥离内嵌图像数据与超长文本后重试...")
                effectiveRequest = InteractionsInputSanitizer.sanitizeRequest(effectiveRequest)
                continue
            }

            // includeServerSideToolInvocations 单次自愈兜底 (仅限 GENERATE_CONTENT 分支)
            if (effectiveRequest.apiFlavor == ApiFlavor.GENERATE_CONTENT) {
                val fullErrMsg = (lastResult.errorMessage ?: "") + " " + lastResult.rawResponseJson
                val mentionsToolInvocations = fullErrMsg.contains("include_server_side_tool_invocations", ignoreCase = true) ||
                        fullErrMsg.contains("includeServerSideToolInvocations", ignoreCase = true)
                if (mentionsToolInvocations) {
                    val isInvalidOrUnknown = fullErrMsg.contains("Invalid value", ignoreCase = true) ||
                            fullErrMsg.contains("Unknown name", ignoreCase = true)
                    if (isInvalidOrUnknown && toolOverride != ServerSideToolOverride.DISABLED) {
                        toolOverride = ServerSideToolOverride.DISABLED
                        onStatusLog("🔧 检测到网关或模型不支持 include_server_side_tool_invocations，已自动禁用并重试...")
                        continue
                    } else if (!isInvalidOrUnknown && toolOverride != ServerSideToolOverride.ENABLED) {
                        toolOverride = ServerSideToolOverride.ENABLED
                        onStatusLog("🔧 检测到多工具组合需开启 include_server_side_tool_invocations，已自动启用并重试...")
                        continue
                    }
                }
            }

            if (currentAttempt < maxRetries && isRetryableError(lastResult.errorMessage)) {
                currentAttempt++
                val delayMs = (currentAttempt * 1000L).coerceAtMost(5000L)
                onStatusLog("⚡ [网络层重试] 检测到瞬时网络/服务异常 (${lastResult.errorMessage})，将在 ${(delayMs / 1000f).toInt()}s 后执行第 $currentAttempt/$maxRetries 次自动重试...")
                delay(delayMs.milliseconds)
            } else {
                break
            }
        }

        if (lastResult.isSuccess) {
            AppLogger.i(TAG, "[流式对话] 流式对话完成: model=${effectiveRequest.model.modelName}, interactionId=${lastResult.interactionId ?: "none"}, responseBytes=${lastResult.text.encodeToByteArray().size}, isSuccess=true")
        } else {
            AppLogger.w(TAG, "[流式对话] 流式对话失败: model=${effectiveRequest.model.modelName}, interactionId=${lastResult.interactionId ?: "none"}, error=${lastResult.errorMessage}")
        }
        return lastResult
    }

    /**
     * 单次流式请求执行体：隔离局部缓冲 [StringBuilder] 与外层重试循环协程帧变量，
     * 消除 Kotlin JVM 协程状态机栈槽复用导致的 ClassCastException。
     */
    private suspend fun executeSingleStreamAttempt(
        effectiveRequest: GeminiChatRequest,
        apiKey: String,
        baseUrl: String,
        processedAttachments: List<GeminiChatAttachment>,
        toolOverride: ServerSideToolOverride,
        onChunk: (String) -> Unit,
        onThought: ((thought: String, signature: String?) -> Unit)?,
        onStatusLog: (String) -> Unit,
        onRawTraffic: ((direction: TrafficDirection, url: String, body: String) -> Unit)?
    ): GeminiChatResult {
        val chunkBuffer = StringBuilder()
        val chunkInterceptor: (String) -> Unit = { chunk ->
            chunkBuffer.append(chunk)
            onChunk(chunk)
        }

        val forceIncludeServerSideToolInvocations: Boolean? = when (toolOverride) {
            ServerSideToolOverride.AUTO -> null
            ServerSideToolOverride.ENABLED -> true
            ServerSideToolOverride.DISABLED -> false
        }

        return try {
            when (effectiveRequest.apiFlavor) {
                ApiFlavor.GENERATE_CONTENT -> {
                    executeGenerateContentStream(
                        request = effectiveRequest.copy(apiKey = apiKey, baseUrl = baseUrl, attachments = processedAttachments),
                        onChunk = chunkInterceptor,
                        onThought = onThought,
                        onStatusLog = onStatusLog,
                        onRawTraffic = onRawTraffic,
                        forceIncludeServerSideToolInvocations = forceIncludeServerSideToolInvocations
                    )
                }
                ApiFlavor.INTERACTIONS -> {
                    executeInteractionsStream(
                        request = effectiveRequest.copy(apiKey = apiKey, baseUrl = baseUrl, attachments = processedAttachments),
                        onChunk = chunkInterceptor,
                        onThought = onThought,
                        onStatusLog = onStatusLog,
                        onRawTraffic = onRawTraffic
                    )
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            val errorDesc = e.message?.ifBlank { null } ?: "${e::class.simpleName ?: "Exception"}: 网络通信异常"
            GeminiChatResult(
                text = chunkBuffer.toString(),
                isSuccess = false,
                errorMessage = errorDesc
            )
        }
    }

    private enum class ServerSideToolOverride {
        AUTO,
        ENABLED,
        DISABLED
    }

    /**
     * 非流式执行纯文本生成推理 (如 MCP 工具、快速总结等)
     */
    suspend fun executeText(
        request: GeminiChatRequest,
        onStatusLog: (String) -> Unit = {},
        onRawTraffic: ((direction: TrafficDirection, url: String, body: String) -> Unit)? = null
    ): GeminiChatResult {
        val promptBytes = request.effectivePrompt.encodeToByteArray().size
        AppLogger.d(TAG, "[执行文本推理] 开始文本推理: model=${request.model.modelName}, historyCount=${request.history.size}, promptBytes=$promptBytes")
        val stringBuilder = StringBuilder()
        var capturedThought: String? = null
        var capturedSig: String? = null

        val result = streamChat(
            request = request,
            onChunk = { stringBuilder.append(it) },
            onThought = { thought, sig ->
                capturedThought = thought
                capturedSig = sig
            },
            onStatusLog = onStatusLog,
            onRawTraffic = onRawTraffic
        )

        val finalResult = result.copy(
            text = stringBuilder.toString(),
            thoughtText = capturedThought ?: result.thoughtText,
            thoughtSignature = capturedSig ?: result.thoughtSignature
        )
        AppLogger.d(TAG, "[执行文本推理] 文本推理完成: model=${request.model.modelName}, isSuccess=${finalResult.isSuccess}, responseBytes=${finalResult.text.encodeToByteArray().size}")
        return finalResult
    }

    /**
     * 执行结构化 JSON 推理生成 (如资产表提取、图元分类)，自动校验并解析为 [JsonObject]
     */
    suspend fun executeStructuredJson(
        request: GeminiChatRequest,
        onStatusLog: (String) -> Unit = {},
        onRawTraffic: ((direction: TrafficDirection, url: String, body: String) -> Unit)? = null
    ): Pair<String, JsonObject?> {
        val promptBytes = request.effectivePrompt.encodeToByteArray().size
        AppLogger.d(TAG, "[执行结构化JSON] 开始结构化JSON推理: model=${request.model.modelName}, historyCount=${request.history.size}, promptBytes=$promptBytes")
        val updatedConfig = request.generationConfig.copy(
            responseMimeType = "application/json"
        )
        val result = executeText(
            request = request.copy(generationConfig = updatedConfig),
            onStatusLog = onStatusLog,
            onRawTraffic = onRawTraffic
        )
        if (!result.isSuccess || result.text.isBlank()) {
            AppLogger.w(TAG, "[执行结构化JSON] 结构化JSON推理失败或为空: model=${request.model.modelName}, isSuccess=${result.isSuccess}")
            return result.text to null
        }
        val cleanText = geminiClient.cleanJson(result.text)
        return try {
            val jsonObject = jsonParser.parseToJsonElement(cleanText).jsonObject
            AppLogger.d(TAG, "[执行结构化JSON] 结构化JSON推理成功: model=${request.model.modelName}, jsonKeys=${jsonObject.keys.size}")
            cleanText to jsonObject
        } catch (_: Exception) {
            AppLogger.w(TAG, "[执行结构化JSON] 结构化JSON解析失败: model=${request.model.modelName}")
            cleanText to null
        }
    }

    /**
     * 附件预处理与 Google File API 上传管道
     */
    private suspend fun processAttachments(
        attachments: List<GeminiChatAttachment>,
        preferCloudUpload: Boolean,
        apiKey: String,
        onStatusLog: (String) -> Unit
    ): List<GeminiChatAttachment> {
        if (attachments.isEmpty()) return emptyList()

        return attachments.map { attach ->
            val bytesSize = attach.bytes?.size?.toLong() ?: 0L
            val isLarge = bytesSize >= CLOUD_UPLOAD_THRESHOLD_BYTES

            if (attach.fileUri != null) {
                // 已有云端 URI，直接复用
                attach.copy(isCloudUploaded = true)
            } else if (preferCloudUpload && isLarge && attach.bytes != null) {
                val sizeMb = ((bytesSize / (1024.0 * 1024.0) * 10).toInt() / 10.0)
                onStatusLog("☁️ 检测到大文件 (${sizeMb}MB)，正在通过 Google File API 同步: ${attach.name}...")
                val uploadedUri = try {
                    cloudAssetManager.getOrUploadFile(
                        displayName = attach.name,
                        fileBytes = attach.bytes,
                        mimeType = attach.mimeType
                    ) { _, status -> onStatusLog("CloudAsset [${attach.name}]: $status") }
                } catch (e: Exception) {
                    AppLogger.w(TAG, "云端附件上传失败，降级为 Base64: ${e.message}")
                    null
                }

                if (uploadedUri != null) {
                    onStatusLog("✅ 附件 [${attach.name}] 云端同步完成")
                    attach.copy(fileUri = uploadedUri, isCloudUploaded = true)
                } else {
                    onStatusLog("⚠️ 附件 [${attach.name}] 云端同步受限，降级 Base64 传输")
                    attach.copy(isCloudUploaded = false)
                }
            } else {
                // 小于 5MB 的普通文件/小图片，坚决不走云端上传，直接保留 bytes 作为 inline 嵌入
                attach.copy(isCloudUploaded = false)
            }
        }
    }

    /**
     * 判断模型版本是否原生默认支持 includeServerSideToolInvocations
     */
    private fun supportsServerSideToolInvocations(modelName: String): Boolean {
        val match = Regex("""gemini-(\d+)""").find(modelName.lowercase()) ?: return false
        val major = match.groupValues.getOrNull(1)?.toIntOrNull() ?: return false
        return major >= 3
    }

    /**
     * generateContent 官方协议流式构建与执行
     */
    private suspend fun executeGenerateContentStream(
        request: GeminiChatRequest,
        onChunk: (String) -> Unit,
        onThought: ((String, String?) -> Unit)?,
        onStatusLog: (String) -> Unit,
        onRawTraffic: ((direction: TrafficDirection, url: String, body: String) -> Unit)?,
        forceIncludeServerSideToolInvocations: Boolean? = null
    ): GeminiChatResult {
        val url = "${request.baseUrl}/v1beta/models/${request.model.modelName}:streamGenerateContent?key=${request.apiKey}&alt=sse"

        val requestJson = buildJsonObject {
            // 1. 官方规范：独立 systemInstruction
            if (!request.systemInstruction.isNullOrBlank()) {
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", request.systemInstruction) })
                    })
                })
            }

            // 2. 组装 contents（历史上下文 + 当前轮次提问与附件）
            put("contents", buildJsonArray {
                // 历史对话多轮
                request.history.forEach { historyItem ->
                    add(buildJsonObject {
                        put("role", historyItem.role)
                        put("parts", buildJsonArray {
                            if (historyItem.text.isNotBlank()) {
                                add(buildJsonObject { put("text", historyItem.text) })
                            }
                            historyItem.attachments.forEach { attach ->
                                addAttachmentPart(attach)
                            }
                            historyItem.functionCalls.forEach { fc ->
                                add(buildJsonObject {
                                    put("functionCall", buildJsonObject {
                                        put("name", fc.name)
                                        val argsElement = runCatching { jsonParser.parseToJsonElement(fc.argsJson) }.getOrElse { buildJsonObject {} }
                                        put("args", if (argsElement is JsonObject) argsElement else buildJsonObject { put("value", argsElement) })
                                    })
                                })
                            }
                            historyItem.functionResults.forEach { fr ->
                                add(buildJsonObject {
                                    put("functionResponse", buildJsonObject {
                                        put("name", fr.name)
                                        val respElement = runCatching { jsonParser.parseToJsonElement(fr.responseJson) }.getOrElse {
                                            buildJsonObject { put("output", JsonPrimitive(fr.responseJson)) }
                                        }
                                        put("response", if (respElement is JsonObject) respElement else buildJsonObject { put("output", respElement) })
                                    })
                                })
                                fr.images.forEach { img -> addFunctionImagePart(img) }
                            }
                        })
                    })
                }

                // 当前轮次用户输入 / 工具反哺
                val hasFunctionResults = request.functionResults.isNotEmpty()
                val currentRole = if (hasFunctionResults && request.effectivePrompt.isBlank()) "function" else "user"
                add(buildJsonObject {
                    put("role", currentRole)
                    put("parts", buildJsonArray {
                        if (request.effectivePrompt.isNotBlank()) {
                            add(buildJsonObject { put("text", request.effectivePrompt) })
                        }
                        request.attachments.forEach { attach ->
                            addAttachmentPart(attach)
                        }
                        request.functionResults.forEach { fr ->
                            add(buildJsonObject {
                                put("functionResponse", buildJsonObject {
                                    put("name", fr.name)
                                    val respElement = runCatching { jsonParser.parseToJsonElement(fr.responseJson) }.getOrElse {
                                        buildJsonObject { put("output", JsonPrimitive(fr.responseJson)) }
                                    }
                                    put("response", if (respElement is JsonObject) respElement else buildJsonObject { put("output", respElement) })
                                })
                            })
                            fr.images.forEach { img -> addFunctionImagePart(img) }
                        }
                    })
                })
            })

            // 3. 官方全量 generationConfig 参数映射
            val genConfig = request.generationConfig
            val genConfigObj = buildJsonObject {
                genConfig.temperature?.let { put("temperature", it) }
                genConfig.topP?.let { put("topP", it) }
                genConfig.topK?.let { put("topK", it) }
                genConfig.candidateCount?.let { put("candidateCount", it) }
                genConfig.maxOutputTokens?.let { put("maxOutputTokens", it) }
                genConfig.responseMimeType?.let { put("responseMimeType", it) }
                genConfig.responseSchema?.let { put("responseSchema", it) }
                genConfig.presencePenalty?.let { put("presencePenalty", it) }
                genConfig.frequencyPenalty?.let { put("frequencyPenalty", it) }
                genConfig.stopSequences?.let { seqs ->
                    put("stopSequences", buildJsonArray { seqs.forEach { add(JsonPrimitive(it)) } })
                }
                genConfig.responseModalities?.let { modalities ->
                    put("responseModalities", buildJsonArray { modalities.forEach { add(JsonPrimitive(it)) } })
                }
                genConfig.speechConfig?.let { put("speechConfig", it) }
                genConfig.thinkingConfig?.let { tc ->
                    put("thinkingConfig", buildJsonObject {
                        tc.thinkingBudget?.let { put("thinkingBudget", it) }
                        tc.thinkingLevel?.let { put("thinkingLevel", it) }
                        // 开启明文思考过程输出 (官方规范: includeThoughts = true 才会推送 thought 部分)
                        put("includeThoughts", true)
                    })
                }
            }
            if (genConfigObj.isNotEmpty()) {
                put("generationConfig", genConfigObj)
            }

            // 4. Tools & ToolConfig
            if (request.tools.isNotEmpty()) {
                val toolsJsonArray = buildJsonArray {
                    request.tools.forEach { t ->
                        t.functionDeclarations?.let { fns ->
                            add(buildJsonObject {
                                put("functionDeclarations", buildJsonArray { fns.forEach { add(it) } })
                            })
                        }
                        t.googleSearch?.let { add(buildJsonObject { put("googleSearch", it) }) }
                        t.codeExecution?.let { add(buildJsonObject { put("codeExecution", it) }) }
                    }
                }
                if (toolsJsonArray.isNotEmpty()) {
                    put("tools", toolsJsonArray)
                    val hasFunctionDeclarations = toolsJsonArray.any {
                        it is JsonObject && it.containsKey("functionDeclarations")
                    }
                    val hasServerSideTools = toolsJsonArray.any {
                        it is JsonObject && (it.containsKey("googleSearch") || it.containsKey("codeExecution") || it.containsKey("urlContext"))
                    }
                    val shouldInclude = forceIncludeServerSideToolInvocations
                        ?: supportsServerSideToolInvocations(request.model.modelName)
                    if (hasFunctionDeclarations && hasServerSideTools && shouldInclude) {
                        put("toolConfig", buildJsonObject {
                            put("includeServerSideToolInvocations", true)
                        })
                    }
                }
            }

            // 5. SafetySettings
            if (request.safetySettings.isNotEmpty()) {
                put("safetySettings", buildJsonArray {
                    request.safetySettings.forEach { ss ->
                        add(buildJsonObject {
                            put("category", ss.category)
                            put("threshold", ss.threshold)
                        })
                    }
                })
            }
        }.toString()

        onStatusLog("📡 [generateContent] 建立流连接 (${request.model.modelName})...")
        val fullTextBuilder = StringBuilder()
        val rawElements = mutableListOf<String>()
        var lastThought: String? = null
        var lastSig: String? = null
        var promptTokens: Int? = null
        var candidatesTokens: Int? = null
        var totalTokens: Int? = null
        var generatedImageData: String? = null
        var generatedImageMime: String? = null
        val startTime = getCurrentTimeMillis()

        return try {
            geminiClient.streamGenerateContent(
                url = url,
                requestBody = requestJson,
                onLog = { onStatusLog(it) },
                onRawData = { element ->
                    rawElements.add(element.toString())
                    if (element is JsonObject) {
                        val errObj = element["error"]?.jsonObject
                        if (errObj != null) {
                            val msg = errObj["message"]?.jsonPrimitive?.contentOrNull ?: "流式传输异常"
                            throw IllegalStateException(msg)
                        }
                    }
                    val (thought, sig) = geminiClient.extractThoughtInfo(element)
                    if (thought != null || sig != null) {
                        lastThought = (lastThought ?: "") + (thought ?: "")
                        if (sig != null) lastSig = sig
                        onThought?.invoke(lastThought, lastSig)
                    }
                    if (element is JsonObject) {
                        val usage = element["usageMetadata"]?.jsonObject
                        if (usage != null) {
                            usage["promptTokenCount"]?.jsonPrimitive?.intOrNull?.let { promptTokens = it }
                            usage["candidatesTokenCount"]?.jsonPrimitive?.intOrNull?.let { candidatesTokens = it }
                            usage["totalTokenCount"]?.jsonPrimitive?.intOrNull?.let { totalTokens = it }
                        }
                    }
                    val imgPair = extractInlineImageData(element)
                    if (imgPair != null) {
                        generatedImageData = imgPair.first
                        generatedImageMime = imgPair.second
                    }
                },
                onChunk = { chunk ->
                    fullTextBuilder.append(chunk)
                    onChunk(chunk)
                },
                onRawTraffic = onRawTraffic
            )

            val durationMs = getCurrentTimeMillis() - startTime
            val resultText = fullTextBuilder.toString()
            val rawCombined = rawElements.joinToString("\n")
            val extractedFunctionCalls = AiToolExecutionDispatcher.extractFunctionCallRecords(rawCombined, resultText)
            if (resultText.isBlank() && lastThought.isNullOrBlank() && extractedFunctionCalls.isEmpty() && generatedImageData == null) {
                return GeminiChatResult(
                    text = "",
                    modelName = request.model.displayName,
                    durationMs = durationMs,
                    isSuccess = false,
                    errorMessage = resolveEmptyReplyErrorMessage("API 失败", rawCombined),
                    rawResponseJson = rawCombined
                )
            }

            GeminiChatResult(
                text = resultText,
                thoughtText = lastThought,
                thoughtSignature = lastSig,
                rawResponseJson = rawCombined,
                modelName = request.model.displayName,
                durationMs = durationMs,
                promptTokens = promptTokens,
                candidatesTokens = candidatesTokens,
                totalTokens = totalTokens ?: if (promptTokens != null || candidatesTokens != null) (promptTokens ?: 0) + (candidatesTokens ?: 0) else null,
                generatedImageData = generatedImageData,
                generatedImageMime = generatedImageMime,
                functionCalls = extractedFunctionCalls,
                isSuccess = true
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            val durationMs = getCurrentTimeMillis() - startTime
            AppLogger.e(TAG, "generateContent 流式执行失败", e)
            val errorDesc = e.message?.ifBlank { null } ?: "${e::class.simpleName ?: "Exception"}: 网络通信异常"
            GeminiChatResult(
                text = fullTextBuilder.toString(),
                modelName = request.model.displayName,
                durationMs = durationMs,
                isSuccess = false,
                errorMessage = errorDesc
            )
        }
    }

    /**
     * Interactions API 官方协议执行
     */
    private suspend fun executeInteractionsStream(
        request: GeminiChatRequest,
        onChunk: (String) -> Unit,
        onThought: ((String, String?) -> Unit)?,
        onStatusLog: (String) -> Unit,
        onRawTraffic: ((direction: TrafficDirection, url: String, body: String) -> Unit)?
    ): GeminiChatResult {
        val url = "${request.baseUrl}/v1beta/interactions?key=${request.apiKey}"

        val requestJson = buildJsonObject {
            // 官方 Interactions 协议核心流式开关：stream = true (Input only. Whether the interaction will be streamed)
            put("stream", true)
            put("model", request.model.modelName)

            // 1. 官方 Interactions 规范：system_instruction 是 interaction-scoped 的，每轮交互均需显式传入以维持人设、输出契约与安全红线
            if (!request.systemInstruction.isNullOrBlank()) {
                put("system_instruction", request.systemInstruction)
            }

            // 2. 链式上下文继承 ID
            if (!request.previousInteractionId.isNullOrBlank()) {
                put("previous_interaction_id", request.previousInteractionId)
            }

            // 3. 官方输入项规范 (input: text / image / document / audio / video / function_result)
            put("input", buildJsonArray {
                if (request.effectivePrompt.isNotBlank()) {
                    add(buildJsonObject {
                        put("type", "text")
                        put("text", request.effectivePrompt)
                    })
                }

                val isToolContinuationTurn = !request.previousInteractionId.isNullOrBlank() &&
                    request.functionResults.isNotEmpty() &&
                    request.effectivePrompt.isBlank()
                if (!isToolContinuationTurn) {
                    request.attachments.forEach { attach ->
                        val targetType = when {
                            attach.mimeType.startsWith("image/") -> "image"
                            attach.mimeType.startsWith("audio/") -> "audio"
                            attach.mimeType.startsWith("video/") -> "video"
                            else -> "document"
                        }
                        add(buildJsonObject {
                            put("type", targetType)
                            if (!attach.fileUri.isNullOrBlank()) {
                                // Google 官方 Interactions API 规范：云端定位字段为 "uri"，严禁使用 "file_uri"
                                put("uri", attach.fileUri)
                            } else if (attach.bytes != null) {
                                put("data", Base64.encode(attach.bytes))
                            }
                            put("mime_type", attach.mimeType)
                        })
                    }
                }

                // 官方 Interactions 规范：function_result input 项
                request.functionResults.forEach { fr ->
                    add(buildJsonObject {
                        put("type", "function_result")
                        if (!fr.callId.isNullOrBlank()) {
                            put("call_id", fr.callId)
                        }
                        put("name", fr.name)
                        val respElement = runCatching { jsonParser.parseToJsonElement(fr.responseJson) }.getOrElse {
                            buildJsonObject { put("output", JsonPrimitive(fr.responseJson)) }
                        }
                        put("result", if (respElement is JsonObject) respElement else buildJsonObject { put("output", respElement) })
                    })
                    // 工具产出的图片以独立 image 项紧跟其 function_result 回传模型 (与用户附件图片项同构，不走文本 JSON)
                    fr.images.forEach { img ->
                        if (img.base64Data.isNotBlank()) {
                            add(buildJsonObject {
                                put("type", "image")
                                put("data", img.base64Data)
                                put("mime_type", img.mimeType)
                            })
                        }
                    }
                }
            })

            // 4. generation_config
            val isImageGenModel = request.model.modelName.contains("image", ignoreCase = true) ||
                request.model.displayName.contains("Nano Banana", ignoreCase = true) ||
                !request.model.supportsThinking

            val genConfig = request.generationConfig
            put("generation_config", buildJsonObject {
                genConfig.temperature?.let { put("temperature", it) }
                genConfig.topP?.let { put("top_p", it) }
                genConfig.topK?.let { put("top_k", it) }
                genConfig.maxOutputTokens?.let { put("max_output_tokens", it) }
                // 生图模型与非思考模型严格禁止注入 thinking_level，防止 Google API 报 400 挂起
                if (!isImageGenModel) {
                    genConfig.thinkingConfig?.thinkingLevel?.let { put("thinking_level", it.lowercase()) }
                    // 开启明文思维链摘要输出 (官方规范: 默认吞掉明文思考, 必须显式 thinking_summaries = "auto")
                    put("thinking_summaries", "auto")
                }
            })

            put("response_modalities", buildJsonArray {
                add(JsonPrimitive("text"))
                if (isImageGenModel) {
                    add(JsonPrimitive("image"))
                }
            })

            // 5. tools 声明 (Google 官方 Interactions 规范: 平铺包含 type="function", name, description, parameters)
            // 注意: Google Interactions API 严格禁止 function 与 google_search 在同一请求中并存 (否则必定触发 400 invalid_request)
            val allFunctions = mutableListOf<JsonObject>()
            var hasGoogleSearch = false
            request.tools.forEach { t ->
                t.functionDeclarations?.forEach { fn ->
                    allFunctions.add(fn)
                }
                if (t.googleSearch != null) {
                    hasGoogleSearch = true
                }
            }

            if (allFunctions.isNotEmpty()) {
                // 优先使用业务系统与项目 Function Calling 工具
                put("tools", buildJsonArray {
                    allFunctions.forEach { fn ->
                        add(buildJsonObject {
                            put("type", "function")
                            fn["name"]?.let { put("name", it) }
                            fn["description"]?.let { put("description", it) }
                            fn["parameters"]?.let { put("parameters", it) }
                        })
                    }
                })
            } else if (hasGoogleSearch) {
                // 仅当没有任何自定义函数工具时，才独立使用 google_search
                put("tools", buildJsonArray {
                    add(buildJsonObject { put("type", "google_search") })
                })
            }
        }.toString()

        onStatusLog("⚡ [Interactions API] 发起流式请求 (${request.model.modelName})...")
        val startTime = getCurrentTimeMillis()
        val fullTextBuilder = StringBuilder()
        var lastThought: String? = null
        var lastSig: String? = null
        var interactionId: String? = null
        var promptTokens: Int? = null
        var candidatesTokens: Int? = null
        var totalTokens: Int? = null
        var rawResponseAggregator: String? = null
        var generatedImageData: String? = null
        var generatedImageMime: String? = null

        return try {
            geminiClient.streamInteraction(
                url = url,
                requestBody = requestJson,
                onLog = { onStatusLog(it) },
                onRawData = { element ->
                    if (element is JsonObject) {
                        val errorObj = element["error"]?.jsonObject
                        if (errorObj != null) {
                            val errorMsg = errorObj["message"]?.jsonPrimitive?.contentOrNull ?: "未知接口错误"
                            val errorCode = errorObj["code"]?.jsonPrimitive?.contentOrNull ?: "error"
                            val status = errorObj["status"]?.jsonPrimitive?.contentOrNull
                            val fullErrorDesc = if (!status.isNullOrBlank() && status != errorCode) {
                                "[$errorCode / $status] $errorMsg"
                            } else {
                                "[$errorCode] $errorMsg"
                            }
                            throw IllegalStateException(fullErrorDesc)
                        }

                        val id = element["id"]?.jsonPrimitive?.contentOrNull
                            ?: element["interaction_id"]?.jsonPrimitive?.contentOrNull
                        if (!id.isNullOrBlank()) {
                            interactionId = id
                        }

                        val usageObj = element["usage_metadata"]?.jsonObject ?: element["usageMetadata"]?.jsonObject
                        if (usageObj != null) {
                            usageObj["input_tokens"]?.jsonPrimitive?.intOrNull?.let { promptTokens = it }
                            usageObj["promptTokenCount"]?.jsonPrimitive?.intOrNull?.let { promptTokens = it }
                            usageObj["output_tokens"]?.jsonPrimitive?.intOrNull?.let { candidatesTokens = it }
                            usageObj["candidatesTokenCount"]?.jsonPrimitive?.intOrNull?.let { candidatesTokens = it }
                            usageObj["total_tokens"]?.jsonPrimitive?.intOrNull?.let { totalTokens = it }
                            usageObj["totalTokenCount"]?.jsonPrimitive?.intOrNull?.let { totalTokens = it }
                        }
                    }

                    val (thought, sig) = geminiClient.extractInteractionThought(element)
                    if (thought != null || sig != null) {
                        if (thought != null) lastThought = (lastThought ?: "") + thought
                        if (sig != null) lastSig = sig
                        onThought?.invoke(lastThought ?: "", lastSig)
                    }

                    val imgPair = extractInlineImageData(element)
                    if (imgPair != null) {
                        generatedImageData = imgPair.first
                        generatedImageMime = imgPair.second
                    }
                },
                onChunk = { chunk ->
                    fullTextBuilder.append(chunk)
                    onChunk(chunk)
                },
                onRawTraffic = { dir, rawUrl, body ->
                    if (dir == TrafficDirection.RESP) {
                        rawResponseAggregator = body
                    }
                    onRawTraffic?.invoke(dir, rawUrl, body)
                }
            )

            val durationMs = getCurrentTimeMillis() - startTime
            val finalExtractedText = fullTextBuilder.toString().ifBlank {
                // 若流式增量未分发文本，兜底使用视图投影器从完整归档中提取
                rawResponseAggregator?.let { ChatPayloadViewProjector.projectDisplayContent(it).text } ?: ""
            }

            if (generatedImageData == null && rawResponseAggregator != null) {
                try {
                    val parsed = jsonParser.parseToJsonElement(rawResponseAggregator)
                    val imgPair = extractInlineImageData(parsed)
                    if (imgPair != null) {
                        generatedImageData = imgPair.first
                        generatedImageMime = imgPair.second
                    }
                } catch (_: Exception) {}
            }

            val extractedFunctionCalls = AiToolExecutionDispatcher.extractFunctionCallRecords(
                rawResponseAggregator ?: "",
                finalExtractedText
            )

            val hasToolCallInResponse = extractedFunctionCalls.isNotEmpty() || (rawResponseAggregator?.let {
                it.contains("\"function_call\"") || it.contains("\"functionCall\"") || it.contains("\"tool_call\"")
            } ?: false)

            if (finalExtractedText.isBlank() && lastThought.isNullOrBlank() && !hasToolCallInResponse && generatedImageData == null) {
                val durationMsErr = getCurrentTimeMillis() - startTime
                return GeminiChatResult(
                    text = "",
                    modelName = request.model.displayName,
                    durationMs = durationMsErr,
                    isSuccess = false,
                    errorMessage = resolveEmptyReplyErrorMessage("Interactions API 失败", rawResponseAggregator),
                    rawResponseJson = rawResponseAggregator ?: "",
                    functionCalls = extractedFunctionCalls
                )
            }

            GeminiChatResult(
                text = finalExtractedText,
                thoughtText = lastThought,
                thoughtSignature = lastSig,
                interactionId = interactionId,
                rawResponseJson = rawResponseAggregator ?: "",
                modelName = request.model.displayName,
                durationMs = durationMs,
                promptTokens = promptTokens,
                candidatesTokens = candidatesTokens,
                totalTokens = totalTokens ?: if (promptTokens != null || candidatesTokens != null) (promptTokens ?: 0) + (candidatesTokens ?: 0) else null,
                generatedImageData = generatedImageData,
                generatedImageMime = generatedImageMime,
                functionCalls = extractedFunctionCalls,
                isSuccess = true
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            val durationMs = getCurrentTimeMillis() - startTime
            AppLogger.e(TAG, "Interactions API 流式执行失败", e)
            val errorDesc = e.message?.ifBlank { null } ?: "${e::class.simpleName ?: "Exception"}: 网络通信异常"
            GeminiChatResult(
                text = fullTextBuilder.toString(),
                modelName = request.model.displayName,
                durationMs = durationMs,
                isSuccess = false,
                errorMessage = errorDesc,
                rawResponseJson = rawResponseAggregator ?: ""
            )
        }
    }

    /**
     * 将附件加入 generateContent 的 Part
     */
    @OptIn(ExperimentalEncodingApi::class)
    private fun JsonArrayBuilder.addAttachmentPart(attach: GeminiChatAttachment) {
        if (!attach.fileUri.isNullOrBlank()) {
            add(buildJsonObject {
                put("fileData", buildJsonObject {
                    put("mimeType", attach.mimeType)
                    put("fileUri", attach.fileUri)
                })
            })
        } else if (attach.bytes != null) {
            add(buildJsonObject {
                put("inlineData", buildJsonObject {
                    put("mimeType", attach.mimeType)
                    put("data", Base64.encode(attach.bytes))
                })
            })
        }
    }

    /**
     * 将工具结果随回传的内联图片加入 generateContent 的 Part (紧跟其 functionResponse part)
     */
    private fun JsonArrayBuilder.addFunctionImagePart(image: GeminiFunctionImage) {
        if (image.base64Data.isBlank()) return
        add(buildJsonObject {
            put("inlineData", buildJsonObject {
                put("mimeType", image.mimeType)
                put("data", image.base64Data)
            })
        })
    }

    /**
     * 深度提取响应 JSON 中的图像载荷
     * 兼容:
     * 1. 传统 generateContent 协议: inlineData / inline_data 包装对象
     * 2. Interactions API 官方协议: delta / step / item 直接包含 data 与 mime_type / mimeType (如 mime_type: "image/jpeg")
     * 3. 嵌套 image 对象: { "image": { "data": "...", "mime_type": "..." } }
     */
    private fun extractInlineImageData(element: JsonElement): Pair<String, String>? {
        if (element !is JsonObject) return null
        fun findInline(obj: JsonObject): Pair<String, String>? {
            // 1. 传统 generateContent: inlineData / inline_data 包装层
            val inline = obj["inlineData"]?.jsonObject ?: obj["inline_data"]?.jsonObject
            if (inline != null) {
                val data = inline["data"]?.jsonPrimitive?.contentOrNull
                val mime = (inline["mimeType"] ?: inline["mime_type"])?.jsonPrimitive?.contentOrNull ?: "image/png"
                if (!data.isNullOrBlank()) return data to mime
            }

            // 2. Interactions API 官方协议: delta / step / content 项直接包含 data 与 mime_type
            val directData = obj["data"]?.jsonPrimitive?.contentOrNull
            val directMime = (obj["mime_type"] ?: obj["mimeType"])?.jsonPrimitive?.contentOrNull
            if (!directData.isNullOrBlank() && directMime?.startsWith("image/") == true) {
                return directData to directMime
            }

            // 3. 嵌套 image 对象: { "image": { "data": "...", ... } }
            val imageObj = obj["image"]?.jsonObject
            if (imageObj != null) {
                val data = imageObj["data"]?.jsonPrimitive?.contentOrNull
                val mime = (imageObj["mime_type"] ?: imageObj["mimeType"])?.jsonPrimitive?.contentOrNull ?: "image/png"
                if (!data.isNullOrBlank()) return data to mime
            }

            for ((_, v) in obj) {
                if (v is JsonObject) {
                    val found = findInline(v)
                    if (found != null) return found
                } else if (v is JsonArray) {
                    for (item in v) {
                        if (item is JsonObject) {
                            val found = findInline(item)
                            if (found != null) return found
                        }
                    }
                }
            }
            return null
        }
        return findInline(element)
    }

    /**
     * 流式连接正常结束但无有效内容时的错误文本 (onRawData 回调抛出的 error 异常会被 GeminiClient 吞掉，
     * 仅能从归档响应体还原服务端错误)：响应体含输入 token 超限特征时改写为 ChatErrorClassifier 可识别的文本
     */
    private fun resolveEmptyReplyErrorMessage(failurePrefix: String, rawResponse: String?): String {
        if (rawResponse.isNullOrBlank() || !InteractionsInputSanitizer.isInputTokenExceeded(null, rawResponse)) {
            return "未收到有效回复内容，请重试"
        }
        val detail = runCatching {
            findServerErrorObject(jsonParser.parseToJsonElement(rawResponse))?.let { errorObj ->
                val code = errorObj["code"]?.jsonPrimitive?.contentOrNull ?: "error"
                val status = errorObj["status"]?.jsonPrimitive?.contentOrNull
                val message = errorObj["message"]?.jsonPrimitive?.contentOrNull ?: errorObj.toString()
                when {
                    !status.isNullOrBlank() && status != code -> "[$code / $status] $message"
                    else -> "[$code] $message"
                }
            } ?: rawResponse
        }.getOrDefault(rawResponse)
        return "输入内容超出模型上下文上限: $failurePrefix: ${detail.take(300)}"
    }

    /**
     * 递归查找响应体中的服务端 error 对象 (兼容单对象与 SSE 多事件聚合数组)
     */
    private fun findServerErrorObject(element: JsonElement): JsonObject? {
        if (element is JsonObject) {
            (element["error"] as? JsonObject)?.let { return it }
            element.values.forEach { value -> findServerErrorObject(value)?.let { return it } }
        } else if (element is JsonArray) {
            element.forEach { item -> findServerErrorObject(item)?.let { return it } }
        }
        return null
    }
}
