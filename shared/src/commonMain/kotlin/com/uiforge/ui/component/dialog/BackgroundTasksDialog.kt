package com.uiforge.ui.component.dialog

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.uiforge.getCurrentTimeMillis
import com.uiforge.getPlatform
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.model.app.BackgroundTaskStatus
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.Toast
import com.uiforge.ui.theme.cardBackground
import com.uiforge.ui.theme.success
import com.uiforge.ui.theme.warning
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * IDEA 风格后台异步任务管理弹窗。
 *
 * 展示所有正在执行与近期结束的后台任务，支持查看阶段描述、实时进度条、耗时与单个可取消任务的中止。
 */
@Composable
fun BackgroundTasksDialog(
    onDismissRequest: () -> Unit
) {
    val tasks by BackgroundTaskManager.tasks.collectAsState()
    val runningCount = tasks.count { it.status == BackgroundTaskStatus.RUNNING }
    var nowMs by remember { mutableStateOf(getCurrentTimeMillis()) }
    LaunchedEffect(runningCount) {
        if (runningCount > 0) {
            nowMs = getCurrentTimeMillis()
            while (true) {
                delay(1000L)
                nowMs = getCurrentTimeMillis()
            }
        }
    }
    val completedCount = tasks.size - runningCount
    val spacing = LocalAppSpacing.current
    val listState = rememberLazyListState()
    val expandedTaskIds = remember { mutableStateMapOf<String, Boolean>() }
    val copyAction = rememberClipboardAction()

    AppDraggableDialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) { dragState ->
        Surface(
            modifier = Modifier
                .width(spacing.dialogLargeWidth)
                .heightIn(max = (spacing.viewportHeight * 0.75f).coerceAtLeast(380.dp)),
            shape = AppShapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                AppDialogHeader(
                    title = if (runningCount > 0) "后台任务 ($runningCount 运行中)" else "后台任务",
                    state = dragState,
                    icon = {
                        Icon(
                            imageVector = Icons.Default.PendingActions,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    actions = {
                        if (completedCount > 0) {
                            AppButton(
                                text = "清除已完成",
                                onClick = { BackgroundTaskManager.clearCompleted() },
                                tier = AppButtonTier.COMPACT,
                                variant = AppButtonVariant.GHOST,
                                icon = Icons.Default.ClearAll
                            )
                        }
                    },
                    onClose = onDismissRequest
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                if (tasks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PendingActions,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = "当前没有后台运行或历史任务",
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
                            .heightIn(max = (spacing.viewportHeight * 0.65f).coerceAtLeast(280.dp))
                    ) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(tasks, key = { it.id }) { item ->
                                val isRunning = item.status == BackgroundTaskStatus.RUNNING
                                val isExpanded = expandedTaskIds[item.id] == true
                                val statusColor = when (item.status) {
                                    BackgroundTaskStatus.RUNNING -> MaterialTheme.colorScheme.primary
                                    BackgroundTaskStatus.SUCCEEDED -> MaterialTheme.colorScheme.success
                                    BackgroundTaskStatus.FAILED -> MaterialTheme.colorScheme.error
                                    BackgroundTaskStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                val elapsedSec = (((item.finishedAtMs ?: nowMs) - item.startedAtMs)
                                    .coerceAtLeast(0L) / 1000.0)
                                val elapsedText = if (elapsedSec < 1.0) "< 1s" else "${(elapsedSec * 10).roundToInt() / 10.0}s"

                                Surface(
                                    shape = AppShapes.medium,
                                    color = MaterialTheme.colorScheme.cardBackground,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isRunning) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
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
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(
                                                    if (item.logs.isNotEmpty()) {
                                                        Modifier.clickable {
                                                            expandedTaskIds[item.id] = !isExpanded
                                                        }
                                                    } else Modifier
                                                ),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                if (!isRunning) {
                                                    val statusIcon = when (item.status) {
                                                        BackgroundTaskStatus.SUCCEEDED -> Icons.Default.CheckCircle
                                                        BackgroundTaskStatus.FAILED -> Icons.Default.Error
                                                        BackgroundTaskStatus.CANCELLED -> Icons.Default.Cancel
                                                        BackgroundTaskStatus.RUNNING -> Icons.Default.PendingActions
                                                    }
                                                    Icon(
                                                        imageVector = statusIcon,
                                                        contentDescription = null,
                                                        tint = statusColor,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                                Surface(
                                                    shape = AppShapes.small,
                                                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                                                ) {
                                                    Text(
                                                        text = item.category.displayName,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                                Text(
                                                    text = item.title,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = elapsedText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                if (item.logs.isNotEmpty()) {
                                                    AppIconButton(
                                                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                        tooltip = if (isExpanded) {
                                                            stringResource(Res.string.bg_task_logs_collapse)
                                                        } else {
                                                            stringResource(Res.string.bg_task_logs_expand, item.logs.size)
                                                        },
                                                        onClick = { expandedTaskIds[item.id] = !isExpanded },
                                                        tier = AppIconButtonTier.COMPACT,
                                                        variant = AppIconButtonVariant.GHOST
                                                    )
                                                }
                                                if (isRunning && item.cancellable) {
                                                    AppIconButton(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "取消任务",
                                                        tooltip = "取消该后台任务",
                                                        onClick = { BackgroundTaskManager.cancelTask(item.id) },
                                                        tier = AppIconButtonTier.COMPACT,
                                                        variant = AppIconButtonVariant.GHOST
                                                    )
                                                }
                                            }
                                        }

                                        if (item.detail.isNotBlank()) {
                                            Text(
                                                text = item.detail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (item.status == BackgroundTaskStatus.FAILED) {
                                                    MaterialTheme.colorScheme.error
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        if (isRunning) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                val progress = item.progress
                                                if (progress != null) {
                                                    LinearProgressIndicator(
                                                        progress = { progress },
                                                        modifier = Modifier.weight(1f).height(5.dp),
                                                        color = MaterialTheme.colorScheme.primary,
                                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                                        strokeCap = StrokeCap.Round
                                                    )
                                                    Text(
                                                        text = "${(progress * 100f).roundToInt()}%",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                } else {
                                                    LinearProgressIndicator(
                                                        modifier = Modifier.weight(1f).height(5.dp),
                                                        color = MaterialTheme.colorScheme.primary,
                                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                                        strokeCap = StrokeCap.Round
                                                    )
                                                }
                                            }
                                        }

                                        AnimatedVisibility(visible = isExpanded && item.logs.isNotEmpty()) {
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = "${item.logs.size} 行",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    val copySuccessTip = stringResource(Res.string.bg_task_logs_copy_success)
                                                    AppIconButton(
                                                        imageVector = Icons.Default.ContentCopy,
                                                        tooltip = stringResource(Res.string.bg_task_logs_copy_all),
                                                        onClick = {
                                                            copyAction(item.logs.joinToString("\n"), copySuccessTip)
                                                        },
                                                        tier = AppIconButtonTier.COMPACT,
                                                        variant = AppIconButtonVariant.GHOST
                                                    )
                                                }

                                                val logListState = rememberLazyListState()
                                                LaunchedEffect(item.logs.size) {
                                                    if (isExpanded && item.logs.isNotEmpty()) {
                                                        logListState.animateScrollToItem(item.logs.size - 1)
                                                    }
                                                }

                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(max = 240.dp)
                                                        .clip(AppShapes.small)
                                                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, AppShapes.small)
                                                ) {
                                                    val urlRegex = remember { Regex("""https?://[^\s)\]]+""") }
                                                    val linkColor = MaterialTheme.colorScheme.primary

                                                    SelectionContainer(modifier = Modifier.fillMaxWidth()) {
                                                        LazyColumn(
                                                            state = logListState,
                                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(end = 12.dp)
                                                        ) {
                                                            items(item.logs) { logLine ->
                                                                val logColor = when {
                                                                    logLine.contains("ERR") || logLine.contains("ERROR") || logLine.contains("失败") -> MaterialTheme.colorScheme.error
                                                                    logLine.contains("WARN") || logLine.contains("⚠️") || logLine.contains("警告") -> MaterialTheme.colorScheme.warning
                                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                                }
                                                                if (urlRegex.containsMatchIn(logLine)) {
                                                                    val annotatedText = buildAnnotatedString {
                                                                        var lastIndex = 0
                                                                        for (match in urlRegex.findAll(logLine)) {
                                                                            if (match.range.first > lastIndex) {
                                                                                append(logLine.substring(lastIndex, match.range.first))
                                                                            }
                                                                            val url = match.value
                                                                            pushLink(
                                                                                LinkAnnotation.Url(
                                                                                    url = url,
                                                                                    styles = TextLinkStyles(
                                                                                        style = SpanStyle(
                                                                                            color = linkColor,
                                                                                            textDecoration = TextDecoration.Underline,
                                                                                            fontWeight = FontWeight.SemiBold
                                                                                        )
                                                                                    ),
                                                                                    linkInteractionListener = {
                                                                                        val opened = getPlatform().openInBrowser(url)
                                                                                        if (!opened) {
                                                                                            Toast.show("未能自动唤起系统浏览器，请手动复制预览地址打开", ToastType.WARNING)
                                                                                        }
                                                                                    }
                                                                                )
                                                                            )
                                                                            append("$url ↗")
                                                                            pop()
                                                                            lastIndex = match.range.last + 1
                                                                        }
                                                                        if (lastIndex < logLine.length) {
                                                                            append(logLine.substring(lastIndex))
                                                                        }
                                                                    }
                                                                    Text(
                                                                        text = annotatedText,
                                                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                                        color = logColor
                                                                    )
                                                                } else {
                                                                    Text(
                                                                        text = logLine,
                                                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                                        color = logColor
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }

                                                    Box(modifier = Modifier.matchParentSize()) {
                                                        VerticalScrollbarAdapter(
                                                            scrollState = logListState,
                                                            modifier = Modifier
                                                                .align(Alignment.CenterEnd)
                                                                .fillMaxHeight()
                                                                .padding(vertical = 4.dp, horizontal = 2.dp)
                                                        )
                                                    }
                                                }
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
                                    .padding(vertical = 8.dp, horizontal = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
