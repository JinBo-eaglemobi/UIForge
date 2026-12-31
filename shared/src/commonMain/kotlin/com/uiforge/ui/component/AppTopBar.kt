package com.uiforge.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.extension.AppExtensionSlots
import com.uiforge.extension.LocalAppExtensionRegistry
import com.uiforge.extension.WrapperSlotHost
import com.uiforge.service.mcp.McpController
import com.uiforge.ui.component.topbar.TopBarItem
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.badgeBackground
import com.uiforge.ui.theme.badgeContent
import com.uiforge.ui.theme.success
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.app_name
import uiforge.composeapp.generated.resources.back_to_home
import uiforge.composeapp.generated.resources.menu_help
import uiforge.composeapp.generated.resources.menu_settings
import uiforge.composeapp.generated.resources.topbar_back_cd
import uiforge.composeapp.generated.resources.topbar_help_tip
import uiforge.composeapp.generated.resources.topbar_mcp_cd
import uiforge.composeapp.generated.resources.topbar_mcp_config_tip
import uiforge.composeapp.generated.resources.topbar_mcp_running_tip
import uiforge.composeapp.generated.resources.topbar_settings_tip
import uiforge.composeapp.generated.resources.topbar_workspace_menu_cd
import uiforge.composeapp.generated.resources.topbar_workspace_menu_tip

/**
 * 全局统一顶部导航栏组件。
 * 收口全应用（大厅、模板工作区、游戏工程、UI Studio）公共视觉骨架、面包屑插槽、
 * 业务右侧工具管线及系统级通用入口（MCP 服务中心、帮助、设置与桌面端窗口控制）。
 *
 * @param modeBadge 当前模式标识徽章文本
 * @param showBackButton 是否显示返回按钮
 * @param onNavigateBack 点击返回按钮回调
 * @param backTooltip 返回按钮悬浮提示文案
 * @param showBreadcrumbSlash 是否在品牌名称与模式徽章之间显示面包屑斜杠
 * @param leftTrailingContent 左侧模式徽章后的扩展插槽（如工程名称与分辨率药丸）
 * @param leadingRightItems 当前页面专属的右侧操作项列表
 * @param onMcpClicked 点击 MCP 服务中心的回调
 * @param onHelpClicked 点击帮助按钮的回调
 * @param onSettingsClicked 点击设置按钮的回调
 * @param modifier 外部修饰符
 */
