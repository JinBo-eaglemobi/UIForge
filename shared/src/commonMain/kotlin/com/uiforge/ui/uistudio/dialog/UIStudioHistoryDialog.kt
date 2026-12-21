package com.uiforge.ui.uistudio.dialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.draggableDialogHandle
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import com.uiforge.formatTimestamp
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.uistudio.UIStudioHistoryEntry
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.uistudio_common_close
import uiforge.composeapp.generated.resources.uistudio_history_click_restore
import uiforge.composeapp.generated.resources.uistudio_history_click_revert
import uiforge.composeapp.generated.resources.uistudio_history_current_state
import uiforge.composeapp.generated.resources.uistudio_history_current_state_desc
import uiforge.composeapp.generated.resources.uistudio_history_dialog_title
import uiforge.composeapp.generated.resources.uistudio_history_empty
import uiforge.composeapp.generated.resources.uistudio_history_recorded_badge
import uiforge.composeapp.generated.resources.uistudio_history_redo_step
import uiforge.composeapp.generated.resources.uistudio_history_reset_initial
import uiforge.composeapp.generated.resources.uistudio_history_undo_step

/**
 * UI Studio 专属操作历史记录弹窗。
 * 展示当前步骤、可撤销步骤（过去）与可重做步骤（未来），支持点击任意历史步骤立即回溯跳转。
 */
@Composable
fun UIStudioHistoryDialog(
    undoStack: List<UIStudioHistoryEntry>,
    redoStack: List<UIStudioHistoryEntry>,
    maxHistorySteps: Int,
    onJumpToHistory: (entryId: String) -> Unit,
    onResetToInitial: () -> Unit,
    onDismiss: () -> Unit
) {
    val spacing = LocalAppSpacing.current
    val listState = rememberLazyListState()

    // 按时间从新到旧排列：未来重做项（可前向恢复） -> 当前活跃状态 -> 过去撤销项（可回溯）
    val reversedRedo = remember(redoStack) { redoStack.asReversed() }
    val reversedUndo = remember(undoStack) { undoStack.asReversed() }

    val dialogState = rememberDraggableDialogState()

    AppDraggableDialog(
        onDismissRequest = onDismiss,
        state = dialogState,
        modifier = Modifier.width(spacing.dialogMediumWidth).heightIn(max = 680.dp)
    ) { state ->
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 顶部标题栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggableDialogHandle(state)
                        .padding(horizontal = spacing.medium, vertical = spacing.small),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(Res.string.uistudio_history_dialog_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = stringResource(Res.string.uistudio_history_recorded_badge, undoStack.size, maxHistorySteps),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    AppIconButton(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(Res.string.uistudio_common_close),
                        tooltip = stringResource(Res.string.uistudio_common_close),
                        onClick = onDismiss,
                        tier = AppIconButtonTier.COMPACT
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                // 主体步骤列表
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (undoStack.isEmpty() && redoStack.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(spacing.large),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(Res.string.uistudio_history_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LaunchedEffect(Unit) {
                            if (reversedRedo.isNotEmpty() || reversedUndo.isNotEmpty()) {
                                listState.scrollToItem(reversedRedo.size)
                            }
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize().padding(end = 10.dp),
                            contentPadding = PaddingValues(spacing.medium),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // 未来可重做步骤
                            itemsIndexed(reversedRedo, key = { _, e -> "redo_${e.id}" }) { idx, entry ->
                                val stepLabel = formatTimestamp(entry.timestamp, "HH:mm:ss")
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                            RoundedCornerShape(6.dp)
                                        )
                                        .clickable { onJumpToHistory(entry.id) }
                                        .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Redo,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = stringResource(Res.string.uistudio_history_redo_step, reversedRedo.size - idx, stepLabel),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    }
                                    Text(
                                        text = stringResource(Res.string.uistudio_history_click_restore),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            // 当前激活状态指示条
                            item(key = "current_active_marker") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.selectedBackground)
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.selectedBorder,
                                            RoundedCornerShape(6.dp)
                                        )
                                        .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.RadioButtonChecked,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(Res.string.uistudio_history_current_state),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = stringResource(Res.string.uistudio_history_current_state_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                            }

                            // 过去可撤销步骤
                            itemsIndexed(reversedUndo, key = { _, e -> "undo_${e.id}" }) { idx, entry ->
                                val stepLabel = formatTimestamp(entry.timestamp, "HH:mm:ss")
                                val stepNumber = undoStack.size - idx
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                            RoundedCornerShape(6.dp)
                                        )
                                        .clickable { onJumpToHistory(entry.id) }
                                        .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Undo,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = stringResource(Res.string.uistudio_history_undo_step, stepNumber, stepLabel),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = stringResource(Res.string.uistudio_history_click_revert),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        VerticalScrollbarAdapter(
                            scrollState = listState,
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 2.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                // 底部操作栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.medium, vertical = spacing.small),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AppButton(
                        text = stringResource(Res.string.uistudio_history_reset_initial),
                        onClick = onResetToInitial,
                        icon = Icons.Default.RestartAlt,
                        enabled = undoStack.isNotEmpty(),
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.DESTRUCTIVE_OUTLINED
                    )

                    AppButton(
                        text = stringResource(Res.string.uistudio_common_close),
                        onClick = onDismiss,
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.OUTLINED
                    )
                }
            }
        }
    }
}
