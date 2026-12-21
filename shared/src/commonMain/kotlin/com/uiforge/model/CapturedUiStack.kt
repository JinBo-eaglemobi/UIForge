package com.uiforge.model

import kotlinx.serialization.Serializable

@Serializable
data class CapturedUiStack(
    val threadName: String,
    val durationMs: Double,
    val frames: List<String>,
    val capturedAtMs: Long
)
