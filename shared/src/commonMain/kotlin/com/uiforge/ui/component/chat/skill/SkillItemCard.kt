package com.uiforge.ui.component.chat.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uiforge.model.skill.UiStudioSkill
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.appSwitchColors
import com.uiforge.ui.theme.badgeBackground
import com.uiforge.ui.theme.badgeContent
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder

/**
 * 独立的单个技能配置与加载开关卡片组件
 * 严格遵循“一文件一 Composable”与纯技能文件属性绑定
 */
@Composable
fun SkillItemCard(
    skill: UiStudioSkill,
    isEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val colorScheme = MaterialTheme.colorScheme

    val triggers = skill.effectiveTriggers
    val maxInlineTriggers = 3
    val visibleTriggers = triggers.take(maxInlineTriggers)
    val overflowCount = (triggers.size - visibleTriggers.size).coerceAtLeast(0)

    val cardBg = if (isEnabled) {
        colorScheme.surfaceVariant.copy(alpha = 0.5f)
    } else {
        colorScheme.surfaceVariant.copy(alpha = 0.18f)
    }

    val cardBorder = if (isEnabled) {
        colorScheme.selectedBorder
    } else {
        colorScheme.outlineVariant.copy(alpha = 0.25f)
    }

    val contentAlpha = if (isEnabled) 1.0f else 0.45f

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(cardBg)
            .border(1.dp, cardBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 技能图标外徽章
        Box(
            modifier = Modifier
                .size(34.dp)
                .alpha(contentAlpha)
                .clip(CircleShape)
                .background(
                    if (isEnabled) colorScheme.selectedBackground else colorScheme.surfaceVariant
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Bolt,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = if (isEnabled) colorScheme.onSurface else colorScheme.onSurfaceVariant
            )
        }

        // 技能名称与描述信息（100% 绑定技能文件定义）
        Column(
            modifier = Modifier
                .weight(1f)
                .alpha(contentAlpha),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = skill.name,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                if (triggers.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .tip("激活词：${triggers.joinToString(" / ")}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        visibleTriggers.forEach { trigger ->
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = colorScheme.badgeBackground.copy(alpha = 0.7f)
                            ) {
                                Text(
                                    text = trigger,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.badgeContent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (overflowCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = "+$overflowCount",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = skill.description,
                style = MaterialTheme.typography.bodySmall.copy(
                    lineHeight = 15.sp
                ),
                color = colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        // 单个技能是否加载开关
        Switch(
            checked = isEnabled,
            onCheckedChange = onToggle,
            colors = colorScheme.appSwitchColors(),
            modifier = Modifier.padding(start = spacing.extraSmall)
        )
    }
}
