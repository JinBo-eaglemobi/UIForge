package com.uiforge.service

import com.uiforge.getCurrentTimeMillis
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.model.app.BackgroundTaskStatus
import com.uiforge.service.mcp.McpUiActionPipeline
import com.uiforge.service.mcp.UiRoadmapRegistry
import kotlin.concurrent.Volatile

object PerformanceContextTracker {
    private const val BREADCRUMB_CAPACITY = 8

    private data class Breadcrumb(
        val action: String,
        val timestampMs: Long
    )

    private val breadcrumbBuffer = arrayOfNulls<Breadcrumb>(BREADCRUMB_CAPACITY)

    @Volatile
    private var breadcrumbWriteIndex = 0

    @Volatile
    private var breadcrumbCount = 0

    @Volatile
    private var trackedScreen: String? = null

    @Volatile
    private var trackedDialogs: List<String> = emptyList()

    fun updateScreen(screenName: String) {
        trackedScreen = screenName
    }

    fun updateActiveDialogs(dialogs: List<String>) {
        trackedDialogs = dialogs
    }

    fun recordAction(action: String) {
        val now = getCurrentTimeMillis()
        val idx = breadcrumbWriteIndex
        breadcrumbBuffer[idx] = Breadcrumb(action, now)
        breadcrumbWriteIndex = (idx + 1) % BREADCRUMB_CAPACITY
        if (breadcrumbCount < BREADCRUMB_CAPACITY) {
            breadcrumbCount++
        }
    }

    fun clearForTest() {
        trackedScreen = null
        trackedDialogs = emptyList()
        breadcrumbWriteIndex = 0
        breadcrumbCount = 0
        for (i in 0 until BREADCRUMB_CAPACITY) {
            breadcrumbBuffer[i] = null
        }
    }

    fun captureSnapshot(nowMs: Long = getCurrentTimeMillis()): PerformanceContextSnapshot {
        val screen = trackedScreen ?: runCatching {
            UiRoadmapRegistry.currentScreen.value.name
        }.getOrDefault("UNKNOWN")

        val dialogs = if (trackedDialogs.isNotEmpty()) {
            trackedDialogs
        } else {
            runCatching {
                UiRoadmapRegistry.activeDialogs.value.map { it.title.ifBlank { it.id } }
            }.getOrDefault(emptyList())
        }

        val isAiExecuting = runCatching {
            UiRoadmapRegistry.isAiExecuting.value
        }.getOrDefault(false)

        val studioVm = runCatching {
            McpUiActionPipeline.getActiveUiStudioViewModel()
        }.getOrNull()
        val studioState = studioVm?.state

        val projectName = studioState?.project?.projectId
        val activeViewId = studioState?.currentViewId ?: studioState?.currentView?.id
        val canvasScale = studioState?.scale
        val selectedBlockId = studioState?.selectedBlockId

        val busyFlags = mutableListOf<String>()
        if (isAiExecuting) busyFlags.add("isAiExecuting")
        if (studioState?.isAiChatSending == true) busyFlags.add("isAiChatSending")
        if (studioState?.isSaving == true) busyFlags.add("isSaving")
        if (studioState?.isSlicingAssets == true) busyFlags.add("isSlicingAssets")
        if (studioState?.isMattingAsset == true) busyFlags.add("isMattingAsset")
        if (studioState?.isAiDetectingCoords == true) busyFlags.add("isAiDetectingCoords")
        if (studioState?.isRefreshingAssetLibrary == true) busyFlags.add("isRefreshingAssetLibrary")
        if (studioState?.isRunningPreview == true) busyFlags.add("isRunningPreview")

        val runningTasks = runCatching {
            BackgroundTaskManager.tasks.value
                .filter { it.status == BackgroundTaskStatus.RUNNING }
                .map { "${it.title} (${it.category.name})" }
        }.getOrDefault(emptyList())

        val count = breadcrumbCount
        val writeIdx = breadcrumbWriteIndex
        val recentActions = mutableListOf<String>()
        for (i in 0 until count) {
            val slot = (writeIdx - count + i + BREADCRUMB_CAPACITY) % BREADCRUMB_CAPACITY
            val item = breadcrumbBuffer[slot]
            if (item != null) {
                val diff = (nowMs - item.timestampMs).coerceAtLeast(0L)
                if (diff <= 2000L) {
                    recentActions.add("${item.action} (${diff}ms前)")
                }
            }
        }

        return PerformanceContextSnapshot(
            screen = screen,
            projectName = projectName,
            activeViewId = activeViewId,
            canvasScale = canvasScale,
            selectedBlockId = selectedBlockId,
            activeDialogs = dialogs,
            recentActions = recentActions,
            runningTasks = runningTasks,
            studioBusyFlags = busyFlags
        )
    }
}
