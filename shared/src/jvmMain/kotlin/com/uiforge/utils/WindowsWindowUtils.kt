package com.uiforge.utils

import java.awt.GraphicsEnvironment
import java.awt.Window
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * Windows 平台专用原生窗口辅助工具。
 *
 * 为避免向 `:shared` 额外引入编译期 JNA 依赖，本类通过纯 JDK 反射按需桥接
 * 运行时已由 FileKit 提供的 `com.sun.jna.*` 类库；所有调用均受平台判断与
 * [runCatching] 兜底保护，任何环境异常均静默安全降级。
 */
object WindowsWindowUtils {

    private const val GWL_STYLE = -16
    private const val GWL_EXSTYLE = -20
    private const val WS_MAXIMIZEBOX = 0x00010000
    private const val WS_THICKFRAME = 0x00040000
    private const val WS_EX_TRANSPARENT = 0x00000020
    private const val WS_EX_TOOLWINDOW = 0x00000080
    private const val WS_EX_LAYERED = 0x00080000
    private const val WS_EX_NOACTIVATE = 0x08000000

    private const val SW_RESTORE = 9
    private const val SWP_NOSIZE = 0x0001
    private const val SWP_NOMOVE = 0x0002
    private const val SWP_NOZORDER = 0x0004
    private const val SWP_NOACTIVATE = 0x0010
    private const val SWP_FRAMECHANGED = 0x0020

    val isWindows: Boolean by lazy {
        System.getProperty("os.name")?.lowercase()?.contains("win") == true
    }

    private class JnaWin32Bridge(
        val nativeGetComponentPointer: Method,
        val pointerNativeValue: Method,
        val hwndCtor: java.lang.reflect.Constructor<*>,
        val hwndGetPointer: Method,
        val rectCtor: java.lang.reflect.Constructor<*>,
        val rectLeft: Field,
        val rectTop: Field,
        val rectRight: Field,
        val rectBottom: Field,
        val intByRefCtor: java.lang.reflect.Constructor<*>,
        val intByRefGetValue: Method,
        val wndEnumProcClass: Class<*>,
        val user32Instance: Any,
        val getWindowLong: Method,
        val setWindowLong: Method,
        val setWindowPos: Method,
        val enumWindows: Method,
        val isWindowVisible: Method,
        val getWindowThreadProcessId: Method,
        val getClassName: Method,
        val isZoomed: Method,
        val getWindowRect: Method,
        val showWindow: Method
    )

    private val bridge: JnaWin32Bridge? by lazy {
        if (!isWindows) return@lazy null
        runCatching {
            val cl = WindowsWindowUtils::class.java.classLoader
            val nativeCls = Class.forName("com.sun.jna.Native", true, cl)
            val pointerCls = Class.forName("com.sun.jna.Pointer", true, cl)
            val hwndCls = Class.forName("com.sun.jna.platform.win32.WinDef\$HWND", true, cl)
            val rectCls = Class.forName("com.sun.jna.platform.win32.WinDef\$RECT", true, cl)
            val intByRefCls = Class.forName("com.sun.jna.ptr.IntByReference", true, cl)
            val wndEnumProcCls = Class.forName("com.sun.jna.platform.win32.WinUser\$WNDENUMPROC", true, cl)
            val user32Cls = Class.forName("com.sun.jna.platform.win32.User32", true, cl)
            val user32Instance = user32Cls.getField("INSTANCE").get(null)

            JnaWin32Bridge(
                nativeGetComponentPointer = nativeCls.getMethod("getComponentPointer", java.awt.Component::class.java),
                pointerNativeValue = pointerCls.getMethod("nativeValue", pointerCls),
                hwndCtor = hwndCls.getConstructor(pointerCls),
                hwndGetPointer = hwndCls.getMethod("getPointer"),
                rectCtor = rectCls.getConstructor(),
                rectLeft = rectCls.getField("left"),
                rectTop = rectCls.getField("top"),
                rectRight = rectCls.getField("right"),
                rectBottom = rectCls.getField("bottom"),
                intByRefCtor = intByRefCls.getConstructor(),
                intByRefGetValue = intByRefCls.getMethod("getValue"),
                wndEnumProcClass = wndEnumProcCls,
                user32Instance = user32Instance,
                getWindowLong = user32Cls.getMethod("GetWindowLong", hwndCls, Int::class.javaPrimitiveType),
                setWindowLong = user32Cls.getMethod("SetWindowLong", hwndCls, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType),
                setWindowPos = user32Cls.getMethod(
                    "SetWindowPos",
                    hwndCls,
                    hwndCls,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType
                ),
                enumWindows = user32Cls.getMethod("EnumWindows", wndEnumProcCls, pointerCls),
                isWindowVisible = user32Cls.getMethod("IsWindowVisible", hwndCls),
                getWindowThreadProcessId = user32Cls.getMethod("GetWindowThreadProcessId", hwndCls, intByRefCls),
                getClassName = user32Cls.getMethod("GetClassName", hwndCls, CharArray::class.java, Int::class.javaPrimitiveType),
                isZoomed = user32Cls.getMethod("IsZoomed", hwndCls),
                getWindowRect = user32Cls.getMethod("GetWindowRect", hwndCls, rectCls),
                showWindow = user32Cls.getMethod("ShowWindow", hwndCls, Int::class.javaPrimitiveType)
            )
        }.getOrNull()
    }

