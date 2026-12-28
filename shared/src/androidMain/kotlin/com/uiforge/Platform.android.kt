package com.uiforge

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.ui.input.pointer.PointerIcon
import com.uiforge.utils.AppLogger
import java.io.File

@SuppressLint("StaticFieldLeak")
lateinit var androidContext: Context
    private set

/**
 * 供 Android App 入口初始化全局上下文。
 * 使用 applicationContext 避免内存泄漏。
 */
fun initAndroidContext(context: Context) {
    androidContext = context.applicationContext
}

class AndroidPlatform : Platform {
    override val name: String = "Android ${android.os.Build.VERSION.SDK_INT}"

    /**
     * 在浏览器中打开指定链接（Android 端待适配 Intent 唤起系统浏览器）
     */
    override fun openInBrowser(url: String): Boolean {
        AppLogger.d("AndroidPlatform", "Attempting to open URL: $url")
        return false
    }

    override fun openInFileExplorer(path: String) {
        AppLogger.d("AndroidPlatform", "Attempting to open path: $path")
    }

    override fun openCredentialStore() {
        // Android 平台无系统凭据库概念，空实现
    }

    override fun applyUpdateAndRestart(tempFilePath: String) {
        val file = File(tempFilePath)
        if (file.exists()) {
            AppLogger.d("AndroidPlatform", "Apply update from: $tempFilePath")
        }
    }
}

actual fun getPlatform(): Platform = AndroidPlatform()

actual val ResizeHorizontalIcon: PointerIcon = PointerIcon.Default
actual val ResizeVerticalIcon: PointerIcon = PointerIcon.Default

actual fun getProcessorCount(): Int = Runtime.getRuntime().availableProcessors()

actual val userHomePath: String
    get() = androidContext.filesDir.absolutePath

actual val runDir: String
    get() = userHomePath

actual val appDir: String
    get() = androidContext.applicationInfo.dataDir.replace("\\", "/").trimEnd('/')

actual fun captureActiveScreenShot(): ByteArray? = null

actual fun exitApplicationProcess(exitCode: Int) {
    kotlin.system.exitProcess(exitCode)
}

actual fun installAwtEventDispatchProtection() {}

actual fun resolveToastCallerLocation(): String {
    return try {
        val stackTrace = Throwable().stackTrace
        val caller = stackTrace.firstOrNull { element ->
            val cls = element.className
            !cls.startsWith("com.uiforge.Platform") &&
                !cls.startsWith("com.uiforge.utils.Toast") &&
                !cls.startsWith("com.uiforge.manager.NotificationManager") &&
                !cls.startsWith("java.lang.Thread") &&
                !cls.startsWith("java.lang.Throwable") &&
                !cls.startsWith("dalvik.") &&
                !cls.startsWith("kotlin.") &&
                !cls.startsWith("kotlinx.")
        } ?: return "未知位置"

        val simpleClass = caller.className
            .substringAfterLast('.')
            .substringBefore('$')
            .ifBlank { caller.className.substringAfterLast('.') }
        val cleanMethod = caller.methodName.substringBefore('$')
        val line = caller.lineNumber
        val fileName = caller.fileName

        val isGenericLambda = cleanMethod.isBlank() ||
            cleanMethod == "invoke" ||
            cleanMethod == "invokeSuspend" ||
            cleanMethod == "doResume" ||
            cleanMethod == "<init>" ||
            cleanMethod == "<clinit>" ||
            cleanMethod.startsWith("lambda")

        when {
            !isGenericLambda && line > 0 -> "$simpleClass.$cleanMethod:$line"
            !isGenericLambda -> "$simpleClass.$cleanMethod"
            !fileName.isNullOrBlank() && line > 0 -> "$fileName:$line"
            line > 0 -> "$simpleClass:$line"
            !fileName.isNullOrBlank() -> fileName
            else -> simpleClass.ifBlank { "未知位置" }
        }
    } catch (_: Throwable) {
        "未知位置"
    }
}