package com.uiforge.model.ai

/**
 * 通用 AI 默认模型角色枚举。
 *
 * 用于替代硬编码模型 ID，各角色实际对应的模型标识统一由外部配置文件 `models/ai_models.json`
 * 的 `defaults` 节点声明，并在缺失时由 [AiModelResolver] 按能力规则动态推导。
 */
enum class AiModelRole {
    /** 日常通用对话与智能体推理默认模型 */
    CHAT,
    /** 轻量化/高吞吐快速文本处理默认模型 */
    FAST,
    /** 复杂推理旗舰默认模型 */
    PRO,
    /** 标准多模态图像生成默认模型 */
    IMAGE
}
