package com.uiforge.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 全局通用下拉菜单联动容器 (AppDropdownMenu)。
 *
 * 核心定位：
 * 作为纯粹的触发器与浮层菜单联动底座，负责将任意自定义展示组件 (Trigger) 与统一浮层菜单 (AppMenu) 进行空间几何绑定。
 *
 * 核心几何与物理算法特性：
 * 1. 【Y 轴起始对齐】：无论向上或向下弹出，均严格从展示组件的顶边或底边作为物理起点展开，不遮挡展示组件本体；
 * 2. 【X 轴智能对齐】：根据右侧/左侧视口剩余空间自适应判定：
 *    - 向右展开：菜单左边沿与展示组件左边沿对齐（offset.x = 0）；
 *    - 向左展开：菜单右边沿与展示组件右边沿对齐（offset.x = anchorWidth - targetWidth）；
 * 3. 【宽度受控与自然撑开】：
 *    - [matchAnchorWidth] = true（默认）：弹出菜单宽度严格跟随展示组件宽度；
 *    - [matchAnchorWidth] = false：弹出菜单宽度依据 [contentWidthDp]（或内容最大文案）自然向外撑开，
 *      且最大宽度受当前软件窗口渲染范围（85% 视口）物理钳制。
 *
 * @param expanded 菜单是否展开
 * @param onDismissRequest 关闭菜单回调
 * @param onExpandRequest 展开菜单回调（可选）
 * @param modifier 外部修饰符
 * @param matchAnchorWidth 是否限制弹出菜单宽度与展示组件相同，默认为 true
 * @param contentWidthDp 当 [matchAnchorWidth] 为 false 时的目标内容宽度（为 null 时按自然尺寸自适应）
 * @param minWidth 弹出菜单最小宽度下限，默认为 80.dp
 * @param title 菜单顶部可选标题
 * @param totalCount 菜单可选条目计数
 * @param headerContent 菜单顶部扩展插槽
 * @param footerContent 菜单底部扩展插槽
 * @param trigger 展示框/触发器插槽，向外部暴露当前展开状态与切换回调
 * @param menuContent 菜单内容插槽，向外部暴露关闭回调
 */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onExpandRequest: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    matchAnchorWidth: Boolean = true,
    contentWidthDp: Dp? = null,
    minWidth: Dp = 80.dp,
    tier: AppMenuTier = AppMenuTier.COMPACT,
    isUpwardExplicit: Boolean? = null,
    title: String? = null,
    totalCount: Int? = null,
    headerContent: (@Composable ColumnScope.() -> Unit)? = null,
    footerContent: (@Composable ColumnScope.() -> Unit)? = null,
    trigger: @Composable (isExpanded: Boolean, toggle: () -> Unit) -> Unit,
    menuContent: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit
) {
    val density = LocalDensity.current
    val windowInfo = LocalWindowInfo.current

    var anchorWidthDp by remember { mutableStateOf(0.dp) }

    Box(
        modifier = modifier.onGloballyPositioned { coords ->
            with(density) {
                anchorWidthDp = coords.size.width.toDp()
            }
        }
    ) {
        // 渲染宿主展示框/触发器
        trigger(expanded) {
            if (expanded) onDismissRequest() else onExpandRequest?.invoke()
        }

        // 仅在已展开时挂载 AppMenu，并通过 matchParentSize() 精确传递触发器物理边界
        if (expanded) {
            val windowWidthDp = with(density) { windowInfo.containerSize.width.toDp() }
            val safeViewportWidth = if (windowWidthDp > 0.dp) windowWidthDp else 800.dp
            val maxAllowedWidth = safeViewportWidth * 0.85f

            // 目标宽度计算：matchAnchorWidth 为 true 时紧贴选框；为 false 时按自然内容撑开并受视口 85% 钳制
            val targetWidthDp = if (matchAnchorWidth) {
                anchorWidthDp.coerceAtLeast(minWidth)
            } else {
                val candidateWidth = contentWidthDp ?: maxOf(anchorWidthDp, tier.minWidth)
                candidateWidth.coerceIn(minWidth, maxAllowedWidth)
            }

            AppMenu(
                expanded = expanded,
                onDismissRequest = onDismissRequest,
                modifier = Modifier.matchParentSize(),
                tier = tier,
                anchorWidth = targetWidthDp,
                desiredContentWidth = targetWidthDp,
                isUpwardExplicit = isUpwardExplicit,
                title = title,
                totalCount = totalCount,
                headerContent = headerContent,
                footerContent = footerContent
            ) {
                menuContent(onDismissRequest)
            }
        }
    }
}
