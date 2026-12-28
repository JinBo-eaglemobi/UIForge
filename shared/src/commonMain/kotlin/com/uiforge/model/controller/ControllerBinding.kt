package com.uiforge.model.controller

/**
 * 图元控制器绑定及各状态页属性操控规则。
 *
 * @property controllerName 关联的控制器名称
 * @property role 控制器绑定角色（受控属性变化或触发页面切换）
 * @property propertyLabel 属性标签（如 gearDisplay、gearXY、gearSize、gearLook 等）
 * @property defaultValue 控制器处于未定义页时的默认回退值
 * @property pageValues 各页面索引对应的属性操控值映射（键为页面索引 index）
 * @property triggerPageId 触发切换的目标页面标识（可选，仅触发类绑定有效）
 */
data class ControllerBinding(
    val controllerName: String,
    val role: ControllerBindingRole,
    val propertyLabel: String,
    val defaultValue: String = "",
    val pageValues: Map<Int, String> = emptyMap(),
    val triggerPageId: String? = null
)
