package com.uiforge.ui.uistudio.dialog.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.model.gameproject.GameProjectInspection
import com.uiforge.model.gameproject.GameProjectKind
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.model.ui.UIViewFolder
import com.uiforge.ui.component.AppDropdownMenu
import com.uiforge.ui.component.AppMenuItemRow
import com.uiforge.ui.component.AppMenuTier
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.cardBackground
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.theme.success
import com.uiforge.ui.theme.successContainer
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 项目配置弹窗中的「主入口界面 (Main JSON)」与工程探测状态紧凑单行选择卡片。
 * 允许用户从当前工程现有的 panel 类型界面中显式指定游戏启动加载的主界面，同时可透传工程探测徽章。
 */
@Composable
fun MainPageConfigSection(
    pages: List<UIStudioPage>,
    folders: List<UIViewFolder>,
    selectedMainPageId: String,
    followActivePage: Boolean = false,
    onMainPageChange: (pageId: String, followActivePage: Boolean) -> Unit,
    inspection: GameProjectInspection? = null,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val theme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val cardShape = RoundedCornerShape(spacing.small)
    val selectorShape = RoundedCornerShape(spacing.extraSmall)

    val folderMap = remember(folders) { folders.associateBy { it.id } }
    val selectedPage = remember(pages, selectedMainPageId, followActivePage) {
        if (followActivePage) {
            null
        } else {
            pages.find { it.id == selectedMainPageId }
        }
    }

    var menuExpanded by remember { mutableStateOf(false) }
    val rootFolderLabel = stringResource(Res.string.project_config_main_page_root_folder)
    val panelBadgeLabel = stringResource(Res.string.project_config_main_page_panel_badge)

    val resolveFolderLabel: (UIStudioPage) -> String = { page ->
        val folder = page.folderId?.let { folderMap[it] }
        folder?.name?.ifBlank { rootFolderLabel } ?: rootFolderLabel
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(theme.cardBackground)
            .border(1.dp, theme.outlineVariant.copy(alpha = 0.35f), cardShape)
            .padding(horizontal = spacing.medium, vertical = spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.medium)
    ) {
        // 左侧：Home 图标 + 短标题 + panel 徽章 + 紧凑工程探测状态徽章
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.small)
        ) {
            Icon(
                imageVector = Icons.Default.Home,
                contentDescription = null,
                tint = theme.onSurface,
                modifier = Modifier.size(spacing.iconStandardSize)
            )

            Text(
                text = stringResource(Res.string.project_config_main_page_title),
                style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = theme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.tip(stringResource(Res.string.project_config_main_page_desc))
            )

            Surface(
                shape = selectorShape,
                color = theme.selectedBackground,
                border = BorderStroke(1.dp, theme.selectedBorder.copy(alpha = 0.6f)),
                modifier = Modifier.tip(stringResource(Res.string.project_config_main_page_desc))
            ) {
                Text(
                    text = panelBadgeLabel,
                    style = typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
                    color = theme.primary,
                    modifier = Modifier.padding(horizontal = spacing.small, vertical = spacing.extraSmall)
                )
            }

            if (inspection != null && inspection.kind != GameProjectKind.ALREADY_ACTIVATED) {
                val badgeColor: Color
                val badgeBorderColor: Color
                val badgeIcon: ImageVector
                val badgeIconTint: Color
                val titleText: String
                when (inspection.kind) {
                    GameProjectKind.COMPLETE_PROJECT -> {
                        badgeColor = theme.successContainer
                        badgeBorderColor = theme.success.copy(alpha = 0.5f)
                        badgeIcon = Icons.Default.VerifiedUser
                        badgeIconTint = theme.success
                        titleText = stringResource(Res.string.game_activation_kind_complete)
                    }
                    GameProjectKind.PARTIAL_SOURCE_PROJECT -> {
                        badgeColor = theme.selectedBackground
                        badgeBorderColor = theme.selectedBorder
                        badgeIcon = Icons.Default.Inventory2
                        badgeIconTint = theme.onSurface
                        titleText = stringResource(Res.string.game_activation_kind_source)
                    }
                    GameProjectKind.EMPTY_OR_NEW -> {
                        badgeColor = theme.surfaceVariant.copy(alpha = 0.35f)
                        badgeBorderColor = theme.outlineVariant.copy(alpha = 0.3f)
                        badgeIcon = Icons.Default.AutoAwesome
                        badgeIconTint = theme.onSurface
                        titleText = stringResource(Res.string.game_activation_kind_new)
                    }
                    GameProjectKind.ALREADY_ACTIVATED -> error("unreachable")
                }

                Surface(
                    shape = selectorShape,
                    color = badgeColor,
                    border = BorderStroke(1.dp, badgeBorderColor),
                    modifier = if (inspection.summaryText.isNotBlank()) {
                        Modifier.tip(inspection.summaryText)
                    } else {
                        Modifier
                    }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                        modifier = Modifier.padding(horizontal = spacing.small, vertical = spacing.extraSmall)
                    ) {
                        Icon(
                            imageVector = badgeIcon,
                            contentDescription = null,
                            tint = badgeIconTint,
                            modifier = Modifier.size(spacing.iconCompactSize)
                        )
                        Text(
                            text = titleText,
                            style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = theme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 右侧：AppDropdownMenu 下拉触发器（Modifier.widthIn(min = 200.dp, max = 260.dp)，单行紧凑 padding，高度约 32.dp）
        AppDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            modifier = Modifier.widthIn(min = 200.dp, max = 260.dp),
            matchAnchorWidth = true,
            tier = AppMenuTier.WIDE,
            title = stringResource(Res.string.project_config_main_page_menu_title),
            totalCount = pages.size + 1,
            trigger = { _, _ ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .clip(selectorShape)
                        .background(theme.surface)
                        .border(1.dp, theme.outlineVariant.copy(alpha = 0.6f), selectorShape)
                        .tip(stringResource(Res.string.project_config_main_page_select_tip))
                        .clickable(enabled = true) { menuExpanded = !menuExpanded }
                        .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (followActivePage) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                        ) {
                            Text(
                                text = stringResource(Res.string.project_config_main_page_none),
                                style = typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = theme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(Res.string.project_config_main_page_none_badge),
                                style = typography.bodySmall,
                                color = theme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else if (selectedPage != null) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                        ) {
                            Text(
                                text = selectedPage.id,
                                style = typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = theme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "(${resolveFolderLabel(selectedPage)})",
                                style = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = theme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(Res.string.project_config_main_page_empty),
                            style = typography.bodySmall,
                            color = theme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = null,
                        tint = theme.onSurfaceVariant,
                        modifier = Modifier.size(spacing.iconStandardSize)
                    )
                }
            },
            menuContent = { dismiss ->
                AppMenuItemRow(
                    title = stringResource(Res.string.project_config_main_page_none),
                    subtitle = stringResource(Res.string.project_config_main_page_none_desc),
                    trailingBadge = stringResource(Res.string.project_config_main_page_none_badge),
                    isSelected = followActivePage,
                    onClick = {
                        onMainPageChange("", true)
                        dismiss()
                    }
                )
                HorizontalDivider(color = theme.outlineVariant.copy(alpha = 0.25f))
                pages.forEach { page ->
                    AppMenuItemRow(
                        title = page.id,
                        subtitle = resolveFolderLabel(page),
                        trailingBadge = panelBadgeLabel,
                        isSelected = !followActivePage && page.id == selectedPage?.id,
                        onClick = {
                            onMainPageChange(page.id, false)
                            dismiss()
                        }
                    )
                }
            }
        )
    }
}
