package com.uiforge.service.game

/**
 * Android 平台的 [PreviewServerBridge] 空实现桩。
 */
class AndroidPreviewServerBridge : PreviewServerBridge {

    override fun applyConfig(
        allowLan: Boolean,
        preferredHttpPort: Int,
        preferredHttpsPort: Int,
        restartIfRunning: Boolean
    ) {
        // Android 平台暂不支持运行内置预览 HTTP 服务
    }

    override fun restartRunningServers() {
        // Android 平台暂不支持运行内置预览 HTTP 服务
    }

    override fun startServers(
        allowLan: Boolean,
        preferredHttpPort: Int,
        preferredHttpsPort: Int
    ) {
        // Android 平台暂不支持运行内置预览 HTTP 服务
    }

    override fun stopServers() {
        // Android 平台暂不支持运行内置预览 HTTP 服务
    }

    override fun getLocalNetworkEntries(): List<PreviewNetworkInterfaceInfo> = emptyList()

    override fun getLocalIpv4Addresses(): List<String> = emptyList()
}

actual fun createPreviewServerBridge(): PreviewServerBridge = AndroidPreviewServerBridge()
