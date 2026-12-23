package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.uiforge.model.ui.UIViewFolder
import com.uiforge.ui.component.AppMenu
import com.uiforge.ui.component.AppMenuItemRow
import com.uiforge.ui.component.AppMenuSectionHeader
import com.uiforge.ui.component.AppMenuTier
import com.uiforge.ui.component.CursorMenuAnchor
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.badgeBackground
import com.uiforge.ui.theme.badgeContent
import com.uiforge.ui.theme.destructiveContent
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * UI Studio 视图逻辑文件夹行组件
 *
 * 支持展开/折叠、拖拽悬停高亮投放目标、光标跟随右键上下文菜单（新建子文件夹/重命名/打开所在文件夹/删除）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UIStudioViewFolderRow(
    folder: UIViewFolder,
    depth: Int,
    itemCount: Int,
    isExpanded: Boolean,
    isDragHovered: Boolean,
    isSystemFolder: Boolean = false,
    leadingIcon: ImageVector? = null,
    isLocked: Boolean = false,
    isSelected: Boolean = false,
    onSelect: ((isCtrlOrCmd: Boolean, isShift: Boolean) -> Unit)? = null,
    onPrepareContextMenu: (() -> Unit)? = null,
    isBatchContext: Boolean = false,
    selectedCount: Int = 0,
    onBatchMoveToFolder: (() -> Unit)? = null,
    onSelectAll: (() -> Unit)? = null,
    onClearSelection: (() -> Unit)? = null,
    onBatchDelete: (() -> Unit)? = null,
    onToggleExpand: () -> Unit,
    onNewSubFolder: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onBoundsChanged: (Rect) -> Unit,
    onRevealInExplorer: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    var showMenu by remember { mutableStateOf(false) }
    var menuAnchorOffset by remember { mutableStateOf(Offset.Zero) }
    var lastCtrlOrCmd by remember { mutableStateOf(false) }
    var lastShift by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                shape = RoundedCornerShape(spacing.small),
                color = if (isDragHovered || isSelected) {
                    MaterialTheme.colorScheme.selectedBackground
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = if (isDragHovered || isSelected) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.selectedBorder)
                } else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(spacing.small))
                    .onGloballyPositioned { coords ->
                        onBoundsChanged(coords.boundsInWindow())
                    }
                    .pointerInput(folder.id) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type == PointerEventType.Press) {
                                    when {
                                        event.buttons.isSecondaryPressed -> {
                                            if (!isSystemFolder) {
                                                menuAnchorOffset = event.changes.firstOrNull()?.position ?: Offset.Zero
                                                onPrepareContextMenu?.invoke()
                                                showMenu = true
                                            }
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
                    .combinedClickable(
                        onClick = {
                            if (onSelect != null) {
                                onSelect(lastCtrlOrCmd, lastShift)
                            } else {
                                onToggleExpand()
                            }
                        },
                        onDoubleClick = if (onSelect != null) onToggleExpand else null
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = spacing.small + spacing.medium * depth, end = spacing.small, top = spacing.extraSmall, bottom = spacing.extraSmall),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(spacing.iconCompactSize)
                            .clickable { onToggleExpand() }
                    )
                    Icon(
                        imageVector = leadingIcon ?: if (isExpanded) Icons.Default.FolderOpen else Icons.Default.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(spacing.iconCompactSize)
                    )
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (isLocked) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(spacing.iconMicroSize)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(spacing.extraSmall),
                        color = MaterialTheme.colorScheme.badgeBackground
                    ) {
                        Text(
                            text = "$itemCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.badgeContent,
                            modifier = Modifier.padding(horizontal = spacing.extraSmall, vertical = 1.dp)
                        )
                    }
                }
            }

            CursorMenuAnchor(anchorOffset = menuAnchorOffset) {
                AppMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    tier = AppMenuTier.COMPACT,
                    offset = DpOffset(0.dp, 0.dp)
                ) {
                    if (!isSystemFolder && isBatchContext && selectedCount > 1) {
                        AppMenuSectionHeader(
                            title = stringResource(Res.string.uistudio_views_selected_count, selectedCount)
                        )
                        AppMenuItemRow(
                            title = stringResource(Res.string.uistudio_views_batch_move_folder, selectedCount),
                            icon = Icons.AutoMirrored.Filled.DriveFileMove,
                            onClick = {
                                showMenu = false
                                onBatchMoveToFolder?.invoke()
                            }
                        )
                        AppMenuItemRow(
                            title = stringResource(Res.string.uistudio_views_select_all),
                            icon = Icons.Default.SelectAll,
                            onClick = {
                                showMenu = false
                                onSelectAll?.invoke()
                            }
                        )
                        AppMenuItemRow(
                            title = stringResource(Res.string.uistudio_views_clear_selection),
                            icon = Icons.Default.Close,
                            onClick = {
                                showMenu = false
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
                                showMenu = false
                                onBatchDelete?.invoke()
                            }
                        )
                    } else {
                        AppMenuItemRow(
                            title = stringResource(Res.string.view_folder_new_sub),
                            icon = Icons.Default.CreateNewFolder,
                            onClick = {
                                showMenu = false
                                onNewSubFolder()
                            }
                        )
                        AppMenuItemRow(
                            title = stringResource(Res.string.view_folder_rename),
                            icon = Icons.Default.DriveFileRenameOutline,
                            onClick = {
                                showMenu = false
                                onRename()
                            }
                        )
                        AppMenuItemRow(
                            title = stringResource(Res.string.view_folder_reveal_explorer),
                            icon = Icons.AutoMirrored.Filled.OpenInNew,
                            onClick = {
                                showMenu = false
                                onRevealInExplorer()
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = spacing.extraSmall, horizontal = spacing.small),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                        )
                        AppMenuItemRow(
                            title = stringResource(Res.string.view_folder_delete),
                            icon = Icons.Default.DeleteOutline,
                            iconTint = MaterialTheme.colorScheme.destructiveContent,
                            textColor = MaterialTheme.colorScheme.destructiveContent,
                            onClick = {
                                showMenu = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}
