package com.uiforge.service

import com.uiforge.formatTimestamp
import com.uiforge.getCurrentDate
import com.uiforge.getCurrentTimeMillis
import com.uiforge.model.FrameDropEvent
import com.uiforge.model.FrameDropSeverity
import com.uiforge.model.FrameDropThresholdConfig
import com.uiforge.model.LivePerformanceSummary
import com.uiforge.model.SystemMetricsSnapshot
import com.uiforge.utils.SecretRedactor
import com.uiforge.utils.appendToLocalFile
import com.uiforge.utils.deleteLocalFile
import com.uiforge.utils.getLocalFileLastModified
import com.uiforge.utils.getLocalFileSize
import com.uiforge.utils.getPlatformLogDirectory
import com.uiforge.utils.isFileExists
import com.uiforge.utils.listFilesInLocalDirectory
import com.uiforge.utils.readLocalFileTail
import com.uiforge.utils.renameLocalFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

object PerformanceMonitor {
    const val PERF_LOG_FILE_NAME = "app_perf.log"
    const val IDLE_WAKE_THRESHOLD_MS = 2_000.0
    const val MODERATE_FRAME_MS = 50.0
    const val SEVERE_FRAME_MS = 120.0
    const val CRITICAL_FRAME_MS = 350.0
    const val SLOW_STREAK_FRAME_MS = 34.0
    const val SLOW_STREAK_COUNT = 3
    const val SCENE_COOLDOWN_MS = 3_000L
    const val MAX_DROP_HISTORY = 200
    const val MAX_SAMPLE_HISTORY = 120

    private val jsonCodec = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _summary = MutableStateFlow(LivePerformanceSummary())
    val summary: StateFlow<LivePerformanceSummary> = _summary.asStateFlow()

    private val _monitorEnabled = MutableStateFlow(false)
    val monitorEnabled: StateFlow<Boolean> = _monitorEnabled.asStateFlow()

    fun setMonitorEnabled(enabled: Boolean) {
        val changed = _monitorEnabled.value != enabled
        _monitorEnabled.value = enabled
        if (changed && !enabled) {
            lastFrameNanos = 0L
            consecutiveSlowFrames = 0
        }
        FrameDropStackSampler.setEnabled(enabled)
    }

    private val _thresholdConfig = MutableStateFlow(FrameDropThresholdConfig())
    val thresholdConfig: StateFlow<FrameDropThresholdConfig> = _thresholdConfig.asStateFlow()

    fun updateThresholdConfig(config: FrameDropThresholdConfig) {
        _thresholdConfig.value = config
        FrameDropStackSampler.updateSampleThresholdMs(config.stackSampleThresholdMs)
    }

    fun updateFpsThreshold(minFps: Int, stackSampleThresholdMs: Double? = null) {
        updateThresholdConfig(FrameDropThresholdConfig.fromMinFps(minFps, stackSampleThresholdMs))
    }

    fun updateMaxFrameMsThreshold(maxFrameMs: Double, stackSampleThresholdMs: Double? = null) {
        updateThresholdConfig(FrameDropThresholdConfig.fromMaxFrameMs(maxFrameMs, stackSampleThresholdMs))
    }

    fun resetThresholdConfig() {
        updateThresholdConfig(FrameDropThresholdConfig())
    }

    private val _frameDrops = MutableStateFlow<List<FrameDropEvent>>(emptyList())
    val frameDrops: StateFlow<List<FrameDropEvent>> = _frameDrops.asStateFlow()

    private val _systemSamples = MutableStateFlow<List<SystemMetricsSnapshot>>(emptyList())
    val systemSamples: StateFlow<List<SystemMetricsSnapshot>> = _systemSamples.asStateFlow()

    private val _latestSystemSample = MutableStateFlow<SystemMetricsSnapshot?>(null)
    val latestSystemSample: StateFlow<SystemMetricsSnapshot?> = _latestSystemSample.asStateFlow()

