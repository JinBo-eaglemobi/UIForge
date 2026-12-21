package com.uiforge.service

import com.uiforge.model.CapturedUiStack

actual object FrameDropStackSampler {
    actual fun setEnabled(enabled: Boolean) {}
    actual fun installIfNeeded() {}
    actual fun updateSampleThresholdMs(thresholdMs: Double) {}
    actual fun markFrameTick() {}
    actual fun beginDispatchWindow(eventDesc: String?) {}
    actual fun endDispatchWindow() {}
    actual fun consumeRecentStackTrace(nowMs: Long, maxAgeMs: Long): CapturedUiStack? = null
}
