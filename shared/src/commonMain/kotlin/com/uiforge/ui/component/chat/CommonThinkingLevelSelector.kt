package com.uiforge.ui.component.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.chat_thinking_level_menu_title
import uiforge.composeapp.generated.resources.chat_thinking_level_tip
import com.uiforge.model.ai.AiModelInfo
import com.uiforge.model.chat.ThinkingLevel
import com.uiforge.ui.component.AppDropdownMenu
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource

/**
 * 通用思考等级选择器组件（底栏药丸 + 卡片化下拉菜单）
 *
 * 遵循一文件一 Composable 铁律，供 UI Studio 对话输入栏与 Slots 工作台配置行统一复用。
 * 基于 [AppDropdownMenu] 实现：
 * - 默认向上安全展开（isUpwardExplicit = true），固定内容宽度 280.dp 并受视口边界自动钳制；
 * - 仅当 [selectedModel].supportsThinking 为 true 时渲染，专属生图模型自动隐藏。
 */
@Composable
fun CommonThinkingLevelSelector(
    selectedModel: AiModelInfo,
    currentLevel: ThinkingLevel,
    onLevelSelected: (ThinkingLevel) -> Unit,
    modifier: Modifier = Modifier,
    useShortLabel: Boolean = true,
    isIconOnly: Boolean = false,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") offset: DpOffset = DpOffset(0.dp, (-8).dp)
) {
    if (!selectedModel.supportsThinking) return

    val spacing = LocalAppSpacing.current
    var isExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(enabled) {
        if (!enabled) isExpanded = false
    }

    val isNonDefault = currentLevel != ThinkingLevel.DEFAULT
    val containerColor = if (isNonDefault) {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    }
    val borderColor = if (isNonDefault) {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    }
    val contentColor = if (isNonDefault) {
        MaterialTheme.colorScheme.tertiary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    AppDropdownMenu(
        expanded = isExpanded,
        onDismissRequest = { isExpanded = false },
        modifier = modifier,
        matchAnchorWidth = false,
        contentWidthDp = 280.dp,
        isUpwardExplicit = true,
        title = stringResource(Res.string.chat_thinking_level_menu_title),
        trigger = { _, _ ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = containerColor,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .height(32.dp)
                    .alpha(if (enabled) 1f else 0.5f)
                    .clickable(enabled = enabled) { isExpanded = true }
                    .tip(stringResource(Res.string.chat_thinking_level_tip, currentLevel.displayName))
            ) {
                if (isIconOnly) {
                    // 单图标紧凑模式 (Icon-Only Mode)
                    Box(
                        modifier = Modifier.size(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Psychology,
                            contentDescription = currentLevel.displayName,
                            modifier = Modifier.size(16.dp),
                            tint = contentColor
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = spacing.small, vertical = spacing.extraSmall)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Psychology,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = contentColor
                        )
                        Spacer(modifier = Modifier.width(spacing.extraSmall))
                        Text(
                            text = if (useShortLabel) currentLevel.shortLabel else currentLevel.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = contentColor
                        )
                    }
                }
            }
        },
        menuContent = { dismiss ->
            ThinkingLevel.entries.forEach { level ->
                CommonThinkingLevelCard(
                    level = level,
                    isSelected = level == currentLevel,
                    onSelect = {
                        onLevelSelected(level)
                        dismiss()
                    }
                )
            }
        }
    )
}
