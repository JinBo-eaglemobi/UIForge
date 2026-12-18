package com.uiforge.rendering

object SkikoVmOptionsCodec {

    val ALL_SKIKO_KEYS: Set<String> = setOf(
        SkikoRenderingConfig.KEY_RENDER_API,
        SkikoRenderingConfig.KEY_GPU_PRIORITY,
        SkikoRenderingConfig.KEY_GPU_RESOURCE_CACHE_LIMIT,
        SkikoRenderingConfig.KEY_RENDERING_ANGLE_ENABLED,
        SkikoRenderingConfig.KEY_MACOS_OPENGL_ENABLED,
        SkikoRenderingConfig.KEY_VSYNC_ENABLED,
        SkikoRenderingConfig.KEY_VSYNC_FRAMELIMIT_FALLBACK_ENABLED,
        SkikoRenderingConfig.KEY_BUFFERING,
        SkikoRenderingConfig.KEY_WINDOWS_WAIT_FOR_FRAME_VSYNC,
        SkikoRenderingConfig.KEY_MACOS_WAIT_FOR_PREVIOUS_FRAME_VSYNC,
        SkikoRenderingConfig.KEY_LINUX_WAIT_FOR_FRAME_VSYNC,
        SkikoRenderingConfig.KEY_FPS_ENABLED,
        SkikoRenderingConfig.KEY_FPS_PERIOD_SECONDS,
        SkikoRenderingConfig.KEY_FPS_LONG_FRAMES_SHOW,
        SkikoRenderingConfig.KEY_FPS_LONG_FRAMES_MILLIS,
        SkikoRenderingConfig.KEY_GC_AUTO,
        SkikoRenderingConfig.KEY_RENDERING_NO_ERASE_BACKGROUND,
        SkikoRenderingConfig.KEY_RENDERING_LAF_GLOBAL,
        SkikoRenderingConfig.KEY_RENDERING_USE_SCREEN_MENU_BAR,
        SkikoRenderingConfig.KEY_LINUX_AUTO_DPI,
        SkikoRenderingConfig.KEY_RESOURCE_PROPERTIES_ENABLED,
        SkikoRenderingConfig.KEY_HARDWARE_INFO_ENABLED,
        SkikoRenderingConfig.KEY_WIN_EXCEPTION_LOGGER_ENABLED,
        SkikoRenderingConfig.KEY_COLLECT_STAT,
        SkikoRenderingConfig.KEY_LIBRARY_PATH,
        SkikoRenderingConfig.KEY_DATA_PATH,
        SkikoRenderingConfig.KEY_DATA_CLEANUP_DAYS
    )

    val LEGACY_GPU_PRIORITY_KEYS: Set<String> = setOf(
        "skiko.metal.gpu.priority",
        "skiko.directx.gpu.priority"
    )

    private fun unquote(raw: String): String {
        var str = raw.trim()
        if (str.length >= 2 && str.startsWith("\"") && str.endsWith("\"")) {
            str = str.substring(1, str.length - 1).trim()
        }
        return str
    }

    private fun parseKeyValuePair(rawLine: String): Pair<String, String>? {
        var line = unquote(rawLine.trim())
        if (!line.startsWith("-D")) return null
        val content = line.removePrefix("-D")
        val equalIndex = content.indexOf('=')
        if (equalIndex <= 0) return null
        val key = content.substring(0, equalIndex).trim()
        val valueRaw = content.substring(equalIndex + 1).trim()
        val value = unquote(valueRaw)
        return key to value
    }

