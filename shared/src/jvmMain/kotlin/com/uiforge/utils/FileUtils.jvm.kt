package com.uiforge.utils

import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 辅助：如果路径是相对的，则解析为绝对路径 */
private fun resolve(path: String): String {
    if (path.startsWith("http") || path.startsWith("data:")) return path
    val file = File(path)
    if (file.isAbsolute) return path
    GlobalAppEnv.remapTemplatePath(path)?.let { remapped -> return File(remapped).absolutePath }
    val root = GlobalAppEnv.currentRootPath.ifBlank { File(com.uiforge.userHomePath, ".uiforge").absolutePath }
    return File(root, path).absolutePath
}

actual fun Throwable.getPlatformStackTrace(): String {
    return this.stackTraceToString()
}

actual suspend fun getLocalFileSize(filePath: String): Long = withContext(Dispatchers.IO) {
    return@withContext File(resolve(filePath)).length()
}

actual suspend fun renameLocalFile(oldPath: String, newPath: String): Boolean = withContext(Dispatchers.IO) {
    return@withContext File(resolve(oldPath)).renameTo(File(resolve(newPath)))
}

actual suspend fun getLocalFileLastModified(filePath: String): Long = withContext(Dispatchers.IO) {
    return@withContext File(resolve(filePath)).lastModified()
}

actual suspend fun deleteLocalFile(filePath: String): Boolean = withContext(Dispatchers.IO) {
    return@withContext File(resolve(filePath)).delete()
}

actual suspend fun listFilesInLocalDirectory(dirPath: String): List<String> = withContext(Dispatchers.IO) {
    val dir = File(resolve(dirPath))
    if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()
    return@withContext dir.listFiles()?.filter { it.isFile }?.map { it.absolutePath } ?: emptyList()
}

actual suspend fun readLocalFileBytes(filePath: String): ByteArray? = withContext(Dispatchers.IO) {
    return@withContext try {
        val file = File(resolve(filePath))
        if (file.exists()) file.readBytes() else null
    } catch (e: Exception) {
        null
    }
}

actual suspend fun isFileExists(filePath: String): Boolean = withContext(Dispatchers.IO) {
    return@withContext try {
        File(resolve(filePath)).exists()
    } catch (e: Exception) {
        false
    }
}

actual suspend fun appendToLocalFile(filePath: String, content: String): Boolean = withContext(Dispatchers.IO) {
    return@withContext try {
        File(resolve(filePath)).appendText(content)
        true
    } catch (e: Exception) {
        false
    }
}

actual fun ByteArray.calculateMd5(): String {
    val md = MessageDigest.getInstance("MD5")
    val digest = md.digest(this)
    return digest.joinToString("") { "%02x".format(it) }
}

actual suspend fun executeSystemCommand(
    command: String,
    args: List<String>,
    onLog: (String) -> Unit
): Boolean = withContext(Dispatchers.IO) {
    val resolvedCmd = if (command == "python" || command == "python3") {
        PythonEnvResolver.resolvePythonExecutable() ?: command
    } else {
        command
    }
    val fullCmd = listOf(resolvedCmd) + args
    AppLogger.i("SystemCommand", "[RAW COMMAND EXEC] ${fullCmd.joinToString(" ")}")
    val startMs = System.currentTimeMillis()
    CommandLogger.logStart("SystemCommand", fullCmd)
    return@withContext try {
        val process = ProcessBuilder(fullCmd)
            .redirectErrorStream(true)
            .start()
        
        val outputBuilder = StringBuilder()
        process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach { 
                outputBuilder.appendLine(it)
                // 确保在主线程上调用 UI 回调
                withContext(Dispatchers.Main) { onLog(it) }
            }
        }
        
        val exitCode = process.waitFor()
        CommandLogger.logResult(
            tag = "SystemCommand",
            command = fullCmd,
            exitCode = exitCode,
            durationMs = System.currentTimeMillis() - startMs,
            output = outputBuilder.toString()
        )
        if (exitCode != 0) {
            withContext(Dispatchers.Main) { onLog("Process exited with non-zero code: $exitCode") }
        }
        exitCode == 0
    } catch (e: Exception) {
        CommandLogger.logResult(
            tag = "SystemCommand",
            command = fullCmd,
            exitCode = -1,
            durationMs = System.currentTimeMillis() - startMs,
            error = e
        )
        withContext(Dispatchers.Main) { onLog("Failed to execute command: ${e.message}") }
        false
    }
}

actual suspend fun calculateFileHash(filePath: String): String? = withContext(Dispatchers.IO) {
    try {
        val file = File(resolve(filePath))
        if (!file.exists() || !file.isFile) return@withContext null
        
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            var bytesRead: Int
            while (input.read(buffer).also { bytesRead = it } != -1) {
                md.update(buffer, 0, bytesRead)
            }
        }
        val digest = md.digest()
        digest.joinToString("") { "%02x".format(it) }
    } catch (e: Exception) {
        AppLogger.e("FileUtils", "计算文件哈希失败: ${e.message}")
        null
    }
}

actual suspend fun copyLocalFile(sourcePath: String, destPath: String): Boolean = withContext(Dispatchers.IO) {
    try {
        val sourceFile = File(resolve(sourcePath))
        if (!sourceFile.exists() || !sourceFile.isFile) return@withContext false
        
        val destFile = File(resolve(destPath))
        destFile.parentFile?.mkdirs()
        
        // 流式复制，避免 OOM
        sourceFile.inputStream().use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output, 8192)
            }
        }
        true
    } catch (e: Exception) {
        AppLogger.e("FileUtils", "文件复制失败: ${e.message}")
        false
    }
}



actual suspend fun readLocalFileTail(filePath: String, maxLines: Int): String? = withContext(Dispatchers.IO) {
    try {
        val file = File(resolve(filePath))
        if (!file.exists()) return@withContext null
        
        java.io.RandomAccessFile(file, "r").use { raf ->
            val fileLength = raf.length()
            if (fileLength == 0L) return@withContext ""
            
            var pos = fileLength - 1
            var lines = 0
            
            while (pos >= 0) {
                raf.seek(pos)
                val c = raf.readByte().toInt().toChar()
                if (c == '\n') {
                    lines++
                    if (lines == maxLines) {
                        pos++
                        break
                    }
                }
                pos--
            }
            if (pos < 0) pos = 0
            raf.seek(pos)
            val bytes = ByteArray((fileLength - pos).toInt())
            raf.readFully(bytes)
            return@withContext String(bytes, Charsets.UTF_8)
        }
    } catch (e: Exception) {
        null
    }
}

actual suspend fun streamLocalFileLines(filePath: String, onChunk: (List<String>) -> Unit) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    try {
        val file = java.io.File(resolve(filePath))
        if (!file.exists()) return@withContext
        file.useLines { lines ->
            val chunk = mutableListOf<String>()
            for (line in lines) {
                chunk.add(line)
                if (chunk.size >= 3000) {
                    val currentChunk = chunk.toList()
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onChunk(currentChunk) }
                    chunk.clear()
                    kotlinx.coroutines.yield()
                }
            }
            if (chunk.isNotEmpty()) {
                val currentChunk = chunk.toList()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onChunk(currentChunk) }
            }
        }
    } catch (e: Exception) {
        com.uiforge.utils.AppLogger.e("FileUtils", "流式读取失败: ${e.message}", e)
    }
}

actual suspend fun isLocalDirectory(dirPath: String): Boolean = withContext(Dispatchers.IO) {
    try {
        val file = File(resolve(dirPath))
        file.exists() && file.isDirectory
    } catch (_: Exception) {
        false
    }
}
