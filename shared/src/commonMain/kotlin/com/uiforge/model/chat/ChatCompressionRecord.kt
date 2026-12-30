package com.uiforge.model.chat

import kotlinx.serialization.Serializable

/**
 * 单次上下文压缩（自动或手动）的结构化留痕元数据，用于在聊天时间线中常驻展示并支持展开查看明细。
 */
@Serializable
data class ChatCompressionRecord(
    /** 触发来源：manual / preflight_auto / preflight_repair / loop_pivot / overflow_heal */
    val triggerSource: String,
    /** 执行模式：llm_summary / local_fallback */
    val mode: String = "llm_summary",
    /** 是否正在执行压缩中 */
    val isRunning: Boolean = false,
    /** 本次归档压缩的消息条数 */
    val compressedCount: Int = 0,
    /** 保留在活跃窗口内的消息条数 */
    val keptCount: Int = 0,
    /** 预估节省的 Token 数 */
    val estimatedTokensSaved: Long = 0L,
    /** 触发前的输入/累计 Token 水位（0 表示未采集） */
    val tokensBefore: Long = 0L,
    /** 当前模型上下文窗口上限（0 表示未知） */
    val windowLimit: Long = 0L,
    /** 是否已清空 previousInteractionId 执行换锚 */
    val clearedInteractionAnchor: Boolean = false,
    /** 事中自愈当前第几次（仅 overflow_heal 场景） */
    val healAttempt: Int? = null,
    /** 事中自愈最大重试次数（仅 overflow_heal 场景） */
    val healMaxAttempts: Int? = null,
    /** 触发原因或异常降级说明 */
    val triggerDetail: String = "",
    /** 提炼后的设计记忆 Markdown 正文 */
    val summaryMarkdown: String = ""
)
