package com.uiforge.model.app

/**
 * Web 预览服务网络与自动启动配置模型
 *
 * @property allowLan 是否允许局域网设备跨机访问（默认开启）
 * @property httpPort 指定的 HTTP 监听端口（0 为动态随机分配，默认 0）
 * @property httpsPort 指定的 HTTPS 监听端口（0 为动态随机分配，默认 0）
 * @property autoStart 应用启动时是否自动拉起预览服务（默认关闭）
 */
data class PreviewServerConfig(
    val allowLan: Boolean = true,
    val httpPort: Int = 0,
    val httpsPort: Int = 0,
    val autoStart: Boolean = false
)
