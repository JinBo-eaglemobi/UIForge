package com.uiforge.model

import kotlinx.serialization.Serializable
import kotlin.math.round
import kotlin.math.roundToInt

@Serializable
data class FrameDropThresholdConfig(
    val minFpsThreshold: Int = 20,
    val maxFrameMsThreshold: Double = 50.0,
    val severeFrameMs: Double = 120.0,
    val criticalFrameMs: Double = 350.0,
    val slowStreakFrameMs: Double = 34.0,
    val slowStreakCount: Int = 3,
    val stackSampleThresholdMs: Double = 50.0
) {
    companion object {
        const val KEY_FRAME_DROP_MIN_FPS = "PERF_FRAME_DROP_MIN_FPS"
        const val KEY_FRAME_DROP_MAX_MS = "PERF_FRAME_DROP_MAX_MS"
        const val KEY_STACK_SAMPLE_THRESHOLD_MS = "PERF_STACK_SAMPLE_THRESHOLD_MS"

        fun fpsToFrameMs(fps: Int): Double {
            val safeFps = fps.coerceIn(5, 120)
            return round((1000.0 / safeFps) * 10.0) / 10.0
        }

        fun frameMsToFps(ms: Double): Int {
            val safeMs = ms.coerceIn(8.3, 1000.0)
            return (1000.0 / safeMs).roundToInt().coerceIn(1, 120)
        }

        fun fromMinFps(minFps: Int, stackSampleThresholdMs: Double? = null): FrameDropThresholdConfig {
            val safeFps = minFps.coerceIn(5, 120)
            val moderateMs = fpsToFrameMs(safeFps)
            val severeMs = maxOf(moderateMs * 2.2, 120.0).coerceAtLeast(moderateMs + 20.0)
            val criticalMs = maxOf(moderateMs * 5.0, 350.0).coerceAtLeast(severeMs + 50.0)
            val streakMs = (moderateMs * 0.72).coerceIn(16.7, moderateMs)
            val sampleMs = (stackSampleThresholdMs ?: moderateMs).coerceIn(16.0, 500.0)

            return FrameDropThresholdConfig(
                minFpsThreshold = safeFps,
                maxFrameMsThreshold = moderateMs,
                severeFrameMs = severeMs,
                criticalFrameMs = criticalMs,
                slowStreakFrameMs = streakMs,
                slowStreakCount = 3,
                stackSampleThresholdMs = sampleMs
            )
        }

        fun fromMaxFrameMs(maxFrameMs: Double, stackSampleThresholdMs: Double? = null): FrameDropThresholdConfig {
            val moderateMs = round(maxFrameMs.coerceIn(8.3, 1000.0) * 10.0) / 10.0
            val minFps = frameMsToFps(moderateMs)
            val severeMs = maxOf(moderateMs * 2.2, 120.0).coerceAtLeast(moderateMs + 20.0)
            val criticalMs = maxOf(moderateMs * 5.0, 350.0).coerceAtLeast(severeMs + 50.0)
            val streakMs = (moderateMs * 0.72).coerceIn(16.7, moderateMs)
            val sampleMs = (stackSampleThresholdMs ?: moderateMs).coerceIn(16.0, 500.0)

            return FrameDropThresholdConfig(
                minFpsThreshold = minFps,
                maxFrameMsThreshold = moderateMs,
                severeFrameMs = severeMs,
                criticalFrameMs = criticalMs,
                slowStreakFrameMs = streakMs,
                slowStreakCount = 3,
                stackSampleThresholdMs = sampleMs
            )
        }
    }
}
