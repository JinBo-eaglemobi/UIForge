package com.uiforge.service

import com.uiforge.model.app.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object PerformanceWindowController {
    private val _showPerformanceWindow = MutableStateFlow(false)
    val showPerformanceWindow: StateFlow<Boolean> = _showPerformanceWindow.asStateFlow()

    private val _showFpsHud = MutableStateFlow(false)
    val showFpsHud: StateFlow<Boolean> = _showFpsHud.asStateFlow()

    private val _isDesktopFpsWindowHosted = MutableStateFlow(false)
    val isDesktopFpsWindowHosted: StateFlow<Boolean> = _isDesktopFpsWindowHosted.asStateFlow()

    private val _isDesktopPerfWindowHosted = MutableStateFlow(false)
    val isDesktopPerfWindowHosted: StateFlow<Boolean> = _isDesktopPerfWindowHosted.asStateFlow()

    private val _useStandaloneWindow = MutableStateFlow(false)
    val useStandaloneWindow: StateFlow<Boolean> = _useStandaloneWindow.asStateFlow()

    private val _hudThemeMode = MutableStateFlow(ThemeMode.DARK)
    val hudThemeMode: StateFlow<ThemeMode> = _hudThemeMode.asStateFlow()

    fun openPerformanceWindow() {
        _showPerformanceWindow.value = true
    }

    fun closePerformanceWindow() {
        _showPerformanceWindow.value = false
    }

    fun togglePerformanceWindow(show: Boolean = !_showPerformanceWindow.value) {
        _showPerformanceWindow.value = show
    }

    fun setFpsHudVisible(visible: Boolean) {
        _showFpsHud.value = visible
    }

    fun setDesktopFpsWindowHosted(hosted: Boolean) {
        _isDesktopFpsWindowHosted.value = hosted
    }

    fun setDesktopPerfWindowHosted(hosted: Boolean) {
        _isDesktopPerfWindowHosted.value = hosted
    }

    fun setUseStandaloneWindow(standalone: Boolean) {
        _useStandaloneWindow.value = standalone
    }

    fun toggleWindowMode() {
        _useStandaloneWindow.value = !_useStandaloneWindow.value
    }

    fun setHudThemeMode(mode: ThemeMode) {
        _hudThemeMode.value = mode
    }
}
