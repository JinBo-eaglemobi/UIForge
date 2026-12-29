package com.uiforge.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import com.uiforge.model.font.BitmapFontDefinition
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.TextStyled

/**
 * 渲染带样式的文本组件。
 * 支持描边、加粗、斜体以及多种对齐方式。
 */
@Composable
fun RenderStyledText(
    textProperties: TextStyled,
    baseScale: Float,
    alpha: Float = 1f,
    modifier: Modifier = Modifier,
    bitmapFont: BitmapFontDefinition? = null,
    resolveGlyphBitmap: ((String) -> ImageBitmap?)? = null
) {
    if (bitmapFont != null && resolveGlyphBitmap != null) {
        RenderBitmapFontText(
            text = textProperties.text,
            font = bitmapFont,
            textSize = textProperties.textSize,
            textColorHex = textProperties.textColor,
            letterSpacing = textProperties.letterSpacing,
            horizontalAlign = textProperties.horizontalAlign,
            verticalAlign = textProperties.verticalAlign,
            baseScale = baseScale,
            alpha = alpha,
            resolveGlyphBitmap = resolveGlyphBitmap,
            modifier = modifier
        )
        return
    }

    val color = parseHexColor(textProperties.textColor).copy(alpha = alpha)
    val density = LocalDensity.current
    val effectiveTextSize = textProperties.textSize.coerceAtLeast(10)
    val leading = (textProperties as? BlockProperties.TextProperties)?.leading?.coerceAtLeast(0) ?: 4
    val isSingleLine = when (textProperties) {
        is BlockProperties.TextProperties -> textProperties.singleLine
        is BlockProperties.InputProperties -> textProperties.singleLine
        else -> true
    }
    val isUbb = (textProperties as? BlockProperties.TextProperties)?.isUbb == true

    val annotatedText = remember(textProperties.text, isUbb, baseScale, density, alpha, color) {
        if (isUbb) {
            UbbTextParser.parse(
                raw = textProperties.text,
                baseScale = baseScale,
                density = density,
                alpha = alpha,
                defaultColor = color
            )
        } else {
            null
        }
    }

    // 统一将设计逻辑像素 (.dp) 换算为 .sp，消除系统 fontScale 引起的画布文本与图元边界比例失真
    val fontSize = with(density) { (effectiveTextSize * baseScale).dp.toSp() }
    val letterSpacing = with(density) { (textProperties.letterSpacing * baseScale).dp.toSp() }
    val lineHeight = with(density) { ((effectiveTextSize + leading) * baseScale).dp.toSp() }

    val fontWeight = if (textProperties.isBold) FontWeight.Bold else FontWeight.Normal
    val fontStyle = if (textProperties.isItalic) FontStyle.Italic else FontStyle.Normal
    val textAlign = parseTextAlign(textProperties.horizontalAlign)

    // 显式锁定 fontFamily、lineHeight 与 LineHeightStyle，切断外层 LocalTextStyle 继承污染
    val baseStyle = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = fontSize,
        lineHeight = lineHeight,
        letterSpacing = letterSpacing,
        fontWeight = fontWeight,
        fontStyle = fontStyle,
        textAlign = textAlign,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None
        )
    )

    Box(modifier = modifier) {
        if (textProperties.strokeColor.isNotEmpty() && textProperties.strokeWidth > 0f) {
            val sColor = parseHexColor(textProperties.strokeColor).copy(alpha = alpha)
            Text(
                text = annotatedText?.text ?: textProperties.text,
                color = sColor,
                softWrap = !isSingleLine,
                maxLines = if (isSingleLine) 1 else Int.MAX_VALUE,
                style = baseStyle.copy(
                    drawStyle = Stroke(miter = 10f, width = textProperties.strokeWidth * baseScale)
                )
            )
        }

        if (annotatedText != null) {
            Text(
                text = annotatedText,
                color = color,
                softWrap = !isSingleLine,
                maxLines = if (isSingleLine) 1 else Int.MAX_VALUE,
                style = baseStyle
            )
        } else {
            Text(
                text = textProperties.text,
                color = color,
                softWrap = !isSingleLine,
                maxLines = if (isSingleLine) 1 else Int.MAX_VALUE,
                style = baseStyle
            )
        }
    }
}
