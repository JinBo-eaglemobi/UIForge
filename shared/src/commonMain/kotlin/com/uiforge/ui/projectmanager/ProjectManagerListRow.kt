package com.uiforge.ui.projectmanager

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.pm_action_delete
import uiforge.composeapp.generated.resources.pm_action_export
import uiforge.composeapp.generated.resources.pm_action_open_dir
import uiforge.composeapp.generated.resources.pm_badge_game
import uiforge.composeapp.generated.resources.pm_badge_ui

/**
 * IDEA 风格项目管理列表单行条目
 */
@Composable
fun ProjectManagerListRow(
    entry: ProjectManagerEntry,
    onOpen: () -> Unit,
    onOpenDir: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    generatingStatus: String? = null,
    onExport: (() -> Unit)? = null
) {
    val spacing = LocalAppSpacing.current
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    val badgeText = if (entry.isGameProject) {
        stringResource(Res.string.pm_badge_game)
    } else {
        stringResource(Res.string.pm_badge_ui)
    }

    val avatarBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val avatarFg = MaterialTheme.colorScheme.onSurface

    val rowBg = if (isHovered) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0f)
    }

    val initials = remember(entry.title) {
        computeProjectInitials(entry.title)
    }

    val normalizedSubtitle = remember(entry.title, entry.subtitle, entry.isGameProject) {
        val raw = entry.subtitle.trim()
        if (raw.isEmpty() || raw.equals(entry.title.trim(), ignoreCase = true)) {
            ""
        } else if (entry.isGameProject && raw.contains('\\')) {
            raw.replace('/', '\\')
        } else {
            raw
        }
    }
    val subtitleText = generatingStatus ?: normalizedSubtitle

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(rowBg)
            .hoverable(interactionSource)
            .clickable(onClick = onOpen)
            .padding(horizontal = spacing.medium, vertical = spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.medium)
    ) {
        // 项目首字母方块徽标
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(avatarBg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initials,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = avatarFg,
                maxLines = 1
            )
        }

        // 标题 + 类型角标 + 路径/生成状态
        val rowTitleStyle = if (spacing.isCompact) {
            MaterialTheme.typography.bodySmall
        } else {
            MaterialTheme.typography.bodyMedium
        }
        val rowSubtitleStyle = if (spacing.isCompact) {
            MaterialTheme.typography.labelSmall
        } else {
            MaterialTheme.typography.bodySmall
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Text(
                    text = entry.title,
                    style = rowTitleStyle.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = avatarBg.copy(alpha = 0.7f)
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = avatarFg,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        maxLines = 1
                    )
                }
            }

            if (subtitleText.isNotEmpty()) {
                Text(
                    text = subtitleText,
                    style = rowSubtitleStyle,
                    color = if (generatingStatus != null) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 快捷操作按钮组（悬停或常显轻量化图标按钮）
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
        ) {
            AppIconButton(
                onClick = onOpenDir,
                tier = AppIconButtonTier.COMPACT,
                modifier = Modifier.tip(stringResource(Res.string.pm_action_open_dir))
            ) {
                Icon(
                    imageVector = Icons.Default.FolderOpen,
                    contentDescription = stringResource(Res.string.pm_action_open_dir),
                    modifier = Modifier.size(spacing.iconCompactSize),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (onExport != null) {
                AppIconButton(
                    onClick = onExport,
                    tier = AppIconButtonTier.COMPACT,
                    modifier = Modifier.tip(stringResource(Res.string.pm_action_export))
                ) {
                    Icon(
                        imageVector = Icons.Default.FileDownload,
                        contentDescription = stringResource(Res.string.pm_action_export),
                        modifier = Modifier.size(spacing.iconCompactSize),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AppIconButton(
                onClick = onDelete,
                tier = AppIconButtonTier.COMPACT,
                modifier = Modifier.tip(stringResource(Res.string.pm_action_delete))
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = stringResource(Res.string.pm_action_delete),
                    modifier = Modifier.size(spacing.iconCompactSize),
                    tint = if (isHovered) {
                        MaterialTheme.colorScheme.error.copy(alpha = 0.9f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

/**
 * 按分词或驼峰规则计算 2 位项目缩写（如 New UI Project2 -> NU，GameMania -> GM）
 */
private fun computeProjectInitials(title: String): String {
    val trimmed = title.trim()
    if (trimmed.isEmpty()) return "PR"
    val wordParts = trimmed.split(Regex("[\\s_\\-.]+")).filter { it.isNotBlank() }
    if (wordParts.size >= 2) {
        return "${wordParts[0].first()}${wordParts[1].first()}".uppercase()
    }
    val camelParts = trimmed.split(Regex("(?<=[a-z0-9])(?=[A-Z])")).filter { it.isNotBlank() }
    if (camelParts.size >= 2) {
        return "${camelParts[0].first()}${camelParts[1].first()}".uppercase()
    }
    return trimmed.take(2).uppercase()
}
