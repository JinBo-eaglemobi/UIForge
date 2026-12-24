package com.uiforge.model.ai

import kotlinx.serialization.Serializable

/**
 * 外置默认模型角色映射配置（对应 `models/ai_models.json` 中的 `defaults` 节点）。
 *
 * 代码内部不预置任何具体模型 ID；全部字段默认为空字符串，运行时由外部配置文件提供，
 * 若外部未配置或对应模型已下线，则由 [AiModelResolver.resolveDefaultModel] 动态推算。
 */
@Serializable
data class AiModelDefaultsConfig(
    val chatModelId: String = "",
    val fastModelId: String = "",
    val proModelId: String = "",
    val imageModelId: String = ""
) {
    fun getModelId(role: AiModelRole): String = when (role) {
        AiModelRole.CHAT -> chatModelId
        AiModelRole.FAST -> fastModelId
        AiModelRole.PRO -> proModelId
        AiModelRole.IMAGE -> imageModelId
    }.trim()
}
