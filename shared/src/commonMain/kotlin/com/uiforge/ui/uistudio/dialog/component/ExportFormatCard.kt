package com.uiforge.ui.uistudio.dialog.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.ui.theme.*

/**
 * 纯代码资源导出格式工业流线 Bento 单选卡片组件 (ExportFormatCard)。
 *
 * 遵循专业桌面端工作台设计系统：
 * 1. 纯正中性深炭灰底色与冷灰高光描边，杜绝移动端彩色大底板；
 * 2. 100% 依赖系统统一的 [MaterialTheme.colorScheme] 与 [MaterialTheme.typography] 字阶；
 * 3. 硬件控制台单选微点指示器：同心微圆点直观呈现单选锁定状态；
 * 4. 工业微胶囊徽章：深炭灰底板与冷白副文字。
 *
 * @param title 格式标题
 * @param description 格式技术细节与使用场景说明
 * @param icon 格式语义矢量图标
 * @param tag 属性标签（如“开发期推荐”、“生产期明文”、“95%无损高压”）
 * @param isSelected 是否当前处于选定状态
 * @param onClick 单击选择回调
 * @param modifier 外部修饰符
 */
@Composable
fun ExportFormatCard(
    title: String,
    description: String,
    icon: ImageVector,
    tag: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val spacing = LocalAppSpacing.current
    val cardShape = RoundedCornerShape(spacing.extraSmall + 2.dp)

    // Unity 3D / Figma 纯正工业流线中性冷炭灰美学 (100% 消费 ColorScheme 及其扩展)
    val borderColor = if (isSelected) theme.selectedBorder
                      else theme.outlineVariant.copy(alpha = 0.35f)
    val bgColor = if (isSelected) theme.selectedBackground
                  else theme.cardBackground

    Box(
        modifier = modifier
            .clip(cardShape)
            .background(bgColor)
            .border(1.dp, borderColor, cardShape)
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.small, vertical = spacing.small)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)) {
            // 顶部：图标、标题、标签与单选微点
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isSelected) theme.onSurface else theme.onSurfaceVariant,
                        modifier = Modifier.size(spacing.iconCompactSize)
                    )
                    Text(
                        text = title,
                        style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isSelected) theme.onSurface else theme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // 工业中性微胶囊标签（对齐 labelSmall 10sp 字阶，消灭手写 9sp）
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = if (isSelected) theme.badgeBackground
                                else theme.surfaceVariant.copy(alpha = 0.5f),
                        border = androidx.compose.foundation.BorderStroke(
                            0.8.dp,
                            if (isSelected) theme.selectedBorder.copy(alpha = 0.4f)
                            else theme.outlineVariant.copy(alpha = 0.25f)
                        )
                    ) {
                        Text(
                            text = tag,
                            style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = if (isSelected) theme.onSurface else theme.badgeContent,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }

                    // 中性单选微圆点指示器
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .border(
                                1.dp,
                                if (isSelected) theme.selectedBorder else theme.outlineVariant.copy(alpha = 0.4f),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(theme.onSurface)
                            )
                        }
                    }
                }
            }

            // 描述技术文本（对齐 labelSmall 10sp 字阶）
            Text(
                text = description,
                style = typography.labelSmall,
                color = if (isSelected) theme.onSurface.copy(alpha = 0.85f) else theme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
