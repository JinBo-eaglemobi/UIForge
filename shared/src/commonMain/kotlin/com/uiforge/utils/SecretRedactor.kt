package com.uiforge.utils

/**
 * 密钥脱敏统一入口（密钥安全性红线的最后一道闸门）。
 *
 * 对 URL 查询串（`?key=`）、请求头（`x-goog-api-key` / `Authorization`）与裸密钥（`AIza…` / `Bearer …`）
 * 做无差别脱敏，供日志、流量报文落盘与工具结果透传前统一调用。
 */
object SecretRedactor {
    private const val REDACTED = "***REDACTED***"

    private val PRECHECK_MARKERS = listOf("key=", "api_key", "apikey", "token=", "AIza", "Bearer ", "api-key", "ghp_", "github_pat_")

    private val URL_QUERY_SECRET = Regex("([?&](?:key|api_key|apikey|access_token|token)=)[^\\s&\"'<>\\\\]+", RegexOption.IGNORE_CASE)
    private val HEADER_SECRET = Regex(
        "([\"']?(?:x-goog-api-key|x-api-key|authorization|access_token|refresh_token|api_key|apikey|client_secret)[\"']?\\s*[:=]\\s*[\"']?(?:Bearer\\s+)?)[A-Za-z0-9._\\-]{16,}",
        RegexOption.IGNORE_CASE
    )
    private val BEARER_TOKEN = Regex("\\bBearer\\s+[A-Za-z0-9._\\-]{16,}")
    private val GOOGLE_API_KEY = Regex("\\bAIza[0-9A-Za-z_\\-]{20,60}")
    private val GITHUB_TOKEN = Regex("\\b(?:ghp_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,})")

    fun redact(input: String): String {
        if (input.isEmpty() || PRECHECK_MARKERS.none { input.contains(it, ignoreCase = true) }) return input
        var output = URL_QUERY_SECRET.replace(input) { "${it.groupValues[1]}$REDACTED" }
        output = HEADER_SECRET.replace(output) { "${it.groupValues[1]}$REDACTED" }
        output = BEARER_TOKEN.replace(output) { "Bearer $REDACTED" }
        output = GOOGLE_API_KEY.replace(output, REDACTED)
        output = GITHUB_TOKEN.replace(output, REDACTED)
        return output
    }

    fun redactUrl(url: String): String = redact(url)

    fun mask(key: String?): String {
        if (key.isNullOrBlank()) return "UNSET"
        if (key.length <= 8) return "******"
        return "${key.take(4)}...${key.takeLast(4)}"
    }
}
