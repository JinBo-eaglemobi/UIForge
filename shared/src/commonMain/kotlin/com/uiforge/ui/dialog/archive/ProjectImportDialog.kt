package com.uiforge.ui.dialog.archive

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import com.uiforge.model.archive.ProjectArchiveFileCategory
import com.uiforge.model.archive.ProjectArchiveInspectResult
import com.uiforge.model.archive.ProjectImportConflictStrategy
import com.uiforge.service.archive.ProjectArchiveFilter
import com.uiforge.service.archive.ProjectArchiveService
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.dialog.AppDialogHeader
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.dialog.archive.component.ProjectExportTreeNode
import com.uiforge.ui.dialog.archive.component.ProjectExportTreeSection
import com.uiforge.ui.dialog.archive.component.buildExportTreeRoots
import com.uiforge.ui.dialog.archive.component.collectAllDirectoryIds
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.Toast
import com.uiforge.utils.rememberFilePicker
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 工程压缩包导入弹窗。
 *
 * 预检压缩包元数据（视图数、素材数、体积与 AI 会话记录），
 * 内嵌树形细粒度文件选择（支持单文件勾选、目录三态、全选/全不选与展开/折叠），
 * 支持工程名实时校验、目标存放目录浏览选择、重名冲突仲裁（保留两者自动重命名或覆盖现有工程），
 * 并展示解压进度条与导入完成后的持久化注册。
 */
