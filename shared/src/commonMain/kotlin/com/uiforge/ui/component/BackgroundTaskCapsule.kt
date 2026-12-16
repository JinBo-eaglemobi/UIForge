package com.uiforge.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.model.app.BackgroundTaskStatus
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.success
import kotlin.math.roundToInt

/**
 * 底部状态栏 IDEA 风格后台异步任务进度胶囊。
 *
 * - 当存在运行中任务时：展示主任务标题、紧凑型水平进度条（支持确定进度与不确定脉冲态）及多任务计数；
 * - 当无运行任务但存在最近记录时：收敛为紧凑任务历史徽标；
 * - 点击胶囊可打开 [BackgroundTasksDialog] 查看全部后台任务详情或取消运行中任务。
 */
@Composable
fun BackgroundTaskCapsule(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tasks by BackgroundTaskManager.tasks.collectAsState()

    val runningTasks = tasks.filter { it.status == BackgroundTaskStatus.RUNNING }
    val primaryRunning = runningTasks.firstOrNull()
    val hasFailed = runningTasks.isEmpty() && tasks.any { it.status == BackgroundTaskStatus.FAILED }

    if (primaryRunning != null) {
        val progress = primaryRunning.progress
        val percentText = progress?.let { "${(it * 100f).roundToInt()}%" }
        val tipText = buildString {
            append("${primaryRunning.title}")
            if (primaryRunning.detail.isNotBlank()) append("：${primaryRunning.detail}")
            if (runningTasks.size > 1) append("（共 ${runningTasks.size} 个任务运行中）")
            append(" · 点击查看详情")
        }

        Surface(
            shape = AppShapes.small,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = modifier
                .clip(AppShapes.small)
                .clickable(onClick = onClick)
                .tip(tipText)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = primaryRunning.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 120.dp)
                )

                if (primaryRunning.detail.isNotBlank()) {
                    Text(
                        text = "· ${primaryRunning.detail}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 240.dp)
                    )
                }

                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.width(64.dp).height(4.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round
                    )
                    if (percentText != null) {
                        Text(
                            text = percentText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.width(64.dp).height(4.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round
                    )
                }

                if (runningTasks.size > 1) {
                    Text(
                        text = "+${runningTasks.size - 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    } else if (tasks.isEmpty()) {
        Surface(
            shape = AppShapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            modifier = modifier
                .clip(AppShapes.small)
                .clickable(onClick = onClick)
                .tip("查看后台异步任务队列与历史记录")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "后台任务",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    } else {
        val latest = tasks.first()
        val accentColor = if (hasFailed) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.success
        }
        val icon = when {
            hasFailed -> Icons.Default.ErrorOutline
            latest.status == BackgroundTaskStatus.SUCCEEDED -> Icons.Default.TaskAlt
            else -> Icons.Default.History
        }
        val tipText = "最近后台任务：${latest.title}（${latest.detail.ifBlank { "已结束" }}） · 点击查看 ${tasks.size} 条记录"

        Surface(
            shape = AppShapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = modifier
                .clip(AppShapes.small)
                .clickable(onClick = onClick)
                .tip(tipText)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "后台任务 (${tasks.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}
