package com.uiforge.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.service.PerformanceMonitor
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.success
import kotlin.math.round

/**
 * 全平台通用实时帧率监控 (FPS HUD) 底部状态栏微胶囊组件。
 *
 * 订阅全天候统一帧性能监视器 [PerformanceMonitor]，
 * 采用紧凑等宽排版展示实时刷新率与单帧耗时，掉帧时自动高亮告警色，支持点击直达性能监控窗口。
 *
 * @param visible 是否可见
 * @param modifier 外部定位与边距修饰符
 * @param onClick 点击胶囊回调（通常用于打开独立性能监控窗口）
 */
@Composable
fun FpsHudOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    if (!visible) return

    val summary by PerformanceMonitor.summary.collectAsState()
    val thresholdConfig by PerformanceMonitor.thresholdConfig.collectAsState()

    val fpsText = "${summary.currentFps} FPS · ${formatOneDecimal(summary.avgFrameMs)}ms"

    val isDropped = summary.currentFps < thresholdConfig.minFpsThreshold ||
            summary.avgFrameMs > thresholdConfig.maxFrameMsThreshold

    val contentColor = if (isDropped) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val dotColor = if (isDropped) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.success
    }

    val backgroundColor = if (isDropped) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    }

    val borderStroke = BorderStroke(
        1.dp,
        if (isDropped) MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    )

    val interactiveModifier = if (onClick != null) {
        Modifier
            .clickable { onClick() }
            .tip("点击打开性能监控与掉帧堆栈分析")
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .clip(AppShapes.small)
            .background(backgroundColor, AppShapes.small)
            .border(borderStroke, AppShapes.small)
            .then(interactiveModifier)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(dotColor, shape = CircleShape)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = fpsText,
                color = contentColor,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                )
            )
        }
    }
}

private fun formatOneDecimal(value: Double): String {
    val rounded = round(value * 10) / 10.0
    return rounded.toString()
}
