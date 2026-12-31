package com.uiforge.window

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.uiforge.AppWindowHolder
import com.uiforge.manager.ConfigManager
import com.uiforge.extension.DesktopExtensions
import com.uiforge.extension.DesktopWindowChromeState
import com.uiforge.extension.LocalAppExtensionRegistry
import com.uiforge.extension.LocalProjectWindowActions
import com.uiforge.extension.ProjectWindowActions
import com.uiforge.ui.DesktopWindowBoundsSupport
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.painterResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.app_icon
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.imageio.ImageIO

/**
 * 桌面端通用无边框窗口宿主（统一封装边界百分比持久化、任务栏避让最大化、图标加载、MCP 焦点窗口追踪与扩展槽位）。
 */
@OptIn(FlowPreview::class)
@Composable
fun DesktopWindowHost(
    title: String,
    keyPrefix: String,
    defaultWidthRatio: Float,
    defaultHeightRatio: Float,
    configManager: ConfigManager,
    focusSignal: Int,
    onRequestClose: () -> Unit,
    projectWindowActions: ProjectWindowActions,
    persistMaximizedState: Boolean = true,
    content: @Composable (
        window: ComposeWindow,
        saveMaximizedState: () -> Unit
    ) -> Unit
) {
    val windowSpec = remember(keyPrefix) {
        runBlocking {
            DesktopWindowBoundsSupport.restoreWindowSpec(
                configManager = configManager,
                keyPrefix = keyPrefix,
                defaultWidthRatio = defaultWidthRatio,
                defaultHeightRatio = defaultHeightRatio
            )
        }
    }
    val initialMaximized = remember(keyPrefix, persistMaximizedState) {
        persistMaximizedState && runBlocking { configManager.loadKey("${keyPrefix}_MAXIMIZED") } == "true"
    }

    val windowState = rememberWindowState(
        placement = if (initialMaximized) WindowPlacement.Maximized else WindowPlacement.Floating,
        size = windowSpec.size,
        position = windowSpec.position
    )

    var isCustomMaximized by remember { mutableStateOf(initialMaximized) }
    var savedFloatingBounds by remember { mutableStateOf<Rectangle?>(null) }
    var isWindowFocused by remember { mutableStateOf(true) }

    val saveMaximizedState: () -> Unit = {
        if (persistMaximizedState) {
            runBlocking {
                val currentIsMaximized = isCustomMaximized || windowState.placement == WindowPlacement.Maximized
                configManager.saveKey("${keyPrefix}_MAXIMIZED", currentIsMaximized.toString())
            }
        }
    }

    // 监听窗口尺寸与位置变化，仅在浮动且未自定义最大化时防抖 350ms 保存百分比
    LaunchedEffect(windowState, isCustomMaximized, keyPrefix) {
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
                    keyPrefix = keyPrefix,
                    widthDp = size.width.value,
                    heightDp = size.height.value,
                    posX = posX,
                    posY = posY,
                    usableBounds = usableBounds
                )
            }
    }

    Window(
        onCloseRequest = onRequestClose,
        title = title,
        icon = painterResource(Res.drawable.app_icon),
        state = windowState,
        undecorated = true
    ) {
        // 注册窗口至 MCP 活跃窗口追踪表，并在关窗时安全注销
        DisposableEffect(window) {
            AppWindowHolder.holdWindow(window)
            val focusListener = object : WindowAdapter() {
                override fun windowActivated(e: WindowEvent?) {
                    isWindowFocused = true
                }

                override fun windowDeactivated(e: WindowEvent?) {
                    isWindowFocused = false
                }

                override fun windowGainedFocus(e: WindowEvent?) {
                    isWindowFocused = true
                }

                override fun windowLostFocus(e: WindowEvent?) {
                    isWindowFocused = false
                }
            }
            window.addWindowListener(focusListener)
            window.addWindowFocusListener(focusListener)
            onDispose {
                window.removeWindowListener(focusListener)
                window.removeWindowFocusListener(focusListener)
                AppWindowHolder.unregisterWindow(window)
            }
        }

        // 去重打开或主动切换时前置激活窗口
        LaunchedEffect(focusSignal) {
            if (focusSignal > 0) {
                if (windowState.isMinimized) {
                    windowState.isMinimized = false
                }
                window.toFront()
                window.requestFocus()
            }
        }

        // 安全加载任务栏图标（避免 Compose painterResource 空列表致命崩溃）
        LaunchedEffect(window) {
            try {
                fun getStream(path: String) =
                    Thread.currentThread().contextClassLoader?.getResourceAsStream(path)
                        ?: this::class.java.classLoader.getResourceAsStream(path)

                val iconStream = getStream("composeResources/uiforge.composeapp.generated.resources/drawable/app_icon.png")
                    ?: getStream("drawable/app_icon.png")
                if (iconStream != null) {
                    window.iconImage = ImageIO.read(iconStream)
                }
            } catch (_: Throwable) {
                // 忽略图标读取异常
            }
        }

        // 首次启动时，若上次保存为最大化，根据配置决定是否避让任务栏
        LaunchedEffect(Unit) {
            if (initialMaximized) {
                val isCover = runBlocking { configManager.loadKey("COVER_TASKBAR_ON_FULLSCREEN") } == "true"
                if (!isCover) {
                    windowState.placement = WindowPlacement.Floating
                    val gc = window.graphicsConfiguration
                    val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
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
                if (windowState.placement == WindowPlacement.Maximized || isCustomMaximized) {
                    windowState.placement = WindowPlacement.Floating
                    isCustomMaximized = false
                    val gc = window.graphicsConfiguration
                    val screenBounds = gc.bounds
                    val targetBounds = savedFloatingBounds ?: Rectangle(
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
                if (isCustomMaximized || windowState.placement == WindowPlacement.Maximized) {
                    windowState.placement = WindowPlacement.Floating
                    isCustomMaximized = false
                    val gc = window.graphicsConfiguration
                    val usableBounds = DesktopWindowBoundsSupport.getUsableBounds(gc)
                    val fbW = windowSpec.pixelWidth
                    val fbH = windowSpec.pixelHeight
                    val targetBounds = savedFloatingBounds ?: Rectangle(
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
                    val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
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

        val isCurrentlyMaximized = isCustomMaximized || windowState.placement == WindowPlacement.Maximized
        val chromeState = remember(window) {
            DesktopWindowChromeState(
                window = window,
                initialMaximized = isCurrentlyMaximized,
                onMinimize = { windowState.isMinimized = true },
                onToggleMaximize = toggleMaximizeAction,
                onRequestClose = onRequestClose
            )
        }

        LaunchedEffect(isCurrentlyMaximized) {
            chromeState.isMaximized = isCurrentlyMaximized
            WindowsDwmHelper.applyWindowCorners(window, rounded = !isCurrentlyMaximized)
        }

        val extensionRegistry = remember(chromeState) {
            DesktopExtensions.createRegistry(chromeState)
        }

        val effectiveActions = remember(projectWindowActions, isWindowFocused, isCurrentlyMaximized) {
            projectWindowActions.copy(
                isWindowFocused = isWindowFocused,
                isWindowMaximized = isCurrentlyMaximized
            )
        }

        CompositionLocalProvider(
            LocalAppExtensionRegistry provides extensionRegistry,
            LocalProjectWindowActions provides effectiveActions
        ) {
            content(window, saveMaximizedState)
        }
    }
}
