package com.uiforge.ui.component.topbar

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppMenuItemRow
import com.uiforge.ui.component.AppMenuSectionHeader
import com.uiforge.ui.projectmanager.ProjectManagerEntry
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.destructiveContent
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.pm_badge_game
import uiforge.composeapp.generated.resources.pm_badge_ui
import uiforge.composeapp.generated.resources.workspace_menu_close_project
import uiforge.composeapp.generated.resources.workspace_menu_current_badge
import uiforge.composeapp.generated.resources.workspace_menu_loading_projects
import uiforge.composeapp.generated.resources.workspace_menu_new_project
import uiforge.composeapp.generated.resources.workspace_menu_no_projects
import uiforge.composeapp.generated.resources.workspace_menu_open_in_new_window_tip
import uiforge.composeapp.generated.resources.workspace_menu_open_pm
import uiforge.composeapp.generated.resources.workspace_menu_save_project
import uiforge.composeapp.generated.resources.workspace_menu_switch_section

/**
 * 工作区顶栏左上角统一项目菜单内容（对标 IDEA / VS Code / Figma 风格）。
 * - 支持不关闭当前项目直接打开项目管理窗口（Home）
 * - 支持新建项目、保存项目（可选）
 * - 支持动态切换已存在的 UI 模块与游戏工程（PC 多窗并行打开/聚焦，单窗原地切换）
 * - 支持关闭当前项目（多窗下最后一个窗口关闭后自动重开项目管理窗口）
 */
@Composable
fun WorkspaceMenuContent(
    projects: List<ProjectManagerEntry>,
    currentProjectKey: String?,
    isLoadingProjects: Boolean,
    isMultiWindowMode: Boolean,
    onOpenProjectManager: () -> Unit,
    onCreateProject: () -> Unit,
    onSwitchProject: (ProjectManagerEntry) -> Unit,
    onCloseProject: () -> Unit,
    dismiss: () -> Unit,
    onOpenProjectInNewWindow: ((ProjectManagerEntry) -> Unit)? = null,
    onSaveProject: (() -> Unit)? = null
) {
    val spacing = LocalAppSpacing.current
    val currentBadge = stringResource(Res.string.workspace_menu_current_badge)
    val uiBadge = stringResource(Res.string.pm_badge_ui)
    val gameBadge = stringResource(Res.string.pm_badge_game)

    // 1. 打开项目管理窗口（不关闭当前项目）
    AppMenuItemRow(
        title = stringResource(Res.string.workspace_menu_open_pm),
        icon = if (isMultiWindowMode) Icons.Default.Home else Icons.Default.Apps,
        onClick = {
            dismiss()
            onOpenProjectManager()
        }
    )

    // 2. 新建项目
    AppMenuItemRow(
        title = stringResource(Res.string.workspace_menu_new_project),
        icon = Icons.Default.Add,
        onClick = {
            dismiss()
            onCreateProject()
        }
    )

    // 3. 保存项目（仅支持的编辑器视图展示）
    if (onSaveProject != null) {
        AppMenuItemRow(
            title = stringResource(Res.string.workspace_menu_save_project),
            icon = Icons.Default.Save,
            onClick = {
                dismiss()
                onSaveProject()
            }
        )
    }

    HorizontalDivider(
        modifier = Modifier.padding(vertical = spacing.extraSmall),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )

    // 4. 动态切换项目列表
    AppMenuSectionHeader(
        title = stringResource(Res.string.workspace_menu_switch_section)
    )

    when {
        isLoadingProjects && projects.isEmpty() -> {
            Text(
                text = stringResource(Res.string.workspace_menu_loading_projects),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.small)
            )
        }
        projects.isEmpty() -> {
            Text(
                text = stringResource(Res.string.workspace_menu_no_projects),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.small)
            )
        }
        else -> {
            Column(
                modifier = Modifier
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                projects.forEach { entry ->
                    val entryLaunchKey = when (entry) {
                        is ProjectManagerEntry.UiModuleEntry -> "ui_studio:${entry.module.id.trim()}"
                        is ProjectManagerEntry.GameProjectEntry -> "game_project:${entry.info.id}"
                    }
                    val isCurrent = currentProjectKey != null && entryLaunchKey == currentProjectKey
                    val icon = if (entry.isGameProject) Icons.Default.FolderOpen else Icons.Default.Widgets
                    val badge = if (isCurrent) {
                        currentBadge
                    } else if (entry.isGameProject) {
                        gameBadge
                    } else {
                        uiBadge
                    }
                    val openInNewWindowTip = stringResource(Res.string.workspace_menu_open_in_new_window_tip)
                    AppMenuItemRow(
                        title = entry.title,
                        icon = icon,
                        trailingBadge = badge,
                        isSelected = isCurrent,
                        trailingAction = if (!isCurrent && isMultiWindowMode && onOpenProjectInNewWindow != null) {
                            {
                                AppIconButton(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = openInNewWindowTip,
                                    tooltip = openInNewWindowTip,
                                    tier = AppIconButtonTier.MICRO,
                                    onClick = {
                                        dismiss()
                                        onOpenProjectInNewWindow(entry)
                                    }
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            dismiss()
                            if (!isCurrent) {
                                onSwitchProject(entry)
                            }
                        }
                    )
                }
            }
        }
    }

    HorizontalDivider(
        modifier = Modifier.padding(vertical = spacing.extraSmall),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )

    // 5. 关闭当前项目
    AppMenuItemRow(
        title = stringResource(Res.string.workspace_menu_close_project),
        icon = Icons.AutoMirrored.Filled.ExitToApp,
        iconTint = MaterialTheme.colorScheme.destructiveContent,
        textColor = MaterialTheme.colorScheme.destructiveContent,
        onClick = {
            dismiss()
            onCloseProject()
        }
    )
}
