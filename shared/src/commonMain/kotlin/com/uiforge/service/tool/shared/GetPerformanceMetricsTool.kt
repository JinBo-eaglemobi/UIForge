package com.uiforge.service.tool.shared

import com.uiforge.model.FrameDropEvent
import com.uiforge.model.FrameDropSeverity
import com.uiforge.model.LivePerformanceSummary
import com.uiforge.model.SystemMetricsSnapshot
import com.uiforge.service.PerformanceMonitor
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import com.uiforge.utils.getLocalFileSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

/**
 * 获取应用运行性能与掉帧监控指标工具。
 *
 * 聚合返回实时 FPS、平均/P95/最大帧耗时、系统 CPU/内存/GC 快照序列、
 * 掉帧触发场景（含页面/视图/操作面包屑/后台任务/归因标签）及可选磁盘尾日志。
 */
class GetPerformanceMetricsTool(
    private val summaryProvider: () -> LivePerformanceSummary = { PerformanceMonitor.summary.value },
    private val frameDropsProvider: () -> List<FrameDropEvent> = { PerformanceMonitor.frameDrops.value },
    private val systemSamplesProvider: () -> List<SystemMetricsSnapshot> = { PerformanceMonitor.systemSamples.value },
    private val latestSystemSampleProvider: () -> SystemMetricsSnapshot? = { PerformanceMonitor.latestSystemSample.value },
    private val perfLogPathProvider: () -> String = { PerformanceMonitor.getPerfLogFilePath() },
    private val perfLogTailReader: suspend (maxLines: Int) -> List<String> = { PerformanceMonitor.readPerfLogTail(it) },
    private val statsResetter: () -> Unit = { PerformanceMonitor.resetStats() },
    private val fileSizeResolver: suspend (String) -> Long = { getLocalFileSize(it) }
) : ToolDefinition {

    override val name: String = "get_performance_metrics"

    override val description: String =
        "Get live application performance metrics: real-time FPS, avg/p95/max frame duration, system CPU/memory/GC snapshot history, auto-captured frame drop events (with page/view/breadcrumb/background tasks/attribution tags), and optional app_perf.log disk tail logs."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = false,
        idempotentHint = false
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("includeHistorySamples", buildJsonObject {
                put("type", "boolean")
                put("description", "Whether to include system CPU/memory/GC history samples (default true).")
            })
            put("sampleLimit", buildJsonObject {
                put("type", "integer")
                put("description", "Maximum number of history samples to return (default 20, max 120).")
            })
            put("includeFrameDrops", buildJsonObject {
                put("type", "boolean")
                put("description", "Whether to include captured frame drop events (default true).")
            })
            put("dropLimit", buildJsonObject {
                put("type", "integer")
                put("description", "Maximum number of frame drop events to return (default 20, max 200).")
            })
            put("minSeverity", buildJsonObject {
                put("type", "string")
                put("enum", buildJsonArray {
                    add("ALL")
                    add("MODERATE")
                    add("SEVERE")
                    add("CRITICAL")
                })
                put("description", "Minimum frame drop severity threshold to filter (ALL, MODERATE, SEVERE, CRITICAL; default ALL).")
            })
            put("minFrameMs", buildJsonObject {
                put("type", "number")
                put("description", "Optional minimum frame duration in milliseconds to filter drop events.")
            })
            put("includeDiskLogTail", buildJsonObject {
                put("type", "boolean")
                put("description", "Whether to include tail lines from app_perf.log on disk (default false).")
            })
            put("diskLogLines", buildJsonObject {
                put("type", "integer")
                put("description", "Number of disk log lines to read if includeDiskLogTail is true (default 40, max 200).")
            })
            put("resetStats", buildJsonObject {
                put("type", "boolean")
                put("description", "Whether to reset performance statistics after collecting the current snapshot (default false).")
            })
        })
    }

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult = withContext(Dispatchers.Default) {
        val minSeverityRaw = arguments["minSeverity"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase() ?: "ALL"
        val allowedSeverities = setOf("ALL", "MODERATE", "SEVERE", "CRITICAL")
        if (minSeverityRaw !in allowedSeverities) {
            return@withContext ToolResult.error(
                "Invalid minSeverity: '$minSeverityRaw'. Allowed values: ${allowedSeverities.joinToString(", ")}"
            )
        }

        onProgress?.invoke(0.2f, "Collecting performance metrics snapshot...")

        val summary = summaryProvider()
        val latestSystemSample = latestSystemSampleProvider()

        val includeHistorySamples = arguments["includeHistorySamples"]?.jsonPrimitive?.booleanOrNull ?: true
        val sampleLimit = (arguments["sampleLimit"]?.jsonPrimitive?.intOrNull ?: 20).coerceIn(1, 120)
        val historySamples = if (includeHistorySamples) {
            systemSamplesProvider().takeLast(sampleLimit)
        } else {
            emptyList()
        }

        val minFrameMs = arguments["minFrameMs"]?.jsonPrimitive?.doubleOrNull
        val includeFrameDrops = arguments["includeFrameDrops"]?.jsonPrimitive?.booleanOrNull ?: true
        val dropLimit = (arguments["dropLimit"]?.jsonPrimitive?.intOrNull ?: 20).coerceIn(1, 200)

        val filteredDrops = if (includeFrameDrops) {
            val allDrops = frameDropsProvider()
            val filtered = allDrops.filter { drop ->
                val severityMatches = when (minSeverityRaw) {
                    "ALL" -> true
                    "MODERATE" -> drop.severity.ordinal >= FrameDropSeverity.MODERATE.ordinal
                    "SEVERE" -> drop.severity.ordinal >= FrameDropSeverity.SEVERE.ordinal
                    "CRITICAL" -> drop.severity.ordinal >= FrameDropSeverity.CRITICAL.ordinal
                    else -> true
                }
                val frameMsMatches = if (minFrameMs != null) {
                    drop.frameDurationMs >= minFrameMs
                } else {
                    true
                }
                severityMatches && frameMsMatches
            }
            filtered.takeLast(dropLimit)
        } else {
            emptyList()
        }

        val includeDiskLogTail = arguments["includeDiskLogTail"]?.jsonPrimitive?.booleanOrNull ?: false
        val diskLogLines = (arguments["diskLogLines"]?.jsonPrimitive?.intOrNull ?: 40).coerceIn(1, 200)
        val diskLogTail = if (includeDiskLogTail) {
            try {
                perfLogTailReader(diskLogLines)
            } catch (_: Throwable) {
                emptyList()
            }
        } else {
            emptyList()
        }

        val perfLogPath = perfLogPathProvider()
        val perfLogSizeBytes = try {
            fileSizeResolver(perfLogPath)
        } catch (_: Throwable) {
            0L
        }

        val resetStats = arguments["resetStats"]?.jsonPrimitive?.booleanOrNull ?: false
        if (resetStats) {
            statsResetter()
        }

        val resultJson = buildJsonObject {
            put("summary", json.encodeToJsonElement(LivePerformanceSummary.serializer(), summary))
            put("latestSystemSample", latestSystemSample?.let { encodeSystemMetricsSnapshot(it) } ?: JsonNull)
            put("historySamples", buildJsonArray {
                historySamples.forEach { add(encodeSystemMetricsSnapshot(it)) }
            })
            put("frameDrops", buildJsonArray {
                filteredDrops.forEach { add(json.encodeToJsonElement(FrameDropEvent.serializer(), it)) }
            })
            put("perfLogPath", perfLogPath)
            put("perfLogSizeBytes", perfLogSizeBytes)
            put("diskLogTail", buildJsonArray {
                diskLogTail.forEach { add(JsonPrimitive(it)) }
            })
            if (resetStats) {
                put("statsReset", true)
            }
        }

        ToolResult.success(resultJson.toString())
    }

    private fun encodeSystemMetricsSnapshot(snapshot: SystemMetricsSnapshot): JsonObject = buildJsonObject {
        put("timestamp", snapshot.timestamp)
        put("activeThreads", snapshot.activeThreads)
        put("gcCount", snapshot.gcCount)
        put("gcTimeMs", snapshot.gcTimeMs)
        put("severityLevel", snapshot.severityLevel)
        put("processMemory", buildJsonObject {
            put("heapUsedBytes", snapshot.processMemory.heapUsedBytes)
            put("heapCommittedBytes", snapshot.processMemory.heapCommittedBytes)
            put("heapMaxBytes", snapshot.processMemory.heapMaxBytes)
            put("nonHeapUsedBytes", snapshot.processMemory.nonHeapUsedBytes)
            put("heapUsagePercent", snapshot.processMemory.heapUsagePercent)
        })
        put("systemMemory", buildJsonObject {
            put("totalPhysicalBytes", snapshot.systemMemory.totalPhysicalBytes)
            put("freePhysicalBytes", snapshot.systemMemory.freePhysicalBytes)
            put("usedPhysicalBytes", snapshot.systemMemory.usedPhysicalBytes)
            put("usagePercent", snapshot.systemMemory.usagePercent)
        })
        put("cpu", buildJsonObject {
            put("processCpuPercent", snapshot.cpu.processCpuPercent)
            put("systemCpuPercent", snapshot.cpu.systemCpuPercent)
            put("availableProcessors", snapshot.cpu.availableProcessors)
        })
    }
}
