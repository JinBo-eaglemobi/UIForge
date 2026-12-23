package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.model.ui.UIViewFolder
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.uistudio_common_cancel
import uiforge.composeapp.generated.resources.uistudio_views_move_target
import uiforge.composeapp.generated.resources.uistudio_views_move_title
import uiforge.composeapp.generated.resources.uistudio_views_root_folder

/**
 * UI Studio 批量移动视图至目标文件夹选择弹窗。
 *
 * 按逻辑文件夹树层级顺序（含缩进）展示可选目标文件夹及根目录选项，
 * 支持长列表平滑滚动，点击任意目标即触发移动回调。
 *
 * @param selectedCount 当前待移动的选中视图数量
 * @param folders 工程内的全部视图逻辑文件夹列表
 * @param onSelectFolder 选中目标文件夹回调（null 表示移至根目录）
 * @param onDismiss 关闭/取消弹窗回调
 */
@Composable
fun UIStudioViewsBatchMoveDialog(
    selectedCount: Int,
    folders: List<UIViewFolder>,
    disabledFolderIds: Set<String> = emptySet(),
    onSelectFolder: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val spacing = LocalAppSpacing.current
    val flattenedFolders = remember(folders) { flattenFoldersInTreeOrder(folders) }
    val listState = rememberLazyListState()

    AppDraggableAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.width(spacing.dialogAlertWidth),
        title = {
            Text(
                text = stringResource(Res.string.uistudio_views_move_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = spacing.extraSmall),
                verticalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Text(
                    text = stringResource(Res.string.uistudio_views_move_target, selectedCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = spacing.codeBlockShortMaxHeight)
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = if (listState.canScrollForward || listState.canScrollBackward) spacing.formRowSpacing else 0.dp),
                        verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
                    ) {
                        // 根目录选项
                        item(key = "__root__") {
                            Surface(
                                shape = AppShapes.medium,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectFolder(null) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.formRowSpacing)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Folder,
                                        contentDescription = null,
                                        modifier = Modifier.size(spacing.iconStandardSize),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.width(spacing.small))
                                    Text(
                                        text = stringResource(Res.string.uistudio_views_root_folder),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        // 按树形层级缩进展示全部文件夹选项
                        items(flattenedFolders, key = { it.first.id }) { (folder, depth) ->
                            val isDisabled = folder.id in disabledFolderIds
                            Surface(
                                shape = AppShapes.medium,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (isDisabled) 0.4f else 1f)
                                    .clickable(enabled = !isDisabled) { onSelectFolder(folder.id) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(
                                        start = spacing.medium + spacing.medium * depth,
                                        end = spacing.medium,
                                        top = spacing.formRowSpacing,
                                        bottom = spacing.formRowSpacing
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Folder,
                                        contentDescription = null,
                                        modifier = Modifier.size(spacing.iconStandardSize),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.width(spacing.small))
                                    Text(
                                        text = folder.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    if (listState.canScrollForward || listState.canScrollBackward) {
                        VerticalScrollbarAdapter(
                            scrollState = listState,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            AppButton(
                text = stringResource(Res.string.uistudio_common_cancel),
                onClick = onDismiss,
                tier = AppButtonTier.COMPACT,
                variant = AppButtonVariant.GHOST
            )
        }
    )
}

/**
 * 将扁平的视图文件夹列表按父子层级展开为带深度的前序遍历列表。
 */
private fun flattenFoldersInTreeOrder(folders: List<UIViewFolder>): List<Pair<UIViewFolder, Int>> {
    val folderIds = folders.map { it.id }.toSet()
    val result = mutableListOf<Pair<UIViewFolder, Int>>()
    val visited = mutableSetOf<String>()

    fun appendChildren(parentId: String?, depth: Int) {
        folders.filter { it.parentId == parentId }.forEach { folder ->
            if (visited.add(folder.id)) {
                result.add(folder to depth)
                appendChildren(folder.id, depth + 1)
            }
        }
    }

    appendChildren(parentId = null, depth = 0)
    // 兜底收录父引用缺失的孤儿文件夹，避免数据异常时漏展示
    folders.filter { it.parentId != null && it.parentId !in folderIds }.forEach { orphan ->
        if (visited.add(orphan.id)) {
            result.add(orphan to 0)
            appendChildren(orphan.id, depth = 1)
        }
    }
    return result
}
