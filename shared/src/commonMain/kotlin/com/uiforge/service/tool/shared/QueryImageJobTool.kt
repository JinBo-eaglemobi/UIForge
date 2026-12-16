package com.uiforge.service.tool.shared

import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import com.uiforge.getCurrentTimeMillis
import com.uiforge.service.job.ImageJobManager
import com.uiforge.service.job.ImageJobRecord
import com.uiforge.service.job.ImageJobStatus
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolContent
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import com.uiforge.utils.SecretRedactor

/**
 * 异步生图状态与产物查询工具 (Query Image Job Tool)
 *
 * 供 AI 智能体与 MCP 客户端通过 jobId（单任务）或 jobIds（批量）实时轮询异步生图进度、耗时与最终图像产物；
 * waitSeconds > 0 时在工具内轮询至全部任务到达终态或等待超时，以此替代脚本休眠等待。
 */
class QueryImageJobTool : ToolDefinition {

    companion object {
        /** 工具内轮询间隔（毫秒） */
        private const val POLL_INTERVAL_MS = 1000L

        /** 单次调用最长等待秒数（须为工具超时预留轮询余量） */
        private const val MAX_WAIT_SECONDS = 60

        /** 等待窗口初期对未命中记录的宽限毫秒数，容忍 submitJob 的注册竞态 */
        private const val MISSING_RECORD_GRACE_MS = 3000L
    }

    override val name: String = "query_image_job"

