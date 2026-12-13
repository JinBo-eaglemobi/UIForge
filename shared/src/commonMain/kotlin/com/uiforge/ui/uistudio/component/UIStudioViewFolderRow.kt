package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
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
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.uiforge.extend.contextMenuClickableAt
import com.uiforge.model.ui.UIViewFolder
import com.uiforge.ui.component.AppMenu
import com.uiforge.ui.component.AppMenuItemRow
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

    Box(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.extraLarge * depth)
        ) {
            Surface(
                shape = RoundedCornerShape(spacing.small),
                color = if (isDragHovered) {
                    MaterialTheme.colorScheme.selectedBackground
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = if (isDragHovered) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.selectedBorder)
                } else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(spacing.small))
                    .onGloballyPositioned { coords ->
                        onBoundsChanged(coords.boundsInWindow())
                    }
                    .contextMenuClickableAt(
                        onClick = onToggleExpand,
                        onContextMenu = { pos ->
                            if (!isSystemFolder) {
                                menuAnchorOffset = pos
                                showMenu = true
                            }
                        }
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(spacing.iconCompactSize)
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
