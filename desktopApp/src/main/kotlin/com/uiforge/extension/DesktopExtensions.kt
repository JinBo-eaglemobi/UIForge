package com.uiforge.extension

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import com.uiforge.getPlatform
import com.uiforge.model.app.SettingCategory
import com.uiforge.ui.DesktopWindowControls
import com.uiforge.ui.DesktopWindowDragArea
import com.uiforge.ui.component.topbar.TopBarItem
import com.uiforge.ui.settings.DesktopSkikoRenderingSettings
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.settings_category_rendering

object DesktopExtensions {

    fun createRegistry(chromeState: DesktopWindowChromeState): AppExtensionRegistry {
        return AppExtensionRegistry.builder()
            .registerOrdered(
                slot = AppExtensionSlots.TOP_BAR_RIGHT_ITEMS,
                item = TopBarItem(
                    id = "desktop_window_controls",
                    flushEndPadding = true
                ) {
                    DesktopWindowControls(
                        isMaximized = chromeState.isMaximized,
                        onMinimize = chromeState.onMinimize,
                        onToggleMaximize = chromeState.onToggleMaximize,
                        onRequestClose = chromeState.onRequestClose
                    )
                },
                placement = ExtensionPlacement.After("settings")
            )
            .registerWrapper(
                slot = AppExtensionSlots.TOP_BAR_CONTAINER,
                wrapper = WrapperExtension { content ->
                    DesktopWindowDragArea(
                        window = chromeState.window,
                        isMaximized = chromeState.isMaximized,
                        onToggleMaximize = chromeState.onToggleMaximize
                    ) {
                        content()
                    }
                }
            )
            .registerOrdered(
                slot = AppExtensionSlots.SETTINGS_CATEGORIES,
                item = SettingsCategoryExtension(
                    id = "desktop_skiko_rendering",
                    title = { stringResource(Res.string.settings_category_rendering) },
                    icon = Icons.Default.Tune
                ) { _ ->
                    DesktopSkikoRenderingSettings()
                },
                placement = ExtensionPlacement.After(SettingCategory.GENERAL.name)
            )
            .registerAction(AppExtensionSlots.APP_RESTART_ACTION) { path ->
                getPlatform().applyUpdateAndRestart(path.ifBlank { "" })
            }
            .build()
    }
}
