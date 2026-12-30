package com.uiforge.service.archive

import com.uiforge.model.archive.ProjectArchiveInspectResult
import com.uiforge.model.archive.ProjectArchiveProgress
import com.uiforge.model.archive.ProjectArchiveResult
import com.uiforge.model.archive.ProjectArchiveScanResult
import com.uiforge.model.archive.ProjectImportConflictStrategy

/**
 * JS (Web) 平台项目打包归档实现桩（浏览器端暂不支持本地物理文件流归档与导入）。
 */
actual object ProjectArchiveService {
    actual val isSupported: Boolean = false

    actual suspend fun scanProjectForExport(projectDir: String): ProjectArchiveScanResult? = null

    actual suspend fun exportProject(
        projectDir: String,
        projectName: String,
        targetZipPath: String,
        includeAiSessions: Boolean,
        appVersion: String,
        onProgress: (ProjectArchiveProgress) -> Unit,
        excludedPaths: Set<String>
    ): ProjectArchiveResult {
        return ProjectArchiveResult(
            success = false,
            errorMessage = "当前平台暂不支持项目导出功能"
        )
    }

    actual suspend fun inspectArchive(archivePath: String): ProjectArchiveInspectResult {
        return ProjectArchiveInspectResult(
            archivePath = archivePath,
            isValid = false,
            errorMessage = "当前平台暂不支持项目导入功能"
        )
    }

    actual suspend fun importProject(
        archivePath: String,
        targetParentDir: String,
        targetProjectName: String,
        isCustomParentDir: Boolean,
        conflictStrategy: ProjectImportConflictStrategy,
        onProgress: (ProjectArchiveProgress) -> Unit,
        excludedPaths: Set<String>
    ): ProjectArchiveResult {
        return ProjectArchiveResult(
            success = false,
            errorMessage = "当前平台暂不支持项目导入功能"
        )
    }
}
