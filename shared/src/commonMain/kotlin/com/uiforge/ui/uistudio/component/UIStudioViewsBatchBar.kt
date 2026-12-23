package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.uistudio_views_batch_delete
import uiforge.composeapp.generated.resources.uistudio_views_batch_move_folder
import uiforge.composeapp.generated.resources.uistudio_views_batch_open_tabs
import uiforge.composeapp.generated.resources.uistudio_views_clear_selection
import uiforge.composeapp.generated.resources.uistudio_views_select_all
import uiforge.composeapp.generated.resources.uistudio_views_selected_count

/**
 * UI Studio 视图多选批量操作条组件。
 *
 * 当在视图面板中多选视图（selectedCount > 1）时原位替换搜索框展示，
 * 提供已选数量提示、批量在标签页打开、批量移动至文件夹、全选、清空选择以及批量删除入口。
 *
 * @param selectedCount 当前选中的视图数量
 * @param onOpenTabs 批量打开标签页回调
 * @param onMoveToFolder 触发批量移动至文件夹弹窗回调
 * @param onSelectAll 全选当前可见视图回调
 * @param onClearSelection 清空选择回调
 * @param onDeleteSelected 触发批量删除二次确认回调
 * @param modifier 外部修饰符
 */
@Composable
fun UIStudioViewsBatchBar(
    selectedCount: Int,
    canOpenTabs: Boolean = true,
    onOpenTabs: () -> Unit,
    onMoveToFolder: () -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onDeleteSelected: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val dynamicBadgeStyle = if (spacing.isCompact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium

    Surface(
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.selectedBackground,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.selectedBorder),
        tonalElevation = spacing.inspectorFieldPaddingVertical,
        modifier = modifier
            .fillMaxWidth()
            .height(spacing.searchFieldHeight)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = spacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // 左侧已选数量徽章
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.inspectorControlGap)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(spacing.inspectorInlineIconSize)
                )
                Text(
                    text = stringResource(Res.string.uistudio_views_selected_count, selectedCount),
                    style = dynamicBadgeStyle.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 右侧操作按钮组
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
            ) {
                // 批量在标签页中打开
                AppIconButton(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    onClick = onOpenTabs,
                    enabled = canOpenTabs,
                    tier = AppIconButtonTier.MICRO,
                    variant = AppIconButtonVariant.GHOST,
                    tooltip = stringResource(Res.string.uistudio_views_batch_open_tabs, selectedCount)
                )

                // 批量移动至文件夹
                AppIconButton(
                    imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                    onClick = onMoveToFolder,
                    tier = AppIconButtonTier.MICRO,
                    variant = AppIconButtonVariant.GHOST,
                    tooltip = stringResource(Res.string.uistudio_views_batch_move_folder, selectedCount)
                )

                // 全选
                AppIconButton(
                    imageVector = Icons.Default.SelectAll,
                    onClick = onSelectAll,
                    tier = AppIconButtonTier.MICRO,
                    variant = AppIconButtonVariant.GHOST,
                    tooltip = stringResource(Res.string.uistudio_views_select_all)
                )

                // 清空选择
                AppIconButton(
                    imageVector = Icons.Default.Close,
                    onClick = onClearSelection,
                    tier = AppIconButtonTier.MICRO,
                    variant = AppIconButtonVariant.GHOST,
                    tooltip = stringResource(Res.string.uistudio_views_clear_selection)
                )

                // 批量删除
                AppIconButton(
                    imageVector = Icons.Default.DeleteOutline,
                    onClick = onDeleteSelected,
                    tier = AppIconButtonTier.MICRO,
                    variant = AppIconButtonVariant.FILLED_TONAL,
                    tint = MaterialTheme.colorScheme.error,
                    tooltip = stringResource(Res.string.uistudio_views_batch_delete, selectedCount)
                )
            }
        }
    }
}
