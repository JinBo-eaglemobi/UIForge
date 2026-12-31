package com.uiforge.extension

import androidx.compose.runtime.staticCompositionLocalOf
import com.uiforge.model.app.ProjectLaunchRequest

/**
 * 跨平台项目窗口调度契约。
 * - PC 多窗口宿主（desktopApp）注入真正的多窗口打开/聚焦/关闭逻辑；
 * - 单窗口平台（Android / iOS / Web）使用默认原地路由实现。
 */
data class ProjectWindowActions(
    val isMultiWindowMode: Boolean = false,
    val windowId: String = "single",
    val isWindowFocused: Boolean = true,
    val isWindowMaximized: Boolean = false,
    val openProjectManager: () -> Unit = {},
    val openProject: (ProjectLaunchRequest) -> Unit = {},
    val switchProject: ((ProjectLaunchRequest) -> Unit)? = null,
    val closeCurrentWorkspace: () -> Unit = {},
    val updateWindowTitle: (String) -> Unit = {},
    val onOpenExternalSandbox: ((List<String>) -> Unit)? = null
)

val LocalProjectWindowActions = staticCompositionLocalOf { ProjectWindowActions() }
