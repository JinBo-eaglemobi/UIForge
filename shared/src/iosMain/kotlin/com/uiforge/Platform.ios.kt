package com.uiforge

import androidx.compose.ui.input.pointer.PointerIcon
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIDevice

import platform.UIKit.UIApplication
import platform.Foundation.NSURL
import com.uiforge.utils.AppLogger

class IOSPlatform: Platform {
    override val name: String = UIDevice.currentDevice.systemName() + " " + UIDevice.currentDevice.systemVersion
    
    override fun openInBrowser(url: String): Boolean {
        val nsUrl = NSURL.URLWithString(url)
        return if (nsUrl != null) {
            UIApplication.sharedApplication.openURL(nsUrl)
            true
        } else {
            false
        }
    }

    override fun openInFileExplorer(path: String) {
        // Limited on iOS
        AppLogger.w("IOSPlatform", "iOS 平台不支持打开文件管理器: $path")
    }

    override fun openCredentialStore() {
        // iOS 平台暂无对应的凭据库管理入口，空实现
        AppLogger.w("IOSPlatform", "iOS 平台不支持打开凭据存储")
    }

    override fun applyUpdateAndRestart(tempFilePath: String) {
        // iOS 平台不支持静默自更新，通常由 App Store 处理
        AppLogger.w("IOSPlatform", "iOS 平台不支持应用内自更新重启: $tempFilePath")
    }
}

actual fun getPlatform(): Platform = IOSPlatform()

actual fun getCurrentTimeMillis(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()

actual val ResizeHorizontalIcon: PointerIcon = PointerIcon.Default
actual val ResizeVerticalIcon: PointerIcon = PointerIcon.Default

actual fun getProcessorCount(): Int = platform.Foundation.NSProcessInfo.processInfo.processorCount.toInt()

actual val userHomePath: String = platform.Foundation.NSHomeDirectory()

actual val runDir: String
    get() = userHomePath

actual val appDir: String
    get() = platform.Foundation.NSBundle.mainBundle.bundlePath

actual fun captureActiveScreenShot(): ByteArray? = null

actual fun exitApplicationProcess(exitCode: Int) {}

actual fun installAwtEventDispatchProtection() {}

actual fun resolveToastCallerLocation(): String = "未知位置"