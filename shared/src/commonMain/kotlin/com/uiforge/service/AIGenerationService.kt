package com.uiforge.service

import kotlinx.coroutines.*
import com.uiforge.data.remote.ApiConfig
import com.uiforge.manager.CloudAssetManager
import com.uiforge.manager.ConfigManager
import com.uiforge.manager.PromptManager
import com.uiforge.manager.ScriptManager
import com.uiforge.model.ai.AiModelInfo
import com.uiforge.model.api.ChatMessage
import com.uiforge.model.chat.TrafficDirection
import com.uiforge.model.prompt.PromptKey
import com.uiforge.service.ai.GeminiChatEngine
import com.uiforge.service.ai.GeminiChatRequest
import com.uiforge.service.ai.GeminiChatHistoryItem
import com.uiforge.service.ai.GeminiGenerationConfig
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import kotlin.time.Duration.Companion.milliseconds

/**
 * AI 生成服务类（门面），已有接入AI GeminiImageGenerator。
 */
class AIGenerationService(
    private val storage: LocalFileStorage,
    private val cloudAssetManager: CloudAssetManager,
    private val configManager: ConfigManager
) {
    private val TAG = "AIGenerationService"

    // 初始化管理器 (使用传入的 storage)
    val promptManager = PromptManager(storage)
    private val scriptManager = ScriptManager(storage)

    /** 专职负责本地离线图像处理与透明抠图的本地服务 */
    val localMattingService = LocalMattingService(storage, scriptManager)

    private val geminiClient = GeminiClient()
    private val chatEngine = GeminiChatEngine(
        geminiClient = geminiClient,
        configManager = configManager,
        cloudAssetManager = cloudAssetManager
    )
    private val geminiGenerator = GeminiImageGenerator(cloudAssetManager, promptManager, geminiClient)

    /**
     * 内部辅助方法：同步将日志发送到 UI 回调和磁盘日志系统。
     */
    private fun syncLog(message: String, onLog: (String) -> Unit) {
        onLog(message)
        AppLogger.i(TAG, message)
    }

    /**
     * 核心生图方法，根据选中的 [AiModelInfo] 自动路由 Native Gemini 生成逻辑。
     * 支持从设置中读取默认生图数量，并自动拆分为并发批次请求（单次上限 4 张）。
     *
     * @param model 使用的 AI 模型。
     * @param blockType 块类型（用于 Prompt 生成）。
     * @param userPrompt 用户输入的原始提示词。
     * @param apiKey API 密钥。
     * @param maxRetries 最大重试次数。
     * @param targetWidth 目标宽度（可选）。
     * @param targetHeight 目标高度（可选）。
     * @param isPng 是否生成 PNG 格式。
     * @param imageSize 图像尺寸（如 "1k"）。
     * @param style 图像风格。
     * @param referenceImageUri 参考图 URI（可选）。
     * @param isVertexAI 是否使用 Vertex AI 环境。
     * @param onLog 日志输出回调。
     * @param onImageGenerated 每生成一张图片的回调。
     * @return 生成的图片 URI 列表。
     */
    suspend fun generateImages(
        model: AiModelInfo,
        blockType: String,
        userPrompt: String,
        apiKey: String = "",
        maxRetries: Int = 3,
        targetWidth: Float? = null,
        targetHeight: Float? = null,
        isPng: Boolean = false,
        imageSize: String = "1k",
        style: String = "",
        referenceImageUri: String? = null,
        referenceImageUris: List<String> = emptyList(),
        aspectRatioOverride: String? = null,
        editMode: String? = null,
        isVertexAI: Boolean = false,
        generationCount: Int? = null,
        thinkingConfigJson: kotlinx.serialization.json.JsonObject? = null,
        previousInteractionId: String? = null,
        onLog: (String) -> Unit = {},
        onImageGenerated: (String) -> Unit = {},
        onRawTraffic: ((TrafficDirection, String, String) -> Unit)? = null,
        onResult: ((com.uiforge.service.ai.UnifiedAiResult) -> Unit)? = null
    ): List<String> = coroutineScope {
        // 优先使用传入的会话级数量，若无则从配置中读取总数量，默认为 4
        val configCountStr = configManager.loadKey("IMAGE_GEN_COUNT") ?: "4"
        val totalCount = generationCount ?: (configCountStr.toIntOrNull() ?: 4)

        // 原生 Gemini 多模态模型单次 API 请求生成 1 张，通过并发批次满足多张需求
        val maxBatchSize = 1

        // 计算批次
        val batchCounts = mutableListOf<Int>()
        var remaining = totalCount
        while (remaining > 0) {
            val nextBatch = if (remaining > maxBatchSize) maxBatchSize else remaining
            batchCounts.add(nextBatch)
            remaining -= nextBatch
        }

        AppLogger.i(TAG, "[生成图像] 开始生成图像: model=${model.modelName}, blockType=$blockType, totalCount=$totalCount, batchCount=${batchCounts.size}")
        syncLog("🚀 开始生图任务: 模型 ${model.displayName}, 总数 $totalCount, 拆分为 ${batchCounts.size} 个批次", onLog)

        // 并发执行批次
        val deferredResults = batchCounts.mapIndexed { index, batchSize ->
            async {
                val batchTag = if (batchCounts.size > 1) "[批次 ${index + 1}/${batchSize}张]" else ""
                val params = BaseImageGenerator.GenParams(
                    blockType = blockType,
                    userPrompt = userPrompt,
                    count = batchSize,
                    apiKey = apiKey,
                    targetWidth = targetWidth,
                    targetHeight = targetHeight,
                    isPng = isPng,
                    imageSize = imageSize,
                    style = style,
                    referenceImageUri = referenceImageUri,
                    referenceImageUris = referenceImageUris,
                    aspectRatioOverride = aspectRatioOverride,
                    editMode = editMode,
                    isVertexAI = isVertexAI,
                    thinkingConfigJson = thinkingConfigJson,
                    previousInteractionId = previousInteractionId
                )

                var lastException: Exception? = null
                for (attempt in 0..maxRetries) {
                    try {
                        if (attempt > 0) {
                            syncLog("⚠️ $batchTag 重试中 (${attempt + 1})...", onLog)
                        }

                        val results = geminiGenerator.generate(
                            model = model.modelName,
                            params = params,
                            onLog = onLog,
                            onImageGenerated = { onImageGenerated(it) },
                            onRawTraffic = onRawTraffic,
                            onResult = onResult
                        )
                        return@async results
                    } catch (e: Exception) {
                        lastException = e
                        syncLog("❌ $batchTag 请求异常: ${e.message}", onLog)
                        if (attempt < maxRetries) delay((1000L * (attempt + 1)).milliseconds)
                    }
                }
                throw lastException ?: Exception("生图未知错误")
            }
        }

        // 等待所有批次完成并汇总结果
        val results = deferredResults.awaitAll().flatten()
        AppLogger.i(TAG, "[生成图像] 图像生成完成: model=${model.modelName}, generatedCount=${results.size}")
        results
    }

    /**
     * 架构解耦转接：调用专职本地抠图服务 [LocalMattingService] 执行离线透明去背 (rembg/pillow)。
     *
     * 遵循关注点分离规范，底层实现已迁移至独立的 [LocalMattingService]，建议后续直接注入或调用该服务。
     */
    suspend fun removeBackgroundLocal(
        imageBytes: ByteArray,
        onLog: (String) -> Unit = {}
    ): ByteArray? {
        AppLogger.i(TAG, "[离线去背] 触发本地离线抠图: imageBytesSize=${imageBytes.size}")
        val result = localMattingService.removeBackground(imageBytes, onLog)
        AppLogger.i(TAG, "[离线去背] 本地离线抠图结束: success=${result != null}, outputBytesSize=${result?.size ?: 0}")
        return result
    }

    /**
     * 使用 AI 优化用户的生图提示词 (流式请求)。
     *
     * @param originalPrompt 原始提示词。
     * @param apiKey API 密钥。
     * @param maxRetries 最大重试次数。
     * @param history 对话历史记录。
     * @param onLog 日志输出回调。
     * @param onChunk 解析结果的流式片段回调。
     * @return 优化后的提示词字符串。
     */
    suspend fun optimizePrompt(
        originalPrompt: String,
        apiKey: String,
        maxRetries: Int = 3,
        history: List<ChatMessage> = emptyList(),
        onLog: (String) -> Unit = {},
        onChunk: (String) -> Unit = {},
        onRawTraffic: ((direction: TrafficDirection, url: String, body: String) -> Unit)? = null
    ): String {
        if (apiKey.isBlank()) throw Exception("API 密钥缺失")
        val url = ApiConfig.getStreamGenerateContentEndpoint(apiKey)

        val promptTemplate = promptManager.getPrompt(PromptKey.AI_OPTIMIZE_PROMPT)
        val fullPrompt = promptTemplate.replace("{0}", originalPrompt)

        val historyItems = history.map { msg ->
            GeminiChatHistoryItem(role = msg.role, text = msg.text)
        }

        val request = GeminiChatRequest(
            apiKey = apiKey,
            prompt = fullPrompt,
            history = historyItems,
            generationConfig = GeminiGenerationConfig(temperature = 0.7)
        )

        var lastException: Exception? = null
        for (attempt in 0..maxRetries) {
            try {
                if (attempt > 0) {
                    syncLog("⚠️ 提示词优化重试中 (${attempt + 1})...", onLog)
                }
                val result = chatEngine.executeChat(
                    request = request,
                    onChunk = { chunk -> onChunk(chunk) },
                    onRawTraffic = onRawTraffic
                )
                val finalString = result.text.trim()
                if (finalString.isEmpty()) throw Exception("优化响应为空")
                return finalString
            } catch (e: Exception) {
                lastException = e
                if (attempt < maxRetries) delay((1000L * (attempt + 1)).milliseconds)
            }
        }
        throw lastException ?: Exception("优化未知错误")
    }
}
