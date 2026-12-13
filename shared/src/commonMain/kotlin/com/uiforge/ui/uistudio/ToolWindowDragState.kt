package com.uiforge.ui.uistudio

import androidx.compose.ui.geometry.Offset

/**
 * 工具窗口图标跨栏拖拽的实时交互态。
 *
 * @property draggingTool 当前正在被拖拽的工具窗口
 * @property pointerInRoot 指针在根节点坐标系下的实时位置
 * @property activeDropTarget 当前距离最近且处于阈值内的命中落点
 */
data class ToolWindowDragState(
    val draggingTool: UIStudioToolWindow,
    val pointerInRoot: Offset,
    val activeDropTarget: ToolWindowDropTarget? = null
)
