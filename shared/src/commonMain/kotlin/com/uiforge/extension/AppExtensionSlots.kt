package com.uiforge.extension

import com.uiforge.ui.component.topbar.TopBarItem

object AppExtensionSlots {
    val TOP_BAR_RIGHT_ITEMS = OrderedExtensionSlot<TopBarItem>("app.topbar.right_items")
    val TOP_BAR_CONTAINER = WrapperExtensionSlot("app.topbar.container")
    val SETTINGS_CATEGORIES = OrderedExtensionSlot<SettingsCategoryExtension>("app.settings.categories")
    val GENERAL_SETTINGS_SECTIONS = OrderedExtensionSlot<SettingsSectionExtension>("app.settings.general.sections")
    val APP_RESTART_ACTION = ActionExtensionSlot<String, Unit>("app.lifecycle.restart")
}
