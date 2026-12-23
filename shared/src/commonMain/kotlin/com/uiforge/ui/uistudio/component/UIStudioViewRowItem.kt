package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.ViewQuilt
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppMenu
import com.uiforge.ui.component.AppMenuItemRow
import com.uiforge.ui.component.AppMenuSectionHeader
import com.uiforge.ui.component.AppMenuTier
import com.uiforge.ui.component.CursorMenuAnchor
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.badgeBackground
import com.uiforge.ui.theme.badgeContent
import com.uiforge.ui.theme.destructiveContent
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.uistudio.UIStudioViewModel
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * UI Studio 单个视图列表行组件。
 *
 * 支持左键单击切换/多选（Ctrl/Shift）、双击打开独立视口标签、拖拽至文件夹（含多选批量拖拽）、
 * 光标跟随上下文菜单（PC 端鼠标右键 / 移动端长按，支持单选与多选批量菜单）、快捷重命名与删除。
 *
 * @param page 当前视图页面数据
 * @param isSelected 当前是否处于选中高亮状态
 * @param canDelete 当前视图是否允许被删除（总视图数 > 1）
 * @param viewModel UI Studio 核心 ViewModel
 * @param templateRepo 模板仓储
 * @param depth 当前树形缩进深度
 * @param onSelect 自定义多选点击回调（Ctrl/Shift 修饰键透传）
 * @param onPrepareContextMenu 右键/长按触发前准备选中态回调
 * @param onBatchMoveToFolder 多选批量移动至文件夹回调
 * @param onSelectAll 全选当前可见视图回调
 * @param onClearSelection 清空多选回调
 * @param onBatchDelete 批量删除回调
 * @param isActiveView 当前是否为画布活跃展示视图
 * @param modifier 外部修饰符
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UIStudioViewRowItem(
    page: UIStudioPage,
    isSelected: Boolean,
    canDelete: Boolean,
    viewModel: UIStudioViewModel,
    templateRepo: TemplateRepository,
    depth: Int = 0,
    selectedCount: Int = viewModel.state.selectedViewIds.size,
    isBatchContext: Boolean = selectedCount > 1 && page.id in viewModel.state.selectedViewIds,
    onSelect: ((isCtrlOrCmd: Boolean, isShift: Boolean) -> Unit)? = null,
    onPrepareContextMenu: (() -> Unit)? = null,
    onBatchMoveToFolder: (() -> Unit)? = null,
    onSelectAll: (() -> Unit)? = null,
    onClearSelection: (() -> Unit)? = null,
    onBatchDelete: (() -> Unit)? = null,
    isActiveView: Boolean = page.id == viewModel.state.currentViewId,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val state = viewModel.state
    val dynamicTitleStyle = if (spacing.isCompact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge
    val dynamicBadgeStyle = MaterialTheme.typography.labelSmall
    var showContextMenu by remember { mutableStateOf(false) }
    var menuAnchorOffset by remember { mutableStateOf(Offset.Zero) }
    var lastCtrlOrCmd by remember { mutableStateOf(false) }
    var lastShift by remember { mutableStateOf(false) }
    var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val isBeingDragged = state.draggedPageId == page.id || page.id in state.draggedPageIds

    Box(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Surface(
                    shape = AppShapes.small,
                    color = when {
                        isBeingDragged -> MaterialTheme.colorScheme.selectedBackground.copy(alpha = 0.5f)
                        isSelected -> MaterialTheme.colorScheme.selectedBackground
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    },
                    border = if (isSelected || isBeingDragged) BorderStroke(1.dp, MaterialTheme.colorScheme.selectedBorder) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (isBeingDragged) 0.45f else 1f)
                        .clip(AppShapes.small)
                        .onGloballyPositioned { rowCoords = it }
                        // 1. PointerEventPass.Initial：捕获鼠标右键坐标定位及左键修饰键状态
                        .pointerInput(page.id) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.type == PointerEventType.Press) {
                                        when {
                                            event.buttons.isSecondaryPressed -> {
                                                menuAnchorOffset = event.changes.firstOrNull()?.position ?: Offset.Zero
                                                if (onPrepareContextMenu != null) {
                                                    onPrepareContextMenu()
                                                } else {
                                                    viewModel.pageManager.ensureViewSelectedForContextMenu(page.id)
                                                }
                                                showContextMenu = true
                                            }
                                            event.buttons.isPrimaryPressed -> {
                                                lastCtrlOrCmd = event.keyboardModifiers.isCtrlPressed || event.keyboardModifiers.isMetaPressed
                                                lastShift = event.keyboardModifiers.isShiftPressed
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        // 2. 单击多选 / 双击打开标签页 / 长按触发上下文菜单
                        .combinedClickable(
                            onClick = {
                                if (onSelect != null) {
                                    onSelect(lastCtrlOrCmd, lastShift)
                                } else {
                                    viewModel.pageManager.selectView(page.id)
                                }
                            },
                            onDoubleClick = {
                                viewModel.pageManager.openViewTab(page.id)
                                viewModel.viewport.ensureLeftPreviewVisible()
                            },
                            onLongClick = {
                                menuAnchorOffset = Offset.Zero
                                if (onPrepareContextMenu != null) {
                                    onPrepareContextMenu()
                                } else {
                                    viewModel.pageManager.ensureViewSelectedForContextMenu(page.id)
                                }
                                showContextMenu = true
                            }
                        )
                        // 3. 拖拽至文件夹或根目录（支持多选批量拖拽）
                        .pointerInput(page.id) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (!down.pressed) return@awaitEachGesture
                                if (currentEvent.buttons.isSecondaryPressed) return@awaitEachGesture

                                var isDragging = false
                                var totalDistance = 0f

                                try {
                                    drag(down.id) { change ->
                                        val dragAmount = change.positionChange()
                                        totalDistance += dragAmount.getDistance()
                                        if (!isDragging && totalDistance > 6f) {
                                            isDragging = true
                                            val liveSelectedIds = viewModel.state.selectedViewIds
                                            if (page.id in liveSelectedIds && liveSelectedIds.size > 1) {
                                                viewModel.pageManager.setDraggedPages(page.id, liveSelectedIds)
                                            } else {
                                                viewModel.pageManager.setDraggedPages(page.id, setOf(page.id))
                                            }
                                        }
                                        if (isDragging) {
                                            rowCoords?.takeIf { it.isAttached }?.localToWindow(change.position)?.let { winPos ->
                                                viewModel.viewport.updateDragCursorPosition(winPos)
                                            }
                                            change.consume()
                                        }
                                    }
                                } finally {
                                    if (isDragging) {
                                        viewModel.pageManager.setDraggedPages(null)
                                        viewModel.viewport.updateDragCursorPosition(null)
                                    }
                                }
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = spacing.small + spacing.medium * depth, end = spacing.small, top = spacing.extraSmall, bottom = spacing.extraSmall),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                        ) {
                            Spacer(modifier = Modifier.width(spacing.iconCompactSize))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ViewQuilt,
                                contentDescription = null,
                                tint = if (isActiveView || isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(spacing.inspectorInlineIconSize)
                            )
                            Text(
                                text = page.displayName,
                                style = dynamicTitleStyle,
                                fontWeight = when {
                                    isActiveView -> FontWeight.Bold
                                    isSelected -> FontWeight.Medium
                                    else -> FontWeight.Normal
                                },
                                color = if (isActiveView || isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Surface(
                                shape = AppShapes.extraSmall,
                                color = MaterialTheme.colorScheme.badgeBackground
                            ) {
                                Text(
                                    text = "${page.blocks.size}",
                                    style = dynamicBadgeStyle,
                                    color = MaterialTheme.colorScheme.badgeContent,
                                    modifier = Modifier.padding(horizontal = spacing.extraSmall, vertical = 1.dp)
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                        ) {
                            AppIconButton(
                                imageVector = Icons.Default.Edit,
                                onClick = { viewModel.canvasEditor.startRenameView(page) },
                                tier = AppIconButtonTier.MICRO,
                                tooltip = stringResource(Res.string.view_row_rename_tip),
                                tint = if (isActiveView || isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )

                            if (canDelete) {
                                var isDeleteHovered by remember { mutableStateOf(false) }
                                AppIconButton(
                                    imageVector = Icons.Default.DeleteOutline,
                                    onClick = { viewModel.pageManager.requestDeleteView(page) },
                                    tier = AppIconButtonTier.MICRO,
                                    tooltip = stringResource(Res.string.view_row_delete_tip),
                                    tint = if (isDeleteHovered) {
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.9f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                    },
                                    modifier = Modifier.pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                when (event.type) {
                                                    PointerEventType.Enter -> isDeleteHovered = true
                                                    PointerEventType.Exit -> isDeleteHovered = false
                                                }
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // 光标跟随上下文菜单（PC 鼠标右键 / 移动端长按）
                CursorMenuAnchor(anchorOffset = menuAnchorOffset) {
                    AppMenu(
                        expanded = showContextMenu,
                        onDismissRequest = { showContextMenu = false },
                        tier = AppMenuTier.COMPACT,
                        offset = DpOffset(0.dp, 0.dp)
                    ) {
                        if (isBatchContext) {
                            AppMenuSectionHeader(
                                title = stringResource(Res.string.uistudio_views_selected_count, selectedCount)
                            )
                            if (state.selectedViewIds.isNotEmpty()) {
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_views_batch_open_tabs, state.selectedViewIds.size),
                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                    onClick = {
                                        showContextMenu = false
                                        viewModel.pageManager.openViewTabs(state.selectedViewIds)
                                    }
                                )
                            }
                            AppMenuItemRow(
                                title = stringResource(Res.string.uistudio_views_batch_move_folder, selectedCount),
                                icon = Icons.AutoMirrored.Filled.DriveFileMove,
                                onClick = {
                                    showContextMenu = false
                                    onBatchMoveToFolder?.invoke()
                                }
                            )
                            AppMenuItemRow(
                                title = stringResource(Res.string.uistudio_views_select_all),
                                icon = Icons.Default.SelectAll,
                                onClick = {
                                    showContextMenu = false
                                    onSelectAll?.invoke()
                                }
                            )
                            AppMenuItemRow(
                                title = stringResource(Res.string.uistudio_views_clear_selection),
                                icon = Icons.Default.Close,
                                onClick = {
                                    showContextMenu = false
                                    onClearSelection?.invoke()
                                }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = spacing.extraSmall, horizontal = spacing.small),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                            )
                            AppMenuItemRow(
                                title = stringResource(Res.string.uistudio_views_batch_delete, selectedCount),
                                icon = Icons.Default.DeleteOutline,
                                iconTint = MaterialTheme.colorScheme.error,
                                textColor = MaterialTheme.colorScheme.error,
                                onClick = {
                                    showContextMenu = false
                                    if (onBatchDelete != null) {
                                        onBatchDelete()
                                    } else {
                                        viewModel.pageManager.requestDeleteViews(state.selectedViewIds)
                                    }
                                }
                            )
                        } else {
                            AppMenuItemRow(
                                title = stringResource(Res.string.view_menu_switch),
                                icon = Icons.Default.Layers,
                                onClick = {
                                    showContextMenu = false
                                    viewModel.pageManager.selectView(page.id)
                                }
                            )
                            AppMenuItemRow(
                                title = stringResource(Res.string.view_menu_rename),
                                icon = Icons.Default.Edit,
                                onClick = {
                                    showContextMenu = false
                                    viewModel.canvasEditor.startRenameView(page)
                                }
                            )
                            AppMenuItemRow(
                                title = stringResource(Res.string.view_menu_duplicate),
                                icon = Icons.Default.ContentCopy,
                                onClick = {
                                    showContextMenu = false
                                    viewModel.pageManager.duplicateView(page, templateRepo)
                                }
                            )
                            AppMenuItemRow(
                                title = stringResource(Res.string.view_menu_insert_instance),
                                icon = Icons.Default.AddBox,
                                onClick = {
                                    showContextMenu = false
                                    viewModel.canvasEditor.insertPageInstance(page.id, templateRepo)
                                }
                            )
                            AppMenuItemRow(
                                title = stringResource(Res.string.view_menu_open_folder),
                                icon = Icons.AutoMirrored.Filled.OpenInNew,
                                onClick = {
                                    showContextMenu = false
                                    viewModel.pageManager.revealPageInExplorer(page.id)
                                }
                            )
                            if (canDelete) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = spacing.extraSmall, horizontal = spacing.small),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.view_menu_delete),
                                    icon = Icons.Default.DeleteOutline,
                                    iconTint = MaterialTheme.colorScheme.destructiveContent,
                                    textColor = MaterialTheme.colorScheme.destructiveContent,
                                    onClick = {
                                        showContextMenu = false
                                        viewModel.pageManager.requestDeleteView(page)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
