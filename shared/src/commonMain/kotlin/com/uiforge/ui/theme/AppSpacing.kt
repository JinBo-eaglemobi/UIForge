package com.uiforge.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 应用程序的全局间距系统配置。
 *
 * 该数据类集中管理应用内使用的各种间距大小，以便于在不同屏幕密度或设备形态（如移动端与桌面端）
 * 之间进行一致的间距缩放和适配。
 *
 * @property extraSmall 极小间距，通常用于紧密的元素聚合（如提示图标与文本之间）。
 * @property small 小间距，通常用于相近元素的常规分隔。
 * @property medium 中等间距，通常作为默认的基础间距（如内边距、常规组件间距）。
 * @property large 大间距，通常用于区分不同的内容区块。
 * @property extraLarge 极大间距，通常用于页面级或大型区块间的分隔。
 */
data class AppSpacing(
    val extraSmall: Dp = 4.dp,
    val small: Dp = 8.dp,
    val medium: Dp = 16.dp,
    val large: Dp = 24.dp,
    val extraLarge: Dp = 32.dp,
    
    /** 是否处于桌面紧凑模式 */
    val isCompact: Boolean = false,

    /** 响应式视口宽度（用于计算弹窗与面板等比尺寸） */
    val viewportWidth: Dp = 1920.dp,

    /** 响应式视口高度（用于计算弹窗与面板等比尺寸） */
    val viewportHeight: Dp = 1080.dp,

    /** 警告/轻量确认弹窗宽度占比 */
    val dialogAlertWidthRatio: Float = 0.28f,

    /** 操作确认弹窗宽度占比 */
    val dialogConfirmWidthRatio: Float = 0.28f,

    /** 配置/表单弹窗宽度占比 */
    val dialogConfigWidthRatio: Float = 0.34f,

    /** 中型详情弹窗宽度占比 */
    val dialogMediumWidthRatio: Float = 0.45f,

    /** 大型面板弹窗宽度占比 */
    val dialogLargeWidthRatio: Float = 0.62f,

    /** 全景巨型弹窗宽度占比 */
    val dialogHugeWidthRatio: Float = 0.80f,

    /** 列表区最大高度占比 */
    val dialogListMaxHeightRatio: Float = 0.28f,

    /** 内容区最大高度占比 */
    val dialogContentMaxHeightRatio: Float = 0.58f,

    /** 输入框内部水平内边距 (水平 padding) */
    val textFieldPaddingHorizontal: Dp = if (isCompact) 10.dp else 16.dp,

    /** 输入框内部垂直内边距 (垂直 padding)：紧凑模式保留 6dp 呼吸感对标 IDEA；触控模式 12dp 确保 48dp 大热区不偏上 */
    val textFieldPaddingVertical: Dp = if (isCompact) 6.dp else 12.dp,
    
    /** 表单控件行间距 (垂直间距)：杜绝控件挤压贴死 */
    val formRowSpacing: Dp = if (isCompact) 10.dp else 14.dp,

    /** 表单控件列间距 (同一行内多输入框的水平间距)：保证如 X 与 Y、W 与 H 之间有清晰舒适的分隔 */
    val formColumnSpacing: Dp = if (isCompact) 10.dp else 14.dp,


    /** 行内置操作按钮（如“更新”、“卸载”、“安装”）最小安全宽度 */
    val buttonActionMinWidth: Dp = if (isCompact) 60.dp else 64.dp,

    /** 行内置操作按钮高度 */
    val buttonActionHeight: Dp = if (isCompact) 28.dp else 32.dp,

    /** 行内置操作按钮水平内边距（收敛过大边距，留足文字排版宽度） */
    val buttonActionPaddingHorizontal: Dp = if (isCompact) 8.dp else 10.dp,

    /** 行内置操作按钮垂直内边距 */
    val buttonActionPaddingVertical: Dp = 0.dp,

    /** 工业流线属性检查器与工作台双模式动态 Tokens (COMPACT 桌面高密度 vs TOUCH 移动大热区) */
    val inspectorFieldHeight: Dp = if (isCompact) 28.dp else 38.dp,
    val inspectorSectionHeaderHeight: Dp = if (isCompact) 28.dp else 38.dp,
    val inspectorCheckboxRowHeight: Dp = if (isCompact) 26.dp else 38.dp,
    val inspectorChipHeight: Dp = if (isCompact) 24.dp else 32.dp,
    val inspectorLabelWidth: Dp = if (isCompact) 86.dp else 88.dp,
    val inspectorNumberFieldWidth: Dp = if (isCompact) 58.dp else 62.dp,
    val inspectorControlGap: Dp = if (isCompact) 4.dp else 6.dp,
    val inspectorRowSpacing: Dp = if (isCompact) 6.dp else 10.dp,
    val inspectorInlineIconSize: Dp = if (isCompact) 14.dp else 18.dp,
    val inspectorFieldPaddingHorizontal: Dp = if (isCompact) 8.dp else 10.dp,
    val inspectorFieldPaddingVertical: Dp = if (isCompact) 2.dp else 4.dp,
    val inspectorFieldCornerRadius: Dp = if (isCompact) 4.dp else 6.dp,
    val searchFieldHeight: Dp = if (isCompact) 34.dp else 40.dp,
    val sidebarTabBarHeight: Dp = if (isCompact) 36.dp else 44.dp,
    val topBarHeight: Dp = if (isCompact) 52.dp else 56.dp,
    val rightSidebarHeaderHeight: Dp = if (isCompact) 40.dp else 48.dp,
    val menuItemMinHeight: Dp = if (isCompact) 36.dp else 44.dp,

    /**
     * 图标按钮与内部图标标准尺寸阶梯 (Icon & IconButton Tokens)
     * 遵循 8pt/4pt 空间网格系统与人机工程学比例：
     * - 前四阶（Micro/Compact/Standard/Large）与 AppIconButtonTier 外框容器尺寸严格成对守恒；
     * - 扩展阶梯（Badge/Inline/XLarge/Display/Hero）覆盖徽标、行内伴随、大图标与空态视觉，
     *   避免业务层硬编码非标字面量或误用容器 Token 作为图标尺寸。
     *
     * 0. Badge 微徽标阶梯 (12dp 图标)：仅限不可点击的纯装饰/状态微角标（如模型能力徽标、树状态标记），严禁用于主操作按钮
     */
    val iconBadgeSize: Dp = 12.dp,

    /** 1. Micro 微型阶梯 (20dp 容器 / 12dp 图标)：适用于树节点展开箭头、列表行内微型操作、表格极紧凑标记 */
    val iconButtonMicroSize: Dp = 20.dp,
    val iconMicroSize: Dp = 12.dp,

    /** 1.5 Inline 行内伴随阶梯 (14dp 图标)：适用于行内文本伴随图标、胶囊关闭/移除、时间戳/元数据与菜单分组头 */
    val iconInlineSize: Dp = 14.dp,

    /** 2. Compact 紧凑阶梯 (28dp 容器 / 16dp 图标)：适用于侧边栏 Header、画布悬浮工具栏、代码块控制栏、紧凑搜索栏 */
    val iconButtonCompactSize: Dp = 28.dp,
    val iconCompactSize: Dp = 16.dp,

    /** 3. Standard 标准阶梯 (32dp 容器 / 18dp 图标)：适用于弹窗 Header 关闭键、主要面板顶部工具条、常规功能按钮 */
    val iconButtonStandardSize: Dp = 32.dp,
    val iconStandardSize: Dp = 18.dp,

    /** 4. Large 显著阶梯 (36dp 容器 / 20dp 图标)：适用于应用全局 TopBar 返回键、大厅全局操作、主工作区核心切换操作 */
    val iconButtonLargeSize: Dp = 36.dp,
    val iconLargeSize: Dp = 20.dp,

    /** 5. XLarge 大图标阶梯 (24dp 图标)：适用于卡片主图标、弹窗头部装饰图标、导航区主图标与默认 24dp 显式收口 */
    val iconXLargeSize: Dp = 24.dp,

    /** 6. Display 局部展示阶梯 (32dp 图标)：适用于局部模块空态、错误态或提示占位图标 */
    val iconDisplaySize: Dp = 32.dp,

    /** 7. Hero 主视觉阶梯 (48dp 图标)：适用于全屏空态、拖拽上传区、引导页主视觉图标 */
    val iconHeroSize: Dp = 48.dp,

    /** Markdown 代码块与代码审查器专属语义化尺寸 Tokens */
    val codeBlockCornerRadius: Dp = 8.dp,
    val codeBlockBadgeCornerRadius: Dp = 4.dp,
    val codeBlockHeaderOverlaySpace: Dp = 40.dp,
    val codeBlockTallMinHeight: Dp = 260.dp,
    val codeBlockTallMaxHeight: Dp = 560.dp,
    val codeBlockShortMinHeight: Dp = 160.dp,
    val codeBlockShortMaxHeight: Dp = 360.dp,
    val codeLineNumberWidth: Dp = 36.dp,

    /** 外部沙盒检查器与节点树专属语义化尺寸 Tokens */
    val sandboxNodeTypeTagWidth: Dp = if (isCompact) 44.dp else 48.dp,
    val sandboxTreeIndentStep: Dp = 10.dp,
    val sandboxTreeScrollbarClearance: Dp = 10.dp,
    val sandboxBadgePaddingH: Dp = 6.dp,
    val sandboxBadgePaddingV: Dp = 2.dp,
    val sandboxTreeRowSpacing: Dp = 2.dp,
    val sandboxThinBorderWidth: Dp = 1.dp,
    val sandboxLeftTreeWidth: Dp = if (isCompact) 256.dp else 280.dp,
    val sandboxLeftTreeMinWidth: Dp = 200.dp,
    val sandboxLeftTreeMaxWidth: Dp = 400.dp,
    val sandboxRightInspectorWidth: Dp = if (isCompact) 340.dp else 380.dp,
    val sandboxRightInspectorMinWidth: Dp = 260.dp,
    val sandboxRightInspectorMaxWidth: Dp = 500.dp,
    val sandboxPropLabelWidth: Dp = if (isCompact) 76.dp else 88.dp,
    val sandboxTinyCornerRadius: Dp = 3.dp,
    val sandboxFocusBorderWidth: Dp = 2.dp,
    val sandboxOverlayStrokeWidth: Dp = 1.5.dp,
    val sandboxSelectedBorderWidth: Dp = 2.5.dp,
    val sandboxOverlayIconSize: Dp = if (isCompact) 20.dp else 22.dp,
    val sandboxToolbarInlineIconSize: Dp = if (isCompact) 13.dp else 14.dp,
    val sandboxMissingAssetIconSize: Dp = if (isCompact) 20.dp else 22.dp,
    val sandboxTreeArrowSpacerWidth: Dp = if (isCompact) 14.dp else 16.dp,
    val sandboxTreePillPaddingH: Dp = 4.dp,
    val sandboxTreePillPaddingV: Dp = 1.dp,
    val sandboxJsonTreeWidthDefault: Dp = 360.dp,
    val sandboxJsonTreeWidthMin: Dp = 240.dp,
    val sandboxJsonTreeWidthMax: Dp = 560.dp,
    val sandboxHeaderTagSpacing: Dp = 6.dp,
    val sandboxHairlineBorderWidth: Dp = 1.dp,
    val sandboxBadgeCornerRadius: Dp = 3.dp,

    /** 桌面工业流线全局线条宽度 Tokens（分割线、窗体外框、聚焦描边） */
    val hairlineBorderWidth: Dp = 1.dp,
    val focusBorderWidth: Dp = 2.dp,

    /** IDEA 风格左右工具条与工具面板专属语义化尺寸 Tokens */
    val toolStripeWidth: Dp = if (isCompact) 38.dp else 44.dp,
    val toolStripeButtonSize: Dp = if (isCompact) 30.dp else 34.dp,
    val toolStripeIconSize: Dp = if (isCompact) 18.dp else 20.dp,
    val toolStripeButtonRadius: Dp = 6.dp,
    val toolPanelHeaderHeight: Dp = if (isCompact) 34.dp else 40.dp
) {
    /**
     * 弹窗标准宽度 Tokens 阶梯体系 (Design Tokens)
     * [dialogAlertWidth] 用于轻量警告、操作二次确认、简单输入等微型弹窗（默认按 28% 视口宽动态计算，收敛于 320dp ~ 92% 视口宽）。
     */
    val dialogAlertWidth: Dp
        get() = (viewportWidth * dialogAlertWidthRatio).coerceIn(320.dp, (viewportWidth * 0.92f).coerceAtLeast(320.dp))

    /**
     * [dialogConfirmWidth] 兼容现有调用点，对应 [dialogAlertWidth]。
     */
    val dialogConfirmWidth: Dp
        get() = (viewportWidth * dialogConfirmWidthRatio).coerceIn(320.dp, (viewportWidth * 0.92f).coerceAtLeast(320.dp))

    /**
     * [dialogConfigWidth] 用于添加图层、编译环境、通用配置等复杂表单弹窗。
     */
    val dialogConfigWidth: Dp
        get() = (viewportWidth * dialogConfigWidthRatio).coerceIn(380.dp, (viewportWidth * 0.92f).coerceAtLeast(380.dp))

    /**
     * [dialogMediumWidth] 用于中型详情、资产列表、快捷操作等弹窗。
     */
    val dialogMediumWidth: Dp
        get() = (viewportWidth * dialogMediumWidthRatio).coerceIn(480.dp, (viewportWidth * 0.94f).coerceAtLeast(480.dp))

    /**
     * [dialogLargeWidth] 用于大型多栏布局、大图对比与编辑器类弹窗。
     */
    val dialogLargeWidth: Dp
        get() = (viewportWidth * dialogLargeWidthRatio).coerceIn(640.dp, (viewportWidth * 0.95f).coerceAtLeast(640.dp))

    /**
     * [dialogHugeWidth] 用于全景工作台、会话原始网络通信档案等信息密集型宽屏弹窗。
     */
    val dialogHugeWidth: Dp
        get() = (viewportWidth * dialogHugeWidthRatio).coerceIn(760.dp, (viewportWidth * 0.96f).coerceAtLeast(760.dp))

    /** 弹窗内列表/条目滚动区域最大高度约束 */
    val dialogListMaxHeight: Dp
        get() = (viewportHeight * dialogListMaxHeightRatio).coerceIn(180.dp, (viewportHeight * 0.60f).coerceAtLeast(180.dp))

    /** 弹窗内复杂配置表单区最大高度约束 */
    val dialogContentMaxHeight: Dp
        get() = (viewportHeight * dialogContentMaxHeightRatio).coerceIn(320.dp, (viewportHeight * 0.85f).coerceAtLeast(320.dp))
}

