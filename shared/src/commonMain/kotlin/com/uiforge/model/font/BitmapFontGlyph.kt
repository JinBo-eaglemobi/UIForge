package com.uiforge.model.font

import com.uiforge.model.ui.SerialRect
import kotlinx.serialization.Serializable

/**
 * 位图字体单字符字形映射定义。
 *
 * @property charCode 字符对应的 Unicode 码点（如数字 '0' 对应 48）。
 * @property char 字符的可视化字符串形式（主要用于调试与 UI 预览，例如 "0"）。
 * @property assetHash 引用的素材库切片图片哈希（SPRITE_REF 模式下的主要定位标识）。
 * @property imageName 字形切片对应的原始文件名或显示名（辅助展示）。
 * @property xOffset 字符水平渲染偏移量（像素）。
 * @property yOffset 字符垂直渲染偏移量（像素）。
 * @property xAdvance 光标水平步进距离（像素，<= 0 时自动按图片原始宽度步进）。
 * @property region 图集裁剪区域（ATLAS 模式下用于指定字形在整张大图中的 UV 坐标范围，为 null 表示使用单图切片全貌）。
 */
@Serializable
data class BitmapFontGlyph(
    val charCode: Int,
    val char: String = "",
    val assetHash: String = "",
    val imageName: String = "",
    val xOffset: Int = 0,
    val yOffset: Int = 0,
    val xAdvance: Int = 0,
    val region: SerialRect? = null
)
