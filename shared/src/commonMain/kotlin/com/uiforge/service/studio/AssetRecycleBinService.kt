package com.uiforge.service.studio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import com.uiforge.data.TemplateFile
import com.uiforge.getCurrentTimeMillis
import com.uiforge.ui.uistudio.model.AssetRecycleEntry
import com.uiforge.ui.uistudio.model.UIAssetItem
import com.uiforge.utils.AppLogger
import com.uiforge.utils.looseJson

/**
 * UI Studio 独立素材回收站服务。
 *
 * 负责被替换/缩放原图的 30 天持久备份、元数据清单维护、恢复与自动过期清理。
 * 存储路径：templates/{sanitized}/.recycle_bin/（备份文件为 {entryId}.bak，清单为 index.json）。
 */
object AssetRecycleBinService {

    private const val TAG = "AssetRecycleBinService"

    /** 回收站保留时长：30 天 (毫秒) */
    const val RETENTION_MILLIS: Long = 30L * 24L * 60L * 60L * 1000L

    private val mutex = Mutex()
    private var idCounter: Long = 0L

    private fun sanitizeProjectName(projectName: String): String =
        projectName.trim().replace(" ", "_").ifBlank { "default" }

    private suspend fun readIndexLocked(sanitized: String): MutableList<AssetRecycleEntry> {
        val indexPath = "templates/$sanitized/.recycle_bin/index.json"
        val file = TemplateFile(indexPath)
        if (!file.exists()) return mutableListOf()
        val bytes = file.readBytes() ?: return mutableListOf()
        if (bytes.isEmpty()) return mutableListOf()
        return try {
            looseJson.decodeFromString<List<AssetRecycleEntry>>(bytes.decodeToString()).toMutableList()
        } catch (e: Exception) {
            AppLogger.w(TAG, "解析回收站账本失败: $indexPath, error: ${e.message}")
            mutableListOf()
        }
    }

    private suspend fun saveIndexLocked(sanitized: String, entries: List<AssetRecycleEntry>): Boolean {
        val indexPath = "templates/$sanitized/.recycle_bin/index.json"
        val file = TemplateFile(indexPath)
        return try {
            val jsonStr = looseJson.encodeToString(entries)
            file.createParentDirs()
            file.writeBytes(jsonStr.encodeToByteArray())
        } catch (e: Exception) {
            AppLogger.e(TAG, "写入回收站账本失败: $indexPath", e)
            false
        }
    }

    private suspend fun cleanupExpiredLocked(sanitized: String, now: Long): Int {
        val entries = readIndexLocked(sanitized)
        if (entries.isEmpty()) return 0
        val (expired, remaining) = entries.partition { now - it.deletedAt > RETENTION_MILLIS }
        if (expired.isEmpty()) return 0

        for (entry in expired) {
            try {
                val bakFile = TemplateFile("templates/$sanitized/.recycle_bin/${entry.id}.bak")
                if (bakFile.exists()) {
                    bakFile.delete()
                }
                deletePreviewFileLocked(sanitized, entry)
            } catch (e: Exception) {
                AppLogger.w(TAG, "删除过期回收站备份失败: ${entry.id}: ${e.message}")
            }
        }
        saveIndexLocked(sanitized, remaining)
        AppLogger.i(TAG, "清理工程 [$sanitized] 过期素材回收站备份: ${expired.size} 项")
        return expired.size
    }

    /**
     * 清理工程中超出保留期 ([RETENTION_MILLIS]) 的过期条目与物理备份文件。
     *
     * @return 实际清理的过期条目数量
     */
    suspend fun cleanupExpired(projectName: String): Int = withContext(Dispatchers.Default) {
        mutex.withLock {
            val sanitized = sanitizeProjectName(projectName)
            cleanupExpiredLocked(sanitized, getCurrentTimeMillis())
        }
    }

