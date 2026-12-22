package com.uiforge.model.ui

import kotlinx.serialization.Serializable

/**
 * UI Studio 视图界面文件夹模型 (UIViewFolder)
 *
 * 专用于 UI Studio 左侧「视图界面」面板的目录映射与导出合包：
 * - 与工程私有存储层 `pages/{folderRelPath}` 真实物理子目录 1:1 强绑定；
 * - 支持任意层级嵌套（parentId）；
 * - 刷新与加载时支持递归扫描磁盘自动双向同步与自愈；
 * - 导出至游戏工程时，同一顶级根文件夹（含其全部子文件夹）内的视图合并为同一个 JSON 文件。
 *
 * @property id 文件夹唯一标识符
 * @property name 文件夹展示名称（同时对应磁盘目录名及根文件夹合并导出的文件名）
 * @property parentId 父文件夹 ID（null 表示顶级根文件夹）
 */
@Serializable
data class UIViewFolder(
    val id: String,
    val name: String,
    val parentId: String? = null
)
