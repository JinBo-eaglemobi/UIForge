package com.uiforge.model.app

import com.uiforge.model.gameproject.GameProjectInfo
import com.uiforge.state.ui.ProjectState

/**
 * 跨平台项目启动请求。
 * 用于在 PC 多窗口模式下打开/聚焦对应独立工作窗口，在单窗口模式下原地切换目标屏幕。
 */
sealed class ProjectLaunchRequest {
    /** 稳定去重键：PC 端按此键复用已打开的工作窗口，避免同项目双开导致磁盘写冲突 */
    abstract val projectKey: String

    /** 窗口标题展示名 */
    abstract val displayTitle: String

    data class UiStudioProject(
        val projectName: String,
        val projectState: ProjectState? = null
    ) : ProjectLaunchRequest() {
        override val projectKey: String get() = "ui_studio:${projectName.trim()}"
        override val displayTitle: String get() = projectName
    }

    data class GameProject(
        val projectInfo: GameProjectInfo
    ) : ProjectLaunchRequest() {
        override val projectKey: String get() = "game_project:${projectInfo.id}"
        override val displayTitle: String get() = projectInfo.name
    }

    data object GameProjectManager : ProjectLaunchRequest() {
        override val projectKey: String get() = "game_project_manager:create"
        override val displayTitle: String get() = "新建游戏项目"
    }

    data class ExternalSandbox(
        val initialPaths: List<String> = emptyList()
    ) : ProjectLaunchRequest() {
        override val projectKey: String get() = "external_sandbox:${initialPaths.sorted().joinToString("|")}"
        override val displayTitle: String get() = "外部文件只读预览"
    }
}
