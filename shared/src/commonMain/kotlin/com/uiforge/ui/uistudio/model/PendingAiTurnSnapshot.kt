package com.uiforge.ui.uistudio.model

import com.uiforge.model.chat.ChatTimelineStep
import com.uiforge.model.chat.ChatToolCallRecord
import kotlinx.serialization.Serializable

/**
 * AI 工具循环轮次的断点快照，用于在中断/异常退出后基于 Interactions API 探活恢复远端状态与本地工具执行进度
 */
@Serializable
data class PendingAiTurnSnapshot(
    val projectId: String,
    val sessionId: String,
    val assistantMessageId: String,
    val interactionId: String,
    val modelId: String,
    val systemInstruction: String = "",
    val currentRound: Int = 0,
    val maxToolRounds: Int = 200,
    val currentTurnImageGenAuthorized: Boolean = false,
    val pendingFunctionCalls: List<PendingFunctionCallItem> = emptyList(),
    val currentRoundExecutedRecords: List<ChatToolCallRecord> = emptyList(),
    val allExecutedToolRecords: List<ChatToolCallRecord> = emptyList(),
    val previousRoundsThoughts: List<String> = emptyList(),
    val updatedAt: Long = 0L,
    val timelineSteps: List<ChatTimelineStep> = emptyList(),
    val assistantPrompt: String = "",
    val assistantTimestamp: Long = 0L,
) {
    /**
     * 挂起的工具调用条目（用于断点续传序列化）
     */
    @Serializable
    data class PendingFunctionCallItem(
        val name: String,
        val argsJson: String,
        val callId: String? = null
    )
}
