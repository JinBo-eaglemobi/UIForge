package com.uiforge

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.app_icon
import org.jetbrains.compose.resources.painterResource
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.runBlocking
import com.uiforge.manager.ConfigManager
import com.uiforge.service.PerformanceWindowController
import com.uiforge.ui.DesktopExitConfirmDialog
import com.uiforge.ui.DesktopPerformanceWindow
import com.uiforge.ui.DesktopWindowBoundsSupport
import com.uiforge.extension.DesktopExtensions
import com.uiforge.extension.DesktopWindowChromeState
import com.uiforge.extension.LocalAppExtensionRegistry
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
@OptIn(FlowPreview::class)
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

    // 同步加载上次保存的窗口状态（归一化百分比，非法时直接回退默认比例并居中）
    val windowSpec = runBlocking {
        DesktopWindowBoundsSupport.restoreWindowSpec(
            configManager = configManager,
            keyPrefix = "WINDOW",
            defaultWidthRatio = 0.90f,
            defaultHeightRatio = 0.85f
        )
    }
    val isMaximized = runBlocking { configManager.loadKey("WINDOW_MAXIMIZED") } == "true"

    // 注册桌面宿主多窗口能力：由桌面独立置顶窗体接管 FPS HUD 与性能监控面板
    PerformanceWindowController.setDesktopFpsWindowHosted(true)
    PerformanceWindowController.setDesktopPerfWindowHosted(true)

    application {
        val windowState = rememberWindowState(
            placement = if (isMaximized) WindowPlacement.Maximized else WindowPlacement.Floating,
            size = windowSpec.size,
            position = windowSpec.position
        )

        var showExitConfirmDialog by remember { mutableStateOf(false) }
        var mainComposeWindow by remember { mutableStateOf<androidx.compose.ui.awt.ComposeWindow?>(null) }
        var isCustomMaximized by remember { mutableStateOf(isMaximized) }
        var savedFloatingBounds by remember { mutableStateOf<java.awt.Rectangle?>(null) }

        // 监听窗口尺寸与位置变化，仅在浮动且未自定义最大化时防抖 350ms 保存百分比
        LaunchedEffect(windowState, isCustomMaximized) {
            snapshotFlow { windowState.size to windowState.position }
                .filter { windowState.placement == WindowPlacement.Floating && !isCustomMaximized }
                .debounce(350)
                .collect { (size, position) ->
                    val usableBounds = DesktopWindowBoundsSupport.getUsableBounds()
                    val posX = when (position) {
                        is WindowPosition.Absolute -> position.x.value
                        else -> (usableBounds.x + (usableBounds.width - size.width.value) / 2)
                    }
                    val posY = when (position) {
                        is WindowPosition.Absolute -> position.y.value
                        else -> (usableBounds.y + (usableBounds.height - size.height.value) / 2)
                    }
                    DesktopWindowBoundsSupport.saveWindowBoundsRatios(
                        configManager = configManager,
                        keyPrefix = "WINDOW",
                        widthDp = size.width.value,
                        heightDp = size.height.value,
                        posX = posX,
                        posY = posY,
                        usableBounds = usableBounds
                    )
                }
        }

        Window(
            onCloseRequest = {
                // 拦截系统级关闭事件 (Alt+F4 / 任务栏关闭)，唤起应用内二次确认弹窗
                showExitConfirmDialog = true
            },
            title = "UI Forge v${ProjectConfig.VERSION}",
            icon = painterResource(Res.drawable.app_icon),
            state = windowState,
            undecorated = true
        ) {
            // 持有主窗口引用：供 MCP 应用窗口离屏截图与坐标真实事件注入使用 (最小化/后台均可用)
            mainComposeWindow = window
            AppWindowHolder.holdWindow(window)

            // 安全加载任务栏图标 (避免 Compose painterResource 空列表致命崩溃)
            try {
                fun getStream(path: String) =
                    Thread.currentThread().contextClassLoader?.getResourceAsStream(path)
                        ?: this::class.java.classLoader.getResourceAsStream(path)

                val iconStream = getStream("composeResources/uiforge.composeapp.generated.resources/drawable/app_icon.png")
                    ?: getStream("drawable/app_icon.png")
                if (iconStream != null) {
                    window.iconImage = javax.imageio.ImageIO.read(iconStream)
                }
            } catch (_: Throwable) {
                // 忽略图标读取异常
            }

            // 首次启动时，若上次保存为最大化，根据配置决定是否贴合任务栏
            LaunchedEffect(Unit) {
                if (isMaximized) {
                    val isCover = runBlocking { configManager.loadKey("COVER_TASKBAR_ON_FULLSCREEN") } == "true"
                    if (!isCover) {
                        windowState.placement = WindowPlacement.Floating
                        val gc = window.graphicsConfiguration
                        val insets = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(gc)
                        val screenBounds = gc.bounds
                        window.setBounds(
                            screenBounds.x + insets.left,
                            screenBounds.y + insets.top,
                            screenBounds.width - insets.left - insets.right,
                            screenBounds.height - insets.top - insets.bottom
                        )
                        isCustomMaximized = true
                    }
                }
            }

            val toggleMaximizeAction: () -> Unit = {
                val isCover = runBlocking { configManager.loadKey("COVER_TASKBAR_ON_FULLSCREEN") } == "true"
                if (isCover) {
                    // 覆盖任务栏模式：走系统全屏最大化
                    if (windowState.placement == WindowPlacement.Maximized || isCustomMaximized) {
                        windowState.placement = WindowPlacement.Floating
                        isCustomMaximized = false
                        val gc = window.graphicsConfiguration
                        val screenBounds = gc.bounds
                        val targetBounds = savedFloatingBounds ?: java.awt.Rectangle(
                            screenBounds.x + (screenBounds.width - windowSpec.pixelWidth) / 2,
                            screenBounds.y + (screenBounds.height - windowSpec.pixelHeight) / 2,
                            windowSpec.pixelWidth,
                            windowSpec.pixelHeight
                        )
                        window.bounds = targetBounds
                    } else {
                        savedFloatingBounds = window.bounds
                        windowState.placement = WindowPlacement.Maximized
                        isCustomMaximized = true
                    }
                } else {
                    // 保留任务栏模式（默认）：AWT ScreenInsets 精确避让
                    if (isCustomMaximized || windowState.placement == WindowPlacement.Maximized) {
                        windowState.placement = WindowPlacement.Floating
                        isCustomMaximized = false
                        val gc = window.graphicsConfiguration
                        val usableBounds = DesktopWindowBoundsSupport.getUsableBounds(gc)
                        val fbW = windowSpec.pixelWidth
                        val fbH = windowSpec.pixelHeight
                        val targetBounds = savedFloatingBounds ?: java.awt.Rectangle(
                            usableBounds.x + (usableBounds.width - fbW) / 2,
                            usableBounds.y + (usableBounds.height - fbH) / 2,
                            fbW,
                            fbH
                        )
                        window.bounds = targetBounds
                    } else {
                        savedFloatingBounds = window.bounds
                        windowState.placement = WindowPlacement.Floating
                        val gc = window.graphicsConfiguration
                        val insets = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(gc)
                        val screenBounds = gc.bounds
                        val usableX = screenBounds.x + insets.left
                        val usableY = screenBounds.y + insets.top
                        val usableW = screenBounds.width - insets.left - insets.right
                        val usableH = screenBounds.height - insets.top - insets.bottom
                        window.setBounds(usableX, usableY, usableW, usableH)
                        isCustomMaximized = true
                    }
                }
            }

            val isCurrentlyMaximized = isCustomMaximized || windowState.placement == WindowPlacement.Maximized

            val chromeState = remember(window) {
                DesktopWindowChromeState(
                    window = window,
                    initialMaximized = isCurrentlyMaximized,
                    onMinimize = { windowState.isMinimized = true },
                    onToggleMaximize = toggleMaximizeAction,
                    onRequestClose = {
                        showExitConfirmDialog = true
                    }
                )
            }

            LaunchedEffect(isCurrentlyMaximized) {
                chromeState.isMaximized = isCurrentlyMaximized
            }

            val extensionRegistry = remember(chromeState) {
                DesktopExtensions.createRegistry(chromeState)
            }

            CompositionLocalProvider(
                LocalAppExtensionRegistry provides extensionRegistry
            ) {
                App()

                // 全局退出二次确认弹窗
                if (showExitConfirmDialog) {
                    com.uiforge.ui.theme.AppTheme(themeMode = com.uiforge.model.app.ThemeMode.DARK) {
                        DesktopExitConfirmDialog(
                            onConfirm = {
                                showExitConfirmDialog = false
                                // 关闭前先安全停止 MCP 服务
                                com.uiforge.service.mcp.McpServerManager.stop()
                                // 关闭前先安全停止内置 Web 预览服务
                                com.uiforge.service.game.LocalPreviewServer.stop()
                                // 关闭前保存当前是否全屏的状态
                                runBlocking {
                                    val currentIsMaximized = isCustomMaximized || windowState.placement == WindowPlacement.Maximized
                                    configManager.saveKey("WINDOW_MAXIMIZED", currentIsMaximized.toString())
                                }
                                exitApplication()
                            },
                            onDismiss = {
                                showExitConfirmDialog = false
                            }
                        )
                    }
                }
            }
        }

        // 独立桌面级窗体：性能与掉帧监控独立窗口（可拖至副屏，可独立缩放与最大化）
        DesktopPerformanceWindow()
    }
}
