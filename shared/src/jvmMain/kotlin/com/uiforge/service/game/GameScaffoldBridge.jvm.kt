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
        exportConfig: UIExportConfig
    ): Boolean =
        GameUiExportService.isExportUpToDate(
            gameRootDir = File(gameRootDirPath),
            projectId = projectId,
            projectUpdatedAt = projectUpdatedAt,
            pages = pages,
            exportConfig = exportConfig
        )

    override suspend fun compileGameSourceIfNeeded(
        gameRootDirPath: String,
        onLog: (String) -> Unit
    ): Result<Boolean> =
        GameScaffoldService.compileGameSourceIfNeeded(
            gameRootDir = File(gameRootDirPath),
            onLog = onLog
        )

    override fun getPreviewUrl(gameRootDirPath: String): String? {
        val rootDir = File(gameRootDirPath)
        val config = GameScaffoldService.readForgeGameConfig(rootDir)
        val runDirName = config?.runDir ?: "build"
        val entryHtmlName = config?.entryHtml ?: "index.html"
        val htmlFile = File(rootDir, "$runDirName/$entryHtmlName")
        if (!htmlFile.exists()) return null

        val absPath = htmlFile.absolutePath.replace("\\", "/")
        val driveMatch = Regex("^([a-zA-Z]):/(.*)$").find(absPath)
        return if (driveMatch != null) {
            val drive = driveMatch.groupValues[1].uppercase()
            val rest = driveMatch.groupValues[2]
            "http://localhost:1234/$drive/$rest"
        } else {
            "http://localhost:1234/${absPath.trimStart('/')}"
        }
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
            onLog = onLog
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

