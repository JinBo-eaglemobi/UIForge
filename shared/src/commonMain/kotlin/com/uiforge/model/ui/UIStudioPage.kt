package com.uiforge.model.ui

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * UI Studio 专用页面模型 (UIStudioPage)
 *
 * 包含多个散落 UIStudioBlock 的单张视图环境（例如主游戏界面或 Bonus 奖励界面）。
 * 本模型专注于纯净视图排版与层级装配，不持有整景参考图字段。
 *
 * @property id 页面的全局唯一逻辑路径键（相对 `pages/` 目录，不含 `.json` 后缀；
 *              根目录页面如 `"MainPage"`，子目录页面如 `"gameCommon/奖金池/Button1"`，
 *              与物理文件 `pages/{id}.json` 1:1 绑定）
 * @property width 页面逻辑宽度
 * @property height 页面逻辑高度
 * @property canvasBackgroundColor 页面画布背景色（可空，null 时使用主题默认）
 * @property blocks 页面包含的所有子功能块列表
 * @property controllers 页面根级状态机控制器列表（Root-Only，对齐 UIFactory 契约，JsonObject 原样保真）
 * @property transitions 页面根级补间动效列表（Root-Only，对齐 UIFactory 契约，JsonObject 原样保真）
 * @property ignoredDiagnosticTypes 该页面已手动屏蔽的诊断警告类型名称集合（对应 UIStudioDataErrorType.name），默认为空
 */
@Serializable
data class UIStudioPage(
    val id: String,
    val width: Float = 1080f,
    val height: Float = 1920f,
    val canvasBackgroundColor: String? = null,
    val blocks: List<UIStudioBlock> = emptyList(),
    val controllers: List<JsonObject> = emptyList(),
    val transitions: List<JsonObject> = emptyList(),
    val folderId: String? = null,
    val extensionType: UIPageExtensionType = UIPageExtensionType.PANEL,
    val ignoredDiagnosticTypes: Set<String> = emptySet()
) {
    /**
     * 视图展示名称（去除父目录路径前缀，仅保留叶子名称）。
     */
    val displayName: String
        get() = id.substringAfterLast('/')
}
