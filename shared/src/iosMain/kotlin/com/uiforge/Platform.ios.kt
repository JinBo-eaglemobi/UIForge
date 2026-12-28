package com.uiforge

import androidx.compose.ui.input.pointer.PointerIcon
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIDevice

import platform.UIKit.UIApplication
import platform.Foundation.NSURL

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
        println("Open path not fully supported on iOS: $path")
    }

    override fun openCredentialStore() {
        // iOS 平台暂无对应的凭据库管理入口，空实现
        println("Open credential store not supported on iOS")
    }

    override fun applyUpdateAndRestart(tempFilePath: String) {
        // iOS 平台不支持静默自更新，通常由 App Store 处理
        println("Update not supported on iOS platform: $tempFilePath")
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