package com.uiforge.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.uiforge.model.font.BitmapFontDefinition
import com.uiforge.model.font.BitmapFontGlyph
import com.uiforge.model.font.BitmapFontMode
import kotlin.math.roundToInt

/**
 * 单个待绘制字形布局元数据。
 */
private data class GlyphLayoutItem(
    val image: ImageBitmap,
    val srcOffset: IntOffset,
    val srcSize: IntSize,
    val relX: Float,
    val relY: Float,
    val dstW: Int,
    val dstH: Int
)

/**
 * 单行字形排版计算结果。
 */
private data class LineLayout(
    val items: List<GlyphLayoutItem>,
    val lineWidth: Float
)

/**
 * 完整文本块排版计算结果。
 */
private data class BitmapFontLayoutResult(
    val lines: List<LineLayout>,
    val totalWidth: Float,
    val totalHeight: Float,
    val lineHeightPx: Float
)

/**
 * 位图字体（Bitmap Font）逐字形 Compose 渲染组件。
 *
 * 严格遵从 `docs/rules/bitmap-font-spec.md` 排版计算与兜底规则：
 * - 多行切分：按 `\n` 切分文本行；
 * - 自动缩放（autoScale）：`font.autoScale == true` 时根据 `textSize / font.baseSize` 结合 `baseScale` 缩放；
 * - 步进推进（xAdvance）：优先使用 `glyph.xAdvance`，否则使用字形切片原始物理宽度，累加 `font.letterSpacing + letterSpacing`；
 * - 行高计算（lineHeight）：`font.lineHeight > 0` 优先采用字体行高，否则取有效解析字形的最大高度自适应（无字形回退 `font.baseSize`）；
 * - 染色滤镜（tintable）：`false` 时原图直出；`true` 时施加 `BlendMode.Modulate` 文本色染色；
 * - 缺字容错：空格（32）按 `spaceAdvance` 留白步进，其余未映射字符跳过；
 * - 图集切片支持：若 `glyph.region != null`（ATLAS 模式或打包回写帧），使用对应 `srcOffset`/`srcSize` 精确裁切。
 */
@Composable
fun RenderBitmapFontText(
    text: String,
    font: BitmapFontDefinition,
    textSize: Int,
    textColorHex: String,
    letterSpacing: Int = 0,
    horizontalAlign: String = "LEFT",
    verticalAlign: String = "TOP",
    baseScale: Float = 1f,
    alpha: Float = 1f,
    resolveGlyphBitmap: (String) -> ImageBitmap?,
    modifier: Modifier = Modifier
) {
    if (text.isEmpty()) return

    val scale = if (font.autoScale) {
        (textSize.coerceAtLeast(1) / font.baseSize.coerceAtLeast(1).toFloat()) * baseScale
    } else {
        baseScale
    }

    val glyphMap = remember(font.glyphs) {
        font.glyphs.associateBy { it.charCode }
    }

    val layoutResult = remember(text, font, scale, letterSpacing, resolveGlyphBitmap) {
        computeBitmapFontLayout(
            text = text,
            font = font,
            glyphMap = glyphMap,
            scale = scale,
            customLetterSpacing = letterSpacing,
            resolveGlyphBitmap = resolveGlyphBitmap
        )
    }

    val density = LocalDensity.current
    val totalWidthDp = with(density) { layoutResult.totalWidth.toDp() }
    val totalHeightDp = with(density) { layoutResult.totalHeight.toDp() }

    val colorFilter = remember(font.tintable, textColorHex, alpha) {
        if (font.tintable) {
            ColorFilter.tint(parseHexColor(textColorHex).copy(alpha = alpha), BlendMode.Modulate)
        } else {
            null
        }
    }

    Canvas(
        modifier = modifier.size(totalWidthDp, totalHeightDp)
    ) {
        val canvasW = size.width
        val canvasH = size.height

        val blockOffsetY = when (verticalAlign.uppercase()) {
            "CENTER" -> ((canvasH - layoutResult.totalHeight) / 2f).coerceAtLeast(0f)
            "BOTTOM" -> (canvasH - layoutResult.totalHeight).coerceAtLeast(0f)
            else -> 0f // "TOP"
        }

        for ((lineIndex, line) in layoutResult.lines.withIndex()) {
            val lineOffsetY = blockOffsetY + lineIndex * layoutResult.lineHeightPx
            val lineOffsetX = when (horizontalAlign.uppercase()) {
                "CENTER" -> ((canvasW - line.lineWidth) / 2f).coerceAtLeast(0f)
                "RIGHT" -> (canvasW - line.lineWidth).coerceAtLeast(0f)
                else -> 0f // "LEFT"
            }

            for (item in line.items) {
                val finalX = (lineOffsetX + item.relX).roundToInt()
                val finalY = (lineOffsetY + item.relY).roundToInt()

                drawImage(
                    image = item.image,
                    srcOffset = item.srcOffset,
                    srcSize = item.srcSize,
                    dstOffset = IntOffset(finalX, finalY),
                    dstSize = IntSize(item.dstW, item.dstH),
                    alpha = if (font.tintable) 1f else alpha,
                    colorFilter = colorFilter
                )
            }
        }
    }
}

