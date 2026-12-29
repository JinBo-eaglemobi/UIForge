package com.uiforge.service.game

/**
 * iOS 平台的 [PreviewServerBridge] 空实现桩。
 */
class IosPreviewServerBridge : PreviewServerBridge {

    override fun applyConfig(
        allowLan: Boolean,
        preferredHttpPort: Int,
        preferredHttpsPort: Int,
        restartIfRunning: Boolean
    ) {
        // iOS 沙盒环境下不支持运行内置预览 HTTP 服务
    }

    override fun restartRunningServers() {
        // iOS 沙盒环境下不支持运行内置预览 HTTP 服务
    }

    override fun startServers(
        allowLan: Boolean,
        preferredHttpPort: Int,
        preferredHttpsPort: Int
    ) {
        // iOS 沙盒环境下不支持运行内置预览 HTTP 服务
    }

    override fun stopServers() {
        // iOS 沙盒环境下不支持运行内置预览 HTTP 服务
    }

    override fun getLocalNetworkEntries(): List<PreviewNetworkInterfaceInfo> = emptyList()

    override fun getLocalIpv4Addresses(): List<String> = emptyList()
}

actual fun createPreviewServerBridge(): PreviewServerBridge = IosPreviewServerBridge()
