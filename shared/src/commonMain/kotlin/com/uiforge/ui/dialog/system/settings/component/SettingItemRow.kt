package com.uiforge.ui.dialog.system.settings.component

import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing

/**
 * 设置弹窗工业流线两列行容器 (SettingItemRow)。
 *
 * 核心设计范式：
 * 1. 【带功能介绍项 (subtitle != null)】：
 *    - 外层左右对齐两列容器，右侧操作控件在整个单项（标题+说明）总高度内严格垂直居中；
 *    - 左侧垂直列依次排布加粗标题与功能说明，间距适度紧凑，文本平铺舒展；
 * 2. 【无功能介绍的纯属性项 (subtitle == null)】：
 *    - 纯单行双列绝对垂直居中对齐，左右对称；
 * 3. 【暗线分隔 (showBottomDivider)】：
 *    - 底部支持按需绘制超细半透明水平分隔线，在列表卡片内形成雅致流线分界。
 */
@Composable
fun SettingItemRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    controlMaxWidth: Dp = 320.dp,
    tooltip: String? = null,
    showBottomDivider: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val spacing = LocalAppSpacing.current
    val dynamicTitleStyle = if (spacing.isCompact) {
        MaterialTheme.typography.bodySmall
    } else {
        MaterialTheme.typography.bodyMedium
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (!subtitle.isNullOrBlank()) {
            // ── 带功能介绍项：整行左右对齐 + 右侧控件整体垂直居中范式 ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .then(if (tooltip != null) Modifier.tip(tooltip) else Modifier)
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 左侧标题与说明列
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = spacing.medium)
                ) {
                    Text(
                        text = title,
                        style = dynamicTitleStyle.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
                        ),
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                // 右侧操作控件 (整体垂直居中)
                Row(
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.widthIn(max = controlMaxWidth),
                    content = content
                )
            }
        } else {
            // ── 无功能介绍项：纯单行双列绝对垂直共线范式 ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .then(if (tooltip != null) Modifier.tip(tooltip) else Modifier)
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    maxLines = 1,
                    softWrap = false,
                    style = dynamicTitleStyle.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.weight(1f).padding(end = spacing.medium)
                )

                Row(
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.widthIn(max = controlMaxWidth),
                    content = content
                )
            }
        }

        if (showBottomDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
            )
        }
    }
}
