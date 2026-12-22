package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.extend.onEnterConfirm
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppDropdownMenu
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.AppMenuItemRow
import com.uiforge.ui.component.AppMenuSectionHeader
import com.uiforge.ui.component.AppMenuTier
import com.uiforge.ui.component.AppSubMenu
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.UIStudioViewModel
import com.uiforge.ui.uistudio.model.BuiltInViewPackageType
import com.uiforge.utils.SUPPORTED_IMAGE_EXTENSIONS
import com.uiforge.utils.rememberFilePicker
import com.uiforge.utils.rememberMultiFilePicker
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 视图面板「+ 新建」级联菜单按钮（支持新建空白页、新建文件夹、内置模板二级菜单及素材导入分组）
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun UIStudioViewsNewMenu(
    viewModel: UIStudioViewModel,
    templateRepo: TemplateRepository,
    compactIconOnly: Boolean = false
) {
    val spacing = LocalAppSpacing.current
    val density = LocalDensity.current
    var showNewMenu by remember { mutableStateOf(false) }
    var showTemplateSubMenu by remember { mutableStateOf(false) }
    var templateRowWidthPx by remember { mutableStateOf(0) }

    val chevronTint = MaterialTheme.colorScheme.onSurfaceVariant
    val chevronSize = spacing.iconCompactSize

    val launchMultiFilePicker = rememberMultiFilePicker(
        title = stringResource(Res.string.uistudio_import_files_mixed),
        extensions = SUPPORTED_IMAGE_EXTENSIONS.toList()
    ) { paths ->
        if (paths.isNotEmpty()) {
            viewModel.assetLibrary.importExternalPaths(paths, targetFolderId = null)
        }
    }
    val launchFolderPicker = rememberFilePicker(
        title = stringResource(Res.string.uistudio_import_folder),
        isFolder = true
    ) { path ->
        if (!path.isNullOrBlank()) {
            viewModel.assetLibrary.importExternalPaths(listOf(path), targetFolderId = null)
        }
    }

    AppDropdownMenu(
        expanded = showNewMenu,
        onDismissRequest = {
            showNewMenu = false
            showTemplateSubMenu = false
        },
        matchAnchorWidth = false,
        contentWidthDp = 240.dp,
        tier = AppMenuTier.COMPACT,
        isUpwardExplicit = false,
        trigger = { _, _ ->
            if (compactIconOnly) {
                AppIconButton(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(Res.string.view_btn_new),
                    tooltip = stringResource(Res.string.view_btn_new_tip),
                    tier = AppIconButtonTier.COMPACT,
                    variant = AppIconButtonVariant.FILLED_TONAL,
                    onClick = {
                        showTemplateSubMenu = false
                        showNewMenu = true
                    }
                )
            } else {
                AppButton(
                    text = stringResource(Res.string.view_btn_new),
                    icon = Icons.Default.Add,
                    tier = AppButtonTier.COMPACT,
                    variant = AppButtonVariant.TONAL,
                    tooltip = stringResource(Res.string.view_btn_new_tip),
                    onClick = {
                        showTemplateSubMenu = false
                        showNewMenu = true
                    }
                )
            }
        },
        menuContent = { dismiss ->
            AppMenuItemRow(
                title = stringResource(Res.string.view_menu_new_blank),
                icon = Icons.AutoMirrored.Filled.NoteAdd,
                modifier = Modifier.onEnterConfirm {
                    showTemplateSubMenu = false
                },
                onClick = {
                    dismiss()
                    showTemplateSubMenu = false
                    viewModel.pageManager.openNewViewDialog()
                }
            )
            AppMenuItemRow(
                title = stringResource(Res.string.view_menu_new_folder),
                icon = Icons.Default.CreateNewFolder,
                modifier = Modifier.onEnterConfirm {
                    showTemplateSubMenu = false
                },
                onClick = {
                    dismiss()
                    showTemplateSubMenu = false
                    viewModel.pageManager.openNewViewFolderDialog(null)
                }
            )

            // 级联二级菜单触发项：悬停或点击在右侧旁边弹出二级菜单
            Box(
                modifier = Modifier
                    .onSizeChanged { templateRowWidthPx = it.width }
                    .onEnterConfirm {
                        showTemplateSubMenu = true
                    }
            ) {
                AppMenuItemRow(
                    title = stringResource(Res.string.view_menu_add_template),
                    icon = Icons.Default.Inventory2,
                    modifier = if (showTemplateSubMenu) {
                        Modifier
                            .clip(AppShapes.small)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    } else {
                        Modifier
                    },
                    trailingAction = {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = chevronTint,
                            modifier = Modifier.size(chevronSize)
                        )
                    },
                    onClick = { showTemplateSubMenu = !showTemplateSubMenu }
                )

                val gapPx = with(density) { spacing.small.roundToPx() }
                AppSubMenu(
                    expanded = showTemplateSubMenu,
                    offsetPx = IntOffset(x = templateRowWidthPx + gapPx, y = 0),
                    tier = AppMenuTier.COMPACT
                ) {
                    AppMenuSectionHeader(title = stringResource(Res.string.view_menu_template_section))
                    val remainingPkgCount = remember(showTemplateSubMenu, viewModel.state.project?.studioPages?.size) {
                        viewModel.pageManager.getRemainingBuiltInPackageCount()
                    }
                    AppMenuItemRow(
                        title = if (remainingPkgCount > 0) {
                            stringResource(Res.string.view_template_add_all_remaining, remainingPkgCount)
                        } else {
                            stringResource(Res.string.view_template_all_added)
                        },
                        icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                        isEnabled = remainingPkgCount > 0,
                        onClick = {
                            if (remainingPkgCount > 0) {
                                dismiss()
                                showTemplateSubMenu = false
                                viewModel.pageManager.addAllRemainingBuiltInTemplatePackages(templateRepo)
                            }
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = spacing.extraSmall))
                    BuiltInViewPackageType.entries.forEach { pkg ->
                        val pkgLabel = when (pkg) {
                            BuiltInViewPackageType.INIT_LAYOUT -> stringResource(Res.string.view_template_init_name)
                            BuiltInViewPackageType.COMMON_LAYOUT -> stringResource(Res.string.view_template_common_name)
                            BuiltInViewPackageType.GAME_COMMON_LAYOUT -> stringResource(Res.string.view_template_game_common_name)
                        }
                        AppMenuItemRow(
                            title = pkgLabel,
                            icon = Icons.Default.Inventory2,
                            onClick = {
                                dismiss()
                                showTemplateSubMenu = false
                                viewModel.pageManager.addBuiltInTemplatePackage(pkg, templateRepo)
                            }
                        )
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = spacing.extraSmall))
            AppMenuSectionHeader(title = stringResource(Res.string.uistudio_context_import_assets))
            AppMenuItemRow(
                title = stringResource(Res.string.uistudio_import_sheet_slices),
                icon = Icons.Default.GridOn,
                modifier = Modifier.onEnterConfirm {
                    showTemplateSubMenu = false
                },
                onClick = {
                    dismiss()
                    showTemplateSubMenu = false
                    viewModel.sliceImport.openImportSheetDialog()
                }
            )
            AppMenuItemRow(
                title = stringResource(Res.string.uistudio_import_files_mixed),
                icon = Icons.Default.FileUpload,
                modifier = Modifier.onEnterConfirm {
                    showTemplateSubMenu = false
                },
                onClick = {
                    dismiss()
                    showTemplateSubMenu = false
                    launchMultiFilePicker()
                }
            )
            AppMenuItemRow(
                title = stringResource(Res.string.uistudio_import_folder),
                icon = Icons.Default.FolderOpen,
                modifier = Modifier.onEnterConfirm {
                    showTemplateSubMenu = false
                },
                onClick = {
                    dismiss()
                    showTemplateSubMenu = false
                    launchFolderPicker()
                }
            )
        }
    )
}
