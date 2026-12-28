package com.uiforge.service.job

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.uiforge.getCurrentTimeMillis
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.manager.CloudAssetManager
import com.uiforge.manager.ConfigManager
import com.uiforge.model.ai.AiModelInfo
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.service.AIGenerationService
import com.uiforge.service.LocalMattingService
import com.uiforge.service.mcp.McpUiActionPipeline
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.SecretRedactor
import com.uiforge.utils.decodeImageSize
import com.uiforge.utils.getImageSize
import com.uiforge.utils.readLocalFileBytes
import com.uiforge.utils.rescaleImageBytes
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * 异步生图任务中枢 (Image Job Manager)
 *
 * 全局单例管理 AI 异步文生图作业的提交、后台协程调度、实时进度追踪与结果获取。
 */
object ImageJobManager {

    private const val TAG = "ImageJobManager"
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val mutex = Mutex()
    private val jobs = mutableMapOf<String, ImageJobRecord>()

    /**
     * 提交一个新的异步生图任务
     *
     * @return 返回生成的全局唯一 jobId
     */
    fun submitJob(
        prompt: String,
        projectName: String,
        aspectRatio: String,
        targetWidth: Float,
        targetHeight: Float,
        isPng: Boolean,
        targetModel: AiModelInfo,
        effectiveModelName: String,
        apiKey: String,
        customSubPath: String,
        customFileName: String?,
        addToView: Boolean,
        storage: LocalFileStorage = LocalFileStorage(),
        referenceImagePaths: List<String> = emptyList(),
        imageSize: String = "1k",
        style: String = "",
        editMode: String? = null,
        previousInteractionId: String? = null,
        hasExplicitTargetSize: Boolean = false
    ): String {
        val randomSuffix = Random.nextInt(100000, 999999)
        val jobId = "img_job_${getCurrentTimeMillis()}_$randomSuffix"

        val initialRecord = ImageJobRecord(
            jobId = jobId,
            prompt = prompt,
            projectName = projectName,
            status = ImageJobStatus.RUNNING,
            progress = 0.05f,
            statusMessage = "任务已提交，准备启动生图模型...",
            width = targetWidth,
            height = targetHeight
        )

        scope.launch {
            mutex.withLock {
                cleanupOldJobsLocked()
                jobs[jobId] = initialRecord
            }

            executeJobInternal(
                jobId = jobId,
                prompt = prompt,
                projectName = projectName,
                aspectRatio = aspectRatio,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                isPng = isPng,
                targetModel = targetModel,
                effectiveModelName = effectiveModelName,
                apiKey = apiKey,
                customSubPath = customSubPath,
                customFileName = customFileName,
                addToView = addToView,
                storage = storage,
                referenceImagePaths = referenceImagePaths,
                imageSize = imageSize,
                style = style,
                editMode = editMode,
                previousInteractionId = previousInteractionId,
                hasExplicitTargetSize = hasExplicitTargetSize
            )
        }

        return jobId
    }

    /**
     * 获取指定生图任务的当前最新记录
     */
    suspend fun getJob(jobId: String): ImageJobRecord? {
        return mutex.withLock { jobs[jobId] }
    }

