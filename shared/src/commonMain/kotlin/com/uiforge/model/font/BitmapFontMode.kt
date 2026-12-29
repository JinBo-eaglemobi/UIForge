package com.uiforge.model.font

import kotlinx.serialization.Serializable

/**
 * 位图字体工作与存储模式。
 */
@Serializable
enum class BitmapFontMode {
    /**
     * 散图引用模式（设计态默认）。
     * 每个字形通过素材库中的单个独立切片图片（assetHash）进行映射关联。
     */
    SPRITE_REF,

    /**
     * 大图集/纹理映射模式。
     * 所有字形映射至单张图集（atlasAssetHash），并通过裁剪矩形（region / UV 区域）索引定位。
     * 常用于打包导出产物或整体导入的大图字体。
     */
    ATLAS
}
