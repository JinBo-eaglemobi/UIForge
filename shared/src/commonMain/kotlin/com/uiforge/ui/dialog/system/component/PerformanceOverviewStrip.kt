package com.uiforge.ui.dialog.system.component

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.uiforge.model.LivePerformanceSummary
import com.uiforge.model.SystemMetricsSnapshot
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*
import kotlin.math.round

/**
 * 实时性能概览条形卡片
 */
@Composable
fun PerformanceOverviewStrip(
    summary: LivePerformanceSummary,
    systemSample: SystemMetricsSnapshot?,
    onTriggerGc: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = spacing.extraSmall
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.medium, vertical = spacing.small),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(spacing.large),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1. 实时 FPS
                val fpsColor = when {
                    summary.currentFps >= 55 -> MaterialTheme.colorScheme.primary
                    summary.currentFps >= 30 -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.error
                }
                Column {
                    Text(
                        text = stringResource(Res.string.perf_overview_fps),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${summary.currentFps} FPS",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = fpsColor
                    )
                }

                // 2. 平均 / P95 耗时
                Column {
                    Text(
                        text = stringResource(Res.string.perf_overview_avg_ms),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val avgStr = formatOneDecimal(summary.avgFrameMs)
                    val p95Str = formatOneDecimal(summary.p95FrameMs)
                    Text(
                        text = "$avgStr / $p95Str ms",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // 3. 峰值帧耗时
                Column {
                    Text(
                        text = stringResource(Res.string.perf_overview_max_ms),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val maxWinStr = formatOneDecimal(summary.maxFrameMsInWindow)
                    Text(
                        text = "$maxWinStr ms",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (summary.maxFrameMsInWindow >= 50.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }

                // 4. 总掉帧数（含分级统计）
                Column {
                    Text(
                        text = stringResource(Res.string.perf_overview_drops),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                    ) {
                        Text(
                            text = "${summary.totalDropCount}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (summary.totalDropCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "(中 ${summary.moderateDropCount} / 严 ${summary.severeDropCount} / 极 ${summary.criticalDropCount})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // 5. 堆内存
                Column {
                    Text(
                        text = stringResource(Res.string.perf_overview_heap),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val heapText = systemSample?.processMemory?.let {
                        val usedMb = it.heapUsedBytes / (1024 * 1024)
                        val maxMb = it.heapMaxBytes / (1024 * 1024)
                        "$usedMb / $maxMb MB"
                    } ?: "- MB"
                    Text(
                        text = heapText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // 6. 进程 CPU
                Column {
                    Text(
                        text = stringResource(Res.string.perf_overview_cpu),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val cpuText = systemSample?.cpu?.processCpuPercent?.let {
                        "${formatOneDecimal(it.toDouble())}%"
                    } ?: "-%"
                    Text(
                        text = cpuText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(Modifier.width(spacing.medium))

            // 7. 手动 GC 按钮
            AppButton(
                text = stringResource(Res.string.perf_overview_gc_btn),
                onClick = onTriggerGc,
                tier = AppButtonTier.COMPACT,
                variant = AppButtonVariant.OUTLINED,
                icon = Icons.Default.CleaningServices
            )
        }
    }
}

private fun formatOneDecimal(value: Double): String {
    val rounded = (round(value * 10) / 10.0)
    return rounded.toString()
}
