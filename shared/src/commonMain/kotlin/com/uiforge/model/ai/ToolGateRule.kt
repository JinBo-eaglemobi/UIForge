package com.uiforge.model.ai

import kotlinx.serialization.Serializable

/**
 * 外置配置化工具门禁单条规则。
 *
 * 根据当前激活模型名称与作用域，动态声明被禁用的工具集合及其阻断提示原因。
 */
@Serializable
data class ToolGateRule(
    val id: String,
    val targetModelScope: String = "image",
    val modelNamePattern: String,
    val disabledTools: List<String> = emptyList(),
    val reason: String = "",
    val enabled: Boolean = true
)
