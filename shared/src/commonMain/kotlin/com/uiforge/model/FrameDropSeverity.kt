package com.uiforge.model

import kotlinx.serialization.Serializable

@Serializable
enum class FrameDropSeverity {
    MODERATE,
    SEVERE,
    CRITICAL
}
