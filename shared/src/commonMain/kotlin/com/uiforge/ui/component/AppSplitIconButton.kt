package com.uiforge.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.uiforge.ui.theme.AppSpacing
import com.uiforge.ui.theme.LocalAppSpacing

/**
 * 18dp 级紧凑热区宽度 Token 别名，复用 [AppSpacing.iconStandardSize]。
 */
private val AppSpacing.mediumLarge: Dp
    get() = iconStandardSize

/**
 * 通用分裂式下拉图标按钮组件 (AppSplitIconButton)。
 *
 * 遵循人机工程学标准与尺寸守恒规范：
 * - 容器总高度等于当前 [tier] 的容器尺寸 [AppIconButtonTier.buttonSize]；
 * - 左侧主体点击区为正方形 [AppIconButtonTier.buttonSize] 尺寸，承载主要动作；
 * - 右侧下拉区域为紧凑热区（宽 [AppSpacing.mediumLarge]，即 18dp 级），点击展开 [AppDropdownMenu]；
 * - 左右点击区独立挂载各自悬浮提示气泡 ([Modifier.tip])，并在禁用/加载时平滑锁定交互。
 *
 * @param imageVector 主体图标
 * @param onClick 主体点击事件回调
 * @param modifier 外部修饰符
 * @param contentDescription 主体无障碍与屏幕阅读器描述文本
 * @param tooltip 主体悬浮操作提示文案
 * @param menuTooltip 右侧下拉箭头悬浮操作提示文案
 * @param tier 尺寸分级，默认为 [AppIconButtonTier.COMPACT]
 * @param tint 主体图标前景色，为 null 时默认使用主题色
 * @param enabled 是否可交互
 * @param isLoading 是否处于加载中状态
 * @param menuTitle 弹出菜单顶部标题
 * @param menuContentWidthDp 弹出菜单目标宽度，默认为 180.dp
 * @param menuContent 弹出菜单内容插槽，暴露 [dismiss] 关闭回调
 */
@Composable
fun AppSplitIconButton(
    imageVector: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    tooltip: String? = null,
    menuTooltip: String? = null,
    tier: AppIconButtonTier = AppIconButtonTier.COMPACT,
    tint: Color? = null,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    menuTitle: String? = null,
    menuContentWidthDp: Dp? = 180.dp,
    menuContent: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val spacing = LocalAppSpacing.current
    val buttonSize = tier.buttonSize(spacing)
    val iconSize = tier.iconSize(spacing)
    val shape = RoundedCornerShape(tier.defaultCornerRadius)

    val primaryTint = when {
        !enabled -> (tint ?: MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.38f)
        else -> tint ?: MaterialTheme.colorScheme.onSurface
    }
    val arrowTint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        expanded -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    AppDropdownMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
        onExpandRequest = { expanded = true },
        matchAnchorWidth = false,
        contentWidthDp = menuContentWidthDp,
        title = menuTitle,
        modifier = modifier,
        trigger = { _, toggle ->
            Row(
                modifier = Modifier
                    .height(buttonSize)
                    .clip(shape),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 左侧主体点击区
                Box(
                    modifier = Modifier
                        .size(buttonSize)
                        .clip(
                            RoundedCornerShape(
                                topStart = tier.defaultCornerRadius,
                                bottomStart = tier.defaultCornerRadius,
                                topEnd = 0.dp,
                                bottomEnd = 0.dp
                            )
                        )
                        .clickable(
                            enabled = enabled && !isLoading,
                            onClick = onClick
                        )
                        .tip(tooltip),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(iconSize),
                            strokeWidth = 2.dp,
                            color = primaryTint
                        )
                    } else {
                        Icon(
                            imageVector = imageVector,
                            contentDescription = contentDescription ?: tooltip,
                            tint = primaryTint,
                            modifier = Modifier.size(iconSize)
                        )
                    }
                }

                // 右侧下拉箭头点击区
                Box(
                    modifier = Modifier
                        .width(spacing.mediumLarge)
                        .height(buttonSize)
                        .clip(
                            RoundedCornerShape(
                                topStart = 0.dp,
                                bottomStart = 0.dp,
                                topEnd = tier.defaultCornerRadius,
                                bottomEnd = tier.defaultCornerRadius
                            )
                        )
                        .clickable(
                            enabled = enabled && !isLoading,
                            onClick = toggle
                        )
                        .tip(menuTooltip),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = menuTooltip,
                        tint = arrowTint,
                        modifier = Modifier.size(spacing.iconCompactSize)
                    )
                }
            }
        },
        menuContent = menuContent
    )
}
