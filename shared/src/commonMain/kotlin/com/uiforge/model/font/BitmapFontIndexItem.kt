package com.uiforge.model.font

import kotlinx.serialization.Serializable

/**
 * 项目级轻量位图字体索引条目。
 * 保存在 `template.json` 的 `fontIndex` 列表中，用于快速列表展示与状态统计。
 *
 * @property id 位图字体唯一标识符。
 * @property name 位图字体显示名称。
 * @property mode 字体工作模式（SPRITE_REF / ATLAS）。
 * @property glyphCount 当前字体包含的字形总数量。
 */
@Serializable
data class BitmapFontIndexItem(
    val id: String,
    val name: String,
    val mode: BitmapFontMode = BitmapFontMode.SPRITE_REF,
    val glyphCount: Int = 0
)
