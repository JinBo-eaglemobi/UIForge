package com.uiforge.ui.uistudio.delegate

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.uiforge.data.TemplateFile
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.getCurrentTimeMillis
import com.uiforge.getPlatform
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.manager.ConfigManager
import com.uiforge.manager.NotificationManager
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.model.export.EmbeddedPreviewPresentation
import com.uiforge.model.export.PreviewBrowserMode
import com.uiforge.model.export.UIExportConfig
import com.uiforge.viewmodel.AppSettingsViewModel
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.service.game.GameScaffoldBridge
import com.uiforge.service.game.GameUiLayoutSerializer
import com.uiforge.service.game.GameUiLayoutValidator
import com.uiforge.service.game.createEmbeddedBrowserControlBridge
import com.uiforge.service.game.createEmbeddedPreviewBridge
import com.uiforge.service.mcp.PreviewRuntimeRegistry
import com.uiforge.state.ui.ProjectState
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.uistudio.UIStudioState
import com.uiforge.ui.uistudio.model.PendingExportAction
import com.uiforge.ui.uistudio.model.PendingExportWarningConfirm
import com.uiforge.ui.uistudio.model.UIAssetLibrary
import com.uiforge.utils.AppLogger
import com.uiforge.utils.Toast

/**
 * 游戏工程导出与预览域委托：
 * 承载游戏脚手架关联、初始化激活、未保存页面弹窗拦截自动保存续导、
 * 磁盘实时重读页面/素材导出以及浏览器预览运行调度逻辑。
 */
