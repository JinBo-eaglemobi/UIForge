package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
 * UI Studio 右侧停靠通知工具窗内容面板。
 *
 * 与 [UIStudioPropertyPanel]、[UIStudioEmbeddedChatPanel] 同级挂载于 [UIStudioSidePanelContainer]：
 * - 仅在 UI Studio 项目工作台内生效，大厅及其他页面不可见；
 * - 支持按类型筛选（全部 / 成功 / 提示 / 警告 / 错误）、查看激活时间与代码位置溯源；
 * - 支持一键复制、单条删除、全部已读与一键清空；
 * - 面板展开挂载时自动清除未读徽标，并通过 [sessionUnreadIds] 保留本次新通知高亮便于识别。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UIStudioNotificationsPanel(
    modifier: Modifier = Modifier
) {
    val notifications by NotificationManager.notifications.collectAsState()
    var selectedFilter by remember { mutableStateOf(NotificationFilterType.ALL) }
    var sessionUnreadIds by remember { mutableStateOf(emptySet<String>()) }
    var copiedRecordId by remember { mutableStateOf<String?>(null) }

    val spacing = LocalAppSpacing.current
    val listState = rememberLazyListState()
    val copyToClipboard = rememberClipboardAction()

    // 面板展开即清零工具条未读角标，同时保留本次新增消息视觉高亮
    LaunchedEffect(Unit) {
        sessionUnreadIds = notifications.filter { !it.isRead }.map { it.id }.toSet()
        NotificationManager.markAllRead()
    }

    LaunchedEffect(copiedRecordId) {
        if (copiedRecordId != null) {
            delay(1500L)
            copiedRecordId = null
        }
    }

    val filteredNotifications = remember(notifications, selectedFilter) {
        notifications.filter { record ->
            when (selectedFilter) {
                NotificationFilterType.ALL -> true
                NotificationFilterType.SUCCESS -> record.type == ToastType.SUCCESS
                NotificationFilterType.INFO -> record.type == ToastType.INFO
                NotificationFilterType.WARNING -> record.type == ToastType.WARNING
                NotificationFilterType.ERROR -> record.type == ToastType.ERROR
            }
        }
    }

    val hasSessionUnread = notifications.any { !it.isRead || it.id in sessionUnreadIds }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // 顶部快捷操作栏（总数 + 全部已读 + 清空）
        if (notifications.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "共 ${notifications.size} 条",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }

        // 类型筛选标签栏（弹性换行适配侧边栏拖拽宽度）
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.small, vertical = spacing.small),
            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
        ) {
            NotificationFilterType.entries.forEach { filter ->
                val count = when (filter) {
                    NotificationFilterType.ALL -> notifications.size
                    NotificationFilterType.SUCCESS -> notifications.count { it.type == ToastType.SUCCESS }
                    NotificationFilterType.INFO -> notifications.count { it.type == ToastType.INFO }
                    NotificationFilterType.WARNING -> notifications.count { it.type == ToastType.WARNING }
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
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = filter.displayName,
                            style = MaterialTheme.typography.labelSmall,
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
                    .weight(1f)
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
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = if (notifications.isEmpty()) {
                            "暂无通知记录"
                        } else {
                            "「${selectedFilter.displayName}」分类下暂无通知"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        start = spacing.small,
                        top = spacing.small,
                        end = spacing.small + 8.dp,
                        bottom = spacing.small
                    ),
                    verticalArrangement = Arrangement.spacedBy(spacing.small),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(
                        items = filteredNotifications,
                        key = { it.id }
                    ) { record ->
                        val isItemUnread = !record.isRead || record.id in sessionUnreadIds
                        val isCopied = copiedRecordId == record.id

                        val typeLabel = when (record.type) {
                            ToastType.SUCCESS -> "成功"
                            ToastType.ERROR -> "错误"
                            ToastType.WARNING -> "警告"
                            ToastType.INFO -> "提示"
                        }
                        val typeColor = when (record.type) {
                            ToastType.SUCCESS -> MaterialTheme.colorScheme.success
                            ToastType.ERROR -> MaterialTheme.colorScheme.error
                            ToastType.WARNING -> MaterialTheme.colorScheme.warning
                            ToastType.INFO -> MaterialTheme.colorScheme.info
                        }
                        val typeContainerColor = when (record.type) {
                            ToastType.SUCCESS -> MaterialTheme.colorScheme.successContainer
                            ToastType.ERROR -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                            ToastType.WARNING -> MaterialTheme.colorScheme.warningContainer
                            ToastType.INFO -> MaterialTheme.colorScheme.infoContainer.copy(alpha = 0.55f)
                        }
                        val typeIcon = when (record.type) {
                            ToastType.SUCCESS -> Icons.Default.CheckCircle
                            ToastType.ERROR -> Icons.Default.Error
                            ToastType.WARNING -> Icons.Default.Warning
                            ToastType.INFO -> Icons.Default.Info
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
                                modifier = Modifier.padding(spacing.small),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Surface(
                                            shape = AppShapes.small,
                                            color = typeContainerColor
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                            ) {
                                                Icon(
                                                    imageVector = typeIcon,
                                                    contentDescription = null,
                                                    tint = typeColor,
                                                    modifier = Modifier.size(11.dp)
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

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Schedule,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(11.dp)
                                            )
                                            Text(
                                                text = record.formattedTime,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontFamily = FontFamily.Monospace
                                            )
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

                                // 来源溯源
                                Surface(
                                    shape = AppShapes.small,
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)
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
                        }
                    }
                }

                Box(modifier = Modifier.matchParentSize()) {
                    VerticalScrollbarAdapter(
                        scrollState = listState,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(vertical = 6.dp, horizontal = 2.dp)
                    )
                }
            }
        }
    }
}
