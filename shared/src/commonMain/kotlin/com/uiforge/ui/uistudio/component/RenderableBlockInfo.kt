package com.uiforge.ui.uistudio.component

import com.uiforge.model.ui.SerialRect
import com.uiforge.model.ui.UIStudioBlock

/**
 * UI Studio 画布全层级展平图元渲染模型。
 */
internal data class RenderableBlockInfo(
    val block: UIStudioBlock,
    val absBounds: SerialRect,
    val rootBlockId: String,
    val inheritedOpacity: Float = 1.0f,
    val isInheritedLocked: Boolean = false,
    val isFromReferencePage: Boolean = false,
    val clipRect: SerialRect? = null
)
