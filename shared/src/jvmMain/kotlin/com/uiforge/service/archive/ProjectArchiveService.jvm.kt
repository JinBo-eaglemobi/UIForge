package com.uiforge.service.archive

import com.uiforge.model.archive.ProjectArchiveFileCategory
import com.uiforge.model.archive.ProjectArchiveFileEntry
import com.uiforge.model.archive.ProjectArchiveInspectResult
import com.uiforge.model.archive.ProjectArchiveManifest
import com.uiforge.model.archive.ProjectArchiveProgress
import com.uiforge.model.archive.ProjectArchiveResult
import com.uiforge.model.archive.ProjectArchiveScanResult
import com.uiforge.model.archive.ProjectImportConflictStrategy
import com.uiforge.service.GitIgnoreMatcher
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
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.nio.file.FileVisitOption
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * JVM 桌面端项目打包归档与导入服务实现。
 *
 * 采用原生 [ZipOutputStream] 和 [ZipFile] 纯流式读写，具备 Zip Slip 防御、
 * 路径清洗（移除 projectDir / gameProjectPath）、临时目录多线程并发解压原子替换等安全特性。
 */
actual object ProjectArchiveService {
    private const val TAG = "ProjectArchiveService"
    private const val BUFFER_SIZE = 64 * 1024 // 64 KB 缓冲区
    private const val PROGRESS_THROTTLE_MS = 80L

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
        val aiSessionTotalBytes: Long = 0L,
        val ignoredByRulesCount: Int = 0
    )

    /**
     * 并发预处理完成后的待写盘 Zip 条目（纯流式，不缓存业务文件字节数组到内存）。
     */
    private sealed class PreparedZipItem {
        abstract val entry: FileScanEntry

        /** template.json 等极小元数据脱敏后的字节流 */
        data class SanitizedTemplate(
            override val entry: FileScanEntry,
            val data: ByteArray
        ) : PreparedZipItem()

        /** 已预压缩的二进制文件（STORED 直存，工作线程已流式算完 CRC32，写入端流式边读边写） */
        data class StreamStored(
            override val entry: FileScanEntry,
            val crc32: Long,
            val sizeBytes: Long
        ) : PreparedZipItem()

        /** 普通文件（DEFLATED 流式边读边写直入 ZipOutputStream） */
        data class StreamDeflated(
            override val entry: FileScanEntry
        ) : PreparedZipItem()
    }

    override fun toString(): String = TAG

    private fun isPreCompressed(relativePath: String): Boolean {
        val ext = relativePath.substringAfterLast('.', "").lowercase()
        return ext.isNotEmpty() && ext in PRE_COMPRESSED_EXTENSIONS
    }

    /**
     * 解析 template.json 中引用的内部游戏工程目录相对前缀（如位于当前工程根目录下）。
     * 若存在且位于工程内部，则生成规范化目录前缀（带末尾斜杠），用于在打包导出时跳过运行时工程目录。
     */
    private fun resolveInternalGameProjectDirPrefix(rootDir: File): String? {
        return try {
            val templateFile = File(rootDir, ProjectArchiveFilter.TEMPLATE_FILE_NAME)
            if (!templateFile.exists() || !templateFile.isFile) return null
            val text = templateFile.readText(StandardCharsets.UTF_8)
            val jsonElement = jsonHelper.parseToJsonElement(text)
            if (jsonElement !is JsonObject) return null
            val gamePathStr = (jsonElement["gameProjectPath"] as? JsonPrimitive)?.content?.trim()
            if (gamePathStr.isNullOrEmpty()) return null

            val gameDir = File(gamePathStr).canonicalFile
            val rootDirCanonical = rootDir.canonicalFile
            val gameDirPath = gameDir.toPath()
            val rootDirPath = rootDirCanonical.toPath()

            if (gameDirPath != rootDirPath && gameDirPath.startsWith(rootDirPath)) {
                val rel = rootDirPath.relativize(gameDirPath).toString().replace('\\', '/')
                val normalized = ProjectArchiveFilter.normalizeRelativePath(rel).trimEnd('/')
                if (normalized.isNotEmpty()) "$normalized/" else null
            } else {
                null
            }
        } catch (e: Throwable) {
            AppLogger.w(TAG, "解析内部游戏工程目录前缀失败: ${e.message}")
            null
        }
    }

    /**
     * 单个目录作用域下的忽略规则清单。
     *
     * @property scopeDirPrefix 作用域相对目录前缀（根目录为 `""`，子目录如 `"assets/import/"`，末尾带 `/`）
     * @property rules 当前目录下配置解析出的忽略规则列表
     */
    private data class ScopedIgnoreRules(
        val scopeDirPrefix: String,
        val rules: List<GitIgnoreMatcher.Rule>
    )

    /**
     * 读取指定物理目录下的忽略规则配置并合并。
     * 按顺序检查 [ProjectArchiveFilter.IGNORE_FILE_NAMES]（.gitignore / .ignore / .uiforgeignore）。
     */
    private fun loadIgnoreRulesForDir(dir: File, scopeDirPrefix: String): ScopedIgnoreRules? {
        val mergedRules = mutableListOf<GitIgnoreMatcher.Rule>()
        for (ignoreFileName in ProjectArchiveFilter.IGNORE_FILE_NAMES) {
            val file = File(dir, ignoreFileName)
            if (file.exists() && file.isFile) {
                try {
                    val content = file.readText(StandardCharsets.UTF_8)
                    val rules = GitIgnoreMatcher.parse(content)
                    if (rules.isNotEmpty()) {
                        mergedRules.addAll(rules)
                    }
                } catch (e: Throwable) {
                    AppLogger.w(TAG, "读取忽略规则文件失败: ${file.absolutePath}, ${e.message}")
                }
            }
        }
        return if (mergedRules.isNotEmpty()) {
            ScopedIgnoreRules(scopeDirPrefix = scopeDirPrefix, rules = mergedRules)
        } else {
            null
        }
    }

    /**
     * 判定指定相对路径是否被忽略规则栈排除。
     *
     * 按 [ruleStack] 从父目录到子目录顺序遍历，若 [scopeDirPrefix] 为空或 [relativePath] 以其为前缀，
     * 剥离前缀得到作用域内相对路径，逐条匹配 `rule.regex`（若为目录且 `!rule.dirOnly`，同时测试路径本身），
     * 最后命中的规则决定 `excluded = !rule.negated`。
     */
    private fun isExcludedByIgnoreRules(
        relativePath: String,
        isDirectory: Boolean,
        ruleStack: List<ScopedIgnoreRules>
    ): Boolean {
        var excluded = false
        val cleanRelPath = ProjectArchiveFilter.normalizeRelativePath(relativePath)

        for (scope in ruleStack) {
            val scopedPath = when {
                scope.scopeDirPrefix.isEmpty() -> cleanRelPath
                cleanRelPath.startsWith(scope.scopeDirPrefix) -> cleanRelPath.removePrefix(scope.scopeDirPrefix)
                else -> continue
            }
            if (scopedPath.isEmpty()) continue

            for (rule in scope.rules) {
                val matched = if (isDirectory) {
                    val pathWithoutSlash = scopedPath.trimEnd('/')
                    val pathWithSlash = "$pathWithoutSlash/"
                    if (rule.dirOnly) {
                        rule.regex.matches(pathWithoutSlash) || rule.regex.matches(pathWithSlash)
                    } else {
                        rule.regex.matches(pathWithoutSlash) || rule.regex.matches(pathWithSlash)
                    }
                } else {
                    if (rule.dirOnly) {
                        // 目录专用规则只匹配处于该目录下的子文件
                        scopedPath.contains('/') && rule.regex.matches(scopedPath)
                    } else {
                        rule.regex.matches(scopedPath)
                    }
                }
                if (matched) {
                    excluded = !rule.negated
                }
            }
        }
        return excluded
    }

    /**
     * 当目录被忽略规则排除时，判定是否可安全直接对子树剪枝（[FileVisitResult.SKIP_SUBTREE]）。
     *
     * 仅当规则栈中后续不存在可能重新包含该目录子项的 `negated` 反选规则时返回 `true`。
     */
    private fun canSkipSubtreeByIgnoreRules(
        relativeDirPath: String,
        ruleStack: List<ScopedIgnoreRules>
    ): Boolean {
        val cleanRelDir = ProjectArchiveFilter.normalizeRelativePath(relativeDirPath).trimEnd('/')
        var lastExcludingRuleIndex = -1
        val applicableRules = mutableListOf<Pair<ScopedIgnoreRules, GitIgnoreMatcher.Rule>>()

        for (scope in ruleStack) {
            if (scope.scopeDirPrefix.isNotEmpty() &&
                !cleanRelDir.startsWith(scope.scopeDirPrefix) &&
                !scope.scopeDirPrefix.startsWith("$cleanRelDir/")
            ) {
                continue
            }
            for (rule in scope.rules) {
                applicableRules.add(scope to rule)
            }
        }

        var excluded = false
        for (i in applicableRules.indices) {
            val (scope, rule) = applicableRules[i]
            val scopedPath = when {
                scope.scopeDirPrefix.isEmpty() -> cleanRelDir
                cleanRelDir.startsWith(scope.scopeDirPrefix) -> cleanRelDir.removePrefix(scope.scopeDirPrefix)
                else -> continue
            }
            val pathWithoutSlash = scopedPath.trimEnd('/')
            val pathWithSlash = "$pathWithoutSlash/"
            val matched = rule.regex.matches(pathWithoutSlash) || rule.regex.matches(pathWithSlash)
            if (matched) {
                excluded = !rule.negated
                if (excluded) {
                    lastExcludingRuleIndex = i
                }
            }
        }

        if (!excluded || lastExcludingRuleIndex == -1) {
            return false
        }

        // 若在最后排除点之后存在任何反选规则，则不能直接整树跳过
        for (i in (lastExcludingRuleIndex + 1) until applicableRules.size) {
            if (applicableRules[i].second.negated) {
                return false
            }
        }
        return true
    }

    /**
     * 按顶层及二级子目录多线程并发扫描工程目录，并在进入排除目录或命中忽略规则时直接剪枝。
     *
     * 底层采用 [Files.walkFileTree] 且不跟随符号链接（[FileVisitOption] 为空），
     * 避免诸如 pnpm node_modules 等符号链接 / Junction 穿透导致无限递归与体积虚增。
     */
    private suspend fun scanDirectoryParallel(
        rootDir: File,
        includeAiSessionsForEntries: Boolean,
        skipAiDirs: Boolean,
        collectEntries: Boolean,
        excludedPaths: Set<String> = emptySet()
    ): ScanChunkResult = coroutineScope {
        val rootPath = rootDir.toPath()
        val semaphore = Semaphore(workerParallelism)
        val normalizedExcluded = if (excludedPaths.isNotEmpty()) {
            excludedPaths.map { ProjectArchiveFilter.normalizeRelativePath(it) }.toSet()
        } else {
            emptySet()
        }

        val internalGamePrefix = resolveInternalGameProjectDirPrefix(rootDir)
        val extraExcludedDirPrefixes = if (internalGamePrefix != null) {
            listOf(internalGamePrefix)
        } else {
            emptyList()
        }

        val rootIgnoreRules = loadIgnoreRulesForDir(rootDir, scopeDirPrefix = "")
        val rootRuleStack = if (rootIgnoreRules != null) listOf(rootIgnoreRules) else emptyList()

        val rootEntries = rootDir.listFiles().orEmpty()
        val rootDirectFiles = mutableListOf<File>()
        var rootIgnoredCount = 0

        data class ScanTask(
            val dir: File,
            val baseRules: List<ScopedIgnoreRules>,
            val directFilesOnly: List<File>? = null
        )

        val scanTasks = mutableListOf<ScanTask>()

        for (child in rootEntries) {
            if (child.isFile) {
                rootDirectFiles.add(child)
            } else if (child.isDirectory) {
                val relDir = ProjectArchiveFilter.normalizeRelativePath(rootPath.relativize(child.toPath()).toString())
                if (ProjectArchiveFilter.shouldSkipDirectory(
                        relativeDirPath = relDir,
                        includeAiSessions = !skipAiDirs,
                        extraExcludedDirPrefixes = extraExcludedDirPrefixes
                    )
                ) {
                    continue
                }
                if (isExcludedByIgnoreRules(relDir, isDirectory = true, rootRuleStack)) {
                    if (canSkipSubtreeByIgnoreRules(relDir, rootRuleStack)) {
                        rootIgnoredCount++
                        continue
                    }
                }
                val childRules = loadIgnoreRulesForDir(child, scopeDirPrefix = "$relDir/")
                val childRuleStack = if (childRules != null) rootRuleStack + childRules else rootRuleStack

                val subChildren = child.listFiles().orEmpty()
                val subDirs = subChildren.filter { it.isDirectory }
                if (subDirs.size >= 4) {
                    val directSubFiles = subChildren.filter { it.isFile }
                    if (directSubFiles.isNotEmpty()) {
                        scanTasks.add(ScanTask(dir = child, baseRules = childRuleStack, directFilesOnly = directSubFiles))
                    }
                    for (subDir in subDirs) {
                        val subRel = ProjectArchiveFilter.normalizeRelativePath(rootPath.relativize(subDir.toPath()).toString())
                        if (ProjectArchiveFilter.shouldSkipDirectory(
                                relativeDirPath = subRel,
                                includeAiSessions = !skipAiDirs,
                                extraExcludedDirPrefixes = extraExcludedDirPrefixes
                            )
                        ) {
                            continue
                        }
                        if (isExcludedByIgnoreRules(subRel, isDirectory = true, childRuleStack)) {
                            if (canSkipSubtreeByIgnoreRules(subRel, childRuleStack)) {
                                rootIgnoredCount++
                                continue
                            }
                        }
                        val subRules = loadIgnoreRulesForDir(subDir, scopeDirPrefix = "$subRel/")
                        val subRuleStack = if (subRules != null) childRuleStack + subRules else childRuleStack
                        scanTasks.add(ScanTask(dir = subDir, baseRules = subRuleStack, directFilesOnly = null))
                    }
                } else {
                    scanTasks.add(ScanTask(dir = child, baseRules = childRuleStack, directFilesOnly = null))
                }
            }
        }

        fun processFile(
            file: File,
            relPath: String,
            size: Long,
            ruleStack: List<ScopedIgnoreRules>,
            entries: MutableList<FileScanEntry>?,
            stats: IntArray,
            bytesStats: LongArray
        ) {
            if (normalizedExcluded.isNotEmpty() && relPath in normalizedExcluded) {
                return
            }

            if (!ProjectArchiveFilter.shouldInclude(
                    relativePath = relPath,
                    includeAiSessions = true,
                    extraExcludedDirPrefixes = extraExcludedDirPrefixes
                )
            ) {
                return
            }

            if (isExcludedByIgnoreRules(relPath, isDirectory = false, ruleStack)) {
                stats[4]++ // ignoredByRulesCount
                return
            }

            if (ProjectArchiveFilter.isAiSessionPath(relPath)) {
                stats[3]++ // aiSessionFileCount
                bytesStats[1] += size // aiSessionTotalBytes
                if (collectEntries && includeAiSessionsForEntries &&
                    ProjectArchiveFilter.shouldInclude(relPath, includeAiSessions = true, extraExcludedDirPrefixes = extraExcludedDirPrefixes)
                ) {
                    entries?.add(FileScanEntry(file, relPath, size))
                }
            } else if (ProjectArchiveFilter.shouldInclude(relPath, includeAiSessions = false, extraExcludedDirPrefixes = extraExcludedDirPrefixes)) {
                stats[2]++ // coreFileCount
                bytesStats[0] += size // coreTotalBytes
                if (ProjectArchiveFilter.isPagePath(relPath)) {
                    stats[0]++ // pageCount
                } else if (ProjectArchiveFilter.isAssetPath(relPath)) {
                    stats[1]++ // assetCount
                }
                if (collectEntries) {
                    entries?.add(FileScanEntry(file, relPath, size))
                }
            }
        }

        val rootFilesChunk = async(Dispatchers.IO) {
            semaphore.withPermit {
                val entries = if (collectEntries) mutableListOf<FileScanEntry>() else null
                val stats = IntArray(5) // [pageCount, assetCount, coreFileCount, aiSessionFileCount, ignoredByRulesCount]
                val bytesStats = LongArray(2) // [coreTotalBytes, aiSessionTotalBytes]

                for (file in rootDirectFiles) {
                    val relPath = ProjectArchiveFilter.normalizeRelativePath(rootPath.relativize(file.toPath()).toString())
                    processFile(file, relPath, file.length(), rootRuleStack, entries, stats, bytesStats)
                }

                ScanChunkResult(
                    entries = entries ?: emptyList(),
                    pageCount = stats[0],
                    assetCount = stats[1],
                    coreFileCount = stats[2],
                    coreTotalBytes = bytesStats[0],
                    aiSessionFileCount = stats[3],
                    aiSessionTotalBytes = bytesStats[1],
                    ignoredByRulesCount = stats[4]
                )
            }
        }

        val dirChunks = scanTasks.map { task ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val entries = if (collectEntries) mutableListOf<FileScanEntry>() else null
                    val stats = IntArray(5)
                    val bytesStats = LongArray(2)

                    if (task.directFilesOnly != null) {
                        for (file in task.directFilesOnly) {
                            val relPath = ProjectArchiveFilter.normalizeRelativePath(rootPath.relativize(file.toPath()).toString())
                            processFile(file, relPath, file.length(), task.baseRules, entries, stats, bytesStats)
                        }
                    } else {
                        val ruleStack = ArrayList<ScopedIgnoreRules>(task.baseRules)
                        val pushedFlags = ArrayList<Boolean>()

                        val visitor = object : SimpleFileVisitor<Path>() {
                            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                                if (dir == task.dir.toPath()) {
                                    pushedFlags.add(false)
                                    return FileVisitResult.CONTINUE
                                }

                                val relDir = ProjectArchiveFilter.normalizeRelativePath(rootPath.relativize(dir).toString())
                                if (ProjectArchiveFilter.shouldSkipDirectory(
                                        relativeDirPath = relDir,
                                        includeAiSessions = !skipAiDirs,
                                        extraExcludedDirPrefixes = extraExcludedDirPrefixes
                                    )
                                ) {
                                    return FileVisitResult.SKIP_SUBTREE
                                }

                                if (isExcludedByIgnoreRules(relDir, isDirectory = true, ruleStack)) {
                                    if (canSkipSubtreeByIgnoreRules(relDir, ruleStack)) {
                                        stats[4]++ // ignoredByRulesCount
                                        return FileVisitResult.SKIP_SUBTREE
                                    }
                                }

                                val dirRules = loadIgnoreRulesForDir(dir.toFile(), scopeDirPrefix = "$relDir/")
                                if (dirRules != null) {
                                    ruleStack.add(dirRules)
                                    pushedFlags.add(true)
                                } else {
                                    pushedFlags.add(false)
                                }

                                return FileVisitResult.CONTINUE
                            }

                            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                                val pushed = if (pushedFlags.isNotEmpty()) pushedFlags.removeAt(pushedFlags.lastIndex) else false
                                if (pushed && ruleStack.isNotEmpty()) {
                                    ruleStack.removeAt(ruleStack.lastIndex)
                                }
                                return FileVisitResult.CONTINUE
                            }

                            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                                if (!attrs.isRegularFile) {
                                    return FileVisitResult.CONTINUE
                                }
                                val relPath = ProjectArchiveFilter.normalizeRelativePath(rootPath.relativize(file).toString())
                                processFile(file.toFile(), relPath, attrs.size(), ruleStack, entries, stats, bytesStats)
                                return FileVisitResult.CONTINUE
                            }

                            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                                AppLogger.w(TAG, "访问文件失败跳过: $file, ${exc.message}")
                                return FileVisitResult.CONTINUE
                            }
                        }

                        try {
                            Files.walkFileTree(task.dir.toPath(), emptySet<FileVisitOption>(), Int.MAX_VALUE, visitor)
                        } catch (e: Throwable) {
                            AppLogger.w(TAG, "遍历目录发生异常: ${task.dir.absolutePath}, ${e::class.simpleName}: ${e.message}")
                        }
                    }

                    ScanChunkResult(
                        entries = entries ?: emptyList(),
                        pageCount = stats[0],
                        assetCount = stats[1],
                        coreFileCount = stats[2],
                        coreTotalBytes = bytesStats[0],
                        aiSessionFileCount = stats[3],
                        aiSessionTotalBytes = bytesStats[1],
                        ignoredByRulesCount = stats[4]
                    )
                }
            }
        }

        val allChunks = listOf(rootFilesChunk.await()) + dirChunks.awaitAll()
        val mergedEntries = if (collectEntries) ArrayList<FileScanEntry>(allChunks.sumOf { it.entries.size }) else emptyList()
        var pageCount = 0
        var assetCount = 0
        var coreFileCount = 0
        var coreTotalBytes = 0L
        var aiSessionFileCount = 0
        var aiSessionTotalBytes = 0L
        var ignoredByRulesCount = rootIgnoredCount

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
            ignoredByRulesCount += chunk.ignoredByRulesCount
        }

        ScanChunkResult(
            entries = mergedEntries,
            pageCount = pageCount,
            assetCount = assetCount,
            coreFileCount = coreFileCount,
            coreTotalBytes = coreTotalBytes,
            aiSessionFileCount = aiSessionFileCount,
            aiSessionTotalBytes = aiSessionTotalBytes,
            ignoredByRulesCount = ignoredByRulesCount
        )
    }

    /**
     * 扫描工程目录并统计待导出文件的核心信息（多线程并行扫描 + .gitignore 与黑名单剪枝）。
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
            collectEntries = true
        )

        val fileEntries = result.entries.map { entry ->
            val category = when {
                ProjectArchiveFilter.isPagePath(entry.relativePath) -> ProjectArchiveFileCategory.PAGE
                ProjectArchiveFilter.isAssetPath(entry.relativePath) -> ProjectArchiveFileCategory.ASSET
                else -> ProjectArchiveFileCategory.OTHER
            }
            ProjectArchiveFileEntry(
                relativePath = entry.relativePath,
                sizeBytes = entry.sizeBytes,
                category = category
            )
        }.sortedBy { it.relativePath }

        ProjectArchiveScanResult(
            projectDir = rootDir.absolutePath.replace('\\', '/'),
            projectName = rootDir.name,
            pageCount = result.pageCount,
            assetCount = result.assetCount,
            coreFileCount = result.coreFileCount,
            coreTotalBytes = result.coreTotalBytes,
            aiSessionFileCount = result.aiSessionFileCount,
            aiSessionTotalBytes = result.aiSessionTotalBytes,
            fileEntries = fileEntries,
            ignoredByRulesCount = result.ignoredByRulesCount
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
        onProgress: (ProjectArchiveProgress) -> Unit,
        excludedPaths: Set<String>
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

        // 1. 多线程并发扫描需导出的文件清单（剪枝跳过黑名单目录、.gitignore 规则命中项及未勾选的 AI 会话目录，并排除用户自定义 excludedPaths）
        val scanResult = scanDirectoryParallel(
            rootDir = rootDir,
            includeAiSessionsForEntries = includeAiSessions,
            skipAiDirs = !includeAiSessions,
            collectEntries = true,
            excludedPaths = excludedPaths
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

                // 2. 多线程生产者-消费者流水线：并行脱敏 template.json 与流式计算预压缩文件 CRC32（零整文件读入内存），主写协程纯流式边读边写落盘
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
                                            PreparedZipItem.SanitizedTemplate(
                                                entry = entry,
                                                data = sanitizedJsonBytes
                                            )
                                        } else if (isPreCompressed(entry.relativePath)) {
                                            val crc = CRC32()
                                            var actualSize = 0L
                                            val crcBuffer = ByteArray(BUFFER_SIZE)
                                            FileInputStream(entry.file).buffered(BUFFER_SIZE).use { fis ->
                                                var bytesRead: Int
                                                while (fis.read(crcBuffer).also { bytesRead = it } != -1) {
                                                    crc.update(crcBuffer, 0, bytesRead)
                                                    actualSize += bytesRead
                                                }
                                            }
                                            PreparedZipItem.StreamStored(
                                                entry = entry,
                                                crc32 = crc.value,
                                                sizeBytes = actualSize
                                            )
                                        } else {
                                            PreparedZipItem.StreamDeflated(entry)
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
                            is PreparedZipItem.SanitizedTemplate -> {
                                zos.putNextEntry(zipEntry)
                                zos.write(prepared.data)
                                zos.closeEntry()
                                processedBytes += entry.sizeBytes
                            }
                            is PreparedZipItem.StreamStored -> {
                                zipEntry.method = ZipEntry.STORED
                                zipEntry.size = prepared.sizeBytes
                                zipEntry.compressedSize = prepared.sizeBytes
                                zipEntry.crc = prepared.crc32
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
                            is PreparedZipItem.StreamDeflated -> {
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
            val fileEntries = mutableListOf<ProjectArchiveFileEntry>()

            for (entry in entries) {
                if (entry.isDirectory) continue
                val rawSize = if (entry.size >= 0) entry.size else entry.compressedSize
                val entrySizeBytes = if (entry.size >= 0) entry.size.coerceAtLeast(0L) else entry.compressedSize.coerceAtLeast(0L)
                estimatedRawBytes += rawSize

                val normalizedRel = ProjectArchiveFilter.normalizeRelativePath(entry.name.removePrefix(entryPrefix))
                val category = when {
                    ProjectArchiveFilter.isPagePath(normalizedRel) -> {
                        pageCount++
                        ProjectArchiveFileCategory.PAGE
                    }
                    ProjectArchiveFilter.isAssetPath(normalizedRel) -> {
                        assetCount++
                        ProjectArchiveFileCategory.ASSET
                    }
                    else -> ProjectArchiveFileCategory.OTHER
                }
                if (ProjectArchiveFilter.isAiSessionPath(normalizedRel)) {
                    includesAiSessions = true
                }

                fileEntries.add(
                    ProjectArchiveFileEntry(
                        relativePath = normalizedRel,
                        sizeBytes = entrySizeBytes,
                        category = category
                    )
                )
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
                estimatedRawBytes = if (manifest?.totalRawBytes != null && manifest.totalRawBytes > 0) manifest.totalRawBytes else estimatedRawBytes,
                fileEntries = fileEntries.sortedBy { it.relativePath }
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
        onProgress: (ProjectArchiveProgress) -> Unit,
        excludedPaths: Set<String>
    ): ProjectArchiveResult = withContext(Dispatchers.IO) {
        val normalizedExcluded = excludedPaths.map { ProjectArchiveFilter.normalizeRelativePath(it) }
            .filter { it.isNotEmpty() }
            .toSet()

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
            // 5. 多线程纯流式安全解压到 staging 目录（不忽略任何文件，不限制条目数/总大小，仅保留 Zip Slip 防御）
            val zipFileObj = File(archivePath)
            val parallelism = workerParallelism
            val stagingRootCanonicalPath = stagingRoot.canonicalFile.toPath().normalize()

            ZipFile(zipFileObj, StandardCharsets.UTF_8).use { zip ->
                val entries = zip.entries().asSequence().toList()
                val entryPrefix = inspectResult.entryPrefix

                val dirsToCreate = ArrayList<File>()
                val fileEntries = ArrayList<Pair<ZipEntry, Pair<String, File>>>()
                var totalUncompressedBytes = 0L

                for (entry in entries) {
                    val relName = entry.name.replace('\\', '/')
                    if (!relName.startsWith(entryPrefix)) continue
                    val normalizedRel = ProjectArchiveFilter.normalizeRelativePath(relName.removePrefix(entryPrefix))
                    if (normalizedRel.isBlank()) continue

                    // 严格 Zip Slip 防御（纯内存词法归一化，避免 JDK 25 Windows 下逐条调用 canonicalFile 触发 FindFirstFile0 系统调用卡死）
                    if (normalizedRel.contains('\u0000') || normalizedRel.startsWith('/') || (normalizedRel.length >= 2 && normalizedRel[1] == ':' && normalizedRel[0].isLetter())) {
                        throw SecurityException("潜在的 Zip Slip 路径穿越威胁: ${entry.name}")
                    }
                    val resolvedPath = stagingRootCanonicalPath.resolve(normalizedRel).normalize()
                    if (!resolvedPath.startsWith(stagingRootCanonicalPath) || resolvedPath == stagingRootCanonicalPath) {
                        throw SecurityException("潜在的 Zip Slip 路径穿越威胁: ${entry.name}")
                    }
                    val outFile = resolvedPath.toFile()

                    if (entry.isDirectory) {
                        dirsToCreate.add(outFile)
                    } else {
                        val isEssential = normalizedRel == ProjectArchiveFilter.TEMPLATE_FILE_NAME ||
                            normalizedRel == ProjectArchiveFilter.MANIFEST_FILE_NAME
                        if (!isEssential && normalizedExcluded.contains(normalizedRel)) {
                            continue
                        }
                        if (entry.size > 0L) {
                            totalUncompressedBytes += entry.size
                        }
                        fileEntries.add(entry to (normalizedRel to outFile))
                    }
                }

                val totalFiles = fileEntries.size
                val estimatedTotalBytes = if (totalUncompressedBytes > 0L) totalUncompressedBytes else inspectResult.estimatedRawBytes
                val processedFiles = AtomicInteger(0)
                val totalExtractedBytes = AtomicLong(0L)
                val lastNotifyTimeMs = AtomicLong(0L)

                // 提前推送一次初始总数，避免目录创建/首包写入前界面停留 0/0
                onProgress(
                    ProjectArchiveProgress(
                        currentFile = "",
                        processedFiles = 0,
                        totalFiles = totalFiles,
                        processedBytes = 0L,
                        totalBytes = estimatedTotalBytes,
                        fraction = 0f
                    )
                )

                // 当无排除项时，先顺序创建全部显式目录条目，避免多线程 mkdirs 竞争；
                // 当存在排除项时，跳过预创建以避免留下无保留文件的空目录，由 worker 的 parent.mkdirs() 按需创建。
                if (normalizedExcluded.isEmpty()) {
                    for (dir in dirsToCreate) {
                        if (!dir.exists()) {
                            dir.mkdirs()
                        }
                    }
                }

                fun notifyExtractProgress(currentFile: String, force: Boolean = false) {
                    val now = System.currentTimeMillis()
                    val last = lastNotifyTimeMs.get()
                    if (!force && now - last < PROGRESS_THROTTLE_MS) return
                    if (!force && !lastNotifyTimeMs.compareAndSet(last, now)) return
                    if (force) {
                        lastNotifyTimeMs.set(now)
                    }

                    val doneFiles = processedFiles.get()
                    val doneBytes = totalExtractedBytes.get()
                    val denomBytes = estimatedTotalBytes.coerceAtLeast(doneBytes)
                    val fraction = when {
                        denomBytes > 0L -> (doneBytes.toDouble() / denomBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                        totalFiles > 0 -> (doneFiles.toDouble() / totalFiles.toDouble()).toFloat().coerceIn(0f, 1f)
                        else -> 1f
                    }
                    onProgress(
                        ProjectArchiveProgress(
                            currentFile = currentFile,
                            processedFiles = doneFiles,
                            totalFiles = totalFiles,
                            processedBytes = doneBytes,
                            totalBytes = denomBytes,
                            fraction = fraction
                        )
                    )
                }

                // 多线程并发流式解压：JDK ZipFile 线程安全支持并发 getInputStream，每个线程独立 64KB 缓冲边读边写直落磁盘
                val semaphore = Semaphore(parallelism)
                coroutineScope {
                    fileEntries.map { (entry, target) ->
                        val (normalizedRel, outFile) = target
                        async(Dispatchers.IO) {
                            semaphore.withPermit {
                                val parent = outFile.parentFile
                                if (parent != null && !parent.exists()) {
                                    parent.mkdirs()
                                    if (!parent.isDirectory) {
                                        throw IOException("无法创建目标目录: ${parent.absolutePath}")
                                    }
                                }
                                val buffer = ByteArray(BUFFER_SIZE)
                                zip.getInputStream(entry).buffered(BUFFER_SIZE).use { input ->
                                    FileOutputStream(outFile).buffered(BUFFER_SIZE).use { output ->
                                        var bytesRead: Int
                                        while (input.read(buffer).also { bytesRead = it } != -1) {
                                            output.write(buffer, 0, bytesRead)
                                            totalExtractedBytes.addAndGet(bytesRead.toLong())
                                            notifyExtractProgress(normalizedRel)
                                        }
                                    }
                                }
                                val done = processedFiles.incrementAndGet()
                                notifyExtractProgress(normalizedRel, force = done == totalFiles)
                            }
                        }
                    }.awaitAll()
                }
                notifyExtractProgress("", force = true)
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