@Composable
fun ProjectImportDialog(
    archivePath: String,
    templateRepo: TemplateRepository,
    onDismiss: () -> Unit,
    onImportSuccess: (projectName: String, projectDir: String) -> Unit = { _, _ -> }
) {
    val spacing = LocalAppSpacing.current
    val coroutineScope = rememberCoroutineScope()

    var isInspecting by remember { mutableStateOf(true) }
    var inspectError by remember { mutableStateOf<String?>(null) }
    var inspectResult by remember { mutableStateOf<ProjectArchiveInspectResult?>(null) }
    var defaultParentDir by remember { mutableStateOf("") }

    var targetName by remember { mutableStateOf("") }
    var targetParentDir by remember { mutableStateOf("") }

    var isConflict by remember { mutableStateOf(false) }
    var resolvedUniqueName by remember { mutableStateOf("") }
    var conflictResolution by remember { mutableStateOf(ProjectImportConflictStrategy.KEEP_BOTH) }

    var includeAiSessions by remember { mutableStateOf(true) }
    var excludedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var expandedIds by remember { mutableStateOf<Set<String>>(setOf("group:pages", "group:assets")) }

    var isImporting by remember { mutableStateOf(false) }
    var progressCurrent by remember { mutableStateOf(0) }
    var progressTotal by remember { mutableStateOf(0) }
    var progressBytes by remember { mutableStateOf(0L) }
    var progressTotalBytes by remember { mutableStateOf(0L) }
    var progressFraction by remember { mutableStateOf(0f) }
    var currentExtractingFile by remember { mutableStateOf("") }

    val invalidArchiveFormat = stringResource(Res.string.archive_import_invalid)
    LaunchedEffect(archivePath) {
        isInspecting = true
        inspectError = null
        try {
            val defParent = templateRepo.getDefaultProjectsParentDir()
            defaultParentDir = defParent
            val result = ProjectArchiveService.inspectArchive(archivePath)
            inspectResult = result
            if (result.isValid) {
                targetName = result.projectName.ifBlank {
                    archivePath.replace('\\', '/').substringAfterLast('/').substringBeforeLast('.')
                }
                targetParentDir = defParent
            } else {
                inspectError = result.errorMessage ?: "Invalid archive format"
            }
        } catch (e: Exception) {
            inspectError = e.message ?: "Failed to inspect archive"
        } finally {
            isInspecting = false
        }
    }

    LaunchedEffect(inspectResult) {
        excludedPaths = emptySet()
        includeAiSessions = true
        expandedIds = setOf("group:pages", "group:assets")
    }

    val illegalCharsRegex = remember { Regex("[\\\\/:*?\"<>|]") }
    val trimmedName = targetName.trim()
    val isNameEmpty = trimmedName.isEmpty()
    val hasIllegalChars = illegalCharsRegex.containsMatchIn(targetName)
    val isNameInvalid = isNameEmpty || hasIllegalChars

    LaunchedEffect(targetName, targetParentDir) {
        val sanitized = targetName.trim()
        if (sanitized.isNotEmpty() && !isNameInvalid && targetParentDir.isNotBlank()) {
            try {
                val exists = templateRepo.isProjectNameExists(targetParentDir, sanitized)
                isConflict = exists
                if (exists) {
                    resolvedUniqueName = templateRepo.resolveUniqueProjectName(targetParentDir, sanitized)
                } else {
                    resolvedUniqueName = ""
                }
            } catch (_: Exception) {
                isConflict = false
                resolvedUniqueName = ""
            }
        } else {
            isConflict = false
            resolvedUniqueName = ""
        }
    }

    val browseDirTitle = stringResource(Res.string.archive_import_browse_dir)
    val pickDir = rememberFilePicker(
        title = browseDirTitle,
        isFolder = true,
        initialPath = targetParentDir.ifBlank { null }
    ) { selectedDir ->
        if (!selectedDir.isNullOrBlank()) {
            targetParentDir = selectedDir
        }
    }

    val importSuccessFormat = stringResource(Res.string.archive_import_success)
    val importFailedFormat = stringResource(Res.string.archive_import_failed)

    val finalProjectName = if (isConflict && conflictResolution == ProjectImportConflictStrategy.KEEP_BOTH) {
        resolvedUniqueName.ifBlank { trimmedName }
    } else {
        trimmedName
    }

    val pagesGroupTitle = stringResource(Res.string.archive_export_group_pages)
    val assetsGroupTitle = stringResource(Res.string.archive_export_group_assets)
    val treeRoots = remember(inspectResult?.fileEntries, pagesGroupTitle, assetsGroupTitle) {
        val entries = inspectResult?.fileEntries.orEmpty()
        if (entries.isNotEmpty()) {
            buildExportTreeRoots(entries, pagesGroupTitle, assetsGroupTitle)
        } else {
            emptyList()
        }
    }

    val allExportableLeafPaths = remember(treeRoots) {
        treeRoots.flatMap { it.leafPaths }.toSet()
    }
    val allDirectoryIds = remember(treeRoots) {
        collectAllDirectoryIds(treeRoots)
    }

    val aiSessionEntries = remember(inspectResult?.fileEntries) {
        inspectResult?.fileEntries.orEmpty().filter { ProjectArchiveFilter.isAiSessionPath(it.relativePath) }
    }
    val aiSessionPaths = remember(aiSessionEntries) {
        aiSessionEntries.map { it.relativePath }.toSet()
    }
    val hasAiSessions = inspectResult?.includesAiSessions == true || aiSessionEntries.isNotEmpty()

    val handleToggleCheck: (ProjectExportTreeNode) -> Unit = { node ->
        if (!isImporting) {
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

    val handleAiSessionsToggle: (Boolean) -> Unit = { checked ->
        if (!isImporting && hasAiSessions) {
            includeAiSessions = checked
            if (checked) {
                excludedPaths = excludedPaths - aiSessionPaths
            } else {
                excludedPaths = excludedPaths + aiSessionPaths
            }
        }
    }

    val handleImport = {
        if (!isNameInvalid && targetParentDir.isNotBlank() && !isImporting) {
            coroutineScope.launch {
                isImporting = true
                try {
                    val isCustomParentDir = !targetParentDir.equals(defaultParentDir, ignoreCase = true)
                    val strategy = if (isConflict) conflictResolution else ProjectImportConflictStrategy.KEEP_BOTH
                    val result = ProjectArchiveService.importProject(
                        archivePath = archivePath,
                        targetParentDir = targetParentDir,
                        targetProjectName = finalProjectName,
                        isCustomParentDir = isCustomParentDir,
                        conflictStrategy = strategy,
                        onProgress = { progress ->
                            progressCurrent = progress.processedFiles
                            progressTotal = progress.totalFiles
                            progressBytes = progress.processedBytes
                            progressTotalBytes = progress.totalBytes
                            progressFraction = progress.fraction
                            currentExtractingFile = progress.currentFile
                        },
                        excludedPaths = excludedPaths
                    )
                    if (result.success && !result.outputPath.isNullOrBlank()) {
                        val outputPath = result.outputPath
                        val registeredName = result.projectName ?: finalProjectName
                        templateRepo.registerImportedProject(registeredName, outputPath, isCustomParentDir)

                        Toast.show(
                            message = importSuccessFormat.replace("%1\$s", outputPath),
                            type = ToastType.SUCCESS,
                            durationMillis = 4000L
                        )
                        onImportSuccess(registeredName, outputPath)
                        onDismiss()
                    } else {
                        val err = result.errorMessage ?: "Unknown error"
                        Toast.show(
                            message = importFailedFormat.replace("%1\$s", err),
                            type = ToastType.ERROR
                        )
                    }
                } catch (e: Exception) {
                    val err = e.message ?: "Unknown error"
                    Toast.show(
                        message = importFailedFormat.replace("%1\$s", err),
                        type = ToastType.ERROR
                    )
                } finally {
                    isImporting = false
                }
            }
        }
    }

    AppDraggableDialog(
        onDismissRequest = {
            if (!isImporting) {
                onDismiss()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isImporting,
            dismissOnClickOutside = !isImporting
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
                    title = stringResource(Res.string.archive_import_title),
                    state = draggableState,
                    onClose = if (!isImporting) onDismiss else null
                )

                if (isInspecting) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.extraLarge),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(36.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 3.dp
                        )
                        Spacer(modifier = Modifier.height(spacing.medium))
                        Text(
                            text = stringResource(Res.string.archive_import_inspecting),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (inspectError != null) {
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
                                text = invalidArchiveFormat.replace("%1\$s", inspectError.orEmpty()),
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
                    val currentInspect = inspectResult
                    val entries = currentInspect?.fileEntries.orEmpty()
                    val selectedPageCount = remember(entries, excludedPaths, currentInspect) {
                        if (entries.isNotEmpty()) {
                            entries.count { it.category == ProjectArchiveFileCategory.PAGE && it.relativePath !in excludedPaths }
                        } else {
                            currentInspect?.pageCount ?: 0
                        }
                    }
                    val selectedAssetCount = remember(entries, excludedPaths, currentInspect) {
                        if (entries.isNotEmpty()) {
                            entries.count { it.category == ProjectArchiveFileCategory.ASSET && it.relativePath !in excludedPaths }
                        } else {
                            currentInspect?.assetCount ?: 0
                        }
                    }
                    val selectedEstimatedBytes = remember(entries, excludedPaths, currentInspect) {
                        if (entries.isNotEmpty()) {
                            entries.filter { it.relativePath !in excludedPaths }.sumOf { it.sizeBytes }
                        } else {
                            currentInspect?.estimatedRawBytes ?: 0L
                        }
                    }
                    val excludedTreeCount = remember(allExportableLeafPaths, excludedPaths) {
                        allExportableLeafPaths.count { it in excludedPaths }
                    }
                    val fileName = archivePath.replace('\\', '/').substringAfterLast('/')
                    val archiveSizeBytes = currentInspect?.archiveSizeBytes ?: 0L

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
                    ) {
                        Column(modifier = Modifier.padding(spacing.small)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Archive,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(spacing.small))
                                Text(
                                    text = fileName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(spacing.small))
                                if (archiveSizeBytes > 0L) {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
                                    ) {
                                        Text(
                                            text = stringResource(
                                                Res.string.archive_import_package_size,
                                                formatBytes(archiveSizeBytes)
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (hasAiSessions) {
                                    Spacer(modifier = Modifier.width(spacing.extraSmall))
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                    ) {
                                        Text(
                                            text = stringResource(Res.string.archive_contains_ai_sessions),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(spacing.extraSmall))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(
                                        Res.string.archive_import_summary_dynamic,
                                        selectedPageCount,
                                        selectedAssetCount,
                                        formatBytes(selectedEstimatedBytes)
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                                if (excludedTreeCount > 0) {
                                    Spacer(modifier = Modifier.width(spacing.small))
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                                    ) {
                                        Text(
                                            text = stringResource(Res.string.archive_import_excluded_hint, excludedTreeCount),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
                    ) {
                        Text(
                            text = stringResource(Res.string.archive_import_target_name),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        SelectAllOutlinedTextField(
                            value = targetName,
                            onValueChange = { if (!isImporting) targetName = it },
                            placeholder = { Text(stringResource(Res.string.archive_import_target_name)) },
                            singleLine = true,
                            enabled = !isImporting,
                            isError = isNameInvalid,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (isNameInvalid) {
                            Text(
                                text = stringResource(Res.string.archive_import_name_invalid),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(start = spacing.extraSmall, top = 2.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(spacing.small))

                        val isDefaultDir = targetParentDir.equals(defaultParentDir, ignoreCase = true)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(Res.string.archive_import_target_dir),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (isDefaultDir) {
                                Spacer(modifier = Modifier.width(spacing.extraSmall))
                                Surface(
                                    shape = RoundedCornerShape(3.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                ) {
                                    Text(
                                        text = stringResource(Res.string.archive_import_default_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SelectAllOutlinedTextField(
                                value = targetParentDir,
                                onValueChange = { if (!isImporting) targetParentDir = it },
                                placeholder = { Text(stringResource(Res.string.archive_import_target_dir)) },
                                singleLine = true,
                                enabled = !isImporting,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(spacing.small))
                            AppButton(
                                onClick = { pickDir() },
                                text = stringResource(Res.string.archive_import_browse_dir),
                                variant = AppButtonVariant.OUTLINED,
                                enabled = !isImporting,
                                tooltip = stringResource(Res.string.archive_import_browse_dir)
                            )
                        }
                    }

                    ProjectExportTreeSection(
                        roots = treeRoots,
                        expandedIds = expandedIds,
                        excludedPaths = excludedPaths,
                        enabled = !isImporting,
                        onToggleExpand = handleToggleExpand,
                        onToggleCheck = handleToggleCheck,
                        onSelectAll = { if (!isImporting) excludedPaths = excludedPaths - allExportableLeafPaths },
                        onDeselectAll = { if (!isImporting) excludedPaths = excludedPaths + allExportableLeafPaths },
                        onExpandAll = { expandedIds = allDirectoryIds },
                        onCollapseAll = { expandedIds = emptySet() },
                        titleText = stringResource(Res.string.archive_import_tree_title),
                        emptyText = stringResource(Res.string.archive_import_tree_empty),
                        modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
                    )

                    if (hasAiSessions) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isImporting) {
                                        handleAiSessionsToggle(!includeAiSessions)
                                    }
                                    .padding(horizontal = spacing.small, vertical = 4.dp)
                            ) {
                                Checkbox(
                                    checked = includeAiSessions,
                                    onCheckedChange = { handleAiSessionsToggle(it) },
                                    enabled = !isImporting,
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                                Spacer(modifier = Modifier.width(spacing.extraSmall))
                                Text(
                                    text = stringResource(Res.string.archive_import_include_ai_sessions),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isImporting) {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }

                    if (isConflict) {
                        Spacer(modifier = Modifier.height(spacing.extraSmall))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.medium)
                        ) {
                            Column(modifier = Modifier.padding(spacing.small)) {
                                Text(
                                    text = stringResource(Res.string.archive_import_conflict_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !isImporting) {
                                            conflictResolution = ProjectImportConflictStrategy.KEEP_BOTH
                                        }
                                        .padding(vertical = 2.dp)
                                ) {
                                    RadioButton(
                                        selected = conflictResolution == ProjectImportConflictStrategy.KEEP_BOTH,
                                        onClick = { if (!isImporting) conflictResolution = ProjectImportConflictStrategy.KEEP_BOTH },
                                        enabled = !isImporting,
                                        colors = RadioButtonDefaults.colors(
                                            selectedColor = MaterialTheme.colorScheme.primary
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(spacing.extraSmall))
                                    Text(
                                        text = stringResource(
                                            Res.string.archive_import_conflict_keep_both,
                                            resolvedUniqueName
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !isImporting) {
                                            conflictResolution = ProjectImportConflictStrategy.OVERWRITE
                                        }
                                        .padding(vertical = 2.dp)
                                ) {
                                    RadioButton(
                                        selected = conflictResolution == ProjectImportConflictStrategy.OVERWRITE,
                                        onClick = { if (!isImporting) conflictResolution = ProjectImportConflictStrategy.OVERWRITE },
                                        enabled = !isImporting,
                                        colors = RadioButtonDefaults.colors(
                                            selectedColor = MaterialTheme.colorScheme.error
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(spacing.extraSmall))
                                    Text(
                                        text = stringResource(Res.string.archive_import_conflict_overwrite),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (conflictResolution == ProjectImportConflictStrategy.OVERWRITE) {
                                    Text(
                                        text = stringResource(
                                            Res.string.archive_import_conflict_overwrite_confirm,
                                            trimmedName
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(start = 36.dp, top = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (isImporting) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.medium, vertical = spacing.small)
                        ) {
                            val clampedProgress = progressFraction.coerceIn(0f, 1f)
                            if (progressTotal > 0 || progressTotalBytes > 0L) {
                                LinearProgressIndicator(
                                    progress = { clampedProgress },
                                    modifier = Modifier.fillMaxWidth().height(6.dp)
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().height(6.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(spacing.extraSmall))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(
                                        Res.string.archive_import_progress,
                                        progressCurrent,
                                        progressTotal,
                                        currentExtractingFile
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(spacing.small))
                                val percent = (clampedProgress * 100f).toInt().coerceIn(0, 100)
                                val byteText = if (progressTotalBytes > 0L) {
                                    "$percent% · ${formatBytes(progressBytes)} / ${formatBytes(progressTotalBytes)}"
                                } else {
                                    "$percent%"
                                }
                                Text(
                                    text = byteText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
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
                            enabled = !isImporting,
                            tooltip = stringResource(Res.string.archive_cancel)
                        )
                        Spacer(modifier = Modifier.width(spacing.small))
                        AppButton(
                            onClick = handleImport,
                            text = stringResource(Res.string.archive_import_action),
                            variant = AppButtonVariant.PRIMARY,
                            enabled = !isImporting && !isNameInvalid && targetParentDir.isNotBlank(),
                            isLoading = isImporting,
                            tooltip = stringResource(Res.string.archive_import_action)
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
