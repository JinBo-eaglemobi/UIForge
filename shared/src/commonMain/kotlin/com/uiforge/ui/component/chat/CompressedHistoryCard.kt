package com.uiforge.ui.component.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.formatTimestamp
import com.uiforge.model.chat.ChatCompressionRecord
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.markdown.AppMarkdown
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.badgeBackground

/**
 * 长对话上下文压缩与记忆结晶常驻时间线卡片（对齐 OpenCode 风格）。
 *
 * 支持两种模式：
 * 1. **时间线结构化模式**（传入 [record]）：常驻在消息流发生压缩的精确位置，进行中显示转圈，
 *    完成后折叠显示触发来源、执行模式、节省 Token 与换锚状态胶囊；点击展开可查看完整统计明细与设计记忆 Markdown。
 * 2. **旧会话顶部兼容模式**（[record] 为空）：展示历史已压缩总数与汇总设计记忆。
 *
 * @param compressedCount 已被压缩提炼的历史消息总数
 * @param summaryMarkdown 提炼出的核心设计记忆与图元拓扑 Markdown 正文
 * @param estimatedTokensSaved 预估节省的 Token 总数
 * @param record 可选的结构化压缩留痕元数据（用于时间线常驻节点）
 * @param timestamp 可选的触发时间戳（毫秒）
 * @param onRecompress 可选的重新提炼回调
 * @param modifier 修饰符
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompressedHistoryCard(
    compressedCount: Int,
    summaryMarkdown: String,
    estimatedTokensSaved: Int,
    record: ChatCompressionRecord? = null,
    timestamp: Long = 0L,
    onRecompress: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val effectiveSummary = record?.summaryMarkdown?.takeIf { it.isNotBlank() } ?: summaryMarkdown
    val effectiveCompressedCount = record?.compressedCount ?: compressedCount
    val effectiveTokensSaved = record?.estimatedTokensSaved ?: estimatedTokensSaved.toLong()
    val isRunning = record?.isRunning == true

    if (record == null && effectiveCompressedCount <= 0 && effectiveSummary.isBlank()) return

    val spacing = LocalAppSpacing.current
    var isExpanded by remember(record?.isRunning) { mutableStateOf(false) }

    val triggerLabel = when (record?.triggerSource) {
        "manual" -> "手动触发"
        "open_auto_repair" -> "打开时自动修复"
        "preflight_auto" -> "提问前自动"
        "preflight_repair" -> "存量超限修复"
        "loop_pivot" -> "工具循环主动换锚"
        "overflow_heal" -> {
            val attempt = record.healAttempt
            val max = record.healMaxAttempts
            if (attempt != null && max != null) "超限自愈 ($attempt/$max)" else "超限自愈"
        }
        else -> null
    }

    val modeLabel = when (record?.mode) {
        "local_fallback" -> "本地兜底"
        "llm_summary" -> "LLM 摘要"
        else -> null
    }

    val titleText = when {
        record == null && effectiveCompressedCount > 0 -> "已结晶压缩 $effectiveCompressedCount 条前序历史"
        record == null -> "长对话设计记忆与约束"
        isRunning && triggerLabel != null -> "正在压缩上下文 · $triggerLabel"
        isRunning -> "正在压缩上下文..."
        triggerLabel != null -> "上下文压缩 · $triggerLabel"
        else -> "上下文压缩"
    }

    val isFallback = record?.mode == "local_fallback"
    val containerColor = when {
        isRunning -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        isFallback -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(
            1.dp,
            if (isRunning) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
            .animateContentSize()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.small)
        ) {
            // 顶栏操作与状态区（双行响应式：首行标题+操作，次行状态胶囊自动换行，杜绝窄面板挤压竖排）
            DisableSelection {
                Column(
                    verticalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.small),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(spacing.iconInlineSize),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = if (isFallback) Icons.Default.Info else Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = if (isFallback) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(spacing.iconCompactSize)
                            )
                        }

                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        // 右侧操作区：重新提炼与展开/折叠
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                        ) {
                            if (onRecompress != null && !isRunning) {
                                AppIconButton(
                                    onClick = onRecompress,
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "重新提炼",
                                    tooltip = "重新提炼并更新设计记忆",
                                    tier = AppIconButtonTier.COMPACT,
                                    variant = AppIconButtonVariant.GHOST,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            AppButton(
                                onClick = { isExpanded = !isExpanded },
                                text = if (isExpanded) "收起详情" else "展开详情",
                                trailingIcon = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                tier = AppButtonTier.COMPACT,
                                variant = AppButtonVariant.GHOST
                            )
                        }
                    }

                    val hasStatusChips = isRunning ||
                        modeLabel != null ||
                        (!isRunning && effectiveTokensSaved > 0L) ||
                        (!isRunning && record?.clearedInteractionAnchor == true)
                    if (hasStatusChips) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                            modifier = Modifier.padding(start = spacing.iconCompactSize + spacing.small)
                        ) {
                            if (isRunning) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = "压缩中",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = spacing.small, vertical = 2.dp)
                                    )
                                }
                            } else if (modeLabel != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.badgeBackground
                                ) {
                                    Text(
                                        text = modeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = spacing.small, vertical = 2.dp)
                                    )
                                }
                            }

                            if (!isRunning && effectiveTokensSaved > 0L) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.badgeBackground
                                ) {
                                    Text(
                                        text = "节省 ~${effectiveTokensSaved} Tokens",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = spacing.small, vertical = 2.dp)
                                    )
                                }
                            }

                            if (!isRunning && record?.clearedInteractionAnchor == true) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.badgeBackground
                                ) {
                                    Text(
                                        text = "已换锚",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = spacing.small, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(spacing.small),
                    modifier = Modifier.padding(top = spacing.small)
                ) {
                    // 结构化压缩指标明细面板
                    if (record != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(spacing.small)
                            ) {
                                Text(
                                    text = "压缩明细",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = buildString {
                                        append("触发方式：${triggerLabel ?: record.triggerSource}")
                                        append("  |  执行模式：${if (isRunning) "执行中" else (modeLabel ?: record.mode)}")
                                        if (timestamp > 0L) {
                                            append("  |  时间：${formatTimestamp(timestamp, "MM-dd HH:mm:ss")}")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!isRunning) {
                                    Text(
                                        text = buildString {
                                            append("已压缩消息：$effectiveCompressedCount 条")
                                            append("  |  保留活跃消息：${record.keptCount} 条")
                                            if (effectiveTokensSaved > 0L) {
                                                append("  |  预估节省：~${effectiveTokensSaved} Tokens")
                                            }
                                            append("  |  会话锚点：${if (record.clearedInteractionAnchor) "已清空换锚" else "保留"}")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (record.tokensBefore > 0L || record.windowLimit > 0L) {
                                    val ratioText = if (record.tokensBefore > 0L && record.windowLimit > 0L) {
                                        val percent = ((record.tokensBefore * 1000L) / record.windowLimit) / 10.0
                                        "（约 $percent%）"
                                    } else ""
                                    Text(
                                        text = "Token 水位：${if (record.tokensBefore > 0L) record.tokensBefore.toString() else "未知"} / ${if (record.windowLimit > 0L) record.windowLimit.toString() else "未知"}$ratioText",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (record.triggerDetail.isNotBlank()) {
                                    Text(
                                        text = "触发详情：${record.triggerDetail}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // 内层摘要底板（嵌套圆角守恒 8dp，曲率视觉协调）
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.padding(spacing.small)) {
                            AppMarkdown(
                                content = effectiveSummary.ifBlank {
                                    if (isRunning) "（正在提炼设计记忆，完成后自动更新…）" else "（暂无详细设计记忆内容）"
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}
