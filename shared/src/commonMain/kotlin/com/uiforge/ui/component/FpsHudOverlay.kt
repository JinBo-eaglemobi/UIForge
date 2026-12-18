package com.uiforge.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.service.PerformanceMonitor
import com.uiforge.ui.theme.AppShapes
import kotlin.math.round

/**
 * 全平台通用实时帧率监控 (FPS HUD) 悬浮胶囊组件。
 *
 * 订阅全天候统一帧性能监视器 [PerformanceMonitor]，
 * 采用半透明药丸等宽排版展示实时刷新率与单帧耗时，且不拦截任何用户指针交互。
 *
 * @param visible 是否可见
 * @param modifier 外部定位与边距修饰符
 */
@Composable
fun FpsHudOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    val summary by PerformanceMonitor.summary.collectAsState()
    val fpsText = "${summary.currentFps} FPS · ${formatOneDecimal(summary.avgFrameMs)}ms"

    Surface(
        modifier = modifier,
        shape = AppShapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.86f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Text(
            text = fpsText,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium
            ),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private fun formatOneDecimal(value: Double): String {
    val rounded = round(value * 10) / 10.0
    return rounded.toString()
}