    /**
     * 查询当前工程回收站内的全部条目（执行前自动清理过期条目，并按删除时间倒序排列）。
     */
    suspend fun listEntries(projectName: String): List<AssetRecycleEntry> = withContext(Dispatchers.Default) {
        mutex.withLock {
            val sanitized = sanitizeProjectName(projectName)
            val now = getCurrentTimeMillis()
            cleanupExpiredLocked(sanitized, now)
            val entries = readIndexLocked(sanitized)
            entries.sortedByDescending { it.deletedAt }
        }
    }

    /**
     * 在原地替换素材文件前执行原图备份，写入 .bak 并追加至回收站账本。
     *
     * @param projectName 所属工程标识
     * @param item 待备份的当前素材实体
     * @param originalBytes 替换前的原始物理图片字节数据
     * @param newWidth 替换/缩放后的新宽度
     * @param newHeight 替换/缩放后的新高度
     * @param reason 替换或修改原因
     * @return 新生成的回收站条目
     */
    suspend fun backupBeforeReplace(
        projectName: String,
        item: UIAssetItem,
        originalBytes: ByteArray,
        newWidth: Int,
        newHeight: Int,
        reason: String
    ): AssetRecycleEntry = withContext(Dispatchers.Default) {
        mutex.withLock {
            val sanitized = sanitizeProjectName(projectName)
            val now = getCurrentTimeMillis()
            cleanupExpiredLocked(sanitized, now)

            val hashSuffix = item.hash.take(8).ifBlank { (item.relativePath.hashCode() and 0xFFFF).toString(16) }
            val entryId = "recycle_${now}_${++idCounter}_$hashSuffix"
            val bakFile = TemplateFile("templates/$sanitized/.recycle_bin/$entryId.bak")
            bakFile.createParentDirs()
            bakFile.writeBytes(originalBytes)

            val entry = AssetRecycleEntry(
                id = entryId,
                assetHash = item.hash,
                relativePath = item.relativePath,
                displayName = item.name,
                originalWidth = item.width,
                originalHeight = item.height,
                newWidth = newWidth,
                newHeight = newHeight,
                reason = reason,
                deletedAt = now
            )

            val entries = readIndexLocked(sanitized)
            entries.add(entry)
            saveIndexLocked(sanitized, entries)
            AppLogger.i(TAG, "已备份素材至回收站: ${entry.displayName} ($entryId, 原因: $reason)")
            entry
        }
    }

    /**
     * 从回收站恢复指定条目的原图物理文件：
     * 读取对应 .bak 字节写回 [AssetRecycleEntry.relativePath]，成功后从清单与磁盘移除备份。
     *
     * @return 成功恢复返回对应的 [AssetRecycleEntry]；条目或备份文件缺失、写回失败时返回 null
     */
    suspend fun restoreEntry(projectName: String, entryId: String): AssetRecycleEntry? = withContext(Dispatchers.Default) {
        mutex.withLock {
            val sanitized = sanitizeProjectName(projectName)
            val entries = readIndexLocked(sanitized)
            val entry = entries.find { it.id == entryId } ?: return@withLock null
            val bakFile = TemplateFile("templates/$sanitized/.recycle_bin/${entry.id}.bak")
            if (!bakFile.exists()) {
                AppLogger.w(TAG, "恢复失败，备份文件缺失: ${bakFile.relativePath}")
                return@withLock null
            }
            val bytes = bakFile.readBytes()
            if (bytes == null || bytes.isEmpty()) {
                AppLogger.w(TAG, "恢复失败，备份内容为空: ${bakFile.relativePath}")
                return@withLock null
            }
            val targetFile = TemplateFile(entry.relativePath)
            targetFile.createParentDirs()
            val success = targetFile.writeBytes(bytes)
            if (!success) {
                AppLogger.e(TAG, "恢复失败，写入目标文件失败: ${entry.relativePath}")
                return@withLock null
            }
            try {
                bakFile.delete()
                deletePreviewFileLocked(sanitized, entry)
            } catch (_: Exception) {}

            entries.removeAll { it.id == entryId }
            saveIndexLocked(sanitized, entries)
            AppLogger.i(TAG, "成功恢复素材: ${entry.displayName} -> ${entry.relativePath}")
            entry
        }
    }

