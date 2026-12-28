package com.uiforge.ui.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/**
 * FairyGUI / UIForge UBB 富文本解析引擎。
 * 支持嵌套与容错处理，将带 UBB 标签的字符串解析为 Compose [AnnotatedString]。
 */
object UbbTextParser {

    private val KNOWN_TAG_NAMES = setOf("b", "i", "u", "s", "size", "color")
    private val TAG_REGEX = Regex("""\[\s*(/?[a-zA-Z]+)(?:\s*=\s*([^\]]*?))?\s*\]""")

    private data class OpenTag(
        val type: String,
        val startIndex: Int,
        val style: SpanStyle
    )

    /**
     * 解析包含 UBB 标签的原始文本为 [AnnotatedString]。
     *
     * @param raw 原始输入字符串
     * @param baseScale 基础缩放比例
     * @param density 屏幕密度，用于 dp 与 sp 换算
     * @param alpha 整体透明度叠加因子 (0f..1f)
     * @param defaultColor 缺省回退文字颜色
     */
    fun parse(
        raw: String,
        baseScale: Float,
        density: Density,
        alpha: Float = 1f,
        defaultColor: Color = Color.Unspecified
    ): AnnotatedString {
        if (!raw.contains('[')) {
            return AnnotatedString(raw)
        }

        val builder = AnnotatedString.Builder()
        val tagStack = mutableListOf<OpenTag>()
        var lastIndex = 0

        for (match in TAG_REGEX.findAll(raw)) {
            if (match.range.first > lastIndex) {
                builder.append(raw.substring(lastIndex, match.range.first))
            }
            lastIndex = match.range.last + 1

            val fullMatch = match.value
            val rawTagName = match.groups[1]?.value ?: ""
            val rawTagValue = match.groups[2]?.value

            if (rawTagName.startsWith("/")) {
                val closeType = rawTagName.substring(1).lowercase()
                if (closeType in KNOWN_TAG_NAMES && rawTagValue == null) {
                    val index = tagStack.indexOfLast { it.type == closeType }
                    if (index != -1) {
                        val openTag = tagStack.removeAt(index)
                        if (openTag.startIndex < builder.length) {
                            builder.addStyle(openTag.style, openTag.startIndex, builder.length)
                        }
                    }
                    // 孤立已知闭合标签静默忽略
                } else {
                    builder.append(fullMatch)
                }
            } else {
                val openType = rawTagName.lowercase()
                when (openType) {
                    "b" -> {
                        if (rawTagValue == null) {
                            tagStack.add(OpenTag("b", builder.length, SpanStyle(fontWeight = FontWeight.Bold)))
                        } else {
                            builder.append(fullMatch)
                        }
                    }
                    "i" -> {
                        if (rawTagValue == null) {
                            tagStack.add(OpenTag("i", builder.length, SpanStyle(fontStyle = FontStyle.Italic)))
                        } else {
                            builder.append(fullMatch)
                        }
                    }
                    "u" -> {
                        if (rawTagValue == null) {
                            tagStack.add(OpenTag("u", builder.length, SpanStyle(textDecoration = TextDecoration.Underline)))
                        } else {
                            builder.append(fullMatch)
                        }
                    }
                    "s" -> {
                        if (rawTagValue == null) {
                            tagStack.add(OpenTag("s", builder.length, SpanStyle(textDecoration = TextDecoration.LineThrough)))
                        } else {
                            builder.append(fullMatch)
                        }
                    }
                    "size" -> {
                        val cleanValue = rawTagValue?.trim()?.removeSurrounding("\"")?.removeSurrounding("'")
                        val sizeInt = cleanValue?.toIntOrNull() ?: cleanValue?.toFloatOrNull()?.toInt()
                        if (sizeInt != null) {
                            val fontSize = with(density) {
                                (sizeInt.coerceAtLeast(10) * baseScale).dp.toSp()
                            }
                            tagStack.add(OpenTag("size", builder.length, SpanStyle(fontSize = fontSize)))
                        } else {
                            builder.append(fullMatch)
                        }
                    }
                    "color" -> {
                        val cleanHex = rawTagValue?.trim()?.removeSurrounding("\"")?.removeSurrounding("'")
                        if (!cleanHex.isNullOrEmpty()) {
                            val normalizedHex = if (cleanHex.startsWith("#")) cleanHex else "#$cleanHex"
                            val parsedColor = parseHexColor(normalizedHex, defaultColor)
                            val finalColor = if (parsedColor != Color.Unspecified) {
                                parsedColor.copy(alpha = alpha)
                            } else {
                                parsedColor
                            }
                            tagStack.add(OpenTag("color", builder.length, SpanStyle(color = finalColor)))
                        } else {
                            builder.append(fullMatch)
                        }
                    }
                    else -> {
                        builder.append(fullMatch)
                    }
                }
            }
        }

        if (lastIndex < raw.length) {
            builder.append(raw.substring(lastIndex))
        }

        while (tagStack.isNotEmpty()) {
            val unclosed = tagStack.removeLast()
            if (unclosed.startIndex < builder.length) {
                builder.addStyle(unclosed.style, unclosed.startIndex, builder.length)
            }
        }

        return builder.toAnnotatedString()
    }
}