class GameExportDelegate(
    private val getState: () -> UIStudioState,
    private val setState: (UIStudioState) -> Unit,
    private val scope: CoroutineScope,
    private val scaffoldBridge: GameScaffoldBridge,
    private val viewport: ViewportDelegate,
    private val assetLibrary: AssetLibraryDelegate,
    private val saveProject: (TemplateRepository) -> Unit
) {
    private var state: UIStudioState
        get() = getState()
        set(value) = setState(value)

    /** 内置 Chromium 浏览器与后台内核下载跨平台桥接 */
    val embeddedPreviewBridge = createEmbeddedPreviewBridge()

    init {
        createEmbeddedBrowserControlBridge().registerPreviewWindowLauncher { url ->
            openEmbeddedPreviewForAi(url)
        }
    }

    private fun openEmbeddedPreviewForAi(previewUrl: String): Boolean {
        if (!embeddedPreviewBridge.isKernelReady()) {
            AppLogger.w("GameExportDelegate", "AI 请求拉起内置预览窗口失败：内核未就绪")
            return false
        }
        val projName = state.project?.projectId?.ifBlank { "UIForge" } ?: "UIForge"
        scope.launch(Dispatchers.Main) {
            state = state.copy(
                embeddedPreviewUrl = previewUrl,
                embeddedPreviewReloadSeq = state.embeddedPreviewReloadSeq + 1,
                embeddedPreviewPresentation = EmbeddedPreviewPresentation.WINDOW,
                embeddedPreviewTitle = "$projName - 内置预览",
                isEmbeddedPreviewTabActive = false
            )
        }
        return true
    }

    /** 关闭内置浏览器预览宿主 */
    fun dismissEmbeddedPreview() {
        state = state.copy(embeddedPreviewUrl = null, isEmbeddedPreviewTabActive = false)
    }

    /** 切换工作台内置浏览器预览标签页的激活状态 */
    fun activateEmbeddedPreviewTab(active: Boolean) {
        if (active && state.embeddedPreviewUrl == null) return
        state = state.copy(isEmbeddedPreviewTabActive = active)
    }

    /**
     * 显式弹出游戏项目初始化与激活向导弹窗。
     */
    fun showGameActivationDialog() {
        state = state.copy(
            isGameActivationDialogVisible = true,
            isGameActivating = false,
            gameActivationStep = 0,
            gameActivationMessage = "",
            gameActivationLogs = emptyList(),
            gameActivationError = null
        )
    }

    /**
     * 关闭游戏激活向导弹窗（进行中时阻断关闭）。
     */
    fun dismissGameActivationDialog() {
        if (state.isGameActivating) return
        state = state.copy(isGameActivationDialogVisible = false)
    }

    /**
     * 更新工程绑定的游戏路径与纯代码资源导出专属配置，并原子持久化到 template.json。
     */
    fun updateGameProjectAndExportConfig(
        path: String,
        exportConfig: UIExportConfig,
        repo: TemplateRepository
    ) {
        val proj = state.project ?: return
        val updated = proj.copy(
            gameProjectPath = path.trim().ifBlank { null },
            exportConfig = exportConfig
        )
        state = state.copy(project = updated)
        scope.launch {
            repo.saveTemplate(updated.projectId, updated, unloadedPageIds = state.unloadedPageIds)
            Toast.show("游戏工程路径与导出配置已保存", ToastType.SUCCESS)
        }
    }

    /**
     * 用户取消未保存修改确认弹窗，放弃本次挂起的导出/预览操作。
     */
    fun cancelPendingExport() {
        state = state.copy(pendingExportAction = null)
    }

    /**
     * 用户确认「保存并继续导出」：先原子保存当前全部已修改页面至磁盘，再继续执行挂起的导出/构建/预览流水线。
     */
    fun confirmPendingExportWithAutoSave(repo: TemplateRepository) {
        val action = state.pendingExportAction ?: return
        val proj = state.project ?: run {
            state = state.copy(pendingExportAction = null)
            return
        }
        state = state.copy(pendingExportAction = null)

        scope.launch {
            val savedOk = try {
                val targetProj = when (action) {
                    is PendingExportAction.ExportAndPreview -> proj.copy(
                        gameProjectPath = action.targetDir.trim().ifBlank { null },
                        exportConfig = action.exportConfig
                    )
                    is PendingExportAction.ActivateGameProject -> proj.copy(
                        exportConfig = action.exportConfig
                    )
                    is PendingExportAction.BindExistingGameProject -> proj.copy(
                        exportConfig = action.exportConfig
                    )
                    PendingExportAction.RunPreview -> proj
                    PendingExportAction.CompileExport -> proj
                    PendingExportAction.CompileCode -> proj
                }
                repo.saveTemplate(targetProj.projectId, targetProj, unloadedPageIds = state.unloadedPageIds)
                viewport.saveViewportCache(targetProj.projectId)
                viewport.saveWorkspaceLayout(targetProj.projectId)
                val now = getCurrentTimeMillis()
                state = state.copy(
                    project = targetProj.copy(updatedAt = now),
                    isDirty = false,
                    dirtyPageIds = emptySet()
                )
                true
            } catch (e: Exception) {
                AppLogger.e("GameExportDelegate", "自动保存页面失败，已中止导出: ${e.message}", e)
                Toast.show("自动保存页面失败，已中止导出: ${e.message}", ToastType.ERROR)
                false
            }
            if (!savedOk) return@launch

            when (action) {
                PendingExportAction.RunPreview -> executeRunPreview(repo)
                PendingExportAction.CompileExport -> executeCompileExport(repo)
                PendingExportAction.CompileCode -> executeCompileCode()
                is PendingExportAction.ExportAndPreview -> executeExportAndPreview(
                    targetDir = action.targetDir,
                    exportConfig = action.exportConfig,
                    repo = repo
                )
                is PendingExportAction.ActivateGameProject -> executeActivateGameProject(
                    repo = repo,
                    gameProjectName = action.gameProjectName,
                    targetDir = action.targetDir,
                    exportConfig = action.exportConfig,
                    githubToken = action.githubToken
                )
                is PendingExportAction.BindExistingGameProject -> executeBindExistingGameProject(
                    repo = repo,
                    gameProjectName = action.gameProjectName,
                    targetDir = action.targetDir,
                    exportConfig = action.exportConfig
                )
            }
        }
    }

    /**
     * 用户取消忽略警告确认弹窗，放弃本次挂起的导出/预览操作。
     */
    fun cancelPendingExportWarning() {
        state = state.copy(pendingExportWarningConfirm = null)
    }

    /**
     * 用户确认忽略警告并继续导出：继续执行挂起的导出/构建/预览流水线（跳过警告校验）。
     */
    fun confirmPendingExportWithWarnings(repo: TemplateRepository) {
        val pending = state.pendingExportWarningConfirm ?: return
        state = state.copy(pendingExportWarningConfirm = null)
        scope.launch {
            when (val action = pending.action) {
                PendingExportAction.RunPreview -> executeRunPreview(repo, skipWarningConfirm = true)
                PendingExportAction.CompileExport -> executeCompileExport(repo, skipWarningConfirm = true)
                is PendingExportAction.ExportAndPreview -> executeExportAndPreview(
                    targetDir = action.targetDir,
                    exportConfig = action.exportConfig,
                    repo = repo,
                    skipWarningConfirm = true
                )
                else -> return@launch
            }
        }
    }

    /**
     * 导出前统一布局校验预检：
     * 遍历各页面调用统一布局校验器；若存在任一 ERROR 则直接返回 (0, emptyList(), 0)（交由正式导出报错拦截）；
     * 若仅存在 WARNING 则统计总数并最多收集前 200 条警告明细。
     */
    private fun collectExportLayoutWarnings(pages: List<UIStudioPage>): Triple<Int, List<String>, Int> {
        var totalWarnings = 0
        val details = mutableListOf<String>()

        for (page in pages) {
            // 单文件静态校验边界（对齐官方 layout-validator.js）：不内联展开 LIST 引用模板页
            val pageJson = GameUiLayoutSerializer.serializePageToJson(page = page)
            val report = GameUiLayoutValidator.validatePage(
                pageId = page.id,
                root = pageJson
            )
            if (!report.isValid) {
                return Triple(0, emptyList(), 0)
            }
            val pageWarnings = report.warnings
            totalWarnings += pageWarnings.size
            for (w in pageWarnings) {
                if (details.size < 200) {
                    details.add("[${page.id}] ${w.format()}")
                }
            }
        }
        val foldedCount = (totalWarnings - details.size).coerceAtLeast(0)
        return Triple(totalWarnings, details, foldedCount)
    }

    /**
     * 导出前统一从磁盘实时重新读取工程配置、全部独立页面 (含未在编辑器标签页打开的 unloadedPageIds 页面)
     * 与最新素材库，彻底杜绝复用内存空壳或陈旧数据。
     */
    private suspend fun resolveFreshProjectAndAssetsForExport(
        repo: TemplateRepository,
        baseProject: ProjectState
    ): Pair<ProjectState, UIAssetLibrary> {
        val diskProject = try {
            repo.getTemplateByName(baseProject.projectId)
        } catch (e: Exception) {
            AppLogger.w("GameExportDelegate", "从磁盘重读工程失败，将按页回退读取: ${e.message}")
            null
        }

        val resolvedPages = if (diskProject != null) {
            diskProject.studioPages.map { diskPage ->
                if (diskPage.id in state.dirtyPageIds) {
                    baseProject.studioPages.find { it.id == diskPage.id } ?: diskPage
                } else {
                    diskPage
                }
            }
        } else {
            baseProject.studioPages.map { memPage ->
                if (memPage.id in state.dirtyPageIds) {
                    memPage
                } else {
                    repo.loadStudioPage(baseProject.projectId, memPage.id) ?: memPage
                }
            }
        }

        val freshProject = (diskProject ?: baseProject).copy(
            studioPages = resolvedPages,
            gameProjectPath = baseProject.gameProjectPath ?: diskProject?.gameProjectPath,
            exportConfig = baseProject.exportConfig ?: diskProject?.exportConfig
        )
        val freshAssets = assetLibrary.loadAssetLibraryFromDisk(freshProject.projectId)
        return freshProject to freshAssets
    }

    /**
     * 显式以给定的目标目录和导出配置执行保存、导出与浏览器预览，消除状态延迟闭包。
     */
    fun exportAndPreviewGame(
        targetDir: String,
        exportConfig: UIExportConfig,
        repo: TemplateRepository
    ) {
        if (state.project == null) return
        AppLogger.d("GameExport", "[导出预览] 请求导出并预览: targetDir=$targetDir, hasUnsavedChanges=${state.hasUnsavedChanges}")
        if (state.hasUnsavedChanges) {
            state = state.copy(
                pendingExportAction = PendingExportAction.ExportAndPreview(
                    targetDir = targetDir,
                    exportConfig = exportConfig
                )
            )
            return
        }
        scope.launch {
            executeExportAndPreview(targetDir, exportConfig, repo)
        }
    }

    private suspend fun executeExportAndPreview(
        targetDir: String,
        exportConfig: UIExportConfig,
        repo: TemplateRepository,
        skipWarningConfirm: Boolean = false
    ) {
        val proj = state.project ?: return
        BackgroundTaskManager.startTask(
            id = "gp_export_preview",
            title = "导出并预览游戏 UI",
            detail = "正在保存并重读最新源文件...",
            category = BackgroundTaskCategory.GAME_PROJECT,
            progress = 0.1f
        )
        try {
            val updated = proj.copy(
                gameProjectPath = targetDir.trim().ifBlank { null },
                exportConfig = exportConfig
            )
            state = state.copy(
                project = updated,
                isGameActivationDialogVisible = false
            )
            repo.saveTemplate(updated.projectId, updated, unloadedPageIds = state.unloadedPageIds)

            val (freshProj, freshAssets) = resolveFreshProjectAndAssetsForExport(repo, updated)
            val exportPage = resolveExportTargetPage(freshProj.studioPages, exportConfig, state.currentViewId)
            if (exportPage != null) {
                if (!skipWarningConfirm) {
                    val (warnCount, warnDetails, foldedCount) = collectExportLayoutWarnings(freshProj.studioPages)
                    if (warnCount > 0) {
                        state = state.copy(
                            pendingExportWarningConfirm = PendingExportWarningConfirm(
                                action = PendingExportAction.ExportAndPreview(targetDir, exportConfig),
                                warningCount = warnCount,
                                warningDetails = warnDetails,
                                foldedCount = foldedCount
                            )
                        )
                        BackgroundTaskManager.cancelTask("gp_export_preview", "检测到 $warnCount 个布局警告，等待用户确认")
                        return
                    }
                }

                Toast.show("正在从磁盘重读源文件并导出 UI 资源...", ToastType.INFO)
                BackgroundTaskManager.updateTask("gp_export_preview", detail = "正在导出 UI 资源...", progress = 0.35f)
                var exportWarningCount = 0
                var foundWarningSummary = false
                val exportResult = scaffoldBridge.exportCurrentPageToGame(
                    gameRootDirPath = targetDir,
                    page = exportPage,
                    assetLibrary = freshAssets,
                    allPages = freshProj.studioPages,
                    viewFolders = freshProj.studioViewFolders,
                    exportConfig = exportConfig,
                    onLog = { line ->
                        BackgroundTaskManager.appendLog("gp_export_preview", line)
                        val summaryWarnings = parseLayoutWarningsFromLog(line)
                        if (summaryWarnings != null) {
                            exportWarningCount = summaryWarnings
                            foundWarningSummary = true
                        } else if (!foundWarningSummary && line.contains("⚠️ [布局校验]")) {
                            exportWarningCount++
                        }
                    }
                )
                if (exportResult.isFailure) {
                    val err = exportResult.exceptionOrNull()
                    val msg = "UI 资源导出失败: ${err?.message ?: "未知错误"}"
                    AppLogger.e("GameExportDelegate", "executeExportAndPreview 导出 UI 资源失败 (targetDir=$targetDir): ${err?.message ?: "未知错误"}", err)
                    Toast.show(msg, ToastType.ERROR)
                    BackgroundTaskManager.failTask("gp_export_preview", msg)
                    return
                }

                syncMainPageCacheIfNeeded(repo, freshProj, exportConfig, exportPage)

                if (exportWarningCount > 0) {
                    publishExportNotice("UI 资源导出完成，但存在 $exportWarningCount 个布局警告，请在后台任务查看明细", ToastType.WARNING)
                }

                BackgroundTaskManager.updateTask("gp_export_preview", detail = "正在编译游戏源码...", progress = 0.7f)
                val compileResult = scaffoldBridge.compileGameSourceIfNeeded(
                    gameRootDirPath = targetDir,
                    onLog = { line -> BackgroundTaskManager.appendLog("gp_export_preview", line) }
                )
                if (compileResult.isFailure) {
                    val err = compileResult.exceptionOrNull()
                    val msg = "源码编译失败: ${err?.message ?: "未知错误"}"
                    AppLogger.e("GameExportDelegate", "executeExportAndPreview 源码编译失败 (targetDir=$targetDir): ${err?.message ?: "未知错误"}", err)
                    Toast.show(msg, ToastType.ERROR)
                    BackgroundTaskManager.failTask("gp_export_preview", msg)
                    return
                }

                val rawPreviewUrl = scaffoldBridge.getPreviewUrl(
                    targetDir,
                    useHttps = exportConfig.useHttps,
                    preferredHttpPort = exportConfig.previewPort,
                    preferredHttpsPort = exportConfig.previewHttpsPort
                )
                val previewUrl = rawPreviewUrl?.let { exportConfig.buildPreviewUrl(it) }
                if (!previewUrl.isNullOrBlank()) {
                    val afterPreview = rawPreviewUrl.substringAfter("/preview/", "")
                    val rootKey = if (afterPreview.contains('/')) afterPreview.substringBefore('/') else ""
                    PreviewRuntimeRegistry.recordMountedPreview(
                        gameRootDirPath = targetDir,
                        rootKey = rootKey,
                        rawUrl = rawPreviewUrl,
                        fullPreviewUrl = previewUrl,
                        useHttps = exportConfig.useHttps
                    )
                    openPreviewAndRecordLog(
                        taskId = "gp_export_preview",
                        previewUrl = previewUrl,
                        successToast = "UI 资源已导出并同步最新源码，正在打开预览",
                        successDetail = "导出并启动预览成功"
                    )
                } else {
                    AppLogger.e("GameExportDelegate", "executeExportAndPreview 未找到预览入口页面 (build/index.html, targetDir=$targetDir)", null)
                    Toast.show("未找到预览入口页面 (build/index.html)", ToastType.ERROR)
                    BackgroundTaskManager.failTask("gp_export_preview", "未找到预览入口页面 (build/index.html)")
                }
            } else {
                Toast.show("当前工程中没有可导出的页面", ToastType.INFO)
                BackgroundTaskManager.completeTask("gp_export_preview", "当前工程无可导出页面")
            }
        } catch (e: CancellationException) {
            BackgroundTaskManager.cancelTask("gp_export_preview", "已取消")
            throw e
        } catch (e: Exception) {
            Toast.show("导出预览异常: ${e.message ?: "未知错误"}", ToastType.ERROR)
            BackgroundTaskManager.failTask("gp_export_preview", e.message ?: "导出预览异常")
            throw e
        }
    }

    /**
     * 点击【▶ 运行预览】核心处理流程：
     * 1. 若尚未配置关联路径或尚未选择导出格式，则自动拦截并唤起融合设置弹窗引导初次配置；
     * 2. 若当前有未保存修改的页面，先弹窗提示用户确认自动保存后再继续导出；
     * 3. 若已配置且工程已激活：每次均先从磁盘实时读取最新页面与素材源文件校对是否最新，按需重导出与编译并打开预览；
     * 4. 若已配置但工程未激活，同样呼出融合弹窗引导激活。
     */
    fun onRunPreviewClicked(repo: TemplateRepository) {
        val proj = state.project ?: return
        val gamePath = proj.gameProjectPath
        AppLogger.d("GameExport", "[运行预览] 触发运行预览: projectId=${proj.projectId}, gameProjectPath=$gamePath, hasUnsavedChanges=${state.hasUnsavedChanges}")

        if (gamePath.isNullOrBlank() || proj.exportConfig == null) {
            showGameActivationDialog()
            return
        }

        if (scaffoldBridge.isGameProjectActivated(gamePath)) {
            if (state.isRunningPreview || state.isCompilingExport || state.isCompilingCode) return
            if (state.hasUnsavedChanges) {
                state = state.copy(pendingExportAction = PendingExportAction.RunPreview)
                return
            }
            scope.launch {
                executeRunPreview(repo)
            }
            return
        }
        showGameActivationDialog()
    }

    private suspend fun executeRunPreview(
        repo: TemplateRepository,
        skipWarningConfirm: Boolean = false
    ) {
        val proj = state.project ?: return
        val gamePath = proj.gameProjectPath ?: return
        if (state.isRunningPreview || state.isCompilingExport || state.isCompilingCode) return
        state = state.copy(isRunningPreview = true)
        BackgroundTaskManager.startTask(
            id = "gp_run_preview",
            title = "运行游戏预览",
            detail = "正在检查导出与源码状态...",
            category = BackgroundTaskCategory.GAME_PROJECT,
            progress = 0.15f
        )

        try {
            val (freshProj, freshAssets) = resolveFreshProjectAndAssetsForExport(repo, proj)
            val exportCfg = freshProj.exportConfig ?: UIExportConfig()
            val allPages = freshProj.studioPages
            val exportPage = resolveExportTargetPage(allPages, exportCfg, state.currentViewId)

            var didExport = false
            var exportWarningCount = 0
            var foundWarningSummary = false
            if (exportPage != null) {
                val upToDate = scaffoldBridge.isExportUpToDate(
                    gameRootDirPath = gamePath,
                    projectId = freshProj.projectId,
                    projectUpdatedAt = freshProj.updatedAt,
                    pages = allPages,
                    exportConfig = exportCfg,
                    activePageId = exportPage.id
                )
                if (!upToDate) {
                    if (!skipWarningConfirm) {
                        val (warnCount, warnDetails, foldedCount) = collectExportLayoutWarnings(allPages)
                        if (warnCount > 0) {
                            state = state.copy(
                                pendingExportWarningConfirm = PendingExportWarningConfirm(
                                    action = PendingExportAction.RunPreview,
                                    warningCount = warnCount,
                                    warningDetails = warnDetails,
                                    foldedCount = foldedCount
                                )
                            )
                            BackgroundTaskManager.cancelTask("gp_run_preview", "检测到 $warnCount 个布局警告，等待用户确认")
                            return
                        }
                    }

                    Toast.show("正在从磁盘读取最新源文件并导出 UI 资源...", ToastType.INFO)
                    BackgroundTaskManager.updateTask("gp_run_preview", detail = "正在导出 UI 资源...", progress = 0.4f)
                    val exportResult = scaffoldBridge.exportCurrentPageToGame(
                        gameRootDirPath = gamePath,
                        page = exportPage,
                        assetLibrary = freshAssets,
                        allPages = allPages,
                        viewFolders = freshProj.studioViewFolders,
                        exportConfig = exportCfg,
                        onLog = { line ->
                            BackgroundTaskManager.appendLog("gp_run_preview", line)
                            val summaryWarnings = parseLayoutWarningsFromLog(line)
                            if (summaryWarnings != null) {
                                exportWarningCount = summaryWarnings
                                foundWarningSummary = true
                            } else if (!foundWarningSummary && line.contains("⚠️ [布局校验]")) {
                                exportWarningCount++
                            }
                        }
                    )
                    if (exportResult.isFailure) {
                        val err = exportResult.exceptionOrNull()
                        val msg = "UI 资源导出失败: ${err?.message ?: "未知错误"}"
                        AppLogger.e("GameExportDelegate", "executeRunPreview 导出 UI 资源失败 (gamePath=$gamePath): ${err?.message ?: "未知错误"}", err)
                        Toast.show(msg, ToastType.ERROR)
                        BackgroundTaskManager.failTask("gp_run_preview", msg)
                        return
                    }
                    didExport = true
                    syncMainPageCacheIfNeeded(repo, freshProj, exportCfg, exportPage)
                    if (exportWarningCount > 0) {
                        publishExportNotice("UI 资源导出完成，但存在 $exportWarningCount 个布局警告，请在后台任务查看明细", ToastType.WARNING)
                    }
                }
            }

            BackgroundTaskManager.updateTask("gp_run_preview", detail = "正在校验并编译源码...", progress = 0.75f)
            val compileResult = scaffoldBridge.compileGameSourceIfNeeded(
                gameRootDirPath = gamePath,
                force = false,
                onLog = { line -> BackgroundTaskManager.appendLog("gp_run_preview", line) }
            )
            if (compileResult.isFailure) {
                val err = compileResult.exceptionOrNull()
                val msg = "源码编译失败: ${err?.message ?: "未知错误"}"
                AppLogger.e("GameExportDelegate", "executeRunPreview 源码编译失败 (gamePath=$gamePath): ${err?.message ?: "未知错误"}", err)
                Toast.show(msg, ToastType.ERROR)
                BackgroundTaskManager.failTask("gp_run_preview", msg)
                return
            }
            val didCompile = compileResult.getOrDefault(false)

            val rawPreviewUrl = scaffoldBridge.getPreviewUrl(
                gamePath,
                useHttps = exportCfg.useHttps,
                preferredHttpPort = exportCfg.previewPort,
                preferredHttpsPort = exportCfg.previewHttpsPort
            )
            val previewUrl = rawPreviewUrl?.let { exportCfg.buildPreviewUrl(it) }
            if (!previewUrl.isNullOrBlank()) {
                val afterPreview = rawPreviewUrl.substringAfter("/preview/", "")
                val rootKey = if (afterPreview.contains('/')) afterPreview.substringBefore('/') else ""
                PreviewRuntimeRegistry.recordMountedPreview(
                    gameRootDirPath = gamePath,
                    rootKey = rootKey,
                    rawUrl = rawPreviewUrl,
                    fullPreviewUrl = previewUrl,
                    useHttps = exportCfg.useHttps
                )
                val statusMsg = when {
                    didExport && didCompile -> "UI 资源已同步且源码编译完成，正在打开预览"
                    didCompile -> "源码编译完成，正在打开预览"
                    didExport -> "UI 资源已同步，正在打开预览"
                    else -> "资源与源码均为最新，已打开预览"
                }
                openPreviewAndRecordLog(
                    taskId = "gp_run_preview",
                    previewUrl = previewUrl,
                    successToast = statusMsg,
                    successDetail = statusMsg
                )
            } else {
                AppLogger.e("GameExportDelegate", "executeRunPreview 未找到预览入口页面 (build/index.html, gamePath=$gamePath)", null)
                Toast.show("未找到预览入口页面 (build/index.html)", ToastType.ERROR)
                BackgroundTaskManager.failTask("gp_run_preview", "未找到预览入口页面 (build/index.html)")
            }
        } catch (e: CancellationException) {
            BackgroundTaskManager.cancelTask("gp_run_preview", "已取消")
            throw e
        } catch (e: Exception) {
            Toast.show("运行预览异常: ${e.message ?: "未知错误"}", ToastType.ERROR)
            BackgroundTaskManager.failTask("gp_run_preview", e.message ?: "运行预览异常")
            throw e
        } finally {
            state = state.copy(isRunningPreview = false)
        }
    }

    /**
     * 点击【强制导出 UI 资源】核心处理流程：
     * 1. 检查关联路径与导出配置，若未配置则唤起激活向导；
     * 2. 若工程已激活：防重入检查、未保存修改挂起确认或直接异步全量覆盖导出 UI 资源；
     * 3. 若未激活则唤起激活向导。
     */
    fun onCompileExportClicked(repo: TemplateRepository) {
        val proj = state.project ?: return
        val gamePath = proj.gameProjectPath
        AppLogger.d("GameExport", "[强制导出] 触发强制导出 UI 资源: projectId=${proj.projectId}, gameProjectPath=$gamePath, hasUnsavedChanges=${state.hasUnsavedChanges}")

        if (gamePath.isNullOrBlank() || proj.exportConfig == null) {
            showGameActivationDialog()
            return
        }

        if (scaffoldBridge.isGameProjectActivated(gamePath)) {
            if (state.isRunningPreview || state.isCompilingExport || state.isCompilingCode) return
            if (state.hasUnsavedChanges) {
                state = state.copy(pendingExportAction = PendingExportAction.CompileExport)
                return
            }
            scope.launch {
                executeCompileExport(repo)
            }
            return
        }
        showGameActivationDialog()
    }

    private suspend fun executeCompileExport(
        repo: TemplateRepository,
        skipWarningConfirm: Boolean = false
    ) {
        val proj = state.project ?: return
        val gamePath = proj.gameProjectPath ?: return
        if (state.isRunningPreview || state.isCompilingExport || state.isCompilingCode) return
        state = state.copy(isCompilingExport = true)
        BackgroundTaskManager.startTask(
            id = "gp_compile_export",
            title = "强制导出 UI 资源",
            detail = "正在从磁盘读取最新源文件...",
            category = BackgroundTaskCategory.GAME_PROJECT,
            progress = 0.15f
        )

        try {
            val (freshProj, freshAssets) = resolveFreshProjectAndAssetsForExport(repo, proj)
            val exportCfg = freshProj.exportConfig ?: UIExportConfig()
            val allPages = freshProj.studioPages
            val exportPage = resolveExportTargetPage(allPages, exportCfg, state.currentViewId)

            if (exportPage == null) {
                val msg = "当前工程中没有可导出的页面"
                AppLogger.e("GameExportDelegate", "executeCompileExport 失败: $msg", null)
                Toast.show(msg, ToastType.ERROR)
                BackgroundTaskManager.failTask("gp_compile_export", msg)
                return
            }

            if (!skipWarningConfirm) {
                val (warnCount, warnDetails, foldedCount) = collectExportLayoutWarnings(allPages)
                if (warnCount > 0) {
                    state = state.copy(
                        pendingExportWarningConfirm = PendingExportWarningConfirm(
                            action = PendingExportAction.CompileExport,
                            warningCount = warnCount,
                            warningDetails = warnDetails,
                            foldedCount = foldedCount
                        )
                    )
                    BackgroundTaskManager.cancelTask("gp_compile_export", "检测到 $warnCount 个布局警告，等待用户确认")
                    return
                }
            }

            BackgroundTaskManager.updateTask("gp_compile_export", detail = "正在全量导出 UI 资源...", progress = 0.4f)
            var exportWarningCount = 0
            var foundWarningSummary = false
            val exportResult = scaffoldBridge.exportCurrentPageToGame(
                gameRootDirPath = gamePath,
                page = exportPage,
                assetLibrary = freshAssets,
                allPages = allPages,
                viewFolders = freshProj.studioViewFolders,
                exportConfig = exportCfg,
                onLog = { line ->
                    BackgroundTaskManager.appendLog("gp_compile_export", line)
                    val summaryWarnings = parseLayoutWarningsFromLog(line)
                    if (summaryWarnings != null) {
                        exportWarningCount = summaryWarnings
                        foundWarningSummary = true
                    } else if (!foundWarningSummary && line.contains("⚠️ [布局校验]")) {
                        exportWarningCount++
                    }
                }
            )
            if (exportResult.isFailure) {
                val err = exportResult.exceptionOrNull()
                val msg = "UI 资源导出失败: ${err?.message ?: "未知错误"}"
                AppLogger.e("GameExportDelegate", "executeCompileExport 导出 UI 资源失败 (gamePath=$gamePath): ${err?.message ?: "未知错误"}", err)
                Toast.show(msg, ToastType.ERROR)
                BackgroundTaskManager.failTask("gp_compile_export", msg)
                return
            }

            syncMainPageCacheIfNeeded(repo, freshProj, exportCfg, exportPage)

            if (exportWarningCount > 0) {
                publishExportNotice("UI 资源导出完成，但存在 $exportWarningCount 个布局警告，请在后台任务查看明细", ToastType.WARNING)
            }

            val successMsg = "已按 ${exportCfg.format.name} 格式强制全量覆盖导出 UI 资源"
            Toast.show(successMsg, ToastType.SUCCESS)
            BackgroundTaskManager.completeTask("gp_compile_export", successMsg)
        } catch (e: CancellationException) {
            BackgroundTaskManager.cancelTask("gp_compile_export", "已取消")
            throw e
        } catch (e: Exception) {
            Toast.show("导出 UI 资源异常: ${e.message ?: "未知错误"}", ToastType.ERROR)
            BackgroundTaskManager.failTask("gp_compile_export", e.message ?: "导出 UI 资源异常")
            throw e
        } finally {
            state = state.copy(isCompilingExport = false)
        }
    }

    /**
     * 点击【编译代码】核心处理流程：
     * 1. 检查关联路径与导出配置，若未配置则唤起激活向导；
     * 2. 若工程未激活，同样唤起激活向导；
     * 3. 若工程已激活：防重入检查，纯代码编译，不导出 UI 资源，不触发未保存页面导出确认。
     */
    fun onCompileCodeClicked() {
        val proj = state.project ?: return
        val gamePath = proj.gameProjectPath
        AppLogger.d("GameExport", "[编译代码] 触发纯代码编译: projectId=${proj.projectId}, gameProjectPath=$gamePath")

        if (gamePath.isNullOrBlank() || proj.exportConfig == null) {
            showGameActivationDialog()
            return
        }

        if (scaffoldBridge.isGameProjectActivated(gamePath)) {
            if (state.isRunningPreview || state.isCompilingExport || state.isCompilingCode) return
            scope.launch {
                executeCompileCode()
            }
            return
        }
        showGameActivationDialog()
    }

    private suspend fun executeCompileCode() {
        val proj = state.project ?: return
        val gamePath = proj.gameProjectPath ?: return
        if (state.isRunningPreview || state.isCompilingExport || state.isCompilingCode) return
        state = state.copy(isCompilingCode = true)
        BackgroundTaskManager.startTask(
            id = "gp_compile_code",
            title = "编译游戏代码",
            detail = "正在检查依赖并强制编译...",
            category = BackgroundTaskCategory.GAME_PROJECT,
            progress = 0.2f
        )

        try {
            val compileResult = scaffoldBridge.compileGameSourceIfNeeded(
                gameRootDirPath = gamePath,
                force = true,
                onLog = { line -> BackgroundTaskManager.appendLog("gp_compile_code", line) }
            )
            if (compileResult.isFailure) {
                val err = compileResult.exceptionOrNull()
                val msg = "代码编译失败: ${err?.message ?: "未知错误"}"
                AppLogger.e("GameExportDelegate", "executeCompileCode 失败 (gamePath=$gamePath): ${err?.message ?: "未知错误"}", err)
                Toast.show(msg, ToastType.ERROR)
                BackgroundTaskManager.failTask("gp_compile_code", msg)
                return
            }

            val successMsg = "游戏代码编译完成"
            Toast.show(successMsg, ToastType.SUCCESS)
            BackgroundTaskManager.completeTask("gp_compile_code", successMsg)
        } catch (e: CancellationException) {
            BackgroundTaskManager.cancelTask("gp_compile_code", "已取消")
            throw e
        } catch (e: Exception) {
            val msg = "代码编译异常: ${e.message ?: "未知错误"}"
            AppLogger.e("GameExportDelegate", "executeCompileCode 异常 (gamePath=$gamePath)", e)
            Toast.show(msg, ToastType.ERROR)
            BackgroundTaskManager.failTask("gp_compile_code", msg)
            throw e
        } finally {
            state = state.copy(isCompilingCode = false)
        }
    }

    /**
     * 启动游戏工程全自动脚手架流水线与激活构建。
     */
    fun activateGameProject(
        repo: TemplateRepository,
        gameProjectName: String,
        targetDir: String,
        exportConfig: UIExportConfig = state.project?.exportConfig ?: UIExportConfig(),
        githubToken: String? = null
    ) {
        if (state.project == null || state.isGameActivating) return
        AppLogger.d("GameExport", "[激活工程] 请求初始化激活游戏工程: name=$gameProjectName, targetDir=$targetDir, hasUnsavedChanges=${state.hasUnsavedChanges}")
        if (state.hasUnsavedChanges) {
            state = state.copy(
                pendingExportAction = PendingExportAction.ActivateGameProject(
                    gameProjectName = gameProjectName,
                    targetDir = targetDir,
                    exportConfig = exportConfig,
                    githubToken = githubToken
                )
            )
            return
        }
        scope.launch {
            executeActivateGameProject(repo, gameProjectName, targetDir, exportConfig, githubToken)
        }
    }

    private suspend fun executeActivateGameProject(
        repo: TemplateRepository,
        gameProjectName: String,
        targetDir: String,
        exportConfig: UIExportConfig,
        githubToken: String? = null
    ) {
        val proj = state.project ?: return
        if (state.isGameActivating) return

        state = state.copy(
            isGameActivating = true,
            gameActivationStep = 1,
            gameActivationMessage = "正在从磁盘同步最新源文件并初始化脚手架...",
            gameActivationLogs = emptyList(),
            gameActivationError = null
        )
        BackgroundTaskManager.startTask(
            id = "gp_activate",
            title = "初始化并激活游戏工程",
            detail = "正在同步源文件并初始化脚手架...",
            category = BackgroundTaskCategory.GAME_PROJECT,
            progress = 0.05f
        )

        try {
            val (freshProj, freshAssets) = resolveFreshProjectAndAssetsForExport(repo, proj)
            val currentView = resolveExportTargetPage(freshProj.studioPages, exportConfig, state.currentViewId)
            val currentW = currentView?.width?.toInt() ?: state.canvasWidth.toInt()
            val currentH = currentView?.height?.toInt() ?: state.canvasHeight.toInt()

            val gameDirName = gameProjectName.trim()
                .split(Regex("[^A-Za-z0-9]+"))
                .filter { it.isNotBlank() }
                .joinToString("") { part -> part.lowercase().replaceFirstChar { it.uppercase() } }
                .let { if (it.isEmpty()) "gameApp" else if (it.first().isDigit()) "Game$it" else it }
                .replaceFirstChar { it.lowercase() }
            val resBasePath = if (exportConfig.outputAssetDir == "res/gameui" || exportConfig.outputAssetDir.isBlank()) {
                "assets/$gameDirName/"
            } else {
                exportConfig.outputAssetDir.trim().trimEnd('/') + "/"
            }
            val mainPageId = currentView?.id
            val subPageKeys = freshProj.studioPages
                .filter { it.id != mainPageId }
                .map { it.id }

            val result = scaffoldBridge.activateGameProject(
                gameRootDirPath = targetDir,
                projectName = gameProjectName,
                canvasWidth = currentW,
                canvasHeight = currentH,
                resBasePath = resBasePath,
                subPageKeys = subPageKeys,
                githubToken = githubToken,
                onProgress = { step, total, message ->
                    state = state.copy(
                        gameActivationStep = step,
                        gameActivationTotalSteps = total,
                        gameActivationMessage = message
                    )
                    val pct = if (total > 0) (step.toFloat() / total.toFloat()).coerceIn(0f, 0.9f) else null
                    BackgroundTaskManager.updateTask(
                        id = "gp_activate",
                        detail = "[$step/$total] $message",
                        progress = pct
                    )
                },
                onLog = { line ->
                    BackgroundTaskManager.appendLog("gp_activate", line)
                }
            )

            result.fold(
                onSuccess = { _ ->
                    val updatedProj = freshProj.copy(
                        gameProjectPath = targetDir,
                        exportConfig = exportConfig
                    )
                    state = state.copy(
                        project = updatedProj,
                        isGameActivating = false,
                        isGameActivationDialogVisible = false
                    )
                    repo.saveTemplate(updatedProj.projectId, updatedProj, unloadedPageIds = state.unloadedPageIds)

                    if (currentView != null) {
                        BackgroundTaskManager.updateTask("gp_activate", detail = "正在导出 UI 资源...", progress = 0.95f)
                        val exportResult = scaffoldBridge.exportCurrentPageToGame(
                            gameRootDirPath = targetDir,
                            page = currentView,
                            assetLibrary = freshAssets,
                            allPages = updatedProj.studioPages,
                            viewFolders = updatedProj.studioViewFolders,
                            exportConfig = exportConfig,
                            onLog = { line -> BackgroundTaskManager.appendLog("gp_activate", line) }
                        )
                        if (exportResult.isFailure) {
                            val err = exportResult.exceptionOrNull()
                            val msg = "脚手架激活成功，但 UI 资源导出失败: ${err?.message ?: "未知错误"}"
                            AppLogger.e("GameExportDelegate", "executeActivateGameProject 脚手架激活成功但导出 UI 资源失败 (targetDir=$targetDir): ${err?.message ?: "未知错误"}", err)
                            Toast.show(msg, ToastType.ERROR)
                            BackgroundTaskManager.failTask("gp_activate", msg)
                            return
                        }
                        syncMainPageCacheIfNeeded(repo, updatedProj, exportConfig, currentView)
                    }

                    val rawPreviewUrl = scaffoldBridge.getPreviewUrl(
                        targetDir,
                        useHttps = exportConfig.useHttps,
                        preferredHttpPort = exportConfig.previewPort,
                        preferredHttpsPort = exportConfig.previewHttpsPort
                    )
                    val previewUrl = rawPreviewUrl?.let { exportConfig.buildPreviewUrl(it) }
                    if (!previewUrl.isNullOrBlank()) {
                        val afterPreview = rawPreviewUrl.substringAfter("/preview/", "")
                        val rootKey = if (afterPreview.contains('/')) afterPreview.substringBefore('/') else ""
                        PreviewRuntimeRegistry.recordMountedPreview(
                            gameRootDirPath = targetDir,
                            rootKey = rootKey,
                            rawUrl = rawPreviewUrl,
                            fullPreviewUrl = previewUrl,
                            useHttps = exportConfig.useHttps
                        )
                        openPreviewAndRecordLog(
                            taskId = "gp_activate",
                            previewUrl = previewUrl,
                            successToast = "游戏项目初始化与构建成功！",
                            successDetail = "游戏项目初始化与构建成功"
                        )
                    } else {
                        Toast.show("游戏项目初始化与构建成功！", ToastType.SUCCESS)
                        BackgroundTaskManager.completeTask("gp_activate", "游戏项目初始化与构建成功")
                        AppLogger.e("GameExportDelegate", "executeActivateGameProject 未找到预览入口页面 (build/index.html, targetDir=$targetDir)", null)
                    }
                },
                onFailure = { err ->
                    val msg = err.message ?: "激活游戏工程失败"
                    state = state.copy(
                        isGameActivating = false,
                        gameActivationError = msg
                    )
                    BackgroundTaskManager.failTask("gp_activate", msg)
                }
            )
        } catch (e: CancellationException) {
            state = state.copy(isGameActivating = false)
            BackgroundTaskManager.cancelTask("gp_activate", "已取消")
            throw e
        } catch (e: Exception) {
            val msg = e.message ?: "激活游戏工程异常"
            state = state.copy(
                isGameActivating = false,
                gameActivationError = msg
            )
            BackgroundTaskManager.failTask("gp_activate", msg)
        }
    }

    /**
     * 将已存在的成熟游戏工程直接无损关联接入，保留全部已有代码和依赖，并同步最新 UI 导出与按需编译。
     */
    fun bindExistingGameProject(
        repo: TemplateRepository,
        gameProjectName: String,
        targetDir: String,
        exportConfig: UIExportConfig = state.project?.exportConfig ?: UIExportConfig()
    ) {
        if (state.project == null || state.isGameActivating) return
        AppLogger.d("GameExport", "[绑定工程] 请求接入已有游戏工程: name=$gameProjectName, targetDir=$targetDir, hasUnsavedChanges=${state.hasUnsavedChanges}")
        if (state.hasUnsavedChanges) {
            state = state.copy(
                pendingExportAction = PendingExportAction.BindExistingGameProject(
                    gameProjectName = gameProjectName,
                    targetDir = targetDir,
                    exportConfig = exportConfig
                )
            )
            return
        }
        scope.launch {
            executeBindExistingGameProject(repo, gameProjectName, targetDir, exportConfig)
        }
    }

    private suspend fun executeBindExistingGameProject(
        repo: TemplateRepository,
        gameProjectName: String,
        targetDir: String,
        exportConfig: UIExportConfig
    ) {
        val proj = state.project ?: return
        if (state.isGameActivating) return

        state = state.copy(
            isGameActivating = true,
            gameActivationStep = 1,
            gameActivationTotalSteps = 1,
            gameActivationMessage = "正在无损接入成熟游戏工程并同步 UI 资源...",
            gameActivationLogs = emptyList(),
            gameActivationError = null
        )
        BackgroundTaskManager.startTask(
            id = "gp_bind_existing",
            title = "关联已有游戏工程",
            detail = "正在无损接入游戏工程...",
            category = BackgroundTaskCategory.GAME_PROJECT,
            progress = 0.2f
        )

        try {
            val (freshProj, freshAssets) = resolveFreshProjectAndAssetsForExport(repo, proj)
            val currentView = resolveExportTargetPage(freshProj.studioPages, exportConfig, state.currentViewId)
            val currentW = currentView?.width?.toInt() ?: state.canvasWidth.toInt()
            val currentH = currentView?.height?.toInt() ?: state.canvasHeight.toInt()

            val result = scaffoldBridge.bindExistingGameProject(
                gameRootDirPath = targetDir,
                projectName = gameProjectName,
                canvasWidth = currentW,
                canvasHeight = currentH
            )

            result.fold(
                onSuccess = { _ ->
                    val updatedProj = freshProj.copy(
                        gameProjectPath = targetDir,
                        exportConfig = exportConfig
                    )
                    state = state.copy(
                        project = updatedProj,
                        isGameActivating = false,
                        isGameActivationDialogVisible = false
                    )
                    repo.saveTemplate(updatedProj.projectId, updatedProj, unloadedPageIds = state.unloadedPageIds)

                    if (currentView != null) {
                        BackgroundTaskManager.updateTask("gp_bind_existing", detail = "正在导出 UI 资源...", progress = 0.55f)
                        val exportResult = scaffoldBridge.exportCurrentPageToGame(
                            gameRootDirPath = targetDir,
                            page = currentView,
                            assetLibrary = freshAssets,
                            allPages = updatedProj.studioPages,
                            viewFolders = updatedProj.studioViewFolders,
                            exportConfig = exportConfig,
                            onLog = { line -> BackgroundTaskManager.appendLog("gp_bind_existing", line) }
                        )
                        if (exportResult.isFailure) {
                            val err = exportResult.exceptionOrNull()
                            val msg = "关联成功，但 UI 资源导出失败: ${err?.message ?: "未知错误"}"
                            AppLogger.e("GameExportDelegate", "executeBindExistingGameProject 关联成功但导出 UI 资源失败 (targetDir=$targetDir): ${err?.message ?: "未知错误"}", err)
                            Toast.show(msg, ToastType.ERROR)
                            BackgroundTaskManager.failTask("gp_bind_existing", msg)
                            return
                        }
                        syncMainPageCacheIfNeeded(repo, updatedProj, exportConfig, currentView)
                    }

                    BackgroundTaskManager.updateTask("gp_bind_existing", detail = "正在校验并编译源码...", progress = 0.8f)
                    val compileResult = scaffoldBridge.compileGameSourceIfNeeded(
                        gameRootDirPath = targetDir,
                        onLog = { line -> BackgroundTaskManager.appendLog("gp_bind_existing", line) }
                    )
                    if (compileResult.isFailure) {
                        val err = compileResult.exceptionOrNull()
                        val msg = "源码编译失败: ${err?.message ?: "未知错误"}"
                        AppLogger.e("GameExportDelegate", "executeBindExistingGameProject 源码编译失败 (targetDir=$targetDir): ${err?.message ?: "未知错误"}", err)
                        Toast.show(msg, ToastType.ERROR)
                        BackgroundTaskManager.failTask("gp_bind_existing", msg)
                        return
                    }

                    val rawPreviewUrl = scaffoldBridge.getPreviewUrl(
                        targetDir,
                        useHttps = exportConfig.useHttps,
                        preferredHttpPort = exportConfig.previewPort,
                        preferredHttpsPort = exportConfig.previewHttpsPort
                    )
                    val previewUrl = rawPreviewUrl?.let { exportConfig.buildPreviewUrl(it) }
                    if (!previewUrl.isNullOrBlank()) {
                        val afterPreview = rawPreviewUrl.substringAfter("/preview/", "")
                        val rootKey = if (afterPreview.contains('/')) afterPreview.substringBefore('/') else ""
                        PreviewRuntimeRegistry.recordMountedPreview(
                            gameRootDirPath = targetDir,
                            rootKey = rootKey,
                            rawUrl = rawPreviewUrl,
                            fullPreviewUrl = previewUrl,
                            useHttps = exportConfig.useHttps
                        )
                        openPreviewAndRecordLog(
                            taskId = "gp_bind_existing",
                            previewUrl = previewUrl,
                            successToast = "成功关联已有游戏工程并同步最新资源！",
                            successDetail = "成功关联已有游戏工程并同步资源"
                        )
                    } else {
                        Toast.show("成功关联已有游戏工程并同步最新资源！", ToastType.SUCCESS)
                        BackgroundTaskManager.completeTask("gp_bind_existing", "成功关联已有游戏工程并同步资源")
                        AppLogger.e("GameExportDelegate", "executeBindExistingGameProject 未找到预览入口页面 (build/index.html, targetDir=$targetDir)", null)
                    }
                },
                onFailure = { err ->
                    val msg = err.message ?: "关联游戏工程失败"
                    state = state.copy(
                        isGameActivating = false,
                        gameActivationError = msg
                    )
                    BackgroundTaskManager.failTask("gp_bind_existing", msg)
                }
            )
        } catch (e: CancellationException) {
            state = state.copy(isGameActivating = false)
            BackgroundTaskManager.cancelTask("gp_bind_existing", "已取消")
            throw e
        } catch (e: Exception) {
            val msg = e.message ?: "关联游戏工程异常"
            state = state.copy(
                isGameActivating = false,
                gameActivationError = msg
            )
            BackgroundTaskManager.failTask("gp_bind_existing", msg)
        }
    }

    /**
     * 刷新导出工程 `src` 源码目录树。
     * @param promptActivationIfUnconfigured 若目录未配置或未完成初始化，是否自动弹出激活向导提示
     * @param expandSystemSrcFolder 成功加载后是否自动展开视图面板中的 `src` 系统目录
     */
    fun refreshExportSrcTree(
        promptActivationIfUnconfigured: Boolean = false,
        expandSystemSrcFolder: Boolean = false
    ) {
        val gamePath = state.project?.gameProjectPath?.trim().orEmpty()
        if (gamePath.isBlank()) {
            state = state.copy(
                srcDirectoryLabel = null,
                srcEntries = emptyList(),
                selectedSrcFilePath = null,
                selectedSrcFileContent = null
            )
            if (promptActivationIfUnconfigured) {
                Toast.show("请先设置导出目录并完成游戏工程初始化", ToastType.INFO)
                showGameActivationDialog()
            }
            return
        }

        if (!scaffoldBridge.isGameProjectActivated(gamePath)) {
            state = state.copy(
                srcDirectoryLabel = null,
                srcEntries = emptyList(),
                selectedSrcFilePath = null,
                selectedSrcFileContent = null
            )
            if (promptActivationIfUnconfigured) {
                Toast.show("请先完成导出目录配置与游戏工程初始化", ToastType.INFO)
                showGameActivationDialog()
            }
            return
        }

        scope.launch {
            BackgroundTaskManager.startTask(
                id = "gp_refresh_src_tree",
                title = "刷新导出源码树",
                detail = "正在扫描源码目录...",
                category = BackgroundTaskCategory.GAME_PROJECT
            )
            try {
                val result = scaffoldBridge.scanExportSrcDirectory(gamePath)
                if (result == null) {
                    state = state.copy(
                        srcDirectoryLabel = null,
                        srcEntries = emptyList(),
                        selectedSrcFilePath = null,
                        selectedSrcFileContent = null
                    )
                    if (promptActivationIfUnconfigured) {
                        Toast.show("请先完成导出目录配置与游戏工程初始化", ToastType.INFO)
                        showGameActivationDialog()
                    }
                    BackgroundTaskManager.failTask("gp_refresh_src_tree", "未扫描到有效源码目录")
                } else {
                    val nextExpandedViewFolders = if (expandSystemSrcFolder) {
                        state.expandedViewFolderIds + "__system_src_folder__"
                    } else {
                        state.expandedViewFolderIds
                    }
                    state = state.copy(
                        srcDirectoryLabel = result.sourceDirLabel,
                        srcEntries = result.entries,
                        expandedViewFolderIds = nextExpandedViewFolders
                    )
                    BackgroundTaskManager.completeTask("gp_refresh_src_tree", "已加载 ${result.entries.size} 项源码节点")
                }
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask("gp_refresh_src_tree", "已取消")
                throw e
            } catch (e: Exception) {
                BackgroundTaskManager.failTask("gp_refresh_src_tree", e.message ?: "刷新源码树失败")
                throw e
            }
        }
    }

    /**
     * 切换 `src` 源码目录中指定子文件夹的展开/折叠状态。
     */
    fun toggleSrcFolderExpanded(relativePath: String) {
        val next = state.expandedSrcFolderPaths.toMutableSet()
        if (!next.add(relativePath)) {
            next.remove(relativePath)
        }
        state = state.copy(expandedSrcFolderPaths = next)
    }

    /**
     * 展开 `src` 源码目录中的所有子文件夹。
     */
    fun expandAllSrcFolders() {
        val allFolderPaths = state.srcEntries
            .filter { it.isDirectory }
            .map { it.relativePath }
            .toSet()
        state = state.copy(expandedSrcFolderPaths = allFolderPaths)
    }

    /**
     * 折叠 `src` 源码目录中的所有子文件夹。
     */
    fun collapseAllSrcFolders() {
        state = state.copy(expandedSrcFolderPaths = emptySet())
    }

    /**
     * 在本地文件资源管理器中打开导出的 `src` 源码目录（优先 `game/src` 或 `src`，否则打开工程根目录）。
     */
    fun revealExportSrcInExplorer() {
        val gamePath = state.project?.gameProjectPath?.trim().orEmpty()
        if (gamePath.isEmpty() || !scaffoldBridge.isGameProjectActivated(gamePath)) {
            Toast.show("尚未配置导出目录", ToastType.INFO)
            return
        }
        val gameSrcDir = TemplateFile("game/src", customRootPath = gamePath)
        val srcDir = TemplateFile("src", customRootPath = gamePath)
        scope.launch {
            val targetPath = when {
                gameSrcDir.exists() -> gameSrcDir.getAbsolutePath()
                srcDir.exists() -> srcDir.getAbsolutePath()
                else -> gamePath
            }
            getPlatform().openInFileExplorer(targetPath)
        }
    }

    /**
     * 选中 `src` 源码文件并在预览面板中展示其代码内容。
     */
    fun selectSrcFile(relativePath: String) {
        val gamePath = state.project?.gameProjectPath?.trim().orEmpty()
        if (gamePath.isBlank()) return
        scope.launch {
            val content = scaffoldBridge.readExportSrcFile(gamePath, relativePath)
            if (content == null) {
                Toast.show("无法读取源码文件: $relativePath", ToastType.ERROR)
                return@launch
            }
            state = state.copy(
                selectedSrcFilePath = relativePath,
                selectedSrcFileContent = content,
                selectedAssetHash = null
            )
            viewport.ensureLeftPreviewVisible()
        }
    }

    /**
     * 清除当前选中的 `src` 源码文件预览状态。
     */
    fun clearSrcFileSelection() {
        if (state.selectedSrcFilePath != null || state.selectedSrcFileContent != null) {
            state = state.copy(
                selectedSrcFilePath = null,
                selectedSrcFileContent = null
            )
        }
    }

    /**
     * 清除当前项目绑定的游戏代码工程路径并持久化保存。
     */
    fun clearGameProjectPath(repo: TemplateRepository) {
        val proj = state.project ?: return
        AppLogger.d("GameExport", "[解绑工程] 清除游戏工程路径: projectId=${proj.projectId}, oldPath=${proj.gameProjectPath}")
        val updatedProj = proj.copy(gameProjectPath = null)
        state = state.copy(
            project = updatedProj,
            isGameActivationDialogVisible = false,
            srcDirectoryLabel = null,
            srcEntries = emptyList(),
            expandedSrcFolderPaths = emptySet(),
            selectedSrcFilePath = null,
            selectedSrcFileContent = null
        )
        saveProject(repo)
        Toast.show("已清除项目关联的代码路径", ToastType.INFO)
    }

    private fun openPreviewAndRecordLog(
        taskId: String,
        previewUrl: String,
        successToast: String,
        successDetail: String
    ) {
        BackgroundTaskManager.appendLog(taskId, "预览地址: $previewUrl", updateDetail = false)
        val openExternal: () -> Unit = {
            if (!getPlatform().openInBrowser(previewUrl)) {
                Toast.show(
                    "未能自动唤起浏览器，请复制地址打开：$previewUrl",
                    ToastType.WARNING,
                    durationMillis = 6000L
                )
            }
        }

        scope.launch {
            val configManager = ConfigManager()
            val browserModeRaw = configManager.loadKey(AppSettingsViewModel.KEY_PREVIEW_BROWSER_MODE)
            val browserMode = PreviewBrowserMode.entries.firstOrNull { it.name == browserModeRaw }
                ?: PreviewBrowserMode.EMBEDDED
            val presentation = EmbeddedPreviewPresentation.WINDOW

            if (browserMode == PreviewBrowserMode.EMBEDDED) {
                if (embeddedPreviewBridge.isKernelReady()) {
                    val projName = state.project?.projectId?.ifBlank { "UIForge" } ?: "UIForge"
                    state = state.copy(
                        embeddedPreviewUrl = previewUrl,
                        embeddedPreviewReloadSeq = state.embeddedPreviewReloadSeq + 1,
                        embeddedPreviewPresentation = presentation,
                        embeddedPreviewTitle = "$projName - 内置预览",
                        isEmbeddedPreviewTabActive = false,
                    )
                    BackgroundTaskManager.appendLog(taskId, "已在内置浏览器中打开 (${presentation.name})", updateDetail = false)
                    Toast.show(
                        message = "$successToast（内置浏览器）",
                        type = ToastType.SUCCESS,
                        durationMillis = 4000L,
                        actionLabel = "外部打开",
                        onAction = openExternal
                    )
                    BackgroundTaskManager.completeTask(taskId, "$successDetail（内置浏览器） $previewUrl")
                    return@launch
                }

                // 内置内核尚未就绪：后台触发下载 + 本次立即用外部浏览器兜底打开
                val started = embeddedPreviewBridge.startKernelDownloadInBackground()
                BackgroundTaskManager.appendLog(
                    taskId,
                    if (started) "内置浏览器内核未就绪，已启动后台下载；本次使用外部浏览器打开"
                    else "内置浏览器内核正在下载中；本次使用外部浏览器打开",
                    updateDetail = false
                )
                val fallbackOpened = getPlatform().openInBrowser(previewUrl)
                val notice = if (started) {
                    "内置浏览器内核未就绪，已开始后台下载，本次暂用外部浏览器打开"
                } else {
                    "内置浏览器内核正在下载中，本次暂用外部浏览器打开"
                }
                Toast.show(
                    message = notice,
                    type = ToastType.INFO,
                    durationMillis = 6000L,
                    actionLabel = if (fallbackOpened) "再次打开" else "重试打开",
                    onAction = openExternal
                )
                BackgroundTaskManager.completeTask(
                    taskId,
                    if (fallbackOpened) "$successDetail（内核下载中，已用外部浏览器） $previewUrl"
                    else "预览已就绪（内核下载中，外部浏览器未自动唤起） $previewUrl"
                )
                return@launch
            }

            val opened = getPlatform().openInBrowser(previewUrl)
            if (opened) {
                Toast.show(
                    message = "$successToast：$previewUrl",
                    type = ToastType.SUCCESS,
                    durationMillis = 5000L,
                    actionLabel = "打开预览",
                    onAction = openExternal
                )
                BackgroundTaskManager.completeTask(taskId, "$successDetail $previewUrl")
            } else {
                BackgroundTaskManager.appendLog(
                    taskId,
                    "⚠️ 未能自动唤起系统默认浏览器，请点击上方预览地址手动打开",
                    updateDetail = false
                )
                Toast.show(
                    message = "预览服务已就绪，未能自动唤起浏览器：$previewUrl",
                    type = ToastType.WARNING,
                    durationMillis = 6000L,
                    actionLabel = "重试打开",
                    onAction = openExternal
                )
                BackgroundTaskManager.completeTask(
                    taskId,
                    "预览已就绪（浏览器未自动唤起） $previewUrl"
                )
            }
        }
    }

    private fun publishExportNotice(message: String, type: ToastType) {
        NotificationManager.publish(
            message = message,
            type = type,
            sourceLocation = "导出资源"
        )
    }

    private fun parseLayoutWarningsFromLog(line: String): Int? {
        val match = LAYOUT_WARNING_SUMMARY_REGEX.find(line) ?: return null
        return match.groupValues.getOrNull(1)?.toIntOrNull()
    }

    /**
     * 根据导出配置动态解析本次导出目标页面：
     * - 当 [exportConfig.followActivePage] 为 true（无固定主界面模式）：优先导出当前激活页面，其次退回首个可用页面；
     * - 否则：优先精确匹配 [exportConfig.mainPageId]；其次退回当前激活页面；最后退回首个可用页面。
     * 严禁出现任何硬编码主界面名称字符串匹配。
     */
    private fun resolveExportTargetPage(
        allPages: List<UIStudioPage>,
        exportConfig: UIExportConfig,
        currentViewId: String?
    ): UIStudioPage? {
        if (exportConfig.followActivePage) {
            return allPages.find { it.id == currentViewId } ?: allPages.firstOrNull()
        }
        val mainPage = if (exportConfig.mainPageId.isNotBlank()) {
            allPages.find { it.id == exportConfig.mainPageId }
        } else {
            null
        }
        return mainPage
            ?: allPages.find { it.id == currentViewId }
            ?: allPages.firstOrNull()
    }

    /**
     * 当处于固定主界面模式且 [exportConfig.mainPageId] 为空或指向的页面已不存在时，
     * 自动将实际导出的目标页面同步回内存与磁盘中的 template.json，保障配置始终自愈有效。
     * 当处于 followActivePage = true 模式时，绝不回写 mainPageId，保持纯动态。
     */
    private suspend fun syncMainPageCacheIfNeeded(
        repo: TemplateRepository,
        project: ProjectState,
        exportConfig: UIExportConfig,
        exportedPage: UIStudioPage
    ) {
        if (exportConfig.followActivePage) return
        val currentMainId = exportConfig.mainPageId
        if (currentMainId.isBlank() || currentMainId != exportedPage.id) {
            val pageNotExists = currentMainId.isBlank() || project.studioPages.none { it.id == currentMainId }
            if (pageNotExists) {
                val updatedExportConfig = exportConfig.copy(mainPageId = exportedPage.id)
                val currentProj = state.project ?: project
                val updatedProj = currentProj.copy(exportConfig = updatedExportConfig)
                state = state.copy(project = updatedProj)
                try {
                    repo.saveTemplate(updatedProj.projectId, updatedProj, unloadedPageIds = state.unloadedPageIds)
                } catch (e: Exception) {
                    AppLogger.e("GameExportDelegate", "syncMainPageCacheIfNeeded 同步回写 mainPageId 失败", e)
                }
            }
        }
    }

    companion object {
        private val LAYOUT_WARNING_SUMMARY_REGEX = Regex("布局校验完成：\\d+\\s*个错误，(\\d+)\\s*个警告")
    }
}
