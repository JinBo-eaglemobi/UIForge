package com.uiforge


import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.uiforge.ui.component.BackgroundTaskCapsule
import com.uiforge.ui.component.dialog.BackgroundTasksDialog
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.screen_external_sandbox
import uiforge.composeapp.generated.resources.screen_game_project_manager
import uiforge.composeapp.generated.resources.screen_game_project_workspace
import uiforge.composeapp.generated.resources.screen_home
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.manager.CloudAssetManager
import com.uiforge.manager.ConfigManager
import com.uiforge.manager.EnvironmentCacheManager
import com.uiforge.manager.GameProjectManager
import com.uiforge.model.app.AppScreen
import com.uiforge.model.app.SettingCategory
import com.uiforge.model.app.ShortcutAction
import com.uiforge.model.app.UpdateStatus
import com.uiforge.model.gameproject.GameProjectInfo
import com.uiforge.service.AIGenerationService
import com.uiforge.service.game.createPreviewServerBridge
import com.uiforge.service.sandbox.ExternalSandboxManager
import com.uiforge.ui.component.*
import com.uiforge.ui.component.PreviewServerStatusCapsule
import com.uiforge.ui.component.chat.drop.onFileDrop
import com.uiforge.ui.component.topbar.homeTopBarItems
import com.uiforge.ui.dialog.system.*
import com.uiforge.ui.dialog.system.settings.*
import com.uiforge.ui.dialog.asset.*
import com.uiforge.ui.feature.HomeScreen
import com.uiforge.ui.feature.gameproject.GameProjectCreateScreen
import com.uiforge.ui.feature.gameproject.GameProjectWorkspaceScreen
import com.uiforge.ui.sandbox.ExternalSandboxScreen
import com.uiforge.ui.sandbox.component.LocalSandboxDropRouter
import com.uiforge.ui.sandbox.component.SandboxDropOverlay
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.AppSpacing
import com.uiforge.ui.theme.AppTheme
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.success
import com.uiforge.ui.theme.successContainer
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.ShortcutUtils
import com.uiforge.utils.Toast
import com.uiforge.service.mcp.McpController
import com.uiforge.service.mcp.McpTrafficInspector
import com.uiforge.ui.dialog.mcp.McpTrafficInspectorDialog
import com.uiforge.ui.component.dialog.AppCrashDialog
import com.uiforge.utils.GlobalCrashState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.Terminal
import com.uiforge.viewmodel.AppEnvViewModel
import com.uiforge.viewmodel.AppSettingsViewModel
import com.uiforge.viewmodel.AppUpdateViewModel
import com.uiforge.viewmodel.AppViewModel
import com.uiforge.viewmodel.GameProjectViewModel
import com.uiforge.ui.uistudio.UIStudioScreen
import com.uiforge.service.PerformanceMonitor
import com.uiforge.service.PerformanceWindowController
import com.uiforge.service.PerformanceContextTracker
import com.uiforge.state.app.AppState
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.isActive
import kotlin.time.Duration.Companion.milliseconds

private val AppState.currentScreen: AppScreen get() = globalState.currentScreen

private var originalSystemLanguage: String? = null

