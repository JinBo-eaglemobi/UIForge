package com.uiforge.ui.component

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import com.uiforge.ResizeHorizontalIcon
import com.uiforge.getCurrentTimeMillis
import com.uiforge.ui.theme.LocalAppSpacing

/**
 * 属性面板数值拖拽 / 滑块调节的事务生命周期钩子：(onBegin, onCommit)。
 * 当外层提供此 CompositionLocal 时，水平拖拽改值或滑块拖动期间仅触发一次 onBegin 与一次 onCommit。
 */
val LocalPropertyEditTransaction = compositionLocalOf<Pair<(() -> Unit), (() -> Unit)>?> { null }

/**
 * 带有数值校验与空值处理的数字输入框组件：
 * 1. 当用户清空输入框时，内部自动回传 "0" 以确保数值逻辑不崩溃，但 UI 层可暂存空状态以便于修改。
 * 2. 如果输入框丢失了焦点，并且当前处于空值或无效状态，则默认恢复到之前有效的值。
 * 3. 对整数形如 12.0 进行显示精简为 12。
 * 4. 支持滚轮加减与左右拖拽加减数值。
 */
@Composable
fun NumberOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    prefixTag: String? = null,
    singleLine: Boolean = true,
    isFloat: Boolean = true,
    step: Float = 1f,
    minVal: Float? = null,
    maxVal: Float? = null,
    range: ClosedFloatingPointRange<Float>? = null,
    enabled: Boolean = true,
    contentPadding: PaddingValues? = null,
    onEnterConfirm: (() -> Unit)? = null,
    onDragStart: (() -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null
) {
    val spacing = LocalAppSpacing.current
    val dynamicTagStyle = if (spacing.isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
    val effectiveMinVal = range?.start ?: minVal
    val effectiveMaxVal = range?.endInclusive ?: maxVal

    var localText by remember { mutableStateOf(normalizeNumberString(value, isFloat, effectiveMinVal, effectiveMaxVal)) }
    var focusInitialValue by remember { mutableStateOf(value) }
    var isFocused by remember { mutableStateOf(false) }
    var isDraggingState by remember { mutableStateOf(false) }
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val localTx = LocalPropertyEditTransaction.current
    val currentOnDragStart by rememberUpdatedState(onDragStart ?: localTx?.first)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd ?: localTx?.second)

    LaunchedEffect(value) {
        if (!isFocused && !isDraggingState) {
            localText = normalizeNumberString(value, isFloat, effectiveMinVal, effectiveMaxVal)
        }
    }

    val focusRequester = remember { FocusRequester() }
    val windowInfo = LocalWindowInfo.current
    var componentWindowOffset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                componentWindowOffset = coords.positionInWindow()
            }
            .then(
            if (enabled) {
                Modifier.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            if (event.type == PointerEventType.Scroll) {
                                event.changes.firstOrNull()?.let { change ->
                                    val scrollDelta = change.scrollDelta.y
                                    if (scrollDelta != 0f) {
                                        change.consume()
                                        val scrollDir = if (scrollDelta > 0) -1 else 1 // 滚轮向后（下）是减，向前（上）是加
                                        val formatted = if (isFloat) {
                                            val currentVal = localText.toFloatOrNull() ?: 0f
                                            var newVal = currentVal + scrollDir * step
                                            if (effectiveMinVal != null) newVal = maxOf(effectiveMinVal, newVal)
                                            if (effectiveMaxVal != null) newVal = minOf(effectiveMaxVal, newVal)
                                            normalizeNumberString(newVal.toString(), isFloat = true, effectiveMinVal, effectiveMaxVal)
                                        } else {
                                            val currentVal = localText.toIntOrNull() ?: 0
                                            val intStep = kotlin.math.round(step).toInt().coerceAtLeast(1)
                                            var newVal = currentVal + scrollDir * intStep
                                            if (effectiveMinVal != null) newVal = maxOf(effectiveMinVal.toInt(), newVal)
                                            if (effectiveMaxVal != null) newVal = minOf(effectiveMaxVal.toInt(), newVal)
                                            newVal.toString()
                                        }
                                        localText = formatted
                                        currentOnValueChange(formatted)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Modifier
            }
        )
    ) {
        SelectAllOutlinedTextField(
            value = localText,
            onValueChange = { input ->
                if (input.isEmpty()) {
                    localText = input
                    onValueChange(if (effectiveMinVal != null && effectiveMinVal > 0f) effectiveMinVal.toString() else "0")
                } else if (input == "-" || (isFloat && (input == "." || input == "-."))) {
                    localText = input
                    onValueChange(if (effectiveMinVal != null && effectiveMinVal > 0f) effectiveMinVal.toString() else "0")
                } else {
                    val isValid = if (isFloat) input.toFloatOrNull() != null else input.toIntOrNull() != null
                    if (isValid || (isFloat && input.endsWith(".") && input.count { it == '.' } == 1)) {
                        localText = input
                        if (isValid) {
                            onValueChange(input)
                        }
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { focusState ->
                    if (focusState.isFocused) {
                        isFocused = true
                        focusInitialValue = localText
                    } else if (isFocused) {
                        isFocused = false
                        val isValid = if (isFloat) localText.toFloatOrNull() != null else localText.toIntOrNull() != null
                        if (!isValid) {
                            val fallback = normalizeNumberString(focusInitialValue, isFloat, effectiveMinVal, effectiveMaxVal)
                            localText = fallback
                            currentOnValueChange(fallback)
                        } else {
                            val normalized = normalizeNumberString(localText, isFloat, effectiveMinVal, effectiveMaxVal)
                            localText = normalized
                            currentOnValueChange(normalized)
                        }
                    }
                },
            label = label,
            leadingIcon = if (!prefixTag.isNullOrBlank()) {
                {
                    Text(
                        text = prefixTag,
                        maxLines = 1,
                        softWrap = false,
                        style = dynamicTagStyle.copy(
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            } else null,
            singleLine = singleLine,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            enabled = enabled,
            contentPadding = contentPadding,
            onEnterConfirm = onEnterConfirm
        )

        // 当没有焦点且启用时，覆盖一个透明层来拦截 Hover 和 Drag
        if (!isFocused && enabled) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerHoverIcon(ResizeHorizontalIcon)
                    .pointerInput(isFloat, enabled, step, effectiveMinVal, effectiveMaxVal) {
                        awaitEachGesture {
                            // 1. 等待按下事件，并立即消费以防止底层文本框瞬间获焦
                            val down = awaitFirstDown()
                            down.consume()

                            val startTime = getCurrentTimeMillis()
                            val startPosition = down.position
                            val startGlobalX = componentWindowOffset.x + startPosition.x
                            val startVal = if (isFloat) {
                                localText.toFloatOrNull() ?: 0f
                            } else {
                                (localText.toIntOrNull() ?: 0).toFloat()
                            }
                            var isDragging = false
                            val currentPointerId = down.id

                            // 2. 循环处理直到指针释放或手势结束（确保拖拽取消/释放时必然收口事务）
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == currentPointerId } ?: break

                                    if (change.pressed) {
                                        val currentPosition = change.position
                                        val dragDistanceX = currentPosition.x - startPosition.x
                                        val totalDistance = kotlin.math.abs(dragDistanceX)

                                        if (!isDragging) {
                                            // 判定拖拽的阈值为 8 像素
                                            if (totalDistance > 8f) {
                                                isDragging = true
                                                isDraggingState = true
                                                currentOnDragStart?.invoke()
                                            }
                                        }

                                        if (isDragging) {
                                            // 处于拖拽状态，消费当前事件，按绝对比例自适应动态计算当前值
                                            change.consume()
                                            val currentGlobalX = componentWindowOffset.x + currentPosition.x
                                            val windowWidth = windowInfo.containerSize.width.toFloat().takeIf { it > 0f } ?: 1920f

                                            val newVal: Float = if (currentGlobalX < startGlobalX) {
                                                // 往左拖拽：距离屏幕左边剩余 20% 时绝对归零（或达到最小值），按比例自适应动态计算
                                                val leftZeroBoundary = windowWidth * 0.2f
                                                val rawDistance = startGlobalX - leftZeroBoundary
                                                val distanceToZero = if (rawDistance > 0f) rawDistance.coerceAtLeast(50f) else 100f
                                                val ratio = (startGlobalX - currentGlobalX) / distanceToZero
                                                val targetMin = effectiveMinVal ?: 0f

                                                if (currentGlobalX <= leftZeroBoundary || ratio >= 1.0f) {
                                                    targetMin
                                                } else {
                                                    val boundedRatio = ratio.coerceIn(0f, 1f)
                                                    val calculated = startVal - (startVal - targetMin) * boundedRatio
                                                    var v = if (effectiveMinVal != null) maxOf(effectiveMinVal, calculated) else calculated
                                                    if (effectiveMaxVal != null) v = minOf(effectiveMaxVal, v)
                                                    v
                                                }
                                            } else {
                                                // 往右拖拽：按平滑比例增加
                                                val deltaX = currentGlobalX - startGlobalX
                                                var v = startVal + (deltaX / 10f) * step
                                                if (effectiveMaxVal != null) v = minOf(effectiveMaxVal, v)
                                                if (effectiveMinVal != null) v = maxOf(effectiveMinVal, v)
                                                v
                                            }

                                            val formatted = if (isFloat) {
                                                normalizeNumberString(newVal.toString(), isFloat = true, effectiveMinVal, effectiveMaxVal)
                                            } else {
                                                val intVal = kotlin.math.round(newVal).toInt()
                                                val boundedInt = intVal
                                                    .let { if (effectiveMinVal != null) maxOf(effectiveMinVal.toInt(), it) else it }
                                                    .let { if (effectiveMaxVal != null) minOf(effectiveMaxVal.toInt(), it) else it }
                                                boundedInt.toString()
                                            }

                                            if (formatted != localText) {
                                                localText = formatted
                                                currentOnValueChange(formatted)
                                            }
                                        }
                                    } else {
                                        // 3. 指针松开
                                        change.consume()

                                        val duration = getCurrentTimeMillis() - startTime
                                        val finalDistance = (change.position - startPosition).getDistance()

                                        // 如果用户没有进行有效的滑动拖拽，且属于正常的轻点（时间小于 300ms 或距离小于 8 像素），则让输入框获得焦点
                                        if (!isDragging && duration < 300L && finalDistance < 8f) {
                                            focusRequester.requestFocus()
                                        }
                                        break
                                    }
                                }
                            } finally {
                                if (isDragging) {
                                    focusInitialValue = localText
                                    isDraggingState = false
                                    currentOnDragEnd?.invoke()
                                    isDragging = false
                                } else {
                                    isDraggingState = false
                                }
                            }
                        }
                    }
            )
        }
    }
}

private fun normalizeNumberString(
    input: String,
    isFloat: Boolean,
    minVal: Float? = null,
    maxVal: Float? = null
): String {
    if (isFloat) {
        var f = input.toFloatOrNull() ?: return input
        if (minVal != null) f = maxOf(minVal, f)
        if (maxVal != null) f = minOf(maxVal, f)
        // 浮点数保留合理精度（如果是 0~1 的缩放保留最多 2 位有效小数，避免 0.10000002 浮点累加误差）
        val rounded = (kotlin.math.round(f * 100f) / 100f)
        val i = rounded.toInt()
        return if (rounded == i.toFloat()) i.toString() else rounded.toString()
    } else {
        var i = input.toIntOrNull() ?: return input
        if (minVal != null) i = maxOf(minVal.toInt(), i)
        if (maxVal != null) i = minOf(maxVal.toInt(), i)
        return i.toString()
    }
}
