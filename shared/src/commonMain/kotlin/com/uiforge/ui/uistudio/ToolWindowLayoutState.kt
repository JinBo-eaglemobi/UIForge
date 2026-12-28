package com.uiforge.ui.uistudio

import kotlinx.serialization.Serializable

/**
 * IDEA 风格左右工具条及双区（TOP / BOTTOM）面板布局持久化状态。
 *
 * 规则：
 * - 同一侧同一分区（如 LEFT+TOP）内同时最多激活 1 个工具窗口；
 * - 同一侧的 TOP 与 BOTTOM 分区可同时各自激活 1 个工具窗口，实现上下分屏；
 * - 拖拽可将任意图标移至任意侧（LEFT / RIGHT）的任意分区（TOP / BOTTOM）及任意顺序位置；
 * - 所有工具窗口 [UIStudioToolWindow] 始终保证唯一出现且不丢失。
 */
@Serializable
data class ToolWindowLayoutState(
    val leftTopIcons: List<UIStudioToolWindow> = listOf(
        UIStudioToolWindow.VIEWS,
        UIStudioToolWindow.HIERARCHY,
        UIStudioToolWindow.PREVIEW
    ),
    val leftBottomIcons: List<UIStudioToolWindow> = emptyList(),
    val rightTopIcons: List<UIStudioToolWindow> = listOf(
        UIStudioToolWindow.PROPERTY,
        UIStudioToolWindow.TRANSITIONS,
        UIStudioToolWindow.AI_CHAT,
        UIStudioToolWindow.NOTIFICATIONS
    ),
    val rightBottomIcons: List<UIStudioToolWindow> = emptyList(),
    val activeLeftTop: UIStudioToolWindow? = UIStudioToolWindow.VIEWS,
    val activeLeftBottom: UIStudioToolWindow? = null,
    val activeRightTop: UIStudioToolWindow? = UIStudioToolWindow.PROPERTY,
    val activeRightBottom: UIStudioToolWindow? = null,
    val leftTopHeightRatio: Float = 0.45f,
    val rightTopHeightRatio: Float = 0.55f,
    /** 左侧一体化三段式工具组独立显隐状态（共享宽度，固定自上而下：视图 → 图层 → 预览） */
    val isLeftViewsVisible: Boolean = true,
    val isLeftHierarchyVisible: Boolean = true,
    val isLeftPreviewVisible: Boolean = true,
    /** 左侧一体化三段式工具组高度权重 */
    val leftViewsHeightWeight: Float = 0.50f,
    val leftHierarchyHeightWeight: Float = 0.25f,
    val leftPreviewHeightWeight: Float = 0.25f,
    /** 上次收起左侧面板前各段显隐状态，用于 TopBar 一键展开恢复 */
    val lastLeftViewsVisible: Boolean = true,
    val lastLeftHierarchyVisible: Boolean = true,
    val lastLeftPreviewVisible: Boolean = true,
    /** 上次收起左侧面板前各分区激活项，用于兼容旧配置恢复 */
    val lastActiveLeftTop: UIStudioToolWindow? = UIStudioToolWindow.VIEWS,
    val lastActiveLeftBottom: UIStudioToolWindow? = null,
    /** 上次收起右侧面板前各分区激活项，用于 TopBar 一键展开恢复 */
    val lastActiveRightTop: UIStudioToolWindow? = UIStudioToolWindow.PROPERTY,
    val lastActiveRightBottom: UIStudioToolWindow? = null
) {
    /** 左侧一体化工具组固定有序列表 */
    fun activeLeftPanels(): List<UIStudioToolWindow> = buildList {
        if (isLeftViewsVisible) add(UIStudioToolWindow.VIEWS)
        if (isLeftHierarchyVisible) add(UIStudioToolWindow.HIERARCHY)
        if (isLeftPreviewVisible) add(UIStudioToolWindow.PREVIEW)
    }

    /** 判断指定左侧工具是否处于展开态 */
    fun isLeftToolVisible(tool: UIStudioToolWindow): Boolean = when (tool) {
        UIStudioToolWindow.VIEWS -> isLeftViewsVisible
        UIStudioToolWindow.HIERARCHY -> isLeftHierarchyVisible
        UIStudioToolWindow.PREVIEW -> isLeftPreviewVisible
        else -> false
    }

    /** 返回更新指定左侧工具显隐后的新布局状态 */
    fun withLeftToolVisible(tool: UIStudioToolWindow, visible: Boolean): ToolWindowLayoutState = when (tool) {
        UIStudioToolWindow.VIEWS -> copy(isLeftViewsVisible = visible)
        UIStudioToolWindow.HIERARCHY -> copy(isLeftHierarchyVisible = visible)
        UIStudioToolWindow.PREVIEW -> copy(isLeftPreviewVisible = visible)
        else -> this
    }

    /** 获取指定左侧工具的高度权重 */
    fun weightForLeftTool(tool: UIStudioToolWindow): Float = when (tool) {
        UIStudioToolWindow.VIEWS -> leftViewsHeightWeight.coerceIn(0.1f, 0.8f)
        UIStudioToolWindow.HIERARCHY -> leftHierarchyHeightWeight.coerceIn(0.1f, 0.8f)
        UIStudioToolWindow.PREVIEW -> leftPreviewHeightWeight.coerceIn(0.1f, 0.8f)
        else -> 0.33f
    }

    /** 获取指定侧与分区的图标列表 */
    fun iconsFor(side: ToolWindowSide, slot: ToolWindowSlot): List<UIStudioToolWindow> = when (side) {
        ToolWindowSide.LEFT -> if (slot == ToolWindowSlot.TOP) leftTopIcons else leftBottomIcons
        ToolWindowSide.RIGHT -> if (slot == ToolWindowSlot.TOP) rightTopIcons else rightBottomIcons
    }

    /** 获取指定侧与分区当前激活的工具窗口 */
    fun activeFor(side: ToolWindowSide, slot: ToolWindowSlot): UIStudioToolWindow? = when (side) {
        ToolWindowSide.LEFT -> if (slot == ToolWindowSlot.TOP) activeLeftTop else activeLeftBottom
        ToolWindowSide.RIGHT -> if (slot == ToolWindowSlot.TOP) activeRightTop else activeRightBottom
    }

    /** 指定侧是否至少有一个激活的工具窗口（即侧边内容面板是否展开） */
    fun isSideExpanded(side: ToolWindowSide): Boolean = when (side) {
        ToolWindowSide.LEFT -> isLeftViewsVisible || isLeftHierarchyVisible || isLeftPreviewVisible
        ToolWindowSide.RIGHT -> activeRightTop != null || activeRightBottom != null
    }

    /** 查找工具窗口当前所处的侧边栏与分区 */
    fun locate(tool: UIStudioToolWindow): Pair<ToolWindowSide, ToolWindowSlot>? {
        if (tool in leftTopIcons) return ToolWindowSide.LEFT to ToolWindowSlot.TOP
        if (tool in leftBottomIcons) return ToolWindowSide.LEFT to ToolWindowSlot.BOTTOM
        if (tool in rightTopIcons) return ToolWindowSide.RIGHT to ToolWindowSlot.TOP
        if (tool in rightBottomIcons) return ToolWindowSide.RIGHT to ToolWindowSlot.BOTTOM
        return null
    }

    /** 返回将指定工具窗口置为激活态后的新布局状态 */
    fun withActivated(tool: UIStudioToolWindow): ToolWindowLayoutState {
        if (tool == UIStudioToolWindow.VIEWS || tool == UIStudioToolWindow.HIERARCHY || tool == UIStudioToolWindow.PREVIEW) {
            return withLeftToolVisible(tool, true)
        }
        val (side, slot) = locate(tool) ?: return this
        if (activeFor(side, slot) == tool) return this
        return when (side) {
            ToolWindowSide.LEFT -> if (slot == ToolWindowSlot.TOP) {
                copy(activeLeftTop = tool)
            } else {
                copy(activeLeftBottom = tool)
            }
            ToolWindowSide.RIGHT -> if (slot == ToolWindowSlot.TOP) {
                copy(activeRightTop = tool)
            } else {
                copy(activeRightBottom = tool)
            }
        }
    }

    /**
     * 自愈校验：
     * - 左侧固定为一体化三段工具组 `[VIEWS, HIERARCHY, PREVIEW]`（`ASSETS` 已融合进 `VIEWS`，自动迁移剔除）；
     * - 右侧保证 `PROPERTY` 与 `AI_CHAT` 唯一存在且不丢失。
     */
    fun normalized(): ToolWindowLayoutState {
        val leftSet = setOf(UIStudioToolWindow.VIEWS, UIStudioToolWindow.HIERARCHY, UIStudioToolWindow.PREVIEW)
        val rightAllowed = setOf(
            UIStudioToolWindow.PROPERTY,
            UIStudioToolWindow.TRANSITIONS,
            UIStudioToolWindow.AI_CHAT,
            UIStudioToolWindow.NOTIFICATIONS
        )
        val seenRight = mutableSetOf<UIStudioToolWindow>()
        val cleanRT = rightTopIcons.filter { it in rightAllowed && seenRight.add(it) }
        val cleanRB = rightBottomIcons.filter { it in rightAllowed && seenRight.add(it) }
        val missingRight = rightAllowed.filter { it !in seenRight }
        val finalRT = cleanRT + missingRight

        val totalW = (leftViewsHeightWeight.coerceAtLeast(0.1f) +
            leftHierarchyHeightWeight.coerceAtLeast(0.1f) +
            leftPreviewHeightWeight.coerceAtLeast(0.1f)).coerceAtLeast(0.3f)

        return copy(
            leftTopIcons = listOf(UIStudioToolWindow.VIEWS, UIStudioToolWindow.HIERARCHY, UIStudioToolWindow.PREVIEW),
            leftBottomIcons = emptyList(),
            rightTopIcons = finalRT,
            rightBottomIcons = cleanRB,
            activeLeftTop = if (isLeftViewsVisible) UIStudioToolWindow.VIEWS else null,
            activeLeftBottom = null,
            activeRightTop = activeRightTop?.takeIf { it in finalRT },
            activeRightBottom = activeRightBottom?.takeIf { it in cleanRB },
            leftTopHeightRatio = leftTopHeightRatio.coerceIn(0.1f, 0.9f),
            rightTopHeightRatio = rightTopHeightRatio.coerceIn(0.1f, 0.9f),
            leftViewsHeightWeight = (leftViewsHeightWeight.coerceAtLeast(0.1f) / totalW).coerceIn(0.1f, 0.8f),
            leftHierarchyHeightWeight = (leftHierarchyHeightWeight.coerceAtLeast(0.1f) / totalW).coerceIn(0.1f, 0.8f),
            leftPreviewHeightWeight = (leftPreviewHeightWeight.coerceAtLeast(0.1f) / totalW).coerceIn(0.1f, 0.8f)
        )
    }
}
