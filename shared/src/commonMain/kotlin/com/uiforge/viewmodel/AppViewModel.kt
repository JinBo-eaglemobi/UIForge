package com.uiforge.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.uiforge.appDir
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.getPlatform
import com.uiforge.runDir
import com.uiforge.userHomePath
import com.uiforge.model.app.*
import com.uiforge.service.AIGenerationService
import com.uiforge.manager.CloudAssetManager
import com.uiforge.manager.ConfigManager
import com.uiforge.manager.AppConfigStore
import com.uiforge.manager.DeviceIdManager
import com.uiforge.utils.AppLogger
import com.uiforge.utils.GlobalAppEnv
import com.uiforge.utils.Toast
import com.uiforge.utils.getPlatformLogDirectory

import com.uiforge.ui.component.ToastType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import com.uiforge.state.app.AppState
import com.uiforge.state.ui.ProjectState

/**
 * 应用的主控制 ViewModel
 * 负责全局导航、配置同步以及跨模块的核心数据共享
 */
class AppViewModel(
    private val templateRepo: TemplateRepository = TemplateRepository(),
    val cloudAssetManager: CloudAssetManager,
    val aiService: AIGenerationService
) : ViewModel() {

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    companion object {
        const val KEY_ONBOARDING_COMPLETED = "ONBOARDING_COMPLETED"
    }

    private var hasEvaluatedInitialOnboarding = false
    private var cachedConfigManager: ConfigManager? = null
    /** 窗口级激活项目 ID（多窗口并发下各窗口独立，避免互相覆盖全局 activeProjectIdFlow） */
    private val scopedProjectIdFlow = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            combine(
                scopedProjectIdFlow,
                AppConfigStore.configVersionFlow
            ) { projId, _ -> projId }.collect { projId ->
                reloadEffectiveSettings(projId)
            }
        }
    }

    private val _shortcutEvent = MutableSharedFlow<ShortcutAction>(extraBufferCapacity = 1)
    val shortcutEvent: SharedFlow<ShortcutAction> = _shortcutEvent.asSharedFlow()

    private val _refreshHomeEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val refreshHomeEvent: SharedFlow<Unit> = _refreshHomeEvent.asSharedFlow()

    private val _importProjectEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val importProjectEvent: SharedFlow<Unit> = _importProjectEvent.asSharedFlow()

    private val _openSettingsEvent = MutableSharedFlow<SettingCategory>(extraBufferCapacity = 1)
    val openSettingsEvent: SharedFlow<SettingCategory> = _openSettingsEvent.asSharedFlow()

    private val _openExtensionSettingsEvent = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val openExtensionSettingsEvent: SharedFlow<String> = _openExtensionSettingsEvent.asSharedFlow()

    /**
     * 派发打开全局设置弹窗事件（可指定目标分类）
     */
    fun openSettings(category: SettingCategory = SettingCategory.GENERAL) {
        viewModelScope.launch {
            _openSettingsEvent.emit(category)
        }
    }

    /**
     * 派发打开全局设置弹窗指定分类事件（通过分类 ID，支持扩展分类）
     */
    fun openSettingsById(categoryId: String) {
        viewModelScope.launch {
            _openExtensionSettingsEvent.emit(categoryId)
        }
    }

    /**
     * 派发大厅项目与模板手动刷新事件
     */
    fun dispatchRefreshHomeEvent() {
        viewModelScope.launch {
            _refreshHomeEvent.emit(Unit)
        }
    }

    /**
     * 派发大厅项目导入工程包事件
     */
    fun dispatchImportProjectEvent() {
        viewModelScope.launch {
            _importProjectEvent.emit(Unit)
        }
    }

    /**
     * 派发通用快捷键事件
     */
    fun dispatchShortcutEvent(action: ShortcutAction) {
        AppLogger.d("AppViewModel", "⌨️ 触发全局快捷键: [${action.label}]")
        viewModelScope.launch {
            _shortcutEvent.emit(action)
        }
    }

    /**
     * 初始化加载全局配置
     */
    fun syncInitialSettings(configManager: ConfigManager) {
        val platform = getPlatform()
        AppLogger.d(
            "Startup",
            "[启动环境] 跨平台环境自检: platform=${platform.name}, runDir=$runDir, appDir=$appDir, userHomePath=$userHomePath, rootPath=${GlobalAppEnv.currentRootPath}, logDir=${getPlatformLogDirectory()}"
        )
        cachedConfigManager = configManager
        // ★ 启动即异步采集跨平台设备唯一标识（后台调度，不阻塞首帧渲染）
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val identity = DeviceIdManager.ensureInitialized()
                _state.update {
                    it.copy(
                        globalState = it.globalState.copy(deviceIdentity = identity)
                    )
                }
            } catch (e: Exception) {
                AppLogger.w("AppViewModel", "启动采集设备唯一标识失败", e)
            }
        }

        viewModelScope.launch {
            try {
                AppLogger.ensureActiveLogTabLoaded()
            } catch (e: Exception) {
                AppLogger.w("AppViewModel", "预热加载日志查看级别异常", e)
            }
            reloadEffectiveSettings()

            // ★ 应用启动自检：确保核心提示词规范、Agent 人设与技能出厂种子同步释放至本地外部缓存目录
            try {
                com.uiforge.service.ai.AiModelRegistry.initialize()
                com.uiforge.manager.PromptManager(templateRepo.fileStorage).ensurePromptsSyncedToCache()
                com.uiforge.manager.UiStudioSkillManager.getRegisteredSkills(bypassCache = true)
            } catch (e: Exception) {
                AppLogger.w("AppViewModel", "启动同步出厂种子资源失败", e)
            }
        }
    }

    /**
     * 重新加载当前项目或全局的有效配置，并同步至全局状态
     */
    suspend fun reloadEffectiveSettings(projectId: String? = scopedProjectIdFlow.value) {
        AppLogger.d("AppViewModel", "[加载配置] 重新加载有效配置: projectId=${projectId ?: "global"}")
        val configManager = cachedConfigManager ?: ConfigManager()
        val apiKey = configManager.loadKey("GEMINI_API_KEY") ?: ""
        val globalKey = configManager.loadGlobalGeminiKey() ?: ""
        val languageCode = configManager.loadKey("APP_LANGUAGE") ?: "zh"
        val storageDir = templateRepo.getDataDir()
        val retriesStr = configManager.loadKey("API_MAX_RETRIES") ?: "3"
        val layoutModeStr = configManager.loadKey("APP_LAYOUT_MODE") ?: "AUTO"
        val layoutMode = try {
            LayoutMode.valueOf(layoutModeStr)
        } catch (e: Exception) {
            LayoutMode.AUTO
        }

        val themeModeStr = configManager.loadKey("APP_THEME_MODE") ?: "SYSTEM"
        val themeMode = try {
            ThemeMode.valueOf(themeModeStr)
        } catch (_: Exception) {
            ThemeMode.SYSTEM
        }
        com.uiforge.service.PerformanceWindowController.setHudThemeMode(themeMode)

        val promptLangStr = AppConfigStore.loadEffectiveKey("PROMPT_LANGUAGE_PREF", projectId, configManager) ?: "AUTO"
        val promptLang = try {
            PromptLanguage.valueOf(promptLangStr)
        } catch (e: Exception) {
            PromptLanguage.AUTO
        }

        val imageGenCountStr = AppConfigStore.loadEffectiveKey("IMAGE_GEN_COUNT", projectId, configManager) ?: "4"

        val apiFlavorStr = AppConfigStore.loadEffectiveKey("API_FLAVOR", projectId, configManager) ?: "INTERACTIONS"
        val apiFlavor = try {
            ApiFlavor.valueOf(apiFlavorStr)
        } catch (_: Exception) {
            ApiFlavor.INTERACTIONS
        }

        val defaultImageGenModel = AppConfigStore.loadEffectiveKey("DEFAULT_IMAGE_GEN_MODEL", projectId, configManager)?.ifBlank { null }
        val autoSwitchImageModel = AppConfigStore.loadEffectiveKey("AUTO_SWITCH_IMAGE_GEN_MODEL", projectId, configManager)?.toBooleanStrictOrNull() ?: true
        val promptOptimizeModel = AppConfigStore.loadEffectiveKey("PROMPT_OPTIMIZE_MODEL", projectId, configManager)?.ifBlank { null }

        val maxHistorySteps = configManager.loadKey("CANVAS_MAX_HISTORY_STEPS")?.toIntOrNull()?.coerceIn(10, 2000) ?: 500
        val bringSelectedBlockToFrontInCanvas = configManager.loadKey(
            AppSettingsViewModel.KEY_BRING_SELECTED_BLOCK_TO_FRONT_IN_CANVAS
        )?.toBooleanStrictOrNull() ?: false
        val disabledDiagnosticTypes = com.uiforge.ui.uistudio.model.UIStudioDataErrorType.parseDisabledTypes(
            configManager.loadKey(AppSettingsViewModel.KEY_DISABLED_DIAGNOSTIC_TYPES)
        )
        val showFpsHud = configManager.loadKey(
            AppSettingsViewModel.KEY_SHOW_FPS_HUD
        )?.toBooleanStrictOrNull() ?: false
        val frameDropMonitorEnabled = configManager.loadKey(
            AppSettingsViewModel.KEY_FRAME_DROP_MONITOR_ENABLED
        )?.toBooleanStrictOrNull() ?: false
        val updateCheckIntervalMinutes = configManager.loadKey(
            AppSettingsViewModel.KEY_UPDATE_CHECK_INTERVAL_MINUTES
        )?.toIntOrNull()?.coerceIn(0, 1440) ?: 10

        val minFps = configManager.loadKey(com.uiforge.model.FrameDropThresholdConfig.KEY_FRAME_DROP_MIN_FPS)?.toIntOrNull() ?: 20
        val maxMs = configManager.loadKey(com.uiforge.model.FrameDropThresholdConfig.KEY_FRAME_DROP_MAX_MS)?.toDoubleOrNull() ?: 50.0
        val stackMs = configManager.loadKey(com.uiforge.model.FrameDropThresholdConfig.KEY_STACK_SAMPLE_THRESHOLD_MS)?.toDoubleOrNull() ?: 50.0
        val perfConfig = com.uiforge.model.FrameDropThresholdConfig.fromMinFps(minFps, stackMs).copy(maxFrameMsThreshold = maxMs)
        com.uiforge.service.PerformanceMonitor.updateThresholdConfig(perfConfig)
        com.uiforge.service.PerformanceMonitor.setMonitorEnabled(frameDropMonitorEnabled)
        com.uiforge.service.PerformanceWindowController.setFpsHudVisible(showFpsHud)

        val loadedShortcuts = mutableMapOf<ShortcutAction, String>()
        for (action in ShortcutAction.entries) {
            val chord = configManager.loadKey("SHORTCUT_${action.name}")
            if (!chord.isNullOrBlank()) {
                loadedShortcuts[action] = chord
            }
        }

        val onboardingFlag = configManager.loadKey(KEY_ONBOARDING_COMPLETED)
        val isCompleted: Boolean
        val shouldShowWizard: Boolean?
        if (onboardingFlag == "true") {
            isCompleted = true
            shouldShowWizard = if (!hasEvaluatedInitialOnboarding) false else null
        } else if (onboardingFlag == "false") {
            isCompleted = false
            shouldShowWizard = if (!hasEvaluatedInitialOnboarding) true else null
        } else {
            val isExistingUser = apiKey.isNotBlank() || templateRepo.getTemplates().isNotEmpty()
            if (isExistingUser) {
                configManager.saveKey(KEY_ONBOARDING_COMPLETED, "true")
                isCompleted = true
                shouldShowWizard = if (!hasEvaluatedInitialOnboarding) false else null
            } else {
                isCompleted = false
                shouldShowWizard = if (!hasEvaluatedInitialOnboarding) true else null
            }
        }
        hasEvaluatedInitialOnboarding = true

        _state.update {
            it.copy(
                globalState = it.globalState.copy(
                    apiKey = apiKey,
                    effectiveApiKey = apiKey.ifBlank { globalKey },
                    templateStorageDir = storageDir,
                    languageCode = languageCode,
                    themeMode = themeMode,
                    promptLangPref = promptLang,
                    maxRetries = retriesStr.toIntOrNull() ?: 3,
                    imageGenCount = imageGenCountStr.toIntOrNull() ?: 4,
                    layoutMode = layoutMode,
                    apiFlavor = apiFlavor,
                    defaultImageGenModel = defaultImageGenModel,
                    isAutoSwitchImageGenModelEnabled = autoSwitchImageModel,
                    promptOptimizeModel = promptOptimizeModel,
                    maxHistorySteps = maxHistorySteps,
                    bringSelectedBlockToFrontInCanvas = bringSelectedBlockToFrontInCanvas,
                    disabledDiagnosticTypes = disabledDiagnosticTypes,
                    showFpsHud = showFpsHud,
                    frameDropMonitorEnabled = frameDropMonitorEnabled,
                    hasCompletedOnboarding = isCompleted,
                    showOnboardingWizard = shouldShowWizard ?: it.globalState.showOnboardingWizard,
                    updateCheckIntervalMinutes = updateCheckIntervalMinutes,
                    shortcuts = it.globalState.shortcuts + loadedShortcuts
                )
            )
        }
    }

    // --- 导航与显示控制 ---

    fun updateDefaultImageGenModel(modelName: String?) {
        _state.update {
            it.copy(globalState = it.globalState.copy(defaultImageGenModel = modelName))
        }
    }

    fun updateAutoSwitchImageGenModel(enabled: Boolean) {
        _state.update {
            it.copy(globalState = it.globalState.copy(isAutoSwitchImageGenModelEnabled = enabled))
        }
    }

    fun updatePromptOptimizeModelState(modelName: String?) =
        _state.update {
            it.copy(globalState = it.globalState.copy(promptOptimizeModel = modelName?.ifBlank { null }))
        }

    fun navigateTo(screen: AppScreen) {
        AppLogger.d("AppViewModel", "[页面导航] 切换路由: screen=$screen")
        _state.update {
            it.copy(globalState = it.globalState.copy(currentScreen = screen))
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        AppLogger.d("AppViewModel", "[设置主题] 切换主题模式: mode=$mode")
        com.uiforge.service.PerformanceWindowController.setHudThemeMode(mode)
        _state.update {
            it.copy(globalState = it.globalState.copy(themeMode = mode))
        }
    }

    fun setLanguage(code: String) {
        AppLogger.d("AppViewModel", "[设置语言] 切换应用语言: code=$code")
        _state.update {
            it.copy(globalState = it.globalState.copy(languageCode = code))
        }
    }

    fun setLayoutMode(mode: LayoutMode) =
        _state.update {
            it.copy(globalState = it.globalState.copy(layoutMode = mode))
        }

    fun setMaxHistorySteps(steps: Int) =
        _state.update {
            it.copy(globalState = it.globalState.copy(maxHistorySteps = steps.coerceIn(10, 2000)))
        }

    fun setBringSelectedBlockToFrontInCanvas(enabled: Boolean) =
        _state.update {
            it.copy(globalState = it.globalState.copy(bringSelectedBlockToFrontInCanvas = enabled))
        }

    fun updateBringSelectedBlockToFrontInCanvas(enabled: Boolean) {
        setBringSelectedBlockToFrontInCanvas(enabled)
        cachedConfigManager?.let { configManager ->
            viewModelScope.launch {
                configManager.saveKey(
                    AppSettingsViewModel.KEY_BRING_SELECTED_BLOCK_TO_FRONT_IN_CANVAS,
                    enabled.toString()
                )
            }
        }
    }

    fun setDisabledDiagnosticTypes(types: Set<String>) =
        _state.update {
            it.copy(globalState = it.globalState.copy(disabledDiagnosticTypes = types))
        }

    fun updateDisabledDiagnosticTypes(types: Set<String>) {
        setDisabledDiagnosticTypes(types)
        cachedConfigManager?.let { configManager ->
            viewModelScope.launch {
                configManager.saveKey(
                    AppSettingsViewModel.KEY_DISABLED_DIAGNOSTIC_TYPES,
                    types.sorted().joinToString(",")
                )
            }
        }
    }

    fun setShowFpsHud(enabled: Boolean) {
        com.uiforge.service.PerformanceWindowController.setFpsHudVisible(enabled)
        _state.update {
            it.copy(globalState = it.globalState.copy(showFpsHud = enabled))
        }
    }

    fun setFrameDropMonitorEnabled(enabled: Boolean) {
        com.uiforge.service.PerformanceMonitor.setMonitorEnabled(enabled)
        _state.update {
            it.copy(globalState = it.globalState.copy(frameDropMonitorEnabled = enabled))
        }
    }

    fun updateShowFpsHud(enabled: Boolean) {
        setShowFpsHud(enabled)
        cachedConfigManager?.let { configManager ->
            viewModelScope.launch {
                configManager.saveKey(
                    AppSettingsViewModel.KEY_SHOW_FPS_HUD,
                    enabled.toString()
                )
            }
        }
    }

    fun setUpdateCheckIntervalMinutes(minutes: Int) {
        val safeMinutes = minutes.coerceIn(0, 1440)
        _state.update {
            it.copy(globalState = it.globalState.copy(updateCheckIntervalMinutes = safeMinutes))
        }
        cachedConfigManager?.let { configManager ->
            viewModelScope.launch {
                configManager.saveKey(
                    AppSettingsViewModel.KEY_UPDATE_CHECK_INTERVAL_MINUTES,
                    safeMinutes.toString()
                )
            }
        }
    }

    // --- 数据加载与共享 ---

    fun loadProject(projectName: String, projectState: ProjectState) {
        AppLogger.d("AppViewModel", "[加载项目] 载入工程: projectName=$projectName, projectId=${projectState.projectId}, pagesCount=${projectState.studioPages.size}")
        scopedProjectIdFlow.value = projectState.projectId
        _state.update {
            it.copy(
                project = projectState,
                projectName = projectName
            )
        }
    }

    /** 更新项目数据 (由局部编辑器/生图页回流，仅更新内存状态) */
    fun updateProject(updatedProject: ProjectState) {
        AppLogger.d("AppViewModel", "[更新项目] 同步项目状态: projectId=${updatedProject.projectId}, pagesCount=${updatedProject.studioPages.size}")
        _state.update { it.copy(project = updatedProject) }
    }

    // --- 设置同步接口 ---

    fun updateApiKey(newKey: String) =
        _state.update {
            it.copy(globalState = it.globalState.copy(apiKey = newKey, effectiveApiKey = newKey))
        }

    fun updateStorageDirState(newPath: String) {
        AppLogger.d("AppViewModel", "[存储目录] 更新模板存储路径: newPath=$newPath")
        _state.update {
            it.copy(globalState = it.globalState.copy(templateStorageDir = newPath))
        }
    }

    fun updateMaxRetriesState(count: Int) =
        _state.update {
            it.copy(globalState = it.globalState.copy(maxRetries = count))
        }

    fun updateImageGenCountState(count: Int) =
        _state.update {
            it.copy(globalState = it.globalState.copy(imageGenCount = count))
        }

    fun updateApiFlavorState(flavor: ApiFlavor) =
        _state.update {
            it.copy(globalState = it.globalState.copy(apiFlavor = flavor))
        }

    fun updateShortcutState(action: ShortcutAction, keyChord: String) {
        _state.update { s ->
            val newShortcuts = s.globalState.shortcuts.toMutableMap()
            newShortcuts[action] = keyChord
            s.copy(globalState = s.globalState.copy(shortcuts = newShortcuts))
        }
    }

    fun setPromptLanguagePref(pref: PromptLanguage) =
        _state.update {
            it.copy(globalState = it.globalState.copy(promptLangPref = pref))
        }

    fun openOnboardingWizard() {
        _state.update {
            it.copy(globalState = it.globalState.copy(showOnboardingWizard = true))
        }
    }

    fun dismissOnboardingWizard() {
        _state.update {
            it.copy(globalState = it.globalState.copy(showOnboardingWizard = false))
        }
    }

    fun completeOnboarding() {
        _state.update {
            it.copy(
                globalState = it.globalState.copy(
                    hasCompletedOnboarding = true,
                    showOnboardingWizard = false
                )
            )
        }
        viewModelScope.launch {
            cachedConfigManager?.saveKey(KEY_ONBOARDING_COMPLETED, "true")
        }
    }
}
