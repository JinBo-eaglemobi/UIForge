package com.uiforge.model.ui

import kotlinx.serialization.Serializable

/**
 * 图元关联定义 (BlockRelation)
 *
 * 描述当前图元与某一特定目标（父容器或其他同级元件）之间的全部关联规则集合。
 *
 * @property targetId 关联的目标标识符；为空字符串 [CONTAINER_TARGET_ID] 时表示关联其父容器，非空时为目标图元元件 ID
 * @property rules 该关联目标下激活的关联规则规则列表
 */
@Serializable
data class BlockRelation(
    val targetId: String = CONTAINER_TARGET_ID,
    val rules: List<BlockRelationRule> = emptyList()
) {
    companion object {
        /** 目标为父容器时的 targetId 占位常量（空字符串） */
        const val CONTAINER_TARGET_ID: String = ""
    }
}
