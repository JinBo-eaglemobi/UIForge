package com.uiforge.model.controller

/**
 * 布局控制器单个状态页签定义（例如 `0,普通状态` 或 `1,选中状态`）。
 *
 * @property index 页面索引（从 0 开始）
 * @property name 页面名称/业务标签
 * @property rawEntry 原始定义条目文本
 */
data class ControllerPageDef(
    val index: Int,
    val name: String,
    val rawEntry: String
)
