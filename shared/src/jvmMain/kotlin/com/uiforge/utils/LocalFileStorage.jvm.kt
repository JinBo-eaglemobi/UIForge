package com.uiforge.utils

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Comparator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

actual class LocalFileStorage {
    private var dataDir = File(com.uiforge.userHomePath, ".uiforge")

    companion object {
        private var hasMigrated = false
    }

    init {
        AppLogger.d("LocalFileStorage", "🚀 正在启动 LocalFileStorage 初始化... (JVM)")
        
        // 1. 基础根目录检查 (快速)
        if (!dataDir.exists()) {
            dataDir.mkdirs()
        }
        
        val absolutePath = dataDir.absolutePath
        if (GlobalAppEnv.currentRootPath != absolutePath) {
            GlobalAppEnv.updateDataRoot(absolutePath)
        }
        
        // 2. 耗时的迁移逻辑移至协程，避免阻塞 UI
        if (!hasMigrated) {
            hasMigrated = true
            // 注意：由于 init 无法直接使用协程，且 LocalFileStorage 并不持有 scope，
            // 这里的迁移逻辑应在第一次 save/read 调用时被触发，或者通过 Dispatchers.IO 快速切走
            // 为了保证简单且不阻塞 init，我们仅确保 templates 目录存在，其余迁移逻辑延迟或静默执行
            val templatesDir = File(dataDir, "templates")
            if (!templatesDir.exists()) templatesDir.mkdirs()

            // 迁移任务通常在第一次真正执行 IO 时更合适，或者直接在此处开启一个线程 (非协程) 处理
            Thread {
                try {
                    AppLogger.d("LocalFileStorage", "🚚 [Background] 开始执行目录结构检查与迁移...")
                    migrateInternalDir("templates/scripts", "scripts")
                    migrateInternalDir("templates/prompts", "prompts")
                    AppLogger.i("LocalFileStorage", "✅ [Background] 目录迁移完成")
                } catch (e: Exception) {
                    AppLogger.e("LocalFileStorage", "❌ [Background] 迁移异常", e)
                }
            }.start()
        }
    }

    private fun migrateInternalDir(oldRelativePath: String, newRelativePath: String) {
        val oldDir = File(dataDir, oldRelativePath)
        val newDir = File(dataDir, newRelativePath)
        if (oldDir.exists() && oldDir.isDirectory) {
            if (!newDir.exists()) {
                val success = oldDir.renameTo(newDir)
                AppLogger.i("LocalFileStorage", "🚚 迁移目录: $oldRelativePath -> $newRelativePath (成功: $success)")
            } else {
                // 如果新目录已存在，尝试合并文件
                oldDir.listFiles()?.forEach { file ->
                    val targetFile = File(newDir, file.name)
                    if (!targetFile.exists()) file.renameTo(targetFile)
                }
                oldDir.delete()
                AppLogger.i("LocalFileStorage", "🔗 合并并清理旧目录: $oldRelativePath")
            }
        }
    }

    actual suspend fun updateDataDir(newPath: String): Boolean = withContext(Dispatchers.IO) {
        val newDir = File(newPath)
        if (newDir.absolutePath == dataDir.absolutePath) return@withContext true
        
        AppLogger.i("LocalFileStorage", "🔄 正在迁移数据目录至: $newPath")
        try {
            if (!newDir.exists()) newDir.mkdirs()
            if (dataDir.exists()) {
                dataDir.listFiles()?.forEach { file ->
                    file.renameTo(File(newDir, file.name))
                }
            }
            
            dataDir = newDir
            GlobalAppEnv.updateDataRoot(dataDir.absolutePath)
            AppLogger.i("LocalFileStorage", "✅ 目录迁移成功")
            return@withContext true
        } catch (e: Exception) {
            AppLogger.e("LocalFileStorage", "❌ 目录迁移失败", e)
            return@withContext false
        }
    }

    actual suspend fun getDataDir(): String = withContext(Dispatchers.IO) { dataDir.absolutePath }

    /**
     * 解析存储条目的真实路径。
     * 入参为绝对路径时直接使用（例如项目注册表中的项目目录、用户自定义保存地址），
     * 否则视为数据目录下的相对名进行拼接。
     * 注意：java.io.File(parent, child) 的两参构造不会识别绝对路径的 child，
     * 会直接字符串拼接出非法路径（如 `C:\data\C:\Games\x`），所有条目定位必须经由此方法归一。
     */
    private fun resolveEntryPath(fileName: String): File {
        val remapped = GlobalAppEnv.remapTemplatePath(fileName)
        if (remapped != null) return File(remapped)
        val candidate = File(fileName)
        return if (candidate.isAbsolute) candidate else File(dataDir, fileName)
    }

    private fun ensureParentDirectory(target: File) {
        val parent = target.parentFile ?: return
        if (!parent.exists() && !parent.mkdirs() && !parent.exists()) {
            throw IllegalStateException("无法创建目标目录: ${parent.absolutePath}")
        }
    }

    actual suspend fun saveToFile(fileName: String, content: String): String = withContext(Dispatchers.IO) {
        val target = resolveEntryPath(fileName)
        ensureParentDirectory(target)
        target.writeText(content)
        AppLogger.d("LocalFileStorage", "📝 文本已保存: $fileName (${content.length} chars)")
        return@withContext target.absolutePath
    }

    actual suspend fun saveToFileAtomic(fileName: String, content: String): String = withContext(Dispatchers.IO) {
        val target = resolveEntryPath(fileName)
        val parent = target.parentFile
        ensureParentDirectory(target)

        val tempFile = java.io.File(parent, "${target.name}.${java.util.UUID.randomUUID().toString().take(8)}.tmp")
        try {
            java.io.FileOutputStream(tempFile).use { fos ->
                fos.write(content.toByteArray(Charsets.UTF_8))
                fos.flush()
                try {
                    fos.fd.sync()
                } catch (ignored: Exception) {
                    // 部分虚拟文件系统不支持底层 fsync，忽略警告
                }
            }

            val targetPath = target.toPath()
            val tempPath = tempFile.toPath()
            try {
                java.nio.file.Files.move(
                    tempPath,
                    targetPath,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
                )
            } catch (e: java.nio.file.AtomicMoveNotSupportedException) {
                java.nio.file.Files.move(
                    tempPath,
                    targetPath,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
                )
            }
            AppLogger.d("LocalFileStorage", "⚡ [Atomic] 文本已安全落盘: $fileName (${content.length} chars)")
            return@withContext target.absolutePath
        } catch (e: Exception) {
            if (tempFile.exists()) tempFile.delete()
            throw e
        }
    }

    actual suspend fun saveBytesToFile(fileName: String, bytes: ByteArray): String = withContext(Dispatchers.IO) {
        val target = resolveEntryPath(fileName)
        ensureParentDirectory(target)
        target.writeBytes(bytes)
        AppLogger.d("LocalFileStorage", "🎨 资源已保存: $fileName (${bytes.size / 1024} KB)")
        return@withContext target.absolutePath
    }

    actual suspend fun readFromFile(fileName: String): String? = withContext(Dispatchers.IO) {
        val file = resolveEntryPath(fileName)
        val isFile = file.exists() && file.isFile
        if (!isFile) AppLogger.d("LocalFileStorage", "🔍 读取文件不存在或为目录: $fileName")
        return@withContext if (isFile) file.readText() else null
    }

    actual suspend fun readBytesFromFile(fileName: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = resolveEntryPath(fileName)
        return@withContext if (file.exists() && file.isFile) file.readBytes() else null
    }

    actual suspend fun listFiles(): List<String> = withContext(Dispatchers.IO) {
        return@withContext dataDir.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }?.map { it.name } ?: emptyList()
    }

    actual suspend fun listFiles(parentDir: String): List<String> = withContext(Dispatchers.IO) {
        val base = resolveEntryPath(parentDir)
        return@withContext base.listFiles()?.filter { it.isFile }?.map { it.name } ?: emptyList()
    }

    actual suspend fun listDirectories(parentDir: String?): List<String> = withContext(Dispatchers.IO) {
        val base = if (parentDir != null) resolveEntryPath(parentDir) else dataDir
        return@withContext base.listFiles()?.filter { it.isDirectory }?.map { it.name } ?: emptyList()
    }

    actual suspend fun deleteFile(fileName: String): Boolean = withContext(Dispatchers.IO) {
        val file = resolveEntryPath(fileName)
        val success = if (file.exists()) file.delete() else false
        if (success) AppLogger.d("LocalFileStorage", "🗑️ 文件已删除: $fileName")
        return@withContext success
    }

    actual suspend fun deleteDirectory(dirName: String): Boolean = withContext(Dispatchers.IO) {
        val dir = resolveEntryPath(dirName)
        val success = dir.deleteRecursively()
        // 失败时必须留下日志：静默失败会导致"注册已删除但磁盘文件仍在"的假删除
        if (success) {
            AppLogger.i("LocalFileStorage", "🗑️ 目录已递归删除: ${dir.absolutePath}")
        } else {
            AppLogger.w("LocalFileStorage", "⚠️ 目录删除失败（不存在或被占用）: ${dir.absolutePath}")
        }
        return@withContext success
    }

    actual suspend fun moveDirectory(sourceDirName: String, targetDirName: String): Boolean = withContext(Dispatchers.IO) {
        val src = resolveEntryPath(sourceDirName)
        val dst = resolveEntryPath(targetDirName)
        if (!src.exists()) return@withContext false
        return@withContext try {
            dst.parentFile?.let { if (!it.exists()) it.mkdirs() }
            try {
                Files.move(src.toPath(), dst.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(src.toPath(), dst.toPath())
            }
            AppLogger.i("LocalFileStorage", "📦 目录已原子移动: ${src.absolutePath} -> ${dst.absolutePath}")
            true
        } catch (e: Exception) {
            AppLogger.w(
                "LocalFileStorage",
                "⚠️ 目录移动失败: ${src.absolutePath} -> ${dst.absolutePath}: ${e::class.simpleName}: ${e.message}"
            )
            false
        }
    }

    actual suspend fun deleteDirectoryFast(dirName: String): Boolean = withContext(Dispatchers.IO) {
        val dir = resolveEntryPath(dirName)
        if (!dir.exists()) return@withContext false
        val startNs = System.nanoTime()
        return@withContext try {
            val rootPath = dir.toPath()
            val files = ArrayList<Path>()
            val dirs = ArrayList<Path>()
            Files.walk(rootPath).use { stream ->
                stream.forEach { path ->
                    if (Files.isDirectory(path)) {
                        dirs.add(path)
                    } else {
                        files.add(path)
                    }
                }
            }

            var hasFailure = false
            val semaphore = Semaphore(8)
            coroutineScope {
                files.chunked(256).map { chunk ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            for (filePath in chunk) {
                                try {
                                    Files.deleteIfExists(filePath)
                                } catch (_: Exception) {
                                    hasFailure = true
                                }
                            }
                        }
                    }
                }.awaitAll()
            }

            // 目录按深度从深到浅顺序删除
            dirs.sortWith(Comparator.comparingInt<Path> { it.nameCount }.reversed())
            for (dirPath in dirs) {
                try {
                    Files.deleteIfExists(dirPath)
                } catch (_: Exception) {
                    hasFailure = true
                }
            }

            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            val success = !hasFailure && !dir.exists()
            if (success) {
                AppLogger.i("LocalFileStorage", "🗑️ 目录已并发删除: ${dir.absolutePath} (文件=${files.size}, 目录=${dirs.size}, 耗时=${elapsedMs}ms)")
            } else {
                AppLogger.w("LocalFileStorage", "⚠️ 目录并发删除部分失败: ${dir.absolutePath} (耗时=${elapsedMs}ms)")
            }
            success
        } catch (e: Exception) {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            AppLogger.w("LocalFileStorage", "⚠️ 目录并发删除异常，回退标准递归删除: ${dir.absolutePath} (耗时=${elapsedMs}ms): ${e.message}")
            dir.deleteRecursively()
        }
    }

    actual suspend fun exists(fileName: String): Boolean = withContext(Dispatchers.IO) {
        return@withContext resolveEntryPath(fileName).exists()
    }

    actual suspend fun getFilePath(fileName: String): String = withContext(Dispatchers.IO) {
        return@withContext resolveEntryPath(fileName).absolutePath
    }
}