package com.uiforge.service.game

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import com.uiforge.model.export.EmbeddedPreviewAudioState
import java.awt.BasicStroke
import java.awt.Color as AwtColor
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelListener
import java.awt.geom.Arc2D
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.ToolTipManager
import kotlin.math.roundToInt

/**
 * 内置预览独立窗口右侧工具按钮组与音频控制条（原生 Swing 实现）。
 *
 * 由于 JCEF（`isOffscreenRendered = false`）使用原生 HWND 窗口渲染，Compose 轻量级 Skia Tooltip
 * 会被其 Airspace 遮挡。本组件使用原生 Swing 控件并启用 Heavyweight `ToolTipManager`，
 * 确保悬停提示以 OS 原生顶层弹出窗口显示，稳定浮于内置浏览器画面之上。
 */
@Composable
internal fun EmbeddedPreviewToolbarActions(
    audioState: EmbeddedPreviewAudioState,
    muteTooltip: String,
    volumeTooltip: String,
    refreshTooltip: String,
    devToolsTooltip: String,
    openExternalTooltip: String,
    onToggleMute: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onVolumeChangeFinished: (Int) -> Unit,
    onVolumeStep: (Int) -> Unit,
    onRefresh: () -> Unit,
    onOpenDevTools: () -> Unit,
    onOpenExternal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    // 使用不透明合成底色，同时传给 SwingPanel.background 与 JPanel.background，彻底消除上下 1px 白边
    val barBgCompose = colorScheme.surfaceVariant.copy(alpha = 0.35f).compositeOver(colorScheme.background)
    val barBg = barBgCompose.toAwtColor()
    val iconColor = colorScheme.onSurfaceVariant.toAwtColor()
    val iconHoverColor = colorScheme.onSurface.toAwtColor()
    val hoverBg = colorScheme.onSurface.copy(alpha = 0.08f).compositeOver(barBgCompose).toAwtColor()
    val pressedBg = colorScheme.onSurface.copy(alpha = 0.14f).compositeOver(barBgCompose).toAwtColor()

    // 静音激活态语义色
    val mutedIconColor = colorScheme.error.toAwtColor()
    val mutedIdleBg = colorScheme.error.copy(alpha = 0.12f).compositeOver(barBgCompose).toAwtColor()
    val mutedHoverBg = colorScheme.error.copy(alpha = 0.18f).compositeOver(barBgCompose).toAwtColor()
    val mutedPressedBg = colorScheme.error.copy(alpha = 0.24f).compositeOver(barBgCompose).toAwtColor()

    // 滑块与分割线语义色
    val sliderActiveTrack = colorScheme.primary.toAwtColor()
    val sliderInactiveTrack = colorScheme.outlineVariant.copy(alpha = 0.65f).compositeOver(barBgCompose).toAwtColor()
    val sliderMutedTrack = colorScheme.outlineVariant.copy(alpha = 0.40f).compositeOver(barBgCompose).toAwtColor()
    val sliderThumb = colorScheme.primary.toAwtColor()
    val sliderThumbMuted = colorScheme.onSurfaceVariant.copy(alpha = 0.55f).compositeOver(barBgCompose).toAwtColor()
    val sliderThumbHalo = colorScheme.primary.copy(alpha = 0.20f).toAwtColor()
    val dividerColor = colorScheme.outlineVariant.copy(alpha = 0.50f).compositeOver(barBgCompose).toAwtColor()
    val percentTextColor = if (audioState.isMuted) {
        colorScheme.onSurfaceVariant.copy(alpha = 0.55f).compositeOver(barBgCompose).toAwtColor()
    } else {
        iconColor
    }

    DisposableEffect(Unit) {
        HeavyweightToolTipGuard.acquire()
        onDispose {
            HeavyweightToolTipGuard.release()
        }
    }

    // spec-exempt: 内置浏览器下方为 JCEF 原生 HWND 窗口，必须使用 Swing Heavyweight Tooltip 突破 Airspace 遮挡
    SwingPanel(
        background = barBgCompose,
        modifier = modifier
            .width(250.dp)
            .height(28.dp),
        factory = {
            ToolbarActionsPanel(barBg, dividerColor).apply {
                muteButton.addActionListener { callbackHolder.onToggleMute() }
                refreshButton.addActionListener { callbackHolder.onRefresh() }
                devToolsButton.addActionListener { callbackHolder.onOpenDevTools() }
                openExternalButton.addActionListener { callbackHolder.onOpenExternal() }
            }
        },
        update = { panel ->
            panel.callbackHolder.onToggleMute = onToggleMute
            panel.callbackHolder.onVolumeChange = onVolumeChange
            panel.callbackHolder.onVolumeChangeFinished = onVolumeChangeFinished
            panel.callbackHolder.onVolumeStep = onVolumeStep
            panel.callbackHolder.onRefresh = onRefresh
            panel.callbackHolder.onOpenDevTools = onOpenDevTools
            panel.callbackHolder.onOpenExternal = onOpenExternal

            panel.background = barBg
            var ancestor = panel.parent
            repeat(3) {
                ancestor?.let { container ->
                    container.background = barBg
                    ancestor = container.parent
                }
            }
            panel.updateState(
                audioState = audioState,
                muteTooltip = muteTooltip,
                volumeTooltip = volumeTooltip,
                refreshTooltip = refreshTooltip,
                devToolsTooltip = devToolsTooltip,
                openExternalTooltip = openExternalTooltip,
                iconColor = iconColor,
                iconHoverColor = iconHoverColor,
                hoverBg = hoverBg,
                pressedBg = pressedBg,
                mutedIconColor = mutedIconColor,
                mutedIdleBg = mutedIdleBg,
                mutedHoverBg = mutedHoverBg,
                mutedPressedBg = mutedPressedBg,
                sliderActiveTrack = sliderActiveTrack,
                sliderInactiveTrack = sliderInactiveTrack,
                sliderMutedTrack = sliderMutedTrack,
                sliderThumb = sliderThumb,
                sliderThumbMuted = sliderThumbMuted,
                sliderThumbHalo = sliderThumbHalo,
                dividerColor = dividerColor,
                percentTextColor = percentTextColor
            )
        }
    )
}

