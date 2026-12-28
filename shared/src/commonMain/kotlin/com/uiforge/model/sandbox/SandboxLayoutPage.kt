package com.uiforge.model.sandbox

import com.uiforge.model.controller.ControllerDef

/**
 * 沙盒中解析出的单个界面预览页。
 *
 * @property pageId 页面 ID（单页模式为文件名或 root，合包模式为 layouts 映射键）
 * @property pageName 页面展示名称
 * @property width 画板逻辑宽度（像素）
 * @property height 画板逻辑高度（像素）
 * @property backgroundColorHex 可选画板底色
 * @property controllers 页面级控制器定义列表
 * @property transitions 页面级动效定义列表
 * @property rootNodes 顶层图元树列表
 * @property totalNodeCount 节点总数统计
 * @property resolvedAssetCount 成功在同目录匹配到的资产引用数量
 * @property totalAssetRefCount 需要资产引用的总图元数量
 * @property missingAssetUrls 查找失败的资源引用清单（用于缺失诊断与提示）
 */
data class SandboxLayoutPage(
    val pageId: String,
    val pageName: String,
    val width: Float,
    val height: Float,
    val backgroundColorHex: String? = null,
    val controllers: List<ControllerDef> = emptyList(),
    val transitions: List<SandboxTransitionDef> = emptyList(),
    val rootNodes: List<SandboxLayoutNode> = emptyList(),
    val totalNodeCount: Int = 0,
    val resolvedAssetCount: Int = 0,
    val totalAssetRefCount: Int = 0,
    val missingAssetUrls: List<String> = emptyList()
)
