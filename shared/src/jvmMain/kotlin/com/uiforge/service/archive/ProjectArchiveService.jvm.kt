package com.uiforge.service.archive

import com.uiforge.model.archive.ProjectArchiveInspectResult
import com.uiforge.model.archive.ProjectArchiveManifest
import com.uiforge.model.archive.ProjectArchiveProgress
import com.uiforge.model.archive.ProjectArchiveResult
import com.uiforge.model.archive.ProjectArchiveScanResult
import com.uiforge.model.archive.ProjectImportConflictStrategy
import com.uiforge.utils.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * JVM 桌面端项目打包归档与导入服务实现。
 *
 * 采用原生 [ZipOutputStream] 和 [ZipFile] 流式读写，具备 Zip Slip 防御、
 * 路径清洗（移除 projectDir / gameProjectPath）、临时目录解压原子替换等安全特性。
 */
actual object ProjectArchiveService {
    private const val TAG = "ProjectArchiveService"
    private const val BUFFER_SIZE = 64 * 1024 // 64 KB 缓冲区
    private const val MAX_PRELOAD_FILE_BYTES = 16L * 1024 * 1024 // 16 MB 以上直接流式写入，防 OOM
    private const val PROGRESS_THROTTLE_MS = 80L

    private const val MAX_ENTRIES_LIMIT = 20_000
    private const val MAX_UNPACK_BYTES_LIMIT = 2L * 1024 * 1024 * 1024 // 2 GB

    /** 本身已经压缩的二进制扩展名，打包时使用 STORED 直存跳过二次 DEFLATED 压缩 */
    private val PRE_COMPRESSED_EXTENSIONS = setOf(
        "png", "jpg", "jpeg", "webp", "gif", "apng",
        "mp4", "webm", "mov", "mp3", "ogg", "m4a", "aac",
        "zip", "gz", "7z", "rar", "woff2", "pdf"
    )

    private val workerParallelism: Int
        get() = Runtime.getRuntime().availableProcessors().coerceIn(2, 8)

    private val jsonHelper = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    actual val isSupported: Boolean = true

    /**
     * 待打包的单个文件扫描条目。
     */
    private data class FileScanEntry(
        val file: File,
        val relativePath: String,
        val sizeBytes: Long
    )

    /**
     * 单个子目录的扫描统计聚合结果（各线程局部无锁累积）。
     */
    private data class ScanChunkResult(
        val entries: List<FileScanEntry> = emptyList(),
        val pageCount: Int = 0,
        val assetCount: Int = 0,
        val coreFileCount: Int = 0,
        val coreTotalBytes: Long = 0L,
        val aiSessionFileCount: Int = 0,
        val aiSessionTotalBytes: Long = 0L
    )

    /**
     * 并发预处理完成后的待写盘 Zip 条目。
     */
    private sealed class PreparedZipItem {
        abstract val entry: FileScanEntry

        data class InMemory(
            override val entry: FileScanEntry,
            val data: ByteArray,
            val useStored: Boolean,
            val crc32: Long
        ) : PreparedZipItem()

        data class StreamLargeFile(
            override val entry: FileScanEntry
        ) : PreparedZipItem()
    }

    override fun toString(): String = TAG

    private fun isPreCompressed(relativePath: String): Boolean {
        val ext = relativePath.substringAfterLast('.', "").lowercase()
        return ext.isNotEmpty() && ext in PRE_COMPRESSED_EXTENSIONS
    }

    /**
     * 按顶层及二级子目录多线程并发扫描工程目录，并在进入排除目录前直接剪枝。
     */
    private suspend fun scanDirectoryParallel(
        rootDir: File,
        includeAiSessionsForEntries: Boolean,
        skipAiDirs: Boolean,
        collectEntries: Boolean
    ): ScanChunkResult = coroutineScope {
        val rootPath = rootDir.toPath()
        val semaphore = Semaphore(workerParallelism)
        val rootEntries = rootDir.listFiles().orEmpty()

        val rootFiles = mutableListOf<File>()
        val scanDirs = mutableListOf<File>()

        for (child in rootEntries) {
            if (child.isFile) {
                rootFiles.add(child)
            } else if (child.isDirectory) {
                val relDir = ProjectArchiveFilter.normalizeRelativePath(rootPath.relativize(child.toPath()).toString())
                if (ProjectArchiveFilter.shouldSkipDirectory(relDir, includeAiSessions = !skipAiDirs)) {
                    continue
                }
                // 对 assets 等包含大量子目录的节点做二级拆分，提升多核并发度
                val subChildren = child.listFiles().orEmpty()
                val subDirs = subChildren.filter { it.isDirectory }
                if (subDirs.size >= 4) {
                    rootFiles.addAll(subChildren.filter { it.isFile })
                    for (subDir in subDirs) {
                        val subRel = ProjectArchiveFilter.normalizeRelativePath(rootPath.relativize(subDir.toPath()).toString())
                        if (!ProjectArchiveFilter.shouldSkipDirectory(subRel, includeAiSessions = !skipAiDirs)) {
                            scanDirs.add(subDir)
                        }
                    }
                } else {
                    scanDirs.add(child)
                }
            }
        }

        fun scanFiles(files: Sequence<File>): ScanChunkResult {
            val entries = if (collectEntries) mutableListOf<FileScanEntry>() else null
            var pageCount = 0
            var assetCount = 0
            var coreFileCount = 0
            var coreTotalBytes = 0L
            var aiSessionFileCount = 0
            var aiSessionTotalBytes = 0L

            for (file in files) {
                if (!file.isFile) continue
                val relPath = ProjectArchiveFilter.normalizeRelativePath(rootPath.relativize(file.toPath()).toString())
                val size = file.length()

                if (ProjectArchiveFilter.isAiSessionPath(relPath)) {
                    aiSessionFileCount++
                    aiSessionTotalBytes += size
                    if (collectEntries && includeAiSessionsForEntries &&
                        ProjectArchiveFilter.shouldInclude(relPath, includeAiSessions = true)
                    ) {
                        entries?.add(FileScanEntry(file, relPath, size))
                    }
                } else if (ProjectArchiveFilter.shouldInclude(relPath, includeAiSessions = false)) {
                    coreFileCount++
                    coreTotalBytes += size
                    if (ProjectArchiveFilter.isPagePath(relPath)) {
                        pageCount++
                    } else if (ProjectArchiveFilter.isAssetPath(relPath)) {
                        assetCount++
                    }
                    if (collectEntries) {
                        entries?.add(FileScanEntry(file, relPath, size))
                    }
                }
            }

            return ScanChunkResult(
                entries = entries ?: emptyList(),
                pageCount = pageCount,
                assetCount = assetCount,
                coreFileCount = coreFileCount,
                coreTotalBytes = coreTotalBytes,
                aiSessionFileCount = aiSessionFileCount,
                aiSessionTotalBytes = aiSessionTotalBytes
            )
        }

        val rootChunk = async(Dispatchers.IO) {
            semaphore.withPermit {
                scanFiles(rootFiles.asSequence())
            }
        }

        val dirChunks = scanDirs.map { dir ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val walkedFiles = dir.walkTopDown()
                        .onEnter { subDir ->
                            val relDir = ProjectArchiveFilter.normalizeRelativePath(rootPath.relativize(subDir.toPath()).toString())
                            !ProjectArchiveFilter.shouldSkipDirectory(relDir, includeAiSessions = !skipAiDirs)
                        }
                        .filter { it.isFile }
                    scanFiles(walkedFiles)
                }
            }
        }

        val allChunks = listOf(rootChunk.await()) + dirChunks.awaitAll()
        val mergedEntries = if (collectEntries) ArrayList<FileScanEntry>(allChunks.sumOf { it.entries.size }) else emptyList()
        var pageCount = 0
        var assetCount = 0
        var coreFileCount = 0
        var coreTotalBytes = 0L
        var aiSessionFileCount = 0
        var aiSessionTotalBytes = 0L

        for (chunk in allChunks) {
            if (collectEntries && mergedEntries is ArrayList<FileScanEntry>) {
                mergedEntries.addAll(chunk.entries)
            }
            pageCount += chunk.pageCount
            assetCount += chunk.assetCount
            coreFileCount += chunk.coreFileCount
            coreTotalBytes += chunk.coreTotalBytes
            aiSessionFileCount += chunk.aiSessionFileCount
            aiSessionTotalBytes += chunk.aiSessionTotalBytes
        }

        ScanChunkResult(
            entries = mergedEntries,
            pageCount = pageCount,
            assetCount = assetCount,
            coreFileCount = coreFileCount,
            coreTotalBytes = coreTotalBytes,
            aiSessionFileCount = aiSessionFileCount,
            aiSessionTotalBytes = aiSessionTotalBytes
        )
    }

    /**
     * 扫描工程目录并统计待导出文件的核心信息（多线程并行扫描 + 剪枝）。
     */
    actual suspend fun scanProjectForExport(projectDir: String): ProjectArchiveScanResult? = withContext(Dispatchers.IO) {
        val rootDir = File(projectDir)
        if (!rootDir.exists() || !rootDir.isDirectory) {
            AppLogger.w(TAG, "扫描工程失败，目录不存在: $projectDir")
            return@withContext null
        }

        val templateJsonFile = File(rootDir, ProjectArchiveFilter.TEMPLATE_FILE_NAME)
        if (!templateJsonFile.exists() || !templateJsonFile.isFile) {
            AppLogger.w(TAG, "扫描工程失败，缺少 template.json: $projectDir")
            return@withContext null
        }

        val result = scanDirectoryParallel(
            rootDir = rootDir,
            includeAiSessionsForEntries = false,
            skipAiDirs = false, // 扫描阶段需统计 AI 会话大小供 UI 勾选提示
            collectEntries = false
        )

        ProjectArchiveScanResult(
            projectDir = rootDir.absolutePath.replace('\\', '/'),
            projectName = rootDir.name,
            pageCount = result.pageCount,
            assetCount = result.assetCount,
            coreFileCount = result.coreFileCount,
            coreTotalBytes = result.coreTotalBytes,
            aiSessionFileCount = result.aiSessionFileCount,
            aiSessionTotalBytes = result.aiSessionTotalBytes
        )
    }

    /**
     * 导出项目工程为 Zip 归档文件（多线程并行扫描 + 并发预处理流水线 + 进度节流）。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    actual suspend fun exportProject(
        projectDir: String,
        projectName: String,
        targetZipPath: String,
        includeAiSessions: Boolean,
        appVersion: String,
        onProgress: (ProjectArchiveProgress) -> Unit
    ): ProjectArchiveResult = withContext(Dispatchers.IO) {
        val rootDir = File(projectDir)
        if (!rootDir.exists() || !rootDir.isDirectory) {
            return@withContext ProjectArchiveResult(
                success = false,
                errorMessage = "工程源目录不存在: $projectDir"
            )
        }

        val targetZip = File(targetZipPath)
        val parentDir = targetZip.parentFile
        if (parentDir != null && !parentDir.exists()) {
            parentDir.mkdirs()
        }

        val tmpZip = File("${targetZipPath}.tmp")
        if (tmpZip.exists()) {
            tmpZip.delete()
        }

        // 1. 多线程并发扫描需导出的文件清单（剪枝跳过黑名单目录及未勾选的 AI 会话目录）
        val scanResult = scanDirectoryParallel(
            rootDir = rootDir,
            includeAiSessionsForEntries = includeAiSessions,
            skipAiDirs = !includeAiSessions,
            collectEntries = true
        )
        val scanEntries = scanResult.entries
        val pageCount = scanResult.pageCount
        val assetCount = scanResult.assetCount
        val totalRawBytes = scanResult.coreTotalBytes + if (includeAiSessions) scanResult.aiSessionTotalBytes else 0L

        // 生成 Manifest 数据
        val manifest = ProjectArchiveManifest(
            packageFormatVersion = "1.0",
            appVersion = appVersion,
            projectName = projectName,
            pageCount = pageCount,
            assetCount = assetCount,
            includesAiSessions = includeAiSessions,
            exportedAt = System.currentTimeMillis(),
            totalRawBytes = totalRawBytes
        )
        val manifestBytes = jsonHelper.encodeToString(manifest).toByteArray(StandardCharsets.UTF_8)
        val totalFiles = scanEntries.size + 1 // 包含 manifest.json
        val totalBytes = totalRawBytes + manifestBytes.size

        var processedFiles = 0
        var processedBytes = 0L
        var lastNotifyTimeMs = 0L

        fun notifyProgress(currentFile: String, force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!force && now - lastNotifyTimeMs < PROGRESS_THROTTLE_MS) return
            lastNotifyTimeMs = now
            val fraction = if (totalBytes > 0) (processedBytes.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f) else 1f
            onProgress(
                ProjectArchiveProgress(
                    currentFile = currentFile,
                    processedFiles = processedFiles,
                    totalFiles = totalFiles,
                    processedBytes = processedBytes,
                    totalBytes = totalBytes,
                    fraction = fraction
                )
            )
        }

        val parallelism = workerParallelism
        try {
            ZipOutputStream(FileOutputStream(tmpZip).buffered(BUFFER_SIZE)).use { zos ->
                // 1. 写出 manifest.json
                val manifestEntry = ZipEntry(ProjectArchiveFilter.MANIFEST_FILE_NAME)
                zos.putNextEntry(manifestEntry)
                zos.write(manifestBytes)
                zos.closeEntry()
                processedFiles++
                processedBytes += manifestBytes.size
                notifyProgress(ProjectArchiveFilter.MANIFEST_FILE_NAME, force = true)

                // 2. 多线程生产者-消费者流水线：并行预读/清洗/计算 CRC32，主写协程顺序落盘
                val semaphore = Semaphore(parallelism)
                coroutineScope {
                    val preparedChannel = Channel<kotlinx.coroutines.Deferred<PreparedZipItem>>(capacity = parallelism * 2)

                    val producerJob = launch(Dispatchers.IO) {
                        try {
                            for (entry in scanEntries) {
                                val deferred = async(Dispatchers.IO) {
                                    semaphore.withPermit {
                                        if (entry.relativePath == ProjectArchiveFilter.TEMPLATE_FILE_NAME) {
                                            val sanitizedJsonBytes = sanitizeTemplateJsonForExport(entry.file)
                                            PreparedZipItem.InMemory(
                                                entry = entry,
                                                data = sanitizedJsonBytes,
                                                useStored = false,
                                                crc32 = 0L
                                            )
                                        } else if (entry.sizeBytes > MAX_PRELOAD_FILE_BYTES) {
                                            PreparedZipItem.StreamLargeFile(entry)
                                        } else {
                                            val data = entry.file.readBytes()
                                            val useStored = isPreCompressed(entry.relativePath)
                                            val crcValue = if (useStored) {
                                                val crc = CRC32()
                                                crc.update(data)
                                                crc.value
                                            } else {
                                                0L
                                            }
                                            PreparedZipItem.InMemory(
                                                entry = entry,
                                                data = data,
                                                useStored = useStored,
                                                crc32 = crcValue
                                            )
                                        }
                                    }
                                }
                                preparedChannel.send(deferred)
                            }
                        } finally {
                            preparedChannel.close()
                        }
                    }

                    val buffer = ByteArray(BUFFER_SIZE)
                    for (deferred in preparedChannel) {
                        val prepared = deferred.await()
                        val entry = prepared.entry
                        val zipEntry = ZipEntry(entry.relativePath)

                        when (prepared) {
                            is PreparedZipItem.InMemory -> {
                                if (prepared.useStored) {
                                    zipEntry.method = ZipEntry.STORED
                                    zipEntry.size = prepared.data.size.toLong()
                                    zipEntry.compressedSize = prepared.data.size.toLong()
                                    zipEntry.crc = prepared.crc32
                                }
                                zos.putNextEntry(zipEntry)
                                zos.write(prepared.data)
                                zos.closeEntry()
                                processedBytes += entry.sizeBytes
                            }
                            is PreparedZipItem.StreamLargeFile -> {
                                zos.putNextEntry(zipEntry)
                                FileInputStream(entry.file).buffered(BUFFER_SIZE).use { fis ->
                                    var bytesRead: Int
                                    while (fis.read(buffer).also { bytesRead = it } != -1) {
                                        zos.write(buffer, 0, bytesRead)
                                        processedBytes += bytesRead
                                        notifyProgress(entry.relativePath)
                                    }
                                }
                                zos.closeEntry()
                            }
                        }

                        processedFiles++
                        notifyProgress(entry.relativePath, force = processedFiles == totalFiles)
                    }

                    producerJob.join()
                }
            }

            // 原子替换到目标 Zip
            try {
                Files.move(
                    tmpZip.toPath(),
                    targetZip.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Exception) {
                Files.move(
                    tmpZip.toPath(),
                    targetZip.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }

            AppLogger.i(TAG, "✅ 成功导出项目归档(并发=$parallelism): ${targetZip.absolutePath}, 总文件数: $totalFiles, 总大小: ${targetZip.length()} 字节")
            ProjectArchiveResult(
                success = true,
                outputPath = targetZip.absolutePath.replace('\\', '/'),
                projectName = projectName,
                fileCount = totalFiles,
                totalBytes = totalBytes
            )
        } catch (e: Throwable) {
            AppLogger.e(TAG, "❌ 导出项目归档失败: ${e.message}", e)
            if (tmpZip.exists()) {
                tmpZip.delete()
            }
            ProjectArchiveResult(
                success = false,
                errorMessage = "导出项目失败: ${e.message ?: "未知异常"}"
            )
        }
    }

    /**
     * 读取并清洗导出包中的 template.json，移除 projectDir 与 gameProjectPath。
     */
    private fun sanitizeTemplateJsonForExport(templateFile: File): ByteArray {
        val originalText = templateFile.readText(StandardCharsets.UTF_8)
        return try {
            val jsonElement = jsonHelper.parseToJsonElement(originalText)
            if (jsonElement is JsonObject) {
                val cleanedMap = jsonElement.toMutableMap()
                cleanedMap.remove("projectDir")
                cleanedMap.remove("gameProjectPath")
                jsonHelper.encodeToString(JsonObject(cleanedMap)).toByteArray(StandardCharsets.UTF_8)
            } else {
                originalText.toByteArray(StandardCharsets.UTF_8)
            }
        } catch (e: Throwable) {
            AppLogger.w(TAG, "解析 template.json 失败，原样写入: ${e.message}")
            originalText.toByteArray(StandardCharsets.UTF_8)
        }
    }

    /**
     * 预检待导入的 Zip 归档包。
     */
    actual suspend fun inspectArchive(archivePath: String): ProjectArchiveInspectResult = withContext(Dispatchers.IO) {
        val zipFileObj = File(archivePath)
        if (!zipFileObj.exists() || !zipFileObj.isFile) {
            return@withContext ProjectArchiveInspectResult(
                archivePath = archivePath,
                isValid = false,
                errorMessage = "压缩包文件不存在: $archivePath"
            )
        }

        val archiveSizeBytes = zipFileObj.length()

        val zipFile: ZipFile
        try {
            zipFile = ZipFile(zipFileObj, StandardCharsets.UTF_8)
        } catch (e: Throwable) {
            return@withContext ProjectArchiveInspectResult(
                archivePath = archivePath,
                isValid = false,
                archiveSizeBytes = archiveSizeBytes,
                errorMessage = "无效或损坏的 Zip 压缩包: ${e.message ?: "解压引擎初始化失败"}"
            )
        }

        zipFile.use { zip ->
            val entries = zip.entries().asSequence().toList()
            if (entries.isEmpty()) {
                return@withContext ProjectArchiveInspectResult(
                    archivePath = archivePath,
                    isValid = false,
                    archiveSizeBytes = archiveSizeBytes,
                    errorMessage = "压缩包为空"
                )
            }

            // 1. 安全检查 Zip Slip：排除 .. 或绝对路径条目
            for (entry in entries) {
                val name = entry.name.replace('\\', '/')
                if (name.contains("..") || name.startsWith("/") || (name.length > 2 && name[1] == ':')) {
                    return@withContext ProjectArchiveInspectResult(
                        archivePath = archivePath,
                        isValid = false,
                        archiveSizeBytes = archiveSizeBytes,
                        errorMessage = "压缩包内包含不安全的相对或绝对路径条目 (Zip Slip 威胁): ${entry.name}"
                    )
                }
            }

            // 2. 识别单层顶级包裹目录（例如整个项目外层被包在 MyProj/ 中）
            var entryPrefix = ""
            val directTemplateEntry = entries.firstOrNull { it.name.replace('\\', '/') == ProjectArchiveFilter.TEMPLATE_FILE_NAME }
            if (directTemplateEntry == null) {
                val candidateTemplate = entries.firstOrNull {
                    val n = it.name.replace('\\', '/')
                    n.endsWith("/${ProjectArchiveFilter.TEMPLATE_FILE_NAME}") && n.count { ch -> ch == '/' } == 1
                }
                if (candidateTemplate != null) {
                    val normalizedName = candidateTemplate.name.replace('\\', '/')
                    entryPrefix = normalizedName.substringBeforeLast('/') + "/"
                }
            }

            val templateEntryName = "${entryPrefix}${ProjectArchiveFilter.TEMPLATE_FILE_NAME}"
            val templateZipEntry = zip.getEntry(templateEntryName)
            if (templateZipEntry == null) {
                return@withContext ProjectArchiveInspectResult(
                    archivePath = archivePath,
                    isValid = false,
                    archiveSizeBytes = archiveSizeBytes,
                    errorMessage = "压缩包缺少核心配置文件 template.json，不是有效的 UIForge 项目归档"
                )
            }

            // 3. 读取清单文件 manifest.json（若有）
            val manifestEntryName = "${entryPrefix}${ProjectArchiveFilter.MANIFEST_FILE_NAME}"
            val manifestZipEntry = zip.getEntry(manifestEntryName)
            var manifest: ProjectArchiveManifest? = null
            if (manifestZipEntry != null) {
                try {
                    val manifestText = zip.getInputStream(manifestZipEntry).bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                    manifest = jsonHelper.decodeFromString<ProjectArchiveManifest>(manifestText)
                } catch (e: Throwable) {
                    AppLogger.w(TAG, "解析清单 manifest.json 异常，回退文件估算: ${e.message}")
                }
            }

            // 4. 解析 template.json 基础信息
            var templateProjectName = ""
            try {
                val templateText = zip.getInputStream(templateZipEntry).bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                val jsonObj = jsonHelper.parseToJsonElement(templateText) as? JsonObject
                templateProjectName = jsonObj?.get("name")?.let { (it as? JsonPrimitive)?.content }
                    ?: jsonObj?.get("title")?.let { (it as? JsonPrimitive)?.content }
                    ?: jsonObj?.get("id")?.let { (it as? JsonPrimitive)?.content }
                    ?: ""
            } catch (e: Throwable) {
                AppLogger.w(TAG, "读取 template.json 基本信息异常: ${e.message}")
            }

            // 5. 遍历条目统计
            var pageCount = 0
            var assetCount = 0
            var includesAiSessions = false
            var estimatedRawBytes = 0L

            for (entry in entries) {
                if (entry.isDirectory) continue
                val rawSize = if (entry.size >= 0) entry.size else entry.compressedSize
                estimatedRawBytes += rawSize

                val normalizedRel = ProjectArchiveFilter.normalizeRelativePath(entry.name.removePrefix(entryPrefix))
                if (ProjectArchiveFilter.isPagePath(normalizedRel)) {
                    pageCount++
                } else if (ProjectArchiveFilter.isAssetPath(normalizedRel)) {
                    assetCount++
                }
                if (ProjectArchiveFilter.isAiSessionPath(normalizedRel)) {
                    includesAiSessions = true
                }
            }

            val finalProjectName = manifest?.projectName?.ifBlank { null }
                ?: templateProjectName.ifBlank { null }
                ?: entryPrefix.trimEnd('/').ifBlank { null }
                ?: zipFileObj.nameWithoutExtension

            ProjectArchiveInspectResult(
                archivePath = archivePath,
                isValid = true,
                manifest = manifest,
                entryPrefix = entryPrefix,
                projectName = finalProjectName,
                pageCount = manifest?.pageCount ?: pageCount,
                assetCount = manifest?.assetCount ?: assetCount,
                includesAiSessions = manifest?.includesAiSessions ?: includesAiSessions,
                archiveSizeBytes = archiveSizeBytes,
                estimatedRawBytes = if (manifest?.totalRawBytes != null && manifest.totalRawBytes > 0) manifest.totalRawBytes else estimatedRawBytes
            )
        }
    }

    /**
     * 导入项目工程 Zip 归档包。
     */
    actual suspend fun importProject(
        archivePath: String,
        targetParentDir: String,
        targetProjectName: String,
        isCustomParentDir: Boolean,
        conflictStrategy: ProjectImportConflictStrategy,
        onProgress: (ProjectArchiveProgress) -> Unit
    ): ProjectArchiveResult = withContext(Dispatchers.IO) {
        // 1. 基础参数与名称校验
        val invalidChars = listOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')
        if (targetProjectName.isBlank() || targetProjectName.any { it in invalidChars }) {
            return@withContext ProjectArchiveResult(
                success = false,
                errorMessage = "目标工程名称包含非法字符: $targetProjectName"
            )
        }

        val parentDirObj = File(targetParentDir)
        if (!parentDirObj.exists()) {
            parentDirObj.mkdirs()
        }

        // 2. 预检压缩包合法性
        val inspectResult = inspectArchive(archivePath)
        if (!inspectResult.isValid) {
            return@withContext ProjectArchiveResult(
                success = false,
                errorMessage = inspectResult.errorMessage ?: "压缩包校验未通过"
            )
        }

        val sanitizedName = targetProjectName.trim().replace(" ", "_")
        var finalDirName = sanitizedName
        var targetProjectDir = File(parentDirObj, finalDirName)

        // 3. 冲突策略裁决
        if (targetProjectDir.exists()) {
            when (conflictStrategy) {
                ProjectImportConflictStrategy.CANCEL -> {
                    return@withContext ProjectArchiveResult(
                        success = false,
                        errorMessage = "已取消导入"
                    )
                }
                ProjectImportConflictStrategy.KEEP_BOTH -> {
                    var counter = 2
                    while (File(parentDirObj, "${sanitizedName}_$counter").exists()) {
                        counter++
                    }
                    finalDirName = "${sanitizedName}_$counter"
                    targetProjectDir = File(parentDirObj, finalDirName)
                }
                ProjectImportConflictStrategy.OVERWRITE -> {
                    // 后续通过 staging 和 backup 进行安全替换
                }
            }
        }

        // 4. 在父目录下创建临时解压 staging 目录
        val timestamp = System.currentTimeMillis()
        val stagingRoot = File(parentDirObj, ".import_tmp_$timestamp")
        if (stagingRoot.exists()) {
            stagingRoot.deleteRecursively()
        }
        stagingRoot.mkdirs()

        val backupDir = File(parentDirObj, ".import_bak_$timestamp")

        try {
            // 5. 流式安全解压到 staging 目录
            val zipFileObj = File(archivePath)
            ZipFile(zipFileObj, StandardCharsets.UTF_8).use { zip ->
                val entries = zip.entries().asSequence().toList()
                val entryPrefix = inspectResult.entryPrefix

                var totalExtractedBytes = 0L
                var totalEntriesCount = 0

                val validEntries = entries.filter { !it.isDirectory }
                val totalFiles = validEntries.size
                var processedFiles = 0

                val buffer = ByteArray(BUFFER_SIZE)
                for (entry in entries) {
                    totalEntriesCount++
                    if (totalEntriesCount > MAX_ENTRIES_LIMIT) {
                        throw IllegalStateException("解压条目数超过最大允许限制 ($MAX_ENTRIES_LIMIT 条)")
                    }

                    val relName = entry.name.replace('\\', '/')
                    if (!relName.startsWith(entryPrefix)) continue
                    val normalizedRel = ProjectArchiveFilter.normalizeRelativePath(relName.removePrefix(entryPrefix))
                    if (normalizedRel.isBlank()) continue

                    val outFile = File(stagingRoot, normalizedRel)
                    // 严格 Zip Slip 防御：必须在 stagingRoot 内部
                    if (!outFile.canonicalFile.toPath().startsWith(stagingRoot.canonicalFile.toPath())) {
                        throw SecurityException("潜在的 Zip Slip 路径穿越威胁: ${entry.name}")
                    }

                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        zip.getInputStream(entry).buffered(BUFFER_SIZE).use { input ->
                            FileOutputStream(outFile).buffered(BUFFER_SIZE).use { output ->
                                var bytesRead: Int
                                while (input.read(buffer).also { bytesRead = it } != -1) {
                                    totalExtractedBytes += bytesRead
                                    if (totalExtractedBytes > MAX_UNPACK_BYTES_LIMIT) {
                                        throw IllegalStateException("解压总字节数超过最大安全限制 (2 GB)")
                                    }
                                    output.write(buffer, 0, bytesRead)
                                }
                            }
                        }
                        processedFiles++
                        val fraction = if (totalFiles > 0) (processedFiles.toDouble() / totalFiles).toFloat().coerceIn(0f, 1f) else 1f
                        onProgress(
                            ProjectArchiveProgress(
                                currentFile = normalizedRel,
                                processedFiles = processedFiles,
                                totalFiles = totalFiles,
                                processedBytes = totalExtractedBytes,
                                totalBytes = inspectResult.estimatedRawBytes.coerceAtLeast(totalExtractedBytes),
                                fraction = fraction
                            )
                        )
                    }
                }
            }

            // 6. 校验解压后 template.json 存在
            val stagingTemplateFile = File(stagingRoot, ProjectArchiveFilter.TEMPLATE_FILE_NAME)
            if (!stagingTemplateFile.exists()) {
                throw IllegalStateException("解压后未在项目根目录找到 template.json")
            }

            // 7. 重写 template.json 配置
            rewriteTemplateJsonForImport(
                templateFile = stagingTemplateFile,
                targetProjectName = targetProjectName,
                targetParentDir = targetParentDir,
                isCustomParentDir = isCustomParentDir
            )

            // 8. 原子迁移 staging 目录至目标 projectDir
            if (targetProjectDir.exists()) {
                // 若目标已存在（OVERWRITE 模式），先备份旧目录
                Files.move(
                    targetProjectDir.toPath(),
                    backupDir.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            }

            try {
                Files.move(
                    stagingRoot.toPath(),
                    targetProjectDir.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
                // 成功后删除旧备份
                if (backupDir.exists()) {
                    backupDir.deleteRecursively()
                }
            } catch (moveEx: Throwable) {
                // 移动失败，尝试恢复旧备份
                AppLogger.e(TAG, "移动 staging 至目标目录失败，尝试回滚备份: ${moveEx.message}")
                if (backupDir.exists()) {
                    try {
                        Files.move(
                            backupDir.toPath(),
                            targetProjectDir.toPath(),
                            StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING
                        )
                    } catch (rollbackEx: Throwable) {
                        AppLogger.e(TAG, "回滚旧备份严重失败: ${rollbackEx.message}")
                    }
                }
                throw moveEx
            }

            val finalPath = targetProjectDir.absolutePath.replace('\\', '/')
            AppLogger.i(TAG, "🎉 项目成功导入至: $finalPath, 名称: $targetProjectName")
            ProjectArchiveResult(
                success = true,
                outputPath = finalPath,
                projectName = targetProjectName,
                fileCount = targetProjectDir.walkTopDown().filter { it.isFile }.count(),
                totalBytes = targetProjectDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            )
        } catch (e: Throwable) {
            AppLogger.e(TAG, "❌ 导入项目失败: ${e.message}", e)
            if (stagingRoot.exists()) {
                stagingRoot.deleteRecursively()
            }
            ProjectArchiveResult(
                success = false,
                errorMessage = "导入项目失败: ${e.message ?: "未知异常"}"
            )
        }
    }

    /**
     * 重写解压后的 template.json，修正工程名称与自定义路径。
     */
    private fun rewriteTemplateJsonForImport(
        templateFile: File,
        targetProjectName: String,
        targetParentDir: String,
        isCustomParentDir: Boolean
    ) {
        val originalText = templateFile.readText(StandardCharsets.UTF_8)
        val jsonObj = try {
            jsonHelper.parseToJsonElement(originalText) as? JsonObject
        } catch (e: Throwable) {
            AppLogger.w(TAG, "解析 template.json 为 JsonObject 失败: ${e.message}")
            null
        }

        val map = jsonObj?.toMutableMap() ?: mutableMapOf()
        map["name"] = JsonPrimitive(targetProjectName)
        map["title"] = JsonPrimitive(targetProjectName)
        map.remove("gameProjectPath")

        if (isCustomParentDir) {
            val normalizedParent = targetParentDir.replace('\\', '/').trimEnd('/')
            map["projectDir"] = JsonPrimitive(normalizedParent)
        } else {
            map.remove("projectDir")
        }

        templateFile.writeText(jsonHelper.encodeToString(JsonObject(map)), StandardCharsets.UTF_8)
    }
}