private class ToolbarCallbackHolder(
    var onToggleMute: () -> Unit = {},
    var onVolumeChange: (Int) -> Unit = {},
    var onVolumeChangeFinished: (Int) -> Unit = {},
    var onVolumeStep: (Int) -> Unit = {},
    var onRefresh: () -> Unit = {},
    var onOpenDevTools: () -> Unit = {},
    var onOpenExternal: () -> Unit = {}
)

private enum class ToolbarGlyph {
    VOLUME_MUTED,
    VOLUME_LOW,
    VOLUME_MEDIUM,
    VOLUME_HIGH,
    REFRESH,
    DEVTOOLS,
    OPEN_EXTERNAL
}

private class ToolbarActionsPanel(
    initialBackground: AwtColor,
    initialDividerColor: AwtColor
) : JPanel() {
    val callbackHolder = ToolbarCallbackHolder()

    val muteButton = NativeToolbarIconButton(ToolbarGlyph.VOLUME_HIGH)
    val volumeSlider = NativeToolbarVolumeSlider(
        onVolumeChanging = { callbackHolder.onVolumeChange(it) },
        onVolumeChangeFinished = { callbackHolder.onVolumeChangeFinished(it) },
        onVolumeStep = { callbackHolder.onVolumeStep(it) }
    )
    val volumeLabel = JLabel().apply {
        val labelSize = Dimension(34, 28)
        preferredSize = labelSize
        minimumSize = labelSize
        maximumSize = labelSize
        horizontalAlignment = SwingConstants.RIGHT
        alignmentY = CENTER_ALIGNMENT
        font = Font(Font.MONOSPACED, Font.PLAIN, 11)
        isOpaque = false
        border = null
    }
    val divider = NativeToolbarDivider(initialDividerColor)
    val refreshButton = NativeToolbarIconButton(ToolbarGlyph.REFRESH)
    val devToolsButton = NativeToolbarIconButton(ToolbarGlyph.DEVTOOLS)
    val openExternalButton = NativeToolbarIconButton(ToolbarGlyph.OPEN_EXTERNAL)

    init {
        layout = BoxLayout(this, BoxLayout.X_AXIS)
        isOpaque = true
        background = initialBackground
        border = null

        // 静音按钮与音量百分比标签挂载滚轮步进调节
        val wheelListener = MouseWheelListener { e ->
            if (e.wheelRotation != 0) {
                val step = if (e.wheelRotation < 0) {
                    EmbeddedPreviewAudioState.WHEEL_STEP_PERCENT
                } else {
                    -EmbeddedPreviewAudioState.WHEEL_STEP_PERCENT
                }
                callbackHolder.onVolumeStep(step)
                e.consume()
            }
        }
        muteButton.addMouseWheelListener(wheelListener)
        volumeLabel.addMouseWheelListener(wheelListener)

        // 严格单行水平排布（28 + 4 + 72 + 2 + 34 + 6 + 1 + 6 + 28 + 4 + 28 + 4 + 28 = 245px，容器 250dp 留 5px 余量，零裁切）
        add(Box.createHorizontalGlue())
        add(muteButton)
        add(Box.createHorizontalStrut(4))
        add(volumeSlider)
        add(Box.createHorizontalStrut(2))
        add(volumeLabel)
        add(Box.createHorizontalStrut(6))
        add(divider)
        add(Box.createHorizontalStrut(6))
        add(refreshButton)
        add(Box.createHorizontalStrut(4))
        add(devToolsButton)
        add(Box.createHorizontalStrut(4))
        add(openExternalButton)
    }

    fun updateState(
        audioState: EmbeddedPreviewAudioState,
        muteTooltip: String,
        volumeTooltip: String,
        refreshTooltip: String,
        devToolsTooltip: String,
        openExternalTooltip: String,
        iconColor: AwtColor,
        iconHoverColor: AwtColor,
        hoverBg: AwtColor,
        pressedBg: AwtColor,
        mutedIconColor: AwtColor,
        mutedIdleBg: AwtColor,
        mutedHoverBg: AwtColor,
        mutedPressedBg: AwtColor,
        sliderActiveTrack: AwtColor,
        sliderInactiveTrack: AwtColor,
        sliderMutedTrack: AwtColor,
        sliderThumb: AwtColor,
        sliderThumbMuted: AwtColor,
        sliderThumbHalo: AwtColor,
        dividerColor: AwtColor,
        percentTextColor: AwtColor
    ) {
        // 1. 静音按钮状态与图标计算
        val isMutedOrZero = audioState.isMuted || audioState.displayVolumePercent <= 0
        val volumeGlyph = when {
            isMutedOrZero -> ToolbarGlyph.VOLUME_MUTED
            audioState.displayVolumePercent in 1..33 -> ToolbarGlyph.VOLUME_LOW
            audioState.displayVolumePercent in 34..66 -> ToolbarGlyph.VOLUME_MEDIUM
            else -> ToolbarGlyph.VOLUME_HIGH
        }

        if (isMutedOrZero) {
            muteButton.applyState(
                tooltip = muteTooltip,
                iconColor = mutedIconColor,
                iconHoverColor = mutedIconColor,
                hoverBg = mutedHoverBg,
                pressedBg = mutedPressedBg,
                idleBg = mutedIdleBg,
                glyph = volumeGlyph
            )
        } else {
            muteButton.applyState(
                tooltip = muteTooltip,
                iconColor = iconColor,
                iconHoverColor = iconHoverColor,
                hoverBg = hoverBg,
                pressedBg = pressedBg,
                idleBg = null,
                glyph = volumeGlyph
            )
        }

        // 2. 音量滑动条状态
        volumeSlider.applyState(
            displayVolumePercent = audioState.displayVolumePercent,
            isMuted = audioState.isMuted,
            tooltip = volumeTooltip,
            activeTrackColor = sliderActiveTrack,
            inactiveTrackColor = sliderInactiveTrack,
            mutedTrackColor = sliderMutedTrack,
            thumbColor = sliderThumb,
            thumbMutedColor = sliderThumbMuted,
            thumbHaloColor = sliderThumbHalo
        )

        // 3. 等宽百分比标签
        volumeLabel.text = "${audioState.displayVolumePercent}%"
        volumeLabel.toolTipText = volumeTooltip
        volumeLabel.accessibleContext?.accessibleName = volumeTooltip
        volumeLabel.foreground = percentTextColor

        // 4. 细分割线
        divider.dividerColor = dividerColor
        divider.repaint()

        // 5. 既有右侧三按钮
        refreshButton.applyState(refreshTooltip, iconColor, iconHoverColor, hoverBg, pressedBg)
        devToolsButton.applyState(devToolsTooltip, iconColor, iconHoverColor, hoverBg, pressedBg)
        openExternalButton.applyState(openExternalTooltip, iconColor, iconHoverColor, hoverBg, pressedBg)
    }
}

