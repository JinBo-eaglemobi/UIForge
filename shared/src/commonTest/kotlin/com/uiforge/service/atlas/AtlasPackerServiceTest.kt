package com.uiforge.service.atlas

import com.uiforge.model.export.AtlasMetadataFormat
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [AtlasPackerService] 单元测试：验证单坐标配置多图（默认）与一图一配置双模式输出契约。
 */
class AtlasPackerServiceTest {

    private fun createDummyPng(width: Int, height: Int): ByteArray {
        val surface = Surface.makeRasterN32Premul(width, height)
        try {
            surface.canvas.clear(0xFF336699.toInt())
            surface.makeImageSnapshot().use { img ->
                val data = img.encodeToData(EncodedImageFormat.PNG) ?: error("编码测试 PNG 失败")
                data.use { return it.bytes }
            }
        } finally {
            surface.close()
        }
    }

    @Test
    fun `test singleMetadata true with JSON outputs one shared atlas json and multiple pngs`() {
        val inputs = listOf(
            AtlasSpriteInput("a.png", createDummyPng(600, 600)),
            AtlasSpriteInput("b.png", createDummyPng(600, 600)),
            AtlasSpriteInput("c.png", createDummyPng(600, 600))
        )

        val result = AtlasPackerService.packBundle(
            inputs = inputs,
            maxSize = 1024,
            padding = 0,
            powerOfTwo = false,
            metadataFormat = AtlasMetadataFormat.JSON,
            singleMetadata = true
        )

        assertTrue(result.pages.size >= 2, "超出 1024px 上限时应自动拆分为至少 2 张图集图片")
        assertEquals("atlas.json", result.sharedMetaFileName)
        val sharedJson = result.sharedMetaContent
        assertNotNull(sharedJson)
        assertTrue(sharedJson.contains("\"textures\""))
        assertTrue(sharedJson.contains("\"atlas_1.png\""))
        assertTrue(sharedJson.contains("\"atlas_2.png\""))
        assertTrue(sharedJson.contains("\"a.png\""))
        assertTrue(sharedJson.contains("\"c.png\""))
        result.pages.forEach { page ->
            val decoded = Image.makeFromEncoded(page.pngBytes)
            assertEquals(page.width, decoded.width)
            assertEquals(page.height, decoded.height)
            decoded.close()
        }
    }

    private fun createTrimmedDummyPng(
        origWidth: Int,
        origHeight: Int,
        contentX: Float,
        contentY: Float,
        contentWidth: Float,
        contentHeight: Float
    ): ByteArray {
        val surface = Surface.makeRasterN32Premul(origWidth, origHeight)
        try {
            surface.canvas.clear(0x00000000)
            val paint = org.jetbrains.skia.Paint().apply {
                color = 0xFFFF0000.toInt()
            }
            try {
                surface.canvas.drawRect(
                    org.jetbrains.skia.Rect.makeXYWH(contentX, contentY, contentWidth, contentHeight),
                    paint
                )
            } finally {
                paint.close()
            }
            surface.makeImageSnapshot().use { img ->
                val data = img.encodeToData(EncodedImageFormat.PNG) ?: error("编码测试 PNG 失败")
                data.use { return it.bytes }
            }
        } finally {
            surface.close()
        }
    }

    @Test
    fun `test trimTransparent true with JSON metadata outputs trimmed true and correct source sizes`() {
        val pngBytes = createTrimmedDummyPng(
            origWidth = 100,
            origHeight = 100,
            contentX = 20f,
            contentY = 20f,
            contentWidth = 60f,
            contentHeight = 60f
        )
        val inputs = listOf(AtlasSpriteInput("item_trimmed.png", pngBytes))

        val result = AtlasPackerService.packBundle(
            inputs = inputs,
            maxSize = 512,
            padding = 0,
            powerOfTwo = false,
            trimTransparent = true,
            metadataFormat = AtlasMetadataFormat.JSON,
            singleMetadata = true
        )

        assertEquals(1, result.pages.size)
        val sharedJson = result.sharedMetaContent
        assertNotNull(sharedJson)
        assertTrue(sharedJson.contains("\"trimmed\": true"), "元数据 JSON 中应包含 \"trimmed\": true")
        assertTrue(sharedJson.contains("\"spriteSourceSize\""), "应包含 spriteSourceSize")
        assertTrue(sharedJson.contains("\"sourceSize\""), "应包含 sourceSize")
        assertTrue(sharedJson.contains("\"w\": 100") && sharedJson.contains("\"h\": 100"), "sourceSize 应为原始尺寸 100x100")
    }

