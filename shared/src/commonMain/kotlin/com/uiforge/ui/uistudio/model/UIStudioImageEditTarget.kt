package com.uiforge.ui.uistudio.model

/**
 * UI Studio 图片编辑器打开目标上下文。
 * 支持从素材库双击图片或从画布双击 IMAGE 图元两种方式打开。
 *
 * @property assetHash 关联的素材库资产哈希（若图元尚未绑定资产则为空）
 * @property blockId 若从画布 IMAGE 图元双击进入，则携带目标图元 ID
 * @property displayName 编辑器顶部展示的名称
 * @property imagePath 待编辑图片的本地物理路径或工程相对路径
 * @property targetWidth 目标预期宽度（像素）
 * @property targetHeight 目标预期高度（像素）
 */
data class UIStudioImageEditTarget(
    val assetHash: String? = null,
    val blockId: String? = null,
    val displayName: String,
    val imagePath: String,
    val targetWidth: Float,
    val targetHeight: Float
)
