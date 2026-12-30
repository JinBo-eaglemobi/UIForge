package com.uiforge.service.ai

import com.uiforge.data.remote.NetworkClient
import com.uiforge.utils.AppLogger
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * 网页版 Google 翻译轻量客户端（纯 KMP commonMain）。
 *
 * 核心职责：
 * 1. 基于字符脚本统计估算文本中“非当前语言”字符占比，用于判定是否需要显示翻译入口；
 * 2. 优先调用 Google 翻译免 Key 公开端点（`translate_a/single?client=gtx`）完成原地翻译并做内存缓存；
 * 3. 提供官方网页版 URL 构造器，作为限流/网络受限场景下的一键浏览器兜底方案。
 */
object GoogleWebTranslateService {
    private const val TAG = "GoogleWebTranslate"
    private const val WEB_ENDPOINT = "https://translate.google.com/"
    private const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val MAX_CHUNK_LENGTH = 1800
    private const val MAX_WEB_URL_TEXT_LENGTH = 4500
    private const val MAX_CACHE_ENTRIES = 128
    private const val MIN_LANGUAGE_CHARS = 10

    private val ENDPOINTS = listOf(
        TranslateEndpoint(
            url = "https://translate.googleapis.com/translate_a/single",
            client = "dict-chrome-ex",
            format = ResponseFormat.SINGLE_SENTENCES
        ),
        TranslateEndpoint(
            url = "https://translate.google.com/translate_a/single",
            client = "dict-chrome-ex",
            format = ResponseFormat.SINGLE_SENTENCES
        ),
        TranslateEndpoint(
            url = "https://clients5.google.com/translate_a/t",
            client = "dict-chrome-ex",
            format = ResponseFormat.SIMPLE_ARRAY
        )
    )

    private enum class ResponseFormat {
        SINGLE_SENTENCES,
        SIMPLE_ARRAY
    }

    private data class TranslateEndpoint(
        val url: String,
        val client: String,
        val format: ResponseFormat
    )

    private val cache = LinkedHashMap<String, String>()

    /**
     * 将应用语言代码归一化为 Google 翻译识别的 `tl` 参数。
     */
    fun normalizeTargetLang(appLanguageCode: String): String {
        val normalized = appLanguageCode.trim().lowercase().replace('_', '-')
        return when {
            normalized.startsWith("zh-tw") || normalized.startsWith("zh-hk") || normalized.startsWith("zh-hant") -> "zh-TW"
            normalized.startsWith("zh") -> "zh-CN"
            normalized.startsWith("en") -> "en"
            normalized.isBlank() -> "zh-CN"
            else -> normalized
        }
    }

    /**
     * 计算文本中“非当前语言”自然语言字符占比（0f..1f）。
     *
     * 统计口径：仅计入自然语言文字字符（拉丁字母、CJK 汉字、假名、谚文、西里尔字母等），
     * 自动忽略数字、空白、标点及常见 Markdown 标记符号，避免代码块/符号稀释占比。
     */
    fun nonCurrentLanguageRatio(text: String, targetLangCode: String): Float {
        if (text.isBlank()) return 0f
        val targetLang = normalizeTargetLang(targetLangCode)
        val isTargetZh = targetLang.startsWith("zh")
        val isTargetEn = targetLang.startsWith("en")

        var totalLangChars = 0
        var nonCurrentChars = 0

        for (ch in text) {
            val isCjk = isCjkIdeograph(ch)
            val isLatin = isLatinLetter(ch)
            val isOtherScript = isOtherNaturalScript(ch)

            if (!isCjk && !isLatin && !isOtherScript) continue
            totalLangChars++

            val matchesTarget = when {
                isTargetZh -> isCjk
                isTargetEn -> isLatin
                else -> isLatin || isOtherScript
            }
            if (!matchesTarget) {
                nonCurrentChars++
            }
        }

        if (totalLangChars < MIN_LANGUAGE_CHARS) return 0f
        return nonCurrentChars.toFloat() / totalLangChars.toFloat()
    }

