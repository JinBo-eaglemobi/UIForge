package com.uiforge.ui.dialog.archive.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 导出工程视图与素材树形列表管理区域。
 *
 * 提供全选、全不选、全部展开、全部折叠快捷控制，
 * 并以扁平化虚拟列表与平滑滚动条渲染目录树与叶子节点。
 */
@Composable
fun ProjectExportTreeSection(
    roots: List<ProjectExportTreeNode>,
    expandedIds: Set<String>,
    excludedPaths: Set<String>,
    enabled: Boolean,
    onToggleExpand: (nodeId: String) -> Unit,
    onToggleCheck: (node: ProjectExportTreeNode) -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    modifier: Modifier = Modifier,
    titleText: String = stringResource(Res.string.archive_export_tree_title),
    emptyText: String = stringResource(Res.string.archive_export_tree_empty)
) {
    val spacing = LocalAppSpacing.current
    val lazyListState = rememberLazyListState()

    val flattenedRows = remember(roots, expandedIds, excludedPaths) {
        flattenExportTree(roots, expandedIds, excludedPaths)
    }

    val leafSizeMap = remember(roots) {
        val map = mutableMapOf<String, Long>()
        fun collectLeaves(node: ProjectExportTreeNode) {
            if (!node.isDirectory) {
                map[node.relativePath] = node.sizeBytes
            } else {
                node.children.forEach { collectLeaves(it) }
            }
        }
        roots.forEach { collectLeaves(it) }
        map
    }

    val totalCount = leafSizeMap.size
    val selectedCount = remember(leafSizeMap, excludedPaths) {
        leafSizeMap.keys.count { it !in excludedPaths }
    }
    val selectedBytes = remember(leafSizeMap, excludedPaths) {
        leafSizeMap.entries.sumOf { (path, size) ->
            if (path !in excludedPaths) size else 0L
        }
    }

    Column(
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = spacing.extraSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(spacing.small))
                Text(
                    text = stringResource(
                        Res.string.archive_export_tree_summary,
                        selectedCount,
                        totalCount,
                        formatExportBytes(selectedBytes)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
            ) {
                AppButton(
                    onClick = onSelectAll,
                    text = stringResource(Res.string.archive_export_select_all),
                    tier = AppButtonTier.COMPACT,
                    variant = AppButtonVariant.GHOST,
                    enabled = enabled && totalCount > 0,
                    tooltip = stringResource(Res.string.archive_export_select_all)
                )
                AppButton(
                    onClick = onDeselectAll,
                    text = stringResource(Res.string.archive_export_deselect_all),
                    tier = AppButtonTier.COMPACT,
                    variant = AppButtonVariant.GHOST,
                    enabled = enabled && totalCount > 0,
                    tooltip = stringResource(Res.string.archive_export_deselect_all)
                )
                AppIconButton(
                    onClick = onExpandAll,
                    imageVector = Icons.Default.UnfoldMore,
                    tier = AppIconButtonTier.COMPACT,
                    variant = AppIconButtonVariant.GHOST,
                    enabled = enabled && roots.isNotEmpty(),
                    tooltip = stringResource(Res.string.archive_export_expand_all)
                )
                AppIconButton(
                    onClick = onCollapseAll,
                    imageVector = Icons.Default.UnfoldLess,
                    tier = AppIconButtonTier.COMPACT,
                    variant = AppIconButtonVariant.GHOST,
                    enabled = enabled && roots.isNotEmpty(),
                    tooltip = stringResource(Res.string.archive_export_collapse_all)
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = spacing.dialogListMaxHeight)
                    .padding(vertical = spacing.extraSmall)
            ) {
                if (flattenedRows.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.large),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = emptyText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                } else {
                    LazyColumn(
                        state = lazyListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = spacing.small)
                    ) {
                        items(
                            items = flattenedRows,
                            key = { it.node.id }
                        ) { row ->
                            ProjectExportTreeRow(
                                row = row,
                                enabled = enabled,
                                onToggleExpand = onToggleExpand,
                                onToggleCheck = onToggleCheck
                            )
                        }
                    }

                    VerticalScrollbarAdapter(
                        scrollState = lazyListState,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                    )
                }
            }
        }
    }
}
