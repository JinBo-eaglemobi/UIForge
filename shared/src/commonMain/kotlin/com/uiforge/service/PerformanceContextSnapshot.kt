package com.uiforge.service

data class PerformanceContextSnapshot(
    val screen: String,
    val projectName: String? = null,
    val activeViewId: String? = null,
    val canvasScale: Float? = null,
    val selectedBlockId: String? = null,
    val activeDialogs: List<String> = emptyList(),
    val recentActions: List<String> = emptyList(),
    val runningTasks: List<String> = emptyList(),
    val studioBusyFlags: List<String> = emptyList()
)
