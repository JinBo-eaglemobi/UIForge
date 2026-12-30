package com.uiforge.service.game

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.uiforge.model.gameproject.ForgeGameProjectConfig
import com.uiforge.model.gameproject.GameProjectInspection
import com.uiforge.model.gameproject.GameProjectKind
import com.uiforge.utils.AppLogger
import com.uiforge.utils.looseJson
import org.jetbrains.skiko.hostOs
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.net.JarURLConnection
import java.security.MessageDigest
import java.util.jar.JarFile

/**
 * UI Studio 游戏项目脚手架与全自动构建服务 (JVM 平台)。
 * 负责游戏目录安全性校验、专属配置文件 forge-game.json 识别、模板灌入与 pnpm 构建流水线调度。
 */
object GameScaffoldService {

    private const val TAG = "GameScaffoldService"
    const val FORGE_GAME_CONFIG_FILE = "forge-game.json"
    private const val PACKAGE_HASH_MARKER_FILE = ".uiforge-package.sha256"
    private const val REQUIRED_FILES_CONFIG_NAME = "game_scaffold_required_files.json"
    private val PLACEHOLDER_REGEX = Regex("\\{\\{([A-Z0-9_]+)\\}\\}")

    /**
     * 外部运行必须文件配置表检查与补齐结果。
     */
    internal data class RequiredFilesCheckResult(
        val restoredFiles: List<String> = emptyList(),
        val needsInstallDeps: Boolean = false,
        val needsCopyFiles: Boolean = false,
        val needsCompileSource: Boolean = false
    )

    /**
     * 校验游戏保存目录是否合法。
     * 铁律：游戏保存目录必须由用户指定，且严禁存放在程序自身私有缓存目录（~/.uiforge）下！
     *
     * @return 错误文案，若返回 null 表示路径完全合法有效。
     */
    fun validateGamePath(pathStr: String?): String? {
        if (pathStr.isNullOrBlank()) {
            return "游戏保存目录不能为空，请选择或指定一个有效磁盘目录"
        }
        val file = File(pathStr.trim())
        val absPath = file.absolutePath.replace("\\", "/").lowercase()

        val userHome = System.getProperty("user.home")?.replace("\\", "/")?.lowercase()
        val privateCachePath = if (userHome != null) "$userHome/.uiforge" else null

        if (privateCachePath != null && (absPath == privateCachePath || absPath.startsWith("$privateCachePath/"))) {
            return "游戏保存目录严禁存放在程序私有缓存目录 (~/.uiforge) 下，请选择外部独立的磁盘工作目录！"
        }
        return null
    }

    /**
     * 读取指定目录下的 forge-game.json 识别配置文件。
     * 若文件不存在或损坏，返回 null。
     */
    fun readForgeGameConfig(gameRootDir: File): ForgeGameProjectConfig? {
        val configFile = File(gameRootDir, FORGE_GAME_CONFIG_FILE)
        if (!configFile.exists() || !configFile.isFile) return null
        return try {
            val content = configFile.readText(Charsets.UTF_8)
            looseJson.decodeFromString<ForgeGameProjectConfig>(content)
        } catch (e: Exception) {
            AppLogger.e(TAG, "Failed to parse $FORGE_GAME_CONFIG_FILE in ${gameRootDir.absolutePath}", e)
            null
        }
    }

    /**
     * 判断一个游戏工程是否已经被成功激活过。
     * 条件：
     * 1. 存在 forge-game.json 且 isActivated == true；
     * 2. build 目录下存在 index.html 与 index.js。
     */
    fun isGameProjectActivated(gameRootDir: File): Boolean {
        val config = readForgeGameConfig(gameRootDir) ?: return false
        val runDir = File(gameRootDir, config.runDir)
        val indexHtml = File(runDir, config.entryHtml)
        val indexJs = File(runDir, config.entryJs)
        return config.isActivated && indexHtml.exists() && indexJs.exists()
    }

