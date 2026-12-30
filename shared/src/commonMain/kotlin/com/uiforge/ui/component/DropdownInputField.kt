package com.uiforge.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBorder

/**
 * 全项目统一封装下拉选择器/下拉输入框组件 (DropdownInputField)。
 *
 * 特性：
 * 1. 外观：无浮动标签时呈现工业流线胶囊，有浮动标签时自动适配表单；
 * 2. 动态尺度：高度、间距、图标尺寸与字号 100% 动态取自 [LocalAppSpacing] 与 [MaterialTheme.typography]，
 *    切换桌面紧凑模式与移动端触控模式时自动响应放大/缩小，支持 compactCell 模式适配表格单元格 (32.dp)；
 * 3. 拖拽支持：支持外部拖拽悬停检测与高亮，支持松手释放自动填入/回调；
 * 4. 弹出的下拉菜单 100% 复用项目统一组件 [AppMenu] 与 [AppMenuItemRow]，按候选内容自然宽度动态自适应展开；
 * 5. 通过 `Modifier.matchParentSize()` 精准锚定宿主高度并配合正向微距偏移，确保菜单严格贴紧边缘展开且不遮挡输入框。
 */
@Composable
fun <T> DropdownInputField(
    value: String,
    onValueChange: (String) -> Unit,
    items: List<T>,
    onItemSelected: (T) -> Unit,
    itemLabel: (T) -> String,
    isSelected: (T) -> Boolean = { false },
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    placeholder: String = "",
    leadingIcon: ImageVector? = null,
    itemIcon: ((T) -> ImageVector?)? = null,
    readOnly: Boolean = false,
    enabled: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    showClearButton: Boolean = !readOnly,
    emptyText: String? = null,
    streamlined: Boolean = (label == null),
    shape: Shape = MaterialTheme.shapes.small,
    textStyle: TextStyle? = null,
    maxLines: Int = 1,
    draggedValue: String? = null,
    dragCursorPosition: Offset? = null,
    onDropValue: ((String) -> Unit)? = null,
    compactCell: Boolean = false,
    matchAnchorWidth: Boolean = true,
    itemBadge: ((T) -> String?)? = null,
    onDeleteItem: ((T) -> Unit)? = null,
    canDeleteItem: (T) -> Boolean = { true },
    isError: Boolean = false,
    onEnterConfirm: (() -> Unit)? = null,
    onBlurConfirm: (() -> Unit)? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    trailingExtraContent: (@Composable RowScope.() -> Unit)? = null
) {
    val spacing = LocalAppSpacing.current
    var expanded by remember { mutableStateOf(false) }
    var fieldWidthPx by remember { mutableIntStateOf(0) }
    var cellBounds by remember { mutableStateOf<Rect?>(null) }
    val density = LocalDensity.current
    val hasMenu = items.isNotEmpty() || emptyText != null
    val dropdownButtonWidth = if (compactCell) 24.dp else spacing.iconButtonCompactSize
    val cellHeight = if (compactCell) 32.dp else spacing.inspectorFieldHeight
    val effectiveShape = if (compactCell && shape == MaterialTheme.shapes.small) {
        MaterialTheme.shapes.extraSmall
    } else {
        shape
    }

    val dynamicBodyStyle = if (spacing.isCompact || compactCell) {
        MaterialTheme.typography.bodySmall
    } else {
        MaterialTheme.typography.bodyMedium
    }

    // 外部拖拽悬停检测
    val isHovered = remember(cellBounds, dragCursorPosition, draggedValue) {
        if (cellBounds != null && dragCursorPosition != null && !draggedValue.isNullOrBlank()) {
            cellBounds!!.contains(dragCursorPosition)
        } else {
            false
        }
    }

    // 松手释放赋值检测（当此前悬停，而当前帧松手 dragCursorPosition 或 draggedValue 变为空时触发赋值）
    var wasHovered by remember { mutableStateOf(false) }
    var lastValidDraggedValue by remember { mutableStateOf<String?>(null) }
    if (!draggedValue.isNullOrBlank()) {
        lastValidDraggedValue = draggedValue
    }

    LaunchedEffect(isHovered, dragCursorPosition, draggedValue) {
        if (wasHovered && (dragCursorPosition == null || draggedValue == null)) {
            val dropVal = lastValidDraggedValue ?: draggedValue
            if (!dropVal.isNullOrBlank()) {
                if (onDropValue != null) {
                    onDropValue(dropVal)
                } else {
                    onValueChange(dropVal)
                }
            }
        }
        wasHovered = isHovered
    }

    val cellBorderColor = if (isHovered) {
        MaterialTheme.colorScheme.primary
    } else {
        androidx.compose.ui.graphics.Color.Transparent
    }
    val cellBgColor = if (isHovered) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    } else {
        androidx.compose.ui.graphics.Color.Transparent
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (compactCell) Modifier.height(32.dp) else Modifier)
            .onSizeChanged { fieldWidthPx = it.width }
            .onGloballyPositioned { coords ->
                cellBounds = coords.boundsInWindow()
            }
            .then(
                if (isHovered) {
                    Modifier
                        .clip(effectiveShape)
                        .background(cellBgColor)
                        .border(1.5.dp, cellBorderColor, effectiveShape)
                } else {
                    Modifier
                }
            )
    ) {
        if (streamlined && readOnly) {
            val capsuleShape = if (compactCell) effectiveShape else RoundedCornerShape(spacing.inspectorFieldCornerRadius)
            val contentAlpha = if (enabled) 1f else 0.48f
            val activeTint = if (value.isNotBlank()) {
                MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = contentAlpha)
            }
            val capsuleBg = if (isHovered) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest.copy(
                    alpha = if (enabled) 0.45f else 0.25f
                )
            }
            val capsuleBorder = when {
                isHovered -> MaterialTheme.colorScheme.primary
                expanded && enabled -> MaterialTheme.colorScheme.selectedBorder
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (enabled) 0.35f else 0.2f)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cellHeight)
                    .clip(capsuleShape)
                    .background(capsuleBg)
                    .border(
                        width = if (isHovered) 1.5.dp else if (expanded && enabled) 1.dp else 0.8.dp,
                        color = capsuleBorder,
                        shape = capsuleShape
                    )
                    .clickable(enabled = enabled && hasMenu) { expanded = !expanded }
                    .pointerHoverIcon(if (enabled && hasMenu) PointerIcon.Hand else PointerIcon.Default)
                    .padding(horizontal = if (compactCell) 6.dp else spacing.inspectorFieldPaddingHorizontal)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compactCell) 4.dp else spacing.inspectorControlGap),
                    modifier = Modifier.weight(1f)
                ) {
                    if (leadingIcon != null) {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            tint = activeTint,
                            modifier = Modifier.size(if (compactCell) 14.dp else spacing.inspectorInlineIconSize)
                        )
                    }
                    Text(
                        text = value.ifBlank { placeholder },
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = (textStyle ?: dynamicBodyStyle).copy(
                            color = activeTint
                        )
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showClearButton && value.isNotEmpty() && enabled) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "清除",
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier
                                .size(if (compactCell) 12.dp else spacing.inspectorInlineIconSize)
                                .clickable { onValueChange("") }
                                .pointerHoverIcon(PointerIcon.Hand)
                                .tip("清除已选内容")
                        )
                        Spacer(Modifier.width(if (compactCell) 2.dp else spacing.inspectorControlGap))
                    }
                    if (hasMenu && enabled) {
                        Icon(
                            imageVector = if (expanded) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(if (compactCell) 16.dp else spacing.iconCompactSize)
                        )
                    }
                }
            }
        } else {
            SelectAllOutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (compactCell) Modifier.requiredHeight(32.dp) else Modifier),
                label = label,
                placeholder = if (placeholder.isNotEmpty()) {
                    {
                        Text(
                            text = placeholder,
                            maxLines = 1,
                            style = (textStyle ?: dynamicBodyStyle).copy(
                                color = MaterialTheme.colorScheme.outline
                            )
                        )
                    }
                } else null,
                leadingIcon = if (leadingIcon != null) {
                    {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(if (compactCell) 14.dp else spacing.inspectorInlineIconSize)
                        )
                    }
                } else null,
                readOnly = readOnly,
                enabled = enabled,
                singleLine = maxLines == 1,
                maxLines = maxLines,
                visualTransformation = visualTransformation,
                isError = isError,
                onEnterConfirm = onEnterConfirm,
                onBlurConfirm = onBlurConfirm,
                onFocusChanged = onFocusChanged,
                streamlined = streamlined,
                shape = effectiveShape,
                textStyle = textStyle,
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (showClearButton && value.isNotEmpty()) {
                            IconButton(
                                onClick = { onValueChange("") },
                                modifier = Modifier.size(if (compactCell) 20.dp else spacing.iconButtonMicroSize)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = null,
                                    modifier = Modifier.size(if (compactCell) 12.dp else spacing.inspectorInlineIconSize),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        trailingExtraContent?.invoke(this)
                        if (hasMenu) {
                            Spacer(Modifier.width(dropdownButtonWidth))
                        }
                    }
                }
            )

            if (hasMenu) {
                Box(modifier = Modifier.matchParentSize()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(dropdownButtonWidth)
                            .clickable(enabled = enabled) { expanded = !expanded }
                            .pointerHoverIcon(PointerIcon.Hand),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (expanded) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                            contentDescription = null,
                            modifier = Modifier.size(if (compactCell) 16.dp else spacing.iconStandardSize),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 全项目统一浮层菜单 AppMenu：通过 matchParentSize() 锚定触发控件全高，由 AppMenuPositionProvider 统一接管贴边与左右对齐
        if (hasMenu) {
            val windowInfo = androidx.compose.ui.platform.LocalWindowInfo.current
            val windowWidthDp = with(density) { windowInfo.containerSize.width.toDp() }
            val safeViewportWidth = if (windowWidthDp > 0.dp) windowWidthDp else 800.dp
            val maxAllowedWidth = safeViewportWidth * 0.85f

            val fieldWidthDp = with(density) { fieldWidthPx.toDp() }
            val safeAnchorWidth = if (fieldWidthDp > 0.dp) fieldWidthDp else spacing.dialogAlertWidth / 2

            // 动态测算候选 items 的最大文案自然宽度，作为 desiredContentWidth 传给底层 AppMenu
            val maxEstimatedTextWidthDp = remember(items) {
                if (items.isEmpty()) {
                    0.dp
                } else {
                    items.maxOfOrNull { item ->
                        val labelStr = itemLabel(item)
                        labelStr.fold(0.dp) { acc, ch ->
                            acc + if (ch.code > 127) 14.dp else 8.dp
                        }
                    } ?: 0.dp
                }
            }
            val badgeExtraWidth = if (itemBadge != null) 40.dp else 0.dp
            val deleteExtraWidth = if (onDeleteItem != null) 28.dp else 0.dp
            val estimatedContentWidth = maxEstimatedTextWidthDp + (if (itemIcon != null) 28.dp else 0.dp) + badgeExtraWidth + deleteExtraWidth + 48.dp
            val targetWidthDp = if (matchAnchorWidth) {
                safeAnchorWidth
            } else {
                maxOf(safeAnchorWidth, estimatedContentWidth).coerceIn(safeAnchorWidth, maxAllowedWidth)
            }

            AppMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.matchParentSize(),
                tier = AppMenuTier.COMPACT,
                anchorWidth = targetWidthDp,
                desiredContentWidth = targetWidthDp
            ) {
                if (items.isEmpty()) {
                    AppMenuItemRow(
                        title = emptyText ?: "",
                        onClick = { expanded = false }
                    )
                } else {
                    items.forEach { item ->
                        val showDelete = onDeleteItem != null && canDeleteItem(item)
                        AppMenuItemRow(
                            title = itemLabel(item),
                            icon = itemIcon?.invoke(item),
                            isSelected = isSelected(item),
                            trailingBadge = itemBadge?.invoke(item),
                            trailingAction = if (showDelete) {
                                {
                                    AppIconButton(
                                        onClick = { onDeleteItem(item) },
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "删除记录",
                                        tooltip = "删除此记录",
                                        tier = AppIconButtonTier.MICRO
                                    )
                                }
                            } else null,
                            onClick = {
                                onItemSelected(item)
                                expanded = false
                            }
                        )
                    }
                }
            }
        }
    }
}
