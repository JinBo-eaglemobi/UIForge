package com.uiforge.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.uiforge.service.PerformanceMonitor
import com.uiforge.service.PerformanceWindowController
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.dialog.system.component.PerformanceMonitorPanel
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.AppTheme
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.action_close
import uiforge.composeapp.generated.resources.window_maximize
import uiforge.composeapp.generated.resources.window_minimize
import uiforge.composeapp.generated.resources.window_restore
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.runBlocking
import com.uiforge.manager.ConfigManager
import java.awt.Cursor

/**
 * 桌面端真正独立的性能与掉帧监控窗体
 * 与主应用工作台和日志弹窗完全解耦，可自由在任意屏幕平移、缩放、最大化/还原、甚至拖至多副屏工作。
 */
@OptIn(FlowPreview::class)
@Composable
fun DesktopPerformanceWindow() {
    val showPerformanceWindow by PerformanceWindowController.showPerformanceWindow.collectAsState()
    val useStandaloneWindow by PerformanceWindowController.useStandaloneWindow.collectAsState()
    val monitorEnabled by PerformanceMonitor.monitorEnabled.collectAsState()
    val hudThemeMode by PerformanceWindowController.hudThemeMode.collectAsState()

    val isVisible = showPerformanceWindow && useStandaloneWindow && monitorEnabled
    val configManager = remember { ConfigManager() }

    val perfWindowSpec = remember {
        runBlocking {
            DesktopWindowBoundsSupport.restoreWindowSpec(
                configManager = configManager,
                keyPrefix = "PERF_WINDOW",
                defaultWidthRatio = 0.65f,
                defaultHeightRatio = 0.80f
            )
        }
    }

    val perfWindowState = rememberWindowState(
        size = perfWindowSpec.size,
        position = perfWindowSpec.position
    )

    LaunchedEffect(perfWindowState, isVisible) {
        snapshotFlow { perfWindowState.size to perfWindowState.position }
            .filter { perfWindowState.placement == WindowPlacement.Floating && isVisible }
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
                    keyPrefix = "PERF_WINDOW",
                    widthDp = size.width.value,
                    heightDp = size.height.value,
                    posX = posX,
                    posY = posY,
                    usableBounds = usableBounds
                )
            }
    }

    val minWidthPx = 820
    val minHeightPx = 560

    Window(
        onCloseRequest = { PerformanceWindowController.closePerformanceWindow() },
        state = perfWindowState,
        visible = isVisible,
        title = "UIForge Performance Monitor",
        undecorated = true,
        resizable = true
    ) {
        val isMaximized = perfWindowState.placement == WindowPlacement.Maximized

        LaunchedEffect(window) {
            window.modalExclusionType = java.awt.Dialog.ModalExclusionType.APPLICATION_EXCLUDE
        }

        fun resizeLeft(dx: Int) {
            if (isMaximized) return
            val bounds = window.bounds
            val newW = (bounds.width - dx).coerceAtLeast(minWidthPx)
            val deltaW = newW - bounds.width
            val newX = bounds.x - deltaW
            window.setBounds(newX, bounds.y, newW, bounds.height)
        }

        fun resizeRight(dx: Int) {
            if (isMaximized) return
            val bounds = window.bounds
            val newW = (bounds.width + dx).coerceAtLeast(minWidthPx)
            window.setSize(newW, bounds.height)
        }

        fun resizeTop(dy: Int) {
            if (isMaximized) return
            val bounds = window.bounds
            val newH = (bounds.height - dy).coerceAtLeast(minHeightPx)
            val deltaH = newH - bounds.height
            val newY = bounds.y - deltaH
            window.setBounds(bounds.x, newY, bounds.width, newH)
        }

        fun resizeBottom(dy: Int) {
            if (isMaximized) return
            val bounds = window.bounds
            val newH = (bounds.height + dy).coerceAtLeast(minHeightPx)
            window.setSize(bounds.width, newH)
        }

        AppTheme(themeMode = hudThemeMode) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = AppShapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Box(Modifier.fillMaxSize()) {
                    // 主体面板
                    val headerDragModifier = Modifier
                        .pointerInput(perfWindowState) {
                            detectTapGestures(
                                onDoubleTap = {
                                    perfWindowState.placement = if (isMaximized) {
                                        WindowPlacement.Floating
                                    } else {
                                        WindowPlacement.Maximized
                                    }
                                }
                            )
                        }
                        .pointerInput(window) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                if (!isMaximized) {
                                    window.setLocation(
                                        window.x + dragAmount.x.toInt(),
                                        window.y + dragAmount.y.toInt()
                                    )
                                }
                            }
                        }

                    PerformanceMonitorPanel(
                        headerDragModifier = headerDragModifier,
                        isStandaloneWindow = true,
                        canSwitchWindowMode = true,
                        onToggleWindowMode = { PerformanceWindowController.setUseStandaloneWindow(false) },
                        onClose = { PerformanceWindowController.closePerformanceWindow() },
                        windowControls = {
                            val minimizeText = stringResource(Res.string.window_minimize)
                            val maxOrRestoreText = stringResource(
                                if (isMaximized) Res.string.window_restore else Res.string.window_maximize
                            )
                            val closeText = stringResource(Res.string.action_close)

                            // 最小化按钮
                            AppIconButton(
                                onClick = { perfWindowState.isMinimized = true },
                                imageVector = Icons.Default.Remove,
                                contentDescription = minimizeText,
                                tooltip = minimizeText,
                                tier = AppIconButtonTier.STANDARD,
                                variant = AppIconButtonVariant.GHOST
                            )

                            // 最大化 / 还原按钮
                            AppIconButton(
                                onClick = {
                                    perfWindowState.placement = if (isMaximized) {
                                        WindowPlacement.Floating
                                    } else {
                                        WindowPlacement.Maximized
                                    }
                                },
                                imageVector = if (isMaximized) Icons.Default.FilterNone else Icons.Default.CropSquare,
                                contentDescription = maxOrRestoreText,
                                tooltip = maxOrRestoreText,
                                tier = AppIconButtonTier.STANDARD,
                                variant = AppIconButtonVariant.GHOST
                            )

                            // 关闭按钮
                            AppIconButton(
                                onClick = { PerformanceWindowController.closePerformanceWindow() },
                                imageVector = Icons.Default.Close,
                                contentDescription = closeText,
                                tooltip = closeText,
                                tier = AppIconButtonTier.STANDARD,
                                variant = AppIconButtonVariant.GHOST
                            )
                        }
                    )

                    // 8 向轻量化拖拽缩放边框热区（仅在未全屏时激活）
                    if (!isMaximized) {
                        val edgeThickness = 6.dp
                        val cornerSize = 12.dp

                        // 1. 左边
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(edgeThickness)
                                .fillMaxHeight()
                                .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.W_RESIZE_CURSOR)))
                                .pointerInput(Unit) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        resizeLeft(dragAmount.x.toInt())
                                    }
                                }
                        )

                        // 2. 右边
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(edgeThickness)
                                .fillMaxHeight()
                                .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)))
                                .pointerInput(Unit) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        resizeRight(dragAmount.x.toInt())
                                    }
                                }
                        )

                        // 3. 顶边
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .height(edgeThickness)
                                .fillMaxWidth()
                                .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR)))
                                .pointerInput(Unit) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        resizeTop(dragAmount.y.toInt())
                                    }
                                }
                        )

                        // 4. 底边
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .height(edgeThickness)
                                .fillMaxWidth()
                                .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.S_RESIZE_CURSOR)))
                                .pointerInput(Unit) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        resizeBottom(dragAmount.y.toInt())
                                    }
                                }
                        )

                        // 5. 左上角
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .size(cornerSize)
                                .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.NW_RESIZE_CURSOR)))
                                .pointerInput(Unit) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        resizeLeft(dragAmount.x.toInt())
                                        resizeTop(dragAmount.y.toInt())
                                    }
                                }
                        )

                        // 6. 右上角
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(cornerSize)
                                .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.NE_RESIZE_CURSOR)))
                                .pointerInput(Unit) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        resizeRight(dragAmount.x.toInt())
                                        resizeTop(dragAmount.y.toInt())
                                    }
                                }
                        )

                        // 7. 左下角
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .size(cornerSize)
                                .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.SW_RESIZE_CURSOR)))
                                .pointerInput(Unit) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        resizeLeft(dragAmount.x.toInt())
                                        resizeBottom(dragAmount.y.toInt())
                                    }
                                }
                        )

                        // 8. 右下角
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(cornerSize)
                                .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.SE_RESIZE_CURSOR)))
                                .pointerInput(Unit) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        resizeRight(dragAmount.x.toInt())
                                        resizeBottom(dragAmount.y.toInt())
                                    }
                                }
                        )
                    }
                }
            }
        }
    }
}
