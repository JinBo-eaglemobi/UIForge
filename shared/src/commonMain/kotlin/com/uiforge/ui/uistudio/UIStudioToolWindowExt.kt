package com.uiforge.ui.uistudio

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewQuilt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.ui.graphics.vector.ImageVector
import org.jetbrains.compose.resources.StringResource
import uiforge.composeapp.generated.resources.*

/**
 * 获取工具窗口对应的 Material 图标。
 */
val UIStudioToolWindow.icon: ImageVector
    get() = when (this) {
        UIStudioToolWindow.VIEWS -> Icons.Default.ViewQuilt
        UIStudioToolWindow.ASSETS -> Icons.Default.Collections
        UIStudioToolWindow.HIERARCHY -> Icons.Default.AccountTree
        UIStudioToolWindow.PREVIEW -> Icons.Default.Visibility
        UIStudioToolWindow.PROPERTY -> Icons.Default.Tune
        UIStudioToolWindow.TRANSITIONS -> Icons.Default.Animation
        UIStudioToolWindow.AI_CHAT -> Icons.Default.AutoAwesome
        UIStudioToolWindow.NOTIFICATIONS -> Icons.Default.Notifications
    }

/**
 * 获取工具窗口对应的多语言标题资源。
 */
val UIStudioToolWindow.titleRes: StringResource
    get() = when (this) {
        UIStudioToolWindow.VIEWS -> Res.string.ui_studio_tool_views
        UIStudioToolWindow.ASSETS -> Res.string.ui_studio_tool_assets
        UIStudioToolWindow.HIERARCHY -> Res.string.ui_studio_tool_hierarchy
        UIStudioToolWindow.PREVIEW -> Res.string.ui_studio_tool_preview
        UIStudioToolWindow.PROPERTY -> Res.string.ui_studio_tool_property
        UIStudioToolWindow.TRANSITIONS -> Res.string.uistudio_tool_transitions
        UIStudioToolWindow.AI_CHAT -> Res.string.ui_studio_tool_ai_chat
        UIStudioToolWindow.NOTIFICATIONS -> Res.string.ui_studio_tool_notifications
    }
