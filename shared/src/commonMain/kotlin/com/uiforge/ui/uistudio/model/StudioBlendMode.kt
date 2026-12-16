package com.uiforge.ui.uistudio.model

import androidx.compose.ui.graphics.BlendMode as ComposeBlendMode
import org.jetbrains.skia.BlendMode as SkiaBlendMode

/**
 * UI Studio 图元混合模式映射工具。
 *
 * 将通用属性 `CommonElementProperties.blendMode` 中的字符串配置统一映射为：
 * - Compose 实时画布渲染使用的 `androidx.compose.ui.graphics.BlendMode`
 * - Skia 离屏快照合成使用的 `org.jetbrains.skia.BlendMode`
 */
object StudioBlendMode {

    fun toCompose(raw: String?): ComposeBlendMode {
        return when (raw?.trim()?.lowercase()) {
            "none" -> ComposeBlendMode.Src
            "add" -> ComposeBlendMode.Plus
            "multiply" -> ComposeBlendMode.Multiply
            "screen" -> ComposeBlendMode.Screen
            else -> ComposeBlendMode.SrcOver
        }
    }

    fun toSkia(raw: String?): SkiaBlendMode {
        return when (raw?.trim()?.lowercase()) {
            "none" -> SkiaBlendMode.SRC
            "add" -> SkiaBlendMode.PLUS
            "multiply" -> SkiaBlendMode.MULTIPLY
            "screen" -> SkiaBlendMode.SCREEN
            else -> SkiaBlendMode.SRC_OVER
        }
    }
}
