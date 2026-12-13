package com.uiforge.model.export

/**
 * 外部导出工程 `src` 源码目录映射中的单个文件或子文件夹节点。
 *
 * @property name 文件或文件夹名称
 * @property relativePath 相对于 `src` 根目录的规范化路径（以 `/` 分隔）
 * @property isDirectory 是否为目录
 * @property parentRelativePath 父目录相对路径（根目录直接子节点为空串 `""`）
 */
data class ExportSrcEntry(
    val name: String,
    val relativePath: String,
    val isDirectory: Boolean,
    val parentRelativePath: String = relativePath.substringBeforeLast('/', "")
)
