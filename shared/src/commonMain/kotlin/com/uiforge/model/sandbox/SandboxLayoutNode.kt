package com.uiforge.model.sandbox

import com.uiforge.model.controller.ControllerBinding
import com.uiforge.model.ui.SerialRect
import com.uiforge.model.ui.TextStyled

/**
 * 沙盒独立隔离的只读 UI 图元渲染节点模型。
 * 完全不依赖或引用工程级可写数据结构（如 `UIBlock` / `ProjectState`），确保外部数据零污染。
 *
 * @property id 沙盒内唯一图元节点标识
 * @property parentId 直接父节点 ID（顶层节点为 null）
 * @property name 节点显示名称
 * @property nodeType 原始节点类型名（如 `panel`、`icon`、`button`、`text`、`list`、`progressBar`、`slider`、`comboBox`、`spine` 等）
 * @property bounds 相对于直接父容器的局部矩形坐标
 * @property absBounds 相对于当前沙盒根画板的绝对矩形坐标
 * @property alpha 节点透明度 [0f..1f]
 * @property isVisible 是否可见
 * @property isPureContainer 是否为透明纯定位容器（纯容器不渲染底图与破图红框）
 * @property expectsAsset 该图元是否期望引用外部图片资产（如 icon、image、button 内图、带 url 的节点等）
 * @property assetUrl 节点声明的外部资源 URL / 文件名
 * @property assetResolution 同目录安全解析后的资产定位结果
 * @property sizeGrid 可选九宫格切片参数（如 `10,10,10,10`）
 * @property backgroundColorHex 可选容器填充背景色（十六进制，如 `#1E293B`）
 * @property textProperties 若为文本/按钮文字/输入框节点，承载程序标准 [TextStyled] 样式属性
 * @property badgeLabel 控件语义补充徽标（如进度条百分比、下拉框当前项、Spine 动画名等）
 * @property externalSrc 外部组件引用路径（如 `res/layout/SubPage.json`），支持双击在新页签打开
 * @property targetPageId 关联跳转或嵌入目标页 ID
 * @property relatedController 按钮等控件触发切换的控制器名称
 * @property controllerPageId 按钮触发的目标控制器页索引或名称
 * @property relations 结构化关联关系列表（父级、子引用、动效关联、锚点约束）
 * @property controllerBindings 绑定控制器及操控属性变化矩阵列表
 * @property children 递归子节点列表
 * @property rawProps 用于右侧只读属性检查器展示的键值摘要映射
 */
data class SandboxLayoutNode(
    val id: String,
    val parentId: String? = null,
    val name: String,
    val nodeType: String,
    val bounds: SerialRect,
    val absBounds: SerialRect,
    val alpha: Float = 1f,
    val isVisible: Boolean = true,
    val isPureContainer: Boolean = false,
    val expectsAsset: Boolean = false,
    val assetUrl: String? = null,
    val assetResolution: SandboxAssetResolution? = null,
    val sizeGrid: String? = null,
    val backgroundColorHex: String? = null,
    val textProperties: TextStyled? = null,
    val badgeLabel: String? = null,
    val externalSrc: String? = null,
    val targetPageId: String? = null,
    val relatedController: String? = null,
    val controllerPageId: String? = null,
    val relations: List<SandboxRelationItem> = emptyList(),
    val controllerBindings: List<ControllerBinding> = emptyList(),
    val children: List<SandboxLayoutNode> = emptyList(),
    val rawProps: Map<String, String> = emptyMap()
) {
    /** 当前图元是否命中「资源丢失」渲染规则（需要外部图片资源但同目录检索未找到） */
    val isAssetMissing: Boolean
        get() = !isPureContainer && expectsAsset && (assetResolution == null || !assetResolution.isFound)

    /** 是否包含外部 `src` / 目标页引用（支持双击打开新临时页签） */
    val hasOpenableExternalRef: Boolean
        get() = !externalSrc.isNullOrBlank() || !targetPageId.isNullOrBlank()
}
