package com.uiforge.extension

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.awt.Window

class DesktopWindowChromeState(
    val window: Window,
    initialMaximized: Boolean,
    val onMinimize: () -> Unit,
    val onToggleMaximize: () -> Unit,
    val onRequestClose: () -> Unit
) {
    var isMaximized by mutableStateOf(initialMaximized)
}
