package com.uiforge.window

import com.uiforge.model.app.ProjectLaunchRequest

/**
 * 桌面端独立工作窗口实例描述。
 */
data class WorkspaceWindowEntry(
    val windowId: String,
    val request: ProjectLaunchRequest,
    val focusSignal: Int = 0
)
