package com.uiforge.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.manager.NotificationManager
import com.uiforge.ui.theme.AppShapes

/**
 * 底部状态栏最右侧全局通知中心微胶囊。
 *
 * - 存在未读通知时：高亮展示实心铃铛图标与未读数量徽标；
 * - 无未读通知时：收敛为紧凑线性铃铛图标；
 * - 点击打开 [com.uiforge.ui.dialog.NotificationCenterDialog] 查看全部历史 Toast 记录与调用位置溯源。
 */
@Composable
fun NotificationCapsule(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val unreadCount by NotificationManager.unreadCount.collectAsState()
    val notifications by NotificationManager.notifications.collectAsState()
    val hasUnread = unreadCount > 0

    val tipText = when {
        hasUnread -> "通知中心：$unreadCount 条未读通知（共 ${notifications.size} 条） · 点击查看"
        notifications.isNotEmpty() -> "通知中心：暂无未读通知（共 ${notifications.size} 条历史） · 点击查看"
        else -> "通知中心：暂无通知记录"
    }

    val containerColor = if (hasUnread) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f)
    }
    val borderColor = if (hasUnread) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    }

    Surface(
        shape = AppShapes.small,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .clip(AppShapes.small)
            .clickable(onClick = onClick)
            .tip(tipText)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Icon(
                imageVector = if (hasUnread) Icons.Default.Notifications else Icons.Outlined.Notifications,
                contentDescription = "通知中心",
                tint = if (hasUnread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )

            if (hasUnread) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.primary, shape = CircleShape)
                        .padding(horizontal = 5.dp, vertical = 0.5.dp)
                ) {
                    Text(
                        text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
