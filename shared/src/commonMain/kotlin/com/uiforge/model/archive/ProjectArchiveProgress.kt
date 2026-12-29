package com.uiforge.model.archive

/**
 * 项目打包归档或解压导入的执行进度。
 *
 * @property currentFile 当前正在处理的相对路径
 * @property processedFiles 已处理完成的文件数量
 * @property totalFiles 总计待处理的文件数量
 * @property processedBytes 已处理的原始字节数
 * @property totalBytes 总计待处理的原始字节数
 * @property fraction 进度比例，取值范围 0.0f ~ 1.0f
 */
data class ProjectArchiveProgress(
    val currentFile: String = "",
    val processedFiles: Int = 0,
    val totalFiles: Int = 0,
    val processedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val fraction: Float = 0f
)
