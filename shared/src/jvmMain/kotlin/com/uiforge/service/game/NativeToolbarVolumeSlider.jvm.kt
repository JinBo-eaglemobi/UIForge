package com.uiforge.service.game

import java.awt.Color as AwtColor
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.geom.Ellipse2D
import java.awt.geom.RoundRectangle2D
import javax.swing.JComponent
import javax.swing.SwingUtilities
import kotlin.math.roundToInt

private const val TRACK_PADDING_X = 7f
private const val TRACK_HEIGHT = 4f
private const val THUMB_NORMAL_RADIUS = 4.5f
private const val THUMB_HOVER_RADIUS = 5.5f
private const val HALO_RADIUS = 8.5f
private const val WHEEL_STEP_PERCENT = 5

/**
 * 内置预览独立窗口音量滑动条控件（原生 Swing JComponent 实现）。
 *
 * 在 JCEF HWND 原生窗口上方浮动，支持拖拽调节、滚轮步进、抗锯齿绘制与 Heavyweight 原生 Tooltip。
 */
internal class NativeToolbarVolumeSlider(
    private val onVolumeChanging: (Int) -> Unit,
    private val onVolumeChangeFinished: (Int) -> Unit,
    private val onVolumeStep: (Int) -> Unit
) : JComponent() {

    private var currentPercent: Int = 100
    private var muted: Boolean = false
    private var isHovered: Boolean = false
    private var isDragging: Boolean = false

    private var activeTrackColor: AwtColor = AwtColor.WHITE
    private var inactiveTrackColor: AwtColor = AwtColor.GRAY
    private var mutedTrackColor: AwtColor = AwtColor.DARK_GRAY
    private var thumbColor: AwtColor = AwtColor.WHITE
    private var thumbMutedColor: AwtColor = AwtColor.GRAY
    private var thumbHaloColor: AwtColor = AwtColor(255, 255, 255, 40)

    init {
        val sliderSize = Dimension(72, 28)
        preferredSize = sliderSize
        minimumSize = sliderSize
        maximumSize = sliderSize
        alignmentY = CENTER_ALIGNMENT
        isOpaque = false
        border = null
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)

        val mouseAdapter = object : MouseAdapter() {
            override fun mouseEntered(e: MouseEvent) {
                isHovered = true
                repaint()
            }

            override fun mouseExited(e: MouseEvent) {
                isHovered = false
                repaint()
            }

            override fun mousePressed(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    isDragging = true
                    val percent = xToPercent(e.x)
                    currentPercent = percent
                    muted = percent <= 0
                    onVolumeChanging(percent)
                    repaint()
                }
            }

            override fun mouseReleased(e: MouseEvent) {
                if (isDragging && SwingUtilities.isLeftMouseButton(e)) {
                    isDragging = false
                    val percent = xToPercent(e.x)
                    currentPercent = percent
                    muted = percent <= 0
                    onVolumeChangeFinished(percent)
                    repaint()
                }
            }

            override fun mouseDragged(e: MouseEvent) {
                if (isDragging) {
                    val percent = xToPercent(e.x)
                    val nextMuted = percent <= 0
                    if (percent != currentPercent || nextMuted != muted) {
                        currentPercent = percent
                        muted = nextMuted
                        onVolumeChanging(percent)
                        repaint()
                    }
                }
            }
        }

        addMouseListener(mouseAdapter)
        addMouseMotionListener(mouseAdapter)
        addMouseWheelListener { e ->
            if (e.wheelRotation != 0) {
                val step = if (e.wheelRotation < 0) WHEEL_STEP_PERCENT else -WHEEL_STEP_PERCENT
                onVolumeStep(step)
                e.consume()
            }
        }
    }

    /**
     * 更新组件渲染状态与配色。
     *
     * 当正在拖拽时避免用外部回传的旧状态拉扯本地预览进度，避免视觉抖动。
     */
    fun applyState(
        displayVolumePercent: Int,
        isMuted: Boolean,
        tooltip: String,
        activeTrackColor: AwtColor,
        inactiveTrackColor: AwtColor,
        mutedTrackColor: AwtColor,
        thumbColor: AwtColor,
        thumbMutedColor: AwtColor,
        thumbHaloColor: AwtColor
    ) {
        toolTipText = tooltip
        accessibleContext?.accessibleName = tooltip
        this.activeTrackColor = activeTrackColor
        this.inactiveTrackColor = inactiveTrackColor
        this.mutedTrackColor = mutedTrackColor
        this.thumbColor = thumbColor
        this.thumbMutedColor = thumbMutedColor
        this.thumbHaloColor = thumbHaloColor

        if (!isDragging) {
            currentPercent = displayVolumePercent.coerceIn(0, 100)
            muted = isMuted
        }
        repaint()
    }

    private fun xToPercent(x: Int): Int {
        val trackStartX = TRACK_PADDING_X
        val trackWidth = (width.toFloat() - TRACK_PADDING_X * 2f).coerceAtLeast(1f)
        val fraction = ((x.toFloat() - trackStartX) / trackWidth).coerceIn(0f, 1f)
        return (fraction * 100f).roundToInt().coerceIn(0, 100)
    }

    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        val g2 = g.create() as Graphics2D
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)

            val w = width.toFloat()
            val h = height.toFloat()
            val cy = h / 2f
            val trackHeight = TRACK_HEIGHT
            val trackStartX = TRACK_PADDING_X
            val trackEndX = w - TRACK_PADDING_X
            val trackWidth = (trackEndX - trackStartX).coerceAtLeast(1f)

            // 底轨
            val bgTrack = RoundRectangle2D.Float(
                trackStartX,
                cy - trackHeight / 2f,
                trackWidth,
                trackHeight,
                trackHeight,
                trackHeight
            )
            g2.color = if (muted) mutedTrackColor else inactiveTrackColor
            g2.fill(bgTrack)

            // 填充轨
            val fraction = (currentPercent / 100f).coerceIn(0f, 1f)
            if (!muted && fraction > 0f) {
                val fillWidth = trackWidth * fraction
                val filledTrack = RoundRectangle2D.Float(
                    trackStartX,
                    cy - trackHeight / 2f,
                    fillWidth,
                    trackHeight,
                    trackHeight,
                    trackHeight
                )
                g2.color = activeTrackColor
                g2.fill(filledTrack)
            }

            // 圆点（Thumb）
            val thumbX = trackStartX + trackWidth * (if (muted) 0f else fraction)
            val isHighlight = isHovered || isDragging
            if (isHighlight) {
                val haloRadius = HALO_RADIUS
                g2.color = thumbHaloColor
                g2.fill(
                    Ellipse2D.Float(
                        thumbX - haloRadius,
                        cy - haloRadius,
                        haloRadius * 2f,
                        haloRadius * 2f
                    )
                )
            }

            val thumbRadius = if (isHighlight) THUMB_HOVER_RADIUS else THUMB_NORMAL_RADIUS
            g2.color = if (muted) thumbMutedColor else thumbColor
            g2.fill(
                Ellipse2D.Float(
                    thumbX - thumbRadius,
                    cy - thumbRadius,
                    thumbRadius * 2f,
                    thumbRadius * 2f
                )
            )
        } finally {
            g2.dispose()
        }
    }
}
