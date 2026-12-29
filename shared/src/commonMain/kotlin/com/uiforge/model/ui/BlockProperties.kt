package com.uiforge.model.ui

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import com.uiforge.data.TemplateFile

/**
 * 具有文本排版和渲染样式特征的组件属性接口。
 */
interface TextStyled {
    /** 文本字符串内容 */
    val text: String
    /** 十六进制文本颜色代码（如 "#FFFFFF"） */
    val textColor: String
    /** 字体大小（sp/pt） */
    val textSize: Int
    /** 是否加粗 */
    val isBold: Boolean
    /** 是否倾斜 */
    val isItalic: Boolean
    /** 水平对齐方式（LEFT, CENTER, RIGHT） */
    val horizontalAlign: String
    /** 垂直对齐方式（TOP, CENTER, BOTTOM） */
    val verticalAlign: String
    /** 文字外描边颜色（如 "#000000"，空表示无描边） */
    val strokeColor: String
    /** 文字外描边宽度（像素） */
    val strokeWidth: Float
    /** 字符间距（像素，纯整数） */
    val letterSpacing: Int get() = 0
    /** 位图字体唯一标识符（空字符串表示使用系统默认矢量字体） */
    val fontId: String get() = ""
}

/**
 * 颜色滤镜配置信息（亮度、对比度、饱和度、色相）。
 */
@Serializable
data class ColorFilterConfig(
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val hue: Float = 0f
)

/**
 * UI 元件通用导出属性（初始可见性、混合模式、颜色滤镜、自定义元数据）。
 */
@Serializable
data class CommonElementProperties(
    val visible: Boolean = true,
    val blendMode: String = "normal",
    val colorFilter: ColorFilterConfig? = null,
    val customData: String = ""
)

/**
 * 定义不同 UI 组件特有的属性配置模型。
 * 这是一个密封类，每个子类对应一种特定类型的 UI 组件属性。
 */
@Serializable
sealed class BlockProperties {
    @Transient
    open val common: CommonElementProperties = CommonElementProperties()