    private fun resolveExtension(entry: AssetRecycleEntry): String {
        val fromRel = entry.relativePath.substringAfterLast('/', entry.relativePath)
            .substringAfterLast('.', "")
        val fromName = entry.displayName.substringAfterLast('.', "")
        return fromRel.ifBlank { fromName }.lowercase().ifBlank { "png" }
    }

    private suspend fun deletePreviewFileLocked(sanitized: String, entry: AssetRecycleEntry) {
        val ext = resolveExtension(entry)
        val previewFile = TemplateFile("templates/$sanitized/.recycle_bin/preview/${entry.id}.$ext")
        if (previewFile.exists()) {
            try {
                previewFile.delete()
            } catch (_: Exception) {}
        }
    }

    /**
     * 生成可供系统默认软件直接打开的备份文件绝对路径：
     * 将 `.bak` 懒复制为带原始扩展名的预览文件 `.recycle_bin/preview/{entryId}.{ext}`。
     *
     * @return 可打开文件的绝对路径；若条目或备份缺失返回 null
     */
    suspend fun prepareOpenableFilePath(projectName: String, entryId: String): String? = withContext(Dispatchers.Default) {
        mutex.withLock {
            val sanitized = sanitizeProjectName(projectName)
            val entries = readIndexLocked(sanitized)
            val entry = entries.find { it.id == entryId } ?: return@withLock null
            val bakFile = TemplateFile("templates/$sanitized/.recycle_bin/${entry.id}.bak")
            if (!bakFile.exists()) {
                AppLogger.w(TAG, "打开回收站备份失败，备份文件缺失: ${bakFile.relativePath}")
                return@withLock null
            }
            val ext = resolveExtension(entry)
            val previewFile = TemplateFile("templates/$sanitized/.recycle_bin/preview/${entry.id}.$ext")
            if (!previewFile.exists()) {
                val bytes = bakFile.readBytes() ?: return@withLock null
                if (bytes.isEmpty()) return@withLock null
                previewFile.createParentDirs()
                if (!previewFile.writeBytes(bytes)) {
                    AppLogger.w(TAG, "生成回收站预览文件失败: ${previewFile.relativePath}")
                    return@withLock null
                }
            }
            previewFile.getAbsolutePath()
        }
    }

    /**
     * 永久删除指定回收站条目及其物理备份文件。
     *
     * @return 成功删除返回 true；条目不存在返回 false
     */
    suspend fun deleteEntry(projectName: String, entryId: String): Boolean = withContext(Dispatchers.Default) {
        mutex.withLock {
            val sanitized = sanitizeProjectName(projectName)
            val entries = readIndexLocked(sanitized)
            val entry = entries.find { it.id == entryId } ?: return@withLock false
            try {
                val bakFile = TemplateFile("templates/$sanitized/.recycle_bin/${entry.id}.bak")
                if (bakFile.exists()) {
                    bakFile.delete()
                }
                deletePreviewFileLocked(sanitized, entry)
            } catch (_: Exception) {}

            entries.removeAll { it.id == entryId }
            saveIndexLocked(sanitized, entries)
            AppLogger.i(TAG, "永久删除回收站条目: ${entry.id} (${entry.displayName})")
            true
        }
    }

    /**
     * 清空工程回收站全部备份文件与清单索引。
     *
     * @return 被清空的条目数量
     */
    suspend fun clearAll(projectName: String): Int = withContext(Dispatchers.Default) {
        mutex.withLock {
            val sanitized = sanitizeProjectName(projectName)
            val entries = readIndexLocked(sanitized)
            val count = entries.size
            try {
                val dir = TemplateFile("templates/$sanitized/.recycle_bin")
                if (dir.exists()) {
                    dir.delete(recursive = true)
                }
            } catch (e: Exception) {
                AppLogger.w(TAG, "清空回收站目录警告: ${e.message}")
            }
            AppLogger.i(TAG, "清空工程 [$sanitized] 素材回收站: $count 项")
            count
        }
    }
}
