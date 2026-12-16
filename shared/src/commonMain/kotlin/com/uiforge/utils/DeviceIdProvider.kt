package com.uiforge.utils

import com.uiforge.model.app.DeviceIdentity

/**
 * 平台原始硬件采集因子载体（仅在内存瞬时流转，禁止持久化或打印明文）
 */
internal data class RawDeviceFactors(
    val platform: String,
    val factors: Map<String, String>,
    val fallbackId: String? = null
)

/**
 * 采集当前平台原始硬件因子与软件兜底标识
 */
internal expect suspend fun collectRawDeviceFactors(): RawDeviceFactors

/**
 * 计算输入字符串的 64 位小写 SHA-256 十六进制摘要
 */
internal expect fun sha256Hex(input: String): String

private val INVALID_HARDWARE_PLACEHOLDERS = setOf(
    "00000000-0000-0000-0000-000000000000",
    "FFFFFFFF-FFFF-FFFF-FFFF-FFFFFFFFFFFF",
    "TO BE FILLED BY O.E.M.",
    "DEFAULT STRING",
    "SYSTEM SERIAL NUMBER",
    "NONE",
    "N/A",
    "UNKNOWN",
    "9774D56D682E549C"
)

private fun isValidHardwareFactor(value: String): Boolean {
    val normalized = value.trim().uppercase()
    if (normalized.isEmpty() || normalized.length < 3) return false
    if (normalized in INVALID_HARDWARE_PLACEHOLDERS) return false
    if (normalized.all { it == '0' || it == 'F' || it == '-' }) return false
    return true
}

/**
 * 采集并规范化当前设备的跨平台唯一标识
 */
suspend fun collectPlatformDeviceIdentity(): DeviceIdentity {
    val raw = collectRawDeviceFactors()
    val factorHashes = raw.factors
        .entries
        .filter { (_, v) -> isValidHardwareFactor(v) }
        .sortedBy { it.key }
        .associate { (key, value) ->
            val normalized = value.trim().uppercase()
            key to sha256Hex("$key:$normalized")
        }

    if (factorHashes.isNotEmpty()) {
        val joined = factorHashes.entries.joinToString("|") { (k, h) -> "$k=$h" }
        val deviceId = sha256Hex("${raw.platform}|$joined")
        return DeviceIdentity(
            deviceId = deviceId,
            platform = raw.platform,
            factorHashes = factorHashes,
            isFallback = false
        )
    }

    val fb = raw.fallbackId?.trim()?.takeIf { it.isNotEmpty() }
    return if (fb != null) {
        DeviceIdentity(
            deviceId = sha256Hex("${raw.platform}|fallback:$fb"),
            platform = raw.platform,
            factorHashes = emptyMap(),
            isFallback = true
        )
    } else {
        DeviceIdentity(
            platform = raw.platform,
            isFallback = true
        )
    }
}