    fun parse(lines: List<String>): SkikoRenderingConfig {
        val props = mutableMapOf<String, String>()
        for (line in lines) {
            val pair = parseKeyValuePair(line) ?: continue
            props[pair.first] = pair.second
        }

        val default = SkikoRenderingConfig.DEFAULT

        // 分组1
        val renderApi = props[SkikoRenderingConfig.KEY_RENDER_API]?.let {
            SkikoRenderApiOption.fromPropertyValue(it)
        } ?: default.renderApi

        val rawGpuPriority = props[SkikoRenderingConfig.KEY_GPU_PRIORITY]
            ?: props["skiko.directx.gpu.priority"]
            ?: props["skiko.metal.gpu.priority"]

        val gpuPriority = rawGpuPriority?.let {
            SkikoGpuPriorityOption.fromPropertyValue(it)
        } ?: default.gpuPriority

        val rawGpuResourceCacheLimit = props[SkikoRenderingConfig.KEY_GPU_RESOURCE_CACHE_LIMIT]?.trim() ?: ""
        val gpuResourceCacheLimit = if (SkikoRenderingConfig.isValidResourceCacheLimit(rawGpuResourceCacheLimit)) {
            rawGpuResourceCacheLimit
        } else {
            default.gpuResourceCacheLimit
        }

        val renderingAngleEnabled = props[SkikoRenderingConfig.KEY_RENDERING_ANGLE_ENABLED]?.toBooleanStrictOrNull()
            ?: default.renderingAngleEnabled

        val macosOpenglEnabled = props[SkikoRenderingConfig.KEY_MACOS_OPENGL_ENABLED]?.toBooleanStrictOrNull()
            ?: default.macosOpenglEnabled

        // 分组2
        val vsyncEnabled = props[SkikoRenderingConfig.KEY_VSYNC_ENABLED]?.toBooleanStrictOrNull()
            ?: default.vsyncEnabled

        val vsyncFramelimitFallbackEnabled = props[SkikoRenderingConfig.KEY_VSYNC_FRAMELIMIT_FALLBACK_ENABLED]?.toBooleanStrictOrNull()
            ?: default.vsyncFramelimitFallbackEnabled

        val buffering = props[SkikoRenderingConfig.KEY_BUFFERING]?.let {
            SkikoBufferingOption.fromPropertyValue(it)
        } ?: default.buffering

        val windowsWaitForFrameVsync = props[SkikoRenderingConfig.KEY_WINDOWS_WAIT_FOR_FRAME_VSYNC]?.toBooleanStrictOrNull()
            ?: default.windowsWaitForFrameVsync

        val macosWaitForPreviousFrameVsync = props[SkikoRenderingConfig.KEY_MACOS_WAIT_FOR_PREVIOUS_FRAME_VSYNC]?.toBooleanStrictOrNull()
            ?: default.macosWaitForPreviousFrameVsync

        val linuxWaitForFrameVsync = props[SkikoRenderingConfig.KEY_LINUX_WAIT_FOR_FRAME_VSYNC]?.toBooleanStrictOrNull()
            ?: default.linuxWaitForFrameVsync

        // 分组3
        val fpsEnabled = props[SkikoRenderingConfig.KEY_FPS_ENABLED]?.toBooleanStrictOrNull()
            ?: default.fpsEnabled

        val rawFpsPeriodSeconds = props[SkikoRenderingConfig.KEY_FPS_PERIOD_SECONDS]
        val fpsPeriodSeconds = if (rawFpsPeriodSeconds != null && SkikoRenderingConfig.isValidPositiveDouble(rawFpsPeriodSeconds)) {
            rawFpsPeriodSeconds.trim().toDouble()
        } else {
            default.fpsPeriodSeconds
        }

        val fpsLongFramesShow = props[SkikoRenderingConfig.KEY_FPS_LONG_FRAMES_SHOW]?.toBooleanStrictOrNull()
            ?: default.fpsLongFramesShow

        val rawFpsLongFramesMillis = props[SkikoRenderingConfig.KEY_FPS_LONG_FRAMES_MILLIS]?.trim() ?: ""
        val fpsLongFramesMillis = if (SkikoRenderingConfig.isValidOptionalPositiveDouble(rawFpsLongFramesMillis)) {
            rawFpsLongFramesMillis
        } else {
            default.fpsLongFramesMillis
        }

        // 分组4
        val gcAuto = props[SkikoRenderingConfig.KEY_GC_AUTO]?.toBooleanStrictOrNull()
            ?: default.gcAuto

        val renderingNoEraseBackground = props[SkikoRenderingConfig.KEY_RENDERING_NO_ERASE_BACKGROUND]?.toBooleanStrictOrNull()
            ?: default.renderingNoEraseBackground

        val renderingLafGlobal = props[SkikoRenderingConfig.KEY_RENDERING_LAF_GLOBAL]?.toBooleanStrictOrNull()
            ?: default.renderingLafGlobal

        val renderingUseScreenMenuBar = props[SkikoRenderingConfig.KEY_RENDERING_USE_SCREEN_MENU_BAR]?.toBooleanStrictOrNull()
            ?: default.renderingUseScreenMenuBar

        val linuxAutoDpi = props[SkikoRenderingConfig.KEY_LINUX_AUTO_DPI]?.toBooleanStrictOrNull()
            ?: default.linuxAutoDpi

        val resourcePropertiesEnabled = props[SkikoRenderingConfig.KEY_RESOURCE_PROPERTIES_ENABLED]?.toBooleanStrictOrNull()
            ?: default.resourcePropertiesEnabled

        // 分组5
        val hardwareInfoEnabled = props[SkikoRenderingConfig.KEY_HARDWARE_INFO_ENABLED]?.toBooleanStrictOrNull()
            ?: default.hardwareInfoEnabled

        val winExceptionLoggerEnabled = props[SkikoRenderingConfig.KEY_WIN_EXCEPTION_LOGGER_ENABLED]?.toBooleanStrictOrNull()
            ?: default.winExceptionLoggerEnabled

        val collectStat = props[SkikoRenderingConfig.KEY_COLLECT_STAT]?.toBooleanStrictOrNull()
            ?: default.collectStat

        val libraryPath = props[SkikoRenderingConfig.KEY_LIBRARY_PATH]?.trim() ?: default.libraryPath

        val dataPath = props[SkikoRenderingConfig.KEY_DATA_PATH]?.trim() ?: default.dataPath

        val rawDataCleanupDays = props[SkikoRenderingConfig.KEY_DATA_CLEANUP_DAYS]
        val dataCleanupDays = if (rawDataCleanupDays != null && SkikoRenderingConfig.isValidNonNegativeInt(rawDataCleanupDays)) {
            rawDataCleanupDays.trim().toInt()
        } else {
            default.dataCleanupDays
        }

        return SkikoRenderingConfig(
            renderApi = renderApi,
            gpuPriority = gpuPriority,
            gpuResourceCacheLimit = gpuResourceCacheLimit,
            renderingAngleEnabled = renderingAngleEnabled,
            macosOpenglEnabled = macosOpenglEnabled,
            vsyncEnabled = vsyncEnabled,
            vsyncFramelimitFallbackEnabled = vsyncFramelimitFallbackEnabled,
            buffering = buffering,
            windowsWaitForFrameVsync = windowsWaitForFrameVsync,
            macosWaitForPreviousFrameVsync = macosWaitForPreviousFrameVsync,
            linuxWaitForFrameVsync = linuxWaitForFrameVsync,
            fpsEnabled = fpsEnabled,
            fpsPeriodSeconds = fpsPeriodSeconds,
            fpsLongFramesShow = fpsLongFramesShow,
            fpsLongFramesMillis = fpsLongFramesMillis,
            gcAuto = gcAuto,
            renderingNoEraseBackground = renderingNoEraseBackground,
            renderingLafGlobal = renderingLafGlobal,
            renderingUseScreenMenuBar = renderingUseScreenMenuBar,
            linuxAutoDpi = linuxAutoDpi,
            resourcePropertiesEnabled = resourcePropertiesEnabled,
            hardwareInfoEnabled = hardwareInfoEnabled,
            winExceptionLoggerEnabled = winExceptionLoggerEnabled,
            collectStat = collectStat,
            libraryPath = libraryPath,
            dataPath = dataPath,
            dataCleanupDays = dataCleanupDays
        )
    }