/**
 * 用于在 Compose 树中向下传递 [AppSpacing] 实例的 CompositionLocal。
 * 可以通过 `LocalAppSpacing.current` 访问当前的间距配置。
 */
val LocalAppSpacing = staticCompositionLocalOf { AppSpacing() }

/**
 * 默认间距配置。
 * 适用于具有触控交互的设备或移动端应用，提供较大的点击区域和宽松的视觉布局。
 */
val DefaultSpacing = AppSpacing(
    extraSmall = 4.dp,
    small = 8.dp,
    medium = 16.dp,
    large = 24.dp,
    extraLarge = 32.dp,
    isCompact = false,
    textFieldPaddingHorizontal = 16.dp,
    textFieldPaddingVertical = 12.dp,
    formRowSpacing = 14.dp,
    formColumnSpacing = 14.dp,
    buttonActionMinWidth = 64.dp,
    buttonActionHeight = 32.dp,
    buttonActionPaddingHorizontal = 10.dp,
    buttonActionPaddingVertical = 0.dp,
    inspectorFieldHeight = 38.dp,
    inspectorSectionHeaderHeight = 38.dp,
    inspectorCheckboxRowHeight = 38.dp,
    inspectorChipHeight = 32.dp,
    inspectorLabelWidth = 88.dp,
    inspectorNumberFieldWidth = 62.dp,
    inspectorControlGap = 6.dp,
    inspectorRowSpacing = 10.dp,
    inspectorInlineIconSize = 18.dp,
    inspectorFieldPaddingHorizontal = 10.dp,
    inspectorFieldPaddingVertical = 4.dp,
    inspectorFieldCornerRadius = 6.dp,
    searchFieldHeight = 40.dp,
    sidebarTabBarHeight = 44.dp,
    topBarHeight = 56.dp,
    rightSidebarHeaderHeight = 48.dp,
    menuItemMinHeight = 44.dp
)

