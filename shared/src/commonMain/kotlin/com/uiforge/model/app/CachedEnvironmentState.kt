package com.uiforge.model.app

import com.uiforge.model.gameproject.NodeEnvStatus
import kotlinx.serialization.Serializable

/**
 * 可序列化的 Python 核心环境检查项快照
 */
@Serializable
data class CachedEnvironmentItem(
    val name: String,
    val isInstalled: Boolean = false,
    val version: String? = null,
    val latestVersion: String? = null,
    val officialUrl: String = ""
)

/**
 * 绑定设备唯一码的本地运行环境统一缓存快照
 *
 * @property boundDeviceId 绑定的设备唯一标识（必须与当前设备匹配才生效）
 * @property updatedAtEpochMs 最近一次更新时间戳（毫秒）
 * @property pythonItems Python 核心依赖检查项列表
 * @property pipPackages 已安装及推荐 Pip 包列表
 * @property nodeEnvStatus Node.js / Git / Java / Gradle 工具链环境快照
 */
@Serializable
data class CachedEnvironmentSnapshot(
    val boundDeviceId: String = "",
    val updatedAtEpochMs: Long = 0L,
    val pythonItems: List<CachedEnvironmentItem> = emptyList(),
    val pipPackages: List<PipPackageInfo> = emptyList(),
    val nodeEnvStatus: NodeEnvStatus? = null
)
