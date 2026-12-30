package com.uiforge.service.game

import com.uiforge.model.export.ExportSrcDirectoryResult
import com.uiforge.model.export.ExportSrcEntry
import com.uiforge.model.gameproject.ForgeGameProjectConfig
import com.uiforge.model.gameproject.GameProjectInspection
import com.uiforge.model.export.UIExportConfig
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.model.ui.UIViewFolder
import com.uiforge.ui.uistudio.model.UIAssetLibrary
import java.io.File

/**
 * JVM 平台的 GameScaffoldBridge 实现。
 * 委托至单例 GameScaffoldService。
 */
class JvmGameScaffoldBridge : GameScaffoldBridge {

    override fun validateGamePath(pathStr: String?): String? =
        GameScaffoldService.validateGamePath(pathStr)

    override fun readForgeGameConfig(gameRootDirPath: String): ForgeGameProjectConfig? =
        GameScaffoldService.readForgeGameConfig(File(gameRootDirPath))

    override fun isGameProjectActivated(gameRootDirPath: String): Boolean =
        GameScaffoldService.isGameProjectActivated(File(gameRootDirPath))

    override fun inspectGameProject(gameRootDirPath: String): GameProjectInspection =
        GameScaffoldService.inspectGameProject(File(gameRootDirPath))

    override suspend fun bindExistingGameProject(
        gameRootDirPath: String,
        projectName: String,
        canvasWidth: Int,
        canvasHeight: Int
    ): Result<ForgeGameProjectConfig> =
        GameScaffoldService.bindExistingGameProject(
            gameRootDir = File(gameRootDirPath),
            projectName = projectName,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight
        )

    override suspend fun activateGameProject(
        gameRootDirPath: String,
        projectName: String,
        canvasWidth: Int,
        canvasHeight: Int,
        resBasePath: String,
        subPageKeys: List<String>,
        githubToken: String?,
        onProgress: (step: Int, total: Int, message: String) -> Unit,
        onLog: (String) -> Unit
    ): Result<ForgeGameProjectConfig> =
        GameScaffoldService.activateGameProject(
            gameRootDir = File(gameRootDirPath),
            projectName = projectName,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            resBasePath = resBasePath,
            subPageKeys = subPageKeys,
            githubToken = githubToken,
            onProgress = onProgress,
            onLog = onLog
        )

    override suspend fun isExportUpToDate(
        gameRootDirPath: String,
        projectId: String,
        projectUpdatedAt: Long,
        pages: List<UIStudioPage>,
        exportConfig: UIExportConfig,
        activePageId: String
    ): Boolean =
        GameUiExportService.isExportUpToDate(
            gameRootDir = File(gameRootDirPath),
            projectId = projectId,
            projectUpdatedAt = projectUpdatedAt,
            pages = pages,
            exportConfig = exportConfig,
            activePageId = activePageId
        )

    override suspend fun compileGameSourceIfNeeded(
        gameRootDirPath: String,
        force: Boolean,
        onLog: (String) -> Unit
    ): Result<Boolean> =
        GameScaffoldService.compileGameSourceIfNeeded(
            gameRootDir = File(gameRootDirPath),
            force = force,
            onLog = { line ->
                GameRuntimeLogBuffer.append(
                    message = line,
                    source = GameRuntimeLogBuffer.SOURCE_BUILD,
                    projectPath = gameRootDirPath
                )
                onLog(line)
            }
        )

    override fun getPreviewUrl(
        gameRootDirPath: String,
        useHttps: Boolean,
        preferredHttpPort: Int,
        preferredHttpsPort: Int
    ): String? {
        val rootDir = File(gameRootDirPath)
        val config = GameScaffoldService.readForgeGameConfig(rootDir)
        val runDirName = config?.runDir ?: "build"
        val entryHtmlName = config?.entryHtml ?: "index.html"
        val runDir = File(rootDir, runDirName)
        val htmlFile = File(runDir, entryHtmlName)
        if (!htmlFile.exists()) return null

        return LocalPreviewServer.ensureStartedAndGetUrl(
            htmlFile = htmlFile,
            rootDir = runDir,
            useHttps = useHttps,
            preferredHttpPort = preferredHttpPort,
            preferredHttpsPort = preferredHttpsPort
        )
    }

