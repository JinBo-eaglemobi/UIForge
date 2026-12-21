package com.uiforge.data.repository

import kotlinx.serialization.Serializable

/**
 * 自定义存储目录的 UI Studio 工程注册表数据模型 (ui_projects_registry.json)。
 *
 * 用于跨会话持久化记录存放在非默认 `templates/` 目录的自定义项目路径映射，
 * 以及新建 UI 项目保存目录的历史记录持久化。
 *
 * @property projects 自定义工程根目录绝对物理路径映射表（key 为 sanitizedName，value 为项目根目录绝对物理路径）
 * @property recentParentDirs 新建 UI 项目保存目录的历史记录列表（置顶最新，最多保留 20 条）
 */
@Serializable
data class UIProjectRegistry(
    val projects: Map<String, String> = emptyMap(),
    val recentParentDirs: List<String> = emptyList()
)