    /**
     * 同步等待指定生图任务到达终态（SUCCESS / FAILED）
     *
     * 遵循三级可配置规范：调用端入参可覆盖 + 出厂默认值 + 物理安全夹具（超时上限 300s），
     * 供 [com.uiforge.service.tool.shared.GenerateImageTool] 的 waitSeconds 同步语义与
     * UI Studio Agent 生图轮直调链路使用。
     *
     * @param jobId 任务唯一标识
     * @param timeoutSeconds 最长等待秒数（出厂默认 120s，物理夹具钳制在 5~300s 区间）
     * @param pollIntervalMs 轮询间隔毫秒数
     * @return 终态任务记录（SUCCESS 或 FAILED）
     * @throws IllegalStateException 等待超时或任务记录丢失时抛出
     */
    suspend fun awaitJobCompleted(
        jobId: String,
        timeoutSeconds: Int = 120,
        pollIntervalMs: Long = 500L
    ): ImageJobRecord {
        // 物理安全夹具：防止外部误配置引发无限等待死锁
        val clampedTimeoutSeconds = timeoutSeconds.coerceIn(5, 300)
        val deadline = getCurrentTimeMillis() + clampedTimeoutSeconds * 1000L

        var registrationTolerated = false
        while (getCurrentTimeMillis() < deadline) {
            var record = getJob(jobId)
            // submitJob 的记录注册发生在独立协程内，首轮未命中时容忍短暂的注册竞态窗口
            if (record == null && !registrationTolerated) {
                registrationTolerated = true
                record = awaitJobRegistration(jobId)
            }
            if (record == null) {
                // 任务记录可能被清理策略回收，视为异常终态
                throw IllegalStateException("生图任务记录不存在或已被清理: $jobId")
            }
            if (record.status == ImageJobStatus.SUCCESS || record.status == ImageJobStatus.FAILED) {
                return record
            }
            delay(pollIntervalMs)
        }
        throw IllegalStateException("等待生图任务完成超时（${clampedTimeoutSeconds}s）: $jobId")
    }

    /**
     * 等待任务记录完成注册（容忍 submitJob 的注册竞态）
     *
     * @param maxWaitMs 最长等待毫秒数，每 50ms 重试一次
     * @return 窗口内出现的任务记录；超时仍不可见则返回 null
     */
    private suspend fun awaitJobRegistration(jobId: String, maxWaitMs: Long = 3000L): ImageJobRecord? {
        val deadline = getCurrentTimeMillis() + maxWaitMs
        while (true) {
            getJob(jobId)?.let { return it }
            if (getCurrentTimeMillis() >= deadline) return null
            delay(50L)
        }
    }

    private suspend fun updateJob(jobId: String, transform: (ImageJobRecord) -> ImageJobRecord) {
        mutex.withLock {
            val existing = jobs[jobId] ?: return@withLock
            jobs[jobId] = transform(existing)
        }
    }

