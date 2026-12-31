package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.model.app.AppScreen
import com.uiforge.model.app.SettingCategory
import com.uiforge.model.assetsheet.NormalizedAssetItem
import com.uiforge.model.export.EmbeddedPreviewPresentation
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.ImageScaleMode
import com.uiforge.model.ui.NinePatchConfig
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.dialog.archive.ProjectExportDialog
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.UIStudioViewModel
import com.uiforge.ui.uistudio.chat.UIProjectAiStudioDialog
import com.uiforge.ui.uistudio.component.property.ListDataEditorDialog
import com.uiforge.ui.uistudio.dialog.*
import com.uiforge.ui.uistudio.dialog.BitmapFontManagerDialog
import com.uiforge.ui.uistudio.dialog.ExportWarningConfirmDialog
import com.uiforge.ui.uistudio.model.AiGeneratedAssetEntry
import com.uiforge.ui.uistudio.model.AssetAtlasExportMode
import com.uiforge.ui.uistudio.verify.AssetSliceVerifyDialog
import com.uiforge.utils.deleteLocalFile
import com.uiforge.utils.findBlockById
import com.uiforge.utils.readLocalFileBytes
import com.uiforge.utils.toImageBitmap
import com.uiforge.viewmodel.AppViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * UI Studio 全局顶层弹窗与悬浮拖拽镜像统一宿主组件。
 * 集中管理工程弹窗、切片流程弹窗、AI 排版确认、未保存导出拦截弹窗等覆层渲染。
 */
