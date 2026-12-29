package com.uiforge.model.archive

import kotlinx.serialization.Serializable

/**
 * 项目打包归档清单信息。
 * 记录在归档文件根目录的 [com.uiforge.service.archive.ProjectArchiveFilter.MANIFEST_FILE_NAME] 中。
 */
@Serializable
data class ProjectArchiveManifest(
    val packageFormatVersion: String = "1.0",
    val appVersion: String = "",
    val projectName: String,
    val pageCount: Int = 0,
    val assetCount: Int = 0,
    val includesAiSessions: Boolean = false,
    val exportedAt: Long = 0L,
    val totalRawBytes: Long = 0L
)
