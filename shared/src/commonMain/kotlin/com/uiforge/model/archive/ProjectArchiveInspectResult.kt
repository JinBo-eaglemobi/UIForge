package com.uiforge.model.archive

/**
 * 导入预检归档文件结果。
 *
 * @property archivePath 归档压缩包绝对路径
 * @property isValid 压缩包是否合法有效
 * @property errorMessage 检验失败或无效时的错误原因
 * @property manifest 归档内解析出的清单信息（若存在）
 * @property entryPrefix 单层顶级包裹目录前缀（如 "MyProj/"，根目录平铺则为空字符串）
 * @property projectName 解析或估算出的项目名称
 * @property pageCount 页面文件总数
 * @property assetCount 资源素材总数
 * @property includesAiSessions 是否包含 AI 会话数据
 * @property archiveSizeBytes 归档压缩包文件本身大小（字节）
 * @property estimatedRawBytes 预估解压后的原始总字节数
 * @property fileEntries 归档内扫描解析出的待导入文件条目列表（按相对路径升序排序）
 */
data class ProjectArchiveInspectResult(
    val archivePath: String,
    val isValid: Boolean,
    val errorMessage: String? = null,
    val manifest: ProjectArchiveManifest? = null,
    val entryPrefix: String = "",
    val projectName: String = "",
    val pageCount: Int = 0,
    val assetCount: Int = 0,
    val includesAiSessions: Boolean = false,
    val archiveSizeBytes: Long = 0L,
    val estimatedRawBytes: Long = 0L,
    val fileEntries: List<ProjectArchiveFileEntry> = emptyList()
)
