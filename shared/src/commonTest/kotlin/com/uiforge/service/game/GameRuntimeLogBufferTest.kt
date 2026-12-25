package com.uiforge.service.game

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GameRuntimeLogBufferTest {

    @BeforeTest
    fun setUp() {
        GameRuntimeLogBuffer.clear()
    }

    @Test
    fun appendInfersLevelAndFiltersBySourceAndKeyword() {
        GameRuntimeLogBuffer.append("开始执行编译任务", source = GameRuntimeLogBuffer.SOURCE_BUILD)
        GameRuntimeLogBuffer.append("warning: deprecated API used", source = GameRuntimeLogBuffer.SOURCE_BUILD)
        GameRuntimeLogBuffer.append("error TS2304: Cannot find name 'foo'", source = GameRuntimeLogBuffer.SOURCE_BUILD)
        GameRuntimeLogBuffer.append("Uncaught TypeError: null ref", source = GameRuntimeLogBuffer.SOURCE_PREVIEW)

        val all = GameRuntimeLogBuffer.query()
        assertEquals(4, all.size)

        val errors = GameRuntimeLogBuffer.query(level = "ERROR")
        assertEquals(2, errors.size)

        val previewErrors = GameRuntimeLogBuffer.query(level = "ERROR", source = "PREVIEW")
        assertEquals(1, previewErrors.size)
        assertTrue(previewErrors.first().message.contains("TypeError"))

        val tsHits = GameRuntimeLogBuffer.query(keyword = "ts2304")
        assertEquals(1, tsHits.size)
        assertEquals("ERROR", tsHits.first().level)
    }

    @Test
    fun enforcesCapacityAndLimit() {
        repeat(1050) { idx ->
            GameRuntimeLogBuffer.append("log-$idx", source = GameRuntimeLogBuffer.SOURCE_SYSTEM)
        }
        val latest5 = GameRuntimeLogBuffer.query(limit = 5)
        assertEquals(5, latest5.size)
        assertEquals("log-1049", latest5.last().message)

        val allCapped = GameRuntimeLogBuffer.query(limit = 300)
        assertEquals(300, allCapped.size)
        assertEquals("log-1049", allCapped.last().message)
    }
}
