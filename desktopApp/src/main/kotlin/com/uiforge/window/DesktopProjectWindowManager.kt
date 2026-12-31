package com.uiforge.window

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.uiforge.model.app.ProjectLaunchRequest

/**
 * 桌面端多窗口会话管理器（IDEA 风格）：
 * - 默认仅打开独立「项目管理窗口」
 * - 进入项目后打开独立「工作窗口」（按 projectKey 去重，已打开则前置激活），并自动隐藏项目管理窗口
 * - 工作窗口全部关闭时自动重开项目管理窗口
 */
class DesktopProjectWindowManager(
    private val onLastProjectChanged: ((ProjectLaunchRequest?) -> Unit)? = null
) {
    private var nextWindowSeq = 1
    private var nextFocusSeq = 1

    var isProjectManagerVisible by mutableStateOf(true)
        private set

    var projectManagerFocusSignal by mutableStateOf(0)
        private set

    val workspaces = mutableStateListOf<WorkspaceWindowEntry>()

    private fun notifyLastProject(request: ProjectLaunchRequest) {
        if (request is ProjectLaunchRequest.UiStudioProject || request is ProjectLaunchRequest.GameProject) {
            onLastProjectChanged?.invoke(request)
        }
    }

    fun openProject(request: ProjectLaunchRequest) {
        notifyLastProject(request)
        val existingIndex = workspaces.indexOfFirst { it.request.projectKey == request.projectKey }
        if (existingIndex >= 0) {
            val existing = workspaces[existingIndex]
            workspaces[existingIndex] = existing.copy(
                request = request,
                focusSignal = nextFocusSeq++
            )
            isProjectManagerVisible = false
            return
        }

        val entry = WorkspaceWindowEntry(
            windowId = "ws_${nextWindowSeq++}_${request.projectKey}",
            request = request,
            focusSignal = nextFocusSeq++
        )
        workspaces.add(entry)
        isProjectManagerVisible = false
    }

    /**
     * 在当前工作窗口中切换到目标项目（不并排多开）：
     * - 若目标项目已在其他窗口打开，则前置激活目标窗口并关闭当前窗口；
     * - 否则直接在当前窗口槽位替换为目标项目（保留同一个窗口，无闪烁重开）。
     */
    fun switchWorkspace(windowId: String, target: ProjectLaunchRequest) {
        notifyLastProject(target)
        val existingIndex = workspaces.indexOfFirst { it.request.projectKey == target.projectKey }
        if (existingIndex >= 0) {
            val existing = workspaces[existingIndex]
            workspaces[existingIndex] = existing.copy(
                request = target,
                focusSignal = nextFocusSeq++
            )
            if (existing.windowId != windowId) {
                workspaces.removeAll { it.windowId == windowId }
            }
            isProjectManagerVisible = false
            return
        }

        val currentIndex = workspaces.indexOfFirst { it.windowId == windowId }
        if (currentIndex >= 0) {
            val current = workspaces[currentIndex]
            workspaces[currentIndex] = current.copy(
                request = target,
                focusSignal = nextFocusSeq++
            )
        } else {
            openProject(target)
        }
        isProjectManagerVisible = false
    }

    fun openProjectManager() {
        isProjectManagerVisible = true
        projectManagerFocusSignal = nextFocusSeq++
    }

    fun hideProjectManager() {
        isProjectManagerVisible = false
    }

    fun closeWorkspace(windowId: String) {
        val closingEntry = workspaces.firstOrNull { it.windowId == windowId }
        val removed = workspaces.removeAll { it.windowId == windowId }
        if (closingEntry != null && removed) {
            notifyLastProject(closingEntry.request)
        }
        if (removed && workspaces.isEmpty()) {
            openProjectManager()
        }
    }

    fun hasOpenWorkspaces(): Boolean = workspaces.isNotEmpty()
}
