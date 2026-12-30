package com.uiforge.service.archive

import com.uiforge.model.archive.ProjectArchiveInspectResult
import com.uiforge.model.archive.ProjectArchiveProgress
import com.uiforge.model.archive.ProjectArchiveResult
import com.uiforge.model.archive.ProjectArchiveScanResult
import com.uiforge.model.archive.ProjectImportConflictStrategy

/**
 * 跨平台项目打包归档与导入服务契约。
 */
expect object ProjectArchiveService {
    /** 当前平台是否支持项目归档与导入（桌面端 JVM 支持，移动端及 Web 暂不支持） */
    val isSupported: Boolean

    /**
     * 扫描工程目录并统计待导出文件的核心信息。
     *
     * @param projectDir 工程绝对物理路径
     * @return 扫描结果，若工程不存在或不是有效工程则返回 null
     */
    suspend fun scanProjectForExport(projectDir: String): ProjectArchiveScanResult?

    /**
     * 导出项目工程为 Zip 归档文件。
     *
     * @param projectDir 项目绝对物理路径
     * @param projectName 项目名称
     * @param targetZipPath 目标输出 Zip 文件绝对路径
     * @param includeAiSessions 是否包含 AI 对话记录与附件
     * @param appVersion 当前应用版本号
     * @param onProgress 进度回调
     * @return 导出结果
     */
    suspend fun exportProject(
        projectDir: String,
        projectName: String,
        targetZipPath: String,
        includeAiSessions: Boolean,
        appVersion: String = "",
        onProgress: (ProjectArchiveProgress) -> Unit = {},
        excludedPaths: Set<String> = emptySet()
    ): ProjectArchiveResult

    /**
     * 预检待导入的 Zip 归档包。
     *
     * @param archivePath 待预检的 Zip 文件路径
     * @return 预检分析结果
     */
    suspend fun inspectArchive(archivePath: String): ProjectArchiveInspectResult

    /**
     * 导入项目工程 Zip 归档包。
     *
     * @param archivePath Zip 文件绝对路径
     * @param targetParentDir 目标父目录绝对路径
     * @param targetProjectName 目标项目显示名称
     * @param isCustomParentDir 是否为外部自定义父目录
     * @param conflictStrategy 同名冲突策略
     * @param onProgress 进度回调
     * @param excludedPaths 导入时需排除的文件相对路径集合（支持跳过部分大文件或冗余资源）
     * @return 导入结果
     */
    suspend fun importProject(
        archivePath: String,
        targetParentDir: String,
        targetProjectName: String,
        isCustomParentDir: Boolean,
        conflictStrategy: ProjectImportConflictStrategy,
        onProgress: (ProjectArchiveProgress) -> Unit = {},
        excludedPaths: Set<String> = emptySet()
    ): ProjectArchiveResult
}