    private suspend fun executeJobInternal(
        jobId: String,
        prompt: String,
        projectName: String,
        aspectRatio: String,
        targetWidth: Float,
        targetHeight: Float,
        isPng: Boolean,
        targetModel: AiModelInfo,
        effectiveModelName: String,
        apiKey: String,
        customSubPath: String,
        customFileName: String?,
        addToView: Boolean,
        storage: LocalFileStorage,
        referenceImagePaths: List<String> = emptyList(),
        imageSize: String = "1k",
        style: String = "",
        editMode: String? = null,
        previousInteractionId: String? = null,
        hasExplicitTargetSize: Boolean = false
    ) {
        val configManager = ConfigManager()
        val cloudAssetManager = CloudAssetManager(configManager)
        val aiService = AIGenerationService(storage, cloudAssetManager, configManager)
        val mattingService = LocalMattingService(storage)
        val bgTaskId = "img_job_$jobId"
        var bgTaskTerminalReported = false

        BackgroundTaskManager.startTask(
            id = bgTaskId,
            title = "AI 生成图片",
            detail = "正在初始化生图请求，调用模型: ${targetModel.displayName}...",
            category = BackgroundTaskCategory.AI,
            progress = 0.15f
        )

        try {
            updateJob(jobId) {
                it.copy(
                    status = ImageJobStatus.RUNNING,
                    progress = 0.15f,
                    statusMessage = "正在初始化生图请求，调用模型: ${targetModel.displayName}..."
                )
            }

            var rawResultUri: String? = null
            var capturedInteractionId: String? = null
            val aspectRatioOverride = aspectRatio.takeIf { it.isNotBlank() && !it.equals("auto", ignoreCase = true) }
            try {
                updateJob(jobId) {
                    it.copy(progress = 0.35f, statusMessage = "正在通过 AI 模型生成图像...")
                }
                BackgroundTaskManager.updateTask(
                    id = bgTaskId,
                    detail = "正在通过 AI 模型生成图像...",
                    progress = 0.45f
                )

                aiService.generateImages(
                    model = targetModel,
                    blockType = "IMAGE",
                    userPrompt = prompt,
                    apiKey = apiKey,
                    targetWidth = targetWidth,
                    targetHeight = targetHeight,
                    isPng = isPng,
                    imageSize = imageSize,
                    style = style,
                    referenceImageUris = referenceImagePaths,
                    aspectRatioOverride = aspectRatioOverride,
                    editMode = editMode,
                    generationCount = 1,
                    previousInteractionId = previousInteractionId,
                    onLog = { logMsg ->
                        // 上游日志可能内嵌请求 URL，落任务状态与后台任务详情前统一脱敏并截断
                        val safeLogMsg = SecretRedactor.redact(logMsg).take(300)
                        scope.launch {
                            updateJob(jobId) { it.copy(progress = 0.5f, statusMessage = safeLogMsg) }
                            BackgroundTaskManager.updateTask(id = bgTaskId, detail = safeLogMsg)
                        }
                    },
                    onImageGenerated = { rawResultUri = it },
                    onResult = { result ->
                        if (!result.interactionId.isNullOrBlank()) {
                            capturedInteractionId = result.interactionId
                        }
                    }
                )
            } catch (e: Exception) {
                AppLogger.e(TAG, "文生图后台执行失败, jobId=$jobId", e)
                val errMsg = "AI 模型生图失败: ${e.message}"
                updateJob(jobId) {
                    it.copy(
                        status = ImageJobStatus.FAILED,
                        errorMessage = errMsg,
                        completedAt = getCurrentTimeMillis()
                    )
                }
                BackgroundTaskManager.failTask(id = bgTaskId, errorDetail = errMsg)
                bgTaskTerminalReported = true
                return
            }

            val finalRaw = rawResultUri
            if (finalRaw.isNullOrBlank()) {
                val errMsg = "AI 生图服务未返回有效图像数据"
                updateJob(jobId) {
                    it.copy(
                        status = ImageJobStatus.FAILED,
                        errorMessage = errMsg,
                        completedAt = getCurrentTimeMillis()
                    )
                }
                BackgroundTaskManager.failTask(id = bgTaskId, errorDetail = errMsg)
                bgTaskTerminalReported = true
                return
            }

            @OptIn(ExperimentalEncodingApi::class)
            val initialBytes = if (finalRaw.startsWith("data:image")) {
                val pureB64 = if (finalRaw.contains(",")) finalRaw.substringAfter(",") else finalRaw
                Base64.decode(pureB64)
            } else {
                readLocalFileBytes(finalRaw)
            }

            if (initialBytes == null) {
                val errMsg = "无法解析生成的图像字节数据"
                updateJob(jobId) {
                    it.copy(
                        status = ImageJobStatus.FAILED,
                        errorMessage = errMsg,
                        completedAt = getCurrentTimeMillis()
                    )
                }
                BackgroundTaskManager.failTask(id = bgTaskId, errorDetail = errMsg)
                bgTaskTerminalReported = true
                return
            }

            val normalizedBytes = normalizeGeneratedImageSize(
                initialBytes = initialBytes,
                referenceImagePaths = referenceImagePaths,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                hasExplicitTargetSize = hasExplicitTargetSize,
                editMode = editMode,
                isPng = isPng,
                jobId = jobId,
                bgTaskId = bgTaskId
            )

            val processedBytes = if (isPng) {
                updateJob(jobId) {
                    it.copy(progress = 0.75f, statusMessage = "正在执行本地 AI 透明抠图去背...")
                }
                BackgroundTaskManager.updateTask(
                    id = bgTaskId,
                    detail = "正在执行本地 AI 透明抠图去背...",
                    progress = 0.75f
                )
                try {
                    mattingService.removeBackground(normalizedBytes) ?: normalizedBytes
                } catch (e: Throwable) {
                    AppLogger.w(TAG, "透明抠图去背失败，保留原始图片, jobId=$jobId", e)
                    normalizedBytes
                }
            } else {
                normalizedBytes
            }

            val ext = if (isPng) "png" else "jpg"
            var savedRelativePath: String? = null

            // 若调用方显式指定了 customFileName，则持久化落盘至 assets/image/
            if (!customFileName.isNullOrBlank()) {
                updateJob(jobId) {
                    it.copy(progress = 0.9f, statusMessage = "正在保存图片至项目素材库...")
                }
                BackgroundTaskManager.updateTask(
                    id = bgTaskId,
                    detail = "正在保存图片至项目素材库...",
                    progress = 0.95f
                )
                val cleanFileName = if (customFileName.endsWith(".$ext", ignoreCase = true)) customFileName else "$customFileName.$ext"
                val targetRelDir = if (customSubPath.isBlank()) {
                    "templates/$projectName/assets/image"
                } else {
                    "templates/$projectName/assets/image/$customSubPath"
                }
                val targetFullPath = "$targetRelDir/$cleanFileName"

                savedRelativePath = try {
                    storage.saveBytesToFile(targetFullPath, processedBytes)
                } catch (e: Exception) {
                    AppLogger.e(TAG, "保存资产至素材库失败: $targetFullPath", e)
                    null
                }

                if (savedRelativePath != null) {
                    try {
                        McpUiActionPipeline.getActiveUiStudioViewModel()?.assetLibrary?.refreshAssetLibrary()
                    } catch (e: Throwable) {
                        AppLogger.w(TAG, "刷新素材库失败", e)
                    }
                }
            }

            // 若指定了 addToView
            if (addToView && savedRelativePath != null) {
                try {
                    val studioVm = McpUiActionPipeline.getActiveUiStudioViewModel()
                    if (studioVm != null) {
                        val blockName = customFileName?.ifBlank { "ai_img_${getCurrentTimeMillis()}" } ?: "ai_img_${getCurrentTimeMillis()}"
                        studioVm.assetLibrary.addChatImageToCurrentView(
                            imageBytes = processedBytes,
                            fileName = blockName,
                            width = targetWidth,
                            height = targetHeight,
                            subPath = customSubPath,
                            isPng = isPng
                        )
                    }
                } catch (e: Throwable) {
                    AppLogger.w(TAG, "添加图元到当前页面失败", e)
                }
            }

            @OptIn(ExperimentalEncodingApi::class)
            val returnBase64 = Base64.encode(processedBytes)
            val mimeType = if (isPng) "image/png" else "image/jpeg"
            val dataUri = "data:$mimeType;base64,$returnBase64"
            val finalSize = decodeImageSize(processedBytes) ?: decodeImageSize(normalizedBytes)

            updateJob(jobId) {
                it.copy(
                    status = ImageJobStatus.SUCCESS,
                    progress = 1.0f,
                    statusMessage = "生图成功完成",
                    base64Data = returnBase64,
                    mimeType = mimeType,
                    imageUri = dataUri,
                    savedRelativePath = savedRelativePath,
                    width = finalSize?.first?.toFloat() ?: it.width,
                    height = finalSize?.second?.toFloat() ?: it.height,
                    interactionId = capturedInteractionId,
                    completedAt = getCurrentTimeMillis()
                )
            }
            BackgroundTaskManager.completeTask(id = bgTaskId, detail = "生图成功完成")
            bgTaskTerminalReported = true
            AppLogger.i(TAG, "文生图任务成功完成, jobId=$jobId")
        } catch (t: Throwable) {
            if (!bgTaskTerminalReported) {
                BackgroundTaskManager.failTask(id = bgTaskId, errorDetail = t.message ?: "生图任务异常")
                bgTaskTerminalReported = true
            }
            throw t
        } finally {
            if (!bgTaskTerminalReported) {
                BackgroundTaskManager.failTask(id = bgTaskId, errorDetail = "生图任务意外终止")
            }
        }
    }

