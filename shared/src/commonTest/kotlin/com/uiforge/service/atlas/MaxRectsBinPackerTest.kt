package com.uiforge.service.atlas

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * [MaxRectsBinPacker] 跨平台二维矩形装箱算法单元测试。
 */
class MaxRectsBinPackerTest {

    @Test
    fun `empty input returns empty pages`() {
        val pages = MaxRectsBinPacker.pack(emptyList())
        assertTrue(pages.isEmpty())
    }

    @Test
    fun `npot mode computes tight bounding box without overlaps`() {
        val items = listOf(
            AtlasSizeItem("a", 100, 60),
            AtlasSizeItem("b", 80, 120),
            AtlasSizeItem("c", 50, 50),
            AtlasSizeItem("d", 140, 40)
        )
        val pages = MaxRectsBinPacker.pack(
            items = items,
            maxWidth = 512,
            maxHeight = 512,
            padding = 2,
            powerOfTwo = false
        )
        assertEquals(1, pages.size)
        val page = pages.first()
        assertEquals(items.size, page.frames.size)
        // 验证紧凑 NPOT 尺寸小于上限，且不强制为 2 的幂次方
        assertTrue(page.width <= 512 && page.height <= 512)
        assertNoOverlaps(page.frames, padding = 2)
    }

    @Test
    fun `pot mode rounds dimensions up to power of two`() {
        val items = listOf(
            AtlasSizeItem("a", 100, 100),
            AtlasSizeItem("b", 100, 100)
        )
        val pages = MaxRectsBinPacker.pack(
            items = items,
            maxWidth = 512,
            maxHeight = 512,
            padding = 2,
            powerOfTwo = true
        )
        assertEquals(1, pages.size)
        val page = pages.first()
        assertTrue(isPowerOfTwo(page.width))
        assertTrue(isPowerOfTwo(page.height))
    }

    @Test
    fun `splits into multiple pages when exceeding max dimensions`() {
        val items = (1..5).map { idx -> AtlasSizeItem("sprite_$idx", 128, 128) }
        val pages = MaxRectsBinPacker.pack(
            items = items,
            maxWidth = 256,
            maxHeight = 256,
            padding = 4,
            powerOfTwo = false
        )
        // 带 4px padding 时 256x256 最多容纳 1~2 个 128x128，必然分页
        assertTrue(pages.size > 1)
        assertEquals(items.size, pages.sumOf { it.frames.size })
        pages.forEach { assertNoOverlaps(it.frames, padding = 4) }
    }

    @Test
    fun `single atlas mode packs all sprites into one page with zero padding by default`() {
        val items = (1..12).map { idx -> AtlasSizeItem("sprite_$idx", 512, 512) }
        val pages = MaxRectsBinPacker.pack(
            items = items,
            maxWidth = 0,
            maxHeight = 0,
            padding = 0,
            powerOfTwo = false
        )
        assertEquals(1, pages.size)
        val page = pages.first()
        assertEquals(items.size, page.frames.size)
        assertNoOverlaps(page.frames, padding = 0)
    }

    @Test
    fun `forceSquare true forces width and height to be equal`() {
        val items = listOf(
            AtlasSizeItem("a", 120, 60),
            AtlasSizeItem("b", 80, 40)
        )
        val pages = MaxRectsBinPacker.pack(
            items = items,
            maxWidth = 512,
            maxHeight = 512,
            padding = 2,
            powerOfTwo = false,
            forceSquare = true
        )
        assertEquals(1, pages.size)
        val page = pages.first()
        assertEquals(page.width, page.height, "forceSquare=true 时每页宽高必须相等")
        assertNoOverlaps(page.frames, padding = 2)
    }

    @Test
    fun `autoPage false throws IllegalStateException when exceeding max dimensions`() {
        val items = listOf(
            AtlasSizeItem("big_1", 200, 200),
            AtlasSizeItem("big_2", 200, 200)
        )
        assertFailsWith<IllegalStateException> {
            MaxRectsBinPacker.pack(
                items = items,
                maxWidth = 250,
                maxHeight = 250,
                padding = 0,
                autoPage = false
            )
        }
    }

    @Test
    fun `allowRotation true enables rotated frames without overlapping or out of bounds`() {
        val items = listOf(
            AtlasSizeItem("h_bar", 100, 20),
            AtlasSizeItem("v_bar", 20, 100)
        )
        val pages = MaxRectsBinPacker.pack(
            items = items,
            maxWidth = 110,
            maxHeight = 50,
            padding = 2,
            allowRotation = true
        )
        assertEquals(1, pages.size, "允许旋转时两个细长矩形应能合并装入 110x50 单页中")
        val page = pages.first()
        assertEquals(2, page.frames.size)
        val hasRotated = page.frames.any { it.rotated }
        assertTrue(hasRotated, "细长矩形应触发 rotated = true")

        for (frame in page.frames) {
            val occupiedW = if (frame.rotated) frame.height else frame.width
            val occupiedH = if (frame.rotated) frame.width else frame.height
            assertTrue(
                frame.x + occupiedW <= page.width,
                "切片 ${frame.name} 水平越界: x=${frame.x}, occupiedW=$occupiedW, pageWidth=${page.width}"
            )
            assertTrue(
                frame.y + occupiedH <= page.height,
                "切片 ${frame.name} 垂直越界: y=${frame.y}, occupiedH=$occupiedH, pageHeight=${page.height}"
            )
        }
        assertNoOverlaps(page.frames, padding = 2)
    }

    @Test
    fun `trimmed and offset metadata are passed through from AtlasSizeItem to AtlasPackedFrame`() {
        val item = AtlasSizeItem(
            name = "icon_trimmed",
            width = 64,
            height = 64,
            trimmed = true,
            offsetX = 8,
            offsetY = 12,
            origWidth = 80,
            origHeight = 88
        )
        val pages = MaxRectsBinPacker.pack(
            items = listOf(item),
            maxWidth = 256,
            maxHeight = 256
        )
        assertEquals(1, pages.size)
        val frame = pages.first().frames.first()
        assertEquals("icon_trimmed", frame.name)
        assertEquals(64, frame.width)
        assertEquals(64, frame.height)
        assertTrue(frame.trimmed)
        assertEquals(8, frame.offsetX)
        assertEquals(12, frame.offsetY)
        assertEquals(80, frame.origWidth)
        assertEquals(88, frame.origHeight)
    }

    private fun isPowerOfTwo(v: Int): Boolean = v > 0 && (v and (v - 1)) == 0

    private fun assertNoOverlaps(frames: List<AtlasPackedFrame>, padding: Int) {
        for (i in frames.indices) {
            for (j in i + 1 until frames.size) {
                val a = frames[i]
                val b = frames[j]
                val aW = if (a.rotated) a.height else a.width
                val aH = if (a.rotated) a.width else a.height
                val bW = if (b.rotated) b.height else b.width
                val bH = if (b.rotated) b.width else b.height
                val separatedX = (a.x + aW + padding <= b.x) || (b.x + bW + padding <= a.x)
                val separatedY = (a.y + aH + padding <= b.y) || (b.y + bH + padding <= a.y)
                assertTrue(separatedX || separatedY, "切片 ${a.name} 与 ${b.name} 存在重叠或间距不足")
            }
        }
    }
}
