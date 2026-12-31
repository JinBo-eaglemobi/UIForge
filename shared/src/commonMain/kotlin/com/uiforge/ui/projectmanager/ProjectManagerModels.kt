package com.uiforge.ui.projectmanager

import com.uiforge.model.app.UIModule
import com.uiforge.model.gameproject.GameProjectInfo

/**
 * 项目管理窗口左侧导航标签
 */
enum class ProjectManagerTab {
    PROJECTS
}

/**
 * 项目列表筛选类型
 */
enum class ProjectManagerFilter {
    ALL,
    UI_MODULE,
    GAME_PROJECT
}

/**
 * 项目列表统一展示条目（合并 UI 模块模板与游戏工程）
 */
sealed class ProjectManagerEntry {
    abstract val key: String
    abstract val title: String
    abstract val subtitle: String
    abstract val isGameProject: Boolean

    data class UiModuleEntry(
        val module: UIModule
    ) : ProjectManagerEntry() {
        override val key: String get() = "ui:${module.id}"
        override val title: String get() = module.nameStr ?: module.id
        override val subtitle: String get() = module.id
        override val isGameProject: Boolean = false
    }

    data class GameProjectEntry(
        val info: GameProjectInfo
    ) : ProjectManagerEntry() {
        override val key: String get() = "game:${info.id}"
        override val title: String get() = info.name
        override val subtitle: String get() = info.localPath
        override val isGameProject: Boolean = true
    }
}
