package com.uiforge.model.chat

import kotlinx.serialization.Serializable

/**
 * AI 对话单轮时间线步骤类型（用于按实际产出顺序穿插渲染思考链、工具调用与正文）
 */
@Serializable
enum class ChatTimelineStepType {
    THINKING,
    TOOL_CALL,
    TEXT
}
