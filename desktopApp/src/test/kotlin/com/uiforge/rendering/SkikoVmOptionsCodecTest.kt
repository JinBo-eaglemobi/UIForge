package com.uiforge.rendering

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SkikoVmOptionsCodecTest {

    @Test
    fun testDefaultConfigProducesZeroLines() {
        val defaultConfig = SkikoRenderingConfig()
        val lines = SkikoVmOptionsCodec.toNonDefaultVmOptionLines(defaultConfig)
        assertTrue(lines.isEmpty(), "Default config should generate 0 non-default VM option lines")
        assertEquals(0, defaultConfig.modifiedCount())
    }

    @Test
    fun testModifyAll27OptionsLosslessRoundtrip() {
        val customConfig = SkikoRenderingConfig(
            renderApi = SkikoRenderApiOption.DIRECT3D,
            gpuPriority = SkikoGpuPriorityOption.DISCRETE,
            gpuResourceCacheLimit = "512M",
            renderingAngleEnabled = true,
            macosOpenglEnabled = true,
            vsyncEnabled = false,
            vsyncFramelimitFallbackEnabled = false,
            buffering = SkikoBufferingOption.TRIPLE,
            windowsWaitForFrameVsync = true,
            macosWaitForPreviousFrameVsync = false,
            linuxWaitForFrameVsync = true,
            fpsEnabled = true,
            fpsPeriodSeconds = 1.5,
            fpsLongFramesShow = true,
            fpsLongFramesMillis = "33.3",
            gcAuto = false,
            renderingNoEraseBackground = false,
            renderingLafGlobal = true,
            renderingUseScreenMenuBar = false,
            linuxAutoDpi = true,
            resourcePropertiesEnabled = true,
            hardwareInfoEnabled = true,
            winExceptionLoggerEnabled = true,
            collectStat = true,
            libraryPath = "C:\\Skiko\\bin",
            dataPath = "D:\\Skiko\\cache",
            dataCleanupDays = 15
        )

        assertEquals(27, customConfig.modifiedCount())

        val lines = SkikoVmOptionsCodec.mergeLines(emptyList(), customConfig)
        assertEquals(27, lines.size)

        val parsed = SkikoVmOptionsCodec.parse(lines)
        assertEquals(customConfig, parsed)
    }

    @Test
    fun testResettingToDefaultsRemovesSkikoLines() {
        val initialLines = listOf(
            "-Xmx4G",
            "-Dskiko.renderApi=OPENGL",
            "-Dskiko.vsync.enabled=false",
            "-Dskiko.fps.enabled=true",
            "-Xms1G"
        )

        val defaultConfig = SkikoRenderingConfig.DEFAULT
        val merged = SkikoVmOptionsCodec.mergeLines(initialLines, defaultConfig)

        assertEquals(listOf("-Xmx4G", "-Xms1G"), merged)
        val parsed = SkikoVmOptionsCodec.parse(merged)
        assertEquals(defaultConfig, parsed)
    }

    @Test
    fun testPreserveNonSkikoLinesAndComments() {
        val existingLines = listOf(
            "# Custom JVM Options",
            "-Xmx4G",
            "-Xms512M",
            "--enable-native-access=ALL-UNNAMED",
            "-Dstdout.encoding=utf-8",
            "",
            "-Dskiko.renderApi=SOFTWARE_FAST",
            "// Trailing comment"
        )

        val newConfig = SkikoRenderingConfig(
            renderApi = SkikoRenderApiOption.ANGLE,
            vsyncEnabled = false
        )

        val merged = SkikoVmOptionsCodec.mergeLines(existingLines, newConfig)

        assertTrue(merged.contains("# Custom JVM Options"))
        assertTrue(merged.contains("-Xmx4G"))
        assertTrue(merged.contains("-Xms512M"))
        assertTrue(merged.contains("--enable-native-access=ALL-UNNAMED"))
        assertTrue(merged.contains("-Dstdout.encoding=utf-8"))
        assertTrue(merged.contains(""))
        assertTrue(merged.contains("// Trailing comment"))

        assertFalse(merged.contains("-Dskiko.renderApi=SOFTWARE_FAST"))
        assertTrue(merged.contains("-Dskiko.renderApi=ANGLE"))
        assertTrue(merged.contains("-Dskiko.vsync.enabled=false"))

        val parsed = SkikoVmOptionsCodec.parse(merged)
        assertEquals(SkikoRenderApiOption.ANGLE, parsed.renderApi)
        assertEquals(false, parsed.vsyncEnabled)
    }

    @Test
    fun testLegacyGpuPriorityAliasMigration() {
        val legacyLines = listOf(
            "-Dskiko.directx.gpu.priority=discrete",
            "-Dskiko.metal.gpu.priority=integrated"
        )

        // skiko.metal.gpu.priority comes after directx, or directx first
        val parsed = SkikoVmOptionsCodec.parse(legacyLines)
        // Check directx or metal parsed to discrete or integrated
        assertTrue(parsed.gpuPriority == SkikoGpuPriorityOption.DISCRETE || parsed.gpuPriority == SkikoGpuPriorityOption.INTEGRATED)

        // Now test DirectX legacy line exclusively
        val directxLines = listOf("-Dskiko.directx.gpu.priority=discrete")
        val parsedDirectX = SkikoVmOptionsCodec.parse(directxLines)
        assertEquals(SkikoGpuPriorityOption.DISCRETE, parsedDirectX.gpuPriority)

        // When saved back, it should migrate to the standard key and remove legacy keys
        val migratedLines = SkikoVmOptionsCodec.mergeLines(directxLines, parsedDirectX)
        assertFalse(migratedLines.any { it.contains("skiko.directx.gpu.priority") })
        assertFalse(migratedLines.any { it.contains("skiko.metal.gpu.priority") })
        assertTrue(migratedLines.contains("-Dskiko.gpu.priority=discrete"))
    }

    @Test
    fun testExtractSystemPropertiesAndFormatJdkJavaOptions() {
        val lines = listOf(
            "# JVM Args",
            "-Xmx2G",
            "-Dskiko.library.path=\"C:\\Program Files\\Skiko Lib\"",
            "-Dskiko.data.path=D:\\Data Dir",
            "-Dstdout.encoding=utf-8"
        )

        val properties = SkikoVmOptionsCodec.extractSystemProperties(lines)
        assertEquals("C:\\Program Files\\Skiko Lib", properties["skiko.library.path"])
        assertEquals("D:\\Data Dir", properties["skiko.data.path"])
        assertEquals("utf-8", properties["stdout.encoding"])

        val formatted = SkikoVmOptionsCodec.formatForJdkJavaOptions(lines)
        assertFalse(formatted.contains("# JVM Args"))
        assertTrue(formatted.contains("-Xmx2G"))
        assertTrue(formatted.contains("\"-Dskiko.library.path=\"C:\\Program Files\\Skiko Lib\"\"") || formatted.contains("\"-Dskiko.library.path=C:\\Program Files\\Skiko Lib\"") || formatted.contains("-Dskiko.library.path=\"C:\\Program Files\\Skiko Lib\""))
        assertTrue(formatted.contains("\"-Dskiko.data.path=D:\\Data Dir\""))
        assertTrue(formatted.contains("-Dstdout.encoding=utf-8"))
    }
}
