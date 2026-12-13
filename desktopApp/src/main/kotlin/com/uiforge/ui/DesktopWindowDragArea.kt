package com.uiforge.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import java.awt.MouseInfo
import java.awt.Point
import java.awt.Window
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseMotionAdapter

/**
 * PC 桌面端通用窗口拖拽与双击最大化/还原区域容器。
 *
 * 采用原生 AWT 窗口事件监听，彻底杜绝 Compose 多手势管道冲突 (如 List is empty 异常)。
 * 1. 内部子组件（按钮、输入框）正常响应点击交互；
 * 2. 鼠标在 TopBar 真实区域内（Enter/Exit 指针门禁 + 真实底边高度）拖动时，基于 AWT MouseInfo 平滑移动窗口，绝不越界侵占工作区首行图标；
 * 3. 鼠标在 TopBar 真实区域内双击时，瞬时切换最大化与常规尺寸。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DesktopWindowDragArea(
    window: Window,
    isMaximized: Boolean,
    onToggleMaximize: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    var topBarBottomDp by remember { mutableStateOf(46) }
    var isPointerInsideTopBar by remember { mutableStateOf(false) }
    val currentTopBarBottomDp by rememberUpdatedState(topBarBottomDp)
    val currentPointerInsideTopBar by rememberUpdatedState(isPointerInsideTopBar)
    val currentIsMaximized by rememberUpdatedState(isMaximized)
    val currentToggleMaximize by rememberUpdatedState(onToggleMaximize)

    DisposableEffect(window) {
        var startMousePoint: Point? = null

        val mouseListener = object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) {
                // 仅响应鼠标左键，且严格限定在 TopBar 指针区域及真实底边范围以内
                if (
                    e.button == MouseEvent.BUTTON1 &&
                    currentPointerInsideTopBar &&
                    e.y in 0 until currentTopBarBottomDp
                ) {
                    if (e.clickCount == 2) {
                        currentToggleMaximize()
                    } else {
                        startMousePoint = MouseInfo.getPointerInfo()?.location
                    }
                }
            }

            override fun mouseReleased(e: MouseEvent) {
                startMousePoint = null
            }
        }

        val motionListener = object : MouseMotionAdapter() {
            override fun mouseDragged(e: MouseEvent) {
                val start = startMousePoint ?: return
                val current = MouseInfo.getPointerInfo()?.location ?: return
                if (currentIsMaximized) {
                    currentToggleMaximize()
                }
                val dx = current.x - start.x
                val dy = current.y - start.y
                window.setLocation(window.x + dx, window.y + dy)
                startMousePoint = current
            }
        }

        window.addMouseListener(mouseListener)
        window.addMouseMotionListener(motionListener)

        onDispose {
            window.removeMouseListener(mouseListener)
            window.removeMouseMotionListener(motionListener)
        }
    }

    Box(
        modifier = modifier
            .onPointerEvent(PointerEventType.Enter) { isPointerInsideTopBar = true }
            .onPointerEvent(PointerEventType.Exit) { isPointerInsideTopBar = false }
            .onGloballyPositioned { coords ->
                val bottomDp = (coords.boundsInWindow().bottom / density.density).toInt()
                if (bottomDp > 0) {
                    topBarBottomDp = bottomDp
                }
            }
    ) {
        content()
    }
}
