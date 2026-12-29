package com.uiforge.service.game

/**
 * 游戏工程 Web 预览服务跨平台契约接口。
 *
 * 在支持本地 HTTP/HTTPS 服务的平台（JVM/Desktop）上管理本地静态预览服务，
 * 在不支持或沙盒限制的平台（Android/JS/iOS）提供安全空实现桩。
 */
interface PreviewServerBridge {

    /**
     * 应用预览服务器网络配置（局域网共享与偏好端口）。
     *
     * @param allowLan 是否允许局域网设备跨机访问（false: 仅监听 127.0.0.1，true: 监听 0.0.0.0）
     * @param preferredHttpPort 偏好的 HTTP 端口（0 表示系统随机分配）
     * @param preferredHttpsPort 偏好的 HTTPS 端口（0 表示系统随机分配）
     * @param restartIfRunning 当服务器正在运行且配置发生变更时，是否自动重启以应用新端口与监听绑定
     */
    fun applyConfig(
        allowLan: Boolean,
        preferredHttpPort: Int,
        preferredHttpsPort: Int,
        restartIfRunning: Boolean = true
    )

    /**
     * 手动平滑重启当前正在运行的预览服务实例。
     */
    fun restartRunningServers()

    /**
     * 手动启动或重新启动 HTTP 与 HTTPS 预览服务。
     *
     * @param allowLan 是否允许局域网设备跨机访问
     * @param preferredHttpPort 偏好的 HTTP 端口（0 表示系统随机分配）
     * @param preferredHttpsPort 偏好的 HTTPS 端口（0 表示系统随机分配）
     */
    fun startServers(
        allowLan: Boolean,
        preferredHttpPort: Int,
        preferredHttpsPort: Int
    )

    /**
     * 手动停止 HTTP 与 HTTPS 预览服务。
     */
    fun stopServers()

    /**
     * 获取本机当前可用的网络接口条目列表（含 IP 与网卡描述名）。
     */
    fun getLocalNetworkEntries(): List<PreviewNetworkInterfaceInfo>

    /**
     * 获取本机当前可用的 IPv4 地址列表（用于局域网二维码或跨机访问展示）。
     */
    fun getLocalIpv4Addresses(): List<String>
}

/**
 * 创建平台对应的 [PreviewServerBridge] 实例。
 */
expect fun createPreviewServerBridge(): PreviewServerBridge