    /**
     * 智能探测目标目录的游戏工程多维特征。
     * 识别是否为已激活工程、完整成熟已有工程、半成品源码工程或空白目录。
     */
    fun inspectGameProject(gameRootDir: File): GameProjectInspection {
        val pathStr = gameRootDir.absolutePath.replace("\\", "/")
        if (!gameRootDir.exists() || !gameRootDir.isDirectory) {
            return GameProjectInspection(
                targetPath = pathStr,
                kind = GameProjectKind.EMPTY_OR_NEW,
                summaryText = "目标目录尚不存在或为空，将全新创建游戏脚手架工程。"
            )
        }

        if (isGameProjectActivated(gameRootDir)) {
            val cfg = readForgeGameConfig(gameRootDir)
            return GameProjectInspection(
                targetPath = pathStr,
                kind = GameProjectKind.ALREADY_ACTIVATED,
                hasPackageJson = File(gameRootDir, "package.json").exists(),
                hasSourceDir = File(gameRootDir, "game/src").isDirectory || File(gameRootDir, "src").isDirectory,
                hasBuildArtifacts = true,
                hasNodeModules = File(gameRootDir, "node_modules").isDirectory,
                detectedName = cfg?.gameProjectName,
                summaryText = "当前工程已完成激活并生成完整运行产物，可直接运行预览！"
            )
        }

        val pkgFile = File(gameRootDir, "package.json")
        val hasPackageJson = pkgFile.exists() && pkgFile.isFile
        var detectedName: String? = null
        if (hasPackageJson) {
            try {
                val pkgContent = pkgFile.readText(Charsets.UTF_8)
                val match = Regex("\"name\"\\s*:\\s*\"([^\"]+)\"").find(pkgContent)
                detectedName = match?.groupValues?.get(1)
            } catch (_: Exception) {
            }
        }

        val hasSourceDir = File(gameRootDir, "game/src").isDirectory || File(gameRootDir, "src").isDirectory
        val runDir = File(gameRootDir, "build")
        val hasIndexHtml = File(runDir, "index.html").exists()
        val hasEntryJs = File(runDir, "index.js").exists() || File(runDir, "main.min.js").exists() || File(runDir, "main.js").exists()
        val hasBuildArtifacts = hasIndexHtml && hasEntryJs
        val hasNodeModules = File(gameRootDir, "node_modules").isDirectory

        val kind = if (hasPackageJson && hasBuildArtifacts && (hasSourceDir || hasNodeModules)) {
            GameProjectKind.COMPLETE_PROJECT
        } else if (hasPackageJson || hasSourceDir) {
            GameProjectKind.PARTIAL_SOURCE_PROJECT
        } else {
            GameProjectKind.EMPTY_OR_NEW
        }

        val summary = when (kind) {
            GameProjectKind.COMPLETE_PROJECT ->
                "检测到完整成熟游戏工程（具备 package.json、源码与运行产物）。将保留所有既有代码与依赖，无需重复初始化，可直接秒级关联！"
            GameProjectKind.PARTIAL_SOURCE_PROJECT ->
                "检测到已有游戏源码工程。将保护现有代码与配置，仅按需安装依赖并生成运行产物。"
            GameProjectKind.EMPTY_OR_NEW ->
                "目标目录为空或全新工程，将创建全套游戏脚手架并执行初次构建。"
            GameProjectKind.ALREADY_ACTIVATED ->
                "当前工程已激活，可直接运行！"
        }

        return GameProjectInspection(
            targetPath = pathStr,
            kind = kind,
            hasPackageJson = hasPackageJson,
            hasSourceDir = hasSourceDir,
            hasBuildArtifacts = hasBuildArtifacts,
            hasNodeModules = hasNodeModules,
            detectedName = detectedName,
            summaryText = summary
        )
    }

    /**
     * 将目标成熟游戏工程直接无损关联接入（绝对保护现有代码与依赖，无需重复初始化）。
     * 仅在根目录写入/同步 forge-game.json，毫秒级就绪。
     */
    suspend fun bindExistingGameProject(
        gameRootDir: File,
        projectName: String,
        canvasWidth: Int,
        canvasHeight: Int
    ): Result<ForgeGameProjectConfig> = withContext(Dispatchers.IO) {
        val pathError = validateGamePath(gameRootDir.absolutePath)
        if (pathError != null) {
            return@withContext Result.failure(IllegalArgumentException(pathError))
        }

        val runDir = "build"
        val entryHtml = "index.html"
        val entryJs = if (File(gameRootDir, "build/index.js").exists()) "index.js" else "main.min.js"
        val sourceDir = if (File(gameRootDir, "game/src").exists()) "game/src" else "src"
        val mainBundle = if (File(gameRootDir, "build/main.min.js").exists()) "build/main.min.js" else "build/index.js"

        val finalConfig = ForgeGameProjectConfig(
            forgeGameVersion = "1.0.0",
            gameProjectName = projectName,
            gameRootPath = gameRootDir.absolutePath.replace("\\", "/"),
            runDir = runDir,
            sourceDir = sourceDir,
            entryHtml = entryHtml,
            entryJs = entryJs,
            mainBundle = mainBundle,
            isActivated = true,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )

        try {
            val configFile = File(gameRootDir, FORGE_GAME_CONFIG_FILE)
            configFile.writeText(looseJson.encodeToString(finalConfig), Charsets.UTF_8)
            AppLogger.i(TAG, "Successfully bound existing game project at ${gameRootDir.absolutePath}")
            Result.success(finalConfig)
        } catch (e: Exception) {
            AppLogger.e(TAG, "Failed to bind existing game project at ${gameRootDir.absolutePath}", e)
            Result.failure(e)
        }
    }

