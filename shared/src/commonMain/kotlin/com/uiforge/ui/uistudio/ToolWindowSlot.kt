package com.uiforge.ui.uistudio

import kotlinx.serialization.Serializable

/**
 * 单侧边栏内的上下分区插槽（顶部组 / 底部组）。
 */
@Serializable
enum class ToolWindowSlot {
    TOP,
    BOTTOM
}
