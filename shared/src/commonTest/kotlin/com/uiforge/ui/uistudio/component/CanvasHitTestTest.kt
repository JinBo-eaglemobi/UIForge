package com.uiforge.ui.uistudio.component

import com.uiforge.model.ui.SerialRect
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.utils.findDirectScopeHitBlock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 画布直接作用域命中算法 [findDirectScopeHitBlock] 单元测试。
 * 覆盖子图元溢出隔离、图层锁定穿透/回退、渲染层级 Z-Order 与置顶优先命中、以及空命中场景。
 */
class CanvasHitTestTest {

    @Test
    fun testDirectScopeHitIgnoresOverflowingChildrenBounds() {
        val bottomDeck = UIStudioBlock(
            id = "bottomDeck",
            type = UIBlockType.IMAGE,
            bounds = SerialRect(-13.1875f, -158f, 1293.1875f, 402f)
        )
        val bottom = UIStudioBlock(
            id = "bottom",
            type = UIBlockType.COMPONENT,
            bounds = SerialRect(0f, 480f, 1280f, 720f),
            children = listOf(bottomDeck)
        )
        val game = UIStudioBlock(
            id = "game",
            type = UIBlockType.COMPONENT,
            bounds = SerialRect(230f, 0f, 1050f, 560f)
        )
        val blocks = listOf(game, bottom)

        // (640f, 440f) 处于 game 范围内，bottomDeck 虽向上溢出到此，但不应污染父容器作用域命中
        val hitGame = blocks.findDirectScopeHitBlock(640f, 440f)
        assertEquals("game", hitGame?.id)

        // (640f, 500f) 处于 bottom 容器自身 bounds 内 (480..720)，且处于最上层
        val hitBottom = blocks.findDirectScopeHitBlock(640f, 500f)
        assertEquals("bottom", hitBottom?.id)
    }

    @Test
    fun testLockedBlockTransparentOnLeftClickAndFallbackOnRightClick() {
        val lowerUnlocked = UIStudioBlock(
            id = "lowerUnlocked",
            type = UIBlockType.IMAGE,
            bounds = SerialRect(0f, 0f, 200f, 200f),
            isLocked = false,
            isVisible = true
        )
        val upperLocked = UIStudioBlock(
            id = "upperLocked",
            type = UIBlockType.IMAGE,
            bounds = SerialRect(50f, 50f, 150f, 150f),
            isLocked = true,
            isVisible = true
        )
        val invisibleBlock = UIStudioBlock(
            id = "invisibleBlock",
            type = UIBlockType.IMAGE,
            bounds = SerialRect(300f, 300f, 400f, 400f),
            isLocked = false,
            isVisible = false
        )
        val onlyLockedBlock = UIStudioBlock(
            id = "onlyLockedBlock",
            type = UIBlockType.IMAGE,
            bounds = SerialRect(500f, 500f, 600f, 600f),
            isLocked = true,
            isVisible = true
        )

        val blocks = listOf(lowerUnlocked, upperLocked, invisibleBlock, onlyLockedBlock)

        // 重叠区域左键点击 (includeLockedFallback = false)：上层锁定穿透，选中下层未锁定图元
        val hitLeft = blocks.findDirectScopeHitBlock(100f, 100f, includeLockedFallback = false)
        assertEquals("lowerUnlocked", hitLeft?.id)

        // 纯锁定区域 (550f, 550f)：includeLockedFallback = false 时返回 null
        val hitNoFallback = blocks.findDirectScopeHitBlock(550f, 550f, includeLockedFallback = false)
        assertNull(hitNoFallback)

        // 纯锁定区域 (550f, 550f)：includeLockedFallback = true（如右键上下文菜单）回退命中该锁定图元
        val hitFallback = blocks.findDirectScopeHitBlock(550f, 550f, includeLockedFallback = true)
        assertEquals("onlyLockedBlock", hitFallback?.id)

        // 隐藏图元区域 (350f, 350f)：无论何种模式均不可命中
        assertNull(blocks.findDirectScopeHitBlock(350f, 350f, includeLockedFallback = false))
        assertNull(blocks.findDirectScopeHitBlock(350f, 350f, includeLockedFallback = true))
    }

    @Test
    fun testZOrderAndPrioritizedSelectedBlock() {
        val firstBlock = UIStudioBlock(
            id = "firstBlock",
            type = UIBlockType.IMAGE,
            bounds = SerialRect(0f, 0f, 200f, 200f),
            isLocked = false,
            isVisible = true
        )
        val secondBlock = UIStudioBlock(
            id = "secondBlock",
            type = UIBlockType.IMAGE,
            bounds = SerialRect(50f, 50f, 250f, 250f),
            isLocked = false,
            isVisible = true
        )
        val blocks = listOf(firstBlock, secondBlock)

        // 默认后渲染（列表靠后）优胜
        val defaultHit = blocks.findDirectScopeHitBlock(100f, 100f)
        assertEquals("secondBlock", defaultHit?.id)

        // 传入 prioritizedBlockId（置顶选中）时优先命中
        val prioritizedHit = blocks.findDirectScopeHitBlock(100f, 100f, prioritizedBlockId = "firstBlock")
        assertEquals("firstBlock", prioritizedHit?.id)

        // 若点击点位于 prioritized 图元 bounds 外部，仍正常命中包含该点的其他图元
        val outsidePrioritized = blocks.findDirectScopeHitBlock(220f, 220f, prioritizedBlockId = "firstBlock")
        assertEquals("secondBlock", outsidePrioritized?.id)

        // prioritized 图元若已锁定且 includeLockedFallback = false，穿透回退给未锁定图元
        val lockedFirst = firstBlock.copy(isLocked = true)
        val blocksWithLockedFirst = listOf(lockedFirst, secondBlock)
        val hitWithLockedPrioritized = blocksWithLockedFirst.findDirectScopeHitBlock(
            100f,
            100f,
            includeLockedFallback = false,
            prioritizedBlockId = "firstBlock"
        )
        assertEquals("secondBlock", hitWithLockedPrioritized?.id)
    }

    @Test
    fun testMissOutsideAllBoundsReturnsNull() {
        val block = UIStudioBlock(
            id = "singleBlock",
            type = UIBlockType.COMPONENT,
            bounds = SerialRect(100f, 100f, 200f, 200f)
        )
        val blocks = listOf(block)
        assertNull(blocks.findDirectScopeHitBlock(50f, 50f))
        assertNull(blocks.findDirectScopeHitBlock(250f, 250f))
        assertNull(blocks.findDirectScopeHitBlock(150f, 50f))
        assertNull(blocks.findDirectScopeHitBlock(50f, 150f))
    }
}
