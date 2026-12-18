package com.uiforge.extension

import com.uiforge.state.app.AppGlobalState
import com.uiforge.viewmodel.AppEnvViewModel
import com.uiforge.viewmodel.AppSettingsViewModel
import com.uiforge.viewmodel.AppUpdateViewModel
import com.uiforge.viewmodel.AppViewModel

data class SettingsExtensionContext(
    val globalState: AppGlobalState,
    val appViewModel: AppViewModel,
    val settingsViewModel: AppSettingsViewModel,
    val envViewModel: AppEnvViewModel,
    val updateViewModel: AppUpdateViewModel,
    val onDismiss: () -> Unit,
    val onLanguageChanged: () -> Unit
)