    private var lastFrameNanos: Long = 0L
    private var consecutiveSlowFrames: Int = 0
    private var totalFrames: Long = 0L
    private var maxFrameMsInSession: Double = 0.0

    private var totalDropCount: Int = 0
    private var moderateDropCount: Int = 0
    private var severeDropCount: Int = 0
    private var criticalDropCount: Int = 0

    private val frameWindow = DoubleArray(128)
    private val scratchSortWindow = DoubleArray(128)
    private var windowWriteIndex = 0
    private var windowCount = 0
    private var lastSummaryUpdateMs: Long = 0L

    private var lastDropTimestampMs: Long = 0L
    private var lastDropSeverity: FrameDropSeverity? = null
    private var lastDropScreen: String? = null
    private var lastDropActiveViewId: String? = null
    private var lastDropSelectedBlockId: String? = null

    private var previousSystemSample: SystemMetricsSnapshot? = null
    private var eventIdCounter: Long = 0L

    private val logChannel = Channel<String>(Channel.UNLIMITED)
    private val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var justStarted = true

    init {
        monitorScope.launch {
            val buffer = StringBuilder()
            for (item in logChannel) {
                buffer.append(item)
                while (true) {
                    val next = logChannel.tryReceive().getOrNull() ?: break
                    buffer.append(next)
                }
                flushToDisk(buffer)
            }
        }
    }

    private suspend fun flushToDisk(buf: StringBuilder) {
        if (buf.isEmpty()) return
        val logDir = getPlatformLogDirectory()
        if (logDir.isNotEmpty()) {
            runCatching {
                checkAndRoll(logDir, PERF_LOG_FILE_NAME)
                appendToLocalFile("$logDir/$PERF_LOG_FILE_NAME", buf.toString())
                justStarted = false
            }
        }
        buf.clear()
    }

    private suspend fun checkAndRoll(logDir: String, fileName: String) {
        val filePath = "$logDir/$fileName"
        if (!isFileExists(filePath)) return

        val fileSize = getLocalFileSize(filePath)
        val lastModified = getLocalFileLastModified(filePath)
        val todayStr = getCurrentDate()
        val lastModifiedDateStr = formatTimestamp(lastModified, "yyyy-MM-dd")

        val needsRoll = fileSize > 5 * 1024 * 1024 ||
                lastModifiedDateStr != todayStr ||
                justStarted

        if (needsRoll) {
            val baseName = fileName.substringBeforeLast(".")
            val extension = fileName.substringAfterLast(".", "log")
            val dateSuffix = formatTimestamp(lastModified, "yyyy_MM_dd")

            var index = 1
            var rollPath = "$logDir/${baseName}-${dateSuffix}_${index}.${extension}"
            while (isFileExists(rollPath)) {
                index++
                rollPath = "$logDir/${baseName}-${dateSuffix}_${index}.${extension}"
            }

            renameLocalFile(filePath, rollPath)
            cleanupOldLogs(logDir, baseName, extension)
        }
    }

    private suspend fun cleanupOldLogs(logDir: String, baseFileName: String, extension: String) {
        val prefix = "$baseFileName-"
        val allFiles = listFilesInLocalDirectory(logDir)
        val rolledFiles = allFiles.filter {
            val fName = it.replace("\\", "/").substringAfterLast("/")
            fName.startsWith(prefix) && fName.endsWith(".$extension")
        }.map { it to getLocalFileLastModified(it) }
            .sortedByDescending { it.second }

        if (rolledFiles.size > 20) {
            for (i in 20 until rolledFiles.size) {
                deleteLocalFile(rolledFiles[i].first)
            }
        }
    }

    fun onFrameRendered(frameTimeNanos: Long) {
        val prevNanos = lastFrameNanos
        lastFrameNanos = frameTimeNanos
        if (_monitorEnabled.value) {
            FrameDropStackSampler.markFrameTick()
        }
        if (prevNanos <= 0L) return
        val deltaMs = (frameTimeNanos - prevNanos) / 1_000_000.0
        val nowMs = getCurrentTimeMillis()
        processFrameInterval(deltaMs, nowMs, requireMonitorEnabled = true)
    }

