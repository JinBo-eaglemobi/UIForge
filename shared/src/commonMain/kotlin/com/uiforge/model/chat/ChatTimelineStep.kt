package com.uiforge.model.chat

import kotlinx.serialization.Serializable

/**
 * AI 对话单轮时间线步骤条目
 *
 * 按模型流式/多轮实际产出顺序记录每一段思考、工具调用或中间文本，
 * 以支持气泡内思考链与工具卡片按真实位置穿插展示。
 */
@Serializable
data class ChatTimelineStep(
    val id: String,
    val type: ChatTimelineStepType,
    val thought: String? = null,
    val isThinkingComplete: Boolean = true,
    val toolCallIndex: Int? = null,
    val toolCallId: String? = null,
    val text: String? = null,
    val startedAtMs: Long? = null,
    val durationMs: Long? = null
)