    /**
     * 为指定的 AWT [Window] 注入无激活悬浮样式（禁止强制注入 WS_EX_LAYERED，避免破坏 Skiko 透明渲染）。
     */
    fun applyClickThroughOverlayStyle(window: Window) {
        val b = bridge ?: return
        runCatching {
            val componentPointer = b.nativeGetComponentPointer.invoke(null, window) ?: return
            val hwnd = b.hwndCtor.newInstance(componentPointer)
            val curExStyle = b.getWindowLong.invoke(b.user32Instance, hwnd, GWL_EXSTYLE) as Int
            val newExStyle = curExStyle or
                WS_EX_LAYERED or
                WS_EX_TRANSPARENT or
                WS_EX_NOACTIVATE or
                WS_EX_TOOLWINDOW

            b.setWindowLong.invoke(b.user32Instance, hwnd, GWL_EXSTYLE, newExStyle)
            b.setWindowPos.invoke(
                b.user32Instance,
                hwnd,
                null,
                0,
                0,
                0,
                0,
                SWP_NOMOVE or SWP_NOSIZE or SWP_NOZORDER or SWP_NOACTIVATE or SWP_FRAMECHANGED
            )
        }
    }

    /**
     * 检测并规格化当前进程弹出的原生 Windows 文件/目录对话框（窗口类名为 "#32770"）。
     * 若其处于最大化 (IsZoomed) 或面积覆盖屏幕工作区 >= 90%，则还原并调整为推荐居中尺寸（65% × 70%）。
     */
    fun normalizeTopLevelFileDialogsForCurrentPid(processedHwnds: MutableSet<Long>) {
        val b = bridge ?: return
        runCatching {
            val currentPid = ProcessHandle.current().pid().toInt()
            val workBounds = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
            val workW = workBounds.width
            val workH = workBounds.height
            val classNameBuffer = CharArray(256)

            val enumCallback = Proxy.newProxyInstance(
                b.wndEnumProcClass.classLoader,
                arrayOf(b.wndEnumProcClass)
            ) { _, method, args ->
                if (method.name == "callback" && args != null && args.isNotEmpty()) {
                    val hwnd = args[0]
                    val isVisible = b.isWindowVisible.invoke(b.user32Instance, hwnd) as Boolean
                    if (!isVisible) return@newProxyInstance true

                    val pidRef = b.intByRefCtor.newInstance()
                    b.getWindowThreadProcessId.invoke(b.user32Instance, hwnd, pidRef)
                    val windowPid = b.intByRefGetValue.invoke(pidRef) as Int
                    if (windowPid != currentPid) return@newProxyInstance true

                    val classLen = b.getClassName.invoke(b.user32Instance, hwnd, classNameBuffer, classNameBuffer.size) as Int
                    val className = if (classLen > 0) String(classNameBuffer, 0, classLen) else ""
                    if (className != "#32770") return@newProxyInstance true

                    val hwndPtr = b.hwndGetPointer.invoke(hwnd)
                    val hwndVal = b.pointerNativeValue.invoke(null, hwndPtr) as Long
                    if (processedHwnds.contains(hwndVal)) return@newProxyInstance true

                    val isMaximized = b.isZoomed.invoke(b.user32Instance, hwnd) as Boolean
                    val rect = b.rectCtor.newInstance()
                    val hasRect = b.getWindowRect.invoke(b.user32Instance, hwnd, rect) as Boolean
                    val rectW = if (hasRect) ((b.rectRight.getInt(rect)) - (b.rectLeft.getInt(rect))) else 0
                    val rectH = if (hasRect) ((b.rectBottom.getInt(rect)) - (b.rectTop.getInt(rect))) else 0

                    val isCoveringAlmostAll = hasRect &&
                        (rectW >= 0.9 * workW) &&
                        (rectH >= 0.9 * workH)

                    processedHwnds.add(hwndVal)

                    val curStyle = b.getWindowLong.invoke(b.user32Instance, hwnd, GWL_STYLE) as Int
                    if ((curStyle and WS_THICKFRAME) == 0 || (curStyle and WS_MAXIMIZEBOX) == 0) {
                        val newStyle = curStyle or WS_THICKFRAME or WS_MAXIMIZEBOX
                        b.setWindowLong.invoke(b.user32Instance, hwnd, GWL_STYLE, newStyle)
                        b.setWindowPos.invoke(
                            b.user32Instance,
                            hwnd,
                            null,
                            0,
                            0,
                            0,
                            0,
                            SWP_NOMOVE or SWP_NOSIZE or SWP_NOZORDER or SWP_NOACTIVATE or SWP_FRAMECHANGED
                        )
                    }

                    if (isMaximized || isCoveringAlmostAll) {
                        b.showWindow.invoke(b.user32Instance, hwnd, SW_RESTORE)
                        val targetW = (workW * 0.65).toInt().coerceAtLeast(720)
                        val targetH = (workH * 0.70).toInt().coerceAtLeast(500)
                        val x = workBounds.x + (workW - targetW) / 2
                        val y = workBounds.y + (workH - targetH) / 2
                        b.setWindowPos.invoke(
                            b.user32Instance,
                            hwnd,
                            null,
                            x,
                            y,
                            targetW,
                            targetH,
                            SWP_NOZORDER or SWP_NOACTIVATE or SWP_FRAMECHANGED
                        )
                    }
                    true
                } else {
                    true
                }
            }

            b.enumWindows.invoke(b.user32Instance, enumCallback, null)
        }
    }
}
