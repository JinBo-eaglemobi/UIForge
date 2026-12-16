package com.uiforge.model.app

import kotlinx.serialization.Serializable

/**
 * 跨平台设备唯一标识数据模型
 *
 * @property deviceId 规范化硬件指纹或兜底标识的 64 位小写 SHA-256 摘要
 * @property platform 采集来源平台标识（如 "windows" / "macos" / "linux" / "android" / "js" / "ios"）
 * @property factorHashes 各硬件维度规范化后的独立 SHA-256 哈希映射，供后续多因子容错匹配使用
 * @property isFallback 是否因无法读取硬件锚点而退化为软件持久化的随机安装 ID
 */
@Serializable
data class DeviceIdentity(
    val deviceId: String = "",
    val platform: String = "",
    val factorHashes: Map<String, String> = emptyMap(),
    val isFallback: Boolean = false
)
