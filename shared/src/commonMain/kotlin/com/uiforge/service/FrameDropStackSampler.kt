package com.uiforge.service

import com.uiforge.model.CapturedUiStack

expect object FrameDropStackSampler {
    fun setEnabled(enabled: Boolean)
    fun installIfNeeded()
    fun updateSampleThresholdMs(thresholdMs: Double)
    fun markFrameTick()
    fun beginDispatchWindow(eventDesc: String? = null)
    fun endDispatchWindow()
    fun consumeRecentStackTrace(nowMs: Long, maxAgeMs: Long = 8_000L): CapturedUiStack?
}
