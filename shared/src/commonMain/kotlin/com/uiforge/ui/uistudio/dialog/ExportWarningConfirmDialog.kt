package com.uiforge.ui.uistudio.dialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.dialog.AppDialogHeader
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.warning
import com.uiforge.ui.uistudio.model.PendingExportWarningConfirm
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 游戏资源导出前布局警告二次确认弹窗。
 *
 * 遵循《一文件一 Composable》与 Design Tokens 规范。
 * 当用户执行导出或运行预览时，若发现布局树存在潜在隐患（如重叠、越界、层级错乱等），
 * 展示具体警告明细，供用户核查并决定是忽略警告继续导出还是取消操作。
 *
 * @param pending 待确认的警告摘要与折叠明细
 * @param onConfirm 忽略警告并继续导出回调
 * @param onDismiss 取消导出回调
 */
@Composable
fun ExportWarningConfirmDialog(
    pending: PendingExportWarningConfirm,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val spacing = LocalAppSpacing.current
    val listState = rememberLazyListState()

    AppDraggableDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) { dragState ->
        Surface(
            modifier = Modifier
                .width(spacing.dialogMediumWidth)
                .wrapContentHeight(),
            shape = AppShapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 24.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = spacing.medium)
            ) {
                // 1. 顶部标题栏
                AppDialogHeader(
                    title = stringResource(Res.string.uistudio_export_warning_title, pending.warningCount),
                    state = dragState,
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.warning,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClose = onDismiss
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.medium),
                    verticalArrangement = Arrangement.spacedBy(spacing.medium)
                ) {
                    // 2. 摘要提示区
                    Text(
                        text = stringResource(Res.string.uistudio_export_warning_msg, pending.warningCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // 3. 可滚动警告明细区
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppShapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = (spacing.viewportHeight * spacing.dialogListMaxHeightRatio).coerceAtLeast(180.dp))
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(spacing.small),
                                verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                            ) {
                                items(pending.warningDetails) { detail ->
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        color = MaterialTheme.colorScheme.warning
                                    )
                                }
                                if (pending.foldedCount > 0) {
                                    item {
                                        Text(
                                            text = stringResource(Res.string.uistudio_export_warning_folded, pending.foldedCount),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = FontFamily.Monospace
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.matchParentSize()) {
                                VerticalScrollbarAdapter(
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .fillMaxHeight(),
                                    scrollState = listState
                                )
                            }
                        }
                    }

                    // 4. 底部操作行（右对齐）
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.small, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppButton(
                            text = stringResource(Res.string.uistudio_export_warning_cancel),
                            onClick = onDismiss,
                            variant = AppButtonVariant.OUTLINED
                        )
                        AppButton(
                            text = stringResource(Res.string.uistudio_export_warning_confirm),
                            onClick = onConfirm,
                            variant = AppButtonVariant.PRIMARY
                        )
                    }
                }
            }
        }
    }
}
