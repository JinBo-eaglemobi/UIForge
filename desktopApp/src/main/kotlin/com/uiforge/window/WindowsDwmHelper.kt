package com.uiforge.window

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import java.awt.Window

/**
 * Windows 11 原生 DWM 窗口圆角与边框适配工具。
 * 通过 `dwmapi.dll` 设置 `DWMWA_WINDOW_CORNER_PREFERENCE`，在零透明通道副作用的前提下
 * 为无边框窗口启用系统级抗锯齿圆角与原生阴影，完美兼容 JCEF 内嵌浏览器。
 * 非 Windows 平台或低版本 Windows（如 Win10）会自动安全跳过，降级为默认直角窗口。
 */
object WindowsDwmHelper {
    private const val DWMWA_WINDOW_CORNER_PREFERENCE = 33
    private const val DWMWCP_DONOTROUND = 1
    private const val DWMWCP_ROUND = 2

    private val isWindows: Boolean by lazy {
        System.getProperty("os.name").orEmpty().lowercase().contains("windows")
    }

    private interface Dwmapi : Library {
        fun DwmSetWindowAttribute(
            hwnd: Pointer,
            dwAttribute: Int,
            pvAttribute: IntByReference,
            cbAttribute: Int
        ): Int
    }

    private val dwmapi: Dwmapi? by lazy {
        if (!isWindows) return@lazy null
        try {
            Native.load("dwmapi", Dwmapi::class.java)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * 为指定 AWT/Compose 窗口应用 Windows 11 原生圆角偏好。
     * @param window 目标窗口（必须已创建原生对等体 HWND）
     * @param rounded `true` 为浮动圆角，`false` 为最大化直角
     */
    fun applyWindowCorners(window: Window, rounded: Boolean) {
        val lib = dwmapi ?: return
        try {
            if (!window.isDisplayable) return
            val hwnd = Native.getWindowPointer(window) ?: return
            val preference = IntByReference(if (rounded) DWMWCP_ROUND else DWMWCP_DONOTROUND)
            lib.DwmSetWindowAttribute(
                hwnd = hwnd,
                dwAttribute = DWMWA_WINDOW_CORNER_PREFERENCE,
                pvAttribute = preference,
                cbAttribute = Int.SIZE_BYTES
            )
        } catch (_: Throwable) {
            // Win10 或受限环境下忽略不支持的属性
        }
    }
}