    override suspend fun exportCurrentPageToGame(
        gameRootDirPath: String,
        page: UIStudioPage,
        assetLibrary: UIAssetLibrary?,
        allPages: List<UIStudioPage>,
        viewFolders: List<UIViewFolder>,
        exportConfig: UIExportConfig,
        onLog: (String) -> Unit
    ): Result<Unit> =
        GameUiExportService.exportPageToGameProject(
            gameRootDir = File(gameRootDirPath),
            page = page,
            assetLibrary = assetLibrary,
            allPages = allPages,
            viewFolders = viewFolders,
            exportConfig = exportConfig,
            onLog = { line ->
                GameRuntimeLogBuffer.append(
                    message = line,
                    source = GameRuntimeLogBuffer.SOURCE_BUILD,
                    projectPath = gameRootDirPath
                )
                onLog(line)
            }
        )

    override fun scanExportSrcDirectory(gameRootDirPath: String): ExportSrcDirectoryResult? {
        val rootDir = File(gameRootDirPath)
        if (!rootDir.exists() || !rootDir.isDirectory) return null
        val config = GameScaffoldService.readForgeGameConfig(rootDir)
        val configured = config?.sourceDir?.trim()?.takeIf { it.isNotEmpty() }
        val candidates = listOfNotNull(configured, "game/src", "src").distinct()
        val srcDir = candidates.map { File(rootDir, it) }.firstOrNull { it.exists() && it.isDirectory }
            ?: return null
        val label = srcDir.relativeTo(rootDir).path.replace('\\', '/')
        val ignoredNames = setOf(".git", "node_modules", ".idea", ".gradle", "build", "dist")
        val entries = mutableListOf<ExportSrcEntry>()
        fun walk(dir: File, relPrefix: String) {
            val children = dir.listFiles() ?: return
            val sorted = children.sortedWith(
                compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }, { it.name })
            )
            for (child in sorted) {
                if (child.name.startsWith(".") && child.name != ".eslintrc") continue
                if (child.isDirectory && child.name in ignoredNames) continue
                val rel = if (relPrefix.isEmpty()) child.name else "$relPrefix/${child.name}"
                entries.add(
                    ExportSrcEntry(
                        name = child.name,
                        relativePath = rel,
                        isDirectory = child.isDirectory,
                        parentRelativePath = relPrefix
                    )
                )
                if (child.isDirectory) {
                    walk(child, rel)
                }
            }
        }
        walk(srcDir, "")
        return ExportSrcDirectoryResult(sourceDirLabel = label, entries = entries)
    }

    override fun readExportSrcFile(gameRootDirPath: String, relativePath: String): String? {
        val rootDir = File(gameRootDirPath)
        if (!rootDir.exists() || !rootDir.isDirectory) return null
        val config = GameScaffoldService.readForgeGameConfig(rootDir)
        val configured = config?.sourceDir?.trim()?.takeIf { it.isNotEmpty() }
        val candidates = listOfNotNull(configured, "game/src", "src").distinct()
        val srcDir = candidates.map { File(rootDir, it) }.firstOrNull { it.exists() && it.isDirectory }
            ?: return null
        val targetFile = File(srcDir, relativePath).canonicalFile
        val canonicalRoot = srcDir.canonicalFile
        if (!targetFile.path.startsWith(canonicalRoot.path)) return null
        if (!targetFile.exists() || !targetFile.isFile) return null
        val maxBytes = 256 * 1024L
        return if (targetFile.length() > maxBytes) {
            targetFile.inputStream().bufferedReader().use { reader ->
                val buf = CharArray(128 * 1024)
                val readCount = reader.read(buf)
                val head = if (readCount > 0) String(buf, 0, readCount) else ""
                "$head\n\n// ... (文件超过 256KB，已截断显示) ..."
            }
        } else {
            targetFile.readText()
        }
    }

    override fun listGameProjectFiles(
        gameRootDirPath: String,
        subPath: String,
        maxDepth: Int,
        maxEntries: Int
    ): Result<List<ExportSrcEntry>> = runCatching {
        val rootErr = GameScaffoldService.validateGamePath(gameRootDirPath)
        require(rootErr == null) { rootErr ?: "非法游戏工程路径" }

        val canonicalRoot = File(gameRootDirPath).canonicalFile
        require(canonicalRoot.exists() && canonicalRoot.isDirectory) {
            "游戏工程目录不存在: ${canonicalRoot.absolutePath}"
        }

        val startDir = resolveSafeGameFile(canonicalRoot, subPath.ifBlank { "." }, allowRoot = true)
        require(startDir.exists() && startDir.isDirectory) {
            "目标子目录不存在: $subPath"
        }

        val ignoredDirs = setOf(".git", "node_modules", ".idea", ".gradle")
        val safeDepth = maxDepth.coerceIn(1, 8)
        val safeLimit = maxEntries.coerceIn(1, 1000)
        val results = mutableListOf<ExportSrcEntry>()

        fun walk(dir: File, depth: Int) {
            if (depth > safeDepth || results.size >= safeLimit) return
            val children = dir.listFiles()?.sortedWith(
                compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }, { it.name })
            ) ?: return

            for (child in children) {
                if (results.size >= safeLimit) break
                if (child.isDirectory && child.name in ignoredDirs) continue
                val rel = child.canonicalFile.relativeTo(canonicalRoot).path.replace('\\', '/')
                val parentRel = child.canonicalFile.parentFile?.let { p ->
                    if (p == canonicalRoot) "" else p.relativeTo(canonicalRoot).path.replace('\\', '/')
                }.orEmpty()
                results.add(
                    ExportSrcEntry(
                        name = child.name,
                        relativePath = rel,
                        isDirectory = child.isDirectory,
                        parentRelativePath = parentRel
                    )
                )
                if (child.isDirectory) {
                    walk(child, depth + 1)
                }
            }
        }

        walk(startDir, 1)
        results
    }

    override fun readGameProjectFile(
        gameRootDirPath: String,
        relativePath: String,
        offset: Int,
        limit: Int
    ): Result<String> = runCatching {
        val rootErr = GameScaffoldService.validateGamePath(gameRootDirPath)
        require(rootErr == null) { rootErr ?: "非法游戏工程路径" }

        val canonicalRoot = File(gameRootDirPath).canonicalFile
        val targetFile = resolveSafeGameFile(canonicalRoot, relativePath, allowRoot = false)
        require(targetFile.exists() && targetFile.isFile) {
            "文件不存在: $relativePath"
        }

        val maxBytes = 1024 * 1024L
        require(targetFile.length() <= maxBytes) {
            "文件超过 1MB，拒绝整文件读取: $relativePath"
        }

        val lines = targetFile.readLines(Charsets.UTF_8)
        val startIdx = (offset.coerceAtLeast(1) - 1).coerceAtMost(lines.size)
        val safeLimit = limit.coerceIn(1, 2000)
        val endIdx = (startIdx + safeLimit).coerceAtMost(lines.size)
        buildString {
            for (i in startIdx until endIdx) {
                append(i + 1)
                append(": ")
                append(lines[i])
                if (i < endIdx - 1) append('\n')
            }
            if (endIdx < lines.size) {
                append("\n// ... (共 ${lines.size} 行，后续已截断，可提高 offset 继续读取)")
            }
        }
    }

    override fun writeGameProjectFile(
        gameRootDirPath: String,
        relativePath: String,
        mode: String,
        content: String,
        oldText: String,
        newText: String,
        replaceAll: Boolean
    ): Result<String> = runCatching {
        val rootErr = GameScaffoldService.validateGamePath(gameRootDirPath)
        require(rootErr == null) { rootErr ?: "非法游戏工程路径" }

        val canonicalRoot = File(gameRootDirPath).canonicalFile
        require(canonicalRoot.exists() && canonicalRoot.isDirectory) {
            "游戏工程目录不存在: ${canonicalRoot.absolutePath}"
        }

        val targetFile = resolveSafeGameFile(canonicalRoot, relativePath, allowRoot = false)
        validateWritableGameFile(canonicalRoot, targetFile, relativePath)

        val normalizedMode = mode.trim().lowercase()
        when (normalizedMode) {
            "write" -> {
                targetFile.parentFile?.mkdirs()
                targetFile.writeText(content, Charsets.UTF_8)
                GameRuntimeLogBuffer.append(
                    message = "已写入游戏工程文件: $relativePath (${content.length} 字符)",
                    source = GameRuntimeLogBuffer.SOURCE_SYSTEM,
                    level = GameRuntimeLogBuffer.LEVEL_INFO,
                    projectPath = gameRootDirPath
                )
                "WRITE_OK: $relativePath (${content.length} chars)"
            }

            "edit" -> {
                require(targetFile.exists() && targetFile.isFile) {
                    "待编辑文件不存在: $relativePath"
                }
                require(oldText.isNotEmpty()) {
                    "edit 模式下 oldText 不能为空"
                }
                val original = targetFile.readText(Charsets.UTF_8)
                val occurrences = original.windowed(oldText.length, step = 1).count { it == oldText }
                require(occurrences > 0) {
                    "未在文件 $relativePath 中找到匹配的 oldText"
                }
                require(replaceAll || occurrences == 1) {
                    "oldText 在 $relativePath 中命中 $occurrences 处，请增加上下文或设置 replaceAll=true"
                }
                val updated = if (replaceAll) {
                    original.replace(oldText, newText)
                } else {
                    original.replaceFirst(oldText, newText)
                }
                require(updated != original) {
                    "替换前后内容无变化: $relativePath"
                }
                targetFile.writeText(updated, Charsets.UTF_8)
                val replacedCount = if (replaceAll) occurrences else 1
                GameRuntimeLogBuffer.append(
                    message = "已编辑游戏工程文件: $relativePath (替换 $replacedCount 处)",
                    source = GameRuntimeLogBuffer.SOURCE_SYSTEM,
                    level = GameRuntimeLogBuffer.LEVEL_INFO,
                    projectPath = gameRootDirPath
                )
                "EDIT_OK: $relativePath (replaced $replacedCount occurrence(s))"
            }

            else -> throw IllegalArgumentException("不支持的写入模式: $mode（仅支持 'write' 或 'edit'）")
        }
    }

    /**
     * 校验待写入/编辑的目标文件是否满足安全可写策略。
     * 拦截编译产物、依赖库/依赖清单、压缩/映射产物、类型声明文件及二进制文件。
     */
    private fun validateWritableGameFile(canonicalRoot: File, targetFile: File, relativePath: String) {
        val relativeNormalized = canonicalRoot.toPath().relativize(targetFile.toPath())
            .toString()
            .replace('\\', '/')
            .lowercase()
        val relSegments = relativeNormalized.split('/').filter { it.isNotEmpty() }
        val dirSegments = relSegments.dropLast(1)

        val blockedBuildDirs = setOf("build", "dist", "out")
        require(dirSegments.none { it in blockedBuildDirs }) {
            "拒绝直接修改编译产物 ($relativePath)：请修改源码后调用 export_ui_to_game_project 或 build_game_project 重新生成。"
        }

        val blockedDepDirs = setOf("libs", "vendor", "bower_components")
        require(dirSegments.none { it in blockedDepDirs }) {
            "拒绝直接修改依赖库或依赖清单 ($relativePath)：该目录/文件为只读保护区域。"
        }

        val blockedBuildExts = listOf(".min.js", ".min.css", ".js.map", ".css.map")
        require(blockedBuildExts.none { relativeNormalized.endsWith(it) }) {
            "拒绝直接修改编译产物 ($relativePath)：请修改源码后调用 export_ui_to_game_project 或 build_game_project 重新生成。"
        }

        require(!relativeNormalized.endsWith(".d.ts")) {
            "拒绝直接修改依赖库或依赖清单 ($relativePath)：该目录/文件为只读保护区域。"
        }

        val blockedDepFiles = setOf("package.json", "package-lock.json", "pnpm-lock.yaml", "yarn.lock")
        val fileNameLower = targetFile.name.lowercase()
        require(fileNameLower !in blockedDepFiles) {
            "拒绝直接修改依赖库或依赖清单 ($relativePath)：该目录/文件为只读保护区域。"
        }

        val normalizedExt = targetFile.extension.lowercase()
        val blockedBinaryExts = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "ico", "mp3", "wav", "ogg", "ttf", "otf", "woff", "woff2", "zip", "jar", "exe", "dll", "bin")
        require(normalizedExt !in blockedBinaryExts) {
            "拒绝使用文本工具写入二进制文件: $relativePath"
        }
    }

    /**
     * 安全解析游戏工程内目标路径，阻止目录穿越、绝对路径与受保护目录访问。
     */
    private fun resolveSafeGameFile(canonicalRoot: File, rawRelativePath: String, allowRoot: Boolean): File {
        val trimmed = rawRelativePath.trim()
        if (allowRoot && (trimmed.isEmpty() || trimmed == ".")) {
            return canonicalRoot
        }
        require(trimmed.isNotEmpty()) { "relativePath 不能为空" }
        require(!trimmed.startsWith("/") && !trimmed.startsWith("\\") && !Regex("^[A-Za-z]:").containsMatchIn(trimmed)) {
            "仅允许相对路径: $rawRelativePath"
        }
        val normalized = trimmed.replace('\\', '/')
        val segments = normalized.split('/').filter { it.isNotEmpty() }
        require(segments.none { it == ".." }) {
            "禁止目录穿越 ('..'): $rawRelativePath"
        }
        val blockedSegments = setOf(".git", "node_modules")
        require(segments.none { it in blockedSegments }) {
            "禁止访问受保护目录 (.git / node_modules): $rawRelativePath"
        }

        val target = File(canonicalRoot, normalized).canonicalFile
        val rootPath = canonicalRoot.path
        val isInside = target.path == rootPath || target.path.startsWith(rootPath + File.separator)
        require(isInside) {
            "路径越界，必须位于游戏工程根目录内: $rawRelativePath"
        }
        return target
    }

    override fun isGithubPackagesTokenConfigured(): Boolean {
        val npmrcFile = File(System.getProperty("user.home"), ".npmrc")
        if (npmrcFile.isFile) {
            val hasAuth = runCatching {
                npmrcFile.readLines(Charsets.UTF_8).any { line ->
                    val trimmed = line.trim()
                    trimmed.startsWith("//npm.pkg.github.com/:_authToken=") &&
                        trimmed.substringAfter("=").isNotBlank() &&
                        !trimmed.contains("\${")
                }
            }.getOrDefault(false)
            if (hasAuth) return true
        }
        return !System.getenv("GITHUB_PACKAGES_TOKEN").isNullOrBlank()
    }

    override fun saveGithubPackagesToken(token: String): Result<Unit> = runCatching {
        val cleanToken = token.trim()
        require(cleanToken.isNotEmpty()) { "Token 不能为空" }
        val npmrcFile = File(System.getProperty("user.home"), ".npmrc")
        val existingLines = if (npmrcFile.isFile) {
            npmrcFile.readLines(Charsets.UTF_8)
        } else {
            emptyList()
        }
        val registryKeyPrefix = "@boge-mvp:registry="
        val newRegistryLine = "${registryKeyPrefix}https://npm.pkg.github.com"
        val authKeyPrefix = "//npm.pkg.github.com/:_authToken="
        val newAuthLine = "$authKeyPrefix$cleanToken"
        var replacedRegistry = false
        var replacedAuth = false
        val updatedLines = existingLines.map { line ->
            val trimmed = line.trim()
            when {
                trimmed.startsWith(registryKeyPrefix) -> {
                    replacedRegistry = true
                    newRegistryLine
                }
                trimmed.startsWith(authKeyPrefix) -> {
                    replacedAuth = true
                    newAuthLine
                }
                else -> line
            }
        }.toMutableList()
        if (!replacedRegistry) {
            updatedLines.add(newRegistryLine)
        }
        if (!replacedAuth) {
            updatedLines.add(newAuthLine)
        }
        npmrcFile.parentFile?.mkdirs()
        npmrcFile.writeText(updatedLines.joinToString("\n") + "\n", Charsets.UTF_8)
    }
}

actual fun createGameScaffoldBridge(): GameScaffoldBridge = JvmGameScaffoldBridge()

