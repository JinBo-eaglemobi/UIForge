package com.uiforge.service.game

private object AndroidEmbeddedBrowserControlBridge : EmbeddedBrowserControlBridge {
    override fun isPlatformSupported(): Boolean = false
    override suspend fun getStatus(): String = """{"supported":false,"error":"Embedded browser control is only supported on Desktop (JVM)."}"""
    override suspend fun navigate(action: String, url: String?, ignoreCache: Boolean): String = """{"error":"Unsupported platform"}"""
    override suspend fun evalJs(expression: String, awaitPromise: Boolean): String = """{"error":"Unsupported platform"}"""
    override suspend fun sendCdp(method: String, paramsJson: String?): String = """{"error":"Unsupported platform"}"""
    override suspend fun snapshot(maxNodes: Int): String = """{"error":"Unsupported platform"}"""
    override suspend fun interact(
        action: String,
        selector: String?,
        text: String?,
        key: String?,
        x: Double?,
        y: Double?,
        endX: Double?,
        endY: Double?,
        deltaY: Double?
    ): String = """{"error":"Unsupported platform"}"""
    override suspend fun screenshot(selector: String?, fullPage: Boolean, savePath: String?): String = """{"error":"Unsupported platform"}"""
    override suspend fun getConsole(level: String?, clear: Boolean, limit: Int): String = """{"error":"Unsupported platform"}"""
    override suspend fun getNetwork(filter: String?, requestId: String?, clear: Boolean, limit: Int): String = """{"error":"Unsupported platform"}"""
    override suspend fun storage(action: String, scope: String, key: String?, value: String?): String = """{"error":"Unsupported platform"}"""
    override suspend fun performance(): String = """{"error":"Unsupported platform"}"""
    override suspend fun layaInspect(action: String, nodeId: String?, propName: String?, propValue: String?): String = """{"error":"Unsupported platform"}"""
    override suspend fun tabControl(action: String, url: String?): String = """{"error":"Unsupported platform"}"""
}

actual fun createEmbeddedBrowserControlBridge(): EmbeddedBrowserControlBridge = AndroidEmbeddedBrowserControlBridge