    /**
     * 当文本非当前语言字符占比严格超过阈值（默认 50%）时，返回 true。
     */
    fun shouldShowTranslateButton(
        text: String,
        targetLangCode: String,
        threshold: Float = 0.5f
    ): Boolean {
        return nonCurrentLanguageRatio(text, targetLangCode) > threshold
    }

    /**
     * 构造官方网页版 Google 翻译 URL，用作请求失败/限流时的浏览器兜底入口。
     */
    fun buildWebTranslateUrl(text: String, targetLangCode: String): String {
        val targetLang = normalizeTargetLang(targetLangCode)
        val clipped = if (text.length > MAX_WEB_URL_TEXT_LENGTH) {
            text.take(MAX_WEB_URL_TEXT_LENGTH)
        } else {
            text
        }
        return "$WEB_ENDPOINT?sl=auto&tl=$targetLang&text=${percentEncodeUtf8(clipped)}&op=translate"
    }

    /**
     * 读取内存缓存中的译文（命中则返回非空字符串，否则返回 null）。
     */
    fun getCachedTranslation(text: String, targetLangCode: String): String? {
        val targetLang = normalizeTargetLang(targetLangCode)
        return cache[cacheKey(targetLang, text)]
    }

    /**
     * 调用网页版 Google 翻译免 Key 公开端点将文本翻译为当前语言，支持长文本按段落分片与内存缓存。
     */
    suspend fun translate(text: String, targetLangCode: String): Result<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Result.success("")

        val targetLang = normalizeTargetLang(targetLangCode)
        val key = cacheKey(targetLang, text)
        cache[key]?.let { return Result.success(it) }

