package com.uiforge.ui.uistudio

import androidx.compose.ui.geometry.Rect

/**
 * 工具窗口图标拖拽时的命中停靠目标描述。
 *
 * @property side 目标侧边栏（左 / 右）
 * @property slot 目标分区（顶 / 底）
 * @property insertIndex 插入目标列表的索引位置
 * @property boundsInRoot 目标停靠槽在根节点坐标系下的物理包围盒，用于高亮指示器绘制
 */
data class ToolWindowDropTarget(
    val side: ToolWindowSide,
    val slot: ToolWindowSlot,
    val insertIndex: Int,
    val boundsInRoot: Rect = Rect.Zero
)
