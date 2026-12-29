package com.uiforge.service.game

/**
 * Web (JS) 平台的 [PreviewServerBridge] 空实现桩。
 */
class JsPreviewServerBridge : PreviewServerBridge {

    override fun applyConfig(
        allowLan: Boolean,
        preferredHttpPort: Int,
        preferredHttpsPort: Int,
        restartIfRunning: Boolean
    ) {
        // 浏览器沙盒环境下不支持运行内置预览 HTTP 服务
    }

    override fun restartRunningServers() {
        // 浏览器沙盒环境下不支持运行内置预览 HTTP 服务
    }

    override fun startServers(
        allowLan: Boolean,
        preferredHttpPort: Int,
        preferredHttpsPort: Int
    ) {
        // 浏览器沙盒环境下不支持运行内置预览 HTTP 服务
    }

    override fun stopServers() {
        // 浏览器沙盒环境下不支持运行内置预览 HTTP 服务
    }

    override fun getLocalNetworkEntries(): List<PreviewNetworkInterfaceInfo> = emptyList()

    override fun getLocalIpv4Addresses(): List<String> = emptyList()
}

actual fun createPreviewServerBridge(): PreviewServerBridge = JsPreviewServerBridge()