@Composable
fun AppTopBar(
    modeBadge: String,
    showBackButton: Boolean,
    onNavigateBack: () -> Unit,
    backTooltip: String = stringResource(Res.string.back_to_home),
    showBreadcrumbSlash: Boolean = false,
    leftTrailingContent: (@Composable RowScope.() -> Unit)? = null,
    leftMenuContent: (@Composable ColumnScope.(dismiss: () -> Unit) -> Unit)? = null,
    menuTooltip: String = stringResource(Res.string.topbar_workspace_menu_tip),
    onMenuExpandedChanged: ((Boolean) -> Unit)? = null,
    leadingRightItems: List<TopBarItem> = emptyList(),
    onMcpClicked: () -> Unit = {},
    onHelpClicked: () -> Unit = {},
    onSettingsClicked: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val dynamicTitleStyle = if (spacing.isCompact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge
    val dynamicBadgeStyle = if (spacing.isCompact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val registry = LocalAppExtensionRegistry.current
    val isMcpRunning by McpController.isRunning.collectAsState()
    var isLeftMenuExpanded by remember { mutableStateOf(false) }

    val systemRightItems = listOf(
        // MCP 服务中心入口（图标本体保持前景色，运行态仅通过右上角绿点指示）
        TopBarItem("mcp") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VerticalDivider(
                    modifier = Modifier.height(spacing.iconLargeSize),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                Spacer(Modifier.width(spacing.small))
                AppIconButton(
                    onClick = onMcpClicked,
                    tier = AppIconButtonTier.LARGE,
                    tooltip = if (isMcpRunning) stringResource(Res.string.topbar_mcp_running_tip) else stringResource(Res.string.topbar_mcp_config_tip)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Hub,
                            contentDescription = stringResource(Res.string.topbar_mcp_cd),
                            tint = if (isMcpRunning) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(spacing.iconLargeSize)
                        )
                        if (isMcpRunning) {
                            Box(
                                modifier = Modifier
                                    .size(spacing.small)
                                    .align(Alignment.TopEnd)
                                    .background(MaterialTheme.colorScheme.success, shape = CircleShape)
                            )
                        }
                    }
                }
            }
        },
        // 帮助按钮
        TopBarItem("help") {
            AppIconButton(
                imageVector = Icons.AutoMirrored.Filled.Help,
                contentDescription = stringResource(Res.string.menu_help),
                onClick = onHelpClicked,
                tier = AppIconButtonTier.LARGE,
                tooltip = stringResource(Res.string.topbar_help_tip)
            )
        },
        // 设置按钮
        TopBarItem("settings") {
            AppIconButton(
                imageVector = Icons.Default.Settings,
                contentDescription = stringResource(Res.string.menu_settings),
                onClick = onSettingsClicked,
                tier = AppIconButtonTier.LARGE,
                tooltip = stringResource(Res.string.topbar_settings_tip)
            )
        }
    )

    val finalItems = remember(registry, leadingRightItems, systemRightItems) {
        registry.mergeOrdered(AppExtensionSlots.TOP_BAR_RIGHT_ITEMS, leadingRightItems + systemRightItems)
    }

    WrapperSlotHost(slot = AppExtensionSlots.TOP_BAR_CONTAINER, registry = registry) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = spacing.extraSmall,
            shadowElevation = spacing.small,
            modifier = modifier
                .fillMaxWidth()
                .height(spacing.topBarHeight)
                .drawBehind {
                    drawLine(
                        color = borderColor,
                        start = Offset(0f, size.height),
                        end = Offset(size.width, size.height),
                        strokeWidth = 1.dp.toPx()
                    )
                }
        ) {
            val hasFlushEndItem = finalItems.any { it.flushEndPadding }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = spacing.medium,
                        end = if (hasFlushEndItem) 0.dp else spacing.medium
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // 左侧：项目菜单按钮（或返回按钮）+ 品牌标题 + 模式徽章 + 可选扩展面包屑
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    if (leftMenuContent != null) {
                        AppDropdownMenu(
                            expanded = isLeftMenuExpanded,
                            onDismissRequest = {
                                isLeftMenuExpanded = false
                                onMenuExpandedChanged?.invoke(false)
                            },
                            matchAnchorWidth = false,
                            minWidth = 240.dp,
                            tier = AppMenuTier.COMPACT,
                            trigger = { _, _ ->
                                AppIconButton(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = stringResource(Res.string.topbar_workspace_menu_cd),
                                    onClick = {
                                        val nextExpanded = !isLeftMenuExpanded
                                        isLeftMenuExpanded = nextExpanded
                                        onMenuExpandedChanged?.invoke(nextExpanded)
                                    },
                                    tier = AppIconButtonTier.LARGE,
                                    tooltip = menuTooltip
                                )
                            },
                            menuContent = { dismiss ->
                                leftMenuContent(dismiss)
                            }
                        )
                    } else if (showBackButton) {
                        AppIconButton(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(Res.string.topbar_back_cd),
                            onClick = onNavigateBack,
                            tier = AppIconButtonTier.LARGE,
                            tooltip = backTooltip
                        )
                    }

                    Text(
                        text = stringResource(Res.string.app_name),
                        style = dynamicTitleStyle,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (showBreadcrumbSlash) {
                        Text(
                            text = "/",
                            style = dynamicTitleStyle,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            modifier = Modifier.padding(horizontal = spacing.extraSmall / 2)
                        )
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.badgeBackground,
                        shape = AppShapes.small
                    ) {
                        Text(
                            text = modeBadge,
                            style = dynamicBadgeStyle.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.badgeContent,
                            modifier = Modifier.padding(
                                horizontal = spacing.small,
                                vertical = spacing.extraSmall
                            )
                        )
                    }

                    leftTrailingContent?.invoke(this)
                }

                // 右侧：业务专属操作 + 系统级入口 + 桌面窗口控制 (通过 Pipeline 输出)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    finalItems.forEach { item ->
                        item.content()
                    }
                }
            }
        }
    }
}