/**
 * 紧凑间距配置。
 * 适用于高密度的 PC 端或桌面端应用，空间利用率更高，适合密集的数据展示。
 */
val CompactSpacing = AppSpacing(
    extraSmall = 4.dp,
    small = 8.dp,
    medium = 12.dp,
    large = 18.dp,
    extraLarge = 24.dp,
    isCompact = true,
    textFieldPaddingHorizontal = 10.dp,
    textFieldPaddingVertical = 6.dp,
    formRowSpacing = 10.dp,
    formColumnSpacing = 10.dp,
    buttonActionMinWidth = 60.dp,
    buttonActionHeight = 28.dp,
    buttonActionPaddingHorizontal = 8.dp,
    buttonActionPaddingVertical = 0.dp,
    inspectorFieldHeight = 28.dp,
    inspectorSectionHeaderHeight = 28.dp,
    inspectorCheckboxRowHeight = 26.dp,
    inspectorChipHeight = 24.dp,
    inspectorLabelWidth = 86.dp,
    inspectorNumberFieldWidth = 58.dp,
    inspectorControlGap = 4.dp,
    inspectorRowSpacing = 6.dp,
    inspectorInlineIconSize = 14.dp,
    inspectorFieldPaddingHorizontal = 8.dp,
    inspectorFieldPaddingVertical = 2.dp,
    inspectorFieldCornerRadius = 4.dp,
    searchFieldHeight = 34.dp,
    sidebarTabBarHeight = 36.dp,
    topBarHeight = 52.dp,
    rightSidebarHeaderHeight = 40.dp,
    menuItemMinHeight = 36.dp
)
