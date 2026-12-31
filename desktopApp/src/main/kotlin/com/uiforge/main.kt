package com.uiforge

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.application
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.extension.ProjectWindowActions
import com.uiforge.manager.ConfigManager
import com.uiforge.manager.GameProjectManager
import com.uiforge.model.app.AppWindowSessionMode
import com.uiforge.model.app.ProjectLaunchRequest
import com.uiforge.service.PerformanceWindowController
import com.uiforge.ui.DesktopExitConfirmDialog
import com.uiforge.ui.DesktopPerformanceWindow
import com.uiforge.window.DesktopProjectWindowManager
import com.uiforge.window.DesktopWindowHost
import com.uiforge.rendering.SkikoVmOptionsCodec
import com.uiforge.rendering.SkikoVmOptionsStore
import com.uiforge.utils.AppLogger
import com.uiforge.utils.GlobalAppEnv
import com.uiforge.utils.getPlatformLogDirectory
import org.jetbrains.skiko.hostOs
import java.io.File
import kotlin.math.abs

/**
 * 桌面端主程序入口函数
 * 
 * 职责包含：
 * 1. 注册全局未捕获崩溃异常拦截器；
 * 2. 检查并处理 JVM 自定义内存配置自举重启（Trampoline）；
 * 3. 读取用户持久化视口尺寸与坐标；
 * 4. 启动 Compose 桌面窗口并分发生命周期。
 *
 * @param args 命令行启动入参
 */
