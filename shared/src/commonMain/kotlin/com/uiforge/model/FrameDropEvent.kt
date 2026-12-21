package com.uiforge.model

import kotlinx.serialization.Serializable

@Serializable
data class FrameDropEvent(
    val id: String,
    val timestampMs: Long,
    val formattedTime: String,
    val frameDurationMs: Double,
    val estimatedFps: Double,
    val consecutiveSlowFrames: Int,
    val severity: FrameDropSeverity,
    val screen: String,
    val projectName: String? = null,
    val activeViewId: String? = null,
    val canvasScale: Float? = null,
    val selectedBlockId: String? = null,
    val activeDialogs: List<String> = emptyList(),
    val recentActions: List<String> = emptyList(),
    val runningTasks: List<String> = emptyList(),
    val studioBusyFlags: List<String> = emptyList(),
    val attributionTags: List<String> = emptyList(),
    val heapUsedMb: Double? = null,
    val heapMaxMb: Double? = null,
    val heapDeltaMb: Double? = null,
    val processCpuPercent: Float? = null,
    val systemCpuPercent: Float? = null,
    val activeThreads: Int? = null,
    val gcDeltaCount: Long = 0L,
    val gcDeltaTimeMs: Long = 0L,
    val summary: String = "",
    val stackTrace: List<String> = emptyList(),
    val stackThreadName: String? = null,
    val stackSampledDurationMs: Double? = null
)
