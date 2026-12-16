package com.uiforge.model.ai

import kotlinx.serialization.Serializable

/**
 * 外置配置化工具门禁规则目录。
 */
@Serializable
data class ToolGateCatalog(
    val version: Int = 1,
    val rules: List<ToolGateRule> = emptyList()
)