fun main(args: Array<String>) {
    // 0. 注册全局未捕获崩溃异常拦截器，确保任何 EDT/后台协程致命异常均被持久化写入本地日志
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
        com.uiforge.utils.AppLogger.e(
            "CrashHandler",
            "💥 捕获到未处理的致命崩溃 [Thread: ${thread.name}]: ${throwable.message}",
            throwable
        )
    }

    // 0.0 在任何 AWT/Compose/窗口初始化之前，从 .vmoptions 提取并挂载 Skiko 底层渲染引擎系统属性
    SkikoVmOptionsStore.applySystemPropertiesBeforeStartup()

    val platform = getPlatform()
    val startupDir = System.getProperty("user.dir") ?: runDir
    val realSavePath = GlobalAppEnv.currentRootPath.ifBlank { File(userHomePath, ".uiforge").absolutePath }
    val logDir = getPlatformLogDirectory()
    val entryPath = System.getProperty("jpackage.app-path")
        ?: System.getProperty("sun.java.command")?.take(160)
        ?: "unknown"
    val maxMemMB = Runtime.getRuntime().maxMemory() / (1024 * 1024)
    AppLogger.d(
        "Startup",
        "启动环境信息: 启动路径=$startupDir, 应用目录=$appDir, 真实保存路径=$realSavePath, 日志目录=$logDir, devMode=$isDevMode, entry=$entryPath, maxMemMB=${maxMemMB}MB"
    )

    // 0.1 Windows 平台管理员特权自检与自提权拦截 (Self-Elevation Gate)
    // 业务铁律：
    // 1. 若当前已具备管理员权限，直接放行；
    // 2. 若用户在设置中关闭了管理员权限（isRunAsAdminEnabled == false），以普通受限权限正常运行；
    // 3. 生产打包环境 (Native Exe) 下若未具备特权，启动即自提权；
    // 4. 开发调试环境保持当前进程常驻保活，遇到底层环境操作时自适应触发方案 2 的按需提权交互门禁
    val isNativeExe = System.getProperty("jpackage.app-path")?.endsWith(".exe", ignoreCase = true) == true
    if (hostOs.isWindows && isNativeExe && com.uiforge.utils.SystemElevationHelper.isRunAsAdminEnabled() && !com.uiforge.utils.SystemElevationHelper.isAdministrator()) {
        val elevated = com.uiforge.utils.SystemElevationHelper.tryElevateSelfOnWindows(args)
        if (elevated) {
            kotlin.system.exitProcess(0)
        }
    }

    // 1. 尝试实现内存自举拦截 (Trampoline)
    // 检查是否存在用户的 .vmoptions 文件，如果是生产打包环境，并且内存不符合预期，则注入环境变量重启
    val vmOptionsFile = File(userHomePath, ".uiforge/app.vmoptions")
    if (vmOptionsFile.exists()) {
        try {
            val lines = vmOptionsFile.readLines()
            val xmxLine = lines.firstOrNull { it.trim().startsWith("-Xmx") }?.trim()
            if (xmxLine != null) {
                // 简单估算目标内存 (GB为单位)
                val targetValueStr = xmxLine.removePrefix("-Xmx")
                val isG = targetValueStr.endsWith("G", ignoreCase = true)
                val isM = targetValueStr.endsWith("M", ignoreCase = true)
                val num = targetValueStr.dropLast(1).toLongOrNull() ?: 2L

                val targetBytes = when {
                    isG -> num * 1024 * 1024 * 1024
                    isM -> num * 1024 * 1024
                    else -> 2L * 1024 * 1024 * 1024
                }

                val currentMaxBytes = Runtime.getRuntime().maxMemory()

                // 允许 10% 的误差，因为底层分配可能略微不一致
                val diffRatio = abs(currentMaxBytes - targetBytes).toDouble() / targetBytes

                // 如果当前进程的最大内存与配置的目标内存差异较大 (> 10%)，且没有设置特殊的防循环标记
                if (diffRatio > 0.1 && System.getenv("UIFORGE_TRAMPOLINE") != "1") {
                    // 获取当前运行的执行文件路径（jpackage 打包的 .exe 或 .jar）
                    val appPath = System.getProperty("jpackage.app-path")
                        ?: System.getProperty("java.class.path")

                    if (appPath != null) {
                        val command = mutableListOf<String>()
                        if (appPath.endsWith(".exe", ignoreCase = true) || appPath.endsWith(".app", ignoreCase = true)) {
                            command.add(appPath)
                        } else {
                            // 开发环境或纯 jar 环境
                            val javaHome = System.getProperty("java.home")
                            val javaBin = File(javaHome, "bin/java" + (if (hostOs.isWindows) ".exe" else "")).absolutePath
                            command.add(javaBin)
                            command.add("-cp")
                            command.add(appPath)
                            command.add("com.uiforge.MainKt")
                        }

                        command.addAll(args)

                        val pb = ProcessBuilder(command)
                        val env = pb.environment()
                        // 使用 JDK_JAVA_OPTIONS 将自定义内存参数注入子进程
                        env["JDK_JAVA_OPTIONS"] = SkikoVmOptionsCodec.formatForJdkJavaOptions(lines)
                        // 设置防无限循环标记
                        env["UIFORGE_TRAMPOLINE"] = "1"

                        try {
                            pb.start()
                            com.uiforge.utils.CommandLogger.logLaunch("DesktopMain", command)
                        } catch (e: Exception) {
                            com.uiforge.utils.CommandLogger.logLaunch("DesktopMain", command, error = e)
                            throw e
                        }
                        kotlin.system.exitProcess(0)
                    }
                }
            }
        } catch (e: Exception) {
            AppLogger.w("DesktopMain", "解析 app.vmoptions 失败", e)
        }
    }

    val configManager = ConfigManager()

    // 状态记忆自启：如果上次启动了 MCP 且用户没有主动关闭，程序启动时自动就绪并拉起 MCP 服务
    val isMcpConfigEnabled = runBlocking { configManager.loadKey("MCP_ENABLED") } == "true"
    if (isMcpConfigEnabled) {
        val port = runBlocking { configManager.loadKey("MCP_PORT") }?.toIntOrNull() ?: 18330
        val host = runBlocking { configManager.loadKey("MCP_HOST") } ?: "127.0.0.1"
        com.uiforge.service.mcp.McpServerManager.start(host = host, port = port)
    }

    // 读取并校验上次关闭/打开的项目（若仍存在于磁盘，启动后直接进入对应工作窗口，否则回退项目管理窗口）
    val initialLastProject: ProjectLaunchRequest? = runBlocking {
        resolveLastOpenedProject(configManager)
    }

    // 注册桌面宿主多窗口能力：由桌面独立置顶窗体接管 FPS HUD 与性能监控面板
    PerformanceWindowController.setDesktopFpsWindowHosted(true)
    PerformanceWindowController.setDesktopPerfWindowHosted(true)

    application {
        val persistScope = rememberCoroutineScope()
        val windowManager = remember {
            DesktopProjectWindowManager(
                onLastProjectChanged = { request ->
                    persistScope.launch(Dispatchers.IO) {
                        persistLastOpenedProject(configManager, request)
                    }
                }
            ).apply {
                if (initialLastProject != null) {
                    AppLogger.d("Startup", "恢复上次项目工作窗口: key=${initialLastProject.projectKey}")
                    openProject(initialLastProject)
                }
            }
        }
        var showExitConfirmDialog by remember { mutableStateOf(false) }

        val exitCleanly: () -> Unit = {
            showExitConfirmDialog = false
            // 关闭前先安全停止 MCP 服务与内置 Web 预览服务
            com.uiforge.service.mcp.McpServerManager.stop()
            com.uiforge.service.game.LocalPreviewServer.stop()
            exitApplication()
        }

        // 1. 独立「项目管理窗口」（IDEA Welcome 风格，无历史项目或项目已删除时默认显示；进入项目后自动隐藏）
        if (windowManager.isProjectManagerVisible) {
            val pmActions = remember(windowManager) {
                ProjectWindowActions(
                    isMultiWindowMode = true,
                    windowId = "project_manager",
                    openProject = { request -> windowManager.openProject(request) },
                    openProjectManager = { windowManager.openProjectManager() },
                    closeCurrentWorkspace = {
                        if (windowManager.hasOpenWorkspaces()) {
                            windowManager.hideProjectManager()
                        } else {
                            showExitConfirmDialog = true
                        }
                    }
                )
            }
            DesktopWindowHost(
                title = "UI Forge v${ProjectConfig.VERSION} - 项目管理",
                keyPrefix = "PROJECT_MANAGER_WINDOW",
                defaultWidthRatio = 0.68f,
                defaultHeightRatio = 0.78f,
                configManager = configManager,
                focusSignal = windowManager.projectManagerFocusSignal,
                persistMaximizedState = false,
                onRequestClose = {
                    if (windowManager.hasOpenWorkspaces()) {
                        windowManager.hideProjectManager()
                    } else {
                        showExitConfirmDialog = true
                    }
                },
                projectWindowActions = pmActions
            ) { _, _ ->
                App(sessionMode = AppWindowSessionMode.ProjectManager)

                if (showExitConfirmDialog) {
                    com.uiforge.ui.theme.AppTheme(themeMode = com.uiforge.model.app.ThemeMode.DARK) {
                        DesktopExitConfirmDialog(
                            onConfirm = exitCleanly,
                            onDismiss = { showExitConfirmDialog = false }
                        )
                    }
                }
            }
        }

        // 2. 独立「工作窗口」（每个已打开项目一个独立窗口，主界面内不再有大厅）
        windowManager.workspaces.forEach { entry ->
            key(entry.windowId) {
                val wsActions = remember(entry.windowId, windowManager) {
                    ProjectWindowActions(
                        isMultiWindowMode = true,
                        windowId = entry.windowId,
                        openProject = { request -> windowManager.openProject(request) },
                        switchProject = { request -> windowManager.switchWorkspace(entry.windowId, request) },
                        openProjectManager = { windowManager.openProjectManager() },
                        closeCurrentWorkspace = { windowManager.closeWorkspace(entry.windowId) }
                    )
                }
                var saveWsMaximized by remember { mutableStateOf<() -> Unit>({}) }
                DesktopWindowHost(
                    title = "${entry.request.displayTitle} - UI Forge v${ProjectConfig.VERSION}",
                    keyPrefix = "WINDOW",
                    defaultWidthRatio = 0.90f,
                    defaultHeightRatio = 0.85f,
                    configManager = configManager,
                    focusSignal = entry.focusSignal,
                    persistMaximizedState = true,
                    onRequestClose = {
                        saveWsMaximized()
                        windowManager.closeWorkspace(entry.windowId)
                    },
                    projectWindowActions = wsActions
                ) { _, saveMax ->
                    saveWsMaximized = saveMax
                    App(sessionMode = AppWindowSessionMode.Workspace(entry.request))
                }
            }
        }

        // 3. 独立桌面级窗体：性能与掉帧监控独立窗口（可拖至副屏，可独立缩放与最大化）
        DesktopPerformanceWindow()
    }
}

