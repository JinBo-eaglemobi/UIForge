package com.uiforge.model.app

/**
 * 应用根组件 `App(...)` 的宿主会话模式。
 * - [SingleWindow]：移动端/Web 端及传统单窗口模式（默认包含项目管理与工作区全路由）。
 * - [ProjectManager]：PC 桌面端独立「项目管理窗口」（仅承载项目管理、引导与全局弹窗）。
 * - [Workspace]：PC 桌面端独立「工作窗口」（启动即直接进入目标工程，不再包含大厅视图）。
 */
sealed class AppWindowSessionMode {
    data object SingleWindow : AppWindowSessionMode()
    data object ProjectManager : AppWindowSessionMode()
    data class Workspace(val request: ProjectLaunchRequest) : AppWindowSessionMode()
}