    /**
     * 规范化生图产物尺寸
     *
     * 依据显式目标尺寸、EDIT整图编辑参考图或普通模式参考图三级策略对大模型输出的高清大图进行自适应限幅或等比适配。
     */
    private suspend fun normalizeGeneratedImageSize(
        initialBytes: ByteArray,
        referenceImagePaths: List<String>,
        targetWidth: Float,
        targetHeight: Float,
        hasExplicitTargetSize: Boolean,
        editMode: String?,
        isPng: Boolean,
        jobId: String,
        bgTaskId: String
    ): ByteArray {
        val (genW, genH) = decodeImageSize(initialBytes) ?: return initialBytes
        if (genW <= 0 || genH <= 0) return initialBytes

        var outW = genW
        var outH = genH
        var reason = ""

        if (hasExplicitTargetSize && targetWidth > 0f && targetHeight > 0f) {
            val genAspect = genW.toFloat() / genH
            val targetAspect = targetWidth / targetHeight
            if (abs(genAspect / targetAspect - 1f) <= 0.05f) {
                outW = targetWidth.roundToInt().coerceAtLeast(1)
                outH = targetHeight.roundToInt().coerceAtLeast(1)
                reason = "显式目标尺寸对齐"
            } else {
                val scale = minOf(targetWidth / genW, targetHeight / genH)
                outW = (genW * scale).roundToInt().coerceAtLeast(1)
                outH = (genH * scale).roundToInt().coerceAtLeast(1)
                reason = "显式目标框等比适配"
            }
        } else if (editMode?.trim()?.equals("EDIT", ignoreCase = true) == true && referenceImagePaths.isNotEmpty()) {
            val refSize = try {
                getImageSize(referenceImagePaths.first())
            } catch (e: Throwable) {
                AppLogger.w(TAG, "读取参考图尺寸失败, jobId=$jobId", e)
                null
            }
            if (refSize != null && refSize.first > 0 && refSize.second > 0) {
                val (refW, refH) = refSize
                val genAspect = genW.toFloat() / genH
                val refAspect = refW.toFloat() / refH
                if (abs(genAspect / refAspect - 1f) <= 0.05f) {
                    outW = refW
                    outH = refH
                    reason = "EDIT参考图对齐"
                } else {
                    val scale = minOf(refW.toFloat() / genW, refH.toFloat() / genH)
                    outW = (genW * scale).roundToInt().coerceAtLeast(1)
                    outH = (genH * scale).roundToInt().coerceAtLeast(1)
                    reason = "EDIT参考框等比适配"
                }
            } else {
                return initialBytes
            }
        } else if (referenceImagePaths.isNotEmpty()) {
            val refSize = try {
                getImageSize(referenceImagePaths.first())
            } catch (e: Throwable) {
                AppLogger.w(TAG, "读取参考图尺寸失败, jobId=$jobId", e)
                null
            }
            if (refSize != null && refSize.first > 0 && refSize.second > 0) {
                val (refW, refH) = refSize
                val scale = minOf(refW.toFloat() / genW, refH.toFloat() / genH, 1.0f)
                if (scale < 1.0f) {
                    outW = (genW * scale).roundToInt().coerceAtLeast(1)
                    outH = (genH * scale).roundToInt().coerceAtLeast(1)
                    reason = "参考图等比限幅"
                } else {
                    return initialBytes
                }
            } else {
                return initialBytes
            }
        } else {
            return initialBytes
        }

        if (outW == genW && outH == genH) {
            return initialBytes
        }

        return try {
            val rescaledBytes = rescaleImageBytes(initialBytes, outW, outH, isPng = isPng)
            if (rescaledBytes != null) {
                val msg = "正在规范化生图尺寸: ${genW}×${genH} -> ${outW}×${outH} ($reason)..."
                updateJob(jobId) { it.copy(statusMessage = msg) }
                BackgroundTaskManager.updateTask(id = bgTaskId, detail = msg)
                AppLogger.i(TAG, "📐 已将生图尺寸由 ${genW}×${genH} 规范化为 ${outW}×${outH} (模式: ${editMode ?: "GENERATE"}, 策略: $reason), jobId=$jobId")
                rescaledBytes
            } else {
                AppLogger.w(TAG, "rescaleImageBytes 返回 null，保留原始图片, jobId=$jobId")
                initialBytes
            }
        } catch (e: Throwable) {
            AppLogger.w(TAG, "缩放图片失败，保留原始图片, jobId=$jobId", e)
            initialBytes
        }
    }

    private fun cleanupOldJobsLocked() {
        if (jobs.size > 100) {
            val expiredKeys = jobs.entries
                .sortedBy { it.value.createdAt }
                .take(30)
                .map { it.key }
            expiredKeys.forEach { jobs.remove(it) }
        }
    }
}
