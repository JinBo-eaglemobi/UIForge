package com.uiforge.service.tool.shared

import com.uiforge.model.*
import com.uiforge.service.tool.ToolContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GetPerformanceMetricsToolTest {

    private fun createSampleSystemSnapshot(ts: Long = 1000L): SystemMetricsSnapshot {
        return SystemMetricsSnapshot(
            processMemory = ProcessMemoryMetrics(
                heapUsedBytes = 100_000_000L,
                heapCommittedBytes = 200_000_000L,
                heapMaxBytes = 500_000_000L,
                nonHeapUsedBytes = 50_000_000L
            ),
            systemMemory = SystemMemoryMetrics(
                totalPhysicalBytes = 16_000_000_000L,
                freePhysicalBytes = 8_000_000_000L,
                usedPhysicalBytes = 8_000_000_000L
            ),
            cpu = CpuMetrics(
                processCpuPercent = 15.0f,
                systemCpuPercent = 30.0f,
                availableProcessors = 8
            ),
            activeThreads = 16,
            gcCount = 3L,
            gcTimeMs = 45L,
            timestamp = ts
        )
    }

    private fun createDropEvent(
        id: String,
        severity: FrameDropSeverity,
        durationMs: Double
    ): FrameDropEvent {
        return FrameDropEvent(
            id = id,
            timestampMs = 123456789L,
            formattedTime = "12:00:00.123",
            frameDurationMs = durationMs,
            estimatedFps = 1000.0 / durationMs,
            consecutiveSlowFrames = 1,
            severity = severity,
            screen = "UI_STUDIO",
            projectName = "TestProject",
            activeViewId = "view_1",
            attributionTags = listOf("CanvasDraw", "GcPause"),
            recentActions = listOf("DragBlock", "SelectView")
        )
    }

    @Test
    fun testInputSchemaDefinition() {
        val tool = GetPerformanceMetricsTool()
        assertEquals("get_performance_metrics", tool.name)
        assertTrue(tool.description.isNotBlank())

        val schema = tool.inputSchema
        val properties = schema["properties"]?.jsonObject
        assertNotNull(properties, "properties should exist in inputSchema")

        assertNotNull(properties["includeHistorySamples"])
        assertNotNull(properties["sampleLimit"])
        assertNotNull(properties["includeFrameDrops"])
        assertNotNull(properties["dropLimit"])
        assertNotNull(properties["minFrameMs"])
        assertNotNull(properties["includeDiskLogTail"])
        assertNotNull(properties["diskLogLines"])
        assertNotNull(properties["resetStats"])

        val minSeverity = properties["minSeverity"]?.jsonObject
        assertNotNull(minSeverity)
        val enums = minSeverity["enum"]?.jsonArray?.map { it.jsonPrimitive.content }
        assertEquals(listOf("ALL", "MODERATE", "SEVERE", "CRITICAL"), enums)
    }

    @Test
    fun testValidExecutionReturnsStructuredJson() = runTest {
        val dummySummary = LivePerformanceSummary(
            currentFps = 58,
            avgFrameMs = 17.2,
            p95FrameMs = 21.0,
            maxFrameMsInWindow = 35.0,
            maxFrameMsInSession = 80.0,
            totalFrames = 1000L,
            totalDropCount = 2,
            moderateDropCount = 1,
            severeDropCount = 1,
            criticalDropCount = 0
        )
        val dummyLatest = createSampleSystemSnapshot(2000L)
        val dummyDrops = listOf(
            createDropEvent("drop-1", FrameDropSeverity.MODERATE, 35.0),
            createDropEvent("drop-2", FrameDropSeverity.SEVERE, 75.0)
        )

        val tool = GetPerformanceMetricsTool(
            summaryProvider = { dummySummary },
            frameDropsProvider = { dummyDrops },
            systemSamplesProvider = { listOf(createSampleSystemSnapshot(1000L), dummyLatest) },
            latestSystemSampleProvider = { dummyLatest },
            perfLogPathProvider = { "/tmp/app_perf.log" },
            perfLogTailReader = { listOf("[INFO] test log line") },
            statsResetter = {},
            fileSizeResolver = { 1024L }
        )

        val result = tool.execute(buildJsonObject {})
        assertFalse(result.isError)

        val textContent = result.content.filterIsInstance<ToolContent.Text>().firstOrNull()
        assertNotNull(textContent)

        val json = Json.parseToJsonElement(textContent.text).jsonObject
        assertTrue(json.containsKey("summary"))
        assertEquals(58, json["summary"]?.jsonObject?.get("currentFps")?.jsonPrimitive?.int)

        assertTrue(json.containsKey("latestSystemSample"))
        assertEquals(16, json["latestSystemSample"]?.jsonObject?.get("activeThreads")?.jsonPrimitive?.int)

        assertTrue(json.containsKey("historySamples"))
        assertEquals(2, json["historySamples"]?.jsonArray?.size)

        assertTrue(json.containsKey("frameDrops"))
        assertEquals(2, json["frameDrops"]?.jsonArray?.size)

        assertEquals("/tmp/app_perf.log", json["perfLogPath"]?.jsonPrimitive?.content)
        assertEquals(1024L, json["perfLogSizeBytes"]?.jsonPrimitive?.long)
        assertEquals(0, json["diskLogTail"]?.jsonArray?.size) // default false
    }

    @Test
    fun testMinSeverityAndMinFrameMsFiltering() = runTest {
        val drops = listOf(
            createDropEvent("drop-mod", FrameDropSeverity.MODERATE, 35.0),
            createDropEvent("drop-sev", FrameDropSeverity.SEVERE, 70.0),
            createDropEvent("drop-crit", FrameDropSeverity.CRITICAL, 150.0)
        )

        val tool = GetPerformanceMetricsTool(
            frameDropsProvider = { drops },
            latestSystemSampleProvider = { null },
            systemSamplesProvider = { emptyList() },
            perfLogPathProvider = { "" },
            fileSizeResolver = { 0L }
        )

        // Filter by minSeverity = SEVERE (should match SEVERE and CRITICAL)
        val resultSevere = tool.execute(buildJsonObject {
            put("minSeverity", "SEVERE")
        })
        val jsonSevere = Json.parseToJsonElement(resultSevere.content.filterIsInstance<ToolContent.Text>().first().text).jsonObject
        val dropArraySevere = jsonSevere["frameDrops"]?.jsonArray
        assertNotNull(dropArraySevere)
        assertEquals(2, dropArraySevere.size)
        assertEquals("drop-sev", dropArraySevere[0].jsonObject["id"]?.jsonPrimitive?.content)
        assertEquals("drop-crit", dropArraySevere[1].jsonObject["id"]?.jsonPrimitive?.content)

        // Filter by minSeverity = CRITICAL
        val resultCrit = tool.execute(buildJsonObject {
            put("minSeverity", "CRITICAL")
        })
        val jsonCrit = Json.parseToJsonElement(resultCrit.content.filterIsInstance<ToolContent.Text>().first().text).jsonObject
        val dropArrayCrit = jsonCrit["frameDrops"]?.jsonArray
        assertNotNull(dropArrayCrit)
        assertEquals(1, dropArrayCrit.size)
        assertEquals("drop-crit", dropArrayCrit[0].jsonObject["id"]?.jsonPrimitive?.content)

        // Filter by minFrameMs = 50.0 (drops with frameDurationMs >= 50.0)
        val resultFrameMs = tool.execute(buildJsonObject {
            put("minFrameMs", 50.0)
        })
        val jsonFrameMs = Json.parseToJsonElement(resultFrameMs.content.filterIsInstance<ToolContent.Text>().first().text).jsonObject
        val dropArrayFrameMs = jsonFrameMs["frameDrops"]?.jsonArray
        assertNotNull(dropArrayFrameMs)
        assertEquals(2, dropArrayFrameMs.size)

        // Combined: minSeverity = SEVERE and minFrameMs = 100.0
        val resultCombined = tool.execute(buildJsonObject {
            put("minSeverity", "SEVERE")
            put("minFrameMs", 100.0)
        })
        val jsonCombined = Json.parseToJsonElement(resultCombined.content.filterIsInstance<ToolContent.Text>().first().text).jsonObject
        val dropArrayCombined = jsonCombined["frameDrops"]?.jsonArray
        assertNotNull(dropArrayCombined)
        assertEquals(1, dropArrayCombined.size)
        assertEquals("drop-crit", dropArrayCombined[0].jsonObject["id"]?.jsonPrimitive?.content)
    }

    @Test
    fun testInvalidMinSeverityReturnsError() = runTest {
        val tool = GetPerformanceMetricsTool()
        val result = tool.execute(buildJsonObject {
            put("minSeverity", "INVALID_LEVEL")
        })
        assertTrue(result.isError)
        val text = result.content.filterIsInstance<ToolContent.Text>().firstOrNull()?.text.orEmpty()
        assertTrue(text.contains("Invalid minSeverity: 'INVALID_LEVEL'"))
    }

    @Test
    fun testResetStatsTriggered() = runTest {
        var resetCalled = false
        val tool = GetPerformanceMetricsTool(
            statsResetter = { resetCalled = true },
            fileSizeResolver = { 0L }
        )

        val result = tool.execute(buildJsonObject {
            put("resetStats", true)
        })
        assertFalse(result.isError)
        assertTrue(resetCalled, "resetStats=true should trigger statsResetter")

        val json = Json.parseToJsonElement(result.content.filterIsInstance<ToolContent.Text>().first().text).jsonObject
        assertEquals(true, json["statsReset"]?.jsonPrimitive?.boolean)
    }

    @Test
    fun testIncludeDiskLogTail() = runTest {
        var requestedLines = 0
        val tool = GetPerformanceMetricsTool(
            perfLogTailReader = { lines ->
                requestedLines = lines
                listOf("line 1", "line 2", "line 3")
            },
            fileSizeResolver = { 512L }
        )

        val result = tool.execute(buildJsonObject {
            put("includeDiskLogTail", true)
            put("diskLogLines", 15)
        })
        assertFalse(result.isError)
        assertEquals(15, requestedLines)

        val json = Json.parseToJsonElement(result.content.filterIsInstance<ToolContent.Text>().first().text).jsonObject
        val tailArray = json["diskLogTail"]?.jsonArray
        assertNotNull(tailArray)
        assertEquals(3, tailArray.size)
        assertEquals("line 1", tailArray[0].jsonPrimitive.content)
    }
}
