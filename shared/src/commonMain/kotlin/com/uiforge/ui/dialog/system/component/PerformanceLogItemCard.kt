package com.uiforge.ui.dialog.system.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.model.FrameDropEvent
import com.uiforge.model.FrameDropSeverity
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*
import kotlin.math.round

/**
 * 单条掉帧性能日志卡片
 */
@Composable
fun PerformanceLogItemCard(
    event: FrameDropEvent,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    var isStackExpanded by remember { mutableStateOf(false) }
    val copyAction = rememberClipboardAction()

    val (badgeBgColor, badgeTextColor, severityLabelRes) = when (event.severity) {
        FrameDropSeverity.MODERATE -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            Res.string.perf_severity_moderate
        )
        FrameDropSeverity.SEVERE -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Res.string.perf_severity_severe
        )
        FrameDropSeverity.CRITICAL -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            Res.string.perf_severity_critical
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        tonalElevation = spacing.extraSmall
    ) {
        SelectionContainer {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.small)
            ) {
                // 1. 顶部行：严重度徽标 + 耗时/估算 FPS + 连帧数 + 时间戳
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                        // 严重度徽标
                        Surface(
                            shape = AppShapes.small,
                            color = badgeBgColor
                        ) {
                            Text(
                                text = stringResource(severityLabelRes),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = badgeTextColor,
                                modifier = Modifier.padding(horizontal = spacing.extraSmall, vertical = 2.dp)
                            )
                        }

                        // 帧耗时与估算 FPS
                        val durStr = formatOneDecimal(event.frameDurationMs)
                        val fpsStr = formatOneDecimal(event.estimatedFps)
                        Text(
                            text = "${durStr} ms (~${fpsStr} FPS)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        // 连慢帧数
                        if (event.consecutiveSlowFrames > 1) {
                            Text(
                                text = "(${event.consecutiveSlowFrames} 慢帧)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 时间戳
                    Text(
                        text = event.formattedTime,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // 2. 归因标签行
                if (event.attributionTags.isNotEmpty()) {
                    Spacer(Modifier.height(spacing.extraSmall))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        event.attributionTags.forEach { tag ->
                            Surface(
                                shape = AppShapes.small,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest
                            ) {
                                Text(
                                    text = tag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = spacing.extraSmall, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(spacing.small))

                // 3. 结构化场景明细
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = AppShapes.small
                        )
                        .padding(spacing.small),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // (1) 触发场景
                    val sceneParts = buildList {
                        add("Screen: ${event.screen}")
                        event.projectName?.let { add("Project: $it") }
                        event.activeViewId?.let { add("View: $it") }
                        event.canvasScale?.let { add("Scale: ${(it * 100).toInt()}%") }
                        event.selectedBlockId?.let { add("Block: $it") }
                        if (event.activeDialogs.isNotEmpty()) {
                            add("Dialogs: [${event.activeDialogs.joinToString(", ")}]")
                        }
                        if (event.studioBusyFlags.isNotEmpty()) {
                            add("Busy: [${event.studioBusyFlags.joinToString(", ")}]")
                        }
                    }.joinToString(" · ")

                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            text = "${stringResource(Res.string.perf_label_scene)}: ",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = sceneParts,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // (2) 最近操作
                    val actionsStr = if (event.recentActions.isNotEmpty()) {
                        event.recentActions.joinToString(" ➔ ")
                    } else "-"
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            text = "${stringResource(Res.string.perf_label_actions)}: ",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = actionsStr,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // (3) 后台任务
                    val tasksStr = if (event.runningTasks.isNotEmpty()) {
                        event.runningTasks.joinToString(", ")
                    } else "-"
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            text = "${stringResource(Res.string.perf_label_tasks)}: ",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                        Text(
                            text = tasksStr,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // (4) 资源与增量
                    val resParts = buildList {
                        val usedMb = event.heapUsedMb?.let { formatOneDecimal(it) } ?: "-"
                        val maxMb = event.heapMaxMb?.let { formatOneDecimal(it) } ?: "-"
                        val deltaMb = event.heapDeltaMb?.let {
                            val sign = if (it >= 0) "+" else ""
                            "$sign${formatOneDecimal(it)}"
                        } ?: "-"
                        add("Heap: $usedMb/$maxMb MB (Δ $deltaMb MB)")

                        val procCpu = event.processCpuPercent?.let { "${formatOneDecimal(it.toDouble())}%" } ?: "-%"
                        val sysCpu = event.systemCpuPercent?.let { "${formatOneDecimal(it.toDouble())}%" } ?: "-%"
                        add("CPU: $procCpu (Sys: $sysCpu)")

                        event.activeThreads?.let { add("Threads: $it") }

                        if (event.gcDeltaCount > 0 || event.gcDeltaTimeMs > 0) {
                            add("GC: +${event.gcDeltaCount} (${event.gcDeltaTimeMs} ms)")
                        }
                    }.joinToString(" · ")

                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            text = "${stringResource(Res.string.perf_label_resource_delta)}: ",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.outline
                        )
                        Text(
                            text = resParts,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // 4. 卡顿堆栈展示块
                Spacer(Modifier.height(spacing.extraSmall))
                if (event.stackTrace.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                                shape = AppShapes.small
                            )
                            .padding(horizontal = spacing.small, vertical = spacing.extraSmall)
                    ) {
                        // 堆栈头部栏（点击切换展开折叠）
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isStackExpanded = !isStackExpanded },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                            ) {
                                AppIconButton(
                                    onClick = { isStackExpanded = !isStackExpanded },
                                    imageVector = if (isStackExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = stringResource(if (isStackExpanded) Res.string.perf_stack_collapse else Res.string.perf_stack_expand, event.stackTrace.size),
                                    tier = AppIconButtonTier.MICRO,
                                    variant = AppIconButtonVariant.GHOST
                                )

                                Text(
                                    text = stringResource(Res.string.perf_label_stack_trace),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )

                                // 帧数 badge
                                Surface(
                                    shape = AppShapes.extraSmall,
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "${event.stackTrace.size} 帧",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }

                                // 线程名
                                event.stackThreadName?.let { threadName ->
                                    Text(
                                        text = "[$threadName]",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                // 采样耗时
                                event.stackSampledDurationMs?.let { sampledMs ->
                                    Text(
                                        text = "采样时阻塞: ${formatOneDecimal(sampledMs)} ms",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }

                            // 复制堆栈按钮
                            val copiedToast = stringResource(Res.string.perf_stack_copied_toast)
                            val copyStackTooltip = stringResource(Res.string.perf_stack_copy)
                            AppIconButton(
                                onClick = {
                                    val fullStack = buildString {
                                        appendLine("=== UI Thread Stack Trace (${event.formattedTime}) ===")
                                        event.stackThreadName?.let { appendLine("Thread: $it") }
                                        event.stackSampledDurationMs?.let { appendLine("Sampled Duration: ${formatOneDecimal(it)} ms") }
                                        appendLine("Frame Duration: ${formatOneDecimal(event.frameDurationMs)} ms (~${formatOneDecimal(event.estimatedFps)} FPS)")
                                        appendLine("Screen: ${event.screen}")
                                        appendLine()
                                        event.stackTrace.forEachIndexed { idx, frame ->
                                            appendLine("  at [$idx] $frame")
                                        }
                                    }
                                    copyAction(fullStack, copiedToast)
                                },
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = copyStackTooltip,
                                tooltip = copyStackTooltip,
                                tier = AppIconButtonTier.MICRO,
                                variant = AppIconButtonVariant.GHOST
                            )
                        }

                        // 展开的调用栈行列表
                        AnimatedVisibility(visible = isStackExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = spacing.extraSmall)
                                    .background(
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                        shape = AppShapes.extraSmall
                                    )
                                    .padding(spacing.small),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                event.stackTrace.forEachIndexed { index, frame ->
                                    val isBusinessFrame = frame.contains("com.uiforge.")
                                    val frameColor = if (isBusinessFrame) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                                    }
                                    val fontWeight = if (isBusinessFrame) FontWeight.SemiBold else FontWeight.Normal

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                    ) {
                                        Text(
                                            text = "${index + 1}.".padStart(4, ' '),
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                                        )
                                        Text(
                                            text = frame,
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            fontWeight = fontWeight,
                                            color = frameColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // 无阻塞调用栈时的淡色提示
                    Text(
                        text = stringResource(Res.string.perf_stack_empty_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                        modifier = Modifier.padding(horizontal = spacing.extraSmall, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

private fun formatOneDecimal(value: Double): String {
    val rounded = (round(value * 10) / 10.0)
    return rounded.toString()
}
