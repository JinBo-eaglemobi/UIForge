package com.uiforge.service.assetsheet

import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import kotlinx.serialization.json.*
import com.uiforge.data.TemplateFile
import com.uiforge.data.remote.ApiConfig
import com.uiforge.data.remote.NetworkClient
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.manager.CloudAssetManager
import com.uiforge.manager.ConfigManager
import com.uiforge.manager.PromptManager
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.model.assetsheet.AssetSheetParseResult
import com.uiforge.service.GeminiClient
import com.uiforge.service.ai.GeminiChatEngine
import com.uiforge.service.ai.GeminiChatRequest
import com.uiforge.service.ai.GeminiChatAttachment
import com.uiforge.service.ai.GeminiGenerationConfig
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.getMimeType
import com.uiforge.utils.readLocalFileBytes

/**
 * 纯图 SpriteSheet AI 视觉多模态逆向识别引擎。
 *
 * 当用户未提供任何坐标配置文件时，将原始图集提交给 Gemini 视觉大模型进行全景目标检测，
 * 自动识别图集中散布的各个独立图元组件，推导语义分类与紧致外切坐标，
 * 并自动衔接至 [AssetSheetNormalizer] 进行清洗规范化，物理保存为 detected_coords.json。
 */
object AssetSheetAiDetector {

    private const val TAG = "AssetSheetAiDetector"