private class NativeToolbarDivider(
    var dividerColor: AwtColor
) : JComponent() {
    init {
        val size = Dimension(1, 16)
        preferredSize = size
        minimumSize = size
        maximumSize = size
        alignmentY = CENTER_ALIGNMENT
        isOpaque = false
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        try {
            g2.color = dividerColor
            g2.drawLine(0, 0, 0, height)
        } finally {
            g2.dispose()
        }
    }
}

private class NativeToolbarIconButton(
    private var glyph: ToolbarGlyph,
    private var idleBg: AwtColor? = null
) : JButton() {
    private var isHovered = false
    private var isPressedState = false
    private var iconColor: AwtColor = AwtColor.GRAY
    private var iconHoverColor: AwtColor = AwtColor.BLACK
    private var hoverBg: AwtColor = AwtColor(0, 0, 0, 20)
    private var pressedBg: AwtColor = AwtColor(0, 0, 0, 36)

    init {
        val buttonSize = Dimension(28, 28)
        preferredSize = buttonSize
        minimumSize = buttonSize
        maximumSize = buttonSize
        alignmentY = CENTER_ALIGNMENT
        border = null
        isOpaque = false
        isContentAreaFilled = false
        isBorderPainted = false
        isFocusPainted = false
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)

        addMouseListener(object : MouseAdapter() {
            override fun mouseEntered(e: MouseEvent) {
                isHovered = true
                repaint()
            }

            override fun mouseExited(e: MouseEvent) {
                isHovered = false
                isPressedState = false
                repaint()
            }

            override fun mousePressed(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    isPressedState = true
                    repaint()
                }
            }

            override fun mouseReleased(e: MouseEvent) {
                isPressedState = false
                repaint()
            }
        })
    }

    fun applyState(
        tooltip: String,
        iconColor: AwtColor,
        iconHoverColor: AwtColor,
        hoverBg: AwtColor,
        pressedBg: AwtColor,
        idleBg: AwtColor? = null,
        glyph: ToolbarGlyph = this.glyph
    ) {
        toolTipText = tooltip
        accessibleContext?.accessibleName = tooltip
        this.iconColor = iconColor
        this.iconHoverColor = iconHoverColor
        this.hoverBg = hoverBg
        this.pressedBg = pressedBg
        this.idleBg = idleBg
        this.glyph = glyph
        repaint()
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)

            val w = width.toFloat()
            val h = height.toFloat()
            if (isPressedState || isHovered) {
                g2.color = if (isPressedState) pressedBg else hoverBg
                g2.fill(RoundRectangle2D.Float(1f, 1f, w - 2f, h - 2f, 8f, 8f))
            } else if (idleBg != null) {
                g2.color = idleBg
                g2.fill(RoundRectangle2D.Float(1f, 1f, w - 2f, h - 2f, 8f, 8f))
            }

            val fg = if (isHovered || isPressedState) iconHoverColor else iconColor
            g2.color = fg
            g2.stroke = BasicStroke(1.55f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)

            // 居中映射到 16x16 逻辑绘图坐标
            val iconSize = 16f
            g2.translate(((w - iconSize) / 2f).toDouble(), ((h - iconSize) / 2f).toDouble())

            when (glyph) {
                ToolbarGlyph.VOLUME_MUTED -> drawVolumeMutedIcon(g2)
                ToolbarGlyph.VOLUME_LOW -> drawVolumeLowIcon(g2)
                ToolbarGlyph.VOLUME_MEDIUM -> drawVolumeMediumIcon(g2)
                ToolbarGlyph.VOLUME_HIGH -> drawVolumeHighIcon(g2)
                ToolbarGlyph.REFRESH -> drawRefreshIcon(g2)
                ToolbarGlyph.DEVTOOLS -> drawDevToolsIcon(g2)
                ToolbarGlyph.OPEN_EXTERNAL -> drawOpenExternalIcon(g2)
            }
        } finally {
            g2.dispose()
        }
    }

    private fun drawSpeakerBody(g2: Graphics2D) {
        val speaker = Path2D.Float().apply {
            moveTo(2.5f, 6.0f)
            lineTo(5.2f, 6.0f)
            lineTo(8.5f, 3.2f)
            lineTo(8.5f, 12.8f)
            lineTo(5.2f, 10.0f)
            lineTo(2.5f, 10.0f)
            closePath()
        }
        g2.draw(speaker)
    }

    private fun drawVolumeMutedIcon(g2: Graphics2D) {
        drawSpeakerBody(g2)
        // 右侧优雅静音 X 符号
        g2.draw(Line2D.Float(10.8f, 6.2f, 13.8f, 9.8f))
        g2.draw(Line2D.Float(13.8f, 6.2f, 10.8f, 9.8f))
    }

    private fun drawVolumeLowIcon(g2: Graphics2D) {
        drawSpeakerBody(g2)
    }

    private fun drawVolumeMediumIcon(g2: Graphics2D) {
        drawSpeakerBody(g2)
        // 内侧声波弧
        val arc = Arc2D.Float(5.5f, 5.0f, 6.0f, 6.0f, -38f, 76f, Arc2D.OPEN)
        g2.draw(arc)
    }

    private fun drawVolumeHighIcon(g2: Graphics2D) {
        drawSpeakerBody(g2)
        // 内侧声波弧
        val innerArc = Arc2D.Float(5.5f, 5.0f, 6.0f, 6.0f, -38f, 76f, Arc2D.OPEN)
        g2.draw(innerArc)
        // 外侧声波弧
        val outerArc = Arc2D.Float(3.0f, 2.5f, 11.0f, 11.0f, -42f, 84f, Arc2D.OPEN)
        g2.draw(outerArc)
    }

    private fun drawRefreshIcon(g2: Graphics2D) {
        val arc = Arc2D.Float(2.5f, 2.5f, 11f, 11f, 45f, 290f, Arc2D.OPEN)
        g2.draw(arc)
        val arrow = Path2D.Float().apply {
            moveTo(10.6f, 2.0f)
            lineTo(13.6f, 2.2f)
            lineTo(12.6f, 5.1f)
        }
        g2.draw(arrow)
    }

    private fun drawDevToolsIcon(g2: Graphics2D) {
        // 身体与中缝
        g2.draw(Ellipse2D.Float(4.8f, 4.4f, 6.4f, 8.6f))
        g2.draw(Line2D.Float(8.0f, 6.4f, 8.0f, 12.8f))
        // 触角
        g2.draw(Line2D.Float(6.2f, 4.4f, 4.8f, 2.4f))
        g2.draw(Line2D.Float(9.8f, 4.4f, 11.2f, 2.4f))
        // 两侧三对足
        g2.draw(Line2D.Float(4.9f, 6.9f, 2.6f, 6.1f))
        g2.draw(Line2D.Float(4.6f, 9.1f, 2.2f, 9.1f))
        g2.draw(Line2D.Float(5.0f, 11.3f, 2.7f, 12.2f))
        g2.draw(Line2D.Float(11.1f, 6.9f, 13.4f, 6.1f))
        g2.draw(Line2D.Float(11.4f, 9.1f, 13.8f, 9.1f))
        g2.draw(Line2D.Float(11.0f, 11.3f, 13.3f, 12.2f))
    }

    private fun drawOpenExternalIcon(g2: Graphics2D) {
        // 右上开口外框
        val box = Path2D.Float().apply {
            moveTo(9.0f, 3.0f)
            lineTo(3.8f, 3.0f)
            quadTo(2.5f, 3.0f, 2.5f, 4.3f)
            lineTo(2.5f, 12.2f)
            quadTo(2.5f, 13.5f, 3.8f, 13.5f)
            lineTo(11.7f, 13.5f)
            quadTo(13.0f, 13.5f, 13.0f, 12.2f)
            lineTo(13.0f, 7.0f)
        }
        g2.draw(box)
        // 右上跳转箭头
        g2.draw(Line2D.Float(7.4f, 8.6f, 13.2f, 2.8f))
        val tip = Path2D.Float().apply {
            moveTo(9.6f, 2.8f)
            lineTo(13.2f, 2.8f)
            lineTo(13.2f, 6.4f)
        }
        g2.draw(tip)
    }
}

