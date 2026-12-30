package com.uiforge.service.template

import com.uiforge.getCurrentTimeMillis
import com.uiforge.model.app.PendingDeletionEntry
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.looseJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString

/**
 * 持久化待删除模板队列服务。
 *
 * 机制说明：
 * 1. 删除模板时，先通过同盘原子重命名将 `templates/<name>` 移至 `.pending_deletes/<name>_<ts>`；
 * 2. 原子写入 `.pending_deletes/queue.json` 后立即向 UI 返回成功，界面瞬时消失；
 * 3. 后台协程并发删除暂存目录，并在完成后移除队列记录；
 * 4. 启动时调用 [resumePendingDeletions] 读取队列并扫描孤儿目录，自动续删，杜绝重启后僵尸残留。
 */
object PendingDeletionService {
    private const val TAG = "PendingDeletionService"
    const val PENDING_DELETES_DIR = ".pending_deletes"
    private const val EXTERNAL_PENDING_DELETES_DIR = ".uiforge_pending_deletes"
    private const val QUEUE_FILE = "$PENDING_DELETES_DIR/queue.json"

    private val mutex = Mutex()
    private val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val storage by lazy { LocalFileStorage() }
    private var isProcessing = false
    private var idCounter = 0L

    /**
     * 将目标模板目录原子移入待删除暂存区并写入持久化队列，随后立即触发后台异步删除。
     *
     * @param sourceRelativePath 原模板相对路径（如 `templates/my_template`）
     * @param templateName 模板标识名称
     * @return true 表示已成功移入暂存区并入队（或原目录本就不存在）；false 表示移动失败
     */
    suspend fun enqueueTemplateDeletion(
        sourceRelativePath: String,
        templateName: String
    ): Boolean {
        val sanitized = templateName.trim().replace(" ", "_").ifBlank { "template" }
        val exists = storage.exists(sourceRelativePath)
        if (!exists) {
            AppLogger.i(TAG, "模板目录已不存在，无需移入待删除队列: $sourceRelativePath")
            return true
        }

        val now = getCurrentTimeMillis()
        val entryId = "del_${now}_${++idCounter}_$sanitized"
        val defaultTrashRelativePath = "$PENDING_DELETES_DIR/${sanitized}_${now}_${idCounter}"

        val sourceRealPath = storage.getFilePath(sourceRelativePath)
        val dataDirPath = storage.getDataDir()
        val sameDrive = isSameDrive(sourceRealPath, dataDirPath)
        val trashTargetPath = if (sameDrive) {
            defaultTrashRelativePath
        } else {
            val parentDir = parentDirOf(sourceRealPath)
            if (parentDir != null) {
                val sep = if (sourceRealPath.contains('\\')) '\\' else '/'
                val cleanParent = parentDir.trimEnd('/', '\\')
                "$cleanParent$sep$EXTERNAL_PENDING_DELETES_DIR$sep${sanitized}_${now}_${idCounter}"
            } else {
                defaultTrashRelativePath
            }
        }

        val moved = storage.moveDirectory(sourceRealPath, trashTargetPath)
        val queuedPath = if (moved) {
            trashTargetPath
        } else {
            // 同盘原子移动失败（例如目录内仍有句柄占用或同级无写权限）时，直接记录源目录真实绝对路径，
            // 交给后台 worker 并发直删并在重启后自动续删，避免阻塞 UI 或误报删除失败。
            AppLogger.w(
                TAG,
                "原子移入待删除暂存区失败，回退为后台直删源目录: $sourceRealPath (目标: $trashTargetPath)"
            )
            sourceRealPath
        }

        mutex.withLock {
            val queue = readQueueLocked()
            queue.add(
                PendingDeletionEntry(
                    id = entryId,
                    templateName = sanitized,
                    relativeTrashPath = queuedPath,
                    requestedAt = now
                )
            )
            saveQueueLocked(queue)
        }

        if (moved) {
            AppLogger.i(TAG, "📦 模板已原子移入待删除队列，即将后台清理: $templateName -> $queuedPath")
        } else {
            AppLogger.i(TAG, "🗑️ 模板已加入后台直删队列，即将并发清理: $templateName -> $queuedPath")
        }
        triggerWorker()
        return true
    }

    /**
     * 启动/进入大厅时调用：读取持久化队列并扫描 `.pending_deletes/` 下的孤儿目录，
     * 自动恢复后台删除任务。
     */
    fun resumePendingDeletions() {
        workerScope.launch {
            val discoveredCount = mutex.withLock {
                val queue = readQueueLocked()
                val trackedPaths = queue.map { it.relativeTrashPath }.toMutableSet()
                var added = 0
                val existingDirs = storage.listDirectories(PENDING_DELETES_DIR)
                val now = getCurrentTimeMillis()
                for (dirName in existingDirs) {
                    val relPath = "$PENDING_DELETES_DIR/$dirName"
                    if (relPath !in trackedPaths) {
                        queue.add(
                            PendingDeletionEntry(
                                id = "orphan_${now}_${++idCounter}_$dirName",
                                templateName = dirName,
                                relativeTrashPath = relPath,
                                requestedAt = now
                            )
                        )
                        trackedPaths.add(relPath)
                        added++
                    }
                }
                if (added > 0) {
                    saveQueueLocked(queue)
                }
                queue.size
            }

            if (discoveredCount > 0) {
                AppLogger.i(TAG, "🔄 检测到 $discoveredCount 个待清理暂存目录，开始后台续删")
                triggerWorker()
            }
        }
    }

