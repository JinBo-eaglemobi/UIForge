package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.getCurrentTimeMillis
import com.uiforge.service.studio.AssetRecycleBinService
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.dialog.AppDialogHeader
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.warning
import com.uiforge.ui.uistudio.model.AssetRecycleEntry
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 素材回收站管理弹窗：集中查看、还原或彻底删除等比缩放覆盖前备份的原始图片素材。
 * 遵循 30 天自动过期策略，支持单项还原与一键清空。
 */
@Composable
fun AssetRecycleBinDialog(
    entries: List<AssetRecycleEntry>,
    onOpenWithSystemApp: (String) -> Unit,
    onRestore: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val spacing = LocalAppSpacing.current
    val dialogState = rememberDraggableDialogState()

    var entryToDelete by remember { mutableStateOf<AssetRecycleEntry?>(null) }
    var showClearAllConfirm by remember { mutableStateOf(false) }

    AppDraggableDialog(
        onDismissRequest = onDismiss,
        state = dialogState
    ) {
        Surface(
            modifier = Modifier.width(spacing.dialogMediumWidth),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 24.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = spacing.medium)
            ) {
                // 1. 顶部可拖拽标题栏
                AppDialogHeader(
                    title = stringResource(Res.string.uistudio_recycle_bin_title),
                    state = dialogState,
                    onClose = onDismiss
                )

                // 2. 政策说明提示
                Text(
                    text = stringResource(Res.string.uistudio_recycle_bin_retention_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
                )

                Spacer(modifier = Modifier.height(spacing.small))

                // 3. 备份列表区域
                if (entries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.extraLarge),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(Res.string.uistudio_recycle_bin_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val scrollState = rememberScrollState()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = spacing.dialogListMaxHeight)
                            .padding(horizontal = spacing.medium)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(scrollState)
                                .padding(end = spacing.small),
                            verticalArrangement = Arrangement.spacedBy(spacing.small)
                        ) {
                            val now = getCurrentTimeMillis()
                            entries.forEach { entry ->
                                val elapsed = now - entry.deletedAt
                                val remainingMillis = (AssetRecycleBinService.RETENTION_MILLIS - elapsed).coerceAtLeast(0L)
                                val daysLeft = (remainingMillis / (24L * 3600 * 1000L)).toInt().coerceAtLeast(0) + 1

                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(spacing.medium),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(spacing.small)
                                            ) {
                                                Text(
                                                    text = entry.displayName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )

                                                Surface(
                                                    shape = RoundedCornerShape(4.dp),
                                                    color = MaterialTheme.colorScheme.warning.copy(alpha = 0.15f)
                                                ) {
                                                    Text(
                                                        text = stringResource(Res.string.uistudio_recycle_bin_days_left, daysLeft),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.warning,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }

                                            Text(
                                                text = "${entry.originalWidth}×${entry.originalHeight} → ${entry.newWidth}×${entry.newHeight}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )

                                            if (entry.reason.isNotBlank()) {
                                                Text(
                                                    text = entry.reason,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.outline,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(spacing.medium))

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                        ) {
                                            AppIconButton(
                                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                                contentDescription = stringResource(Res.string.uistudio_recycle_bin_open),
                                                tooltip = stringResource(Res.string.uistudio_recycle_bin_open),
                                                tier = AppIconButtonTier.COMPACT,
                                                onClick = { onOpenWithSystemApp(entry.id) }
                                            )

                                            AppButton(
                                                text = stringResource(Res.string.uistudio_recycle_bin_restore),
                                                tier = AppButtonTier.COMPACT,
                                                variant = AppButtonVariant.OUTLINED,
                                                icon = Icons.Default.Restore,
                                                onClick = { onRestore(entry.id) }
                                            )

                                            AppIconButton(
                                                imageVector = Icons.Default.DeleteForever,
                                                contentDescription = stringResource(Res.string.uistudio_recycle_bin_delete),
                                                tooltip = stringResource(Res.string.uistudio_recycle_bin_delete),
                                                tier = AppIconButtonTier.COMPACT,
                                                tint = MaterialTheme.colorScheme.error,
                                                onClick = { entryToDelete = entry }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        VerticalScrollbarAdapter(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight(),
                            scrollState = scrollState
                        )
                    }

                    // 4. 底部清空回收站操作
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.medium)
                            .padding(top = spacing.medium),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppButton(
                            text = stringResource(Res.string.uistudio_recycle_bin_clear_all),
                            tier = AppButtonTier.STANDARD,
                            variant = AppButtonVariant.DESTRUCTIVE_OUTLINED,
                            onClick = { showClearAllConfirm = true }
                        )
                    }
                }
            }
        }
    }

    // 单项彻底删除破坏性二次确认弹窗
    val targetDelete = entryToDelete
    if (targetDelete != null) {
        AppConfirmDialog(
            title = stringResource(Res.string.uistudio_recycle_bin_delete),
            message = "确定彻底删除 ${targetDelete.displayName} 的备份记录吗？此操作无法撤销。",
            confirmText = stringResource(Res.string.uistudio_recycle_bin_delete),
            isDestructive = true,
            onConfirm = {
                val id = targetDelete.id
                entryToDelete = null
                onDelete(id)
            },
            onDismiss = { entryToDelete = null }
        )
    }

    // 全部清空破坏性二次确认弹窗
    if (showClearAllConfirm) {
        AppConfirmDialog(
            title = stringResource(Res.string.uistudio_recycle_bin_clear_all),
            message = "确定清空回收站的所有备份吗？此操作不可逆，将永久清理所有历史原图备份。",
            confirmText = stringResource(Res.string.uistudio_recycle_bin_clear_all),
            isDestructive = true,
            onConfirm = {
                showClearAllConfirm = false
                onClearAll()
            },
            onDismiss = { showClearAllConfirm = false }
        )
    }
}
