package com.uiforge.service.game

/**
 * 本机网络接口信息数据模型。
 *
 * @property ip 本机 IPv4 地址
 * @property interfaceName 网络接口描述名或接口标识（如网卡名称）
 */
data class PreviewNetworkInterfaceInfo(
    val ip: String,
    val interfaceName: String
)