/**
 * 引用计数管理 Swing 全局 Heavyweight Tooltip 模式，确保多个预览窗口并发开合时互不干扰。
 */
private object HeavyweightToolTipGuard {
    private var activeCount = 0
    private var previousLightWeightEnabled = true
    private var previousInitialDelay = 750
    private var previousDismissDelay = 4000

    fun acquire() {
        runOnEdt {
            if (activeCount == 0) {
                val manager = ToolTipManager.sharedInstance()
                previousLightWeightEnabled = manager.isLightWeightPopupEnabled
                previousInitialDelay = manager.initialDelay
                previousDismissDelay = manager.dismissDelay
                manager.isLightWeightPopupEnabled = false
                manager.initialDelay = 250
                manager.dismissDelay = 6000
            }
            activeCount++
        }
    }

    fun release() {
        runOnEdt {
            if (activeCount > 0) {
                activeCount--
                if (activeCount == 0) {
                    val manager = ToolTipManager.sharedInstance()
                    manager.isLightWeightPopupEnabled = previousLightWeightEnabled
                    manager.initialDelay = previousInitialDelay
                    manager.dismissDelay = previousDismissDelay
                }
            }
        }
    }

    private fun runOnEdt(block: () -> Unit) {
        if (SwingUtilities.isEventDispatchThread()) {
            block()
        } else {
            SwingUtilities.invokeLater(block)
        }
    }
}

private fun Color.toAwtColor(): AwtColor = AwtColor(
    (red * 255f).roundToInt().coerceIn(0, 255),
    (green * 255f).roundToInt().coerceIn(0, 255),
    (blue * 255f).roundToInt().coerceIn(0, 255),
    (alpha * 255f).roundToInt().coerceIn(0, 255)
)