    /**
     * 对给定的图集图片执行 AI 视觉目标检测与坐标识别。
     *
     * @param imagePath 本地绝对路径、网络 URL 或 base64 Data URI
     * @param apiKey 可选的 Gemini API Key，缺省时自动从本地配置中读取
     * @param projectName 可选的目标工程名，提供时将坐标 JSON 物理落盘至模板目录
     * @param onProgress 进度与阶段日志回调 (0.0f ~ 1.0f, message)
     * @return 包含画布尺寸与标准化图元列表的解析结果以及原始 JSON 文本
     */
    suspend fun detectAssetSheet(
        imagePath: String,
        apiKey: String? = null,
        projectName: String? = null,
        onProgress: ((progress: Float, message: String) -> Unit)? = null
    ): Pair<AssetSheetParseResult, String> {
        val bgTaskId = "ai_detect_sheet"
        fun reportProgress(progress: Float, message: String) {
            onProgress?.invoke(progress, message)
            BackgroundTaskManager.updateTask(id = bgTaskId, detail = message, progress = progress)
        }

        BackgroundTaskManager.startTask(
            id = bgTaskId,
            title = "AI 识别图集坐标",
            detail = "正在读取图集图片数据...",
            category = BackgroundTaskCategory.AI,
            progress = 0.05f
        )

        try {
            reportProgress(0.05f, "正在读取图集图片数据...")

            // 1. 读取图片字节与 MIME
            val (imageBytes, mimeType) = readImageBytesAndMime(imagePath)
                ?: throw IllegalArgumentException("无法读取指定路径的图片资源: $imagePath")

            reportProgress(0.15f, "正在校验 API 密钥与大模型连接...")

            // 2. 准备 API 密钥
            val configManager = ConfigManager()
            val effectiveApiKey = apiKey?.ifBlank { null }
                ?: configManager.loadKey("GEMINI_API_KEY")
                ?: configManager.loadGlobalGeminiKey()
                ?: throw IllegalStateException("未检测到有效的 Gemini API Key，请在应用设置中配置或在入参中提供")

            // 3. 准备提示词与上下文
            val storage = LocalFileStorage()
            val promptManager = PromptManager(storage)
            val basePrompt = try {
                promptManager.getPrompt(com.uiforge.model.prompt.PromptKey.DETECT_ASSET_SHEET_COORDS)
            } catch (_: Exception) {
                promptManager.getDefaultResourcePrompt(com.uiforge.model.prompt.PromptKey.DETECT_ASSET_SHEET_COORDS)
            }

            reportProgress(0.25f, "正在准备图集多模态资产与云端分析环境...")

            val fileName = imagePath.substringAfterLast("/").substringAfterLast("\\").ifBlank { "sprite_sheet.png" }
            val chatEngine = GeminiChatEngine(configManager = configManager)

            val request = GeminiChatRequest(
                apiKey = effectiveApiKey,
                prompt = basePrompt,
                attachments = listOf(
                    GeminiChatAttachment(
                        name = fileName,
                        localUri = imagePath,
                        bytes = imageBytes,
                        mimeType = mimeType
                    )
                ),
                preferCloudUpload = true,
                generationConfig = GeminiGenerationConfig(
                    responseMimeType = "application/json",
                    temperature = 0.2
                )
            )

            reportProgress(0.45f, "📡 正在请求 Gemini 视觉大模型执行图元目标检测与坐标识别...")

            val rawText = try {
                val result = chatEngine.executeChat(
                    request = request,
                    onChunk = { _ -> reportProgress(0.60f, "模型正在分析生成坐标...") }
                )
                result.text.trim()
            } catch (e: Exception) {
                AppLogger.e(TAG, "Gemini 目标检测通信失败", e)
                throw IllegalStateException("AI 视觉目标检测通信失败: ${e.message}", e)
            }

            if (rawText.isBlank()) {
                throw IllegalStateException("Gemini 视觉大模型返回了空响应")
            }

            reportProgress(0.80f, "正在清洗与结构化自适应提取图元数据...")
            val geminiClient = GeminiClient()
            val cleanJson = geminiClient.cleanJson(rawText)

            // 5. 调用自适应解析引擎进行标准化清洗与自愈
            val parseResult = AssetSheetNormalizer.normalizeJsonOffline(cleanJson)
            if (parseResult.items.isEmpty()) {
                throw IllegalStateException("AI 识别完成但未能提取出任何有效图元，原始输出: ${cleanJson.take(200)}")
            }

            reportProgress(0.90f, "已识别出 ${parseResult.items.size} 个图元组件，正在持久化归档...")

            // 6. 物理落盘留痕
            if (!projectName.isNullOrBlank()) {
                try {
                    val sanitizedName = projectName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    val targetDir = TemplateFile("templates/$sanitizedName")
                    if (targetDir.exists()) {
                        TemplateFile("templates/$sanitizedName/detected_coords.json").writeBytes(cleanJson.encodeToByteArray())
                        AppLogger.i(TAG, "已将 AI 识别坐标保存到工程目录: templates/$sanitizedName/detected_coords.json")
                    }
                } catch (e: Exception) {
                    AppLogger.w(TAG, "保存 detected_coords.json 失败: ${e.message}")
                }
            }

            reportProgress(1.0f, "✅ AI 视觉识别完成！成功捕获 ${parseResult.items.size} 个图元")
            BackgroundTaskManager.completeTask(bgTaskId, "成功捕获 ${parseResult.items.size} 个图元")
            return Pair(parseResult, cleanJson)
        } catch (e: kotlinx.coroutines.CancellationException) {
            BackgroundTaskManager.cancelTask(bgTaskId, "已取消图集识别")
            throw e
        } catch (t: Throwable) {
            BackgroundTaskManager.failTask(bgTaskId, t.message ?: "AI 识别图集坐标失败")
            throw t
        }
    }

    /**
     * 辅助函数：根据路径模式读取图片原始字节与 MIME 类型
     */
    private suspend fun readImageBytesAndMime(uri: String): Pair<ByteArray, String>? {
        return when {
            uri.startsWith("http://", ignoreCase = true) || uri.startsWith("https://", ignoreCase = true) -> {
                val client = NetworkClient.shared
                val response = client.get(uri)
                val bytes = response.readRawBytes()
                val mime = response.headers[io.ktor.http.HttpHeaders.ContentType] ?: getMimeType(uri)
                bytes to mime
            }
            uri.startsWith("data:image", ignoreCase = true) -> {
                val b64 = if (uri.contains(",")) uri.substringAfter(",") else uri
                val decoded = kotlin.io.encoding.Base64.decode(b64)
                val inferredMime = if (uri.contains(";")) uri.substringBefore(";").removePrefix("data:") else "image/png"
                decoded to inferredMime
            }
            else -> {
                val fileBytes = readLocalFileBytes(uri) ?: return null
                val fileMime = getMimeType(uri)
                fileBytes to fileMime
            }
        }
    }
}