    @Test
    fun `test trimTransparent true with LIBGDX_ATLAS metadata outputs correct orig and offset`() {
        val pngBytes = createTrimmedDummyPng(
            origWidth = 120,
            origHeight = 80,
            contentX = 10f,
            contentY = 15f,
            contentWidth = 50f,
            contentHeight = 40f
        )
        val inputs = listOf(AtlasSpriteInput("btn_action.png", pngBytes))

        val result = AtlasPackerService.packBundle(
            inputs = inputs,
            maxSize = 512,
            padding = 0,
            powerOfTwo = false,
            trimTransparent = true,
            metadataFormat = AtlasMetadataFormat.LIBGDX_ATLAS,
            singleMetadata = true
        )

        assertEquals(1, result.pages.size)
        val atlasContent = result.sharedMetaContent
        assertNotNull(atlasContent)
        assertTrue(
            atlasContent.contains("orig: 120, 80") || atlasContent.contains("orig: 120,80"),
            "libGDX .atlas 中应包含正确的 orig 原始尺寸"
        )
        assertTrue(atlasContent.contains("offset:"), "libGDX .atlas 中应包含 offset 偏移量")
    }

    @Test
    fun `test packBundle with allowRotation and forceSquare combinations produces valid png and metadata`() {
        val inputs = listOf(
            AtlasSpriteInput("rect_h.png", createDummyPng(100, 30)),
            AtlasSpriteInput("rect_v.png", createDummyPng(30, 100))
        )

        val result = AtlasPackerService.packBundle(
            inputs = inputs,
            maxSize = 512,
            padding = 2,
            powerOfTwo = false,
            forceSquare = true,
            allowRotation = true,
            metadataFormat = AtlasMetadataFormat.JSON,
            singleMetadata = true
        )

        assertTrue(result.pages.isNotEmpty())
        val firstPage = result.pages.first()
        assertEquals(firstPage.width, firstPage.height, "forceSquare=true 时输出图集必须为正方形")

        val decoded = Image.makeFromEncoded(firstPage.pngBytes)
        assertEquals(firstPage.width, decoded.width)
        assertEquals(firstPage.height, decoded.height)
        decoded.close()

        assertNotNull(result.sharedMetaContent)
        assertTrue(result.sharedMetaContent!!.contains("rect_h.png"))
        assertTrue(result.sharedMetaContent!!.contains("rect_v.png"))
    }

    @Test
    fun `test singleMetadata true with LIBGDX_ATLAS outputs one shared atlas file`() {
        val inputs = listOf(
            AtlasSpriteInput("btn_ok.png", createDummyPng(600, 600)),
            AtlasSpriteInput("btn_cancel.png", createDummyPng(600, 600))
        )

        val result = AtlasPackerService.packBundle(
            inputs = inputs,
            maxSize = 1024,
            padding = 0,
            powerOfTwo = false,
            metadataFormat = AtlasMetadataFormat.LIBGDX_ATLAS,
            singleMetadata = true
        )

        assertEquals(2, result.pages.size)
        assertEquals("atlas.atlas", result.sharedMetaFileName)
        val sharedAtlas = result.sharedMetaContent
        assertNotNull(sharedAtlas)
        assertTrue(sharedAtlas.contains("atlas_1.png"))
        assertTrue(sharedAtlas.contains("atlas_2.png"))
        assertTrue(sharedAtlas.contains("btn_ok"))
        assertTrue(sharedAtlas.contains("btn_cancel"))
    }

    @Test
    fun `test singleMetadata false outputs one metadata file per atlas image`() {
        val inputs = listOf(
            AtlasSpriteInput("icon1.png", createDummyPng(600, 600)),
            AtlasSpriteInput("icon2.png", createDummyPng(600, 600))
        )

        val result = AtlasPackerService.packBundle(
            inputs = inputs,
            maxSize = 1024,
            padding = 0,
            powerOfTwo = false,
            metadataFormat = AtlasMetadataFormat.JSON,
            singleMetadata = false
        )

        assertEquals(2, result.pages.size)
        assertNull(result.sharedMetaFileName)
        assertNull(result.sharedMetaContent)
        assertEquals("atlas_1.json", result.pages[0].metaFileName)
        assertEquals("atlas_2.json", result.pages[1].metaFileName)
        assertTrue(result.pages[0].metaContent.contains("\"atlas_1.png\""))
        assertTrue(result.pages[1].metaContent.contains("\"atlas_2.png\""))
    }
}