@Composable
fun App(typography: Typography? = null) {
    if (originalSystemLanguage == null) {
        originalSystemLanguage = Locale.current.language
    }

    var languageKey by remember { mutableStateOf(0) }
    val storage = remember { LocalFileStorage() }
    val templateRepo = remember { TemplateRepository(storage) }
    val focusRequester = remember { FocusRequester() }
    val tooltipState = remember { GlobalTooltipState() }
    val focusCoordinator = remember { AppFocusCoordinator() }

    CompositionLocalProvider(
        LocalAppSpacing provides AppSpacing(),
        LocalGlobalTooltip provides tooltipState,
        LocalAppFocusCoordinator provides focusCoordinator
    ) {
        key(languageKey) {
            val configManager = remember { ConfigManager() }
            // 全局基础 ViewModel
            val appViewModel: AppViewModel = viewModel {
                val cloudAssetManager = CloudAssetManager(configManager)
                AppViewModel(
                    templateRepo = templateRepo,
                    cloudAssetManager = cloudAssetManager,
                    aiService = AIGenerationService(storage, cloudAssetManager, configManager)
                )
            }
            val settingsViewModel: AppSettingsViewModel = viewModel {
                AppSettingsViewModel(
                    templateRepo = templateRepo,
                    configManager = configManager
                )
            }
            val updateViewModel: AppUpdateViewModel = viewModel { AppUpdateViewModel(templateRepo = templateRepo) }
            val envViewModel: AppEnvViewModel = viewModel { AppEnvViewModel(storage = storage) }
            // 游戏项目大厅轻量管理器与按需懒初始化的 ViewModel（不在启动时实例化，打开或新建项目时再创建）
            val gameProjectManager = remember { GameProjectManager(storage, configManager) }
            var homeGameProjects by remember { mutableStateOf<List<GameProjectInfo>>(emptyList()) }
            var gameProjectViewModel by remember { mutableStateOf<GameProjectViewModel?>(null) }
            val appScope = rememberCoroutineScope()
            fun ensureGameProjectViewModel(): GameProjectViewModel {
                return gameProjectViewModel ?: GameProjectViewModel(
                    storage = storage,
                    configManager = configManager
                ).also { gameProjectViewModel = it }
            }

            // 集中环境检测与缓存管线：启动先校验设备码并读取本地缓存（0 外部 CLI）；进入主界面后错峰异步验证
            LaunchedEffect(Unit) {
                EnvironmentCacheManager.loadBoundCache(storage)
                delay(1500)
                EnvironmentCacheManager.verifyAllInBackground(storage)
            }

            // 外部文件只读隔离沙盒管理器（与工程主状态完全解耦）
            val sandboxManager = remember { ExternalSandboxManager() }
            val sandboxState by sandboxManager.state.collectAsState()

            val appState by appViewModel.state.collectAsState()
            val updateStatus by updateViewModel.status.collectAsState()
            val envStatus by envViewModel.status.collectAsState()

            val globalState = appState.globalState

            var showCloudAssetDialog by remember { mutableStateOf(false) }
            var showSettingsDialog by remember { mutableStateOf(false) }
            var showMcpDialog by remember { mutableStateOf(false) }
            var showMcpTrafficDialog by remember { mutableStateOf(false) }
            var showBackgroundTasksDialog by remember { mutableStateOf(false) }
            var showHelpDialog by remember { mutableStateOf(false) }
            var settingsInitialCategory by remember { mutableStateOf(SettingCategory.GENERAL) }
            var settingsInitialExtensionCategoryId by remember { mutableStateOf<String?>(null) }
            val showLogViewer by AppLogger.showLogViewer.collectAsState()
            val showPerfWindow by PerformanceWindowController.showPerformanceWindow.collectAsState()
            val useStandaloneWindow by PerformanceWindowController.useStandaloneWindow.collectAsState()
            val isPerfMonitorEnabled by PerformanceMonitor.monitorEnabled.collectAsState()
            val isDesktopFpsWindowHosted by PerformanceWindowController.isDesktopFpsWindowHosted.collectAsState()
            val isDesktopPerfWindowHosted by PerformanceWindowController.isDesktopPerfWindowHosted.collectAsState()

            LaunchedEffect(globalState.showFpsHud, globalState.themeMode) {
                PerformanceWindowController.setFpsHudVisible(globalState.showFpsHud)
                PerformanceWindowController.setHudThemeMode(globalState.themeMode)
            }

            LaunchedEffect(globalState.frameDropMonitorEnabled) {
                PerformanceMonitor.setMonitorEnabled(globalState.frameDropMonitorEnabled)
            }

            LaunchedEffect(appState.currentScreen) {
                PerformanceContextTracker.updateScreen(appState.currentScreen.name)
                PerformanceContextTracker.recordAction("SwitchScreen -> ${appState.currentScreen.name}")
            }

            LaunchedEffect(showSettingsDialog, showLogViewer) {
                val activeDialogs = mutableListOf<String>()
                if (showSettingsDialog) activeDialogs.add("SettingsDialog")
                if (showLogViewer) activeDialogs.add("LogViewerDialog")
                PerformanceContextTracker.updateActiveDialogs(activeDialogs)
            }

            LaunchedEffect(appViewModel) {
                appViewModel.openSettingsEvent.collect { category ->
                    settingsInitialCategory = category
                    settingsInitialExtensionCategoryId = null
                    showSettingsDialog = true
                }
            }

            LaunchedEffect(appViewModel) {
                appViewModel.openExtensionSettingsEvent.collect { id ->
                    settingsInitialExtensionCategoryId = id
                    showSettingsDialog = true
                }
            }

            // 启动时自动安装全局 AWT/EDT 安全拦截器，阻止 OS 弹出阻塞式模态框并接入应用自建取证弹窗
            LaunchedEffect(Unit) {
                installAwtEventDispatchProtection()
            }

            // 同步当前屏幕到 MCP UI 路线图注册中心
            LaunchedEffect(globalState.currentScreen, appState.projectName) {
                val screenType = when (globalState.currentScreen) {
                    AppScreen.HOME -> com.uiforge.service.mcp.ScreenType.TEMPLATE_LIST
                    AppScreen.UI_STUDIO -> com.uiforge.service.mcp.ScreenType.UI_STUDIO
                    else -> com.uiforge.service.mcp.ScreenType.TEMPLATE_LIST
                }
                com.uiforge.service.mcp.UiRoadmapRegistry.updateCurrentScreen(screenType, appState.projectName)
            }

            // 注册全局 UI 节点动作执行器 (用于 MCP 真实点击与输入流转)
            DisposableEffect(Unit) {
                com.uiforge.service.mcp.UiRoadmapRegistry.setActionHandler(object : com.uiforge.service.mcp.UiNodeActionHandler {
                    override suspend fun clickNode(nodeId: String): Boolean {
                        return when (nodeId) {
                            "btn_open_mcp_console" -> {
                                showMcpTrafficDialog = true
                                true
                            }
                            "btn_close_mcp_console" -> {
                                showMcpTrafficDialog = false
                                true
                            }
                            else -> false
                        }
                    }

                    override suspend fun setInputText(nodeId: String, text: String): Boolean {
                        // 预留全局输入槽位扩展
                        return false
                    }
                })
                onDispose {
                    com.uiforge.service.mcp.UiRoadmapRegistry.setActionHandler(null)
                }
            }

            // 加载持久化 MCP 前台视觉跟随开关
            LaunchedEffect(Unit) {
                val savedFollow = configManager.loadKey("MCP_UI_FOLLOW_ENABLED")
                if (savedFollow != null) {
                    com.uiforge.service.mcp.UiRoadmapRegistry.setUiFollowEnabled(savedFollow.toBoolean())
                }
            }

            LaunchedEffect(Unit) {
                delay(100.milliseconds)
                try {
                    focusRequester.requestFocus()
                } catch (e: Exception) {
                }
                appViewModel.syncInitialSettings(settingsViewModel.getConfigManager())
                val previewServerConfig = settingsViewModel.loadPreviewServerConfig()
                val previewServerBridge = createPreviewServerBridge()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    previewServerBridge.applyConfig(
                        allowLan = previewServerConfig.allowLan,
                        preferredHttpPort = previewServerConfig.httpPort,
                        preferredHttpsPort = previewServerConfig.httpsPort,
                        restartIfRunning = false
                    )
                    if (previewServerConfig.autoStart) {
                        previewServerBridge.startServers(
                            allowLan = previewServerConfig.allowLan,
                            preferredHttpPort = previewServerConfig.httpPort,
                            preferredHttpsPort = previewServerConfig.httpsPort
                        )
                    }
                }
                // 启动系统与进程性能监控 (1.5秒实时轮询)
                com.uiforge.service.SystemPerformanceMonitor.start()
            }

            // 按用户配置的运行间隔周期自动检查更新（0 表示永不自动检查）
            LaunchedEffect(globalState.updateCheckIntervalMinutes, isDevMode) {
                if (isDevMode) {
                    com.uiforge.utils.AppLogger.i("App", "🛠️ 当前处于开发调试环境 (isDevMode=true)，启动已自动跳过版本更新检测。")
                    return@LaunchedEffect
                }
                val intervalMinutes = globalState.updateCheckIntervalMinutes.coerceIn(0, 1440)
                if (intervalMinutes <= 0) {
                    com.uiforge.utils.AppLogger.i("App", "自动检查更新已关闭 (interval=0)")
                    return@LaunchedEffect
                }
                updateViewModel.checkForUpdates(isManual = false)
                val intervalMs = intervalMinutes * 60_000L
                while (isActive) {
                    delay(intervalMs)
                    updateViewModel.checkForUpdates(isManual = false)
                }
            }

            // 仅在开启 FPS HUD 或掉帧监控时才驱动高频帧时钟回调，消除空闲开销
            val isFrameMonitoringActive = globalState.showFpsHud || globalState.frameDropMonitorEnabled
            LaunchedEffect(isFrameMonitoringActive) {
                if (!isFrameMonitoringActive) return@LaunchedEffect
                while (isActive) {
                    withFrameNanos { frameTimeNanos ->
                        PerformanceMonitor.onFrameRendered(frameTimeNanos)
                    }
                }
            }

            LaunchedEffect(globalState.languageCode) {
                val effectiveLang = if (globalState.languageCode == "auto") {
                    val sysLang = originalSystemLanguage ?: Locale.current.language
                    if (sysLang.lowercase().startsWith("zh")) "zh" else "en"
                } else globalState.languageCode
                setAppLanguage(effectiveLang)
            }

            LaunchedEffect(updateStatus) {
                when (updateStatus) {
                    is UpdateStatus.Available -> {
                        val info = (updateStatus as UpdateStatus.Available).info
                        Toast.show(
                            message = "发现新版本 v${info.version}！",
                            type = ToastType.INFO,
                            durationMillis = 10000L, // 显示 10 秒
                            actionLabel = "立即更新"
                        ) {
                            updateViewModel.performUpdate(info)
                        }
                    }

                    is UpdateStatus.Downloading -> {
                        val progress = (updateStatus as UpdateStatus.Downloading).progress
                        if (progress == 0f) {
                            Toast.show(
                                message = "开始后台下载更新...",
                                type = ToastType.SUCCESS
                            )
                        }
                    }

                    is UpdateStatus.ReadyToInstall -> {
                        Toast.show(
                            message = "下载完成，准备重启安装！",
                            type = ToastType.SUCCESS,
                            durationMillis = 5000L
                        )
                    }

                    is UpdateStatus.Error -> {
                        val errorMsg = (updateStatus as UpdateStatus.Error).message
                        Toast.show(
                            message = "更新失败: $errorMsg",
                            type = ToastType.ERROR,
                            durationMillis = 8000L
                        )
                    }

                    else -> {}
                }
            }

            AppTheme(
                themeMode = globalState.themeMode,
                layoutMode = globalState.layoutMode,
                customTypography = typography
            ) {
                val coroutineScope = rememberCoroutineScope()
                val toastData by Toast.toastData.collectAsState()
                @OptIn(ExperimentalComposeUiApi::class)
                val textInputInterceptor = remember(focusCoordinator) {
                    PlatformTextInputInterceptor { request, nextHandler ->
                        // 实时跟踪全局任意 TextField 输入会话，防止输入空格时误触发画布抓手
                        focusCoordinator.beginTextInputSession()
                        AppLogger.d(
                            "AppFocus",
                            "文本输入会话开始: isTextInputActive=${focusCoordinator.isTextInputActive}, owner=${focusCoordinator.activeNonTextFocusOwner}"
                        )
                        try {
                            nextHandler.startInputMethod(request)
                        } finally {
                            focusCoordinator.endTextInputSession()
                            AppLogger.d(
                                "AppFocus",
                                "文本输入会话结束: isTextInputActive=${focusCoordinator.isTextInputActive}"
                            )
                        }
                    }
                }

                @OptIn(ExperimentalComposeUiApi::class)
                CompositionLocalProvider(
                    LocalSandboxDropRouter provides { paths ->
                        sandboxManager.openDroppedFiles(
                            paths = paths,
                            currentScreen = globalState.currentScreen,
                            onNavigateToSandbox = { appViewModel.navigateTo(AppScreen.EXTERNAL_SANDBOX) }
                        )
                    }
                ) {
                    InterceptPlatformTextInput(interceptor = textInputInterceptor) {
                        Box(
                        modifier = Modifier.fillMaxSize()
                            .focusRequester(focusRequester)
                            .focusable()
                            .onFileDrop(
                                onDragStateChanged = { hovering -> sandboxManager.setDragHovering(hovering) },
                                onFilesDropped = { paths ->
                                    sandboxManager.openDroppedFiles(
                                        paths = paths,
                                        currentScreen = globalState.currentScreen,
                                        onNavigateToSandbox = { appViewModel.navigateTo(AppScreen.EXTERNAL_SANDBOX) }
                                    )
                                }
                            )
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        if (event.type == PointerEventType.Press) {
                                            // 仅当当前无已登记的非文本工作区（如画布/视图树/素材库）持焦时才由根容器收回焦点，
                                            // 避免在画布按压/触控板双击拖动时先抢走焦点再归还导致空格按住状态被误清空
                                            if (focusCoordinator.activeNonTextFocusOwner == null) {
                                                try {
                                                    focusRequester.requestFocus()
                                                } catch (e: Exception) {
                                                    // 忽略焦点请求异常
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            .onKeyEvent { event ->
                                // 过滤 Unknown 噪音按键，避免无意义的日志刷屏
                                if (event.type != KeyEventType.Unknown && event.key != Key.Unknown && event.key != Key.Spacebar) {
                                    AppLogger.d("App", "⌨️ 捕获到按键: ${event.key}, type: ${event.type}")
                                }
                                // 当无活跃文本框输入时，由根容器兜底安全转发画布抓手快捷键（Spacebar、无修饰键 H/V/Escape）
                                val isUnmodifiedPanShortcut = (event.key == Key.H || event.key == Key.V || event.key == Key.Escape) &&
                                    !event.isCtrlPressed && !event.isMetaPressed && !event.isAltPressed && !event.isShiftPressed
                                if (!focusCoordinator.isTextInputActive && (event.key == Key.Spacebar || isUnmodifiedPanShortcut)) {
                                    if (focusCoordinator.spacebarHandler?.invoke(event) == true) {
                                        return@onKeyEvent true
                                    }
                                }
                                // 当非文本输入且抓手模式与子面板均未消费无修饰键 Escape 时，触发当前工作区的 Esc 取消选择兜底回调
                                if (!focusCoordinator.isTextInputActive &&
                                    event.key == Key.Escape &&
                                    !event.isCtrlPressed && !event.isMetaPressed && !event.isAltPressed && !event.isShiftPressed &&
                                    focusCoordinator.escapeFallbackHandler?.invoke(event) == true
                                ) {
                                    return@onKeyEvent true
                                }
                                // 沙盒隔离页面下屏蔽全局工程快捷键，彻底杜绝误触发保存/撤销/编译等主工程状态变更
                                if (globalState.currentScreen != AppScreen.EXTERNAL_SANDBOX) {
                                    // 全局快捷键处理（覆盖未在自定义映射中的默认枚举项）
                                    ShortcutAction.entries.forEach { action ->
                                        if (focusCoordinator.isTextInputActive && !action.allowInTextInput) {
                                            return@forEach
                                        }
                                        val shortcut = globalState.shortcuts[action] ?: action.defaultKey
                                        val fallbackKeys = if (ShortcutUtils.normalizeShortcut(shortcut) == ShortcutUtils.normalizeShortcut(action.defaultKey)) {
                                            action.fallbackKeys
                                        } else {
                                            emptyList()
                                        }
                                        if (ShortcutUtils.isMatchAction(event, shortcut, fallbackKeys)) {
                                            appViewModel.dispatchShortcutEvent(action)
                                            return@onKeyEvent true
                                        }
                                    }
                                }
                                false
                            }
                    ) {
                    if (showMcpDialog) {
                        com.uiforge.ui.dialog.mcp.McpServerDialog(
                            onDismissRequest = { showMcpDialog = false },
                            configManager = configManager
                        )
                    }

                    if (showMcpTrafficDialog) {
                        McpTrafficInspectorDialog(
                            onDismissRequest = { showMcpTrafficDialog = false }
                        )
                    }

                    if (showBackgroundTasksDialog) {
                        BackgroundTasksDialog(
                            onDismissRequest = { showBackgroundTasksDialog = false }
                        )
                    }

                    if (showCloudAssetDialog) {
                        CloudAssetDialog(
                            cloudAssetManager = appViewModel.cloudAssetManager,
                            onDismiss = { showCloudAssetDialog = false }
                        )
                    }

                    if (showHelpDialog) {
                        HelpDialog(onDismiss = { showHelpDialog = false })
                    }

                    if (showSettingsDialog) {
                        AppSettingsDialog(
                            globalState = globalState,
                            appViewModel = appViewModel,
                            settingsViewModel = settingsViewModel,
                            envViewModel = envViewModel,
                            updateViewModel = updateViewModel,
                            initialCategory = settingsInitialCategory,
                            initialExtensionCategoryId = settingsInitialExtensionCategoryId,
                            onDismiss = { showSettingsDialog = false },
                            onLanguageChanged = {
                                languageKey++
                            }
                        )
                    }

                    if (globalState.showOnboardingWizard) {
                        com.uiforge.ui.dialog.onboarding.OnboardingWizardDialog(
                            globalState = globalState,
                            appViewModel = appViewModel,
                            settingsViewModel = settingsViewModel,
                            envViewModel = envViewModel,
                            envStatus = envStatus,
                            onLanguageChanged = { languageKey++ },
                            onDismiss = { appViewModel.completeOnboarding() },
                            onFinishToCreateProject = {
                                appViewModel.completeOnboarding()
                                appViewModel.navigateTo(AppScreen.GAME_PROJECT_MANAGER)
                            },
                            onFinishToLobby = {
                                appViewModel.completeOnboarding()
                                appViewModel.navigateTo(AppScreen.HOME)
                            }
                        )
                    }


                    val statusMessage by AppLogger.statusMessage.collectAsState()

                    if (showLogViewer) {
                        LogViewerDialog(
                            onDismiss = { AppLogger.toggleLogViewer(false) }
                        )
                    }

                    if (showPerfWindow && isPerfMonitorEnabled && !useStandaloneWindow) {
                        PerformanceMonitorDialog(
                            onDismiss = { PerformanceWindowController.closePerformanceWindow() }
                        )
                    }

                    // 全局应用内未捕获异常崩溃取证弹窗 (In-App Crash Dialog)
                    val currentCrashPayload by GlobalCrashState.currentCrash.collectAsState()
                    currentCrashPayload?.let { crashPayload ->
                        AppCrashDialog(
                            payload = crashPayload,
                            onExit = {
                                // 遵循系统原有处理契约安全退出进程
                                exitApplicationProcess(1)
                            },
                            onDismiss = {
                                GlobalCrashState.dismiss()
                            }
                        )
                    }

                    Scaffold(

                        modifier = Modifier.fillMaxSize(),
                        topBar = {
                            if (globalState.currentScreen != AppScreen.UI_STUDIO) {
                                val modeNameRes = when (globalState.currentScreen) {
                                    AppScreen.GAME_PROJECT_MANAGER -> Res.string.screen_game_project_manager
                                    AppScreen.GAME_PROJECT_WORKSPACE -> Res.string.screen_game_project_workspace
                                    AppScreen.EXTERNAL_SANDBOX -> Res.string.screen_external_sandbox
                                    else -> Res.string.screen_home
                                }
                                val leadingItems = when (globalState.currentScreen) {
                                    AppScreen.HOME -> homeTopBarItems(
                                        viewModel = appViewModel,
                                        onCloudAssetManagerClicked = { showCloudAssetDialog = true }
                                    )
                                    else -> emptyList()
                                }
                                AppTopBar(
                                    modeBadge = stringResource(modeNameRes),
                                    showBackButton = globalState.currentScreen != AppScreen.HOME,
                                    onNavigateBack = {
                                        if (globalState.currentScreen == AppScreen.EXTERNAL_SANDBOX) {
                                            sandboxManager.closeAllAndClear { target ->
                                                appViewModel.navigateTo(target)
                                            }
                                        } else {
                                            appViewModel.navigateTo(AppScreen.HOME)
                                        }
                                    },
                                    leadingRightItems = leadingItems,
                                    onSettingsClicked = {
                                        settingsInitialCategory = SettingCategory.GENERAL
                                        settingsInitialExtensionCategoryId = null
                                        showSettingsDialog = true
                                    },
                                    onMcpClicked = { showMcpDialog = true },
                                    onHelpClicked = { showHelpDialog = true }
                                )
                            }
                        },
                        bottomBar = {
                            val isMcpRunning by McpController.isRunning.collectAsState()
                            val mcpNodes by McpTrafficInspector.nodes.collectAsState()
                            val bottomBorderColor = MaterialTheme.colorScheme.outlineVariant

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(30.dp)
                                    .drawBehind {
                                        drawLine(
                                            color = bottomBorderColor,
                                            start = Offset(0f, 0f),
                                            end = Offset(size.width, 0f),
                                            strokeWidth = 1.dp.toPx()
                                        )
                                    },
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                tonalElevation = 6.dp
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    // 左侧：FPS 实时帧率微胶囊 + 状态消息
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f, fill = false)
                                    ) {
                                        FpsHudOverlay(
                                            visible = globalState.showFpsHud,
                                            onClick = { PerformanceWindowController.openPerformanceWindow() }
                                        )
                                        Text(
                                            text = statusMessage,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    // 右侧：后台任务进度胶囊 + 系统与进程资源监视胶囊 + MCP 监控胶囊 (仅开启时显示) + 全局系统日志按钮
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        // 0. IDEA 风格后台异步任务进度胶囊
                                        BackgroundTaskCapsule(
                                            onClick = { showBackgroundTasksDialog = !showBackgroundTasksDialog }
                                        )

                                        // 1. 系统与进程性能监控微胶囊 (常驻显示实时 RAM/CPU，Hover 展开 Bento 详情面板)
                                        SystemResourceCapsule()

                                        // 2. 本地 Web 预览服务运行态指示微胶囊 (仅启动时显现，Hover 查看全部可访问地址)
                                        PreviewServerStatusCapsule(
                                            onOpenServerSettings = {
                                                appViewModel.openSettings(SettingCategory.SERVER)
                                            }
                                        )

                                        // 3. 当 MCP 启动运行后动态显现
                                        if (isMcpRunning) {
                                            Surface(
                                                shape = AppShapes.small,
                                                color = MaterialTheme.colorScheme.successContainer,
                                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.success.copy(alpha = 0.35f)),
                                                modifier = Modifier
                                                    .clip(AppShapes.small)
                                                    .clickable { showMcpTrafficDialog = true }
                                                    .tip("点击查看 MCP 实时通信数据流与连接节点")
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(6.dp)
                                                            .background(MaterialTheme.colorScheme.success, shape = CircleShape)
                                                    )
                                                    Spacer(Modifier.width(6.dp))
                                                    Icon(
                                                        imageVector = Icons.Default.Terminal,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.success,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(
                                                        text = if (mcpNodes.isNotEmpty()) "MCP 通信监控 (${mcpNodes.size} 节点)" else "MCP 通信监控",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.success,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }

                                        IconButton(
                                            onClick = {
                                                PerformanceContextTracker.recordAction("OpenLogViewer")
                                                AppLogger.toggleLogViewer(true)
                                            },
                                            modifier = Modifier.size(24.dp).tip("查看系统运行日志")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Info,
                                                contentDescription = "查看日志",
                                                modifier = Modifier.size(15.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier.padding(innerPadding).fillMaxSize()
                        ) {
                            when (globalState.currentScreen) {
                                AppScreen.HOME -> {
                                    HomeScreen(
                                        appViewModel = appViewModel,
                                        templateRepo = templateRepo,
                                        gameProjects = homeGameProjects,
                                        onRefreshGameProjects = {
                                            appScope.launch {
                                                homeGameProjects = gameProjectManager.listProjects()
                                            }
                                        },
                                        onOpenGameProject = { info ->
                                            ensureGameProjectViewModel().openProject(info)
                                        },
                                        onDeleteGameProject = { id, deleteFiles ->
                                            appScope.launch {
                                                gameProjectManager.deleteProject(id, deleteFiles)
                                                homeGameProjects = gameProjectManager.listProjects()
                                                gameProjectViewModel?.refreshProjects()
                                            }
                                        }
                                    )
                                }

                                AppScreen.GAME_PROJECT_MANAGER -> {
                                    GameProjectCreateScreen(
                                        viewModel = ensureGameProjectViewModel(),
                                        appViewModel = appViewModel
                                    )
                                }

                                AppScreen.GAME_PROJECT_WORKSPACE -> {
                                    GameProjectWorkspaceScreen(viewModel = ensureGameProjectViewModel())
                                }

                                AppScreen.UI_STUDIO -> {
                                    UIStudioScreen(
                                        appViewModel = appViewModel,
                                        templateRepository = templateRepo,
                                        onMcpClicked = { showMcpDialog = true },
                                        onHelpClicked = { showHelpDialog = true },
                                        onSettingsClicked = {
                                            settingsInitialCategory = SettingCategory.GENERAL
                                            settingsInitialExtensionCategoryId = null
                                            showSettingsDialog = true
                                        }
                                    )
                                }

                                AppScreen.EXTERNAL_SANDBOX -> {
                                    ExternalSandboxScreen(
                                        state = sandboxState,
                                        sandboxManager = sandboxManager,
                                        onAllTabsClosed = { appViewModel.navigateTo(sandboxState.returnScreen) }
                                    )
                                }
                            }
                        }
                    }

                    // 全局拖放沙盒轻量悬浮指示层
                    SandboxDropOverlay(
                        visible = sandboxState.isDragHovering,
                        modifier = Modifier.fillMaxSize()
                    )

                    // AI 自动执行且开启视觉跟随模式时：主界面手势拦截阻断层（仅放行底部 30.dp 状态栏）
                    val isAiExecuting by com.uiforge.service.mcp.UiRoadmapRegistry.isAiExecuting.collectAsState()
                    val isUiFollowEnabled by com.uiforge.service.mcp.UiRoadmapRegistry.isUiFollowEnabled.collectAsState()
                    if (isAiExecuting && isUiFollowEnabled) {
                        var lastToastTime by remember { mutableStateOf(0L) }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = 30.dp)
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            event.changes.forEach { it.consume() }
                                            if (event.type == PointerEventType.Press) {
                                                val now = getCurrentTimeMillis()
                                                if (now - lastToastTime > 2000L) {
                                                    lastToastTime = now
                                                    Toast.show("AI 正在自动执行中，界面交互已锁定（底部状态栏可用）", ToastType.INFO)
                                                }
                                            }
                                        }
                                    }
                                }
                        )
                    }

                    // 在所有 UI 的最上层挂载全局 Toast 容器
                    AppToastContainer(
                        toastData = toastData,
                        onDismiss = { Toast.hide() },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )

                    // 挂载全局提示宿主 (Tooltip)
                    GlobalTooltipHost()

                    // 挂载 MCP 外部 AI 助手人机交互弹窗与通知宿主
                    com.uiforge.ui.dialog.system.McpInteractionHost()
                        }
                    }
                }
            }
        }
    }
}
