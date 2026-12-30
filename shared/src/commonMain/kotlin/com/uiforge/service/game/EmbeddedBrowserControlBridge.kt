package com.uiforge.service.game

/**
 * 内置 Chromium (CEF) 运行态无感控制与 CDP 通信桥接接口。
 *
 * 桌面端 (JVM) 提供基于 Chrome DevTools Protocol (CDP) 的全功能受控通道，
 * 非桌面端提供平台门禁空实现。
 */
interface EmbeddedBrowserControlBridge {

    /**
     * 当前平台是否支持内置浏览器受控与 CDP 调试（仅桌面端 JVM 返回 true）。
     */
    fun isPlatformSupported(): Boolean

    /**
     * 获取内置浏览器运行状态（JSON 结构：是否支持、是否有活跃浏览器、当前 URL、CDP 端口、缓冲条数，包含 kernelReady、previewBrowserMode 与 guidance 字段）。
     */
    suspend fun getStatus(): String

    /**
     * 导航控制：支持 goto, reload, back, forward。
     */
    suspend fun navigate(action: String, url: String? = null, ignoreCache: Boolean = false): String

    /**
     * 通过 CDP Runtime.evaluate 无限制执行任意 JavaScript 脚本并返回结果 JSON。
     */
    suspend fun evalJs(expression: String, awaitPromise: Boolean = true): String

    /**
     * 零限制直通发送任意 Chromium 146 CDP 原生协议命令。
     */
    suspend fun sendCdp(method: String, paramsJson: String? = null): String

    /**
     * 采集当前页面的可交互/精简 DOM 树快照。
     */
    suspend fun snapshot(maxNodes: Int = 100): String

    /**
     * 执行仿真交互：click, double_click, hover, fill, type_text, press_key, scroll, drag。
     */
    suspend fun interact(
        action: String,
        selector: String? = null,
        text: String? = null,
        key: String? = null,
        x: Double? = null,
        y: Double? = null,
        endX: Double? = null,
        endY: Double? = null,
        deltaY: Double? = null
    ): String

    /**
     * 截取页面或指定选择器区域的屏幕截图并落盘。
     */
    suspend fun screenshot(selector: String? = null, fullPage: Boolean = false, savePath: String? = null): String

    /**
     * 获取 Console 日志缓冲列表（可按 level 过滤并支持消费后清理）。
     */
    suspend fun getConsole(level: String? = null, clear: Boolean = false, limit: Int = 100): String

    /**
     * 获取 Network 网络请求与响应缓冲列表（支持关键字过滤或按 requestId 过滤）。
     */
    suspend fun getNetwork(filter: String? = null, requestId: String? = null, clear: Boolean = false, limit: Int = 100): String

    /**
     * Web 存储管理（localStorage / sessionStorage / cookies）。
     */
    suspend fun storage(action: String, scope: String = "localStorage", key: String? = null, value: String? = null): String

    /**
     * 实时性能指标采集（FPS, JS 内存堆, DOM 节点数, CDP Performance 指标）。
     */
    suspend fun performance(): String

    /**
     * LayaAir / HTML5 游戏引擎运行态树型检查与属性读写。
     */
    suspend fun layaInspect(action: String, nodeId: String? = null, propName: String? = null, propValue: String? = null): String

    /**
     * 注册按需唤起独立内置预览窗口的回调（供 AI/MCP 在无活跃浏览器且内核已就绪时拉起预览窗口，不修改用户预览模式偏好）。
     */
    fun registerPreviewWindowLauncher(launcher: ((url: String) -> Boolean)?) {}

    /**
     * 标签页与 Target 控制（status, list, new, close, activate；支持 open_preview 按需拉起独立内置预览窗口）。
     */
    suspend fun tabControl(action: String, url: String? = null): String
}

/**
 * 跨平台构建内置浏览器控制桥接实例。
 */
expect fun createEmbeddedBrowserControlBridge(): EmbeddedBrowserControlBridge
