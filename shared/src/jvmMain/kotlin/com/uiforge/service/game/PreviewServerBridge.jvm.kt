package com.uiforge.service.game

/**
 * JVM 桌面平台的 [PreviewServerBridge] 实现。
 * 直接委托给单例 [LocalPreviewServer]。
 */
class JvmPreviewServerBridge : PreviewServerBridge {

    override fun applyConfig(
        allowLan: Boolean,
        preferredHttpPort: Int,
        preferredHttpsPort: Int,
        restartIfRunning: Boolean
    ) {
        LocalPreviewServer.applyConfig(
            allowLan = allowLan,
            preferredHttpPort = preferredHttpPort,
            preferredHttpsPort = preferredHttpsPort,
            restartIfRunning = restartIfRunning
        )
    }

    override fun restartRunningServers() {
        LocalPreviewServer.restartRunningServers()
    }

    override fun startServers(
        allowLan: Boolean,
        preferredHttpPort: Int,
        preferredHttpsPort: Int
    ) {
        LocalPreviewServer.startServers(
            allowLan = allowLan,
            preferredHttpPort = preferredHttpPort,
            preferredHttpsPort = preferredHttpsPort
        )
    }

    override fun stopServers() {
        LocalPreviewServer.stopServers()
    }

    override fun getLocalNetworkEntries(): List<PreviewNetworkInterfaceInfo> =
        LocalPreviewServer.getLocalNetworkEntries()

    override fun getLocalIpv4Addresses(): List<String> =
        LocalPreviewServer.getLocalIpv4Addresses()
}

actual fun createPreviewServerBridge(): PreviewServerBridge = JvmPreviewServerBridge()
