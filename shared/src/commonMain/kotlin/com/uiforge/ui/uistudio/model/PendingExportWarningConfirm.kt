package com.uiforge.ui.uistudio.model

/**
 * 导出前统一布局校验发现 WARNING（且无 ERROR）时，等待用户确认「忽略警告并继续导出」的挂起动作。
 */
data class PendingExportWarningConfirm(
    val action: PendingExportAction,
    val warningCount: Int,
    val warningDetails: List<String>,
    val foldedCount: Int = 0
)
