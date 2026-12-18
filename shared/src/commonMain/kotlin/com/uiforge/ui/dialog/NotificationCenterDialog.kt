package com.uiforge.ui.dialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.manager.NotificationManager
import com.uiforge.model.app.NotificationFilterType
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.dialog.AppDialogHeader
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.cardBackground
import com.uiforge.ui.theme.info
import com.uiforge.ui.theme.infoContainer
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.success
import com.uiforge.ui.theme.successContainer
import com.uiforge.ui.theme.warning
import com.uiforge.ui.theme.warningContainer
import kotlinx.coroutines.delay

/**
 * 全局通知中心弹窗。
 *
 * 集中回溯所有已触发的全局 Toast 通知，支持：
 * - 按类型筛选（全部 / 成功 / 提示 / 警告 / 错误）；
 * - 清晰呈现激活时间、类型徽章、调用代码位置溯源与完整内容；
 * - 一键复制通知内容、单条删除、全部已读与一键清空；
 * - 打开面板时清零状态栏未读徽标，并在面板内保留本次新通知高亮直至手动点击「全部已读」或关闭面板。
 */
@Composable
fun NotificationCenterDialog(
    onDismiss: () -> Unit
) {
    val notifications by NotificationManager.notifications.collectAsState()
    var selectedFilter by remember { mutableStateOf(NotificationFilterType.ALL) }
    var sessionUnreadIds by remember {
        mutableStateOf(notifications.filter { !it.isRead }.map { it.id }.toSet())
    }
    var copiedRecordId by remember { mutableStateOf<String?>(null) }

    val spacing = LocalAppSpacing.current
    val listState = rememberLazyListState()
    val copyToClipboard = rememberClipboardAction()

    // 打开面板即清零底部状态栏未读数，同时通过 sessionUnreadIds 保留视觉高亮便于用户识别新增通知
    LaunchedEffect(Unit) {
        NotificationManager.markAllRead()
    }

    LaunchedEffect(copiedRecordId) {
        if (copiedRecordId != null) {
            delay(1500L)
            copiedRecordId = null
        }
    }

    val handleDismiss: () -> Unit = {
        NotificationManager.markAllRead()
        onDismiss()
    }

    val filteredNotifications = remember(notifications, selectedFilter) {
        notifications.filter { record ->
            when (selectedFilter) {
                NotificationFilterType.ALL -> true
                NotificationFilterType.SUCCESS -> record.type == ToastType.SUCCESS
                NotificationFilterType.INFO -> record.type == ToastType.INFO
                NotificationFilterType.WARNING -> record.type.name == "WARNING"
                NotificationFilterType.ERROR -> record.type == ToastType.ERROR
            }
        }
    }

    val hasSessionUnread = notifications.any { !it.isRead || it.id in sessionUnreadIds }

    AppDraggableDialog(
        onDismissRequest = handleDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) { dragState ->
        Surface(
            modifier = Modifier
                .width(spacing.dialogMediumWidth)
                .heightIn(min = 320.dp, max = 560.dp),
            shape = AppShapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                AppDialogHeader(
                    title = if (notifications.isNotEmpty()) "通知中心 (${notifications.size})" else "通知中心",
                    state = dragState,
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    actions = {
                        if (notifications.isNotEmpty()) {
                            AppButton(
                                text = "全部已读",
                                onClick = {
                                    NotificationManager.markAllRead()
                                    sessionUnreadIds = emptySet()
                                },
                                tier = AppButtonTier.COMPACT,
                                variant = AppButtonVariant.GHOST,
                                icon = Icons.Default.DoneAll,
                                enabled = hasSessionUnread
                            )
                            Spacer(Modifier.width(spacing.extraSmall))
                            AppButton(
                                text = "清空",
                                onClick = {
                                    NotificationManager.clearAll()
                                    sessionUnreadIds = emptySet()
                                },
                                tier = AppButtonTier.COMPACT,
                                variant = AppButtonVariant.GHOST,
                                icon = Icons.Default.ClearAll
                            )
                        }
                    },
                    onClose = handleDismiss
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // 类型筛选标签栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.medium, vertical = spacing.small),
                    horizontalArrangement = Arrangement.spacedBy(spacing.small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NotificationFilterType.entries.forEach { filter ->
                        val count = when (filter) {
                            NotificationFilterType.ALL -> notifications.size
                            NotificationFilterType.SUCCESS -> notifications.count { it.type == ToastType.SUCCESS }
                            NotificationFilterType.INFO -> notifications.count { it.type == ToastType.INFO }
                            NotificationFilterType.WARNING -> notifications.count { it.type.name == "WARNING" }
                            NotificationFilterType.ERROR -> notifications.count { it.type == ToastType.ERROR }
                        }
                        val isSelected = selectedFilter == filter
                        val chipBg = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f)
                        }
                        val chipBorder = if (isSelected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        }
                        val chipContentColor = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Surface(
                            shape = AppShapes.small,
                            color = chipBg,
                            border = BorderStroke(1.dp, chipBorder),
                            modifier = Modifier
                                .clip(AppShapes.small)
                                .clickable { selectedFilter = filter }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = filter.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = chipContentColor,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                )
                                if (count > 0) {
                                    Text(
                                        text = count.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = chipContentColor.copy(alpha = 0.85f),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                if (filteredNotifications.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp)
                            .padding(spacing.large),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(spacing.small)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Notifications,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = if (notifications.isEmpty()) {
                                    "暂无通知记录"
                                } else {
                                    "「${selectedFilter.displayName}」分类下暂无通知"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(max = 440.dp)
                    ) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(
                                start = spacing.medium,
                                top = spacing.small + 4.dp,
                                end = spacing.medium + 8.dp,
                                bottom = spacing.medium
                            ),
                            verticalArrangement = Arrangement.spacedBy(spacing.small),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(
                                items = filteredNotifications,
                                key = { it.id }
                            ) { record ->
                                val isItemUnread = !record.isRead || record.id in sessionUnreadIds
                                val isCopied = copiedRecordId == record.id

                                val typeLabel = when {
                                    record.type == ToastType.SUCCESS -> "成功"
                                    record.type == ToastType.ERROR -> "错误"
                                    record.type.name == "WARNING" -> "警告"
                                    else -> "提示"
                                }
                                val typeColor = when {
                                    record.type == ToastType.SUCCESS -> MaterialTheme.colorScheme.success
                                    record.type == ToastType.ERROR -> MaterialTheme.colorScheme.error
                                    record.type.name == "WARNING" -> MaterialTheme.colorScheme.warning
                                    else -> MaterialTheme.colorScheme.info
                                }
                                val typeContainerColor = when {
                                    record.type == ToastType.SUCCESS -> MaterialTheme.colorScheme.successContainer
                                    record.type == ToastType.ERROR -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                                    record.type.name == "WARNING" -> MaterialTheme.colorScheme.warningContainer
                                    else -> MaterialTheme.colorScheme.infoContainer.copy(alpha = 0.55f)
                                }
                                val typeIcon = when {
                                    record.type == ToastType.SUCCESS -> Icons.Default.CheckCircle
                                    record.type == ToastType.ERROR -> Icons.Default.Error
                                    record.type.name == "WARNING" -> Icons.Default.Warning
                                    else -> Icons.Default.Info
                                }

                                Surface(
                                    shape = AppShapes.medium,
                                    color = if (isItemUnread) {
                                        MaterialTheme.colorScheme.selectedBackground.copy(alpha = 0.5f)
                                    } else {
                                        MaterialTheme.colorScheme.cardBackground
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isItemUnread) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                        }
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        // 头部元信息行：类型徽章 + 未读红点 + 激活时间 + 来源代码位置 + 复制/移除操作
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                // 类型徽章
                                                Surface(
                                                    shape = AppShapes.small,
                                                    color = typeContainerColor
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = typeIcon,
                                                            contentDescription = null,
                                                            tint = typeColor,
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                        Text(
                                                            text = typeLabel,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = typeColor,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                }

                                                if (isItemUnread) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(6.dp)
                                                            .background(
                                                                color = MaterialTheme.colorScheme.primary,
                                                                shape = CircleShape
                                                            )
                                                    )
                                                }

                                                // 激活时间
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Schedule,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                    Text(
                                                        text = record.formattedTime,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        fontFamily = FontFamily.Monospace
                                                    )
                                                }

                                                // 激活位置/来源溯源
                                                Surface(
                                                    shape = AppShapes.small,
                                                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Code,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(11.dp)
                                                        )
                                                        Text(
                                                            text = record.sourceLocation,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            fontFamily = FontFamily.Monospace,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                AppIconButton(
                                                    imageVector = if (isCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                                                    contentDescription = "复制内容",
                                                    tooltip = if (isCopied) "已复制" else "一键复制通知内容",
                                                    tint = if (isCopied) {
                                                        MaterialTheme.colorScheme.success
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    tier = AppIconButtonTier.COMPACT,
                                                    variant = AppIconButtonVariant.GHOST,
                                                    onClick = {
                                                        copyToClipboard(
                                                            text = record.message,
                                                            toastMessage = null,
                                                            onResult = { success ->
                                                                if (success) {
                                                                    copiedRecordId = record.id
                                                                }
                                                            }
                                                        )
                                                    }
                                                )
                                                AppIconButton(
                                                    imageVector = Icons.Default.DeleteOutline,
                                                    contentDescription = "删除记录",
                                                    tooltip = "移除此条通知",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    tier = AppIconButtonTier.COMPACT,
                                                    variant = AppIconButtonVariant.GHOST,
                                                    onClick = {
                                                        NotificationManager.removeNotification(record.id)
                                                        sessionUnreadIds = sessionUnreadIds - record.id
                                                    }
                                                )
                                            }
                                        }

                                        // 完整通知内容
                                        Text(
                                            text = record.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        VerticalScrollbarAdapter(
                            scrollState = listState,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .padding(vertical = 8.dp, horizontal = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