    internal fun processFrameInterval(
        deltaMs: Double,
        nowMs: Long,
        contextProvider: () -> PerformanceContextSnapshot = { PerformanceContextTracker.captureSnapshot(nowMs) },
        persistToDisk: Boolean = true,
        requireMonitorEnabled: Boolean = false
    ): FrameDropEvent? {
        if (deltaMs <= 0.0 || deltaMs >= IDLE_WAKE_THRESHOLD_MS) {
            consecutiveSlowFrames = 0
            return null
        }

        if (requireMonitorEnabled && !_monitorEnabled.value) {
            totalFrames++
            if (deltaMs > maxFrameMsInSession) {
                maxFrameMsInSession = deltaMs
            }

            frameWindow[windowWriteIndex] = deltaMs
            windowWriteIndex = (windowWriteIndex + 1) % 128
            if (windowCount < 128) {
                windowCount++
            }

            if ((nowMs - lastSummaryUpdateMs) >= 500L || totalFrames <= 1L) {
                lastSummaryUpdateMs = nowMs
                val currentCount = windowCount
                var sumMs = 0.0
                var maxInWindow = 0.0
                for (i in 0 until currentCount) {
                    val v = frameWindow[i]
                    sumMs += v
                    if (v > maxInWindow) maxInWindow = v
                }
                val avgFrameMs = if (currentCount > 0) sumMs / currentCount else 0.0
                val currentFps = if (avgFrameMs > 0.0) minOf(120, (1000.0 / avgFrameMs).roundToInt()) else 0

                _summary.value = _summary.value.copy(
                    currentFps = currentFps,
                    avgFrameMs = avgFrameMs,
                    maxFrameMsInWindow = maxInWindow,
                    maxFrameMsInSession = maxFrameMsInSession,
                    totalFrames = totalFrames,
                    lastUpdatedMs = nowMs
                )
            }
            return null
        }

        totalFrames++
        if (deltaMs > maxFrameMsInSession) {
            maxFrameMsInSession = deltaMs
        }

        frameWindow[windowWriteIndex] = deltaMs
        windowWriteIndex = (windowWriteIndex + 1) % 128
        if (windowCount < 128) {
            windowCount++
        }

        val config = _thresholdConfig.value
        if (deltaMs >= config.slowStreakFrameMs) {
            consecutiveSlowFrames++
        } else {
            consecutiveSlowFrames = 0
        }

        val severity: FrameDropSeverity? = when {
            deltaMs >= config.criticalFrameMs -> FrameDropSeverity.CRITICAL
            deltaMs >= config.severeFrameMs || consecutiveSlowFrames >= config.slowStreakCount -> FrameDropSeverity.SEVERE
            deltaMs >= config.maxFrameMsThreshold -> FrameDropSeverity.MODERATE
            else -> null
        }

        val shouldRecomputeSummary = severity != null || (nowMs - lastSummaryUpdateMs) >= 500L || totalFrames <= 1L
        if (shouldRecomputeSummary) {
            lastSummaryUpdateMs = nowMs
            val currentCount = windowCount
            var sumMs = 0.0
            var maxInWindow = 0.0
            for (i in 0 until currentCount) {
                val v = frameWindow[i]
                sumMs += v
                if (v > maxInWindow) maxInWindow = v
                scratchSortWindow[i] = v
            }
            val avgFrameMs = if (currentCount > 0) sumMs / currentCount else 0.0
            scratchSortWindow.sort(0, currentCount)
            val p95Idx = if (currentCount > 0) ((currentCount * 0.95).toInt()).coerceIn(0, currentCount - 1) else 0
            val p95FrameMs = if (currentCount > 0) scratchSortWindow[p95Idx] else 0.0
            val currentFps = if (avgFrameMs > 0.0) minOf(120, (1000.0 / avgFrameMs).roundToInt()) else 0

            val severityValue = severity
            if (severityValue == null) {
                _summary.value = LivePerformanceSummary(
                    currentFps = currentFps,
                    avgFrameMs = avgFrameMs,
                    p95FrameMs = p95FrameMs,
                    maxFrameMsInWindow = maxInWindow,
                    maxFrameMsInSession = maxFrameMsInSession,
                    totalFrames = totalFrames,
                    totalDropCount = totalDropCount,
                    moderateDropCount = moderateDropCount,
                    severeDropCount = severeDropCount,
                    criticalDropCount = criticalDropCount,
                    lastUpdatedMs = nowMs
                )
                return null
            }

            val context = contextProvider()

            val isSameScene = (context.screen == lastDropScreen &&
                    context.activeViewId == lastDropActiveViewId &&
                    context.selectedBlockId == lastDropSelectedBlockId)
            val isCooldown = (nowMs - lastDropTimestampMs) < SCENE_COOLDOWN_MS
            val isSeverityUpgraded = lastDropSeverity == null || severityValue.ordinal > lastDropSeverity!!.ordinal

            if (isSameScene && isCooldown && !isSeverityUpgraded) {
                _summary.value = LivePerformanceSummary(
                    currentFps = currentFps,
                    avgFrameMs = avgFrameMs,
                    p95FrameMs = p95FrameMs,
                    maxFrameMsInWindow = maxInWindow,
                    maxFrameMsInSession = maxFrameMsInSession,
                    totalFrames = totalFrames,
                    totalDropCount = totalDropCount,
                    moderateDropCount = moderateDropCount,
                    severeDropCount = severeDropCount,
                    criticalDropCount = criticalDropCount,
                    lastUpdatedMs = nowMs
                )
                return null
            }

            lastDropTimestampMs = nowMs
            lastDropSeverity = severityValue
            lastDropScreen = context.screen
            lastDropActiveViewId = context.activeViewId
            lastDropSelectedBlockId = context.selectedBlockId

            totalDropCount++
            when (severityValue) {
                FrameDropSeverity.MODERATE -> moderateDropCount++
                FrameDropSeverity.SEVERE -> severeDropCount++
                FrameDropSeverity.CRITICAL -> criticalDropCount++
            }

            _summary.value = LivePerformanceSummary(
                currentFps = currentFps,
                avgFrameMs = avgFrameMs,
                p95FrameMs = p95FrameMs,
                maxFrameMsInWindow = maxInWindow,
                maxFrameMsInSession = maxFrameMsInSession,
                totalFrames = totalFrames,
                totalDropCount = totalDropCount,
                moderateDropCount = moderateDropCount,
                severeDropCount = severeDropCount,
                criticalDropCount = criticalDropCount,
                lastUpdatedMs = nowMs
            )

            return buildAndPersistDropEvent(
                deltaMs = deltaMs,
                nowMs = nowMs,
                severity = severityValue,
                context = context,
                persistToDisk = persistToDisk
            )
        }
        return null
    }

