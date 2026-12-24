package com.uiforge.ui.uistudio.model

import com.uiforge.model.export.UIExportConfig

/**
 * 存在未保存页面修改时，等待用户确认「保存并继续导出」的挂起导出与预览动作。
 */
sealed interface PendingExportAction {
    data object RunPreview : PendingExportAction
    data object CompileExport : PendingExportAction
    data object CompileCode : PendingExportAction

    data class ExportAndPreview(
        val targetDir: String,
        val exportConfig: UIExportConfig
    ) : PendingExportAction

    data class ActivateGameProject(
        val gameProjectName: String,
        val targetDir: String,
        val exportConfig: UIExportConfig,
        val githubToken: String? = null
    ) : PendingExportAction

    data class BindExistingGameProject(
        val gameProjectName: String,
        val targetDir: String,
        val exportConfig: UIExportConfig
    ) : PendingExportAction
}
