package com.uiforge.extension

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

data class SettingsCategoryExtension(
    override val id: String,
    val title: @Composable () -> String,
    val icon: ImageVector,
    val isVisible: () -> Boolean = { true },
    val content: @Composable (SettingsExtensionContext) -> Unit
) : OrderedExtensionItem
