package com.uiforge.ui.component.dialog

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.uiforge.ResizeHorizontalIcon
import com.uiforge.ResizeVerticalIcon

/**
 * 全平台通用视口自适应可拖拽与自由缩放弹窗外壳。
 * 托管全屏视口感知层，实时捕获视口物理包围盒供给 [DraggableDialogState] 进行四极安全夹具运算，
 * 将弹窗初始居中、挂载 [draggableDialogContainer] 动态位移，并在启用 [DraggableDialogState.resizable]
 * 时叠加边缘拖拽热区与右下角视觉引导角标。
 *
 * @param onDismissRequest 关闭弹窗请求
 * @param state 外部传入的拖拽与缩放状态持有者，默认使用内置记忆实例
 * @param properties 弹窗属性，默认解禁平台默认宽度以支持视口全域平滑移动
 * @param showScrim 是否显示半透明遮罩背景，默认 true。若为 false 则使用轻量级 Popup 实现，无全屏暗色遮罩
 * @param modifier 弹窗本体修饰符
 * @param content 弹窗内部插槽，向子级暴露 [DraggableDialogState] 以便挂载标题栏拖拽抓手
 */
@Composable
fun AppDraggableDialog(
    onDismissRequest: () -> Unit,
    state: DraggableDialogState = rememberDraggableDialogState(),
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    showScrim: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable (state: DraggableDialogState) -> Unit
) {
    val density = LocalDensity.current

    if (showScrim) {
        Dialog(
            onDismissRequest = onDismissRequest,
            properties = properties
        ) {
            // 首帧即同步读取视口物理约束，杜绝首帧闪烁铺满全屏
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val vpW = constraints.maxWidth
                val vpH = constraints.maxHeight
                if (vpW > 0 && vpH > 0 && (state.viewportSize.width != vpW || state.viewportSize.height != vpH)) {
                    state.viewportSize = IntSize(vpW, vpH)
                    state.restoreFromCacheIfNeeded(density)
                }

                LaunchedEffect(state.cacheKey) {
                    if (state.cacheKey != null) {
                        DialogSizeCacheStore.ensureLoaded()
                        state.restoreFromCacheIfNeeded(density)
                    }
                }

                DraggableDialogBody(
                    modifier = modifier,
                    state = state,
                    density = density,
                    vpW = vpW,
                    vpH = vpH,
                    content = content
                )
            }
        }
    } else {
        // 非模态无遮罩浮层：不使用 Dialog/Popup，避免透明拦截层阻断底层组件点击交互
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(100f),
            contentAlignment = Alignment.Center
        ) {
            val vpW = constraints.maxWidth
            val vpH = constraints.maxHeight
            if (vpW > 0 && vpH > 0 && (state.viewportSize.width != vpW || state.viewportSize.height != vpH)) {
                state.viewportSize = IntSize(vpW, vpH)
                state.restoreFromCacheIfNeeded(density)
            }

            LaunchedEffect(state.cacheKey) {
                if (state.cacheKey != null) {
                    DialogSizeCacheStore.ensureLoaded()
                    state.restoreFromCacheIfNeeded(density)
                }
            }

            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                runCatching { focusRequester.requestFocus() }
            }

            DraggableDialogBody(
                modifier = modifier
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (properties.dismissOnBackPress && event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                            onDismissRequest()
                            true
                        } else {
                            false
                        }
                    },
                state = state,
                density = density,
                vpW = vpW,
                vpH = vpH,
                content = content
            )
        }
    }
}

/**
 * 弹窗本体结构与缩放热区渲染组件。
 */
