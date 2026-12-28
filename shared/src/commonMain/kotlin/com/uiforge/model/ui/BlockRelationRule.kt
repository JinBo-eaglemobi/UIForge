package com.uiforge.model.ui

import kotlinx.serialization.Serializable

/**
 * 单条关联规则 (BlockRelationRule)
 *
 * 定义单项关联关系（如宽跟随宽、顶对齐顶等）及是否使用百分比计算。
 *
 * @property type 关联规则具体类型 [RelationType]
 * @property usePercent 是否按百分比方式计算偏移量（默认 false）
 */
@Serializable
data class BlockRelationRule(
    val type: RelationType,
    val usePercent: Boolean = false
)
