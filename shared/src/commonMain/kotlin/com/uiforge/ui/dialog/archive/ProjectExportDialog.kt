package com.uiforge.ui.dialog.archive

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.getPlatform
import com.uiforge.model.archive.ProjectArchiveFileCategory
import com.uiforge.model.archive.ProjectArchiveScanResult
import com.uiforge.service.archive.ProjectArchiveService
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.dialog.AppDialogHeader
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.dialog.archive.component.ProjectExportTreeNode
import com.uiforge.ui.dialog.archive.component.ProjectExportTreeSection
import com.uiforge.ui.dialog.archive.component.buildExportTreeRoots
import com.uiforge.ui.dialog.archive.component.collectAllDirectoryIds
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.Toast
import com.uiforge.utils.rememberFileSaver
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 工程压缩包导出弹窗。
 *
 * 扫描工程统计（视图数、素材数、总体积、AI 会话数及体积），
 * 提供 AI 对话附件可选包含、默认排除项说明，并通过系统级保存对话框
 * 触发工程全量资源的 .zip 打包与持久化导出。
 */
@Composable
fun ProjectExportDialog(
    projectName: String,
    projectDir: String,
    templateRepo: TemplateRepository,
    onDismiss: () -> Unit,
    onExportSuccess: (outputPath: String) -> Unit = {}
) {
    val spacing = LocalAppSpacing.current
    val coroutineScope = rememberCoroutineScope()

    var scanLoading by remember { mutableStateOf(true) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var scanResult by remember { mutableStateOf<ProjectArchiveScanResult?>(null) }

    var includeAiSessions by remember { mutableStateOf(false) }
    var excludedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var expandedIds by remember { mutableStateOf<Set<String>>(setOf("group:pages", "group:assets")) }

    var isExporting by remember { mutableStateOf(false) }
    var exportCurrent by remember { mutableStateOf(0) }
    var exportTotal by remember { mutableStateOf(0) }
    var currentPackingFile by remember { mutableStateOf("") }

    val scanFailedFallback = stringResource(Res.string.archive_export_scan_failed)
    LaunchedEffect(projectDir) {
        scanLoading = true
        scanError = null
        try {
            val result = ProjectArchiveService.scanProjectForExport(projectDir)
            scanResult = result
        } catch (e: Exception) {
            scanError = e.message ?: scanFailedFallback
        } finally {
            scanLoading = false
        }
    }

    val saveDialogTitle = stringResource(Res.string.archive_export_save_dialog_title)
    val suggestedZipName = projectName.trim().replace(" ", "_").ifBlank { "project" }
    val openFolderLabel = stringResource(Res.string.archive_export_open_folder)
    val exportSuccessFormat = stringResource(Res.string.archive_export_success)
    val exportFailedFormat = stringResource(Res.string.archive_export_failed)

    val pagesGroupTitle = stringResource(Res.string.archive_export_group_pages)
    val assetsGroupTitle = stringResource(Res.string.archive_export_group_assets)
    val treeRoots = remember(scanResult, pagesGroupTitle, assetsGroupTitle) {
        val entries = scanResult?.fileEntries.orEmpty()
        if (entries.isNotEmpty()) {
            buildExportTreeRoots(entries, pagesGroupTitle, assetsGroupTitle)
        } else {
            emptyList()
        }
    }

    LaunchedEffect(treeRoots) {
        if (treeRoots.isNotEmpty() && expandedIds.isEmpty()) {
            expandedIds = setOf("group:pages", "group:assets")
        }
    }

    val allExportableLeafPaths = remember(treeRoots) {
        treeRoots.flatMap { it.leafPaths }.toSet()
    }
    val allDirectoryIds = remember(treeRoots) {
        collectAllDirectoryIds(treeRoots)
    }

    val handleToggleCheck: (ProjectExportTreeNode) -> Unit = { node ->
        if (!isExporting) {
            val nextExcluded = excludedPaths.toMutableSet()
            if (node.isDirectory) {
                val allLeaves = node.leafPaths
                val isAllIncluded = allLeaves.all { it !in excludedPaths }
                if (isAllIncluded) {
                    nextExcluded.addAll(allLeaves)
                } else {
                    nextExcluded.removeAll(allLeaves)
                }
            } else {
                if (node.relativePath in nextExcluded) {
                    nextExcluded.remove(node.relativePath)
                } else {
                    nextExcluded.add(node.relativePath)
                }
            }
            excludedPaths = nextExcluded
        }
    }

    val handleToggleExpand: (String) -> Unit = { nodeId ->
        expandedIds = if (nodeId in expandedIds) {
            expandedIds - nodeId
        } else {
            expandedIds + nodeId
        }
    }

    val fileSaver = rememberFileSaver(
        title = saveDialogTitle,
        suggestedName = suggestedZipName,
        extension = "zip"
    ) { selectedPath ->
        if (selectedPath.isNullOrBlank()) return@rememberFileSaver
        coroutineScope.launch {
            isExporting = true
            try {
                val result = ProjectArchiveService.exportProject(
                    projectDir = projectDir,
                    projectName = projectName,
                    targetZipPath = selectedPath,
                    includeAiSessions = includeAiSessions,
                    excludedPaths = excludedPaths,
                    onProgress = { progress ->
                        exportCurrent = progress.processedFiles
                        exportTotal = progress.totalFiles
                        currentPackingFile = progress.currentFile
                    }
                )
                if (result.success) {
                    val outPath = result.outputPath ?: selectedPath
                    val normalized = outPath.replace('\\', '/')
                    val parentDir = if (normalized.contains('/')) normalized.substringBeforeLast('/') else ""
                    Toast.show(
                        message = exportSuccessFormat.replace($$"%1$s", outPath),
                        type = ToastType.SUCCESS,
                        durationMillis = 5000L,
                        actionLabel = openFolderLabel,
                        onAction = {
                            if (parentDir.isNotBlank()) {
                                getPlatform().openInFileExplorer(parentDir)
                            }
                        }
                    )
                    onExportSuccess(outPath)
                    onDismiss()
                } else {
                    val err = result.errorMessage ?: "Unknown error"
                    Toast.show(
                        message = exportFailedFormat.replace($$"%1$s", err),
                        type = ToastType.ERROR
                    )
                }
            } catch (e: Exception) {
                val err = e.message ?: "Unknown error"
                Toast.show(
                    message = exportFailedFormat.replace("%1\$s", err),
                    type = ToastType.ERROR
                )
            } finally {
                isExporting = false
            }
        }
    }

    AppDraggableDialog(
        onDismissRequest = {
            if (!isExporting) {
                onDismiss()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isExporting,
            dismissOnClickOutside = !isExporting
        )
    ) { draggableState ->
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 24.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier.width(spacing.dialogMediumWidth)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = spacing.medium)
            ) {
                AppDialogHeader(
                    title = stringResource(Res.string.archive_export_title),
                    state = draggableState,
                    onClose = if (!isExporting) onDismiss else null
                )

                if (scanLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.extraLarge),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(36.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 3.dp
                        )
                    }
                } else if (scanError != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.medium, vertical = spacing.small)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = scanError ?: scanFailedFallback,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(spacing.small)
                            )
                        }
                        Spacer(modifier = Modifier.height(spacing.medium))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            AppButton(
                                onClick = onDismiss,
                                text = stringResource(Res.string.archive_close),
                                variant = AppButtonVariant.TONAL,
                                tooltip = stringResource(Res.string.archive_close)
                            )
                        }
                    }
                } else {
                    val currentScan = scanResult
                    val entries = currentScan?.fileEntries.orEmpty()
                    val selectedPageCount: Int
                    val selectedAssetCount: Int
                    val selectedTotalBytes: Long

                    if (entries.isNotEmpty()) {
                        val selectedPageEntries = entries.filter { it.category == ProjectArchiveFileCategory.PAGE && it.relativePath !in excludedPaths }
                        val selectedAssetEntries = entries.filter { it.category == ProjectArchiveFileCategory.ASSET && it.relativePath !in excludedPaths }
                        selectedPageCount = selectedPageEntries.size
                        selectedAssetCount = selectedAssetEntries.size

                        val otherEntries = entries.filter { it.category == ProjectArchiveFileCategory.OTHER }
                        val otherBytes = if (otherEntries.isNotEmpty()) {
                            otherEntries.sumOf { it.sizeBytes }
                        } else {
                            ((currentScan?.coreTotalBytes ?: 0L) - entries.sumOf { it.sizeBytes }).coerceAtLeast(0L)
                        }
                        selectedTotalBytes = selectedPageEntries.sumOf { it.sizeBytes } + selectedAssetEntries.sumOf { it.sizeBytes } + otherBytes
                    } else {
                        selectedPageCount = currentScan?.pageCount ?: 0
                        selectedAssetCount = currentScan?.assetCount ?: 0
                        selectedTotalBytes = currentScan?.coreTotalBytes ?: 0L
                    }

                    val aiFileCount = currentScan?.aiSessionFileCount ?: 0
                    val aiBytes = currentScan?.aiSessionTotalBytes ?: 0L
                    val hasAiSessions = aiFileCount > 0

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.medium, vertical = spacing.extraSmall),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(Res.string.archive_export_project_name),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(spacing.small))
                        Text(
                            text = projectName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val summaryText = stringResource(
                        Res.string.archive_export_summary,
                        selectedPageCount,
                        selectedAssetCount,
                        formatBytes(selectedTotalBytes)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.medium, vertical = spacing.extraSmall),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    ProjectExportTreeSection(
                        roots = treeRoots,
                        expandedIds = expandedIds,
                        excludedPaths = excludedPaths,
                        enabled = !isExporting,
                        onToggleExpand = handleToggleExpand,
                        onToggleCheck = handleToggleCheck,
                        onSelectAll = { if (!isExporting) excludedPaths = emptySet() },
                        onDeselectAll = { if (!isExporting) excludedPaths = allExportableLeafPaths },
                        onExpandAll = { expandedIds = allDirectoryIds },
                        onCollapseAll = { expandedIds = emptySet() },
                        modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
                    )

                    val aiCheckboxLabel = stringResource(
                        Res.string.archive_export_include_ai_sessions,
                        formatBytes(aiBytes)
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.medium, vertical = spacing.small)
                    ) {
                        Column(modifier = Modifier.padding(spacing.small)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(
                                    checked = includeAiSessions && hasAiSessions,
                                    onCheckedChange = { if (hasAiSessions && !isExporting) includeAiSessions = it },
                                    enabled = hasAiSessions && !isExporting,
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                                Spacer(modifier = Modifier.width(spacing.extraSmall))
                                Text(
                                    text = aiCheckboxLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (hasAiSessions) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                                )
                            }
                            Text(
                                text = stringResource(Res.string.archive_export_include_ai_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                modifier = Modifier.padding(start = 36.dp, top = 2.dp)
                            )
                        }
                    }

                    val ignoredCount = currentScan?.ignoredByRulesCount ?: 0
                    if (ignoredCount > 0) {
                        Text(
                            text = stringResource(Res.string.archive_export_ignored_note, ignoredCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
                        )
                    }

                    Text(
                        text = stringResource(Res.string.archive_export_excluded_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
                    )

                    if (isExporting) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.medium, vertical = spacing.small)
                        ) {
                            if (exportTotal > 0) {
                                val progress = (exportCurrent.toFloat() / exportTotal.toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth().height(6.dp)
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().height(6.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(spacing.extraSmall))
                            Text(
                                text = stringResource(
                                    Res.string.archive_export_progress,
                                    exportCurrent,
                                    exportTotal,
                                    currentPackingFile
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(spacing.small))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.medium),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppButton(
                            onClick = onDismiss,
                            text = stringResource(Res.string.archive_cancel),
                            variant = AppButtonVariant.TONAL,
                            enabled = !isExporting,
                            tooltip = stringResource(Res.string.archive_cancel)
                        )
                        Spacer(modifier = Modifier.width(spacing.small))
                        AppButton(
                            onClick = { fileSaver() },
                            text = stringResource(Res.string.archive_export_action),
                            variant = AppButtonVariant.PRIMARY,
                            enabled = !isExporting && scanResult != null,
                            isLoading = isExporting,
                            tooltip = stringResource(Res.string.archive_export_action)
                        )
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    val b = bytes.toDouble()
    return when {
        b >= gb -> {
            val v = (b / gb * 10).toLong() / 10.0
            "$v GB"
        }
        b >= mb -> {
            val v = (b / mb * 10).toLong() / 10.0
            "$v MB"
        }
        b >= kb -> {
            val v = (b / kb * 10).toLong() / 10.0
            "$v KB"
        }
        else -> "$bytes B"
    }
}
