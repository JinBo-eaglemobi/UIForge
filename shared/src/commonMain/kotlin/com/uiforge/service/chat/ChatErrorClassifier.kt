package com.uiforge.service.chat

import com.uiforge.service.ai.InteractionsInputSanitizer
import com.uiforge.utils.AppLogger

/**
 * AI 对话异常类型分类枚举
 */
enum class ChatErrorType {
    RATE_LIMIT_429,        // 官方配额受限或并发超限
    OVERLOADED_503,        // 服务过载或临时不可用
    TIMEOUT,               // 网络/套接字连接超时
    SAFETY_BLOCKED,        // 触发 Google 安全合规拦截
    INPUT_TOKEN_EXCEEDED,  // 输入 token 超出模型上下文上限
    INVALID_REQUEST,       // 请求参数或输入内容校验失败 (400 Bad Request)
    UNKNOWN                // 未知/未明确分类的异常
}

/**
 * 结构化分类诊断结果
 */
data class ClassifiedChatError(
    val type: ChatErrorType,
    val friendlyTitle: String,
    val friendlyAdvice: String,
    val originalMessage: String,
    val unrecognizedErrorCode: Int? = null
)

/**
 * AI 对话网络与服务端异常智能诊断分类器
 */
object ChatErrorClassifier {

    private val UNRECOGNIZED_HTTP_CODE_REGEX = Regex("""(?:HTTP\s*|status[_\s:=]+|code[_\s:=]+|\b)(4\d{2}|5\d{2})\b""", RegexOption.IGNORE_CASE)

    /**
     * 对原始异常信息进行特征匹配，提取错误类型与客观排查提示
     */
    fun classify(rawErrorMessage: String?): ClassifiedChatError {
        val msg = rawErrorMessage.orEmpty()
        val lower = msg.lowercase()

        return when {
            // 输入 token 超出模型上下文上限 (须最先判定: 服务端同样返回 400)
            InteractionsInputSanitizer.isInputTokenExceeded(msg, null) || msg.contains("超出模型上下文上限") -> {
                ClassifiedChatError(
                    type = ChatErrorType.INPUT_TOKEN_EXCEEDED,
                    friendlyTitle = "输入内容超出模型上下文上限",
                    friendlyAdvice = "单次请求携带的素材或文本内容超出模型上下文窗口限制，请减少单次读取的素材数量或拆分任务。",
                    originalMessage = msg
                )
            }
            // 429 配额或速率超限
            lower.contains("429") || lower.contains("resource_exhausted") || lower.contains("quota exceeded") || lower.contains("rate limit") -> {
                ClassifiedChatError(
                    type = ChatErrorType.RATE_LIMIT_429,
                    friendlyTitle = "官方配额受限 (429 Resource Exhausted)",
                    friendlyAdvice = "当前所选模型的并发请求已达到官方上限或额度耗尽。",
                    originalMessage = msg
                )
            }
            // 503 或服务过载
            lower.contains("503") || lower.contains("unavailable") || lower.contains("overloaded") || lower.contains("high demand") -> {
                ClassifiedChatError(
                    type = ChatErrorType.OVERLOADED_503,
                    friendlyTitle = "模型服务临时过载 (503 Service Unavailable)",
                    friendlyAdvice = "Google 官方节点当前负载极高或临时不可用。",
                    originalMessage = msg
                )
            }
            // 超时或 DNS/网络异常
            lower.contains("timeout") || lower.contains("timed out") || lower.contains("sockettimeout") || lower.contains("connectexception") || lower.contains("unresolvedaddress") || lower.contains("dns") || lower.contains("network error") || lower.contains("network exception") || lower.contains("网络通信异常") || lower.contains("网络连接失败") -> {
                ClassifiedChatError(
                    type = ChatErrorType.TIMEOUT,
                    friendlyTitle = "网络连接或域名解析异常 (Network / DNS Error)",
                    friendlyAdvice = "与 Google AI 服务器建立连接或域名解析失败 (如 UnresolvedAddressException)，请核对本地网络连接与代理设置。",
                    originalMessage = msg
                )
            }
            // 安全合规拦截
            lower.contains("safety") || lower.contains("blocked") || lower.contains("harmful") || lower.contains("finish_reason_safety") -> {
                ClassifiedChatError(
                    type = ChatErrorType.SAFETY_BLOCKED,
                    friendlyTitle = "安全审核拦截 (Content Safety Blocked)",
                    friendlyAdvice = "生成内容被模型的安全与合规过滤器判定为敏感，请调整提示词文案。",
                    originalMessage = msg
                )
            }
            // 请求参数或输入内容校验失败
            lower.contains("invalid_argument") || lower.contains("invalid_request") || lower.contains("400") || lower.contains("schema") -> {
                ClassifiedChatError(
                    type = ChatErrorType.INVALID_REQUEST,
                    friendlyTitle = "请求参数或内容异常 (400 Bad Request)",
                    friendlyAdvice = "请求参数或输入内容未通过服务端校验，请展开下方原始错误信息排查。",
                    originalMessage = msg
                )
            }
            // 兜底
            else -> {
                val extractedCode = UNRECOGNIZED_HTTP_CODE_REGEX.find(msg)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.toIntOrNull()
                    ?.takeIf { it != 429 && it != 503 }

                if (extractedCode != null) {
                    AppLogger.w("ChatErrorClassifier", "检测到未识别的服务端错误码: HTTP $extractedCode | raw=${msg.take(300)}")
                    ClassifiedChatError(
                        type = ChatErrorType.UNKNOWN,
                        friendlyTitle = "未识别的服务端异常 (HTTP $extractedCode)",
                        friendlyAdvice = "服务器返回了尚未适配的错误码 [HTTP $extractedCode]，已记录至运行日志以便后续针对性处理。",
                        originalMessage = msg.ifBlank { "未捕获到服务详细错误正文（可点击顶部工具栏查看网络通信档案核验原始响应）" },
                        unrecognizedErrorCode = extractedCode
                    )
                } else {
                    ClassifiedChatError(
                        type = ChatErrorType.UNKNOWN,
                        friendlyTitle = "服务响应异常 (API Error)",
                        friendlyAdvice = "未能成功获取 AI 模型的回复，请展开下方原始错误信息或核验网络通信档案。",
                        originalMessage = msg.ifBlank { "未捕获到服务详细错误正文（可点击顶部工具栏查看网络通信档案核验原始响应）" }
                    )
                }
            }
        }
    }
}
