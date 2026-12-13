package com.uiforge.ui.uistudio

import kotlinx.serialization.Serializable

/**
 * 工具窗口停靠的侧边栏方向（左栏 / 右栏）。
 */
@Serializable
enum class ToolWindowSide {
    LEFT,
    RIGHT
}
