package com.uiforge.model.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import uiforge.composeapp.generated.resources.*

/**
 * 应用程序设置分类枚举。
 */
enum class SettingCategory(val labelRes: org.jetbrains.compose.resources.StringResource, val icon: ImageVector) {
    GENERAL(Res.string.settings_category_general, Icons.Default.Settings),
    AI(Res.string.settings_category_ai, Icons.Default.AutoAwesome),
    PROMPTS(Res.string.settings_category_prompts, Icons.Default.Description),
    ENVIRONMENT(Res.string.settings_category_environment, Icons.Default.Dns),
    SERVER(Res.string.settings_category_server, Icons.Default.Hub),
    BROWSER(Res.string.settings_category_browser, Icons.Default.Language),
    SHORTCUTS(Res.string.settings_category_shortcuts, Icons.Default.Keyboard),
    DIAGNOSTICS(Res.string.settings_category_diagnostics, Icons.AutoMirrored.Filled.FactCheck),
    ABOUT(Res.string.settings_category_about, Icons.Default.Info)
}
