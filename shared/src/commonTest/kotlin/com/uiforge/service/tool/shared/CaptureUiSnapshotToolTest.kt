package com.uiforge.service.tool.shared

import androidx.compose.ui.unit.IntRect
import com.uiforge.service.tool.ToolContent
import com.uiforge.utils.CompactImage
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CaptureUiSnapshotToolTest {

    @Test
    fun testInputSchemaProperties() {
        val tool = CaptureUiSnapshotTool()
        val schema = tool.inputSchema
        val properties = schema["properties"]?.jsonObject
        assertNotNull(properties, "properties should exist in schema")

        // targetNodeId
        val targetNodeId = properties["targetNodeId"]?.jsonObject
        assertNotNull(targetNodeId)
        assertEquals("string", targetNodeId["type"]?.jsonPrimitive?.content)

        // region
        val region = properties["region"]?.jsonObject
        assertNotNull(region)
        assertEquals("object", region["type"]?.jsonPrimitive?.content)

        // mode
        val mode = properties["mode"]?.jsonObject
        assertNotNull(mode)
        assertEquals("string", mode["type"]?.jsonPrimitive?.content)
        val modeEnum = mode["enum"]?.jsonArray?.map { it.jsonPrimitive.content }
        assertEquals(listOf("offscreen", "native"), modeEnum)

        // bringToFront
        val bringToFront = properties["bringToFront"]?.jsonObject
        assertNotNull(bringToFront)
        assertEquals("boolean", bringToFront["type"]?.jsonPrimitive?.content)
    }

    @Test
    fun testDefaultModeOffscreenCapturer() = runTest {
        var offscreenCalled = false
        var nativeCalled = false
        val dummyBytes = byteArrayOf(1, 2, 3)

        val tool = CaptureUiSnapshotTool(
            offscreenCapturer = {
                offscreenCalled = true
                dummyBytes
            },
            nativeCapturer = { _, _ ->
                nativeCalled = true
                Result.success(byteArrayOf(9, 9))
            },
            imageCompressor = { CompactImage(it, "image/webp", "webp") },
            imageSaver = { prefix, _, _ -> "/cache/$prefix.webp" }
        )

        val result = tool.execute(buildJsonObject {})
        assertFalse(result.isError)
        assertTrue(offscreenCalled, "Default mode should invoke offscreenCapturer")
        assertFalse(nativeCalled, "Default mode should NOT invoke nativeCapturer")

        val textContent = result.content.filterIsInstance<ToolContent.Text>().firstOrNull()
        assertNotNull(textContent)
        assertTrue(textContent.text.contains("📸 应用界面快照完成"))
        assertTrue(result.content.any { it is ToolContent.Image })
    }

    @Test
    fun testNativeModeCapturer() = runTest {
        var capturedRegion: IntRect? = IntRect(1, 1, 1, 1)
        var capturedBringToFront: Boolean? = null
        var savedPrefix: String? = null
        val dummyBytes = byteArrayOf(4, 5, 6)

        val tool = CaptureUiSnapshotTool(
            offscreenCapturer = { null },
            nativeCapturer = { region, bringToFront ->
                capturedRegion = region
                capturedBringToFront = bringToFront
                Result.success(dummyBytes)
            },
            imageCompressor = { CompactImage(it, "image/webp", "webp") },
            imageSaver = { prefix, _, _ ->
                savedPrefix = prefix
                "/cache/$prefix.webp"
            }
        )

        val result = tool.execute(buildJsonObject { put("mode", "native") })
        assertFalse(result.isError)
        assertEquals(null, capturedRegion)
        assertEquals(false, capturedBringToFront)
        assertNotNull(savedPrefix)
        assertTrue(savedPrefix!!.endsWith("_native"), "Cache prefix should end with _native: $savedPrefix")

        val textContent = result.content.filterIsInstance<ToolContent.Text>().firstOrNull()
        assertNotNull(textContent)
        assertTrue(textContent.text.contains("📸 原生应用窗口截图完成"))
        assertTrue(result.content.any { it is ToolContent.Image })
    }

    @Test
    fun testNativeModeWithBringToFrontAndRegion() = runTest {
        var capturedRegion: IntRect? = null
        var capturedBringToFront: Boolean? = null
        var savedPrefix: String? = null
        val dummyBytes = byteArrayOf(7, 8, 9)

        val tool = CaptureUiSnapshotTool(
            offscreenCapturer = { null },
            nativeCapturer = { region, bringToFront ->
                capturedRegion = region
                capturedBringToFront = bringToFront
                Result.success(dummyBytes)
            },
            imageCompressor = { CompactImage(it, "image/webp", "webp") },
            imageSaver = { prefix, _, _ ->
                savedPrefix = prefix
                "/cache/$prefix.webp"
            }
        )

        val args = buildJsonObject {
            put("mode", "native")
            put("bringToFront", true)
            put("region", buildJsonObject {
                put("left", 10)
                put("top", 20)
                put("right", 100)
                put("bottom", 200)
            })
        }

        val result = tool.execute(args)
        assertFalse(result.isError)
        assertEquals(IntRect(10, 20, 100, 200), capturedRegion)
        assertEquals(true, capturedBringToFront)
        assertEquals("ui_region_native", savedPrefix)
    }

    @Test
    fun testNativeModeFailureDoesNotFallback() = runTest {
        var offscreenCalled = false
        val tool = CaptureUiSnapshotTool(
            offscreenCapturer = {
                offscreenCalled = true
                byteArrayOf(1)
            },
            nativeCapturer = { _, _ ->
                Result.failure(IllegalStateException("Window minimized or unmapped"))
            },
            screenFallbackCapturer = {
                offscreenCalled = true
                byteArrayOf(2)
            }
        )

        val result = tool.execute(buildJsonObject { put("mode", "native") })
        assertTrue(result.isError)
        assertFalse(offscreenCalled, "Native failure must NOT fallback to offscreen or screenFallback")

        val textContent = result.content.filterIsInstance<ToolContent.Text>().firstOrNull()
        assertNotNull(textContent)
        assertTrue(textContent.text.contains("原生应用窗口截图失败"))
        assertTrue(textContent.text.contains("Window minimized or unmapped"))
    }

    @Test
    fun testInvalidModeReturnsError() = runTest {
        val tool = CaptureUiSnapshotTool()
        val result = tool.execute(buildJsonObject { put("mode", "desktop") })
        assertTrue(result.isError)
        val textContent = result.content.filterIsInstance<ToolContent.Text>().firstOrNull()
        assertNotNull(textContent)
        assertTrue(textContent.text.contains("不支持的截图模式: desktop"))
    }
}
