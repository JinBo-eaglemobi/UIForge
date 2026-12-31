package com.uiforge.ui.component.chat.bubble

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBorder
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.tool_detail_collapse_tip
import uiforge.composeapp.generated.resources.tool_detail_expand_tip

/**
 * AI 工具调用详情抽屉手风琴分类组件 (单文件单 Composable)。
 *
 * 遵循设计系统规范：
 * 1. 采用嵌套圆角与微边框 (8.dp)，展开态与折叠态呈现鲜明状态语义色彩；
 * 2. 顶栏使用 [DisableSelection] 阻断文字划选光标侵入，提供整行点击触控热区与提示文案；
 * 3. 严格遵循图标尺寸阶梯与 Tokens 体系，所有图标尺寸统一收敛至 `LocalAppSpacing.current.iconCompactSize`；
 * 4. 内置流畅的垂直展开/折叠与淡入淡出动画过渡。
 *
 * @param title 分类主标题
 * @param icon 分类前缀图标
 * @param isExpanded 当前是否展开
 * @param onToggle 展开/折叠状态切换回调
 * @param modifier 外层 Modifier
 * @param subtitle 可选副标题（若存在则淡化展示）
 * @param accentColor 图标强调色，默认为 onSurfaceVariant
 * @param content 展开区域的内容插槽 (ColumnScope)
 */
@Composable
fun ToolDetailAccordionSection(
    title: String,
    icon: ImageVector,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    accentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    content: @Composable ColumnScope.() -> Unit
) {
    val spacing = LocalAppSpacing.current

    val borderColor = if (isExpanded) {
        MaterialTheme.colorScheme.selectedBorder.copy(alpha = 0.7f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    }

    val containerColor = if (isExpanded) {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 顶栏：分类图标、标题、副标题、折叠箭头（包裹 DisableSelection 阻断划选冲突）
            DisableSelection {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 38.dp)
                        .clickable(onClick = onToggle)
                        .tip(
                            if (isExpanded) {
                                stringResource(Res.string.tool_detail_collapse_tip)
                            } else {
                                stringResource(Res.string.tool_detail_expand_tip)
                            }
                        )
                        .padding(horizontal = spacing.medium, vertical = spacing.extraSmall),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(spacing.iconCompactSize),
                        tint = accentColor
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (isExpanded) {
                            stringResource(Res.string.tool_detail_collapse_tip)
                        } else {
                            stringResource(Res.string.tool_detail_expand_tip)
                        },
                        modifier = Modifier.size(spacing.iconCompactSize),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 展开内容区域：带淡入淡出及垂直展开动画
            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.medium)
                    ) {
                        content()
                    }
                }
            }
        }
    }
}
