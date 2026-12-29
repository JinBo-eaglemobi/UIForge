package com.uiforge.model.archive

/**
 * 项目导出前的扫描统计结果。
 *
 * @property projectDir 项目物理绝对路径
 * @property projectName 项目名称
 * @property pageCount 页面文件总数（pages/ 下的 json）
 * @property assetCount 资源素材总数（assets/ 下常规资源）
 * @property coreFileCount 核心文件数量（页面、素材及工程基础配置文件）
 * @property coreTotalBytes 核心文件原始总字节数
 * @property aiSessionFileCount AI 会话文件数量（sessions/ 与 chat_attachments/）
 * @property aiSessionTotalBytes AI 会话文件原始总字节数
 * @property fileEntries 待导出的核心文件清单
 * @property ignoredByRulesCount 命中 .gitignore / 过滤规则被忽略的文件/目录数量
 */
data class ProjectArchiveScanResult(
    val projectDir: String,
    val projectName: String,
    val pageCount: Int,
    val assetCount: Int,
    val coreFileCount: Int,
    val coreTotalBytes: Long,
    val aiSessionFileCount: Int,
    val aiSessionTotalBytes: Long,
    val fileEntries: List<ProjectArchiveFileEntry> = emptyList(),
    val ignoredByRulesCount: Int = 0
)