    fun toNonDefaultVmOptionLines(config: SkikoRenderingConfig): List<String> {
        val lines = mutableListOf<String>()
        val modifiedKeys = config.modifiedPropertyKeys()

        // 分组1
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_RENDER_API)) {
            config.renderApi.propertyValue?.let {
                lines.add("-D${SkikoRenderingConfig.KEY_RENDER_API}=$it")
            }
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_GPU_PRIORITY)) {
            lines.add("-D${SkikoRenderingConfig.KEY_GPU_PRIORITY}=${config.gpuPriority.propertyValue}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_GPU_RESOURCE_CACHE_LIMIT)) {
            val limit = config.gpuResourceCacheLimit.trim()
            if (limit.isNotEmpty()) {
                lines.add("-D${SkikoRenderingConfig.KEY_GPU_RESOURCE_CACHE_LIMIT}=$limit")
            }
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_RENDERING_ANGLE_ENABLED)) {
            lines.add("-D${SkikoRenderingConfig.KEY_RENDERING_ANGLE_ENABLED}=${config.renderingAngleEnabled}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_MACOS_OPENGL_ENABLED)) {
            lines.add("-D${SkikoRenderingConfig.KEY_MACOS_OPENGL_ENABLED}=${config.macosOpenglEnabled}")
        }

        // 分组2
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_VSYNC_ENABLED)) {
            lines.add("-D${SkikoRenderingConfig.KEY_VSYNC_ENABLED}=${config.vsyncEnabled}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_VSYNC_FRAMELIMIT_FALLBACK_ENABLED)) {
            lines.add("-D${SkikoRenderingConfig.KEY_VSYNC_FRAMELIMIT_FALLBACK_ENABLED}=${config.vsyncFramelimitFallbackEnabled}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_BUFFERING)) {
            lines.add("-D${SkikoRenderingConfig.KEY_BUFFERING}=${config.buffering.propertyValue}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_WINDOWS_WAIT_FOR_FRAME_VSYNC)) {
            lines.add("-D${SkikoRenderingConfig.KEY_WINDOWS_WAIT_FOR_FRAME_VSYNC}=${config.windowsWaitForFrameVsync}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_MACOS_WAIT_FOR_PREVIOUS_FRAME_VSYNC)) {
            lines.add("-D${SkikoRenderingConfig.KEY_MACOS_WAIT_FOR_PREVIOUS_FRAME_VSYNC}=${config.macosWaitForPreviousFrameVsync}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_LINUX_WAIT_FOR_FRAME_VSYNC)) {
            lines.add("-D${SkikoRenderingConfig.KEY_LINUX_WAIT_FOR_FRAME_VSYNC}=${config.linuxWaitForFrameVsync}")
        }

        // 分组3
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_FPS_ENABLED)) {
            lines.add("-D${SkikoRenderingConfig.KEY_FPS_ENABLED}=${config.fpsEnabled}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_FPS_PERIOD_SECONDS)) {
            val formatted = if (config.fpsPeriodSeconds % 1.0 == 0.0) {
                config.fpsPeriodSeconds.toLong().toString()
            } else {
                config.fpsPeriodSeconds.toString()
            }
            lines.add("-D${SkikoRenderingConfig.KEY_FPS_PERIOD_SECONDS}=$formatted")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_FPS_LONG_FRAMES_SHOW)) {
            lines.add("-D${SkikoRenderingConfig.KEY_FPS_LONG_FRAMES_SHOW}=${config.fpsLongFramesShow}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_FPS_LONG_FRAMES_MILLIS)) {
            val millis = config.fpsLongFramesMillis.trim()
            if (millis.isNotEmpty()) {
                lines.add("-D${SkikoRenderingConfig.KEY_FPS_LONG_FRAMES_MILLIS}=$millis")
            }
        }

        // 分组4
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_GC_AUTO)) {
            lines.add("-D${SkikoRenderingConfig.KEY_GC_AUTO}=${config.gcAuto}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_RENDERING_NO_ERASE_BACKGROUND)) {
            lines.add("-D${SkikoRenderingConfig.KEY_RENDERING_NO_ERASE_BACKGROUND}=${config.renderingNoEraseBackground}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_RENDERING_LAF_GLOBAL)) {
            lines.add("-D${SkikoRenderingConfig.KEY_RENDERING_LAF_GLOBAL}=${config.renderingLafGlobal}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_RENDERING_USE_SCREEN_MENU_BAR)) {
            lines.add("-D${SkikoRenderingConfig.KEY_RENDERING_USE_SCREEN_MENU_BAR}=${config.renderingUseScreenMenuBar}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_LINUX_AUTO_DPI)) {
            lines.add("-D${SkikoRenderingConfig.KEY_LINUX_AUTO_DPI}=${config.linuxAutoDpi}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_RESOURCE_PROPERTIES_ENABLED)) {
            lines.add("-D${SkikoRenderingConfig.KEY_RESOURCE_PROPERTIES_ENABLED}=${config.resourcePropertiesEnabled}")
        }

        // 分组5
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_HARDWARE_INFO_ENABLED)) {
            lines.add("-D${SkikoRenderingConfig.KEY_HARDWARE_INFO_ENABLED}=${config.hardwareInfoEnabled}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_WIN_EXCEPTION_LOGGER_ENABLED)) {
            lines.add("-D${SkikoRenderingConfig.KEY_WIN_EXCEPTION_LOGGER_ENABLED}=${config.winExceptionLoggerEnabled}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_COLLECT_STAT)) {
            lines.add("-D${SkikoRenderingConfig.KEY_COLLECT_STAT}=${config.collectStat}")
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_LIBRARY_PATH)) {
            val path = config.libraryPath.trim()
            if (path.isNotEmpty()) {
                lines.add("-D${SkikoRenderingConfig.KEY_LIBRARY_PATH}=$path")
            }
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_DATA_PATH)) {
            val path = config.dataPath.trim()
            if (path.isNotEmpty()) {
                lines.add("-D${SkikoRenderingConfig.KEY_DATA_PATH}=$path")
            }
        }
        if (modifiedKeys.contains(SkikoRenderingConfig.KEY_DATA_CLEANUP_DAYS)) {
            lines.add("-D${SkikoRenderingConfig.KEY_DATA_CLEANUP_DAYS}=${config.dataCleanupDays}")
        }

        return lines
    }

    fun mergeLines(existingLines: List<String>, config: SkikoRenderingConfig): List<String> {
        val nonSkikoLines = existingLines.filterNot { rawLine ->
            val pair = parseKeyValuePair(rawLine) ?: return@filterNot false
            ALL_SKIKO_KEYS.contains(pair.first) || LEGACY_GPU_PRIORITY_KEYS.contains(pair.first)
        }
        val newSkikoLines = toNonDefaultVmOptionLines(config)
        return nonSkikoLines + newSkikoLines
    }

    fun extractSystemProperties(lines: List<String>): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (line in lines) {
            val pair = parseKeyValuePair(line) ?: continue
            result[pair.first] = pair.second
        }
        return result
    }

    fun formatForJdkJavaOptions(lines: List<String>): String {
        val filtered = lines
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }

        return filtered.joinToString(" ") { arg ->
            if (arg.any { it.isWhitespace() } && !(arg.startsWith("\"") && arg.endsWith("\""))) {
                "\"$arg\""
            } else {
                arg
            }
        }
    }
}
