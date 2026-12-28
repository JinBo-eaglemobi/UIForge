package com.uiforge.model.controller

/**
 * 布局控制器定义。
 *
 * 管理组件内多状态切换逻辑（对齐 FairyGUI/UIFactory Controller）。
 *
 * @property name 控制器名称
 * @property pages 控制器状态页签列表
 * @property selectedIndex 当前选中的页面索引（从 0 开始）
 */
data class ControllerDef(
    val name: String,
    val pages: List<ControllerPageDef>,
    val selectedIndex: Int = 0
)
