package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.UIStudioViewModel
import com.uiforge.ui.uistudio.dialog.UIStudioRenameDialog
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 视图面板关联弹窗宿主（新建/重命名/删除视图与逻辑文件夹）
 */
@Composable
fun UIStudioViewsPanelDialogs(
    viewModel: UIStudioViewModel,
    templateRepo: TemplateRepository
) {
    val state = viewModel.state

    if (state.isNewViewFolderDialogVisible) {
        UIStudioRenameDialog(
            title = if (state.targetParentViewFolderId != null) {
                stringResource(Res.string.view_folder_new_sub_title)
            } else {
                stringResource(Res.string.view_folder_new_title)
            },
            initialName = "",
            onConfirm = { folderName ->
                viewModel.pageManager.createViewFolder(folderName, templateRepo)
            },
            onDismiss = { viewModel.pageManager.closeNewViewFolderDialog() }
        )
    }

    state.renamingViewFolder?.let { folder ->
        UIStudioRenameDialog(
            title = stringResource(Res.string.view_folder_rename_title),
            initialName = folder.name,
            onConfirm = { newName ->
                viewModel.pageManager.commitRenameViewFolder(folder.id, newName, templateRepo)
            },
            onDismiss = { viewModel.pageManager.cancelRenameViewFolder() }
        )
    }

    state.deletingViewFolder?.let { folder ->
        AppConfirmDialog(
            title = stringResource(Res.string.view_folder_delete_title),
            message = stringResource(Res.string.view_folder_delete_msg, folder.name),
            confirmText = stringResource(Res.string.action_delete),
            isDestructive = true,
            onConfirm = { viewModel.pageManager.confirmDeleteViewFolder(templateRepo) },
            onDismiss = { viewModel.pageManager.cancelDeleteViewFolder() }
        )
    }

    state.renamingView?.let { page ->
        UIStudioRenameDialog(
            title = stringResource(Res.string.view_rename_title),
            initialName = page.displayName,
            onConfirm = { newName ->
                viewModel.canvasEditor.commitRenameView(page.id, newName, templateRepo)
                viewModel.viewport.saveWorkspaceLayout()
            },
            onDismiss = { viewModel.canvasEditor.cancelRenameView() }
        )
    }

    state.deletingView?.let { page ->
        AppConfirmDialog(
            title = stringResource(Res.string.view_delete_title),
            message = stringResource(Res.string.view_delete_msg, page.id),
            confirmText = stringResource(Res.string.action_delete),
            isDestructive = true,
            onConfirm = { viewModel.pageManager.confirmDeleteView(templateRepo) },
            onDismiss = { viewModel.pageManager.cancelDeleteView() }
        )
    }

    if (state.deletingViewIds.isNotEmpty() || state.deletingViewFolderIds.isNotEmpty()) {
        val folderCount = state.deletingViewFolderIds.size
        val viewCount = state.deletingViewIds.size
        val totalCount = folderCount + viewCount
        val title = when {
            folderCount > 0 && viewCount > 0 -> stringResource(Res.string.uistudio_views_mixed_delete_title, totalCount)
            folderCount > 0 -> stringResource(Res.string.uistudio_views_folders_delete_title, folderCount)
            else -> stringResource(Res.string.uistudio_views_batch_delete_title, viewCount)
        }
        val message = when {
            folderCount > 0 && viewCount > 0 -> stringResource(Res.string.uistudio_views_mixed_delete_desc, folderCount, viewCount)
            folderCount > 0 -> stringResource(Res.string.uistudio_views_folders_delete_desc, folderCount)
            else -> stringResource(Res.string.uistudio_views_batch_delete_desc, viewCount)
        }
        AppConfirmDialog(
            title = title,
            message = message,
            confirmText = stringResource(Res.string.action_delete),
            isDestructive = true,
            onConfirm = { viewModel.pageManager.confirmDeleteViewSelection(templateRepo) },
            onDismiss = { viewModel.pageManager.cancelDeleteViews() }
        )
    }

    // 脏页面关闭确认弹窗（支持单页与多页批量关闭保护）
    if (state.pendingCloseViewIds.isNotEmpty()) {
        val dirtyIds = state.pendingCloseViewIds.filter { it in state.dirtyPageIds }
        if (dirtyIds.isNotEmpty()) {
            val spacing = LocalAppSpacing.current
            val message = if (dirtyIds.size == 1) {
                stringResource(Res.string.uistudio_close_dirty_msg, dirtyIds.first())
            } else {
                stringResource(
                    Res.string.uistudio_close_dirty_multi_msg,
                    dirtyIds.size,
                    dirtyIds.joinToString(", ")
                )
            }
            AppDraggableAlertDialog(
                onDismissRequest = { viewModel.pageManager.cancelClosePendingPages() },
                modifier = Modifier.width(spacing.dialogConfigWidth),
                title = { Text(stringResource(Res.string.uistudio_close_dirty_title)) },
                text = { Text(message) },
                confirmButton = {
                    AppButton(
                        text = stringResource(Res.string.uistudio_action_save_and_close),
                        variant = AppButtonVariant.PRIMARY,
                        onClick = { viewModel.pageManager.confirmSaveAndClosePendingPages(templateRepo) }
                    )
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                        AppButton(
                            text = stringResource(Res.string.dialog_action_cancel),
                            variant = AppButtonVariant.GHOST,
                            onClick = { viewModel.pageManager.cancelClosePendingPages() }
                        )
                        AppButton(
                            text = stringResource(Res.string.uistudio_action_discard_close),
                            variant = AppButtonVariant.DESTRUCTIVE_OUTLINED,
                            onClick = { viewModel.pageManager.confirmDiscardAndClosePendingPages() }
                        )
                    }
                }
            )
        }
    }
}
