package com.uiforge.service.ai

import com.uiforge.model.ai.AiModelInfo
import com.uiforge.model.app.ApiFlavor
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Interactions 请求入参净化器（发送前的最后一道 Token 守卫）。
 *
 * 职责：① 基于请求模型估算输入 token（合法图片 part 按固定单价计，不当作文本）；
 * ② 剥离文本载荷（function_result JSON / 历史消息）中内嵌的图片 base64；
 * ③ 超限时生成降级请求（丢弃内联图片 + 剥离 base64 + 截断超长文本）；
 * ④ 识别服务端「输入 token 超限」错误。
 */
object InteractionsInputSanitizer {
    const val DEFAULT_INPUT_TOKEN_LIMIT = 1_048_576L
    const val FALLBACK_INPUT_TOKEN_LIMIT = 600_000L
    const val IMAGE_TOKENS = 1100L
    const val MAX_TEXT_ITEM_CHARS = 60_000

    private const val LIMIT_SAFETY_FACTOR = 0.7
    private const val ESTIMATE_BASE64_RUN_MIN_CHARS = 1024
    private const val STRIP_BASE64_RUN_MIN_CHARS = 4096
    private const val DATA_URI_IMAGE_PREFIX = "data:image/"
    private const val DATA_URI_MIN_LENGTH = 128
    private const val CJK_CODE_START = 0x2E80
    private const val CJK_CODE_END = 0xFEFF

    private val stripBase64Run = Regex("[A-Za-z0-9+/=_-]{$STRIP_BASE64_RUN_MIN_CHARS,}")

    fun estimateInputTokens(request: GeminiChatRequest): Long {
        var tokens = 0L
        request.systemInstruction?.let { tokens += estimateTextTokens(it) }
        tokens += estimateTextTokens(request.effectivePrompt)
        tokens += request.attachments.size * IMAGE_TOKENS
        request.tools.forEach { tool ->
            tool.functionDeclarations?.forEach { tokens += estimateTextTokens(it.toString()) }
        }
        // Interactions 协议经 previous_interaction_id 续接时只上行增量（历史留存于云端），history 不参与估算
        if (request.apiFlavor != ApiFlavor.INTERACTIONS) {
            request.history.forEach { item ->
                tokens += estimateTextTokens(item.text)
                tokens += item.attachments.size * IMAGE_TOKENS
                item.functionCalls.forEach { tokens += estimateTextTokens(it.argsJson) }
                item.functionResults.forEach { tokens += estimateFunctionResultTokens(it) }
            }
        }
        request.functionResults.forEach { tokens += estimateFunctionResultTokens(it) }
        return tokens
    }

    fun estimateRoundDeltaTokens(request: GeminiChatRequest): Long {
        var tokens = 0L
        tokens += estimateTextTokens(request.effectivePrompt)
        tokens += request.attachments.size * IMAGE_TOKENS
        request.functionResults.forEach { tokens += estimateFunctionResultTokens(it) }
        return tokens
    }

    fun resolveInputTokenLimit(request: GeminiChatRequest): Long {
        val declared = request.model.inputTokenLimit
        return if (declared > 0L) (declared * LIMIT_SAFETY_FACTOR).toLong() else FALLBACK_INPUT_TOKEN_LIMIT
    }

    fun resolveModelWindowTokens(model: AiModelInfo): Long =
        if (model.inputTokenLimit > 0L) model.inputTokenLimit else FALLBACK_INPUT_TOKEN_LIMIT

    fun isOverLimit(request: GeminiChatRequest): Boolean =
        estimateInputTokens(request) > resolveInputTokenLimit(request)

    fun estimateTextTokens(text: String): Long {
        if (text.isEmpty()) return 0L
        var ascii = 0L
        var wide = 0L
        var run = 0L
        var base64Tokens = 0L
        for (ch in text) {
            if (isBase64Char(ch)) {
                run++
                continue
            }
            if (run >= ESTIMATE_BASE64_RUN_MIN_CHARS) base64Tokens += run * 10 / 14 else ascii += run
            run = 0
            if (ch.code in CJK_CODE_START..CJK_CODE_END) wide++ else ascii++
        }
        if (run >= ESTIMATE_BASE64_RUN_MIN_CHARS) base64Tokens += run * 10 / 14 else ascii += run
        return ascii / 4 + wide + base64Tokens
    }

    fun stripEmbeddedImages(raw: String): String {
        if (raw.length < STRIP_BASE64_RUN_MIN_CHARS) return raw
        return stripBase64Run.replace(raw) { omittedMark(it.value.length) }
    }

    fun stripEmbeddedImages(json: JsonObject): JsonObject =
        JsonObject(json.mapValues { (_, value) -> sanitizeElement(value) })

    fun sanitizeRequest(
        request: GeminiChatRequest,
        stripAttachments: Boolean = false
    ): GeminiChatRequest {
        val history = request.history.map { item ->
            item.copy(
                text = truncateText(item.text),
                functionResults = item.functionResults.map { sanitizeFunctionResponse(it) }
            )
        }
        val attachments = if (stripAttachments) emptyList() else request.attachments
        return request.copy(
            history = history,
            attachments = attachments,
            functionResults = request.functionResults.map { sanitizeFunctionResponse(it) }
        )
    }

    fun isInputTokenExceeded(errorMessage: String?, rawResponseJson: String?): Boolean {
        val combined = "${errorMessage ?: ""} ${rawResponseJson ?: ""}".lowercase()
        return combined.contains("token count exceeds") ||
                combined.contains("exceeds the maximum number of tokens allowed") ||
                (combined.contains("input token count") && combined.contains("exceeds")) ||
                (combined.contains("exceeds the maximum") && combined.contains("token"))
    }

    private fun sanitizeElement(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> stripEmbeddedImages(element)
        is JsonArray -> JsonArray(element.map { sanitizeElement(it) })
        is JsonPrimitive -> if (element.isString) {
            val cleaned = sanitizeText(element.content)
            if (cleaned == element.content) element else JsonPrimitive(cleaned)
        } else element
    }

    private fun sanitizeText(text: String): String {
        if (text.length < DATA_URI_MIN_LENGTH) return text
        if (text.startsWith(DATA_URI_IMAGE_PREFIX)) return omittedMark(text.length)
        return stripEmbeddedImages(text)
    }

    private fun sanitizeFunctionResponse(response: GeminiFunctionResponse): GeminiFunctionResponse {
        val cleaned = stripEmbeddedImages(response.responseJson)
        if (cleaned === response.responseJson && response.images.isEmpty()) return response
        return response.copy(responseJson = cleaned, images = emptyList())
    }

    private fun truncateText(text: String): String {
        if (text.length <= MAX_TEXT_ITEM_CHARS) return text
        return text.take(MAX_TEXT_ITEM_CHARS) + "<truncated:${text.length - MAX_TEXT_ITEM_CHARS} chars>"
    }

    private fun omittedMark(length: Int): String = "<omitted:$length chars>"

    private fun estimateFunctionResultTokens(response: GeminiFunctionResponse): Long =
        estimateTextTokens(response.responseJson) + response.images.size * IMAGE_TOKENS

    private fun isBase64Char(ch: Char): Boolean =
        ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' ||
                ch == '+' || ch == '/' || ch == '=' || ch == '_' || ch == '-'
}
