package com.uiforge.service

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.uiforge.getCurrentTimeMillis
import com.uiforge.manager.ScriptManager
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.deleteLocalFile
import com.uiforge.utils.executeSystemCommand
import com.uiforge.utils.isFileExists
import com.uiforge.utils.readLocalFileBytes

/**
 * 离线批量去背任务项
 */
@Serializable
data class MattingTaskItem(
    val id: String,
    val name: String,
    val input: String,
    val output: String
)

/**
 * 专职负责本地图像离线抠图与透明通道处理的本地服务 (Local Matting Service)
 *
 * 架构分离原则：
 * 本服务专职负责调度本地 Python 运行环境及离线算法脚本 (如 rembg, pillow)，
 * 不涉及任何大模型网络通信，与面向云端 API 的 [AIGenerationService] 完全解耦。
 */
class LocalMattingService(
    private val storage: LocalFileStorage,
    private val scriptManager: ScriptManager = ScriptManager(storage)
) {
    private val TAG = "LocalMattingService"

    /**
     * 内部辅助方法：同步将日志发送到 UI 回调和磁盘日志系统。
     */
    private fun syncLog(message: String, onLog: (String) -> Unit) {
        onLog(message)
        AppLogger.i(TAG, message)
    }

    /**
     * 调用本地 Python 离线脚本执行图像背景去除 (rembg/pillow) - 单图兼容通道
     *
     * @param imageBytes 原始待处理图像字节数组。
     * @param onLog 执行过程中的日志回调。
     * @return 成功返回去除背景后的透明通道 PNG 图像字节数组；失败返回 null。
     */
    suspend fun removeBackground(
        imageBytes: ByteArray,
        onLog: (String) -> Unit = {}
    ): ByteArray? {
        AppLogger.i(TAG, "[离线抠图] 开始单图抠图: imageBytesSize=${imageBytes.size}")
        val scriptPath = scriptManager.getScriptPath("remove_bg.py") ?: run {
            AppLogger.w(TAG, "[离线抠图] 单图抠图失败: reason=未能获取本地抠图脚本路径")
            syncLog("❌ 未能获取本地抠图脚本路径 (remove_bg.py)", onLog)
            return null
        }

        val timestamp = getCurrentTimeMillis()
        val inputPath = storage.getFilePath("temp/input_$timestamp.png")
        val outputPath = storage.getFilePath("temp/output_$timestamp.png")

        return try {
            storage.saveBytesToFile("temp/input_$timestamp.png", imageBytes)

            syncLog("🚀 启动本地 Python 离线抠图引擎...", onLog)

            val commands = listOf("python", "python3")
            var success = false
            val executionLogs = StringBuilder()

            for (cmd in commands) {
                success = executeSystemCommand(
                    command = cmd,
                    args = listOf("-u", scriptPath, inputPath, outputPath),
                    onLog = { 
                        syncLog("[LocalRembg] $it", onLog)
                        executionLogs.appendLine(it)
                    }
                )
                if (success) break
            }

            if (success && isFileExists(outputPath)) {
                val result = readLocalFileBytes(outputPath)
                AppLogger.i(TAG, "[离线抠图] 单图抠图成功: outputBytesSize=${result?.size ?: 0}")
                syncLog("✅ 本地离线抠图处理完成", onLog)
                result
            } else {
                AppLogger.w(TAG, "[离线抠图] 单图抠图失败: reason=脚本执行失败或未生成产物")
                syncLog("❌ 本地抠图脚本执行失败。可能的原因如下:\n$executionLogs", onLog)
                null
            }
        } catch (e: Exception) {
            AppLogger.e(TAG, "[离线抠图] 单图抠图异常: error=${e.message}", e)
            syncLog("❌ 本地抠图异常: ${e.message}\n${e.stackTraceToString()}", onLog)
            null
        } finally {
            deleteLocalFile(inputPath)
            deleteLocalFile(outputPath)
        }
    }

    /**
     * 单进程常驻批量去背景 (Batch Background Removal)
     *
     * 针对多个切片任务，仅启动一次 Python 进程，并在 Python 内部复用同一个 ONNX Runtime Session，
     * 避免 N 次重复冷启动与模型重复加载开销，性能提升近 10 倍。
     *
     * @param tasks 待处理的任务清单
     * @param onProgress 进度回调 (current, total, itemId, itemName)
     * @param onLog 日志回调
     * @return 批处理是否成功完成
     */
    suspend fun batchRemoveBackground(
        tasks: List<MattingTaskItem>,
        onProgress: (current: Int, total: Int, itemId: String, itemName: String) -> Unit = { _, _, _, _ -> },
        onLog: (String) -> Unit = {}
    ): Boolean {
        if (tasks.isEmpty()) return true
        AppLogger.i(TAG, "[批量离线抠图] 开始批量抠图: taskCount=${tasks.size}")
        val scriptPath = scriptManager.getScriptPath("remove_bg.py") ?: run {
            AppLogger.w(TAG, "[批量离线抠图] 批量抠图失败: taskCount=${tasks.size}, reason=未能获取本地抠图脚本路径")
            syncLog("❌ 未能获取本地抠图脚本路径 (remove_bg.py)", onLog)
            return false
        }

        val timestamp = getCurrentTimeMillis()
        val manifestRelPath = "temp/batch_manifest_$timestamp.json"
        val manifestPath = storage.getFilePath(manifestRelPath)

        return try {
            val jsonText = Json.encodeToString(tasks)
            storage.saveToFile(manifestRelPath, jsonText)

            syncLog("🚀 启动常驻 Python AI 批量去背景引擎（单次进程启动，切片数: ${tasks.size}）...", onLog)

            val commands = listOf("python", "python3")
            var success = false
            val executionLogs = StringBuilder()
            val progressRegex = Regex("""\[BATCH_PROGRESS\]\s+(\d+)/(\d+):([^:]+):(.+)""")

            for (cmd in commands) {
                success = executeSystemCommand(
                    command = cmd,
                    args = listOf("-u", scriptPath, "--batch", manifestPath),
                    onLog = { line ->
                        syncLog("[BatchRembg] $line", onLog)
                        executionLogs.appendLine(line)
                        val match = progressRegex.find(line)
                        if (match != null) {
                            val current = match.groupValues[1].toIntOrNull() ?: 0
                            val total = match.groupValues[2].toIntOrNull() ?: tasks.size
                            val itemId = match.groupValues[3]
                            val itemName = match.groupValues[4]
                            onProgress(current, total, itemId, itemName)
                        }
                    }
                )
                if (success) break
            }

            if (success) {
                AppLogger.i(TAG, "[批量离线抠图] 批量抠图完成: taskCount=${tasks.size}")
                syncLog("✅ 本地离线批量去背执行完毕", onLog)
                true
            } else {
                AppLogger.w(TAG, "[批量离线抠图] 批量抠图失败: taskCount=${tasks.size}, reason=脚本执行失败")
                syncLog("❌ 批量去背脚本执行失败:\n$executionLogs", onLog)
                false
            }
        } catch (e: Exception) {
            AppLogger.e(TAG, "[批量离线抠图] 批量抠图异常: taskCount=${tasks.size}, error=${e.message}", e)
            syncLog("❌ 批量去背异常: ${e.message}\n${e.stackTraceToString()}", onLog)
            false
        } finally {
            deleteLocalFile(manifestPath)
        }
    }
}
