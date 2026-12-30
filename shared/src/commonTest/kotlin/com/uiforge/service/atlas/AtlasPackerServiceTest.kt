package com.uiforge.service.atlas

import com.uiforge.model.export.AtlasMetadataFormat
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.use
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

    private fun readDecodedPixels(
        pngBytes: ByteArray,
        alphaType: ColorAlphaType = ColorAlphaType.UNPREMUL
    ): Pair<ImageInfo, ByteArray> {
        val img = Image.makeFromEncoded(pngBytes)
        val info = ImageInfo(img.width, img.height, ColorType.RGBA_8888, alphaType)
        val bmp = Bitmap().apply { allocPixels(info) }
        return try {
            img.readPixels(bmp, 0, 0)
            val bytes = bmp.readPixels(info, img.width * 4, 0, 0) ?: error("读取像素失败")
            Pair(info, bytes)
        } finally {
            bmp.close()
            img.close()
        }
    }

    private fun createColorSprite(
        width: Int,
        height: Int,
        colorSupplier: (x: Int, y: Int) -> Long
    ): ByteArray {
        val info = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
        val bytes = ByteArray(width * height * 4)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val c = colorSupplier(x, y)
                val a = ((c ushr 24) and 0xFF).toByte()
                val r = ((c ushr 16) and 0xFF).toByte()
                val g = ((c ushr 8) and 0xFF).toByte()
                val b = (c and 0xFF).toByte()
                val idx = (y * width + x) * 4
                bytes[idx] = r
                bytes[idx + 1] = g
                bytes[idx + 2] = b
                bytes[idx + 3] = a
            }
        }
        return Image.makeRaster(info, bytes, width * 4).use { img ->
            val data = img.encodeToData(EncodedImageFormat.PNG) ?: error("编码失败")
            data.use { it.bytes }
        }
    }

    @Test
    fun `test default extrude 1 copies outer border pixels for non-rotated and rotated sprites`() {
        // 1. 非旋转切片：4x4 尺寸，四个角分别赋特定颜色
        // Top-Left: Red (0xFFFF0000), Top-Right: Green (0xFF00FF00)
        // Bottom-Left: Blue (0xFF0000FF), Bottom-Right: Yellow (0xFFFFFF00)
        val nonRotatedBytes = createColorSprite(4, 4) { x, y ->
            when {
                x == 0 && y == 0 -> 0xFFFF0000L
                x == 3 && y == 0 -> 0xFF00FF00L
                x == 0 && y == 3 -> 0xFF0000FFL
                x == 3 && y == 3 -> 0xFFFFFF00L
                else -> 0xFF888888L
            }
        }

        // 2. 强制触发 90° 旋转的切片：
        // 宽 16, 高 6。如果单页最大宽设为 12, 最大高 30:
        // 在 safeExtrude = 1 情况下，外扩后宽 18, 高 8。
        // 未旋转时 18 > 12 无法放入；旋转后宽 8 <= 12, 高 18 <= 30，可成功放入！
        val rotatedBytes = createColorSprite(16, 6) { x, y ->
            when {
                x == 0 && y == 0 -> 0xFFFF0000L
                x == 15 && y == 0 -> 0xFF00FF00L
                x == 0 && y == 5 -> 0xFF0000FFL
                x == 15 && y == 5 -> 0xFFFFFF00L
                else -> 0xFF444444L
            }
        }

        val nonRotatedResult = AtlasPackerService.packBundle(
            inputs = listOf(AtlasSpriteInput("item_normal.png", nonRotatedBytes)),
            maxSize = 64,
            trimTransparent = false,
            allowRotation = false,
            extrude = 1
        )
        val nrPage = nonRotatedResult.pages.first()
        val nrFrame = nrPage.frames.first()
        assertEquals(1, nrFrame.x, "extrude=1 时 frame.x 应向内偏移 1px 指向内部像素")
        assertEquals(1, nrFrame.y, "extrude=1 时 frame.y 应向内偏移 1px 指向内部像素")
        assertEquals(4, nrFrame.width)
        assertEquals(4, nrFrame.height)
        assertEquals(false, nrFrame.rotated)

        val (_, nrPixels) = readDecodedPixels(nrPage.pngBytes)
        fun nrPixel(x: Int, y: Int): Long {
            val idx = (y * nrPage.width + x) * 4
            val r = nrPixels[idx].toLong() and 0xFF
            val g = nrPixels[idx + 1].toLong() and 0xFF
            val b = nrPixels[idx + 2].toLong() and 0xFF
            val a = nrPixels[idx + 3].toLong() and 0xFF
            return (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        // 核验内部四个角与外扩对应的一圈 1px 像素完全一致
        assertEquals(0xFFFF0000L, nrPixel(1, 1), "内部左上角为红")
        assertEquals(0xFFFF0000L, nrPixel(0, 1), "左侧外扩应复制红")
        assertEquals(0xFFFF0000L, nrPixel(1, 0), "上方外扩应复制红")
        assertEquals(0xFFFF0000L, nrPixel(0, 0), "左上角外扩应复制红")

        assertEquals(0xFF00FF00L, nrPixel(4, 1), "内部右上角为绿")
        assertEquals(0xFF00FF00L, nrPixel(5, 1), "右侧外扩应复制绿")
        assertEquals(0xFF00FF00L, nrPixel(4, 0), "上方外扩应复制绿")
        assertEquals(0xFF00FF00L, nrPixel(5, 0), "右上角外扩应复制绿")

        assertEquals(0xFF0000FFL, nrPixel(1, 4), "内部左下角为蓝")
        assertEquals(0xFF0000FFL, nrPixel(0, 4), "左侧外扩应复制蓝")
        assertEquals(0xFF0000FFL, nrPixel(1, 5), "下方外扩应复制蓝")
        assertEquals(0xFF0000FFL, nrPixel(0, 5), "左下角外扩应复制蓝")

        assertEquals(0xFFFFFF00L, nrPixel(4, 4), "内部右下角为黄")
        assertEquals(0xFFFFFF00L, nrPixel(5, 4), "右侧外扩应复制黄")
        assertEquals(0xFFFFFF00L, nrPixel(4, 5), "下方外扩应复制黄")
        assertEquals(0xFFFFFF00L, nrPixel(5, 5), "右下角外扩应复制黄")

        // 验证旋转分支
        val rotatedResult = AtlasPackerService.packBundle(
            inputs = listOf(AtlasSpriteInput("item_rotated.png", rotatedBytes)),
            maxSize = 30,
            trimTransparent = false,
            allowRotation = true,
            extrude = 1
        )
        val rotPage = rotatedResult.pages.first()
        val rotFrame = rotPage.frames.first()
        assertEquals(true, rotFrame.rotated, "应被旋转 90 度以放入图集")
        assertEquals(1, rotFrame.x, "frame.x 指向内部像素")
        assertEquals(1, rotFrame.y, "frame.y 指向内部像素")
        assertEquals(16, rotFrame.width, "保存原始宽高")
        assertEquals(6, rotFrame.height)

        val (_, rotPixels) = readDecodedPixels(rotPage.pngBytes)
        fun rotPixel(x: Int, y: Int): Long {
            val idx = (y * rotPage.width + x) * 4
            val r = rotPixels[idx].toLong() and 0xFF
            val g = rotPixels[idx + 1].toLong() and 0xFF
            val b = rotPixels[idx + 2].toLong() and 0xFF
            val a = rotPixels[idx + 3].toLong() and 0xFF
            return (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        // 旋转后 dstW = 6, dstH = 16，内部区域位于 [1..6, 1..16]
        assertEquals(0xFF0000FFL, rotPixel(1, 1), "旋转后内部左上角为蓝")
        assertEquals(0xFF0000FFL, rotPixel(0, 0), "旋转后左上角外扩应复制蓝")
        assertEquals(0xFFFF0000L, rotPixel(6, 1), "旋转后内部右上角为红")
        assertEquals(0xFFFF0000L, rotPixel(7, 0), "旋转后右上角外扩应复制红")
        assertEquals(0xFFFFFF00L, rotPixel(1, 16), "旋转后内部左下角为黄")
        assertEquals(0xFFFFFF00L, rotPixel(0, 17), "旋转后左下角外扩应复制黄")
        assertEquals(0xFF00FF00L, rotPixel(6, 16), "旋转后内部右下角为绿")
        assertEquals(0xFF00FF00L, rotPixel(7, 17), "旋转后右下角外扩应复制绿")
    }

    @Test
    fun `test premultipliedAlpha false vs true encodes straight vs premultiplied pixels`() {
        // 创建半透明红色切片 (R=255, G=0, B=0, A=128)
        val semiTransparentPng = createColorSprite(2, 2) { _, _ ->
            0x80FF0000L
        }
        val inputs = listOf(AtlasSpriteInput("semi.png", semiTransparentPng))

        // 默认 premultipliedAlpha = false (Straight Alpha)
        val resultStraight = AtlasPackerService.packBundle(
            inputs = inputs,
            maxSize = 64,
            extrude = 0,
            trimTransparent = false,
            premultipliedAlpha = false
        )
        val (_, straightPixels) = readDecodedPixels(resultStraight.pages.first().pngBytes, ColorAlphaType.UNPREMUL)
        val straightR = straightPixels[0].toInt() and 0xFF
        val straightG = straightPixels[1].toInt() and 0xFF
        val straightB = straightPixels[2].toInt() and 0xFF
        val straightA = straightPixels[3].toInt() and 0xFF
        assertEquals(255, straightR, "Straight Alpha 下 R 通道应保持 255")
        assertEquals(0, straightG)
        assertEquals(0, straightB)
        assertEquals(128, straightA)

        // premultipliedAlpha = true (Premultiplied Alpha)
        val resultPremul = AtlasPackerService.packBundle(
            inputs = inputs,
            maxSize = 64,
            extrude = 0,
            trimTransparent = false,
            premultipliedAlpha = true
        )
        val (_, premulPixels) = readDecodedPixels(resultPremul.pages.first().pngBytes, ColorAlphaType.PREMUL)
        val premulR = premulPixels[0].toInt() and 0xFF
        val premulG = premulPixels[1].toInt() and 0xFF
        val premulB = premulPixels[2].toInt() and 0xFF
        val premulA = premulPixels[3].toInt() and 0xFF
        assertEquals(128, premulR, "Premultiplied Alpha 下 R 通道应预乘为 128 (255 * 128 / 255)")
        assertEquals(0, premulG)
        assertEquals(0, premulB)
        assertEquals(128, premulA)
    }

    @Test
    fun `test extractAlpha true produces alpha png and sets main alpha to 255`() {
        // 创建 2x2 切片，各像素具有不同 Alpha 值：
        // (0,0): A=200, (1,0): A=100, (0,1): A=50, (1,1): A=0
        val spritePng = createColorSprite(2, 2) { x, y ->
            when {
                x == 0 && y == 0 -> 0xC8FF0000L // A=200, R=255
                x == 1 && y == 0 -> 0x6400FF00L // A=100, G=255
                x == 0 && y == 1 -> 0x320000FFL // A=50, B=255
                else -> 0x00FFFF00L             // A=0, Yellow
            }
        }
        val inputs = listOf(AtlasSpriteInput("item_alpha.png", spritePng))

        val result = AtlasPackerService.packBundle(
            inputs = inputs,
            maxSize = 64,
            extrude = 0,
            trimTransparent = false,
            extractAlpha = true,
            baseName = "atlas"
        )

        assertEquals(1, result.pages.size)
        val page = result.pages.first()
        assertEquals("atlas_1!a.png", page.alphaImageFileName)
        assertNotNull(page.alphaPngBytes, "extractAlpha=true 时应生成 alphaPngBytes")

        // 1. 验证主图的 Alpha 通道全部置为 255
        val (_, mainPixels) = readDecodedPixels(page.pngBytes, ColorAlphaType.UNPREMUL)
        for (i in 0 until page.width * page.height) {
            val a = mainPixels[i * 4 + 3].toInt() and 0xFF
            assertEquals(255, a, "主图所有像素 Alpha 通道应为 255")
        }

        // 2. 验证 Alpha 图: R == G == B == original alpha, A == 255
        val (_, alphaPixels) = readDecodedPixels(page.alphaPngBytes!!, ColorAlphaType.UNPREMUL)
        fun checkAlphaPixel(x: Int, y: Int, expectedAlpha: Int) {
            val idx = (y * page.width + x) * 4
            val r = alphaPixels[idx].toInt() and 0xFF
            val g = alphaPixels[idx + 1].toInt() and 0xFF
            val b = alphaPixels[idx + 2].toInt() and 0xFF
            val a = alphaPixels[idx + 3].toInt() and 0xFF
            assertEquals(expectedAlpha, r, "灰度 R 通道应为原 Alpha $expectedAlpha")
            assertEquals(expectedAlpha, g, "灰度 G 通道应为原 Alpha $expectedAlpha")
            assertEquals(expectedAlpha, b, "灰度 B 通道应为原 Alpha $expectedAlpha")
            assertEquals(255, a, "灰度图 Alpha 通道应为 255")
        }
        checkAlphaPixel(0, 0, 200)
        checkAlphaPixel(1, 0, 100)
        checkAlphaPixel(0, 1, 50)
        checkAlphaPixel(1, 1, 0)
    }
}
