package com.uiforge.state.ui

import kotlinx.serialization.Serializable
import com.uiforge.model.export.UIExportConfig
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.model.ui.UIViewFolder

/**
 * 顶级数据模型：应用 UI Studio 工程 (ProjectState)
 * 整个工程所有数据序列化落盘的最外层容器结构，通常保存为 `template.json`。
 * @property projectId 工程 ID 或名称
 * @property studioPages UI Studio 独立工作台的视图界面集合（图元模型为 UIStudioBlock）
 * @property studioViewFolders UI Studio 视图界面逻辑文件夹集合（仅用于 UI 面板功能分组与导出合并）
 * @property createdAt 工程创建时间戳（毫秒）
 * @property updatedAt 工程最后修改时间戳（毫秒）
 * @property gameProjectPath 绑定的外部游戏工程物理根目录
 * @property exportConfig UI Studio 专属资源导出配置
 * @property projectDir 工程自定义物理存储根目录（为 null 时默认落盘于全局数据根目录的 templates/{projectId} 下）
 */
@Serializable
data class ProjectState(
    val projectId: String = "default_project",
    /** UI Studio 独立工作台的视图界面集合（图元模型为 UIStudioBlock） */
    val studioPages: List<UIStudioPage> = emptyList(),
    /** UI Studio 视图界面逻辑文件夹集合（仅用于 UI 面板功能分组与导出合并，磁盘页面仍位于同一目录） */
    val studioViewFolders: List<UIViewFolder> = emptyList(),
    /** 工程创建时间戳（毫秒） */
    val createdAt: Long = 0L,
    /** 工程最后修改时间戳（毫秒） */
    val updatedAt: Long = 0L,
    /** 绑定的外部游戏工程物理根目录（为 UI Studio 提供游戏运行预览与代码生成对接） */
    val gameProjectPath: String? = null,
    /** UI Studio 专属资源导出配置（定制格式模式、路径等，首次弹窗配置并持久化） */
    val exportConfig: UIExportConfig? = null,
    /** 工程自定义物理存储根目录（为 null 时默认落盘于全局数据根目录的 templates/{projectId} 下） */
    val projectDir: String? = null
)