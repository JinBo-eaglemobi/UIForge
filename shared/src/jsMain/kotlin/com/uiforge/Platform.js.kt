package com.uiforge

import com.uiforge.utils.AppLogger

class JsPlatform : Platform {
    override val name: String = "Web with Kotlin/JS"
    override fun openInBrowser(url: String): Boolean {
        return kotlinx.browser.window.open(url) != null
    }

    override fun openInFileExplorer(path: String) {
        // Not supported in browser
        AppLogger.w("JsPlatform", "JS 平台不支持打开文件管理器: $path")
    }

    override fun openCredentialStore() {
        // 浏览器环境无系统凭据库概念，空实现
        AppLogger.w("JsPlatform", "JS 平台不支持打开凭据存储")
    }

    override fun applyUpdateAndRestart(tempFilePath: String) {
        // JS 平台不支持本地静默更新
        AppLogger.w("JsPlatform", "JS 平台不支持应用内自更新重启: $tempFilePath")
    }
}

actual fun getPlatform(): Platform = JsPlatform()