    override val description: String =
        "Query the live status and output of asynchronous image generation jobs by job ID: a single job (jobId) or a batch (jobIds, which takes precedence over jobId). Each job reports progress while running, image output and dimensions on success, or error details on failure. Pass waitSeconds (0-60) to poll inside this tool until every requested job reaches a terminal state (SUCCESS/FAILED) or the wait time elapses, instead of sleeping in a script. After submitting several jobs, call this once with jobIds=[...] and waitSeconds to wait for the whole batch rather than polling jobs one by one. Successful images are returned as visual content attached to the result. Do not run dependent tasks before every job reports SUCCESS."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = true,
        destructiveHint = false,
        openWorldHint = false
    )

    override val timeoutMs: Long = 75_000L

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("jobId", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Single async image job ID returned by generate_image (e.g. 'img_job_1794187939_123456'). Ignored when jobIds is provided.")
            })
            put("jobIds", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject {
                    put("type", "string")
                })
                put("description", "Optional: Batch of async image job IDs returned by generate_image. Takes precedence over jobId when both are present.")
            })
            put("waitSeconds", buildJsonObject {
                put("type", "integer")
                put("description", "Optional: Integer 0~60, default 0 = return the current status immediately. When > 0, the tool polls every second until all requested jobs reach a terminal state (SUCCESS/FAILED) or the wait time elapses. Use this instead of execute_script sleep.")
            })
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val batchJobIds = (arguments["jobIds"] as? JsonArray)
            ?.mapNotNull { item -> (item as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } }
            ?.distinct()
            .orEmpty()
        // jobIds 与 jobId 同时出现时以 jobIds 为准
        val targetJobIds = batchJobIds.ifEmpty {
            listOfNotNull((arguments["jobId"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() })
        }
        if (targetJobIds.isEmpty()) {
            return ToolResult.error("参数 'jobId' 与 'jobIds' 不能同时为空")
        }
        val waitSeconds = ((arguments["waitSeconds"] as? JsonPrimitive)?.doubleOrNull?.toInt() ?: 0)
            .coerceIn(0, MAX_WAIT_SECONDS)

        val startedAt = getCurrentTimeMillis()
        val lookedUp = pollUntilSettled(targetJobIds, waitSeconds, startedAt, onProgress)
        val waitedSeconds = ((getCurrentTimeMillis() - startedAt) / 1000L).coerceAtLeast(0L)

        val pendingJobIds = lookedUp.filter { isPending(it.second) }.map { it.first }
        val successCount = lookedUp.count { it.second?.status == ImageJobStatus.SUCCESS }
        val failedCount = lookedUp.count { it.second?.status == ImageJobStatus.FAILED }
        val notFoundCount = lookedUp.count { it.second == null }
        val overallStatus = when {
            pendingJobIds.isNotEmpty() -> "RUNNING"
            failedCount + notFoundCount == 0 -> "SUCCESS"
            successCount == 0 -> "FAILED"
            else -> "PARTIAL_FAILED"
        }
        val total = targetJobIds.size
        val summary = SecretRedactor.redact(
            when (overallStatus) {
                "SUCCESS" -> "🎉 AI 独立文生图生成成功！共 $total 个任务全部完成，图像已随本结果作为视觉内容回传。"
                "RUNNING" -> "⏳ AI 生图尚未全部完成：进行中 ${pendingJobIds.size} 个、已成功 $successCount 个、已失败 ${failedCount + notFoundCount} 个，已等待 $waitedSeconds 秒。" +
                    "请继续调用 query_image_job 并传入 waitSeconds 在工具内等待（严禁改用脚本休眠），未确认全部 SUCCESS 前禁止执行后续依赖任务。"
                else -> buildString {
                    append(if (overallStatus == "FAILED") "❌ 生图任务执行失败：" else "⚠️ 部分生图任务失败：")
                    append("成功 $successCount 个、失败 $failedCount 个、未找到 $notFoundCount 个，原因见 jobs[].errorMessage，可修正后重新调用 generate_image 提交。")
                }
            }
        )

        val resultJson = buildJsonObject {
            put("status", overallStatus)
            putJsonArray("jobs") {
                lookedUp.forEach { entry -> add(buildJobEntry(entry.first, entry.second)) }
            }
            putJsonArray("pendingJobIds") {
                pendingJobIds.forEach { jobId -> add(SecretRedactor.redact(jobId)) }
            }
            put("summary", summary)
        }

        val contents = mutableListOf<ToolContent>(ToolContent.Text(resultJson.toString()))
        lookedUp.forEach { entry ->
            val record = entry.second ?: return@forEach
            val base64 = record.base64Data ?: return@forEach
            if (record.status == ImageJobStatus.SUCCESS && base64.isNotBlank()) {
                contents.add(ToolContent.Image(base64, record.mimeType ?: "image/png"))
            }
        }
        return ToolResult(content = contents, isError = overallStatus == "FAILED")
    }

    /**
     * 在等待窗口内轮询至全部任务终态或超时，返回各 jobId 的最新记录（未找到为 null）
     */
    private suspend fun pollUntilSettled(
        jobIds: List<String>,
        waitSeconds: Int,
        startedAt: Long,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): List<Pair<String, ImageJobRecord?>> {
        val deadline = startedAt + waitSeconds * 1000L
        while (true) {
            val lookedUp = jobIds.map { it to ImageJobManager.getJob(it) }
            val now = getCurrentTimeMillis()
            // 刚提交的任务可能尚未完成注册：等待窗口初期的未命中记录暂按未终态轮询，超过宽限后按未找到收口
            val missingIsSettled = now >= startedAt + MISSING_RECORD_GRACE_MS
            val settledCount = lookedUp.count { entry ->
                val record = entry.second
                if (record == null) missingIsSettled else isSettled(record)
            }
            val remainingMs = deadline - now
            if (settledCount == jobIds.size || remainingMs <= 0L) return lookedUp
            // 进度兜底：任务未终态期间已终态比例恒为 0，改以「已等待 / 总预算」的时间占比驱动进度推进
            val budgetMs = waitSeconds * 1000L
            val waitedMs = (now - startedAt).coerceAtLeast(0L)
            onProgress?.invoke(
                if (budgetMs > 0L) (waitedMs.toFloat() / budgetMs).coerceIn(0f, 1f) else 0f,
                "Waiting for ${jobIds.size - settledCount} image job(s)... ${waitedMs / 1000L}s"
            )
            delay(minOf(POLL_INTERVAL_MS, remainingMs))
        }
    }

    private fun buildJobEntry(jobId: String, record: ImageJobRecord?): JsonObject = buildJsonObject {
        put("jobId", SecretRedactor.redact(jobId))
        if (record == null) {
            put("status", "NOT_FOUND")
            put("errorMessage", SecretRedactor.redact("未找到指定的生图任务 [jobId: $jobId]，可能任务已过期或未成功提交"))
            return@buildJsonObject
        }
        put(
            "status",
            when (record.status) {
                ImageJobStatus.SUCCESS -> "SUCCESS"
                ImageJobStatus.FAILED -> "FAILED"
                else -> "RUNNING"
            }
        )
        put("progress", record.progress)
        put("elapsedSeconds", record.elapsedSeconds)
        if (record.statusMessage.isNotBlank()) {
            put("statusMessage", SecretRedactor.redact(record.statusMessage))
        }
        if (!record.savedRelativePath.isNullOrBlank()) {
            put("assetPath", record.savedRelativePath)
        }
        if (record.status == ImageJobStatus.SUCCESS) {
            put("width", record.width.toInt())
            put("height", record.height.toInt())
        }
        if (record.status == ImageJobStatus.FAILED) {
            put("errorMessage", SecretRedactor.redact(record.errorMessage ?: "未知错误"))
        }
    }

    /** 任务是否已到达终态（SUCCESS / FAILED） */
    private fun isSettled(record: ImageJobRecord): Boolean =
        record.status == ImageJobStatus.SUCCESS || record.status == ImageJobStatus.FAILED

    private fun isPending(record: ImageJobRecord?): Boolean =
        record != null && !isSettled(record)
}