    private fun triggerWorker() {
        workerScope.launch {
            val shouldStart = mutex.withLock {
                if (isProcessing) {
                    false
                } else {
                    isProcessing = true
                    true
                }
            }
            if (!shouldStart) return@launch

            try {
                while (true) {
                    val nextEntry = mutex.withLock {
                        val queue = readQueueLocked()
                        queue.firstOrNull()
                    } ?: break

                    val stillExists = storage.exists(nextEntry.relativeTrashPath)
                    if (!stillExists) {
                        mutex.withLock {
                            val queue = readQueueLocked()
                            queue.removeAll { it.id == nextEntry.id }
                            saveQueueLocked(queue)
                        }
                        AppLogger.i(TAG, "✅ 待删除目录已不存在，移除队列记录: ${nextEntry.relativeTrashPath}")
                        continue
                    }

                    val deleted = try {
                        storage.deleteDirectoryFast(nextEntry.relativeTrashPath)
                    } catch (e: Exception) {
                        AppLogger.w(TAG, "后台删除暂存目录异常: ${nextEntry.relativeTrashPath}: ${e.message}")
                        false
                    }

                    mutex.withLock {
                        val queue = readQueueLocked()
                        if (deleted || !storage.exists(nextEntry.relativeTrashPath)) {
                            queue.removeAll { it.id == nextEntry.id }
                            saveQueueLocked(queue)
                            cleanupEmptyExternalTrashParent(nextEntry.relativeTrashPath)
                            AppLogger.i(TAG, "🗑️ 后台清理完成: ${nextEntry.templateName} (${nextEntry.relativeTrashPath})")
                        } else {
                            val idx = queue.indexOfFirst { it.id == nextEntry.id }
                            if (idx >= 0) {
                                val updated = queue[idx].copy(
                                    retryCount = queue[idx].retryCount + 1,
                                    lastError = "Directory delete returned false"
                                )
                                queue[idx] = updated
                                // 避免单条被占用目录无限阻塞后续队列，移至队尾
                                queue.removeAt(idx)
                                queue.add(updated)
                                saveQueueLocked(queue)
                            }
                            AppLogger.w(TAG, "⚠️ 后台清理暂未完成（可能文件被占用），保留队列待下次续删: ${nextEntry.relativeTrashPath}")
                            // 退出当前循环，等待下次触发/重启重试，避免空转耗 CPU
                            return@launch
                        }
                    }
                }
            } finally {
                mutex.withLock {
                    isProcessing = false
                }
            }
        }
    }

    private suspend fun readQueueLocked(): MutableList<PendingDeletionEntry> {
        val content = storage.readFromFile(QUEUE_FILE) ?: return mutableListOf()
        if (content.isBlank()) return mutableListOf()
        return try {
            looseJson.decodeFromString<List<PendingDeletionEntry>>(content).toMutableList()
        } catch (e: Exception) {
            AppLogger.w(TAG, "解析待删除队列失败，重置为空队列: ${e.message}")
            mutableListOf()
        }
    }

    private suspend fun saveQueueLocked(queue: List<PendingDeletionEntry>) {
        try {
            val json = looseJson.encodeToString(queue)
            storage.saveToFileAtomic(QUEUE_FILE, json)
        } catch (e: Exception) {
            AppLogger.e(TAG, "写入待删除队列失败: $QUEUE_FILE", e)
        }
    }

    private suspend fun cleanupEmptyExternalTrashParent(trashPath: String) {
        val parent = parentDirOf(trashPath) ?: return
        val parentName = parent.substringAfterLast('/').substringAfterLast('\\')
        if (parentName != EXTERNAL_PENDING_DELETES_DIR) return
        try {
            if (storage.exists(parent) &&
                storage.listFiles(parent).isEmpty() &&
                storage.listDirectories(parent).isEmpty()
            ) {
                storage.deleteDirectoryFast(parent)
            }
        } catch (_: Exception) {}
    }

    private fun isSameDrive(pathA: String, pathB: String): Boolean {
        val driveA = extractDrivePrefix(pathA)
        val driveB = extractDrivePrefix(pathB)
        return when {
            driveA == null && driveB == null -> true
            driveA != null && driveB != null -> driveA == driveB
            else -> false
        }
    }

    private fun extractDrivePrefix(path: String): String? {
        val trimmed = path.trim()
        return if (trimmed.length >= 2 && trimmed[1] == ':' && trimmed[0].isLetter()) {
            "${trimmed[0].lowercaseChar()}:"
        } else {
            null
        }
    }

    private fun parentDirOf(path: String): String? {
        val normalized = path.trimEnd('/', '\\')
        if (normalized.isEmpty()) return null
        val lastSlash = maxOf(normalized.lastIndexOf('/'), normalized.lastIndexOf('\\'))
        if (lastSlash <= 0) return null
        // 保留 Windows 盘符根目录如 "D:\"
        if (lastSlash == 2 && normalized.length >= 3 && normalized[1] == ':' && normalized[0].isLetter()) {
            return normalized.substring(0, 3)
        }
        return normalized.substring(0, lastSlash)
    }
}