    private fun buildAndPersistDropEvent(
        deltaMs: Double,
        nowMs: Long,
        severity: FrameDropSeverity,
        context: PerformanceContextSnapshot,
        persistToDisk: Boolean
    ): FrameDropEvent {

        val curSample = _latestSystemSample.value
        val prevSample = previousSystemSample
        val gcDeltaCount = if (curSample != null && prevSample != null) {
            (curSample.gcCount - prevSample.gcCount).coerceAtLeast(0L)
        } else 0L
        val gcDeltaTimeMs = if (curSample != null && prevSample != null) {
            (curSample.gcTimeMs - prevSample.gcTimeMs).coerceAtLeast(0L)
        } else 0L
        val heapUsedMb = curSample?.let { it.processMemory.heapUsedBytes / (1024.0 * 1024.0) }
        val heapMaxMb = curSample?.let { it.processMemory.heapMaxBytes / (1024.0 * 1024.0) }
        val heapDeltaMb = if (curSample != null && prevSample != null) {
            (curSample.processMemory.heapUsedBytes - prevSample.processMemory.heapUsedBytes) / (1024.0 * 1024.0)
        } else null
        val processCpuPercent = curSample?.cpu?.processCpuPercent
        val systemCpuPercent = curSample?.cpu?.systemCpuPercent
        val activeThreads = curSample?.activeThreads

        val tags = inferAttributionTags(
            context = context,
            current = curSample,
            previous = prevSample,
            gcDeltaCount = gcDeltaCount,
            gcDeltaTimeMs = gcDeltaTimeMs,
            frameDurationMs = deltaMs
        )

        eventIdCounter++
        val id = "drop_${nowMs}_${eventIdCounter}"
        val formattedTime = formatTimestamp(nowMs, "yyyy-MM-dd HH:mm:ss.SSS")
        val estimatedFps = if (deltaMs > 0.0) (1000.0 / deltaMs) else 0.0
        val summaryText = "[${severity.name}] ${deltaMs.roundToInt()}ms 掉帧 (${context.screen}, 慢帧连续${consecutiveSlowFrames}次)"

        val capturedStack = FrameDropStackSampler.consumeRecentStackTrace(nowMs)
        val sanitizedStackTrace = capturedStack?.frames?.map { SecretRedactor.redact(it) } ?: emptyList()
        val stackThreadName = capturedStack?.threadName
        val stackSampledDurationMs = capturedStack?.durationMs

        val event = FrameDropEvent(
            id = id,
            timestampMs = nowMs,
            formattedTime = formattedTime,
            frameDurationMs = deltaMs,
            estimatedFps = estimatedFps,
            consecutiveSlowFrames = consecutiveSlowFrames,
            severity = severity,
            screen = context.screen,
            projectName = context.projectName,
            activeViewId = context.activeViewId,
            canvasScale = context.canvasScale,
            selectedBlockId = context.selectedBlockId,
            activeDialogs = context.activeDialogs,
            recentActions = context.recentActions,
            runningTasks = context.runningTasks,
            studioBusyFlags = context.studioBusyFlags,
            attributionTags = tags,
            heapUsedMb = heapUsedMb,
            heapMaxMb = heapMaxMb,
            heapDeltaMb = heapDeltaMb,
            processCpuPercent = processCpuPercent,
            systemCpuPercent = systemCpuPercent,
            activeThreads = activeThreads,
            gcDeltaCount = gcDeltaCount,
            gcDeltaTimeMs = gcDeltaTimeMs,
            summary = summaryText,
            stackTrace = sanitizedStackTrace,
            stackThreadName = stackThreadName,
            stackSampledDurationMs = stackSampledDurationMs
        )

        _frameDrops.update { list -> (listOf(event) + list).take(MAX_DROP_HISTORY) }

        if (persistToDisk) {
            val jsonStr = jsonCodec.encodeToString(FrameDropEvent.serializer(), event)
            val rawLine = "[$formattedTime] [PERF/${severity.name}] $summaryText | json=$jsonStr"
            val redactedLine = SecretRedactor.redact(rawLine) + "\n"
            logChannel.trySend(redactedLine)
        }

        return event
    }

