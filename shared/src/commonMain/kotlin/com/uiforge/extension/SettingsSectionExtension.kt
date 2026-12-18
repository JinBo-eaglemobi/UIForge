package com.uiforge.extension

import androidx.compose.runtime.Composable

data class SettingsSectionExtension(
    override val id: String,
    val isVisible: () -> Boolean = { true },
    val content: @Composable (SettingsExtensionContext) -> Unit
) : OrderedExtensionItem
