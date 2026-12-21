package com.uiforge.ui

import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPosition
import com.uiforge.manager.ConfigManager
import java.awt.GraphicsConfiguration
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit
import kotlin.math.roundToInt

/**
 * 桌面窗口尺寸与位置归一化百分比配置数据模型
 */
data class DesktopWindowBoundsConfig(
    val size: DpSize,
    val position: WindowPosition,
    val widthRatio: Float,
    val heightRatio: Float,
    val xRatio: Float,
    val yRatio: Float,
    val pixelWidth: Int,
    val pixelHeight: Int,
    val pixelX: Int,
    val pixelY: Int
)

/**
 * 桌面主窗口与独立副窗体尺寸/位置归一化百分比持久化与恢复支持工具
 */
object DesktopWindowBoundsSupport {

    /**
     * 计算当前默认屏幕可用工作区 bounds（避让系统任务栏等 Insets）
     */
    fun getUsableBounds(gc: GraphicsConfiguration? = null): Rectangle {
        val targetGc = gc ?: runCatching {
            GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
        }.getOrNull()

        if (targetGc == null) {
            return Rectangle(0, 0, 1920, 1080)
        }

        val insets = Toolkit.getDefaultToolkit().getScreenInsets(targetGc)
        val screenBounds = targetGc.bounds
        val usableX = screenBounds.x + insets.left
        val usableY = screenBounds.y + insets.top
        val usableWidth = (screenBounds.width - insets.left - insets.right).coerceAtLeast(100)
        val usableHeight = (screenBounds.height - insets.top - insets.bottom).coerceAtLeast(100)
        return Rectangle(usableX, usableY, usableWidth, usableHeight)
    }

    /**
     * 读取并恢复窗口规格配置
     *
     * 严格校验规则：
     * 任意键值缺失、toFloatOrNull 失败、!isFinite()、或
     * widthRatio !in 0.30f..1.0f、heightRatio !in 0.30f..1.0f、xRatio !in 0f..0.95f、yRatio !in 0f..0.95f，
     * 直接判定非法抛弃，回退默认比例并居中对齐，不做任何旧版绝对 dp 兼容。
     */
    suspend fun restoreWindowSpec(
        configManager: ConfigManager,
        keyPrefix: String,
        defaultWidthRatio: Float,
        defaultHeightRatio: Float,
        gc: GraphicsConfiguration? = null
    ): DesktopWindowBoundsConfig {
        val usableBounds = getUsableBounds(gc)

        val rawWidthRatio = configManager.loadKey("${keyPrefix}_WIDTH_RATIO")
        val rawHeightRatio = configManager.loadKey("${keyPrefix}_HEIGHT_RATIO")
        val rawXRatio = configManager.loadKey("${keyPrefix}_X_RATIO")
        val rawYRatio = configManager.loadKey("${keyPrefix}_Y_RATIO")

        val widthRatio = rawWidthRatio?.toFloatOrNull()
        val heightRatio = rawHeightRatio?.toFloatOrNull()
        val xRatio = rawXRatio?.toFloatOrNull()
        val yRatio = rawYRatio?.toFloatOrNull()

        val isValid = widthRatio != null && widthRatio.isFinite() && widthRatio in 0.30f..1.0f &&
            heightRatio != null && heightRatio.isFinite() && heightRatio in 0.30f..1.0f &&
            xRatio != null && xRatio.isFinite() && xRatio in 0f..0.95f &&
            yRatio != null && yRatio.isFinite() && yRatio in 0f..0.95f

        if (isValid) {
            val targetWidth = (usableBounds.width * widthRatio).roundToInt().coerceAtLeast(100)
            val targetHeight = (usableBounds.height * heightRatio).roundToInt().coerceAtLeast(100)
            val targetX = (usableBounds.x + usableBounds.width * xRatio).roundToInt()
            val targetY = (usableBounds.y + usableBounds.height * yRatio).roundToInt()

            return DesktopWindowBoundsConfig(
                size = DpSize(targetWidth.dp, targetHeight.dp),
                position = WindowPosition(targetX.dp, targetY.dp),
                widthRatio = widthRatio,
                heightRatio = heightRatio,
                xRatio = xRatio,
                yRatio = yRatio,
                pixelWidth = targetWidth,
                pixelHeight = targetHeight,
                pixelX = targetX,
                pixelY = targetY
            )
        }

        // 校验失败或首次启动：回退默认值并居中对齐
        val fallbackWidthRatio = defaultWidthRatio.coerceIn(0.30f, 1.0f)
        val fallbackHeightRatio = defaultHeightRatio.coerceIn(0.30f, 1.0f)
        val targetWidth = (usableBounds.width * fallbackWidthRatio).roundToInt().coerceAtLeast(100)
        val targetHeight = (usableBounds.height * fallbackHeightRatio).roundToInt().coerceAtLeast(100)
        val targetX = usableBounds.x + (usableBounds.width - targetWidth) / 2
        val targetY = usableBounds.y + (usableBounds.height - targetHeight) / 2

        val calculatedXRatio = (targetX - usableBounds.x).toFloat() / usableBounds.width
        val calculatedYRatio = (targetY - usableBounds.y).toFloat() / usableBounds.height

        return DesktopWindowBoundsConfig(
            size = DpSize(targetWidth.dp, targetHeight.dp),
            position = WindowPosition.Aligned(Alignment.Center),
            widthRatio = fallbackWidthRatio,
            heightRatio = fallbackHeightRatio,
            xRatio = calculatedXRatio,
            yRatio = calculatedYRatio,
            pixelWidth = targetWidth,
            pixelHeight = targetHeight,
            pixelX = targetX,
            pixelY = targetY
        )
    }

    /**
     * 将当前浮动窗口尺寸与坐标换算为 0f..1f 比例并持久化写入
     */
    suspend fun saveWindowBoundsRatios(
        configManager: ConfigManager,
        keyPrefix: String,
        widthDp: Float,
        heightDp: Float,
        posX: Float,
        posY: Float,
        usableBounds: Rectangle = getUsableBounds()
    ) {
        if (!widthDp.isFinite() || !heightDp.isFinite() || !posX.isFinite() || !posY.isFinite()) return
        if (usableBounds.width <= 0 || usableBounds.height <= 0) return

        val widthRatio = (widthDp / usableBounds.width).coerceIn(0f, 1f)
        val heightRatio = (heightDp / usableBounds.height).coerceIn(0f, 1f)
        val xRatio = ((posX - usableBounds.x) / usableBounds.width).coerceIn(0f, 1f)
        val yRatio = ((posY - usableBounds.y) / usableBounds.height).coerceIn(0f, 1f)

        configManager.saveKey("${keyPrefix}_WIDTH_RATIO", widthRatio.toString())
        configManager.saveKey("${keyPrefix}_HEIGHT_RATIO", heightRatio.toString())
        configManager.saveKey("${keyPrefix}_X_RATIO", xRatio.toString())
        configManager.saveKey("${keyPrefix}_Y_RATIO", yRatio.toString())
    }
}