@Composable
private fun DraggableDialogBody(
    modifier: Modifier,
    state: DraggableDialogState,
    density: Density,
    vpW: Int,
    vpH: Int,
    content: @Composable (state: DraggableDialogState) -> Unit
) {
    val sizeModifier: Modifier = if (state.resizable) {
        var m: Modifier = Modifier
        val marginPx = with(density) { 48.dp.toPx() }
        val resizeMaxMarginPx = with(density) { 32.dp.toPx() }
        val minWPx = with(density) { state.minWidthDp.toPx() }
        val minHPx = with(density) { state.minHeightDp.toPx() }

        val effectiveW = state.customWidthPx
            ?: state.initialWidthRatio?.let { ratio ->
                val maxW = (vpW - marginPx).coerceAtLeast(minWPx)
                (vpW * ratio).coerceIn(minWPx, maxW)
            }
            ?: state.initialWidthDp?.let { initW ->
                val maxW = (vpW - marginPx).coerceAtLeast(minWPx)
                with(density) { initW.toPx().coerceIn(minWPx, maxW) }
            }
        val effectiveH = state.customHeightPx
            ?: state.initialHeightRatio?.let { ratio ->
                val maxH = (vpH - marginPx).coerceAtLeast(minHPx)
                (vpH * ratio).coerceIn(minHPx, maxH)
            }
            ?: state.initialHeightDp?.let { initH ->
                val maxH = (vpH - marginPx).coerceAtLeast(minHPx)
                with(density) { initH.toPx().coerceIn(minHPx, maxH) }
            }

        effectiveW?.let { wPx ->
            val maxWPx = (vpW - resizeMaxMarginPx).coerceAtLeast(minWPx)
            m = m.width(with(density) { wPx.coerceIn(minWPx, maxWPx).toDp() })
        }
        effectiveH?.let { hPx ->
            val maxHPx = (vpH - resizeMaxMarginPx).coerceAtLeast(minHPx)
            m = m.height(with(density) { hPx.coerceIn(minHPx, maxHPx).toDp() })
        }
        m
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(sizeModifier)
            .draggableDialogContainer(state)
    ) {
        content(state)

        if (state.resizable) {
            // 4 条边缩放热区 (6dp)
            ResizeHandle(
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(6.dp),
                edge = DialogResizeEdge.TOP,
                icon = ResizeVerticalIcon,
                state = state,
                density = density
            )
            ResizeHandle(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(6.dp),
                edge = DialogResizeEdge.BOTTOM,
                icon = ResizeVerticalIcon,
                state = state,
                density = density
            )
            ResizeHandle(
                modifier = Modifier.align(Alignment.CenterStart).fillMaxHeight().width(6.dp),
                edge = DialogResizeEdge.LEFT,
                icon = ResizeHorizontalIcon,
                state = state,
                density = density
            )
            ResizeHandle(
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(6.dp),
                edge = DialogResizeEdge.RIGHT,
                icon = ResizeHorizontalIcon,
                state = state,
                density = density
            )

            // 4 个角缩放热区 (14dp)
            ResizeHandle(
                modifier = Modifier.align(Alignment.TopStart).size(14.dp),
                edge = DialogResizeEdge.TOP_LEFT,
                icon = PointerIcon.Crosshair,
                state = state,
                density = density
            )
            ResizeHandle(
                modifier = Modifier.align(Alignment.TopEnd).size(14.dp),
                edge = DialogResizeEdge.TOP_RIGHT,
                icon = PointerIcon.Crosshair,
                state = state,
                density = density
            )
            ResizeHandle(
                modifier = Modifier.align(Alignment.BottomStart).size(14.dp),
                edge = DialogResizeEdge.BOTTOM_LEFT,
                icon = PointerIcon.Crosshair,
                state = state,
                density = density
            )
            ResizeHandle(
                modifier = Modifier.align(Alignment.BottomEnd).size(14.dp),
                edge = DialogResizeEdge.BOTTOM_RIGHT,
                icon = PointerIcon.Crosshair,
                state = state,
                density = density
            )

            // 右下角极细斜线角标微引导（仅视觉呈现，穿透事件至缩放热区）
            val handleColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            Canvas(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(10.dp)
                    .padding(bottom = 3.dp, end = 3.dp)
            ) {
                val strokeW = 1.dp.toPx()
                drawLine(
                    color = handleColor,
                    start = Offset(size.width, size.height * 0.35f),
                    end = Offset(size.width * 0.35f, size.height),
                    strokeWidth = strokeW
                )
                drawLine(
                    color = handleColor,
                    start = Offset(size.width, size.height * 0.7f),
                    end = Offset(size.width * 0.7f, size.height),
                    strokeWidth = strokeW
                )
            }
        }
    }
}

/**
 * 弹窗边缘缩放手势捕获热区组件。
 */
@Composable
private fun ResizeHandle(
    modifier: Modifier,
    edge: DialogResizeEdge,
    icon: PointerIcon,
    state: DraggableDialogState,
    density: Density
) {
    Box(
        modifier = modifier
            .pointerHoverIcon(icon)
            .pointerInput(state, edge) {
                detectDragGestures(
                    onDragStart = { state.beginResize() },
                    onDragEnd = {
                        state.endResize()
                        state.persistSizeAndOffsetRatio()
                    },
                    onDragCancel = {
                        state.endResize()
                        state.persistSizeAndOffsetRatio()
                    }
                ) { change, dragAmount ->
                    change.consume()
                    state.onResizeDelta(edge, dragAmount, density)
                }
            }
    )
}