private const val KEY_LAST_OPENED_PROJECT_TYPE = "LAST_OPENED_PROJECT_TYPE"
private const val KEY_LAST_OPENED_PROJECT_KEY = "LAST_OPENED_PROJECT_KEY"
private const val PROJECT_TYPE_UI_STUDIO = "ui_studio"
private const val PROJECT_TYPE_GAME_PROJECT = "game_project"

private suspend fun persistLastOpenedProject(
    configManager: ConfigManager,
    request: ProjectLaunchRequest?
) {
    try {
        when (request) {
            is ProjectLaunchRequest.UiStudioProject -> {
                configManager.saveKey(KEY_LAST_OPENED_PROJECT_TYPE, PROJECT_TYPE_UI_STUDIO)
                configManager.saveKey(KEY_LAST_OPENED_PROJECT_KEY, request.projectName)
            }
            is ProjectLaunchRequest.GameProject -> {
                configManager.saveKey(KEY_LAST_OPENED_PROJECT_TYPE, PROJECT_TYPE_GAME_PROJECT)
                configManager.saveKey(KEY_LAST_OPENED_PROJECT_KEY, request.projectInfo.id)
            }
            else -> Unit
        }
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLogger.w("Startup", "持久化最后打开项目失败", e)
    }
}

private suspend fun resolveLastOpenedProject(configManager: ConfigManager): ProjectLaunchRequest? {
    return try {
        val type = configManager.loadKey(KEY_LAST_OPENED_PROJECT_TYPE)?.trim().orEmpty()
        val key = configManager.loadKey(KEY_LAST_OPENED_PROJECT_KEY)?.trim().orEmpty()
        if (type.isEmpty() || key.isEmpty()) return null

        when (type) {
            PROJECT_TYPE_UI_STUDIO -> {
                val matched = TemplateRepository().getTemplates().firstOrNull { it.first == key }
                matched?.let { (name, state) ->
                    ProjectLaunchRequest.UiStudioProject(projectName = name, projectState = state)
                }
            }
            PROJECT_TYPE_GAME_PROJECT -> {
                val matched = GameProjectManager(
                    storage = com.uiforge.utils.LocalFileStorage(),
                    configManager = configManager
                ).listProjects().firstOrNull { it.id == key }
                matched?.takeIf { File(it.localPath).exists() }?.let { info ->
                    ProjectLaunchRequest.GameProject(projectInfo = info)
                }
            }
            else -> null
        }
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLogger.w("Startup", "恢复上次打开项目失败，将回退项目管理窗口", e)
        null
    }
}