/**
 * 纯排版计算逻辑，支持 remember 缓存以提升画布渲染帧率。
 */
private fun computeBitmapFontLayout(
    text: String,
    font: BitmapFontDefinition,
    glyphMap: Map<Int, BitmapFontGlyph>,
    scale: Float,
    customLetterSpacing: Int,
    resolveGlyphBitmap: (String) -> ImageBitmap?
): BitmapFontLayoutResult {
    val rawLines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    var maxResolvedGlyphHeight = 0
    val totalLetterSpacing = font.letterSpacing + customLetterSpacing

    // 第一遍预备：解析各行字形及原始物理高度
    val linesData = mutableListOf<LineLayout>()

    for (lineStr in rawLines) {
        val lineItems = mutableListOf<GlyphLayoutItem>()
        var cursorX = 0f

        for (char in lineStr) {
            val charCode = char.code
            if (charCode == 32) {
                // 空格推进留白
                val spaceStep = (font.spaceAdvance + totalLetterSpacing) * scale
                cursorX += spaceStep
                continue
            }

            val glyph = glyphMap[charCode] ?: continue
            val imgKey = if (font.mode == BitmapFontMode.ATLAS && font.atlasAssetHash.isNotBlank()) {
                font.atlasAssetHash
            } else {
                glyph.assetHash
            }
            val glyphImg = resolveGlyphBitmap(imgKey)
                ?: (if (font.mode == BitmapFontMode.ATLAS && glyph.assetHash.isNotBlank()) resolveGlyphBitmap(glyph.assetHash) else null)
                ?: continue

            val region = glyph.region
            val srcOffset: IntOffset
            val srcSize: IntSize
            val rawW: Int
            val rawH: Int

            if (region != null) {
                val l = region.left.roundToInt().coerceAtLeast(0)
                val t = region.top.roundToInt().coerceAtLeast(0)
                val w = (region.right - region.left).roundToInt().coerceAtLeast(1)
                val h = (region.bottom - region.top).roundToInt().coerceAtLeast(1)
                srcOffset = IntOffset(l, t)
                srcSize = IntSize(w, h)
                rawW = w
                rawH = h
            } else {
                srcOffset = IntOffset.Zero
                srcSize = IntSize(glyphImg.width, glyphImg.height)
                rawW = glyphImg.width
                rawH = glyphImg.height
            }

            if (rawH > maxResolvedGlyphHeight) {
                maxResolvedGlyphHeight = rawH
            }

            val dstW = (rawW * scale).roundToInt().coerceAtLeast(1)
            val dstH = (rawH * scale).roundToInt().coerceAtLeast(1)
            val relX = cursorX + (glyph.xOffset * scale)
            val relY = (font.baseLine + glyph.yOffset) * scale

            lineItems.add(
                GlyphLayoutItem(
                    image = glyphImg,
                    srcOffset = srcOffset,
                    srcSize = srcSize,
                    relX = relX,
                    relY = relY,
                    dstW = dstW,
                    dstH = dstH
                )
            )

            val baseAdvance = if (glyph.xAdvance > 0) glyph.xAdvance else rawW
            val advanceX = (baseAdvance + totalLetterSpacing) * scale
            cursorX += advanceX
        }

        linesData.add(LineLayout(items = lineItems, lineWidth = cursorX))
    }

    val baseLineHeight = if (font.lineHeight > 0) {
        font.lineHeight
    } else if (maxResolvedGlyphHeight > 0) {
        maxResolvedGlyphHeight
    } else {
        font.baseSize.coerceAtLeast(1)
    }

    val lineHeightPx = baseLineHeight * scale
    val totalWidth = linesData.maxOfOrNull { it.lineWidth } ?: 0f
    val totalHeight = (linesData.size.coerceAtLeast(1) * lineHeightPx)

    return BitmapFontLayoutResult(
        lines = linesData,
        totalWidth = totalWidth,
        totalHeight = totalHeight,
        lineHeightPx = lineHeightPx
    )
}
