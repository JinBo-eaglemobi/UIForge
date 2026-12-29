package com.uiforge.model.archive

/**
 * 项目打包归档或导入操作的最终执行结果。
 *
 * @property success 是否执行成功
 * @property outputPath 成功导出的压缩包绝对路径或成功解压导入的项目绝对路径
 * @property projectName 操作涉及的项目名称
 * @property fileCount 处理的文件总数
 * @property totalBytes 处理的原始总字节数
 * @property errorMessage 失败时的具体错误说明
 */
data class ProjectArchiveResult(
    val success: Boolean,
    val outputPath: String? = null,
    val projectName: String? = null,
    val fileCount: Int = 0,
    val totalBytes: Long = 0L,
    val errorMessage: String? = null
)