        return try {
            val chunks = splitIntoChunks(text, MAX_CHUNK_LENGTH)
            val translatedBuilder = StringBuilder()

            for ((index, chunk) in chunks.withIndex()) {
                if (chunk.isBlank()) {
                    translatedBuilder.append(chunk)
                    continue
                }
                val part = translateSingleChunk(chunk, targetLang)
                translatedBuilder.append(part)
                if (index < chunks.lastIndex && !part.endsWith('\n') && !chunks[index + 1].startsWith('\n')) {
                    translatedBuilder.append('\n')
                }
            }

            val result = translatedBuilder.toString()
            putCache(key, result)
            Result.success(result)
        } catch (e: Exception) {
            AppLogger.w(TAG, "Google 翻译请求失败: ${e::class.simpleName}: ${e.message}")
            Result.failure(e)
        }
    }

    private suspend fun translateSingleChunk(chunk: String, targetLang: String): String {
        var lastError: Exception? = null
        for (endpoint in ENDPOINTS) {
            try {
                val response = NetworkClient.shared.get(endpoint.url) {
                    headers.append("User-Agent", BROWSER_USER_AGENT)
                    parameter("client", endpoint.client)
                    parameter("sl", "auto")
                    parameter("tl", targetLang)
                    if (endpoint.format == ResponseFormat.SINGLE_SENTENCES) {
                        parameter("dt", "t")
                    }
                    parameter("q", chunk)
                    timeout {
                        requestTimeoutMillis = 12_000L
                        connectTimeoutMillis = 6_000L
                        socketTimeoutMillis = 12_000L
                    }
                }
                val body = response.bodyAsText()
                if (!response.status.isSuccess()) {
                    throw IllegalStateException("HTTP ${response.status.value}: ${response.status.description}")
                }
                return when (endpoint.format) {
                    ResponseFormat.SINGLE_SENTENCES -> parseGtxResponse(body)
                    ResponseFormat.SIMPLE_ARRAY -> parseSimpleArrayResponse(body)
                }
            } catch (e: Exception) {
                lastError = e
                AppLogger.w(TAG, "翻译通道 ${endpoint.url} 失败，尝试降级: ${e::class.simpleName}: ${e.message}")
            }
        }
        throw lastError ?: IllegalStateException("所有 Google 翻译通道均不可用")
    }

    private fun parseGtxResponse(rawJson: String): String {
        val root = Json.parseToJsonElement(rawJson)
        val sentences: JsonArray = root.jsonArray.firstOrNull()?.jsonArray
            ?: throw IllegalStateException("无法解析翻译响应结构")
        val sb = StringBuilder()
        for (element in sentences) {
            val segment = (element as? JsonArray)?.firstOrNull()?.jsonPrimitive?.content
            if (segment != null) {
                sb.append(segment)
            }
        }
        return sb.toString()
    }

    private fun parseSimpleArrayResponse(rawJson: String): String {
        val root = Json.parseToJsonElement(rawJson).jsonArray
        val first = root.firstOrNull()
            ?: throw IllegalStateException("无法解析翻译响应结构")
        return when (first) {
            is JsonArray -> first.firstOrNull()?.jsonPrimitive?.content
                ?: throw IllegalStateException("无法解析翻译响应文本")
            else -> first.jsonPrimitive.content
        }
    }

    private fun splitIntoChunks(text: String, maxLength: Int): List<String> {
        if (text.length <= maxLength) return listOf(text)

        val result = mutableListOf<String>()
        val current = StringBuilder()
        val paragraphs = text.split("\n")

        for ((index, paragraph) in paragraphs.withIndex()) {
            val line = if (index < paragraphs.lastIndex) "$paragraph\n" else paragraph
            if (line.length > maxLength) {
                if (current.isNotEmpty()) {
                    result.add(current.toString())
                    current.clear()
                }
                var start = 0
                while (start < line.length) {
                    val end = minOf(start + maxLength, line.length)
                    result.add(line.substring(start, end))
                    start = end
                }
            } else {
                if (current.length + line.length > maxLength && current.isNotEmpty()) {
                    result.add(current.toString())
                    current.clear()
                }
                current.append(line)
            }
        }

        if (current.isNotEmpty()) {
            result.add(current.toString())
        }
        return result
    }

    private fun cacheKey(targetLang: String, text: String): String = "$targetLang\u0000$text"

    private fun putCache(key: String, value: String) {
        if (cache.size >= MAX_CACHE_ENTRIES && !cache.containsKey(key)) {
            val oldestKey = cache.keys.firstOrNull()
            if (oldestKey != null) {
                cache.remove(oldestKey)
            }
        }
        cache[key] = value
    }

    private fun isCjkIdeograph(ch: Char): Boolean {
        val code = ch.code
        return code in 0x4E00..0x9FFF ||
            code in 0x3400..0x4DBF ||
            code in 0xF900..0xFAFF
    }

    private fun isLatinLetter(ch: Char): Boolean {
        val code = ch.code
        return ch in 'a'..'z' ||
            ch in 'A'..'Z' ||
            code in 0x00C0..0x00FF
    }

    private fun isOtherNaturalScript(ch: Char): Boolean {
        val code = ch.code
        return code in 0x3040..0x30FF || // Hiragana & Katakana
            code in 0xAC00..0xD7AF ||    // Hangul Syllables
            code in 0x0400..0x04FF ||    // Cyrillic
            code in 0x0600..0x06FF ||    // Arabic
            code in 0x0E00..0x0E7F       // Thai
    }

    private fun percentEncodeUtf8(input: String): String {
        val bytes = input.encodeToByteArray()
        val hexDigits = "0123456789ABCDEF"
        val sb = StringBuilder(bytes.size * 2)
        for (byte in bytes) {
            val value = byte.toInt() and 0xFF
            val isUnreserved = (value in 'a'.code..'z'.code) ||
                (value in 'A'.code..'Z'.code) ||
                (value in '0'.code..'9'.code) ||
                value == '-'.code || value == '_'.code || value == '.'.code || value == '~'.code
            if (isUnreserved) {
                sb.append(value.toChar())
            } else {
                sb.append('%')
                sb.append(hexDigits[value shr 4])
                sb.append(hexDigits[value and 0x0F])
            }
        }
        return sb.toString()
    }
}
