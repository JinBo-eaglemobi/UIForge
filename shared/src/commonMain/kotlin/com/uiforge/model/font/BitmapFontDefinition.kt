package com.uiforge.model.font

import kotlinx.serialization.Serializable

/**
 * UIForge 原生位图字体定义数据模型。
 * 对应工程目录下的 `fonts/{id}.json` 独立持久化文件。
 *
 * @property id 位图字体全局唯一标识符（通常为英文下划线命名，如 "font_gold_num"）。
 * @property name 位图字体显示名称（如 "金色数字"）。
 * @property formatVersion 配置文件格式版本（当前规范为 "1.0"）。
 * @property mode 字体工作模式（散图引用 SPRITE_REF 或图集模式 ATLAS）。
 * @property baseSize 字体标准设计基准字号（像素，默认 32）。
 * @property lineHeight 默认行高（像素，<= 0 时自动按有效字形图片的最大高度自适应）。
 * @property baseLine 基准线垂直对齐偏移（像素）。
 * @property spaceAdvance 空格字符（Unicode 32）的默认留白推进宽度（像素，默认 12）。
 * @property letterSpacing 字体级默认字符间距（像素，默认 0）。
 * @property tintable 是否允许跟随文本颜色进行染色（false: 原图颜色直出；true: 叠加 ColorFilter 染色）。
 * @property autoScale 是否根据组件设置的 textSize 相对于 baseSize 自动缩放（true: 自动按比率缩放；false: 保持原始尺寸 1:1 绘制）。
 * @property atlasAssetHash 图集模式（ATLAS）下引用的整张字体大图资产哈希。
 * @property glyphs 包含的字形映射列表（按 charCode 去重升序排列）。
 */
@Serializable
data class BitmapFontDefinition(
    val id: String,
    val name: String,
    val formatVersion: String = "1.0",
    val mode: BitmapFontMode = BitmapFontMode.SPRITE_REF,
    val baseSize: Int = 32,
    val lineHeight: Int = 0,
    val baseLine: Int = 0,
    val spaceAdvance: Int = 12,
    val letterSpacing: Int = 0,
    val tintable: Boolean = false,
    val autoScale: Boolean = true,
    val atlasAssetHash: String = "",
    val glyphs: List<BitmapFontGlyph> = emptyList()
)
