package com.uiforge.model.archive

/**
 * 待归档项目工程中的单个物理文件信息。
 *
 * @property relativePath 相对于工程根目录的规范化路径
 * @property sizeBytes 文件原始字节大小
 * @property category 文件业务分类
 */
data class ProjectArchiveFileEntry(
    val relativePath: String,
    val sizeBytes: Long,
    val category: ProjectArchiveFileCategory
)
