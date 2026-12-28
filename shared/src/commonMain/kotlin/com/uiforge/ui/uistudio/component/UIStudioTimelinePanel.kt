package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.ui.common.HorizontalScrollbarAdapter
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.warning
import com.uiforge.ui.theme.warningContainer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*
import kotlin.math.roundToInt

/**
 * UI Studio 底部弹出「时间轴」面板。
 *
 * 1:1 对齐 FairyGUI 时间轴交互与视觉规范：
 * - 顶部标题栏：动效名、时钟图标、播放/暂停、关闭按钮；
 * - 主体左侧固定轨道头：目标图元图标、名称与高亮 warning 色动作类型（如 Alpha、Scale、XY）；
 * - 主体右侧横向滚动时间尺与多轨区：
 *   - 时间刻度尺支持点击/拖拽调整播放头，刻度密度随横向缩放比例 [scale] 自适应；
 *   - 关键帧/补间区间条绘制：圆角补间条、起点圆点、尾端箭头、瞬时关键帧菱形与 Label 红色旗标；
 *   - 贯穿整列高度的红色垂直播放头指示线与顶部锚头；
 * - 底部状态栏：FPS、当前 Frame 帧数、Time 时长与横向视口缩放滑块。
 */
@Composable
fun UIStudioTimelinePanel(
    transition: JsonObject?,
    playheadSec: Float,
    scale: Float,
    isPlaying: Boolean,
    onPlayheadChange: (Float) -> Unit,
    onScaleChange: (Float) -> Unit,
    onTogglePlay: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (transition == null) return

    val spacing = LocalAppSpacing.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val name = transition["name"]?.jsonPrimitive?.contentOrNull ?: "transition"
    val itemsArray = transition["items"] as? JsonArray ?: JsonArray(emptyList())

    // 计算当前动效的总时长，预留富余视野空间
    var maxDuration = 1.0f
    itemsArray.forEach { el ->
        val itObj = el as? JsonObject ?: return@forEach
        val start = itObj["time"]?.jsonPrimitive?.floatOrNull
            ?: itObj["delay"]?.jsonPrimitive?.floatOrNull ?: 0f
        val dur = itObj["duration"]?.jsonPrimitive?.floatOrNull ?: 0f
        val end = start + dur
        if (end > maxDuration) {
            maxDuration = end
        }
    }
    val totalTimelineSec = maxOf(maxDuration + 1.5f, 3.0f)

    // 基准换算：1 秒 = 120.dp * scale
    val pxPerSec = with(density) { (120.dp * scale).toPx() }
    val contentWidthDp = maxOf(600.dp, 120.dp * totalTimelineSec * scale)
    val playheadXDp = 120.dp * playheadSec * scale

    // 左右纵向双轨滚动同步状态与横向滚动状态
    val verticalScrollState = rememberScrollState()
    val horizontalScrollState = rememberScrollState()

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. 顶部标题控制栏
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(spacing.toolPanelHeaderHeight)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = spacing.small)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(spacing.inspectorInlineIconSize),
                        tint = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.width(spacing.extraSmall))

                    Text(
                        text = "${stringResource(Res.string.uistudio_timeline_title)} — $name",
                        style = if (spacing.isCompact) {
                            MaterialTheme.typography.labelMedium
                        } else {
                            MaterialTheme.typography.labelLarge
                        },
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    AppIconButton(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        onClick = onTogglePlay,
                        tier = AppIconButtonTier.COMPACT,
                        contentDescription = stringResource(Res.string.uistudio_timeline_play_tip),
                        tooltip = stringResource(Res.string.uistudio_timeline_play_tip)
                    )

                    Spacer(modifier = Modifier.width(spacing.extraSmall))

                    AppIconButton(
                        imageVector = Icons.Default.Close,
                        onClick = onClose,
                        tier = AppIconButtonTier.COMPACT,
                        contentDescription = stringResource(Res.string.uistudio_timeline_close_tip),
                        tooltip = stringResource(Res.string.uistudio_timeline_close_tip)
                    )
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                thickness = 1.dp
            )

            // 2. 主体左右分栏轨道区
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                // 左侧固定轨道头列（宽 160.dp）
                Column(
                    modifier = Modifier
                        .width(160.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    // 左上方表头（与右侧标尺高度 28.dp 保持对齐）
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .padding(horizontal = spacing.small)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Layers,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "图元 / 动作",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        thickness = 1.dp
                    )

                    // 左侧可滚动轨道头列表
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(verticalScrollState)
                    ) {
                        itemsArray.forEach { el ->
                            val itObj = el as? JsonObject
                            val target = itObj?.get("target")?.jsonPrimitive?.contentOrNull
                                ?: itObj?.get("targetId")?.jsonPrimitive?.contentOrNull ?: "root"
                            val type = itObj?.get("type")?.jsonPrimitive?.contentOrNull ?: "Tween"

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(32.dp)
                                    .padding(horizontal = spacing.small)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Widgets,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )

                                Spacer(modifier = Modifier.width(4.dp))

                                Text(
                                    text = target,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                Surface(
                                    color = MaterialTheme.colorScheme.warningContainer.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(3.dp),
                                    modifier = Modifier.padding(start = 4.dp)
                                ) {
                                    Text(
                                        text = type,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.warning,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }

                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                                thickness = 1.dp
                            )
                        }
                    }
                }

                VerticalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    thickness = 1.dp
                )

                // 右侧横向可滚动时间尺与轨道区
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .horizontalScroll(horizontalScrollState)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(contentWidthDp)
                                .fillMaxHeight()
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                // 2.1 顶部时间刻度尺（高度 28.dp，固定不随纵向卷走）
                                val rulerBg = MaterialTheme.colorScheme.surfaceContainer
                                val rulerTickColor = MaterialTheme.colorScheme.outlineVariant
                                val rulerTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                val labelSmallStyle = MaterialTheme.typography.labelSmall

                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(28.dp)
                                        .background(rulerBg)
                                        .pointerInput(scale, pxPerSec) {
                                            detectTapGestures { offset ->
                                                val sec = (offset.x / pxPerSec).coerceAtLeast(0f)
                                                onPlayheadChange(sec)
                                            }
                                        }
                                        .pointerInput(scale, pxPerSec) {
                                            detectDragGestures(
                                                onDragStart = { offset ->
                                                    val sec = (offset.x / pxPerSec).coerceAtLeast(0f)
                                                    onPlayheadChange(sec)
                                                },
                                                onDrag = { change, _ ->
                                                    change.consume()
                                                    val sec = (change.position.x / pxPerSec).coerceAtLeast(0f)
                                                    onPlayheadChange(sec)
                                                }
                                            )
                                        }
                                ) {
                                    val majorStep = if (scale >= 1.5f) 0.5f else 1.0f
                                    val minorStep = if (scale >= 1.5f) 0.1f else 0.25f
                                    val totalSec = totalTimelineSec

                                    var s = 0f
                                    while (s <= totalSec) {
                                        val x = s * pxPerSec
                                        val remMajor = s % majorStep
                                        val isMajor = remMajor < 0.001f || (majorStep - remMajor) < 0.001f

                                        if (isMajor) {
                                            drawLine(
                                                color = rulerTickColor,
                                                start = Offset(x, size.height - 10f),
                                                end = Offset(x, size.height),
                                                strokeWidth = 1.5f
                                            )
                                            drawText(
                                                textMeasurer = textMeasurer,
                                                text = formatSecText(s),
                                                topLeft = Offset(x + 3f, 2f),
                                                style = labelSmallStyle.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                    color = rulerTextColor
                                                )
                                            )
                                        } else {
                                            drawLine(
                                                color = rulerTickColor.copy(alpha = 0.5f),
                                                start = Offset(x, size.height - 5f),
                                                end = Offset(x, size.height),
                                                strokeWidth = 1f
                                            )
                                        }
                                        s += minorStep
                                    }

                                    // 底部分割线
                                    drawLine(
                                        color = rulerTickColor,
                                        start = Offset(0f, size.height),
                                        end = Offset(size.width, size.height),
                                        strokeWidth = 1f
                                    )
                                }

                                // 2.2 轨道内容呈现区（纵向滚动与左侧轨道头同步）
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .verticalScroll(verticalScrollState)
                                ) {
                                    itemsArray.forEach { el ->
                                        val itObj = el as? JsonObject
                                        val startTimeSec = itObj?.get("time")?.jsonPrimitive?.floatOrNull
                                            ?: itObj?.get("delay")?.jsonPrimitive?.floatOrNull ?: 0f
                                        val durationSec = itObj?.get("duration")?.jsonPrimitive?.floatOrNull ?: 0f
                                        val isTween = itObj?.get("tween")?.jsonPrimitive?.booleanOrNull
                                            ?: (durationSec > 0f)
                                        val label = itObj?.get("label")?.jsonPrimitive?.contentOrNull

                                        val startXDp = 120.dp * startTimeSec * scale
                                        val barWidthDp = (120.dp * durationSec * scale).coerceAtLeast(16.dp)

                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(32.dp)
                                        ) {
                                            // 垂直网格刻度细线背景
                                            Canvas(modifier = Modifier.fillMaxSize()) {
                                                val majorStep = if (scale >= 1.5f) 0.5f else 1.0f
                                                var s = 0f
                                                while (s <= totalTimelineSec) {
                                                    val x = s * pxPerSec
                                                    drawLine(
                                                        color = Color.LightGray.copy(alpha = 0.12f),
                                                        start = Offset(x, 0f),
                                                        end = Offset(x, size.height),
                                                        strokeWidth = 1f
                                                    )
                                                    s += majorStep
                                                }
                                            }

                                            // 补间区间条或瞬时关键帧
                                            if (isTween && durationSec > 0f) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .offset(x = startXDp, y = 7.dp)
                                                        .width(barWidthDp)
                                                        .height(18.dp)
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f))
                                                        .border(
                                                            BorderStroke(
                                                                1.dp,
                                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                                                            ),
                                                            RoundedCornerShape(4.dp)
                                                        )
                                                        .padding(horizontal = 4.dp)
                                                ) {
                                                    // 起点实心圆点
                                                    Box(
                                                        modifier = Modifier
                                                            .size(6.dp)
                                                            .clip(CircleShape)
                                                            .background(MaterialTheme.colorScheme.primary)
                                                    )

                                                    if (barWidthDp > 42.dp) {
                                                        Spacer(modifier = Modifier.weight(1f))
                                                        Text(
                                                            text = "${formatSecText(durationSec)}s",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Clip
                                                        )
                                                        Spacer(modifier = Modifier.weight(1f))
                                                    } else {
                                                        Spacer(modifier = Modifier.weight(1f))
                                                    }

                                                    // 尾部箭头指示
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(10.dp)
                                                    )
                                                }
                                            } else {
                                                // 瞬时动作关键帧菱形锚点
                                                Box(
                                                    modifier = Modifier
                                                        .offset(x = (startXDp - 5.dp).coerceAtLeast(0.dp), y = 10.dp)
                                                        .size(11.dp)
                                                        .rotate(45f)
                                                        .clip(RoundedCornerShape(2.dp))
                                                        .background(MaterialTheme.colorScheme.tertiary)
                                                        .border(
                                                            BorderStroke(
                                                                1.dp,
                                                                MaterialTheme.colorScheme.onTertiary.copy(alpha = 0.8f)
                                                            ),
                                                            RoundedCornerShape(2.dp)
                                                        )
                                                )
                                            }

                                            // 关键帧 Label 旗标文字
                                            if (!label.isNullOrBlank()) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .offset(x = startXDp, y = 0.dp)
                                                        .padding(top = 1.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Flag,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                    Text(
                                                        text = label,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = MaterialTheme.colorScheme.error,
                                                        maxLines = 1
                                                    )
                                                }
                                            }

                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                                                thickness = 1.dp,
                                                modifier = Modifier.align(Alignment.BottomCenter)
                                            )
                                        }
                                    }
                                }
                            }

                            // 2.3 贯穿整列高度的红色垂直播放头线与顶部锚头
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .offset(x = (playheadXDp - 5.dp).coerceAtLeast(0.dp))
                                    .width(10.dp)
                            ) {
                                // 顶部倒梯形/红框锚头
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .size(width = 10.dp, height = 12.dp)
                                        .clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
                                        .background(MaterialTheme.colorScheme.error)
                                )

                                // 垂直播放头细线
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 10.dp)
                                        .width(1.5.dp)
                                        .fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.error)
                                )
                            }
                        }
                    }

                    // 底部横向滚动条适配器
                    HorizontalScrollbarAdapter(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(),
                        scrollState = horizontalScrollState
                    )
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                thickness = 1.dp
            )

            // 3. 底部状态栏
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = spacing.medium)
                ) {
                    Text(
                        text = stringResource(Res.string.uistudio_timeline_fps, 24),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text(
                        text = " · ",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    Text(
                        text = stringResource(
                            Res.string.uistudio_timeline_frame,
                            (playheadSec * 24f).toInt()
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text(
                        text = " · ",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    Text(
                        text = stringResource(
                            Res.string.uistudio_timeline_time,
                            formatTimeText(playheadSec)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    Icon(
                        imageVector = Icons.Default.ZoomIn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )

                    Spacer(modifier = Modifier.width(spacing.extraSmall))

                    Slider(
                        value = scale,
                        onValueChange = onScaleChange,
                        valueRange = 0.5f..4.0f,
                        modifier = Modifier.width(110.dp)
                    )

                    Spacer(modifier = Modifier.width(spacing.extraSmall))

                    Text(
                        text = "${(scale * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(38.dp)
                    )
                }
            }
        }
    }
}

/**
 * 纯 Kotlin 格式化时间为 2 位小数纯文本（如 "0.30"）。
 */
private fun formatTimeText(sec: Float): String {
    val hundredths = (sec * 100).roundToInt()
    val s = hundredths / 100
    val rem = hundredths % 100
    val remStr = if (rem < 10) "0$rem" else "$rem"
    return "$s.$remStr"
}

/**
 * 纯 Kotlin 格式化时间刻度文本（如 "0", "0.5", "1.25"）。
 */
private fun formatSecText(sec: Float): String {
    val hundredths = (sec * 100).roundToInt()
    val s = hundredths / 100
    val rem = hundredths % 100
    return when {
        rem == 0 -> "$s"
        rem % 10 == 0 -> "$s.${rem / 10}"
        rem < 10 -> "$s.0$rem"
        else -> "$s.$rem"
    }
}
