package com.uiforge.service.chat

/**
 * AI 对话异常自愈决策结果
 */
data class ChatErrorRecoveryDecision(
    val canAutoRecover: Boolean,
    val shouldCompressBeforeAutoRetry: Boolean = false,
    val canContinueExecution: Boolean,
    val recoveryHint: String,
    val developerCodeNote: String? = null
)

/**
 * AI 对话异常恢复与断点接力决策策略
 */
object ChatErrorRecoveryPolicy {

    fun decide(
        classified: ClassifiedChatError,
        hasRecoverableContext: Boolean,
        configuredMaxRetries: Int = 1
    ): ChatErrorRecoveryDecision {
        return when (classified.type) {
            ChatErrorType.INPUT_TOKEN_EXCEEDED -> ChatErrorRecoveryDecision(
                canAutoRecover = configuredMaxRetries > 0,
                shouldCompressBeforeAutoRetry = true,
                canContinueExecution = true,
                recoveryHint = "已支持自动压缩换锚并保留关键工具进度，可点击「继续执行」从断点续跑，或先点击顶部压缩按钮提炼设计记忆。"
            )

            ChatErrorType.INVALID_REQUEST -> ChatErrorRecoveryDecision(
                canAutoRecover = false,
                canContinueExecution = false,
                recoveryHint = "请检查并精简输入内容或参数后重新生成。"
            )

            ChatErrorType.SAFETY_BLOCKED -> ChatErrorRecoveryDecision(
                canAutoRecover = false,
                canContinueExecution = false,
                recoveryHint = "请调整表述方式或移除敏感附件后重新发送。"
            )

            ChatErrorType.RATE_LIMIT_429,
            ChatErrorType.OVERLOADED_503,
            ChatErrorType.TIMEOUT -> ChatErrorRecoveryDecision(
                canAutoRecover = configuredMaxRetries > 0,
                canContinueExecution = true,
                recoveryHint = "已保留断点前已执行的工具进度，可点击「继续执行」从断点续跑。"
            )

            ChatErrorType.UNKNOWN -> ChatErrorRecoveryDecision(
                canAutoRecover = false,
                canContinueExecution = hasRecoverableContext,
                recoveryHint = if (hasRecoverableContext) {
                    "可点击「继续执行」从断点续跑，或核对配置与运行日志。"
                } else {
                    "请核对网络、API Key 配置或查看运行日志。"
                },
                developerCodeNote = classified.unrecognizedErrorCode?.let {
                    "检测到未识别的服务端错误码 [HTTP $it]，已记录至运行日志，方便后续针对性适配处理。"
                }
            )
        }
    }
}