    /**
     * 执行完整的脚手架初始化与构建流水线。
     * 流程：
     * 1. 环境自检与自愈 (Node.js & pnpm)
     * 2. 写入 forge-game.json、package.json、tsconfig.json、copyFiles.js、game/build.js
     * 3. 写入 build/index.html、build/index.js、build/config.js、src/Main.ts
     * 4. 调度执行 pnpm install
     * 5. 调度执行 node copyFiles.js
     * 6. 调度执行 node game/build.js
     * 7. 物理断言产物，标记 isActivated = true 并保存！
     */
    suspend fun activateGameProject(
        gameRootDir: File,
        projectName: String,
        canvasWidth: Int,
        canvasHeight: Int,
        resBasePath: String = "res/gameui/",
        subPageKeys: List<String> = emptyList(),
        githubToken: String? = null,
        onProgress: (step: Int, total: Int, message: String) -> Unit = { _, _, _ -> },
        onLog: (String) -> Unit
    ): Result<ForgeGameProjectConfig> = withContext(Dispatchers.IO) {
        val pathError = validateGamePath(gameRootDir.absolutePath)
        if (pathError != null) {
            onLog("❌ $pathError")
            return@withContext Result.failure(IllegalArgumentException(pathError))
        }

        if (!gameRootDir.exists()) {
            gameRootDir.mkdirs()
        }

        onLog("🚀 开始激活游戏项目: $projectName")
        onLog("📁 项目目标目录: ${gameRootDir.absolutePath}")

        // Step 1: 环境自检与自愈
        onProgress(1, 6, "检查 Node.js 与 pnpm 运行环境...")
        onLog("\n[步骤 1/6] 检查 Node.js 与 pnpm 运行环境...")
        val envReady = GameEnvironmentManager.ensureEnvironment(onLog)
        if (!envReady) {
            val msg = "运行环境自愈未通过，无法继续构建"
            onLog("❌ $msg")
            return@withContext Result.failure(IllegalStateException(msg))
        }

        // Step 2 & 3: 写入脚手架与嵌入式模板
        onProgress(2, 6, "写入游戏脚手架、配置文件与嵌入式模板...")
        onLog("\n[步骤 2/6] 写入游戏脚手架、配置文件与嵌入式模板...")
        try {
            writeScaffoldFiles(
                gameRootDir = gameRootDir,
                projectName = projectName,
                canvasWidth = canvasWidth,
                canvasHeight = canvasHeight,
                resBasePath = resBasePath,
                subPageKeys = subPageKeys
            )
            onLog("✅ 脚手架核心文件与源码模板写入完成")
        } catch (e: Exception) {
            val msg = "写入脚手架文件失败: ${e.message}"
            onLog("❌ $msg")
            return@withContext Result.failure(e)
        }

        // Step 4: 执行 pnpm install
        val (shouldInstallScaffoldDeps, scaffoldPkgHash, scaffoldInstallReason) = shouldInstallDependencies(gameRootDir)
        if (!shouldInstallScaffoldDeps) {
            recordPackageHash(gameRootDir, scaffoldPkgHash)
            onProgress(3, 6, "检测到依赖已安装且未变更，跳过重复依赖安装...")
            onLog("\n[步骤 3/6] ✅ 检测到已有 node_modules 且 package.json 未变更，跳过重复依赖安装")
        } else {
            val reasonText = scaffoldInstallReason ?: "需要安装依赖"
            onProgress(3, 6, "$reasonText，执行 pnpm install...")
            onLog("\n[步骤 3/6] $reasonText，执行 pnpm install...")
            val pnpmInstallCmd = if (hostOs.isWindows) {
                listOf("cmd", "/c", "pnpm", "install")
            } else {
                listOf("pnpm", "install")
            }
            val effectiveToken = githubToken?.trim()?.ifBlank { null }
                ?: System.getenv("GITHUB_PACKAGES_TOKEN")?.trim()?.ifBlank { null }
            val extraEnv = if (effectiveToken != null) {
                mapOf("GITHUB_PACKAGES_TOKEN" to effectiveToken)
            } else {
                emptyMap()
            }
            val (pnpmOk, pnpmMsg) = GameEnvironmentManager.runProcess(
                workDir = gameRootDir,
                command = pnpmInstallCmd,
                extraEnv = extraEnv,
                timeoutMinutes = 15,
                onLog = onLog
            )
            if (!pnpmOk) {
                val msg = "pnpm install 执行失败"
                onLog("❌ $msg: $pnpmMsg")
                return@withContext Result.failure(IllegalStateException(msg))
            }
            recordPackageHash(gameRootDir, scaffoldPkgHash)
            onLog("✅ pnpm install 依赖安装完成")
        }

        // Step 5: 执行 node copyFiles.js
        onProgress(4, 6, "执行 node copyFiles.js (分发核心库与资源)...")
        onLog("\n[步骤 4/6] 执行 node copyFiles.js (分发核心库与资源)...")
        val nodeCopyCmd = if (hostOs.isWindows) {
            listOf("cmd", "/c", "node", "copyFiles.js")
        } else {
            listOf("node", "copyFiles.js")
        }
        val (copyOk, copyMsg) = GameEnvironmentManager.runProcess(
            workDir = gameRootDir,
            command = nodeCopyCmd,
            timeoutMinutes = 5,
            onLog = onLog
        )
        if (!copyOk) {
            val msg = "node copyFiles.js 执行失败"
            onLog("❌ $msg: $copyMsg")
            return@withContext Result.failure(IllegalStateException(msg))
        }
        onLog("✅ copyFiles.js 静态文件分发完成")

        // Step 6: 执行 node game/build.js
        onProgress(5, 6, "执行 node game/build.js (打包 TypeScript 源码)...")
        onLog("\n[步骤 5/6] 执行 node game/build.js (打包 TypeScript 源码)...")
        val nodeBuildCmd = if (hostOs.isWindows) {
            listOf("cmd", "/c", "node", "game/build.js")
        } else {
            listOf("node", "game/build.js")
        }
        val (buildOk, buildMsg) = GameEnvironmentManager.runProcess(
            workDir = gameRootDir,
            command = nodeBuildCmd,
            timeoutMinutes = 10,
            onLog = onLog
        )
        if (!buildOk) {
            val msg = "node game/build.js 编译打包失败"
            onLog("❌ $msg: $buildMsg")
            return@withContext Result.failure(IllegalStateException(msg))
        }
        onLog("✅ TypeScript 打包完成，产物已输出至 build/main.min.js")

        // Step 7: 物理断言产物
        onProgress(6, 6, "物理校验运行目录产物与入口文件...")
        onLog("\n[步骤 6/6] 物理校验运行目录产物与入口文件...")
        val runDir = File(gameRootDir, "build")
        val indexHtml = File(runDir, "index.html")
        val indexJs = File(runDir, "index.js")
        val mainBundle = File(runDir, "main.min.js")

        if (!indexHtml.exists() || !indexJs.exists() || !mainBundle.exists()) {
            val missing = buildList {
                if (!indexHtml.exists()) add("build/index.html")
                if (!indexJs.exists()) add("build/index.js")
                if (!mainBundle.exists()) add("build/main.min.js")
            }.joinToString(", ")
            val msg = "构建完成但关键产物缺失: $missing"
            onLog("❌ $msg")
            return@withContext Result.failure(IllegalStateException(msg))
        }

        // 更新识别配置并落盘
        val finalConfig = ForgeGameProjectConfig(
            forgeGameVersion = "1.0.0",
            gameProjectName = projectName,
            gameRootPath = gameRootDir.absolutePath.replace("\\", "/"),
            runDir = "build",
            sourceDir = "game/src",
            entryHtml = "index.html",
            entryJs = "index.js",
            mainBundle = "build/main.min.js",
            isActivated = true,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val configFile = File(gameRootDir, FORGE_GAME_CONFIG_FILE)
        configFile.writeText(looseJson.encodeToString(finalConfig), Charsets.UTF_8)

        onLog("🎉 游戏项目 [$projectName] 激活成功！全部构建产物已就绪！")
        Result.success(finalConfig)
    }

    /**
     * 检查外部游戏工程源码库是否有更新变化，若有变化（或产物缺失 / force = true / 缺失依赖）则执行代码编译生成运行 JS 库。
     *
     * @param force 是否强制编译（忽略时间戳缓存）
     * @return Result<Boolean> true=检测到源码变化或强制触发并完成编译；false=源码无变化，无需编译
     */
    suspend fun compileGameSourceIfNeeded(
        gameRootDir: File,
        force: Boolean = false,
        onLog: (String) -> Unit = {}
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (!gameRootDir.exists() || !gameRootDir.isDirectory) {
            val msg = "游戏工程目录不存在: ${gameRootDir.absolutePath}"
            AppLogger.e(TAG, msg)
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val requiredCheck = ensureRequiredProjectFiles(
            gameRootDir = gameRootDir,
            onLog = onLog
        )

        val (needsInstall, packageHash, installReason) = shouldInstallDependencies(gameRootDir)
        val hasPackageJson = File(gameRootDir, "package.json").isFile
        val effectiveNeedsInstall = needsInstall || requiredCheck.needsInstallDeps || (force && hasPackageJson)
        val needsCopyFiles = effectiveNeedsInstall || requiredCheck.needsCopyFiles
        val forceCompile = force || requiredCheck.needsCompileSource
        if (!effectiveNeedsInstall) {
            recordPackageHash(gameRootDir, packageHash)
        }

        val config = readForgeGameConfig(gameRootDir)
        val sourceDirRel = config?.sourceDir?.takeIf { it.isNotBlank() }
            ?: if (File(gameRootDir, "game/src").isDirectory) "game/src" else "src"
        val sourceDir = File(gameRootDir, sourceDirRel)
        val mainBundleRel = config?.mainBundle?.takeIf { it.isNotBlank() } ?: "build/main.min.js"
        val mainBundleFile = File(gameRootDir, mainBundleRel)

        // 计算源码库与关键构建配置的最大最后修改时间
        var latestSourceTime = 0L
        if (sourceDir.isDirectory) {
            sourceDir.walkTopDown()
                .filter { it.isFile }
                .forEach { file ->
                    val ext = file.extension.lowercase()
                    if (ext in setOf("ts", "tsx", "js", "jsx", "json")) {
                        latestSourceTime = maxOf(latestSourceTime, file.lastModified())
                    }
                }
        }
        val tsconfigFile = File(gameRootDir, "tsconfig.json")
        if (tsconfigFile.isFile) {
            latestSourceTime = maxOf(latestSourceTime, tsconfigFile.lastModified())
        }
        val buildScriptFile = File(gameRootDir, "game/build.js")
        if (buildScriptFile.isFile) {
            latestSourceTime = maxOf(latestSourceTime, buildScriptFile.lastModified())
        }

        // 检查各子游戏模块产物 (build/assets/js/{gameName}.min.js) 是否齐全且不早于对应源码
        var allGameBundlesUpToDate = true
        if (sourceDir.isDirectory) {
            val subGameDirs = sourceDir.listFiles()?.filter { it.isDirectory && it.name != "main" } ?: emptyList()
            for (subDir in subGameDirs) {
                val bundleFile = File(gameRootDir, "build/assets/js/${subDir.name}.min.js")
                if (!bundleFile.exists() || !bundleFile.isFile || bundleFile.length() <= 0L) {
                    allGameBundlesUpToDate = false
                    break
                }
                var subLatest = 0L
                subDir.walkTopDown().filter { it.isFile }.forEach { f ->
                    val ext = f.extension.lowercase()
                    if (ext in setOf("ts", "tsx", "js", "jsx", "json")) {
                        subLatest = maxOf(subLatest, f.lastModified())
                    }
                }
                if (subLatest > bundleFile.lastModified()) {
                    allGameBundlesUpToDate = false
                    break
                }
            }
        }

        // 若主包与全部子游戏运行 JS 库均已存在且时间不早于最新源码修改时间，且无需安装依赖、同步运行库与强制编译，则无需编译
        if (!forceCompile && !effectiveNeedsInstall && !needsCopyFiles && allGameBundlesUpToDate && mainBundleFile.exists() && mainBundleFile.isFile && mainBundleFile.length() > 0L && latestSourceTime <= mainBundleFile.lastModified()) {
            onLog("ℹ️ 源码库无更新变化，跳过编译，直接打开预览")
            return@withContext Result.success(false)
        }

        when {
            force -> onLog("🔨 收到强制编译指令，开始重新构建运行 JS 库...")
            requiredCheck.restoredFiles.isNotEmpty() -> onLog("🔨 已补齐缺失的运行必须文件，开始执行依赖同步与源码编译...")
            effectiveNeedsInstall -> onLog("🔨 ${installReason ?: "检测到依赖需更新"}，将先执行 pnpm install 并重新编译运行 JS 库...")
            else -> onLog("🔨 检测到源码库有更新或运行产物缺失，开始编译运行 JS 库...")
        }

        val envReady = GameEnvironmentManager.ensureEnvironment(onLog)
        if (!envReady) {
            val msg = "Node.js 运行环境未就绪，无法编译源码 (gameRoot=${gameRootDir.absolutePath})"
            AppLogger.e(TAG, msg)
            return@withContext Result.failure(IllegalStateException("Node.js 运行环境未就绪，无法编译源码"))
        }

        if (effectiveNeedsInstall) {
            onLog("📦 ${installReason ?: if (force) "收到强制编译指令" else "检测到依赖需更新"}，正在执行 pnpm install...")
            val pnpmInstallCmd = if (hostOs.isWindows) {
                listOf("cmd", "/c", "pnpm", "install")
            } else {
                listOf("pnpm", "install")
            }
            val effectiveToken = System.getenv("GITHUB_PACKAGES_TOKEN")?.trim()?.ifBlank { null }
            val extraEnv = if (effectiveToken != null) {
                mapOf("GITHUB_PACKAGES_TOKEN" to effectiveToken)
            } else {
                emptyMap()
            }
            val (installOk, installMsg) = GameEnvironmentManager.runProcess(
                workDir = gameRootDir,
                command = pnpmInstallCmd,
                extraEnv = extraEnv,
                timeoutMinutes = 10,
                onLog = onLog
            )
            if (!installOk) {
                AppLogger.e(TAG, "pnpm install 依赖安装失败 (gameRoot=${gameRootDir.absolutePath}): $installMsg")
                return@withContext Result.failure(IllegalStateException("pnpm install 依赖安装失败: $installMsg"))
            }
            recordPackageHash(gameRootDir, packageHash)
            onLog("✅ 依赖安装/更新完成")
        }

        // 依赖更新或 copyFiles.js 补齐后，重新分发 game-lib/dist 静态库（如 tsCore.min.js / gameLib.min.js）至 build/
        if (needsCopyFiles && File(gameRootDir, "copyFiles.js").isFile) {
            onLog("📋 正在执行 node copyFiles.js 同步最新运行库至 build/...")
            val copyCmd = if (hostOs.isWindows) {
                listOf("cmd", "/c", "node", "copyFiles.js")
            } else {
                listOf("node", "copyFiles.js")
            }
            val (copyOk, copyMsg) = GameEnvironmentManager.runProcess(
                workDir = gameRootDir,
                command = copyCmd,
                timeoutMinutes = 2,
                onLog = onLog
            )
            if (!copyOk) {
                AppLogger.e(TAG, "node copyFiles.js 执行失败 (gameRoot=${gameRootDir.absolutePath}): $copyMsg")
                return@withContext Result.failure(IllegalStateException("node copyFiles.js 执行失败: $copyMsg"))
            }
            onLog("✅ copyFiles.js 静态库同步完成")
        }

        val compileCmd = if (buildScriptFile.isFile) {
            if (hostOs.isWindows) listOf("cmd", "/c", "node", "game/build.js")
            else listOf("node", "game/build.js")
        } else {
            if (hostOs.isWindows) listOf("cmd", "/c", "pnpm", "run", "build")
            else listOf("pnpm", "run", "build")
        }

        val (ok, msg) = GameEnvironmentManager.runProcess(
            workDir = gameRootDir,
            command = compileCmd,
            timeoutMinutes = 10,
            onLog = onLog
        )
        if (!ok) {
            AppLogger.e(TAG, "源码编译失败 (gameRoot=${gameRootDir.absolutePath}, cmd=${compileCmd.joinToString(" ")}): $msg")
            return@withContext Result.failure(IllegalStateException("源码编译失败: $msg"))
        }
        if (!mainBundleFile.exists() || mainBundleFile.length() <= 0L) {
            val errMsg = "编译完成但运行 JS 库产物缺失: $mainBundleRel"
            AppLogger.e(TAG, "$errMsg (gameRoot=${gameRootDir.absolutePath})")
            return@withContext Result.failure(IllegalStateException(errMsg))
        }

        onLog("✅ 源码编译完成: $mainBundleRel")
        Result.success(true)
    }

    /**
     * 判断目标游戏工程是否需要执行 `pnpm install`（缺失/空 `node_modules` 或 `package.json` 发生变更）。
     * 返回 Triple(是否需要安装, 当前 package.json SHA-256 哈希, 触发原因)。
     */
    private fun shouldInstallDependencies(gameRootDir: File): Triple<Boolean, String?, String?> {
        val packageJsonFile = File(gameRootDir, "package.json")
        if (!packageJsonFile.isFile) return Triple(false, null, null)

        val nodeModulesDir = File(gameRootDir, "node_modules")
        val isNodeModulesMissing = !nodeModulesDir.exists() ||
            !nodeModulesDir.isDirectory ||
            nodeModulesDir.list().isNullOrEmpty()
        val currentHash = computeFileSha256(packageJsonFile)

        if (isNodeModulesMissing) {
            return Triple(true, currentHash, "node_modules 缺失或为空")
        }

        val markerFile = File(nodeModulesDir, PACKAGE_HASH_MARKER_FILE)
        val recordedHash = if (markerFile.isFile) {
            runCatching { markerFile.readText(Charsets.UTF_8).trim() }.getOrNull()
        } else {
            null
        }
        if (currentHash != null && recordedHash != null && currentHash != recordedHash) {
            return Triple(true, currentHash, "检测到 package.json 依赖定义已变更")
        }

        val lockFile = File(gameRootDir, "pnpm-lock.yaml")
        if (recordedHash == null && lockFile.isFile && packageJsonFile.lastModified() > lockFile.lastModified()) {
            return Triple(true, currentHash, "检测到 package.json 新于 pnpm-lock.yaml")
        }

        return Triple(false, currentHash, null)
    }

    /**
     * 在 `node_modules/.uiforge-package.sha256` 中记录最近一次与当前 `node_modules` 同步的 `package.json` 哈希。
     */
    private fun recordPackageHash(gameRootDir: File, packageHash: String?) {
        if (packageHash.isNullOrBlank()) return
        val nodeModulesDir = File(gameRootDir, "node_modules")
        if (!nodeModulesDir.isDirectory) return
        runCatching {
            File(nodeModulesDir, PACKAGE_HASH_MARKER_FILE).writeText(packageHash, Charsets.UTF_8)
        }
    }

    /**
     * 计算文件内容的 SHA-256 十六进制摘要。
     */
    private fun computeFileSha256(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            var read = input.read(buffer)
            while (read >= 0) {
                if (read > 0) digest.update(buffer, 0, read)
                read = input.read(buffer)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    /**
     * 实时打开脚手架模板输入流（严禁内存缓存，零 ClassLoader 缓存）：
     * 1. 优先直接从开发期工程物理磁盘资源目录读取最新模板源码；
     * 2. 打包运行环境下回退到 ClassLoader 并显式禁用 URLConnection 缓存实时读取。
     */
    private fun openTemplateStream(relativePath: String): InputStream {
        val cleanRel = relativePath.trimStart('/')
        val diskCandidates = listOf(
            File("shared/src/commonMain/composeResources/files/templates/game_scaffold/$cleanRel"),
            File("../shared/src/commonMain/composeResources/files/templates/game_scaffold/$cleanRel")
        )
        for (candidate in diskCandidates) {
            if (candidate.isFile && candidate.canRead()) {
                return FileInputStream(candidate)
            }
        }

        val resourcePath = "/composeResources/uiforge.composeapp.generated.resources/files/templates/game_scaffold/$cleanRel"
        val url = GameScaffoldService::class.java.getResource(resourcePath)
            ?: error("脚手架模板资源缺失: $resourcePath")
        val conn = url.openConnection()
        conn.useCaches = false
        return conn.getInputStream()
    }

    /**
     * 实时读取 composeResources/files/templates/game_scaffold/ 目录下的模板文件
     */
    private fun loadTemplate(relativePath: String): String {
        return openTemplateStream(relativePath).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    /**
     * 实时拷贝 composeResources/files/templates/game_scaffold/ 目录下的二进制/库资源
     */
    private fun copyTemplateBinary(relativePath: String, targetFile: File) {
        targetFile.parentFile?.mkdirs()
        openTemplateStream(relativePath).use { input ->
            targetFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
    }

    /**
     * 实时枚举 composeResources/files/templates/game_scaffold/ 目录下的所有模板相对路径（优先读取磁盘源码目录，零缓存；打包态自动回退 JAR/Classpath 枚举）
     */
    private fun listScaffoldTemplateEntries(): List<String> {
        val diskRoots = listOf(
            File("shared/src/commonMain/composeResources/files/templates/game_scaffold"),
            File("../shared/src/commonMain/composeResources/files/templates/game_scaffold")
        )
        for (root in diskRoots) {
            if (root.isDirectory) {
                return root.walkTopDown()
                    .filter { it.isFile }
                    .map { it.relativeTo(root).invariantSeparatorsPath }
                    .sorted()
                    .toList()
            }
        }

        val prefix = "composeResources/uiforge.composeapp.generated.resources/files/templates/game_scaffold/"
        val dirUrl = GameScaffoldService::class.java.getResource("/$prefix")
            ?: error("脚手架模板根目录缺失: /$prefix")
        return when (dirUrl.protocol) {
            "file" -> {
                val root = File(dirUrl.toURI())
                root.walkTopDown()
                    .filter { it.isFile }
                    .map { it.relativeTo(root).invariantSeparatorsPath }
                    .sorted()
                    .toList()
            }
            "jar" -> {
                val jarConn = dirUrl.openConnection().apply { useCaches = false } as JarURLConnection
                JarFile(jarConn.jarFileURL.toURI().path).use { jar ->
                    jar.entries().asSequence()
                        .filter { !it.isDirectory && it.name.startsWith(prefix) }
                        .map { it.name.removePrefix(prefix) }
                        .sorted()
                        .toList()
                }
            }
            else -> error("不支持的脚手架模板资源协议: ${dirUrl.protocol}")
        }
    }

    /**
     * 统一替换模板文本中的 {{PLACEHOLDER}} 占位符
     */
    private fun applyPlaceholders(content: String, placeholders: Map<String, String>): String {
        return PLACEHOLDER_REGEX.replace(content) { match ->
            val key = match.groupValues[1]
            placeholders[key] ?: match.value
        }
    }

    /**
     * 将模板相对路径映射为目标工程相对路径：
     * - 目录段 game_entry -> {gameDirName}
     * - 入口类文件名（如 GameStarter.ts.tpl / GameScene.ts.tpl，保留 GameData.ts）-> {gameClassPrefix}*.ts
     * - 剥离 .tpl 后缀
     */
    private fun resolveScaffoldTargetRelativePath(
        templateRelPath: String,
        gameDirName: String,
        gameClassPrefix: String
    ): String {
        val segments = templateRelPath.split('/').toMutableList()
        for (i in segments.indices) {
            if (segments[i] == "game_entry") {
                segments[i] = gameDirName
            }
        }
        val lastIdx = segments.lastIndex
        val rawFileName = segments[lastIdx].removeSuffix(".tpl")
        segments[lastIdx] = if (
            rawFileName.startsWith("Game") &&
            rawFileName.endsWith(".ts") &&
            rawFileName != "GameData.ts"
        ) {
            "$gameClassPrefix${rawFileName.removePrefix("Game")}"
        } else {
            rawFileName
        }
        return segments.joinToString("/")
    }

    /**
     * 实时打开外部「项目运行必须文件配置表」输入流（零缓存，位于 templates/ 下、game_scaffold/ 同级以避免被误拷贝）：
     * 1. 优先直接从开发期工程物理磁盘读取；
     * 2. 打包运行环境下回退到 Classpath 并显式禁用 URLConnection 缓存。
     */
    private fun openRequiredFilesConfigStream(): InputStream? {
        val diskCandidates = listOf(
            File("shared/src/commonMain/composeResources/files/templates/$REQUIRED_FILES_CONFIG_NAME"),
            File("../shared/src/commonMain/composeResources/files/templates/$REQUIRED_FILES_CONFIG_NAME")
        )
        for (candidate in diskCandidates) {
            if (candidate.isFile && candidate.canRead()) {
                return FileInputStream(candidate)
            }
        }

        val resourcePath = "/composeResources/uiforge.composeapp.generated.resources/files/templates/$REQUIRED_FILES_CONFIG_NAME"
        val url = GameScaffoldService::class.java.getResource(resourcePath) ?: return null
        val conn = url.openConnection()
        conn.useCaches = false
        return conn.getInputStream()
    }

    /**
     * 实时解析外部配置表 game_scaffold_required_files.json，返回 List(模板相对路径, 联动 effect)。
     */
    private fun loadRequiredProjectFilesConfig(): List<Pair<String, String>> {
        val stream = openRequiredFilesConfigStream() ?: return emptyList()
        return runCatching {
            val rawText = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val rootObj = looseJson.parseToJsonElement(rawText).jsonObject
            val arr = rootObj["requiredFiles"]?.jsonArray ?: return@runCatching emptyList()
            arr.mapNotNull { elem ->
                val obj = elem.jsonObject
                val template = obj["template"]?.jsonPrimitive?.content?.trim().orEmpty()
                if (template.isEmpty()) return@mapNotNull null
                val effect = obj["effect"]?.jsonPrimitive?.content?.trim()?.uppercase().orEmpty().ifEmpty { "NONE" }
                template to effect
            }
        }.getOrElse { err ->
            AppLogger.w(TAG, "解析外部必须文件配置表 $REQUIRED_FILES_CONFIG_NAME 失败: ${err.message}")
            emptyList()
        }
    }

    /**
     * 依据外部配置表检查目标游戏工程的运行必须文件是否齐全。
     * 铁律：仅对缺失文件从内部模板复制/渲染补齐，严禁覆写已存在的任何用户文件！
     */
    internal fun ensureRequiredProjectFiles(
        gameRootDir: File,
        projectName: String? = null,
        canvasWidth: Int? = null,
        canvasHeight: Int? = null,
        resBasePath: String? = null,
        onLog: (String) -> Unit = {}
    ): RequiredFilesCheckResult {
        if (!gameRootDir.exists() || !gameRootDir.isDirectory) return RequiredFilesCheckResult()
        val entries = loadRequiredProjectFilesConfig()
        if (entries.isEmpty()) {
            val msg = "⚠️ 未找到外部必须文件配置表 $REQUIRED_FILES_CONFIG_NAME 或配置为空，跳过缺失自动补齐"
            AppLogger.w(TAG, msg)
            onLog(msg)
            return RequiredFilesCheckResult()
        }

        val existingCfg = readForgeGameConfig(gameRootDir)
        val effectiveName = projectName?.takeIf { it.isNotBlank() }
            ?: existingCfg?.gameProjectName?.takeIf { it.isNotBlank() }
            ?: gameRootDir.name
        val effectiveWidth = canvasWidth ?: existingCfg?.canvasWidth ?: 1080
        val effectiveHeight = canvasHeight ?: existingCfg?.canvasHeight ?: 1920
        val gameDirName = toCamelCaseIdentifier(effectiveName, lowerFirst = true)
        val gameClassPrefix = toCamelCaseIdentifier(effectiveName, lowerFirst = false)
        val effectiveResBasePath = resBasePath?.takeIf { it.isNotBlank() } ?: "assets/$gameDirName/"
        val placeholders = buildScaffoldPlaceholders(
            projectName = effectiveName,
            gameDirName = gameDirName,
            gameClassPrefix = gameClassPrefix,
            canvasWidth = effectiveWidth,
            canvasHeight = effectiveHeight,
            resBasePath = effectiveResBasePath
        )

        val restored = mutableListOf<String>()
        var needsInstallDeps = false
        var needsCopyFiles = false
        var needsCompileSource = false

        for ((templateRelPath, effect) in entries) {
            val targetRelPath = resolveScaffoldTargetRelativePath(templateRelPath, gameDirName, gameClassPrefix)
            val targetFile = File(gameRootDir, targetRelPath)
            if (targetFile.exists() && targetFile.isFile) continue // 严禁覆写已有文件

            runCatching {
                writeTemplateEntryToFile(templateRelPath, targetFile, placeholders)
            }.onSuccess {
                restored.add(targetRelPath)
                when (effect) {
                    "INSTALL_DEPS" -> {
                        needsInstallDeps = true
                        needsCopyFiles = true
                        needsCompileSource = true
                    }
                    "COPY_FILES" -> {
                        needsCopyFiles = true
                        needsCompileSource = true
                    }
                    "COMPILE_SOURCE" -> {
                        needsCompileSource = true
                    }
                }
            }.onFailure { err ->
                AppLogger.w(TAG, "补齐缺失必须文件失败 ($targetRelPath <- $templateRelPath): ${err.message}")
                onLog("⚠️ 补齐缺失必须文件失败 ($targetRelPath): ${err.message}")
            }
        }

        if (restored.isNotEmpty()) {
            onLog("🧩 检测到缺少运行必须文件，已从内部模板补齐: ${restored.joinToString(", ")}")
            AppLogger.i(TAG, "已从内部模板补齐缺失运行必须文件 (gameRoot=${gameRootDir.absolutePath}): ${restored.joinToString(", ")}")
        }

        return RequiredFilesCheckResult(
            restoredFiles = restored,
            needsInstallDeps = needsInstallDeps,
            needsCopyFiles = needsCopyFiles,
            needsCompileSource = needsCompileSource
        )
    }

    /**
     * 构建脚手架模板占位符映射表。
     */
    private fun buildScaffoldPlaceholders(
        projectName: String,
        gameDirName: String,
        gameClassPrefix: String,
        canvasWidth: Int,
        canvasHeight: Int,
        resBasePath: String
    ): Map<String, String> {
        val screenOrientation = if (canvasWidth >= canvasHeight) "landscape" else "portrait"
        val normalizedResBasePath = resBasePath.trim().trimEnd('/').let { if (it.isEmpty()) "res/gameui/" else "$it/" }
        val resBasePathLiteral = looseJson.encodeToString(normalizedResBasePath)
        val defaultGameId = "1001"
        val npmPackageName = toNpmPackageName(projectName)

        return mapOf(
            "PROJECT_NAME" to projectName,
            "NPM_PACKAGE_NAME" to npmPackageName,
            "GAME_DIR" to gameDirName,
            "GAME_PASCAL" to gameClassPrefix,
            "GAME_DISPLAY_NAME" to gameClassPrefix,
            "CANVAS_WIDTH" to canvasWidth.toString(),
            "CANVAS_HEIGHT" to canvasHeight.toString(),
            "DEFAULT_GAME_ID" to defaultGameId,
            "SCREEN_ORIENTATION" to screenOrientation,
            "RES_BASE_PATH" to resBasePathLiteral,
            "RES_ARRAY" to "[]"
        )
    }

    /**
     * 将单个模板条目渲染/复制写入目标文件。
     */
    private fun writeTemplateEntryToFile(
        templateRelPath: String,
        targetFile: File,
        placeholders: Map<String, String>
    ) {
        targetFile.parentFile?.mkdirs()
        if (templateRelPath.endsWith(".tpl")) {
            val rendered = applyPlaceholders(loadTemplate(templateRelPath), placeholders)
            targetFile.writeText(rendered, Charsets.UTF_8)
        } else {
            copyTemplateBinary(templateRelPath, targetFile)
        }
    }

    /**
     * 写入全套脚手架文件与嵌入式模板（自动扫描模板目录并统一替换占位符，新增模板无需改动代码）。
     * 铁律：对目标目录下已存在的任何文件执行绝对保护，严禁覆写用户既有代码与配置！
     */
    private fun writeScaffoldFiles(
        gameRootDir: File,
        projectName: String,
        canvasWidth: Int,
        canvasHeight: Int,
        resBasePath: String = "res/gameui/",
        subPageKeys: List<String> = emptyList()
    ) {
        val gameDirName = toCamelCaseIdentifier(projectName, lowerFirst = true)
        val gameClassPrefix = toCamelCaseIdentifier(projectName, lowerFirst = false)
        val placeholders = buildScaffoldPlaceholders(
            projectName = projectName,
            gameDirName = gameDirName,
            gameClassPrefix = gameClassPrefix,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            resBasePath = resBasePath
        )

        for (templateRelPath in listScaffoldTemplateEntries()) {
            val targetRelPath = resolveScaffoldTargetRelativePath(templateRelPath, gameDirName, gameClassPrefix)
            val targetFile = File(gameRootDir, targetRelPath)
            if (targetFile.exists()) continue // 严禁覆写用户既有文件
            writeTemplateEntryToFile(templateRelPath, targetFile, placeholders)
        }
    }

    /**
     * 将工程名称转换为符合 npm / pnpm 规范的全小写无空格包名
     */
    private fun toNpmPackageName(rawName: String): String {
        val normalized = rawName.trim()
            .lowercase()
            .replace(Regex("[^a-z0-9._-]+"), "-")
            .replace(Regex("-+"), "-")
            .trim('-', '.', '_')
        return normalized.ifBlank { "uiforge-game" }
    }

    /**
     * 将工程名称转换为合法的驼峰标识符（用于生成游戏目录名与 Starter/Scene 类名）
     */
    private fun toCamelCaseIdentifier(rawName: String, lowerFirst: Boolean): String {
        val parts = rawName.trim()
            .split(Regex("[^A-Za-z0-9]+"))
            .filter { it.isNotBlank() }
        if (parts.isEmpty()) return if (lowerFirst) "gameApp" else "GameApp"
        val joined = parts.joinToString("") { part ->
            part.lowercase().replaceFirstChar { ch -> ch.uppercase() }
        }
        val safe = if (joined.first().isDigit()) "Game$joined" else joined
        return if (lowerFirst) safe.replaceFirstChar { it.lowercase() } else safe
    }
}