    fun inferAttributionTags(
        context: PerformanceContextSnapshot,
        current: SystemMetricsSnapshot?,
        previous: SystemMetricsSnapshot?,
        gcDeltaCount: Long,
        gcDeltaTimeMs: Long,
        frameDurationMs: Double
    ): List<String> {
        val tags = mutableListOf<String>()

        if (gcDeltaCount > 0L || gcDeltaTimeMs > 0L) {
            tags.add("GC_PAUSE")
        }

        val heapUsage = current?.processMemory?.heapUsagePercent ?: 0f
        val heapDeltaMb = if (current != null && previous != null) {
            (current.processMemory.heapUsedBytes - previous.processMemory.heapUsedBytes) / (1024.0 * 1024.0)
        } else 0.0
        if (heapUsage >= 85f || current?.severityLevel == 2 || heapDeltaMb > 50.0) {
            tags.add("MEMORY_PRESSURE")
        }

        val procCpu = current?.cpu?.processCpuPercent ?: 0f
        val sysCpu = current?.cpu?.systemCpuPercent ?: 0f
        if (procCpu >= 80f || sysCpu >= 90f) {
            tags.add("HIGH_CPU")
        }

        val isCanvasAction = context.selectedBlockId != null ||
                (context.canvasScale != null && context.canvasScale != 1.0f) ||
                context.recentActions.any { action ->
                    action.contains("canvas", ignoreCase = true) ||
                            action.contains("drag", ignoreCase = true) ||
                            action.contains("scale", ignoreCase = true) ||
                            action.contains("画布", ignoreCase = true) ||
                            action.contains("拖拽", ignoreCase = true)
                }
        if (isCanvasAction) {
            tags.add("CANVAS_INTERACTION")
        }

        if (context.runningTasks.isNotEmpty() || context.studioBusyFlags.isNotEmpty()) {
            tags.add("AI_OR_BACKGROUND_TASK")
        }

        if (!tags.contains("GC_PAUSE") && !tags.contains("HIGH_CPU") && !tags.contains("MEMORY_PRESSURE")) {
            tags.add("UI_THREAD_STALL")
        }

        return tags
    }

