package com.uiforge.model.ai

import kotlinx.serialization.Serializable

/**
 * 通用 AI 模型元数据实体（供应商无关）。
 *
 * 从外部模型缓存文件（`models/ai_models.json`）动态加载，支持远端接口增量拉取与多供应商扩展。
 *
 * @property modelName 模型唯一标识（API 调用时使用的名称，如 gemini-2.5-flash）
 * @property displayName 模型显示名称
 * @property description 模型功能描述
 * @property provider 模型供应商标识（如 gemini、openai、anthropic 等，默认 gemini）
 * @property supportedMethods 该模型支持的生成方法集合（如 generateContent、countTokens）
 * @property version 模型版本号（服务端元数据）
 * @property baseModelId 基座模型标识（微调/衍生模型的来源基座；原生模型为空）
 * @property inputTokenLimit 单次请求允许的最大输入 Token 数（0 表示未披露）
 * @property outputTokenLimit 单次响应允许生成的最大输出 Token 数（0 表示未披露）
 * @property temperature 服务端默认采样温度（null 表示未披露）
 * @property maxTemperature 服务端允许的最高采样温度（null 表示未披露）
 * @property topP 服务端默认核采样概率阈值（null 表示未披露）
 * @property topK 服务端默认 Top-K 采样候选数（null 表示未披露）
 * @property supportsThinking 是否具备思考/推理能力
 * @property imageCapabilities 生图模型精细化能力元数据（非生图模型或未披露时为 null）
 */
@Serializable
data class AiModelInfo(
    val modelName: String,
    val displayName: String,
    val description: String = "",
    val provider: String = "gemini",
    val supportedMethods: List<String> = emptyList(),
    val version: String = "",
    val baseModelId: String = "",
    val inputTokenLimit: Long = 0L,
    val outputTokenLimit: Long = 0L,
    val temperature: Float? = null,
    val maxTemperature: Float? = null,
    val topP: Float? = null,
    val topK: Int? = null,
    val supportsThinking: Boolean = false,
    val imageCapabilities: ImageModelCapabilities? = null
) {
    /**
     * 以逗号拼接的支持方法描述文本
     */
    val supportedMethodsText: String
        get() = supportedMethods.joinToString(", ")

    /**
     * 判断当前模型是否支持指定的生成方法
     */
    fun supportsMethod(method: String): Boolean {
        return supportedMethods.any { it.equals(method, ignoreCase = true) }
    }
}
