package com.uiforge.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.destructiveBorder
import com.uiforge.ui.theme.primaryButtonBorder

/**
 * 全局统一标准操作按钮组件 (AppButton)。
 *
 * 遵循桌面端高密度工业流线美学与人机工程学：
 * 1. 严格统一几何圆角：默认采用 6dp/8dp 微圆角，坚决根除 Material 3 默认的 100dp 椭圆大胶囊；
 * 2. 尺寸三阶守恒：通过 [AppButtonTier] 严格锁定 28dp/32dp/36dp 容器高度与内边距；
 * 3. 六种视觉变体：通过 [AppButtonVariant] 规范主操作、次操作、线框、幽灵与危险操作色彩层级；
 * 4. 内置加载态与防重：[isLoading] 自动切换为旋转进度圈并锁定交互；
 * 5. 提示气泡一等公民：支持 [tooltip] 自动挂载视口智能翻转气泡。
 *
 * @param onClick 点击事件回调
 * @param modifier 外部修饰符（注意：容器高度由 [tier] 接管）
 * @param text 按钮文字文本（若提供自定义 [content] 则可缺省）
 * @param tier 尺寸分级，默认为 [AppButtonTier.STANDARD]（高 32dp）
 * @param variant 视觉变体，默认为 [AppButtonVariant.PRIMARY]（实心主操作）
 * @param icon 前置图标
 * @param trailingIcon 后置图标
 * @param tooltip 悬浮操作提示文案
 * @param enabled 是否可交互
 * @param isLoading 是否处于加载中状态
 * @param shape 按钮圆角形状，缺省时自动使用当前 [tier] 对应的微圆角
 * @param customColor 自定义颜色（用于特定场景的主色覆写）
 * @param content 自定义内容插槽
 */
@Composable
fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    tier: AppButtonTier = AppButtonTier.STANDARD,
    variant: AppButtonVariant = AppButtonVariant.PRIMARY,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    tooltip: String? = null,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    shape: Shape? = null,
    customColor: Color? = null,
    content: (@Composable RowScope.() -> Unit)? = null
) {
    val spacing = LocalAppSpacing.current
    val buttonHeight = tier.buttonHeight(spacing)
    val buttonShape = shape ?: RoundedCornerShape(tier.defaultCornerRadius)

    val effectiveColors = resolveButtonColors(
        variant = variant,
        customColor = customColor,
        enabled = enabled
    )

    // 细边框修饰（线框型与破坏性线框型显式绘制 1dp 边框，次操作型绘制极细 0.8dp 微描边）
    val borderModifier = when (variant) {
        AppButtonVariant.OUTLINED -> {
            val borderColor = if (enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
                              else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
            Modifier.border(BorderStroke(1.dp, borderColor), buttonShape)
        }
        AppButtonVariant.DESTRUCTIVE_OUTLINED -> {
            // 工业内敛标准：常态边框与保存配置完全一致 (theme.destructiveBorder)，文字使用警示暗红
            val borderColor = if (enabled) MaterialTheme.colorScheme.destructiveBorder
                              else MaterialTheme.colorScheme.destructiveBorder.copy(alpha = 0.35f)
            Modifier.border(BorderStroke(1.dp, borderColor), buttonShape)
        }
        AppButtonVariant.TONAL -> {
            val borderColor = if (enabled) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                              else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f)
            Modifier.border(BorderStroke(0.8.dp, borderColor), buttonShape)
        }
        AppButtonVariant.PRIMARY -> {
            val borderColor = if (enabled) MaterialTheme.colorScheme.primaryButtonBorder
                              else MaterialTheme.colorScheme.primaryButtonBorder.copy(alpha = 0.4f)
            Modifier.border(BorderStroke(0.8.dp, borderColor), buttonShape)
        }
        AppButtonVariant.GHOST, AppButtonVariant.DESTRUCTIVE -> Modifier
    }

    Button(
        onClick = onClick,
        enabled = enabled && !isLoading,
        shape = buttonShape,
        colors = effectiveColors,
        contentPadding = tier.contentPadding,
        modifier = modifier
            .height(buttonHeight)
            .clip(buttonShape)
            .then(borderModifier)
            .tip(tooltip)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(tier.iconSize),
                    strokeWidth = 2.dp,
                    color = effectiveColors.contentColor
                )
                if (!text.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(spacing.extraSmall))
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = tier.fontSize,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else if (content != null) {
                content()
            } else {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(tier.iconSize)
                    )
                    if (!text.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(spacing.extraSmall))
                    }
                }

                if (!text.isNullOrBlank()) {
                    Text(
                        text = text,
                        color = effectiveColors.contentColor,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = tier.fontSize,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (trailingIcon != null) {
                    if (!text.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(spacing.extraSmall))
                    }
                    Icon(
                        imageVector = trailingIcon,
                        contentDescription = null,
                        modifier = Modifier.size(tier.iconSize)
                    )
                }
            }
        }
    }
}
