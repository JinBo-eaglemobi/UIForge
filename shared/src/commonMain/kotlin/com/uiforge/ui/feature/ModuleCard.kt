package com.uiforge.ui.feature

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.formatTimestamp
import com.uiforge.model.app.UIModule
import com.uiforge.service.mcp.UiRoadmapRegistry
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.badgeBackground
import com.uiforge.ui.theme.canvasBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.utils.Toast
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 首页展示的 UI Studio 工程卡片组件。
 * 展示蓝图封面（主视图分辨率、视图总数）、名称、创建时间，点击卡片直接进入 UI Studio 工作台，右下角提供打开目录与删除入口。
 *
 * @param module 模块元数据
 * @param onOpenWorkspace 点击打开工作区的回调
 * @param onOpenFileDir 点击打开本地目录的回调
 * @param onExport 点击导出工程压缩包的回调
 * @param onDelete 点击删除图标的回调
 */
@Composable
fun ModuleCard(
    module: UIModule,
    onOpenWorkspace: () -> Unit,
    onOpenFileDir: () -> Unit,
    onExport: () -> Unit = {},
    onDelete: () -> Unit
) {
    val spacing = LocalAppSpacing.current
    val generatingProjects by UiRoadmapRegistry.generatingProjects.collectAsState()
    val matchedGeneratingEntry = remember(generatingProjects, module.id, module.nameStr) {
        val targets = listOfNotNull(module.id, module.nameStr)
        generatingProjects.entries.firstOrNull { (key, _) ->
            val normKey = key.trim().replace(" ", "_")
            targets.any { t -> t == key || t.trim().replace(" ", "_").equals(normKey, ignoreCase = true) }
        }
    }
    val isGenerating = matchedGeneratingEntry != null
    val defaultGeneratingStatus = stringResource(Res.string.card_generating_default)
    val generatingStatus = matchedGeneratingEntry?.value ?: defaultGeneratingStatus
    val openBlockedMsg = stringResource(Res.string.card_generating_open_blocked)
    val deleteBlockedMsg = stringResource(Res.string.card_generating_delete_blocked)
    val exportBlockedMsg = stringResource(Res.string.card_generating_export_blocked_tip)

    val rawTitle = if (module.nameRes != null) stringResource(module.nameRes) else module.nameStr ?: "Unknown"
    val studioPages = module.projectState?.studioPages.orEmpty()
    val firstStudioPage = studioPages.firstOrNull()

    Card(
        modifier = Modifier
            .size(280.dp, 400.dp)
            .clip(AppShapes.large)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                shape = AppShapes.large
            )
            .clickable {
                if (isGenerating) {
                    Toast.show(openBlockedMsg, ToastType.INFO)
                } else {
                    onOpenWorkspace()
                }
            }
            .pointerHoverIcon(if (isGenerating) PointerIcon.Default else PointerIcon.Hand),
        shape = AppShapes.large,
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(spacing.medium),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 封面与预览区域（自适应充满上半部）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(AppShapes.large)
            ) {
                // Blueprint 蓝图科技风格封面
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.canvasBackground)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            shape = AppShapes.large,
                            color = MaterialTheme.colorScheme.badgeBackground,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.selectedBorder),
                            modifier = Modifier.size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Layers,
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(Modifier.height(spacing.small))
                        val studioBadgeText = stringResource(Res.string.card_uistudio_badge)
                        val viewCountSuffix = if (studioPages.isNotEmpty()) {
                            stringResource(Res.string.card_view_count_suffix, studioPages.size)
                        } else ""
                        val resolutionText = buildString {
                            if (firstStudioPage != null && firstStudioPage.width > 0f) {
                                append("${firstStudioPage.width.toInt()} × ${firstStudioPage.height.toInt()}")
                            } else {
                                append(studioBadgeText)
                            }
                            append(viewCountSuffix)
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.badgeBackground,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.selectedBorder)
                        ) {
                            Text(
                                text = resolutionText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                                modifier = Modifier.padding(horizontal = spacing.small, vertical = spacing.extraSmall / 2)
                            )
                        }
                    }
                }

                // 左上角浮动 UI Studio 类型徽章
                Surface(
                    shape = AppShapes.medium,
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.selectedBorder),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(spacing.small)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = spacing.small, vertical = spacing.extraSmall / 2),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(spacing.iconMicroSize),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(Res.string.card_uistudio_badge),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // AI 反向生成中动效与状态遮罩
                if (isGenerating) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.65f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(spacing.iconButtonLargeSize),
                                color = MaterialTheme.colorScheme.onSurface,
                                strokeWidth = 3.dp
                            )
                            Spacer(modifier = Modifier.height(spacing.small))
                            Text(
                                text = generatingStatus,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = spacing.small)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.small))

            // 底部信息区：标题整行舒展，元数据与操作图标分层排布
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.extraSmall / 2),
                verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
            ) {
                // 1. 标题独占第一行
                Text(
                    text = rawTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Start,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )

                // 2. 第二行：时间与操作按钮
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val createdAt = module.projectState?.createdAt ?: 0L
                    if (createdAt > 0L) {
                        Text(
                            text = formatTimestamp(createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = stringResource(Res.string.card_local_project),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall / 2),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIconButton(
                            onClick = {
                                if (isGenerating) {
                                    Toast.show(exportBlockedMsg, ToastType.INFO)
                                } else {
                                    onExport()
                                }
                            },
                            imageVector = Icons.Default.Archive,
                            contentDescription = stringResource(Res.string.card_export_project_tip),
                            tooltip = stringResource(
                                if (isGenerating) Res.string.card_generating_export_blocked_tip else Res.string.card_export_project_tip
                            ),
                            tier = AppIconButtonTier.STANDARD,
                            enabled = !isGenerating,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        AppIconButton(
                            onClick = onOpenFileDir,
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = stringResource(Res.string.card_open_folder_tip),
                            tooltip = stringResource(Res.string.card_open_folder_tip),
                            tier = AppIconButtonTier.STANDARD,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        AppIconButton(
                            onClick = {
                                if (isGenerating) {
                                    Toast.show(deleteBlockedMsg, ToastType.INFO)
                                } else {
                                    onDelete()
                                }
                            },
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(Res.string.card_delete_tip),
                            tooltip = stringResource(
                                if (isGenerating) Res.string.card_generating_delete_blocked_tip else Res.string.card_delete_tip
                            ),
                            tier = AppIconButtonTier.STANDARD,
                            enabled = !isGenerating,
                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }
    }
}
