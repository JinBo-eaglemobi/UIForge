package com.uiforge.service

import com.uiforge.model.CpuMetrics
import com.uiforge.model.FrameDropEvent
import com.uiforge.model.FrameDropSeverity
import com.uiforge.model.FrameDropThresholdConfig
import com.uiforge.model.ProcessMemoryMetrics
import com.uiforge.model.SystemMemoryMetrics
import com.uiforge.model.SystemMetricsSnapshot
import kotlinx.serialization.json.Json
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PerformanceMonitorTest {

    @BeforeTest
    fun setUp() {
        PerformanceMonitor.resetStats()
    }

    private fun createDummyContext(
        screen: String = "UI_STUDIO",
        activeViewId: String? = "view_1",
        selectedBlockId: String? = null,
        recentActions: List<String> = emptyList(),
        runningTasks: List<String> = emptyList(),
        studioBusyFlags: List<String> = emptyList()
    ): PerformanceContextSnapshot {
        return PerformanceContextSnapshot(
            screen = screen,
            projectName = "test_project",
            activeViewId = activeViewId,
            canvasScale = 1.0f,
            selectedBlockId = selectedBlockId,
            activeDialogs = emptyList(),
            recentActions = recentActions,
            runningTasks = runningTasks,
            studioBusyFlags = studioBusyFlags
        )
    }

    private fun createDummySystemMetrics(
        heapUsedBytes: Long = 100 * 1024 * 1024L,
        heapMaxBytes: Long = 1024 * 1024 * 1024L,
        procCpu: Float = 10f,
        sysCpu: Float = 20f,
        gcCount: Long = 5L,
        gcTimeMs: Long = 50L
    ): SystemMetricsSnapshot {
        return SystemMetricsSnapshot(
            processMemory = ProcessMemoryMetrics(
                heapUsedBytes = heapUsedBytes,
                heapCommittedBytes = heapUsedBytes * 2,
                heapMaxBytes = heapMaxBytes,
                nonHeapUsedBytes = 50 * 1024 * 1024L
            ),
            systemMemory = SystemMemoryMetrics(
                totalPhysicalBytes = 16L * 1024 * 1024 * 1024,
                freePhysicalBytes = 8L * 1024 * 1024 * 1024,
                usedPhysicalBytes = 8L * 1024 * 1024 * 1024
            ),
            cpu = CpuMetrics(
                processCpuPercent = procCpu,
                systemCpuPercent = sysCpu,
                availableProcessors = 8
            ),
            activeThreads = 24,
            gcCount = gcCount,
            gcTimeMs = gcTimeMs,
            timestamp = 1000L
        )
    }

    @Test
    fun testNormalFrameDoesNotDrop() {
        val now = 1000L
        val event = PerformanceMonitor.processFrameInterval(
            deltaMs = 16.6,
            nowMs = now,
            contextProvider = { createDummyContext() },
            persistToDisk = false
        )

        assertNull(event)
        assertEquals(1L, PerformanceMonitor.summary.value.totalFrames)
        assertEquals(0, PerformanceMonitor.summary.value.totalDropCount)
        assertTrue(PerformanceMonitor.frameDrops.value.isEmpty())
    }

    @Test
    fun testIdleWakeFirstFrameExempt() {
        val now = 1000L
        val eventWake = PerformanceMonitor.processFrameInterval(
            deltaMs = 2500.0,
            nowMs = now,
            contextProvider = { createDummyContext() },
            persistToDisk = false
        )
        assertNull(eventWake, ">= 2000ms 空闲唤醒首帧应当被直接豁免")

        val eventNegative = PerformanceMonitor.processFrameInterval(
            deltaMs = -1.0,
            nowMs = now,
            contextProvider = { createDummyContext() },
            persistToDisk = false
        )
        assertNull(eventNegative, "非正数耗时应当被豁免")
        assertEquals(0, PerformanceMonitor.summary.value.totalDropCount)
    }

    @Test
    fun testSeverityLevelsAndSlowStreakUpgrade() {
        var now = 1000L

        // 1. MODERATE: 55ms
        val moderateEvent = PerformanceMonitor.processFrameInterval(
            deltaMs = 55.0,
            nowMs = now,
            contextProvider = { createDummyContext(activeViewId = "view_mod") },
            persistToDisk = false
        )
        assertNotNull(moderateEvent)
        assertEquals(FrameDropSeverity.MODERATE, moderateEvent.severity)

        // 2. SEVERE: 130ms
        now += 5000L
        val severeEvent = PerformanceMonitor.processFrameInterval(
            deltaMs = 130.0,
            nowMs = now,
            contextProvider = { createDummyContext(activeViewId = "view_sev") },
            persistToDisk = false
        )
        assertNotNull(severeEvent)
        assertEquals(FrameDropSeverity.SEVERE, severeEvent.severity)

        // 3. CRITICAL: 360ms
        now += 5000L
        val criticalEvent = PerformanceMonitor.processFrameInterval(
            deltaMs = 360.0,
            nowMs = now,
            contextProvider = { createDummyContext(activeViewId = "view_crit") },
            persistToDisk = false
        )
        assertNotNull(criticalEvent)
        assertEquals(FrameDropSeverity.CRITICAL, criticalEvent.severity)

        // 4. 连续 3 慢帧升级到 SEVERE (单帧 35ms, 介于 34ms 与 50ms 之间)
        now += 5000L
        val f1 = PerformanceMonitor.processFrameInterval(35.0, now, { createDummyContext(activeViewId = "view_streak") }, false)
        assertNull(f1, "第 1 次慢帧不构成掉帧")

        now += 50L
        val f2 = PerformanceMonitor.processFrameInterval(35.0, now, { createDummyContext(activeViewId = "view_streak") }, false)
        assertNull(f2, "第 2 次慢帧不构成掉帧")

        now += 50L
        val f3 = PerformanceMonitor.processFrameInterval(35.0, now, { createDummyContext(activeViewId = "view_streak") }, false)
        assertNotNull(f3, "第 3 次连续慢帧应当触发 SEVERE 掉帧")
        assertEquals(FrameDropSeverity.SEVERE, f3.severity)
        assertEquals(3, f3.consecutiveSlowFrames)
    }

    @Test
    fun testSceneCooldownAndSeverityUpgradePenetration() {
        var now = 1000L
        val ctx = createDummyContext(screen = "UI_STUDIO", activeViewId = "view_cooldown", selectedBlockId = "block_1")

        // 首次掉帧: MODERATE (55ms)
        val firstEvent = PerformanceMonitor.processFrameInterval(55.0, now, { ctx }, false)
        assertNotNull(firstEvent)
        assertEquals(FrameDropSeverity.MODERATE, firstEvent.severity)

        // 1秒后同场景再次发生同级 MODERATE 掉帧 -> 冷却抑制
        now += 1000L
        val suppressedEvent = PerformanceMonitor.processFrameInterval(60.0, now, { ctx }, false)
        assertNull(suppressedEvent, "3秒内同场景未升级掉帧应当被抑制")

        // 1秒后同场景发生升级 CRITICAL 掉帧 (400ms) -> 穿透冷却
        now += 1000L
        val upgradedEvent = PerformanceMonitor.processFrameInterval(400.0, now, { ctx }, false)
        assertNotNull(upgradedEvent, "严重度升级应穿透 3 秒同场景冷却")
        assertEquals(FrameDropSeverity.CRITICAL, upgradedEvent.severity)

        // 3001ms 之后同场景再次发生 MODERATE 掉帧 -> 冷却时间已过，不再抑制
        now += 3001L
        val expiredEvent = PerformanceMonitor.processFrameInterval(55.0, now, { ctx }, false)
        assertNotNull(expiredEvent, "超过 3000ms 后同场景应正常记录掉帧")
    }

    @Test
    fun testFrameDropHistoryLimit200() {
        var now = 1000L
        for (i in 1..250) {
            now += 3500L
            val ctx = createDummyContext(activeViewId = "view_$i")
            PerformanceMonitor.processFrameInterval(60.0, now, { ctx }, false)
        }

        assertEquals(200, PerformanceMonitor.frameDrops.value.size, "掉帧记录应严格保留最多 200 条")
        assertEquals(250, PerformanceMonitor.summary.value.totalDropCount)
    }

    @Test
    fun testAttributionTagsInference() {
        val baseContext = createDummyContext()
        val s1 = createDummySystemMetrics(gcCount = 10, gcTimeMs = 100)
        val s2 = createDummySystemMetrics(gcCount = 12, gcTimeMs = 150) // GC 增量 2次, 50ms

        // 1. GC_PAUSE
        val tagsGc = PerformanceMonitor.inferAttributionTags(
            context = baseContext,
            current = s2,
            previous = s1,
            gcDeltaCount = 2L,
            gcDeltaTimeMs = 50L,
            frameDurationMs = 80.0
        )
        assertTrue(tagsGc.contains("GC_PAUSE"))

        // 2. HIGH_CPU
        val highCpuMetrics = createDummySystemMetrics(procCpu = 85f)
        val tagsCpu = PerformanceMonitor.inferAttributionTags(
            context = baseContext,
            current = highCpuMetrics,
            previous = s1,
            gcDeltaCount = 0L,
            gcDeltaTimeMs = 0L,
            frameDurationMs = 80.0
        )
        assertTrue(tagsCpu.contains("HIGH_CPU"))

        // 3. CANVAS_INTERACTION & AI_OR_BACKGROUND_TASK
        val canvasContext = createDummyContext(
            selectedBlockId = "node_rect_1",
            recentActions = listOf("拖拽图元 (50ms前)"),
            runningTasks = listOf("导出素材 (EXPORT)")
        )
        val tagsCanvas = PerformanceMonitor.inferAttributionTags(
            context = canvasContext,
            current = s1,
            previous = s1,
            gcDeltaCount = 0L,
            gcDeltaTimeMs = 0L,
            frameDurationMs = 80.0
        )
        assertTrue(tagsCanvas.contains("CANVAS_INTERACTION"))
        assertTrue(tagsCanvas.contains("AI_OR_BACKGROUND_TASK"))

        // 4. UI_THREAD_STALL (无硬件异常时的 UI 卡顿)
        val normalMetrics = createDummySystemMetrics(procCpu = 10f, sysCpu = 15f)
        val tagsStall = PerformanceMonitor.inferAttributionTags(
            context = baseContext,
            current = normalMetrics,
            previous = normalMetrics,
            gcDeltaCount = 0L,
            gcDeltaTimeMs = 0L,
            frameDurationMs = 70.0
        )
        assertTrue(tagsStall.contains("UI_THREAD_STALL"))
    }

    @Test
    fun testParsePerfLogLineRoundTrip() {
        val now = 1700000000000L
        val event = PerformanceMonitor.processFrameInterval(
            deltaMs = 380.0,
            nowMs = now,
            contextProvider = {
                createDummyContext(
                    selectedBlockId = "box_1",
                    runningTasks = listOf("AI生成中")
                )
            },
            persistToDisk = false
        )
        assertNotNull(event)

        val logLine = "[2026-12-18 10:00:00.000] [PERF/${event.severity.name}] ${event.summary} | json={\"id\":\"${event.id}\",\"timestampMs\":${event.timestampMs},\"formattedTime\":\"${event.formattedTime}\",\"frameDurationMs\":380.0,\"estimatedFps\":2.63,\"consecutiveSlowFrames\":1,\"severity\":\"CRITICAL\",\"screen\":\"UI_STUDIO\",\"selectedBlockId\":\"box_1\",\"summary\":\"${event.summary}\"}"

        val parsed = PerformanceMonitor.parsePerfLogLine(logLine)
        assertNotNull(parsed)
        assertEquals(event.id, parsed.id)
        assertEquals(380.0, parsed.frameDurationMs)
        assertEquals(FrameDropSeverity.CRITICAL, parsed.severity)
        assertEquals("box_1", parsed.selectedBlockId)

        // 测试异常行
        assertNull(PerformanceMonitor.parsePerfLogLine("plain message without json"))
        assertNull(PerformanceMonitor.parsePerfLogLine("[PERF] something | json={invalid json}"))
    }

    @Test
    fun testDynamicThresholdConfiguration() {
        // 初始状态为默认配置 (20 FPS / 50.0ms)
        val initialConfig = PerformanceMonitor.thresholdConfig.value
        assertEquals(20, initialConfig.minFpsThreshold)
        assertEquals(50.0, initialConfig.maxFrameMsThreshold)

        // 40ms 单帧在默认 20 FPS (50.0ms) 下不构成掉帧
        val eventDefault = PerformanceMonitor.processFrameInterval(
            deltaMs = 40.0,
            nowMs = 1000L,
            contextProvider = { createDummyContext(activeViewId = "view_dyn_1") },
            persistToDisk = false
        )
        assertNull(eventDefault, "40ms 耗时在 20 FPS (50ms) 阈值下不构成掉帧")

        // 动态提升至 30 FPS (即 33.3ms)
        PerformanceMonitor.updateFpsThreshold(30)
        val config30Fps = PerformanceMonitor.thresholdConfig.value
        assertEquals(30, config30Fps.minFpsThreshold)
        assertEquals(33.3, config30Fps.maxFrameMsThreshold)

        // 在 30 FPS 下，40ms 耗时构成 MODERATE 掉帧
        val event30Fps = PerformanceMonitor.processFrameInterval(
            deltaMs = 40.0,
            nowMs = 5000L,
            contextProvider = { createDummyContext(activeViewId = "view_dyn_2") },
            persistToDisk = false
        )
        assertNotNull(event30Fps, "40ms 耗时在 30 FPS (33.3ms) 阈值下应当判定为掉帧")
        assertEquals(FrameDropSeverity.MODERATE, event30Fps.severity)

        // 通过 maxFrameMs 直接配置
        PerformanceMonitor.updateMaxFrameMsThreshold(25.0)
        val config25Ms = PerformanceMonitor.thresholdConfig.value
        assertEquals(25.0, config25Ms.maxFrameMsThreshold)
        assertEquals(40, config25Ms.minFpsThreshold)

        // 重置阈值
        PerformanceMonitor.resetThresholdConfig()
        val resetConfig = PerformanceMonitor.thresholdConfig.value
        assertEquals(20, resetConfig.minFpsThreshold)
        assertEquals(50.0, resetConfig.maxFrameMsThreshold)
    }

    @Test
    fun testFrameDropEventStackTraceSerialization() {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        val eventWithStack = FrameDropEvent(
            id = "drop_test_stack",
            timestampMs = 1700000000000L,
            formattedTime = "2026-12-19 12:00:00.000",
            frameDurationMs = 85.0,
            estimatedFps = 11.76,
            consecutiveSlowFrames = 1,
            severity = FrameDropSeverity.MODERATE,
            screen = "UI_STUDIO",
            stackTrace = listOf(
                "com.uiforge.Main.run(Main.kt:12)",
                "androidx.compose.ui.draw.draw(Draw.kt:45)"
            ),
            stackThreadName = "AWT-EventQueue-0",
            stackSampledDurationMs = 78.5
        )

        val encoded = json.encodeToString(FrameDropEvent.serializer(), eventWithStack)
        assertTrue(encoded.contains("stackTrace"))
        assertTrue(encoded.contains("AWT-EventQueue-0"))

        val decoded = json.decodeFromString(FrameDropEvent.serializer(), encoded)
        assertEquals(2, decoded.stackTrace.size)
        assertEquals("com.uiforge.Main.run(Main.kt:12)", decoded.stackTrace[0])
        assertEquals("AWT-EventQueue-0", decoded.stackThreadName)
        assertEquals(78.5, decoded.stackSampledDurationMs)

        // 验证旧版本无堆栈字段 JSON 的向后兼容反序列化
        val legacyJson = """
            {
                "id": "legacy_drop",
                "timestampMs": 1700000000000,
                "formattedTime": "2026-12-19 12:00:00.000",
                "frameDurationMs": 60.0,
                "estimatedFps": 16.6,
                "consecutiveSlowFrames": 1,
                "severity": "MODERATE",
                "screen": "UI_STUDIO"
            }
        """.trimIndent()

        val decodedLegacy = json.decodeFromString(FrameDropEvent.serializer(), legacyJson)
        assertEquals(emptyList<String>(), decodedLegacy.stackTrace)
        assertNull(decodedLegacy.stackThreadName)
        assertNull(decodedLegacy.stackSampledDurationMs)
    }
}
