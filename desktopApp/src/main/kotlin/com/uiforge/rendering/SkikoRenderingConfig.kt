package com.uiforge.rendering

import kotlin.math.abs

data class SkikoRenderingConfig(
    // 分组1（引擎与 GPU）
    val renderApi: SkikoRenderApiOption = SkikoRenderApiOption.AUTO,
    val gpuPriority: SkikoGpuPriorityOption = SkikoGpuPriorityOption.AUTO,
    val gpuResourceCacheLimit: String = "",
    val renderingAngleEnabled: Boolean = false,
    val macosOpenglEnabled: Boolean = false,

    // 分组2（VSync 与缓冲）
    val vsyncEnabled: Boolean = true,
    val vsyncFramelimitFallbackEnabled: Boolean = true,
    val buffering: SkikoBufferingOption = SkikoBufferingOption.DEFAULT,
    val windowsWaitForFrameVsync: Boolean = false,
    val macosWaitForPreviousFrameVsync: Boolean = true,
    val linuxWaitForFrameVsync: Boolean = false,

    // 分组3（FPS 监控）
    val fpsEnabled: Boolean = false,
    val fpsPeriodSeconds: Double = 2.0,
    val fpsLongFramesShow: Boolean = false,
    val fpsLongFramesMillis: String = "",

    // 分组4（窗口与内存 GC）
    val gcAuto: Boolean = true,
    val renderingNoEraseBackground: Boolean = true,
    val renderingLafGlobal: Boolean = false,
    val renderingUseScreenMenuBar: Boolean = true,
    val linuxAutoDpi: Boolean = false,
    val resourcePropertiesEnabled: Boolean = false,

    // 分组5（底层路径与诊断）
    val hardwareInfoEnabled: Boolean = false,
    val winExceptionLoggerEnabled: Boolean = false,
    val collectStat: Boolean = false,
    val libraryPath: String = "",
    val dataPath: String = "",
    val dataCleanupDays: Int = 31
) {
    fun modifiedPropertyKeys(): Set<String> {
        val keys = mutableSetOf<String>()
        val default = DEFAULT

        // 分组1
        if (renderApi != default.renderApi) keys.add(KEY_RENDER_API)
        if (gpuPriority != default.gpuPriority) keys.add(KEY_GPU_PRIORITY)
        if (gpuResourceCacheLimit.trim() != default.gpuResourceCacheLimit) keys.add(KEY_GPU_RESOURCE_CACHE_LIMIT)
        if (renderingAngleEnabled != default.renderingAngleEnabled) keys.add(KEY_RENDERING_ANGLE_ENABLED)
        if (macosOpenglEnabled != default.macosOpenglEnabled) keys.add(KEY_MACOS_OPENGL_ENABLED)

        // 分组2
        if (vsyncEnabled != default.vsyncEnabled) keys.add(KEY_VSYNC_ENABLED)
        if (vsyncFramelimitFallbackEnabled != default.vsyncFramelimitFallbackEnabled) keys.add(KEY_VSYNC_FRAMELIMIT_FALLBACK_ENABLED)
        if (buffering != default.buffering) keys.add(KEY_BUFFERING)
        if (windowsWaitForFrameVsync != default.windowsWaitForFrameVsync) keys.add(KEY_WINDOWS_WAIT_FOR_FRAME_VSYNC)
        if (macosWaitForPreviousFrameVsync != default.macosWaitForPreviousFrameVsync) keys.add(KEY_MACOS_WAIT_FOR_PREVIOUS_FRAME_VSYNC)
        if (linuxWaitForFrameVsync != default.linuxWaitForFrameVsync) keys.add(KEY_LINUX_WAIT_FOR_FRAME_VSYNC)

        // 分组3
        if (fpsEnabled != default.fpsEnabled) keys.add(KEY_FPS_ENABLED)
        if (abs(fpsPeriodSeconds - default.fpsPeriodSeconds) > 0.0001) keys.add(KEY_FPS_PERIOD_SECONDS)
        if (fpsLongFramesShow != default.fpsLongFramesShow) keys.add(KEY_FPS_LONG_FRAMES_SHOW)
        if (fpsLongFramesMillis.trim() != default.fpsLongFramesMillis) keys.add(KEY_FPS_LONG_FRAMES_MILLIS)

        // 分组4
        if (gcAuto != default.gcAuto) keys.add(KEY_GC_AUTO)
        if (renderingNoEraseBackground != default.renderingNoEraseBackground) keys.add(KEY_RENDERING_NO_ERASE_BACKGROUND)
        if (renderingLafGlobal != default.renderingLafGlobal) keys.add(KEY_RENDERING_LAF_GLOBAL)
        if (renderingUseScreenMenuBar != default.renderingUseScreenMenuBar) keys.add(KEY_RENDERING_USE_SCREEN_MENU_BAR)
        if (linuxAutoDpi != default.linuxAutoDpi) keys.add(KEY_LINUX_AUTO_DPI)
        if (resourcePropertiesEnabled != default.resourcePropertiesEnabled) keys.add(KEY_RESOURCE_PROPERTIES_ENABLED)

        // 分组5
        if (hardwareInfoEnabled != default.hardwareInfoEnabled) keys.add(KEY_HARDWARE_INFO_ENABLED)
        if (winExceptionLoggerEnabled != default.winExceptionLoggerEnabled) keys.add(KEY_WIN_EXCEPTION_LOGGER_ENABLED)
        if (collectStat != default.collectStat) keys.add(KEY_COLLECT_STAT)
        if (libraryPath.trim() != default.libraryPath) keys.add(KEY_LIBRARY_PATH)
        if (dataPath.trim() != default.dataPath) keys.add(KEY_DATA_PATH)
        if (dataCleanupDays != default.dataCleanupDays) keys.add(KEY_DATA_CLEANUP_DAYS)

        return keys
    }

    fun modifiedCount(): Int = modifiedPropertyKeys().size

    companion object {
        val DEFAULT = SkikoRenderingConfig()

        // 27 个属性 Key 常量
        const val KEY_RENDER_API = "skiko.renderApi"
        const val KEY_GPU_PRIORITY = "skiko.gpu.priority"
        const val KEY_GPU_RESOURCE_CACHE_LIMIT = "skiko.gpu.resourceCacheLimit"
        const val KEY_RENDERING_ANGLE_ENABLED = "skiko.rendering.angle.enabled"
        const val KEY_MACOS_OPENGL_ENABLED = "skiko.macos.opengl.enabled"

        const val KEY_VSYNC_ENABLED = "skiko.vsync.enabled"
        const val KEY_VSYNC_FRAMELIMIT_FALLBACK_ENABLED = "skiko.vsync.framelimit.fallback.enabled"
        const val KEY_BUFFERING = "skiko.buffering"
        const val KEY_WINDOWS_WAIT_FOR_FRAME_VSYNC = "skiko.rendering.windows.waitForFrameVsyncOnRedrawImmediately"
        const val KEY_MACOS_WAIT_FOR_PREVIOUS_FRAME_VSYNC = "skiko.rendering.macos.waitForPreviousFrameVsyncOnRedrawImmediately"
        const val KEY_LINUX_WAIT_FOR_FRAME_VSYNC = "skiko.rendering.linux.waitForFrameVsyncOnRedrawImmediately"

        const val KEY_FPS_ENABLED = "skiko.fps.enabled"
        const val KEY_FPS_PERIOD_SECONDS = "skiko.fps.periodSeconds"
        const val KEY_FPS_LONG_FRAMES_SHOW = "skiko.fps.longFrames.show"
        const val KEY_FPS_LONG_FRAMES_MILLIS = "skiko.fps.longFrames.millis"

        const val KEY_GC_AUTO = "skiko.gc.auto"
        const val KEY_RENDERING_NO_ERASE_BACKGROUND = "skiko.rendering.noerasebackground"
        const val KEY_RENDERING_LAF_GLOBAL = "skiko.rendering.laf.global"
        const val KEY_RENDERING_USE_SCREEN_MENU_BAR = "skiko.rendering.useScreenMenuBar"
        const val KEY_LINUX_AUTO_DPI = "skiko.linux.autodpi"
        const val KEY_RESOURCE_PROPERTIES_ENABLED = "skiko.resource.properties.enabled"

        const val KEY_HARDWARE_INFO_ENABLED = "skiko.hardwareInfo.enabled"
        const val KEY_WIN_EXCEPTION_LOGGER_ENABLED = "skiko.win.exception.logger.enabled"
        const val KEY_COLLECT_STAT = "skiko.collect.stat"
        const val KEY_LIBRARY_PATH = "skiko.library.path"
        const val KEY_DATA_PATH = "skiko.data.path"
        const val KEY_DATA_CLEANUP_DAYS = "skiko.data.cleanup.days"

        private val RESOURCE_CACHE_REGEX = Regex("""^(\d+)([KMGkmg]?)$""")

        fun isValidResourceCacheLimit(raw: String): Boolean {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return true
            val match = RESOURCE_CACHE_REGEX.matchEntire(trimmed) ?: return false
            val numStr = match.groupValues[1]
            val num = numStr.toLongOrNull() ?: return false
            return num > 0
        }

        fun isValidPositiveDouble(raw: String): Boolean {
            val trimmed = raw.trim()
            val num = trimmed.toDoubleOrNull() ?: return false
            return num > 0.0 && !num.isNaN() && !num.isInfinite()
        }

        fun isValidOptionalPositiveDouble(raw: String): Boolean {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return true
            return isValidPositiveDouble(trimmed)
        }

        fun isValidNonNegativeInt(raw: String): Boolean {
            val trimmed = raw.trim()
            val num = trimmed.toIntOrNull() ?: return false
            return num >= 0
        }
    }
}
