package com.uiforge.state.sandbox

import com.uiforge.model.app.AppScreen
import com.uiforge.model.sandbox.SandboxDocumentTab

/**
 * 外部文件隔离沙盒的全局内存态容器。
 *
 * @property tabs 当前已打开的临时预览页签列表
 * @property activeTabId 当前激活的页签 ID
 * @property returnScreen 退出沙盒时安全返回的来源页面（默认返回首页）
 * @property isDragHovering 是否有外部文件悬停在全局窗口拖放区上方
 */
data class ExternalSandboxState(
    val tabs: List<SandboxDocumentTab> = emptyList(),
    val activeTabId: String? = null,
    val returnScreen: AppScreen = AppScreen.PROJECT_MANAGER,
    val isDragHovering: Boolean = false
) {
    val activeTab: SandboxDocumentTab?
        get() = tabs.find { it.tabId == activeTabId } ?: tabs.firstOrNull()
}
