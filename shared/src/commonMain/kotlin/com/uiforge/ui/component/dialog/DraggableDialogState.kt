package com.uiforge.ui.component.dialog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * 通用弹窗自由拖拽与自由缩放状态持有者。
 * 负责追踪当前位移、缩放尺寸、交互态，支持尺寸与位移比例持久化，并执行严格的视口物理安全夹具计算。
 */
class DraggableDialogState(
    val resizable: Boolean = false,
    val cacheKey: String? = null,
    val minWidthDp: Dp = 360.dp,
    val minHeightDp: Dp = 260.dp,
    val initialWidthDp: Dp? = null,
    val initialHeightDp: Dp? = null,
    val initialWidthRatio: Float? = null,
    val initialHeightRatio: Float? = null,
    initialOffset: IntOffset = IntOffset.Zero
) {
    constructor(initialOffset: IntOffset) : this(
        resizable = false,
        cacheKey = null,
        minWidthDp = 360.dp,
        minHeightDp = 260.dp,
        initialWidthDp = null,
        initialHeightDp = null,
        initialWidthRatio = null,
        initialHeightRatio = null,
        initialOffset = initialOffset
    )

    /** 当前相对于初始居中位置的像素位移量 */
    var offset by mutableStateOf(initialOffset)
        private set

    private var offsetXFloat: Float = initialOffset.x.toFloat()
    private var offsetYFloat: Float = initialOffset.y.toFloat()

    /** 当前是否处于鼠标拖拽移动中（用于触发拟物海拔升阶微动效） */
    var isDragging by mutableStateOf(false)

    /** 弹窗自身当前测量到的物理尺寸 (px) */
    var dialogSize by mutableStateOf(IntSize.Zero)

    /** 宿主视口全景尺寸 (px) */
    var viewportSize by mutableStateOf(IntSize.Zero)

    /** 用户缩放或初始化指定的自定义宽度 (px) */
    var customWidthPx by mutableStateOf<Float?>(null)

    /** 用户缩放或初始化指定的自定义高度 (px) */
    var customHeightPx by mutableStateOf<Float?>(null)

    /** 当前是否处于鼠标缩放调节边缘拖拽中 */
    var isResizing by mutableStateOf(false)

    private var hasRestoredFromCache = false

    /**
     * 当视口测量就绪时，优先从缓存恢复尺寸与位移比例，未命中时按 initialWidthDp/initialHeightDp 初始化。
     */
    fun restoreFromCacheIfNeeded(density: Density) {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return

        val key = cacheKey
        if (key != null && !hasRestoredFromCache) {
            val cached = DialogSizeCacheStore.get(key)
            if (cached != null) {
                hasRestoredFromCache = true
                with(density) {
                    val minW = minWidthDp.toPx()
                    val minH = minHeightDp.toPx()
                    val marginPx = 32.dp.toPx()
                    val maxW = (viewportSize.width - marginPx).coerceAtLeast(minW)
                    val maxH = (viewportSize.height - marginPx).coerceAtLeast(minH)

                    if (resizable) {
                        customWidthPx = (viewportSize.width * cached.widthRatio).coerceIn(minW, maxW)
                        customHeightPx = (viewportSize.height * cached.heightRatio).coerceIn(minH, maxH)
                    }
                    val targetX = viewportSize.width * cached.offsetXRatio
                    val targetY = viewportSize.height * cached.offsetYRatio
                    clampOffset(targetX, targetY)
                }
                return
            }
        }

        initSizeIfNeeded(density)
    }

    /**
     * 当视口测量就绪且未被手动缩放过时，根据 initialWidthDp/initialHeightDp 初始化物理尺寸。
     */
    fun initSizeIfNeeded(density: Density) {
        if (viewportSize.width > 0 && viewportSize.height > 0 && customWidthPx == null && initialWidthDp != null) {
            with(density) {
                val marginPx = 48.dp.toPx()
                val minWPx = minWidthDp.toPx()
                val minHPx = minHeightDp.toPx()
                val maxW = (viewportSize.width - marginPx).coerceAtLeast(minWPx)
                val maxH = (viewportSize.height - marginPx).coerceAtLeast(minHPx)
                customWidthPx = initialWidthDp.toPx().coerceIn(minWPx, maxW)
                if (initialHeightDp != null) {
                    customHeightPx = initialHeightDp.toPx().coerceIn(minHPx, maxH)
                }
            }
        }
    }

    /**
     * 开始拖拽移动。
     */
    fun beginDrag() {
        isDragging = true
    }

    /**
     * 结束拖拽移动并持久化比例快照。
     */
    fun endDrag() {
        isDragging = false
        persistSizeAndOffsetRatio()
    }

    /**
     * 开始拖拽缩放前初始化基准尺寸。
     */
    fun beginResize() {
        if (customWidthPx == null && dialogSize.width > 0) {
            customWidthPx = dialogSize.width.toFloat()
        }
        if (customHeightPx == null && dialogSize.height > 0) {
            customHeightPx = dialogSize.height.toFloat()
        }
        isResizing = true
    }

    /**
     * 结束拖拽缩放并持久化比例快照。
     */
    fun endResize() {
        isResizing = false
        persistSizeAndOffsetRatio()
    }

    /**
     * 将当前尺寸与位移转换为视口百分比写入缓存仓库。
     */
    fun persistSizeAndOffsetRatio(
        minW: Float? = null,
        maxW: Float? = null,
        minH: Float? = null,
        maxH: Float? = null
    ) {
        val key = cacheKey ?: return
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return

        val currentW = customWidthPx ?: dialogSize.width.toFloat()
        val currentH = customHeightPx ?: dialogSize.height.toFloat()
        if (currentW <= 0f || currentH <= 0f) return

        val wRatio = currentW / viewportSize.width.toFloat()
        val hRatio = currentH / viewportSize.height.toFloat()
        val xRatio = offset.x.toFloat() / viewportSize.width.toFloat()
        val yRatio = offset.y.toFloat() / viewportSize.height.toFloat()

        DialogSizeCacheStore.put(
            key,
            DialogSizeRatioCache(
                widthRatio = wRatio,
                heightRatio = hRatio,
                offsetXRatio = xRatio,
                offsetYRatio = yRatio
            )
        )
    }

    /**
     * 根据缩放边缘方向与拖拽增量动态调整弹窗宽高并补偿位移以保持对边位置不动。
     */
    fun onResizeDelta(edge: DialogResizeEdge, dragDelta: Offset, density: Density) {
        val minWPx = with(density) { minWidthDp.toPx() }
        val minHPx = with(density) { minHeightDp.toPx() }
        val maxW = (viewportSize.width - with(density) { 32.dp.toPx() }).coerceAtLeast(minWPx)
        val maxH = (viewportSize.height - with(density) { 32.dp.toPx() }).coerceAtLeast(minHPx)

        val oldW = customWidthPx ?: dialogSize.width.toFloat().coerceAtLeast(minWPx)
        val oldH = customHeightPx ?: dialogSize.height.toFloat().coerceAtLeast(minHPx)

        var newW = oldW
        var newH = oldH
        val dx = dragDelta.x
        val dy = dragDelta.y

        when (edge) {
            DialogResizeEdge.RIGHT -> {
                newW = (oldW + dx).coerceIn(minWPx, maxW)
                offsetXFloat += (newW - oldW) / 2f
            }
            DialogResizeEdge.LEFT -> {
                newW = (oldW - dx).coerceIn(minWPx, maxW)
                offsetXFloat -= (newW - oldW) / 2f
            }
            DialogResizeEdge.BOTTOM -> {
                newH = (oldH + dy).coerceIn(minHPx, maxH)
                offsetYFloat += (newH - oldH) / 2f
            }
            DialogResizeEdge.TOP -> {
                newH = (oldH - dy).coerceIn(minHPx, maxH)
                offsetYFloat -= (newH - oldH) / 2f
            }
            DialogResizeEdge.TOP_LEFT -> {
                newW = (oldW - dx).coerceIn(minWPx, maxW)
                offsetXFloat -= (newW - oldW) / 2f
                newH = (oldH - dy).coerceIn(minHPx, maxH)
                offsetYFloat -= (newH - oldH) / 2f
            }
            DialogResizeEdge.TOP_RIGHT -> {
                newW = (oldW + dx).coerceIn(minWPx, maxW)
                offsetXFloat += (newW - oldW) / 2f
                newH = (oldH - dy).coerceIn(minHPx, maxH)
                offsetYFloat -= (newH - oldH) / 2f
            }
            DialogResizeEdge.BOTTOM_LEFT -> {
                newW = (oldW - dx).coerceIn(minWPx, maxW)
                offsetXFloat -= (newW - oldW) / 2f
                newH = (oldH + dy).coerceIn(minHPx, maxH)
                offsetYFloat += (newH - oldH) / 2f
            }
            DialogResizeEdge.BOTTOM_RIGHT -> {
                newW = (oldW + dx).coerceIn(minWPx, maxW)
                offsetXFloat += (newW - oldW) / 2f
                newH = (oldH + dy).coerceIn(minHPx, maxH)
                offsetYFloat += (newH - oldH) / 2f
            }
        }

        customWidthPx = newW
        customHeightPx = newH
        clampOffset(offsetXFloat, offsetYFloat)
    }

    /**
     * 根据鼠标单帧增量更新位移，并施加视口安全物理夹具 (Clamping)。
     */
    fun onDragDelta(dragAmount: Offset) {
        clampOffset(offsetXFloat + dragAmount.x, offsetYFloat + dragAmount.y)
    }

    /**
     * 约束目标位移在视口物理安全极值区间内。
     */
    fun clampOffset(targetX: Float, targetY: Float) {
        val currentW = customWidthPx ?: dialogSize.width.toFloat()
        val currentH = customHeightPx ?: dialogSize.height.toFloat()

        if (viewportSize.width <= 0 || viewportSize.height <= 0 || currentW <= 0f || currentH <= 0f) {
            offsetXFloat = targetX
            offsetYFloat = targetY
            offset = IntOffset(targetX.roundToInt(), targetY.roundToInt())
            return
        }

        val originX = (viewportSize.width - currentW) / 2f
        val originY = (viewportSize.height - currentH) / 2f

        val minY = -originY
        val maxY = viewportSize.height - 48f - originY
        val minX = 120f - currentW - originX
        val maxX = viewportSize.width - 120f - originX

        val safeMinX = minOf(minX, maxX)
        val safeMaxX = maxOf(minX, maxX)
        val safeMinY = minOf(minY, maxY)
        val safeMaxY = maxOf(minY, maxY)

        offsetXFloat = targetX.coerceIn(safeMinX, safeMaxX)
        offsetYFloat = targetY.coerceIn(safeMinY, safeMaxY)

        offset = IntOffset(offsetXFloat.roundToInt(), offsetYFloat.roundToInt())
    }

    /**
     * 瞬间复位居中（双击标题栏时触发），并更新缓存中的位移比例为居中零点。
     */
    fun reset() {
        offsetXFloat = 0f
        offsetYFloat = 0f
        offset = IntOffset.Zero
        cacheKey?.let { key ->
            val cached = DialogSizeCacheStore.get(key)
            if (cached != null) {
                DialogSizeCacheStore.put(
                    key,
                    cached.copy(offsetXRatio = 0f, offsetYRatio = 0f)
                )
            }
        }
    }

    /**
     * 清除自定义尺寸并同步移除/重置缓存。
     */
    fun resetSize() {
        customWidthPx = null
        customHeightPx = null
        cacheKey?.let { key ->
            DialogSizeCacheStore.remove(key)
        }
    }
}

/**
 * 记忆可拖拽/可缩放弹窗状态。
 */
@Composable
fun rememberDraggableDialogState(
    resizable: Boolean = false,
    cacheKey: String? = null,
    initialWidth: Dp? = null,
    initialHeight: Dp? = null,
    initialWidthRatio: Float? = null,
    initialHeightRatio: Float? = null,
    minWidth: Dp = 360.dp,
    minHeight: Dp = 260.dp,
    initialOffset: IntOffset = IntOffset.Zero
): DraggableDialogState {
    return remember(cacheKey) {
        DraggableDialogState(
            resizable = resizable,
            cacheKey = cacheKey,
            minWidthDp = minWidth,
            minHeightDp = minHeight,
            initialWidthDp = initialWidth,
            initialHeightDp = initialHeight,
            initialWidthRatio = initialWidthRatio,
            initialHeightRatio = initialHeightRatio,
            initialOffset = initialOffset
        )
    }
}

/**
 * 保持向后兼容的旧版单参数记忆函数。
 */
@Composable
fun rememberDraggableDialogState(
    initialOffset: IntOffset
): DraggableDialogState {
    return rememberDraggableDialogState(
        resizable = false,
        initialOffset = initialOffset
    )
}
