package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.topbar.TopBarItem
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.success
import com.uiforge.ui.theme.warning
import com.uiforge.ui.uistudio.UIStudioViewModel
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.action_save_layout
import uiforge.composeapp.generated.resources.ui_studio_btn_compile_export_tip
import uiforge.composeapp.generated.resources.ui_studio_btn_run_preview
import uiforge.composeapp.generated.resources.uistudio_export_settings_tip
import uiforge.composeapp.generated.resources.uistudio_history_tip
import uiforge.composeapp.generated.resources.uistudio_redo_tip
import uiforge.composeapp.generated.resources.uistudio_save_dirty_tip
import uiforge.composeapp.generated.resources.uistudio_undo_tip

/**
 * 构建 UI Studio 工作区顶部栏右侧专属工具项列表。
 *
 * @param viewModel UI Studio 视图模型
 * @param templateRepo 模板仓库实例
 * @return UI Studio 专属 TopBarItem 列表
 */
@Composable
fun uiStudioTopBarItems(
    viewModel: UIStudioViewModel,
    templateRepo: TemplateRepository
): List<TopBarItem> {
    val spacing = LocalAppSpacing.current
    val state = viewModel.state
    val isGameActivated = remember(state.project?.gameProjectPath, state.isGameActivationDialogVisible, state.project?.updatedAt) {
        val p = state.project?.gameProjectPath
        !p.isNullOrBlank() && viewModel.scaffoldBridge.isGameProjectActivated(p)
    }

    val saveLayoutText = stringResource(Res.string.action_save_layout)
    val saveDirtyTip = stringResource(Res.string.uistudio_save_dirty_tip, saveLayoutText)
    val runPreviewTip = stringResource(Res.string.ui_studio_btn_run_preview)
    val compileExportTip = stringResource(Res.string.ui_studio_btn_compile_export_tip)
    val isExportBusy = state.isRunningPreview || state.isCompilingExport
    val exportSettingsTip = stringResource(Res.string.uistudio_export_settings_tip)
    val undoTip = stringResource(Res.string.uistudio_undo_tip)
    val redoTip = stringResource(Res.string.uistudio_redo_tip)

    return listOf(
        // 1. 撤销按钮 (Ctrl+Z)
        TopBarItem("undo") {
            AppIconButton(
                imageVector = Icons.AutoMirrored.Filled.Undo,
                onClick = { viewModel.canvasEditor.undo() },
                enabled = state.canUndo,
                tier = AppIconButtonTier.LARGE,
                tooltip = undoTip,
                tint = if (state.canUndo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            )
        },
        // 4. 重做按钮 (Ctrl+Y)
        TopBarItem("redo") {
            AppIconButton(
                imageVector = Icons.AutoMirrored.Filled.Redo,
                onClick = { viewModel.canvasEditor.redo() },
                enabled = state.canRedo,
                tier = AppIconButtonTier.LARGE,
                tooltip = redoTip,
                tint = if (state.canRedo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            )
        },
        // 4.5 立即查看操作历史步骤弹窗入口
        TopBarItem("history") {
            AppIconButton(
                imageVector = Icons.Default.History,
                onClick = { viewModel.canvasEditor.openHistoryDialog() },
                tier = AppIconButtonTier.LARGE,
                tooltip = stringResource(Res.string.uistudio_history_tip, state.undoStack.size, state.maxHistorySteps),
                tint = if (state.undoStack.isNotEmpty() || state.redoStack.isNotEmpty()) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        },
        // 4.8 强制全量编译导出按钮
        TopBarItem("compile_export") {
            AppIconButton(
                imageVector = Icons.Default.Build,
                onClick = { viewModel.gameExport.onCompileExportClicked(templateRepo) },
                enabled = !isExportBusy,
                isLoading = state.isCompilingExport,
                tier = AppIconButtonTier.LARGE,
                tooltip = compileExportTip,
                tint = if (isGameActivated) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        },
        // 5. 运行游戏预览按钮
        TopBarItem("run_preview") {
            AppIconButton(
                imageVector = Icons.Default.PlayArrow,
                onClick = { viewModel.gameExport.onRunPreviewClicked(templateRepo) },
                enabled = !isExportBusy,
                isLoading = state.isRunningPreview,
                tier = AppIconButtonTier.LARGE,
                tooltip = runPreviewTip,
                tint = if (isGameActivated) MaterialTheme.colorScheme.success else MaterialTheme.colorScheme.onSurface
            )
        },
        // 6. 游戏工程关联与纯代码资源导出设置按钮
        TopBarItem("export_settings") {
            AppIconButton(
                imageVector = Icons.Default.Tune,
                onClick = { viewModel.gameExport.showGameActivationDialog() },
                tier = AppIconButtonTier.LARGE,
                tooltip = exportSettingsTip,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        // 7. 一键保存工程按钮（带未保存状态小圆点指示）
        TopBarItem("save") {
            AppIconButton(
                onClick = { viewModel.saveProject(templateRepo) },
                enabled = !state.isSaving,
                tier = AppIconButtonTier.LARGE,
                isLoading = state.isSaving,
                tooltip = if (state.hasUnsavedChanges) saveDirtyTip else saveLayoutText
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Save,
                        contentDescription = saveLayoutText,
                        tint = if (state.hasUnsavedChanges) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(spacing.iconLargeSize)
                    )
                    if (state.hasUnsavedChanges) {
                        Box(
                            modifier = Modifier
                                .size(spacing.small)
                                .align(Alignment.TopEnd)
                                .offset(x = spacing.extraSmall / 2, y = -spacing.extraSmall / 2)
                                .background(MaterialTheme.colorScheme.warning, CircleShape)
                        )
                    }
                }
            }
        }
    )
}
