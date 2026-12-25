package com.uiforge.service.game

import com.uiforge.model.export.ExportSrcDirectoryResult
import com.uiforge.model.export.ExportSrcEntry
import com.uiforge.model.export.UIExportConfig
import com.uiforge.model.ui.UIViewFolder
import com.uiforge.model.gameproject.ForgeGameProjectConfig
import com.uiforge.model.gameproject.GameProjectInspection
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.ui.uistudio.model.UIAssetLibrary

/**
 * UI Studio 游戏项目脚手架与激活服务跨平台契约接口。
 */
interface GameScaffoldBridge {

    /** 校验路径合法性（严禁私有缓存目录），返回错误信息（合法则返回 null） */
    fun validateGamePath(pathStr: String?): String?

    /** 读取指定根目录下的 forge-game.json 配置 */
    fun readForgeGameConfig(gameRootDirPath: String): ForgeGameProjectConfig?

    /** 判断项目是否已成功完成初次脚手架与构建激活 */
    fun isGameProjectActivated(gameRootDirPath: String): Boolean

    /** 智能探测目标目录的游戏工程特征（是否为完整已有项目、半成品源码或空白目录） */
    fun inspectGameProject(gameRootDirPath: String): GameProjectInspection

    /**
     * 将目标成熟游戏工程直接无损关联接入（绝对保护现有代码与依赖，无需重复初始化）
     */
    suspend fun bindExistingGameProject(
        gameRootDirPath: String,
        projectName: String,
        canvasWidth: Int,
        canvasHeight: Int
    ): Result<ForgeGameProjectConfig>

    /** 执行全套环境自愈、脚手架写入、pnpm install 与 rollup 打包流水线 */
    suspend fun activateGameProject(
        gameRootDirPath: String,
        projectName: String,
        canvasWidth: Int,
        canvasHeight: Int,
        resBasePath: String = "res/gameui/",
        subPageKeys: List<String> = emptyList(),
        githubToken: String? = null,
        onProgress: (step: Int, total: Int, message: String) -> Unit = { _, _, _ -> },
        onLog: (String) -> Unit = {}
    ): Result<ForgeGameProjectConfig>

    /** 获取可用于在浏览器中运行 index.html 的本地服务 URL 地址 */
    fun getPreviewUrl(
        gameRootDirPath: String,
        useHttps: Boolean = false,
        preferredHttpPort: Int = 0,
        preferredHttpsPort: Int = 0
    ): String?

    /**
     * 检查导出目录中是否已存在当前格式对应的完整导出资源，且其时间比当前项目最后修改时间更新。
     *
     * @param activePageId 当前激活的页面 ID（用于单页导出或特定界面的新鲜度校验）
     */
    suspend fun isExportUpToDate(
        gameRootDirPath: String,
        projectId: String,
        projectUpdatedAt: Long,
        pages: List<UIStudioPage>,
        exportConfig: UIExportConfig,
        activePageId: String = ""
    ): Boolean = false

    /**
     * 检查外部游戏工程源码库是否有更新变化，若有（或 force = true / 缺失依赖）则编译生成运行 JS 库。
     * 当 force = true 时跳过时间戳缓存判定强制编译。
     * 若检测到缺失 node_modules，会自动先执行 pnpm install。
     * @param force 是否强制编译（忽略时间戳缓存）
     * @return Result<Boolean> true=执行了编译并成功，false=源码无变化跳过编译
     */
    suspend fun compileGameSourceIfNeeded(
        gameRootDirPath: String,
        force: Boolean = false,
        onLog: (String) -> Unit = {}
    ): Result<Boolean> = Result.success(false)

    /**
     * 将当前 UI Studio 页面图元树与切片资产导出到游戏项目，并执行一次 rollup 极速编译打包
     */
    suspend fun exportCurrentPageToGame(
        gameRootDirPath: String,
        page: UIStudioPage,
        assetLibrary: UIAssetLibrary?,
        allPages: List<UIStudioPage> = listOf(page),
        viewFolders: List<UIViewFolder> = emptyList(),
        exportConfig: UIExportConfig = UIExportConfig(),
        onLog: (String) -> Unit = {}
    ): Result<Unit>
    /**
     * 扫描外部导出工程的 `src` 源码目录树；若未初始化或目录不存在则返回 null
     */
    fun scanExportSrcDirectory(gameRootDirPath: String): ExportSrcDirectoryResult? = null

    /**
     * 读取外部导出工程 `src` 目录下指定相对路径的源码文本（用于只读预览）
     */
    fun readExportSrcFile(gameRootDirPath: String, relativePath: String): String? = null

    /**
     * 安全扫描目标游戏工程根目录下的文件与目录列表（排除 `.git` 与 `node_modules`）。
     * 供 AI 工具 (`list_game_project_files`) 调用。
     */
    fun listGameProjectFiles(
        gameRootDirPath: String,
        subPath: String = "",
        maxDepth: Int = 4,
        maxEntries: Int = 300
    ): Result<List<ExportSrcEntry>> =
        Result.failure(UnsupportedOperationException("当前平台暂不支持扫描游戏工程目录"))

    /**
     * 安全读取目标游戏工程内指定相对路径的文本文件（支持行号切片）。
     */
    fun readGameProjectFile(
        gameRootDirPath: String,
        relativePath: String,
        offset: Int = 1,
        limit: Int = 400
    ): Result<String> =
        Result.failure(UnsupportedOperationException("当前平台暂不支持读取游戏工程文件"))

    /**
     * 安全写入或局部精确编辑目标游戏工程内的文本文件。
     * @param mode "write" 表示新建或整文件覆盖；"edit" 表示将 [oldText] 精确替换为 [newText]
     */
    fun writeGameProjectFile(
        gameRootDirPath: String,
        relativePath: String,
        mode: String,
        content: String = "",
        oldText: String = "",
        newText: String = "",
        replaceAll: Boolean = false
    ): Result<String> =
        Result.failure(UnsupportedOperationException("当前平台暂不支持写入游戏工程文件"))

    /**
     * 检查当前环境（用户级 ~/.npmrc 或系统环境变量）是否已配置 GitHub Packages Token。
     */
    fun isGithubPackagesTokenConfigured(): Boolean = false

    /**
     * 将 GitHub Packages Token 写入用户级 ~/.npmrc（保留其余现有配置行）。
     */
    fun saveGithubPackagesToken(token: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前平台暂不支持写入 ~/.npmrc"))
}

expect fun createGameScaffoldBridge(): GameScaffoldBridge
