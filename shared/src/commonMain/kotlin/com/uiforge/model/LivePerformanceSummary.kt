package com.uiforge.model

import kotlinx.serialization.Serializable

@Serializable
data class LivePerformanceSummary(
    val currentFps: Int = 0,
    val avgFrameMs: Double = 0.0,
    val p95FrameMs: Double = 0.0,
    val maxFrameMsInWindow: Double = 0.0,
    val maxFrameMsInSession: Double = 0.0,
    val totalFrames: Long = 0L,
    val totalDropCount: Int = 0,
    val moderateDropCount: Int = 0,
    val severeDropCount: Int = 0,
    val criticalDropCount: Int = 0,
    val lastUpdatedMs: Long = 0L
)
