package com.uiforge.ui.component.topbar

import androidx.compose.runtime.Composable
import com.uiforge.extension.OrderedExtensionItem

/**
 * TopBar 动态组件项数据实体。
 *
 * @param id 组件的唯一语义标识（如 "refresh", "cloud_assets", "mcp", "settings", "desktop_window_controls"）
 * @param flushEndPadding 右边缘是否紧贴无内边距（如桌面端无边框窗口右上角最小化/最大化/关闭按钮组）
 * @param content 该组件的 Compose 视图渲染 Lambda
 */
data class TopBarItem(
    override val id: String,
    val flushEndPadding: Boolean = false,
    val content: @Composable () -> Unit
) : OrderedExtensionItem