@Composable
fun UIStudioDialogHost(
    viewModel: UIStudioViewModel,
    appViewModel: AppViewModel,
    templateRepository: TemplateRepository
) {
    val state = viewModel.state
    val spacing = LocalAppSpacing.current
    val isBitmapFontDialogOpen by viewModel.bitmapFonts.isManagerDialogOpen.collectAsState()
    val bitmapFontList by viewModel.bitmapFonts.fonts.collectAsState()
    val initialBitmapFontId by viewModel.bitmapFonts.selectedFontId.collectAsState()
    var pendingSliceItems by remember { mutableStateOf<List<NormalizedAssetItem>?>(null) }
    var isSaveLocationDialogOpen by remember { mutableStateOf(false) }
    var customSliceSubPath by remember { mutableStateOf("") }

    val currentTargetFolderDisplayName = remember(customSliceSubPath, state.selectedFolderId, state.assetLibrary.folders) {
        if (customSliceSubPath.isNotBlank()) {
            customSliceSubPath
        } else {
            val f = state.assetLibrary.folders.find { it.id == state.selectedFolderId }
            f?.name ?: "根目录"
        }
    }

    // 挂载新建视图界面弹窗
    if (state.isNewViewDialogVisible) {
        NewViewDialog(
            defaultWidth = state.canvasWidth,
            defaultHeight = state.canvasHeight,
            existingViewIds = state.project?.studioPages?.map { it.id } ?: emptyList(),
            initialName = state.newViewDialogInitialName,
            onDismiss = { viewModel.pageManager.closeNewViewDialog() },
            onConfirm = { name, w, h ->
                viewModel.pageManager.createView(name, w, h, templateRepository)
            }
        )
    }

    // 挂载新建素材文件夹弹窗
    if (state.isNewFolderDialogVisible) {
        NewFolderDialog(
            onDismiss = { viewModel.assetLibrary.closeNewFolderDialog() },
            onConfirm = { name ->
                viewModel.assetLibrary.createAssetFolder(name)
            }
        )
    }

    // 挂载项目级 AI Studio 智能工作台全景弹窗 (0.92f 视口规格)
    if (state.isAiChatDialogVisible) {
        UIProjectAiStudioDialog(
            viewModel = viewModel,
            appViewModel = appViewModel,
            onDismiss = { viewModel.pageManager.closeAiChatDialog() }
        )
    }

    // 挂载未完成切片草稿恢复对话框
    if (state.isDraftPromptVisible) {
        val draft = state.importDraft
        if (draft != null) {
            AssetImportDraftDialog(
                draft = draft,
                onResume = { viewModel.resumeDraft() },
                onDiscard = { viewModel.discardDraft() }
            )
        }
    }

    // 挂载导入图集配置与解析预览弹窗 (阶段二)
    if (state.isImportSheetDialogVisible) {
        ImportAssetSheetDialog(
            viewModel = viewModel,
            onProceedToVerify = {
                viewModel.sliceImport.proceedToVerifyDialog()
            }
        )
    }

    // 挂载切图前交互式预审与微调弹窗 (阶段三)
    if (state.isVerifySliceDialogVisible) {
        AssetSliceVerifyDialog(
            visible = state.isVerifySliceDialogVisible,
            imagePath = state.sourceImagePath,
            initialItems = state.verifySliceItems,
            autoRemoveBg = state.autoRemoveBgOnSlice,
            onToggleAutoRemoveBg = { viewModel.assetLibrary.updateAutoRemoveBgOnSlice(it) },
            onDismiss = { viewModel.sliceImport.closeVerifySliceDialog() },
            onConfirmSlice = { items ->
                pendingSliceItems = items
            },
            onSaveDraft = { items -> viewModel.saveDraft(items) },
            mattingSourceImage = { bytes, onProgress -> viewModel.sliceImport.mattingSourceImage(bytes, onProgress) },
            targetFolderDisplayName = currentTargetFolderDisplayName,
            onSelectTargetFolder = { isSaveLocationDialogOpen = true }
        )
    }

    // 挂载确认切片前置保存位置弹窗
    if (isSaveLocationDialogOpen || pendingSliceItems != null) {
        SaveChatImageToAssetDialog(
            isOpen = true,
            initialFileName = "",
            folders = state.assetLibrary.folders,
            showFileNameField = false,
            titleText = stringResource(Res.string.slice_save_dialog_title),
            showRemoveBgOption = !viewModel.sliceImport.isPreMattingApplied,
            initialRemoveBgChecked = true,
            onDismissRequest = {
                isSaveLocationDialogOpen = false
                pendingSliceItems = null
            },
            onConfirmSaveWithOptions = { _, subPath, removeBgAfterSlice ->
                customSliceSubPath = subPath
                val selectedFolderId = if (subPath.isNotBlank()) {
                    state.assetLibrary.folders.find { it.name.equals(subPath, ignoreCase = true) }?.id
                } else null

                val pending = pendingSliceItems
                if (pending != null) {
                    viewModel.sliceImport.onConfirmSlice(
                        items = pending,
                        repo = templateRepository,
                        onProjectUpdated = { updatedProject ->
                            appViewModel.loadProject(updatedProject.projectId, updatedProject)
                        },
                        targetSubPath = subPath,
                        targetFolderId = selectedFolderId,
                        removeBgAfterSlice = removeBgAfterSlice
                    )
                    pendingSliceItems = null
                }
                isSaveLocationDialogOpen = false
            }
        )
    }

    // 挂载切片中全景进度遮罩 (阶段四)
    if (state.isSlicingAssets) {
        AssetSlicingProgressOverlay(
            progress = state.sliceProgress,
            statusText = state.sliceStatusText,
            stage = state.sliceCurrentStage,
            taskItems = state.sliceTaskItems,
            currentItemName = state.sliceCurrentItemName,
            startTimeMillis = state.sliceStartTimeMillis
        )
    }

    // 顶层全局悬浮拖拽光标跟随镜像 (Drag Ghost Badge)
    val draggedAsset = remember(state.draggedAssetHash, state.assetLibrary.items) {
        state.assetLibrary.items.find { it.hash == state.draggedAssetHash }
    }
    UIStudioDragGhostBadge(
        asset = draggedAsset,
        cursorPos = state.dragCursorPosition
    )

    // 顶层全局悬浮页面拖拽光标跟随胶囊 (Page Drag Ghost Badge)
    UIStudioPageDragGhostBadge(
        pageId = state.draggedPageId,
        cursorPos = state.dragCursorPosition,
        selectedCount = state.draggedPageIds.size.coerceAtLeast(1)
    )

    // 挂载最大工具轮询续轮确认弹窗
    if (state.showMaxToolRoundsContinueDialog) {
        AppDraggableAlertDialog(
            onDismissRequest = { viewModel.aiAgent.cancelToolLoop() },
            modifier = Modifier.width(spacing.dialogAlertWidth),
            title = { Text("工具轮询上限提醒") },
            text = {
                Text(
                    "AI Agent 已达到当前单次最大轮询上限（${state.currentToolLoopRound} 轮），当前仍在全力推演中。\n\n是否继续追加 ${state.maxToolLoopRoundLimit} 轮继续推演？"
                )
            },
            confirmButton = {
                AppButton(
                    text = "继续执行 (+${state.maxToolLoopRoundLimit}轮)",
                    onClick = { viewModel.aiAgent.continueToolLoop() },
                    tier = AppButtonTier.STANDARD,
                    variant = AppButtonVariant.PRIMARY
                )
            },
            dismissButton = {
                AppButton(
                    text = "停止推演",
                    onClick = { viewModel.aiAgent.cancelToolLoop() },
                    tier = AppButtonTier.STANDARD,
                    variant = AppButtonVariant.GHOST
                )
            }
        )
    }

    val windowActions = com.uiforge.extension.LocalProjectWindowActions.current
    // 挂载退出/切换未保存确认弹窗 (三选：保存并退出(切换) / 不保存退出(切换) / 取消)
    if (state.showExitConfirmDialog) {
        val isSwitch = state.exitConfirmIsSwitch
        AppDraggableAlertDialog(
            onDismissRequest = { viewModel.dismissExitDialog() },
            modifier = Modifier.width(spacing.dialogConfigWidth),
            title = {
                Text(
                    if (isSwitch) {
                        stringResource(Res.string.workspace_switch_confirm_title)
                    } else {
                        "提醒"
                    }
                )
            },
            text = {
                Text(
                    if (isSwitch) {
                        stringResource(Res.string.workspace_switch_confirm_message)
                    } else {
                        "项目有未保存的修改或视口调整，是否保存后退出？"
                    }
                )
            },
            confirmButton = {
                AppButton(
                    text = if (isSwitch) {
                        stringResource(Res.string.workspace_switch_confirm_save)
                    } else {
                        "保存并退出"
                    },
                    onClick = {
                        viewModel.saveProject(templateRepository)
                        if (isSwitch) {
                            val proceed = viewModel.consumePendingSwitchAction()
                            viewModel.dismissExitDialog()
                            proceed?.invoke()
                        } else {
                            viewModel.dismissExitDialog()
                            if (windowActions.isMultiWindowMode) {
                                windowActions.closeCurrentWorkspace()
                            } else {
                                appViewModel.navigateTo(AppScreen.PROJECT_MANAGER)
                            }
                        }
                    },
                    tier = AppButtonTier.STANDARD,
                    variant = AppButtonVariant.PRIMARY
                )
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                    AppButton(
                        text = if (isSwitch) {
                            stringResource(Res.string.workspace_switch_confirm_discard)
                        } else {
                            "不保存退出"
                        },
                        onClick = {
                            if (isSwitch) {
                                val proceed = viewModel.consumePendingSwitchAction()
                                viewModel.dismissExitDialog()
                                proceed?.invoke()
                            } else {
                                viewModel.dismissExitDialog()
                                if (windowActions.isMultiWindowMode) {
                                    windowActions.closeCurrentWorkspace()
                                } else {
                                    appViewModel.navigateTo(AppScreen.PROJECT_MANAGER)
                                }
                            }
                        },
                        tier = AppButtonTier.STANDARD,
                        variant = AppButtonVariant.OUTLINED
                    )
                    AppButton(
                        text = stringResource(Res.string.game_activation_btn_cancel),
                        onClick = { viewModel.dismissExitDialog() },
                        tier = AppButtonTier.STANDARD,
                        variant = AppButtonVariant.GHOST
                    )
                }
            }
        )
    }

    // 挂载 AI 生成界面排版应用确认弹窗 (当 AI 全景弹窗关闭时的全局宿主兜底)
    val pendingLayout = state.pendingLayoutResult
    if (pendingLayout != null && !state.isAiChatDialogVisible) {
        ApplyLayoutConfirmDialog(
            layoutResult = pendingLayout,
            currentViewName = state.currentView?.id ?: "当前视图",
            existingViewNames = state.project?.studioPages?.map { it.id } ?: emptyList(),
            onDismiss = { viewModel.aiLayout.cancelApplyLayout() },
            onConfirm = { replaceCurrent, customName ->
                viewModel.aiLayout.confirmApplyLayout(replaceCurrent, customName)
            }
        )
    }

    if (state.isGameActivationDialogVisible) {
        GameProjectActivationDialog(
            viewModel = viewModel,
            templateRepo = templateRepository,
            onOpenServerSettings = { appViewModel.openSettings(SettingCategory.SERVER) }
        )
    }

    // 内置 Chromium (JCEF) 预览宿主（仅独立桌面窗口形态）
    val embeddedPreviewUrl = state.embeddedPreviewUrl
    if (embeddedPreviewUrl != null && state.embeddedPreviewPresentation == EmbeddedPreviewPresentation.WINDOW) {
        viewModel.gameExport.embeddedPreviewBridge.RenderPreviewHost(
            url = embeddedPreviewUrl,
            presentation = EmbeddedPreviewPresentation.WINDOW,
            title = state.embeddedPreviewTitle.ifBlank { "UIForge" },
            reloadSeq = state.embeddedPreviewReloadSeq,
            onDismiss = { viewModel.gameExport.dismissEmbeddedPreview() },
            onOpenExternal = { com.uiforge.getPlatform().openInBrowser(embeddedPreviewUrl) }
        )
    }

    // 未保存页面修改拦截提示：导出/初始化/运行预览前确认自动保存
    if (state.pendingExportAction != null) {
        val dirtyNames = state.dirtyPageIds.toList()
        val message = if (dirtyNames.isNotEmpty()) {
            stringResource(Res.string.uistudio_export_dirty_msg, dirtyNames.joinToString(", "))
        } else {
            stringResource(Res.string.uistudio_export_dirty_generic_msg)
        }
        AppConfirmDialog(
            title = stringResource(Res.string.uistudio_export_dirty_title),
            message = message,
            confirmText = stringResource(Res.string.uistudio_action_save_and_export),
            onConfirm = { viewModel.gameExport.confirmPendingExportWithAutoSave(templateRepository) },
            onDismiss = { viewModel.gameExport.cancelPendingExport() }
        )
    }

    val pendingExportWarning = state.pendingExportWarningConfirm
    if (pendingExportWarning != null) {
        ExportWarningConfirmDialog(
            pending = pendingExportWarning,
            onConfirm = { viewModel.gameExport.confirmPendingExportWithWarnings(templateRepository) },
            onDismiss = { viewModel.gameExport.cancelPendingExportWarning() }
        )
    }

    // 历史操作记录弹窗 (HistoryPanelDialog UI Studio 专属重构版)
    if (state.isHistoryDialogVisible) {
        UIStudioHistoryDialog(
            undoStack = state.undoStack,
            redoStack = state.redoStack,
            maxHistorySteps = state.maxHistorySteps,
            onJumpToHistory = { entryId -> viewModel.canvasEditor.jumpToHistory(entryId) },
            onResetToInitial = { viewModel.canvasEditor.resetToInitialHistory() },
            onDismiss = { viewModel.canvasEditor.closeHistoryDialog() }
        )
    }

    // 图片编辑器弹窗 (双击素材库图片或画布 IMAGE 图元触发)
    val imageEditTarget = state.editingImageTarget
    if (imageEditTarget != null) {
        val currentAsset = state.assetLibrary.items.firstOrNull { it.hash == imageEditTarget.assetHash }
        val atlasExportMode = currentAsset?.atlasExportMode ?: AssetAtlasExportMode.DEFAULT
        val atlasGroup = currentAsset?.atlasGroup.orEmpty()
        val existingAtlasGroups = remember(state.assetLibrary.items) {
            state.assetLibrary.collectExistingAtlasGroups()
        }

        val targetBlock = if (imageEditTarget.blockId != null) {
            state.project?.studioPages?.firstNotNullOfOrNull { page ->
                page.blocks.findBlockById(imageEditTarget.blockId) as? UIStudioBlock
            } ?: (state.currentView?.blocks?.findBlockById(imageEditTarget.blockId) as? UIStudioBlock)
        } else null
        val imageProps = targetBlock?.properties as? BlockProperties.ImageProperties
        val initialScaleMode = imageProps?.scaleMode ?: ImageScaleMode.NONE
        val initialNinePatchConfig = imageProps?.ninePatchConfig ?: NinePatchConfig()

        UIStudioImageEditorDialog(
            target = imageEditTarget,
            atlasExportMode = atlasExportMode,
            atlasGroup = atlasGroup,
            existingAtlasGroups = existingAtlasGroups,
            allAssets = state.assetLibrary.items,
            initialScaleMode = initialScaleMode,
            initialNinePatchConfig = initialNinePatchConfig,
            onTextureSetChange = { mode, group ->
                imageEditTarget.assetHash?.let { hash ->
                    viewModel.assetLibrary.updateAssetTextureSet(hash, mode, group, templateRepository)
                }
            },
            onSaveCustomAtlasGroups = { groups, renamed, deleted ->
                viewModel.assetLibrary.saveCustomAtlasGroups(groups, renamed, deleted)
            },
            onDismiss = { viewModel.assetLibrary.closeImageEditor() },
            onApplyResult = { editedBytes, overwriteOriginal, scaleMode, ninePatchConfig ->
                if (imageEditTarget.blockId != null) {
                    viewModel.canvasEditor.updateBlockImageScaleConfig(
                        imageEditTarget.blockId,
                        scaleMode,
                        ninePatchConfig
                    )
                }
                if (editedBytes != null) {
                    viewModel.assetLibrary.applyEditedImage(
                        target = imageEditTarget,
                        editedBytes = editedBytes,
                        overwriteOriginal = overwriteOriginal,
                        repo = templateRepository,
                        onBlockUpdated = { blockId, newHash ->
                            viewModel.canvasEditor.updateBlockImageBinding(blockId, newHash)
                        }
                    )
                } else {
                    viewModel.assetLibrary.closeImageEditor()
                }
            }
        )
    }

    // AI 生图资产管理弹窗 (专职查看 AI 返回生成的图片、跳转对话位置、保存至素材库，不可直接添加到画布)
    if (state.isAiAssetGalleryVisible) {
        val coroutineScope = rememberCoroutineScope()
        var pendingSaveGalleryEntry by remember { mutableStateOf<AiGeneratedAssetEntry?>(null) }

        UIStudioAiAssetGalleryDialog(
            currentSessionId = state.currentChatSessionId,
            collectAssets = { scopeToCurrent ->
                viewModel.chatSession.collectAiGeneratedAssets(scopeToCurrent)
            },
            onJumpToChatMessage = { sessionId, messageId ->
                viewModel.chatSession.jumpToChatMessage(sessionId, messageId)
            },
            onSaveToAssetLibrary = { entry ->
                pendingSaveGalleryEntry = entry
            },
            onRemoveBackground = { entry ->
                val resultBytes = viewModel.assetLibrary.removeBgForChatImageBytes(entry.imageUri)
                if (resultBytes != null) {
                    val rawName = entry.imageUri.substringAfterLast('/').substringAfterLast('\\')
                        .substringBeforeLast('.').ifBlank { "ai_nobg" }
                    viewModel.assetLibrary.saveChatImageToAssetLibrary(
                        imageBytes = resultBytes,
                        fileName = "${rawName}_nobg.png",
                        isPng = true
                    )
                }
            },
            onDeleteEntry = { entry ->
                coroutineScope.launch {
                    deleteLocalFile(entry.imageUri)
                    viewModel.chatSession.clearGeneratedImageReference(entry.imageUri)
                }
            },
            onDismiss = { viewModel.chatSession.closeAiAssetGallery() }
        )

        val saveEntry = pendingSaveGalleryEntry
        if (saveEntry != null) {
            val defaultName = saveEntry.imageUri.substringAfterLast('/').substringAfterLast('\\')
                .ifBlank { "ai_generated_${com.uiforge.getCurrentTimeMillis() % 10000}.png" }
            SaveChatImageToAssetDialog(
                isOpen = true,
                initialFileName = defaultName,
                folders = state.assetLibrary.folders,
                onDismissRequest = { pendingSaveGalleryEntry = null },
                onConfirmSave = { fileName, subPath ->
                    pendingSaveGalleryEntry = null
                    coroutineScope.launch {
                        val bytes = readLocalFileBytes(saveEntry.imageUri) ?: return@launch
                        val isPng = fileName.lowercase().endsWith(".png")
                        viewModel.assetLibrary.saveChatImageToAssetLibrary(
                            imageBytes = bytes,
                            fileName = fileName,
                            subPath = subPath,
                            isPng = isPng
                        )
                    }
                }
            )
        }
    }

    // 挂载列表数据全功能编辑器浮窗 (从属性面板彻底收归至全局顶层，舒展至全屏视口 92% 规格)
    val editingBlockId = state.editingListDataBlockId
    if (editingBlockId != null) {
        val targetBlock = state.currentView?.blocks?.let { blocks ->
            fun findBlock(list: List<UIStudioBlock>): UIStudioBlock? {
                for (b in list) {
                    if (b.id == editingBlockId) return b
                    val found = findBlock(b.children)
                    if (found != null) return found
                }
                return null
            }
            findBlock(blocks)
        }

        if (targetBlock != null) {
            val listProps = targetBlock.properties as? BlockProperties.ListProperties
            if (listProps != null) {
                val availableAssetPaths = remember(state.assetLibrary.items) {
                    state.assetLibrary.items.mapNotNull { it.relativePath.takeIf { p -> p.isNotBlank() } }
                }

                ListDataEditorDialog(
                    initialItems = listProps.listItems,
                    initialClearDataOnExport = listProps.clearDataOnExport,
                    defaultItem = listProps.defaultItem,
                    availablePages = state.project?.studioPages?.map { it.id } ?: emptyList(),
                    availableAssetPaths = availableAssetPaths,
                    assetItems = state.assetLibrary.items,
                    draggedPageId = state.draggedPageId,
                    draggedAssetHash = state.draggedAssetHash,
                    dragCursorPosition = state.dragCursorPosition,
                    onConfirm = { updatedItems, clearOnExport ->
                        viewModel.canvasEditor.updateBlockProperties(
                            blockId = targetBlock.id,
                            properties = listProps.copy(listItems = updatedItems, clearDataOnExport = clearOnExport),
                            repo = templateRepository
                        )
                    },
                    onDismiss = {
                        viewModel.canvasEditor.closeEditListDataDialog()
                    }
                )
            }
        }
    }

    // 挂载控制器完整属性编辑弹窗 (统一收归顶层宿主，支持拖拽与尺寸缓存)
    val editingController = viewModel.motionController.editingController
    if (editingController != null) {
        UIStudioControllerEditorDialog(
            controller = editingController,
            canPaste = viewModel.motionController.copiedController != null,
            onCopy = viewModel.motionController::copyController,
            onPaste = { viewModel.motionController.copiedController },
            onSave = { oldName, updated ->
                viewModel.motionController.updateController(oldName, updated)
            },
            onDelete = { ctrlName ->
                viewModel.motionController.closeControllerEditor()
                viewModel.motionController.deleteController(ctrlName)
            },
            onDismiss = { viewModel.motionController.closeControllerEditor() }
        )
    }

    // 挂载素材回收站管理弹窗
    if (state.showAssetRecycleBinDialog) {
        AssetRecycleBinDialog(
            entries = state.assetRecycleEntries,
            onOpenWithSystemApp = { entryId -> viewModel.assetLibrary.openRecycleBinEntry(entryId) },
            onRestore = { entryId -> viewModel.assetLibrary.restoreRecycleEntry(entryId) },
            onDelete = { entryId -> viewModel.assetLibrary.deleteRecycleEntry(entryId) },
            onClearAll = { viewModel.assetLibrary.clearRecycleBin() },
            onDismiss = { viewModel.assetLibrary.closeRecycleBinDialog() }
        )
    }

    // 挂载未保存导出工程包提示弹窗
    if (state.showExportArchiveDirtyDialog) {
        AppDraggableAlertDialog(
            onDismissRequest = {
                viewModel.state = viewModel.state.copy(showExportArchiveDirtyDialog = false)
            },
            modifier = Modifier.width(spacing.dialogConfirmWidth),
            title = { Text(stringResource(Res.string.uistudio_export_dirty_title)) },
            text = { Text(stringResource(Res.string.uistudio_export_archive_dirty_message)) },
            confirmButton = {
                AppButton(
                    onClick = {
                        viewModel.saveProject(templateRepository)
                        viewModel.state = viewModel.state.copy(
                            showExportArchiveDirtyDialog = false,
                            showProjectExportDialog = true
                        )
                    },
                    text = stringResource(Res.string.uistudio_action_save_and_export),
                    tier = AppButtonTier.STANDARD
                )
            },
            dismissButton = {
                AppButton(
                    onClick = {
                        viewModel.state = viewModel.state.copy(showExportArchiveDirtyDialog = false)
                    },
                    text = stringResource(Res.string.archive_cancel),
                    tier = AppButtonTier.STANDARD,
                    variant = AppButtonVariant.GHOST
                )
            }
        )
    }

    // 挂载工程压缩包导出弹窗
    if (state.showProjectExportDialog) {
        val currentProjectName = remember(state.project?.projectId, appViewModel.state.value.projectName) {
            val projId = state.project?.projectId
            if (!projId.isNullOrBlank()) projId else appViewModel.state.value.projectName
        }
        var resolvedExportDir by remember(currentProjectName) { mutableStateOf<String?>(null) }
        LaunchedEffect(currentProjectName) {
            resolvedExportDir = templateRepository.resolveProjectPhysicalDir(currentProjectName)
        }
        resolvedExportDir?.let { dir ->
            ProjectExportDialog(
                projectName = currentProjectName,
                projectDir = dir,
                templateRepo = templateRepository,
                onDismiss = {
                    viewModel.state = viewModel.state.copy(showProjectExportDialog = false)
                }
            )
        }
    }

    // 挂载位图字体管理弹窗 (BitmapFontManagerDialog)
    if (isBitmapFontDialogOpen) {
        val glyphBitmapCache = remember { mutableStateMapOf<String, ImageBitmap>() }
        LaunchedEffect(bitmapFontList, state.assetLibrary.items) {
            withContext(Dispatchers.Default) {
                val hashes = bitmapFontList.flatMap { font -> font.glyphs.map { it.assetHash } }.toSet()
                for (hash in hashes) {
                    if (hash.isBlank() || glyphBitmapCache.containsKey(hash)) continue
                    val path = viewModel.assetLibrary.findAssetByHash(hash)?.relativePath
                        ?: hash.takeIf { !it.startsWith("hash://") && (it.contains("/") || it.contains("\\")) }
                    if (!path.isNullOrBlank()) {
                        val bmp = readLocalFileBytes(path)?.toImageBitmap()
                        if (bmp != null) {
                            glyphBitmapCache[hash] = bmp
                        }
                    }
                }
            }
        }
        BitmapFontManagerDialog(
            fonts = bitmapFontList,
            assetItems = state.assetLibrary.items,
            initialFontId = initialBitmapFontId,
            resolveGlyphBitmap = { assetHash -> glyphBitmapCache[assetHash] },
            onDismiss = { viewModel.bitmapFonts.closeManagerDialog() },
            onCreateFont = { id, name -> viewModel.bitmapFonts.createFont(id, name) },
            onUpdateFontMeta = { viewModel.bitmapFonts.updateFontMeta(it) },
            onUpsertGlyph = { fontId, glyph -> viewModel.bitmapFonts.upsertGlyph(fontId, glyph) },
            onRemoveGlyph = { fontId, charCode -> viewModel.bitmapFonts.removeGlyph(fontId, charCode) },
            onDeleteFont = { fontId -> viewModel.bitmapFonts.deleteFont(fontId) }
        )
    }
}