    /**
     * 图片或图标组件的属性配置。
     *
     * @property scaleMode 图片缩放绘制模式，默认为 [ImageScaleMode.NONE]。
     * @property ninePatchConfig 当缩放模式为 [ImageScaleMode.NINE_PATCH] 时使用的九宫格配置信息。
     */
    @Serializable
    data class ImageProperties(
        val scaleMode: ImageScaleMode = ImageScaleMode.NONE,
        val ninePatchConfig: NinePatchConfig = NinePatchConfig(),
        val color: String = "#FFFFFF",
        val brightness: Int = 255,
        val flip: Int = 0,
        val fillMethod: Int = 0,
        val fillOrigin: Int = 0,
        val fillClockwise: Boolean = true,
        val fillAmount: Float = 1.0f,
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * 按钮组件的属性配置。
     *
     * @property text 按钮上显示的文案。
     * @property isMultiState 指示是否为按钮生成多种状态（如：正常、按下、禁用）的图片。
     * @property pressedUri 按钮处于按下状态（Pressed）时的图片资源路径。
     * @property disabledUri 按钮处于禁用状态（Disabled）时的图片资源路径。
     * @property pressedPrompt 按下状态（Pressed）的独立生图提示词。
     * @property disabledPrompt 禁用状态（Disabled）的独立生图提示词。
     * @property downEffect 按压视觉反馈效果（0: 无, 1: 滤镜变暗, 2: 中心向心缩放）。
     * @property downEffectValue 按压反馈系数（例如变暗 0.8 / 0.65，缩放 0.92）。
     * @property mode 按钮交互模式（Common: 普通点击, Check: 勾选复选, Radio: 单选互斥）。
     * @property relatedController 单选关联控制器名。
     * @property pageId 单选对应的页面标识。
     * @property sound 按键音效名。
     */
    @Serializable
    data class ButtonProperties(
        val text: String = "",
        val isMultiState: Boolean = false,
        val pressedUri: TemplateFile? = null,
        val disabledUri: TemplateFile? = null,
        val pressedPrompt: String = "",
        val disabledPrompt: String = "",
        val downEffect: Int = 1,
        val downEffectValue: Float = 0.8f,
        val mode: String = "Common",
        val relatedController: String = "",
        val pageId: String = "",
        val sound: String = "",
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * 视图容器组件/复合组件（COMPONENT）的属性配置。
     *
     * @property backgroundColor 视图的背景颜色，通常采用十六进制字符串格式（例如："#FFFFFF"）。
     * @property clipOverflow 是否裁剪/隐藏超出视图范围的子内容（overflow: hidden）。
     * @property layoutType 面板子级排版模型（"none": 绝对定位, "vertical": 垂直一维流, "horizontal": 横向一维流）。
     * @property gap 一维流式排版下子元件的固定物理间距（像素）。
     * @property flexWrap 横向一维流（horizontal）是否开启弹性自适应换行折行。
     * @property alignItems 交叉轴统一对齐模型（"flex-start", "center", "flex-end", "stretch"）。
     * @property justifyContent 主轴统一对齐模型（"flex-start", "center", "flex-end", "space-between", "space-around", "space-evenly"）。
     * @property scrollType 容器触控滚动控制（-1: 无滚动, 0: 横向滚动, 1: 纵向滚动, 2: 双向滚动）。
     * @property overflow 容器溢出裁剪状态（0: Visible, 1: Hidden, 2: Scroll）。
     * @property paddingTop 顶边安全内边距（像素）。
     * @property paddingBottom 底边安全内边距（像素）。
     * @property paddingLeft 左边安全内边距（像素）。
     * @property paddingRight 右边安全内边距（像素）。
     */
    @Serializable
    data class ViewProperties(
        val backgroundColor: String = "",
        val clipOverflow: Boolean = false,
        val layoutType: String = "none",
        val gap: Int = 0,
        val flexWrap: Boolean = false,
        val alignItems: String = "flex-start",
        val justifyContent: String = "flex-start",
        val scrollType: Int = -1,
        val overflow: Int = 0,
        val paddingTop: Int = 0,
        val paddingBottom: Int = 0,
        val paddingLeft: Int = 0,
        val paddingRight: Int = 0,
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * 文本显示组件的属性配置。
     *
     * @property text 要显示的文本内容。
     * @property textColor 文本的字体颜色，采用十六进制字符串格式（例如："#000000"）。
     * @property textSize 文本的字体大小（像素）。
     * @property isBold 是否加粗。
     * @property isItalic 是否倾斜。
     * @property horizontalAlign 水平对齐方式: LEFT, CENTER, RIGHT。
     * @property verticalAlign 垂直对齐方式: TOP, CENTER, BOTTOM。
     * @property strokeColor 描边颜色。
     * @property strokeWidth 描边宽度。
     * @property isUbb 是否开启 UBB 富文本解析（支持颜色 [color] / 加粗 [b] 等）。
     * @property leading 文本行间距（像素）。
     * @property letterSpacing 字符间距（像素）。
     * @property fontId 位图字体唯一标识符（空字符串表示使用系统默认矢量字体）。
     * @property underline 是否添加下划线。
     * @property singleLine 是否限制为单行文本。
     */
    @Serializable
    data class TextProperties(
        override val text: String = "",
        override val textColor: String = "#000000",
        override val textSize: Int = 14,
        override val isBold: Boolean = false,
        override val isItalic: Boolean = false,
        override val horizontalAlign: String = "CENTER",
        override val verticalAlign: String = "CENTER",
        override val strokeColor: String = "",
        override val strokeWidth: Float = 0f,
        val isUbb: Boolean = false,
        val leading: Int = 4,
        override val letterSpacing: Int = 0,
        override val fontId: String = "",
        val autoSize: String = "both",
        val underline: Boolean = false,
        val singleLine: Boolean = false,
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties(), TextStyled

    /**
     * 文本输入框组件的属性配置。
     *
     * @property hintText 输入框为空时显示的提示文案（Placeholder）。
     * @property textColor 输入文本的字体颜色。
     * @property textSize 输入文本的字体大小。
     * @property maxLength 允许输入的最大字符长度，设置为 -1 表示不限制长度。
     * @property isBold 是否加粗。
     * @property isItalic 是否倾斜。
     * @property horizontalAlign 水平对齐方式: LEFT, CENTER, RIGHT。
     * @property verticalAlign 垂直对齐方式: TOP, CENTER, BOTTOM。
     * @property strokeColor 描边颜色。
     * @property strokeWidth 描边宽度。
     * @property fontId 位图字体唯一标识符（空字符串表示使用系统默认矢量字体）。
     * @property isPassword 是否为密码隐藏输入模式。
     * @property singleLine 是否限制为单行输入。
     */
    @Serializable
    data class InputProperties(
        val hintText: String = "",
        override val textColor: String = "#808080",
        override val textSize: Int = 14,
        val maxLength: Int = -1,
        override val isBold: Boolean = false,
        override val isItalic: Boolean = false,
        override val horizontalAlign: String = "LEFT",
        override val verticalAlign: String = "CENTER",
        override val strokeColor: String = "",
        override val strokeWidth: Float = 0f,
        override val fontId: String = "",
        val isPassword: Boolean = false,
        val singleLine: Boolean = true,
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties(), TextStyled {
        override val text: String get() = hintText
    }

    /**
     * 列表静态预览与导出数据条目（对应官方 UI 软件「编辑列表数据」）。
     */
    @Serializable
    data class ListItemData(
        val url: String = "",
        val title: String = "",
        val icon: String = "",
        val name: String = "",
        val selectedTitle: String = "",
        val selectedIcon: String = ""
    )

    /**
     * 动态滚动列表/网格容器组件（LIST，对齐 fgui.GList / PureList）的属性配置。
     *
     * @property listLayout 列表空间布局分布（"SingleColumn": 垂直单列, "SingleRow": 水平单行, "FlowHorizontal": 横向换行网格, "FlowVertical": 纵向换列网格, "Pagination": 分页网格）。
     * @property lineGap 列表子项（行）之间的间距像素值。
     * @property columnGap 列表子项（列）之间的间距像素值。
     * @property align 列表整体在水平方向的对齐方式（"left", "center", "right"）。
     * @property verticalAlign 列表整体在垂直方向的对齐方式（"top", "middle", "bottom"）。
     * @property scrollType 容器触控滚动控制（-1: 无滚动, 0: 横向滚动, 1: 纵向滚动, 2: 双向滚动）。
     * @property overflow 容器溢出裁剪状态（0: Visible, 1: Hidden, 2: Scroll）。
     * @property lineCount 物理行数（在 FlowVertical 或 Pagination 时有效）。
     * @property columnCount 物理列数（在 FlowHorizontal 或 Pagination 时有效）。
     * @property autoResizeItem 行未排满时是否自动放大该行元素铺满整行。
     * @property childrenRenderOrder 子项渲染顺序（"Ascent": 升序, "Descent": 降序, "Arch": 拱形）。
     * @property apexIndex 拱形渲染时的顶点索引。
     * @property selectionController 选择控制关联的控制器名。
     * @property pageController 分页控制关联的控制器名。
     * @property margin 列表四周边距（"top,bottom,left,right"，默认 "0,0,0,0"）。
     * @property treeView 是否激活树视图模式。
     * @property clearDataOnExport 导出时是否清空静态列表数据（仅用于设计期预览，不写入导出结果）。
     * @property listItems 静态编辑列表数据条目集合（用于在画布与截图中直接按数据多实例展开预览）。
     */
    @Serializable
    data class ListProperties(
        val listLayout: String = "SingleColumn",
        val lineGap: Int = 0,
        val columnGap: Int = 0,
        val align: String = "left",
        val verticalAlign: String = "top",
        val scrollType: Int = 1,
        val overflow: Int = 2,
        val lineCount: Int = 0,
        val columnCount: Int = 0,
        val autoResizeItem: Boolean = true,
        val defaultItem: String = "",
        val selectionMode: String = "None",
        val foldHiddenItems: Boolean = false,
        val scrollItemToViewFully: Boolean = true,
        val childrenRenderOrder: String = "Ascent",
        val apexIndex: Int = 0,
        val selectionController: String = "",
        val pageController: String = "",
        val margin: String = "0,0,0,0",
        val treeView: Boolean = false,
        val clearDataOnExport: Boolean = false,
        val listItems: List<ListItemData> = emptyList(),
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties() {
        /** 确保行距非负 */
        val safeLineGap: Int get() = lineGap.coerceAtLeast(0)
        /** 确保列距非负 */
        val safeColumnGap: Int get() = columnGap.coerceAtLeast(0)
        /** 确保行数非负 */
        val safeLineCount: Int get() = lineCount.coerceAtLeast(0)
        /** 确保列数非负 */
        val safeColumnCount: Int get() = columnCount.coerceAtLeast(0)
        /** 确保拱形顶点索引非负 */
        val safeApexIndex: Int get() = apexIndex.coerceAtLeast(0)
    }

    /**
     * 进度条组件（PROGRESS_BAR，对齐 fgui.GProgressBar）的属性配置。
     *
     * @property max 最大进度数值。
     * @property value 当前进度数值。
     * @property titleType 进度文本展示模式（"Percent": 百分比, "ValueAndMax": 当前/最大值, "Value": 纯数值, "None": 不显示）。
     */
    @Serializable
    data class ProgressBarProperties(
        val max: Double = 100.0,
        val value: Double = 50.0,
        val titleType: String = "Percent",
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * 滑动条组件（SLIDER，对齐 fgui.GSlider）的属性配置。
     *
     * @property min 最小数值。
     * @property max 最大数值。
     * @property value 当前数值。
     * @property step 滑动步长。
     * @property wholeNumbers 是否仅取整数值。
     */
    @Serializable
    data class SliderProperties(
        val min: Double = 0.0,
        val max: Double = 100.0,
        val value: Double = 50.0,
        val step: Double = 1.0,
        val wholeNumbers: Boolean = true,
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * 下拉选择框组件（COMBO_BOX，对齐 fgui.GComboBox）的属性配置。
     *
     * @property items 选项字符串列表。
     * @property selectedIndex 默认选中项索引。
     * @property visibleItemCount 下拉展开时最大可见项数。
     */
    @Serializable
    data class ComboBoxProperties(
        val items: List<String> = emptyList(),
        val selectedIndex: Int = 0,
        val visibleItemCount: Int = 5,
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * 动态装载器/占位图元组件（LOADER，对齐 fgui.GLoader）的属性配置。
     *
     * @property url 默认装载的资源 URL 或相对路径。
     * @property fill 图像缩放填充模式（"none", "scale", "scalefree", "scalenoborder", "scalematchheight", "scalematchwidth"）。
     * @property clip 是否启用视口边缘裁剪。
     * @property align 水平对齐（"left", "center", "right"）。
     * @property verticalAlign 垂直对齐（"top", "middle", "bottom"）。
     */
    @Serializable
    data class LoaderProperties(
        val url: String = "",
        val fill: String = "none",
        val clip: Boolean = false,
        val align: String = "center",
        val verticalAlign: String = "middle",
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * 骨骼动画组件（SPINE，对齐 GLoader3D / tsCore.GSpineSkeleton）的属性配置。
     *
     * @property animationName 默认播放的动画名称（如 "idle", "win"）。
     * @property skinName 骨骼皮肤名称（默认 "default"）。
     * @property loop 是否循环播放。
     * @property timeScale 动画播放速度倍率。
     */
    @Serializable
    data class SpineProperties(
        val animationName: String = "idle",
        val skinName: String = "default",
        val loop: Boolean = true,
        val timeScale: Float = 1.0f,
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * 滚动条组件（SCROLL_BAR，对齐 fgui.GScrollBar）的属性配置。
     *
     * @property fixedGripSize 是否固定滚动滑块大小。
     * @property arrowButton 是否显示两端微调箭头按钮。
     */
    @Serializable
    data class ScrollBarProperties(
        val fixedGripSize: Boolean = false,
        val arrowButton: Boolean = false,
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * 矢量图形组件（GRAPH，对齐 fgui.GGraph）的属性配置。
     *
     * @property shape 图形形状（"rect", "ellipse", "polygon", "regularPolygon"）。
     * @property fillColor 矢量填充颜色（Hex，如 "#FFFFFF"）。
     * @property lineSize 描边线条宽度。
     * @property lineColor 描边颜色。
     * @property cornerRadius 圆角半径（像素）。
     * @property sides 正多边形边数。
     * @property startAngle 正多边形起始角度。
     */
    @Serializable
    data class GraphProperties(
        val shape: String = "rect",
        val fillColor: String = "",
        val lineSize: Int = 0,
        val lineColor: String = "",
        val cornerRadius: Int = 0,
        val sides: Int = 4,
        val startAngle: Float = 0f,
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * 分组容器组件（GROUP，对齐 fgui.GGroup）的属性配置。
     */
    @Serializable
    data class GroupProperties(
        val groupLayout: Int = 0,
        val columnGap: Int = 0,
        val lineGap: Int = 0,
        val autoSizeDisabled: Boolean = false,
        val excludeInvisibles: Boolean = false,
        val mainGridIndex: Int = -1,
        val mainGridMinSize: Int = 50,
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * 序列帧动画组件（MOVIE_CLIP，对齐 fgui.GMovieClip）的属性配置。
     */
    @Serializable
    data class MovieClipProperties(
        val url: String = "",
        val frame: Int = 0,
        val interval: Int = 100,
        val playing: Boolean = true,
        val repeatDelay: Int = 0,
        val swing: Boolean = false,
        val timeScale: Float = 1.0f,
        val color: String = "#FFFFFF",
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * 弹性流式布局容器组件（FLEXBOX，对齐 UIFactory flexbox）的属性配置。
     */
    @Serializable
    data class FlexboxProperties(
        val layoutType: String = "horizontal",
        val gap: Int = 0,
        val flexWrap: Boolean = false,
        val alignItems: String = "flex-start",
        val justifyContent: String = "flex-start",
        val backgroundColor: String = "",
        val clipOverflow: Boolean = false,
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * 图文标签容器组件（LABEL，对齐 fgui.GLabel）的属性配置。
     */
    @Serializable
    data class LabelProperties(
        val title: String = "",
        val titleColor: String = "#FFFFFF",
        val titleFontSize: Int = 16,
        val icon: String = "",
        val editable: Boolean = false,
        val color: String = "#FFFFFF",
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * 树形列表容器组件（TREE，对齐 fgui.GTree）的属性配置。
     */
    @Serializable
    data class TreeProperties(
        val indent: Int = 20,
        val clickToExpand: Int = 0,
        val listLayout: String = "SingleColumn",
        val lineGap: Int = 0,
        val columnGap: Int = 0,
        val defaultItem: String = "",
        val selectionMode: String = "Single",
        val selectionController: String = "",
        val autoResizeItem: Boolean = true,
        val align: String = "left",
        val verticalAlign: String = "top",
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()

    /**
     * Shader 特效容器组件（SHADER_GRAPH，对齐 UIFactory shadergraph）的属性配置。
     */
    @Serializable
    data class ShaderGraphProperties(
        val renderOrder: Int = 0,
        val shaders: List<String> = emptyList(),
        val vectors: Map<String, String> = emptyMap(),
        override val common: CommonElementProperties = CommonElementProperties()
    ) : BlockProperties()
}

/**
 * 图片编辑器物理烘焙缩放模式。
 * 专供图片编辑器物理烘焙及 `BakeNinePatchTool` 使用。
 */
@Serializable
enum class ImageResizeMode {
    /**
     * 强制拉伸：不保持宽高比，直接将图片拉伸以填满整个目标区域。
     */
    STRETCH,

    /**
     * 等比缩放补白：保持图片的原始宽高比进行缩放，使图片能完整显示在目标区域内。如果目标区域比例不同，剩余部分将留白。
     */
    FIT_WITH_PADDING,

    /**
     * 九宫格拉伸：利用九宫格原理，保护图片的边角区域不被拉伸，仅拉伸中间区域。适用于带圆角或边框的背景图。
     */
    NINE_PATCH,

    /**
     * 等比铺满裁剪：保持图片的原始宽高比进行缩放，使其填满整个目标区域。如果比例不一致，超出目标区域的部分将被裁剪。
     */
    CROP_TO_FILL
}

/**
 * 图片元件画布渲染与导出缩放模式。
 */
@Serializable
enum class ImageScaleMode {
    /** 无缩放切割（默认）：按组件目标宽高直接整图填充渲染，不输出 scale9Grid/scaleByTile */
    NONE,
    /** 九宫格：保护四角不拉伸并拉伸边心，导出 scale9Grid */
    NINE_PATCH,
    /** 平铺：按原图自然尺寸重复平铺填满目标区域，导出 scaleByTile: true */
    TILED
}

/**
 * 九宫格配置信息。
 * 定义了图片在进行九宫格拉伸时，四周需要保持不变形的边距大小。
 *
 * @property left 左侧不拉伸区域的宽度（像素）。
 * @property top 顶部不拉伸区域的高度（像素）。
 * @property right 右侧不拉伸区域的宽度（像素）。
 * @property bottom 底部不拉伸区域的高度（像素）。
 */
@Serializable
data class NinePatchConfig(
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0
)

/**
 * 根据基础 [UIBlockType] 创建对应的默认 [BlockProperties] 实例。
 */
fun createDefaultPropertiesForType(type: UIBlockType): BlockProperties {
    return when (type) {
        UIBlockType.BUTTON -> BlockProperties.ButtonProperties()
        UIBlockType.COMPONENT -> BlockProperties.ViewProperties()
        UIBlockType.TEXT -> BlockProperties.TextProperties()
        UIBlockType.IMAGE -> BlockProperties.ImageProperties()
        UIBlockType.LIST -> BlockProperties.ListProperties()
        UIBlockType.SPINE -> BlockProperties.SpineProperties()
        UIBlockType.COMBO_BOX -> BlockProperties.ComboBoxProperties()
        UIBlockType.PROGRESS_BAR -> BlockProperties.ProgressBarProperties()
        UIBlockType.POPUP_MENU -> BlockProperties.ComboBoxProperties()
        UIBlockType.LOADER -> BlockProperties.LoaderProperties()
        UIBlockType.SCROLL_BAR -> BlockProperties.ScrollBarProperties()
        UIBlockType.SLIDER -> BlockProperties.SliderProperties()
        UIBlockType.INPUT -> BlockProperties.InputProperties()
        UIBlockType.GRAPH -> BlockProperties.GraphProperties()
        UIBlockType.GROUP -> BlockProperties.GroupProperties()
        UIBlockType.MOVIE_CLIP -> BlockProperties.MovieClipProperties()
        UIBlockType.FLEXBOX -> BlockProperties.FlexboxProperties()
        UIBlockType.LABEL -> BlockProperties.LabelProperties()
        UIBlockType.TREE -> BlockProperties.TreeProperties()
        UIBlockType.SHADER_GRAPH -> BlockProperties.ShaderGraphProperties()
    }
}