    fun recordSystemSample(snapshot: SystemMetricsSnapshot) {
        previousSystemSample = _latestSystemSample.value
        _latestSystemSample.value = snapshot
        _systemSamples.update { list -> (list + snapshot).takeLast(MAX_SAMPLE_HISTORY) }
    }

    fun getPerfLogFilePath(): String {
        val dir = getPlatformLogDirectory()
        return if (dir.isNotEmpty()) "$dir/$PERF_LOG_FILE_NAME" else PERF_LOG_FILE_NAME
    }

    suspend fun readPerfLogTail(maxLines: Int = 50): List<String> {
        val path = getPerfLogFilePath()
        val tail = readLocalFileTail(path, maxLines) ?: return emptyList()
        return tail.lines().filter { it.isNotBlank() }
    }

    suspend fun clearPerfLogs(): Boolean {
        _frameDrops.value = emptyList()
        totalDropCount = 0
        moderateDropCount = 0
        severeDropCount = 0
        criticalDropCount = 0
        lastDropTimestampMs = 0L
        lastDropSeverity = null
        lastDropScreen = null
        lastDropActiveViewId = null
        lastDropSelectedBlockId = null
        _summary.update { cur ->
            cur.copy(
                totalDropCount = 0,
                moderateDropCount = 0,
                severeDropCount = 0,
                criticalDropCount = 0
            )
        }
        val path = getPerfLogFilePath()
        return if (isFileExists(path)) {
            deleteLocalFile(path)
        } else {
            true
        }
    }

    fun resetStats() {
        lastFrameNanos = 0L
        lastSummaryUpdateMs = 0L
        consecutiveSlowFrames = 0
        totalFrames = 0L
        maxFrameMsInSession = 0.0
        totalDropCount = 0
        moderateDropCount = 0
        severeDropCount = 0
        criticalDropCount = 0
        windowWriteIndex = 0
        windowCount = 0
        for (i in frameWindow.indices) {
            frameWindow[i] = 0.0
        }
        lastDropTimestampMs = 0L
        lastDropSeverity = null
        lastDropScreen = null
        lastDropActiveViewId = null
        lastDropSelectedBlockId = null
        previousSystemSample = null
        eventIdCounter = 0L

        _summary.value = LivePerformanceSummary()
        _frameDrops.value = emptyList()
        _systemSamples.value = emptyList()
        _latestSystemSample.value = null
        resetThresholdConfig()
    }

    fun parsePerfLogLine(line: String): FrameDropEvent? {
        val jsonMarker = "| json="
        val idx = line.indexOf(jsonMarker)
        if (idx < 0) return null
        val jsonStr = line.substring(idx + jsonMarker.length).trim()
        if (jsonStr.isEmpty()) return null
        return runCatching {
            jsonCodec.decodeFromString(FrameDropEvent.serializer(), jsonStr)
        }.getOrNull()
    }
}
