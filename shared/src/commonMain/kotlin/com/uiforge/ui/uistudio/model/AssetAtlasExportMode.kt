package com.uiforge.ui.uistudio.model

import kotlinx.serialization.Serializable

/**
 * 单个图片素材的纹理集（图集）导出策略枚举。
 *
 * - [DEFAULT]：默认策略，打包进入工程默认图集（0: 默认）；
 * - [STANDALONE]：单独导出为独立图片文件，不合入图集；
 * - [STANDALONE_NPOT]：单独导出为独立图片文件并强制保持非 2 的幂次方（NPOT）原始尺寸，不合入图集；
 * - [ASSIGNED]：指定打入 [UIAssetItem.atlasGroup] 指定的已有图集分组。
 */
@Serializable
enum class AssetAtlasExportMode {
    DEFAULT,
    STANDALONE,
    STANDALONE_NPOT,
    ASSIGNED
}
