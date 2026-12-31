package com.uiforge.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.model.FrameDropThresholdConfig
import com.uiforge.model.app.PromptLanguage
import com.uiforge.model.app.ShortcutAction
import com.uiforge.manager.ConfigManager
import com.uiforge.manager.AppConfigStore
import com.uiforge.model.app.PreviewServerConfig
import com.uiforge.model.app.ThemeMode
import com.uiforge.model.export.EmbeddedPreviewAudioState
import com.uiforge.service.PerformanceMonitor
import com.uiforge.utils.AppLogger

/**
 * 专门负责应用配置持久化管理的 ViewModel
 */
class AppSettingsViewModel(
    private val configManager: ConfigManager = ConfigManager(),
    private val templateRepo: TemplateRepository = TemplateRepository()
) : ViewModel() {

    companion object {
        const val KEY_BRING_SELECTED_BLOCK_TO_FRONT_IN_CANVAS = "BRING_SELECTED_BLOCK_TO_FRONT_IN_CANVAS"
        const val KEY_SHOW_FPS_HUD = "SHOW_FPS_HUD"
        const val KEY_FRAME_DROP_MONITOR_ENABLED = "FRAME_DROP_MONITOR_ENABLED"
        const val KEY_UPDATE_CHECK_INTERVAL_MINUTES = "update_check_interval_minutes"
        const val KEY_PREVIEW_SERVER_ALLOW_LAN = "preview_server_allow_lan"
        const val KEY_PREVIEW_SERVER_HTTP_PORT = "preview_server_http_port"
        const val KEY_PREVIEW_SERVER_HTTPS_PORT = "preview_server_https_port"
        const val KEY_PREVIEW_SERVER_AUTO_START = "preview_server_auto_start"
        const val KEY_PREVIEW_BROWSER_MODE = "preview_browser_mode"
        const val KEY_EMBEDDED_PREVIEW_PRESENTATION = "embedded_preview_presentation"
        const val KEY_EMBEDDED_PREVIEW_VOLUME = "embedded_preview_volume"
        const val KEY_EMBEDDED_PREVIEW_MUTED = "embedded_preview_muted"
        const val KEY_BROWSER_DESTROY_ON_TAB_SWITCH = "BROWSER_DESTROY_ON_TAB_SWITCH"
        const val KEY_BROWSER_CDP_ENABLED = "BROWSER_CDP_ENABLED"
        const val KEY_BROWSER_CDP_PORT = "BROWSER_CDP_PORT"
        const val KEY_DISABLED_DIAGNOSTIC_TYPES = "DISABLED_DIAGNOSTIC_TYPES"
    }

    /**
     * 保存 API 密钥
     */
    fun saveApiKey(newKey: String) {
        AppLogger.d("AppSettingsViewModel", "[保存密钥] API 密钥: ${if (newKey.isBlank()) "已清除" else "已保存"}, len=${newKey.length}")
        viewModelScope.launch {
            configManager.saveKey("GEMINI_API_KEY", newKey)
        }
    }

    /**
     * 设置界面语言持久化
     */
    fun saveLanguage(code: String) {
        AppLogger.d("AppSettingsViewModel", "[保存语言] 设置界面语言: code=$code")
        viewModelScope.launch {
            configManager.saveKey("APP_LANGUAGE", code)
        }
    }

    /**
     * 更新存储目录
     */
    suspend fun updateStorageDir(newPath: String): Boolean {
        AppLogger.d("AppSettingsViewModel", "[更新存储] 更新存储目录: newPath=$newPath")
        return templateRepo.updateStorageDir(newPath)
    }

    /**
     * 设置 API 最大重试次数
     */
    fun saveMaxRetries(count: Int) {
        AppLogger.d("AppSettingsViewModel", "[保存重试] 设置 API 最大重试次数: count=$count")
        viewModelScope.launch {
            configManager.saveKey("API_MAX_RETRIES", count.toString())
        }
    }

    /**
     * 保存全局主题模式偏好（跟随系统/暗黑/亮色）
     */
    fun saveThemeMode(mode: ThemeMode) {
        AppLogger.d("AppSettingsViewModel", "[保存主题] 设置主题模式: mode=$mode")
        viewModelScope.launch {
            configManager.saveKey("APP_THEME_MODE", mode.name)
            AppConfigStore.notifyConfigChanged()
        }
    }

    /**
     * 保存排版布局模式偏好持久化（自动/触控/紧凑）
     */
    fun saveLayoutMode(mode: com.uiforge.model.app.LayoutMode) {
        AppLogger.d("AppSettingsViewModel", "[保存布局] 设置排版布局模式: mode=$mode")
        viewModelScope.launch {
            configManager.saveKey("APP_LAYOUT_MODE", mode.name)
        }
    }

    /**
     * 保存快捷键映射
     */
    fun saveShortcut(action: ShortcutAction, keyChord: String) {
        AppLogger.d("AppSettingsViewModel", "[保存快捷键] 设置快捷键映射: action=$action, keyChord=$keyChord")
        viewModelScope.launch {
            configManager.saveKey("SHORTCUT_${action.name}", keyChord)
        }
    }

    /**
     * 保存提示词语言偏好
     */
    fun savePromptLanguagePref(pref: PromptLanguage) {
        AppLogger.d("AppSettingsViewModel", "[保存提示词语言] 设置提示词语言偏好: pref=$pref")
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("PROMPT_LANGUAGE_PREF", pref.name, configManager = configManager)
        }
    }

    /**
     * 保存默认生图数量
     */
    fun saveImageGenCount(count: Int) {
        AppLogger.d("AppSettingsViewModel", "[保存生图数量] 设置默认生图数量: count=$count")
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("IMAGE_GEN_COUNT", count.toString(), configManager = configManager)
        }
    }

    /**
     * 保存默认生图模型预设持久化（null 或特定模型名）
     */
    fun saveDefaultImageGenModel(modelName: String?) {
        AppLogger.d("AppSettingsViewModel", "[保存生图模型] 设置默认生图模型: modelName=${modelName.orEmpty()}")
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("DEFAULT_IMAGE_GEN_MODEL", modelName ?: "", configManager = configManager)
        }
    }

    /**
     * 保存是否开启生图意图自动切换模型持久化
     */
    fun saveAutoSwitchImageGenModel(enabled: Boolean) {
        AppLogger.d("AppSettingsViewModel", "[保存模型切换] 设置自动切换生图模型: enabled=$enabled")
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("AUTO_SWITCH_IMAGE_GEN_MODEL", enabled.toString(), configManager = configManager)
        }
    }

    /**
     * 保存输入文案优化模型偏好（null 或空串表示使用当前选中的对话模型）
     */
    fun savePromptOptimizeModel(modelName: String?) {
        AppLogger.d("AppSettingsViewModel", "[保存优化模型] 设置提示词优化模型: modelName=${modelName.orEmpty()}")
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("PROMPT_OPTIMIZE_MODEL", modelName.orEmpty(), configManager = configManager)
        }
    }

    /**
     * 保存 AI 底层通信协议架构 (generateContent / Interactions API)
     */
    fun saveApiFlavor(flavor: com.uiforge.model.app.ApiFlavor) {
        AppLogger.d("AppSettingsViewModel", "[保存通信协议] 设置 AI 通信协议: flavor=$flavor")
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("API_FLAVOR", flavor.name, configManager = configManager)
        }
    }

    /**
     * 保存 AI Agent 工具调用最大轮询次数（5..500 轮，出厂默认 50）
     */
    fun saveAiAgentMaxToolRounds(rounds: Int) {
        val safeRounds = rounds.coerceIn(5, 500)
        AppLogger.d("AppSettingsViewModel", "[保存轮询次数] 设置 AI Agent 工具调用轮询次数: rounds=$safeRounds")
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("AI_AGENT_MAX_TOOL_ROUNDS", safeRounds.toString(), configManager = configManager)
        }
    }

    /**
     * 获取 AI Agent 工具调用最大轮询次数（默认 50）
     */
    suspend fun getAiAgentMaxToolRounds(): Int {
        return AppConfigStore.loadEffectiveKey("AI_AGENT_MAX_TOOL_ROUNDS", configManager = configManager)?.toIntOrNull()?.coerceIn(5, 500) ?: 200
    }

    /**
     * 保存是否允许 AI 免确认自动执行本地脚本（默认 false）
     */
    fun saveAllowAiScriptAutoExecution(allowed: Boolean) {
        AppLogger.d("AppSettingsViewModel", "[保存脚本权限] 设置 AI 免确认执行本地脚本: allowed=$allowed")
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("ALLOW_AI_SCRIPT_AUTO_EXECUTION", allowed.toString(), configManager = configManager)
        }
    }

    /**
     * 获取是否允许 AI 免确认自动执行本地脚本（默认 false）
     */
    suspend fun getAllowAiScriptAutoExecution(): Boolean {
        return AppConfigStore.loadEffectiveKey("ALLOW_AI_SCRIPT_AUTO_EXECUTION", configManager = configManager)?.toBooleanStrictOrNull() ?: false
    }

    /**
     * 保存是否允许 AI 免确认调用生图（默认 false）
     */
    fun saveAllowAiImageGenAutoExecution(allowed: Boolean) {
        AppLogger.d("AppSettingsViewModel", "[保存生图权限] 设置 AI 免确认调用生图: allowed=$allowed")
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("ALLOW_AI_IMAGE_GEN_AUTO_EXECUTION", allowed.toString(), configManager = configManager)
        }
    }

    /**
     * 获取是否允许 AI 免确认调用生图（默认 false）
     */
    suspend fun getAllowAiImageGenAutoExecution(): Boolean {
        return AppConfigStore.loadEffectiveKey("ALLOW_AI_IMAGE_GEN_AUTO_EXECUTION", configManager = configManager)?.toBooleanStrictOrNull() ?: false
    }

    /**
     * 保存 AI 会话请求失败最大自动重试次数（默认 10，不限制上限，必须是非负数）
     */
    fun saveAiMaxRetryCount(count: Int) {
        val safeCount = count.coerceAtLeast(0)
        AppLogger.d("AppSettingsViewModel", "[保存重试次数] 设置 AI 请求最大重试次数: count=$safeCount")
        viewModelScope.launch {
            configManager.saveKey("AI_MAX_RETRY_COUNT", safeCount.toString())
        }
    }

    /**
     * 获取 AI 会话请求失败最大自动重试次数（默认 10）
     */
    suspend fun getAiMaxRetryCount(): Int {
        return configManager.loadKey("AI_MAX_RETRY_COUNT")?.toIntOrNull()?.coerceAtLeast(0) ?: 10
    }

    /**
     * 保存 UI Studio 画布最大历史撤销步数（10..2000，默认 500）
     */
    fun saveMaxHistorySteps(steps: Int) {
        val safeSteps = steps.coerceIn(10, 2000)
        AppLogger.d("AppSettingsViewModel", "[保存历史步数] 设置画布历史撤销步数: steps=$safeSteps")
        viewModelScope.launch {
            configManager.saveKey("CANVAS_MAX_HISTORY_STEPS", safeSteps.toString())
        }
    }

    /**
     * 获取 UI Studio 画布最大历史撤销步数（默认 500）
     */
    suspend fun getMaxHistorySteps(): Int {
        return configManager.loadKey("CANVAS_MAX_HISTORY_STEPS")?.toIntOrNull()?.coerceIn(10, 2000) ?: 500
    }

    /**
     * 保存自动检查更新间隔（0..1440 分钟，默认 10）
     */
    fun saveUpdateCheckIntervalMinutes(minutes: Int) {
        val safeMinutes = minutes.coerceIn(0, 1440)
        AppLogger.d("AppSettingsViewModel", "[保存更新间隔] 设置自动检查更新间隔: minutes=$safeMinutes")
        viewModelScope.launch {
            configManager.saveKey(KEY_UPDATE_CHECK_INTERVAL_MINUTES, safeMinutes.toString())
        }
    }

    /**
     * 获取自动检查更新间隔（0..1440 分钟，默认 10）
     */
    suspend fun getUpdateCheckIntervalMinutes(): Int {
        return configManager.loadKey(KEY_UPDATE_CHECK_INTERVAL_MINUTES)?.toIntOrNull()?.coerceIn(0, 1440) ?: 10
    }

    /**
     * 保存画布选中图元时是否临时置顶显示（默认 false）
     */
    fun saveBringSelectedBlockToFrontInCanvas(enabled: Boolean) {
        AppLogger.d("AppSettingsViewModel", "[保存置顶设置] 设置画布图元临时置顶: enabled=$enabled")
        viewModelScope.launch {
            configManager.saveKey(KEY_BRING_SELECTED_BLOCK_TO_FRONT_IN_CANVAS, enabled.toString())
        }
    }

    /**
     * 获取画布选中图元时是否临时置顶显示（默认 false）
     */
    suspend fun getBringSelectedBlockToFrontInCanvas(): Boolean {
        return configManager.loadKey(KEY_BRING_SELECTED_BLOCK_TO_FRONT_IN_CANVAS)?.toBooleanStrictOrNull() ?: false
    }

    /**
     * 保存全局禁用的数据完整性诊断检查类型集合（逗号分隔；空串表示全部开启）
     */
    fun saveDisabledDiagnosticTypes(types: Set<String>) {
        val serialized = types.sorted().joinToString(",")
        AppLogger.d("AppSettingsViewModel", "[保存诊断开关] 禁用检查项: [$serialized]")
        viewModelScope.launch {
            configManager.saveKey(KEY_DISABLED_DIAGNOSTIC_TYPES, serialized)
        }
    }

    /**
     * 读取全局禁用的数据完整性诊断检查类型集合（默认仅关闭 UNUSED_ASSET_WARNING）
     */
    suspend fun getDisabledDiagnosticTypes(): Set<String> {
        return com.uiforge.ui.uistudio.model.UIStudioDataErrorType.parseDisabledTypes(
            configManager.loadKey(KEY_DISABLED_DIAGNOSTIC_TYPES)
        )
    }

    /**
     * 保存是否开启实时帧率监控 (FPS HUD)
     */
    fun saveShowFpsHud(enabled: Boolean) {
        AppLogger.d("AppSettingsViewModel", "[保存帧率显示] 设置实时帧率监控: enabled=$enabled")
        viewModelScope.launch {
            configManager.saveKey(KEY_SHOW_FPS_HUD, enabled.toString())
        }
    }

    /**
     * 获取是否开启实时帧率监控 (FPS HUD)（默认 false）
     */
    suspend fun getShowFpsHud(): Boolean {
        return configManager.loadKey(KEY_SHOW_FPS_HUD)?.toBooleanStrictOrNull() ?: false
    }

    /**
     * 保存是否开启掉帧监控与堆栈采样
     */
    fun saveFrameDropMonitorEnabled(enabled: Boolean) {
        AppLogger.d("AppSettingsViewModel", "[保存掉帧监控] 设置掉帧监控: enabled=$enabled")
        PerformanceMonitor.setMonitorEnabled(enabled)
        viewModelScope.launch {
            configManager.saveKey(KEY_FRAME_DROP_MONITOR_ENABLED, enabled.toString())
        }
    }

    /**
     * 获取是否开启掉帧监控与堆栈采样（默认 false）
     */
    suspend fun getFrameDropMonitorEnabled(): Boolean {
        return configManager.loadKey(KEY_FRAME_DROP_MONITOR_ENABLED)?.toBooleanStrictOrNull() ?: false
    }

    /**
     * 保存掉帧告警与堆栈采样阈值配置
     */
    fun savePerfThresholds(config: FrameDropThresholdConfig) {
        AppLogger.d(
            "AppSettingsViewModel",
            "[保存性能阈值] 设置掉帧与堆栈采样阈值: minFps=${config.minFpsThreshold}, maxFrameMs=${config.maxFrameMsThreshold}, stackSampleMs=${config.stackSampleThresholdMs}"
        )
        viewModelScope.launch {
            configManager.saveKey(FrameDropThresholdConfig.KEY_FRAME_DROP_MIN_FPS, config.minFpsThreshold.toString())
            configManager.saveKey(FrameDropThresholdConfig.KEY_FRAME_DROP_MAX_MS, config.maxFrameMsThreshold.toString())
            configManager.saveKey(FrameDropThresholdConfig.KEY_STACK_SAMPLE_THRESHOLD_MS, config.stackSampleThresholdMs.toString())
        }
    }

    /**
     * 加载掉帧告警与堆栈采样阈值配置（不存在时返回默认配置）
     */
    suspend fun loadPerfThresholds(): FrameDropThresholdConfig {
        val minFps = configManager.loadKey(FrameDropThresholdConfig.KEY_FRAME_DROP_MIN_FPS)?.toIntOrNull() ?: 20
        val maxMs = configManager.loadKey(FrameDropThresholdConfig.KEY_FRAME_DROP_MAX_MS)?.toDoubleOrNull() ?: 50.0
        val stackMs = configManager.loadKey(FrameDropThresholdConfig.KEY_STACK_SAMPLE_THRESHOLD_MS)?.toDoubleOrNull() ?: 50.0
        AppLogger.d(
            "AppSettingsViewModel",
            "[加载性能阈值] 加载掉帧告警配置: minFps=$minFps, maxMs=$maxMs, stackMs=$stackMs"
        )
        return FrameDropThresholdConfig.fromMinFps(minFps, stackMs).copy(
            maxFrameMsThreshold = maxMs
        )
    }

    /**
     * 加载 Web 预览服务网络与端口配置
     * @return [PreviewServerConfig] 包含 allowLan, httpPort, httpsPort, autoStart
     */
    suspend fun loadPreviewServerConfig(): PreviewServerConfig {
        val allowLan = configManager.loadKey(KEY_PREVIEW_SERVER_ALLOW_LAN)?.toBooleanStrictOrNull() ?: true
        val httpPort = configManager.loadKey(KEY_PREVIEW_SERVER_HTTP_PORT)?.toIntOrNull()?.coerceIn(0, 65535) ?: 0
        val httpsPort = configManager.loadKey(KEY_PREVIEW_SERVER_HTTPS_PORT)?.toIntOrNull()?.coerceIn(0, 65535) ?: 0
        val autoStart = configManager.loadKey(KEY_PREVIEW_SERVER_AUTO_START)?.toBooleanStrictOrNull() ?: false
        AppLogger.d("AppSettingsViewModel", "[加载预览服务配置] allowLan=$allowLan, httpPort=$httpPort, httpsPort=$httpsPort, autoStart=$autoStart")
        return PreviewServerConfig(
            allowLan = allowLan,
            httpPort = httpPort,
            httpsPort = httpsPort,
            autoStart = autoStart
        )
    }

    /**
     * 更新 Web 预览服务网络与端口配置并持久化
     */
    fun updatePreviewServerConfig(
        allowLan: Boolean,
        httpPort: Int,
        httpsPort: Int,
        autoStart: Boolean = false
    ) {
        val safeHttpPort = httpPort.coerceIn(0, 65535)
        val safeHttpsPort = httpsPort.coerceIn(0, 65535)
        AppLogger.d(
            "AppSettingsViewModel",
            "[保存预览服务配置] allowLan=$allowLan, httpPort=$safeHttpPort, httpsPort=$safeHttpsPort, autoStart=$autoStart"
        )
        viewModelScope.launch {
            configManager.saveKey(KEY_PREVIEW_SERVER_ALLOW_LAN, allowLan.toString())
            configManager.saveKey(KEY_PREVIEW_SERVER_HTTP_PORT, safeHttpPort.toString())
            configManager.saveKey(KEY_PREVIEW_SERVER_HTTPS_PORT, safeHttpsPort.toString())
            configManager.saveKey(KEY_PREVIEW_SERVER_AUTO_START, autoStart.toString())
            AppConfigStore.notifyConfigChanged()
        }
    }

    /**
     * 加载全局运行预览浏览器模式（默认内置浏览器 EMBEDDED）。
     */
    suspend fun loadPreviewBrowserMode(): com.uiforge.model.export.PreviewBrowserMode {
        val raw = configManager.loadKey(KEY_PREVIEW_BROWSER_MODE)
        return com.uiforge.model.export.PreviewBrowserMode.entries.firstOrNull { it.name == raw }
            ?: com.uiforge.model.export.PreviewBrowserMode.EMBEDDED
    }

    /**
     * 保存全局运行预览浏览器模式并持久化。
     */
    fun savePreviewBrowserMode(mode: com.uiforge.model.export.PreviewBrowserMode) {
        AppLogger.d("AppSettingsViewModel", "[保存预览浏览器模式] mode=$mode")
        viewModelScope.launch {
            configManager.saveKey(KEY_PREVIEW_BROWSER_MODE, mode.name)
            AppConfigStore.notifyConfigChanged()
        }
    }

    /**
     * 加载全局内置浏览器预览打开形态（固定独立窗口 WINDOW，不兼容旧配置）。
     */
    suspend fun loadEmbeddedPreviewPresentation(): com.uiforge.model.export.EmbeddedPreviewPresentation {
        return com.uiforge.model.export.EmbeddedPreviewPresentation.WINDOW
    }

    /**
     * 保存全局内置浏览器预览打开形态并持久化（固定独立窗口 WINDOW）。
     */
    fun saveEmbeddedPreviewPresentation(presentation: com.uiforge.model.export.EmbeddedPreviewPresentation = com.uiforge.model.export.EmbeddedPreviewPresentation.WINDOW) {
        AppLogger.d("AppSettingsViewModel", "[保存内置预览形态] presentation=${com.uiforge.model.export.EmbeddedPreviewPresentation.WINDOW}")
        viewModelScope.launch {
            configManager.saveKey(KEY_EMBEDDED_PREVIEW_PRESENTATION, com.uiforge.model.export.EmbeddedPreviewPresentation.WINDOW.name)
            AppConfigStore.notifyConfigChanged()
        }
    }

    /**
     * 加载内置预览音频状态（音量与静音状态）。
     */
    suspend fun loadEmbeddedPreviewAudioState(): EmbeddedPreviewAudioState {
        val rawVolume = configManager.loadKey(KEY_EMBEDDED_PREVIEW_VOLUME)
        val rawMuted = configManager.loadKey(KEY_EMBEDDED_PREVIEW_MUTED)
        return EmbeddedPreviewAudioState.fromPersisted(rawVolume, rawMuted)
    }

    /**
     * 保存内置预览音频状态并持久化。
     */
    fun saveEmbeddedPreviewAudioState(state: EmbeddedPreviewAudioState) {
        AppLogger.d("AppSettingsViewModel", "[保存内置预览音频] volume=${state.volumePercent}%, muted=${state.isMuted}")
        viewModelScope.launch {
            configManager.saveKey(KEY_EMBEDDED_PREVIEW_VOLUME, state.volumePercent.toString())
            configManager.saveKey(KEY_EMBEDDED_PREVIEW_MUTED, state.isMuted.toString())
            AppConfigStore.notifyConfigChanged()
        }
    }

    /**
     * 加载切换标签页时是否销毁内置浏览器（默认 false，保留网页状态与内存）。
     */
    suspend fun loadBrowserDestroyOnTabSwitch(): Boolean {
        return configManager.loadKey(KEY_BROWSER_DESTROY_ON_TAB_SWITCH)?.toBooleanStrictOrNull() ?: false
    }

    /**
     * 保存切换标签页时销毁内置浏览器配置并持久化。
     */
    fun saveBrowserDestroyOnTabSwitch(destroy: Boolean) {
        AppLogger.d("AppSettingsViewModel", "[保存切换标签页销毁浏览器] destroy=$destroy")
        viewModelScope.launch {
            configManager.saveKey(KEY_BROWSER_DESTROY_ON_TAB_SWITCH, destroy.toString())
            AppConfigStore.notifyConfigChanged()
        }
    }

    /**
     * 加载内置浏览器是否启用 CDP 远程调试与全权 AI 控制（默认 true）。
     */
    suspend fun loadBrowserCdpEnabled(): Boolean {
        return configManager.loadKey(KEY_BROWSER_CDP_ENABLED)?.toBooleanStrictOrNull() ?: true
    }

    /**
     * 保存内置浏览器 CDP 远程调试开关并持久化。
     */
    fun saveBrowserCdpEnabled(enabled: Boolean) {
        AppLogger.d("AppSettingsViewModel", "[保存CDP调试开关] enabled=$enabled")
        viewModelScope.launch {
            configManager.saveKey(KEY_BROWSER_CDP_ENABLED, enabled.toString())
            AppConfigStore.notifyConfigChanged()
        }
    }

    /**
     * 加载内置浏览器 CDP 远程调试端口（默认 19222）。
     */
    suspend fun loadBrowserCdpPort(): Int {
        return configManager.loadKey(KEY_BROWSER_CDP_PORT)?.toIntOrNull()?.coerceIn(1, 65535) ?: 19222
    }

    /**
     * 保存内置浏览器 CDP 远程调试端口并持久化。
     */
    fun saveBrowserCdpPort(port: Int) {
        val clamped = port.coerceIn(1, 65535)
        AppLogger.d("AppSettingsViewModel", "[保存CDP调试端口] port=$clamped")
        viewModelScope.launch {
            configManager.saveKey(KEY_BROWSER_CDP_PORT, clamped.toString())
            AppConfigStore.notifyConfigChanged()
        }
    }

    /**
     * 获取 ConfigManager 实例，用于初始化加载
     */
    fun getConfigManager() = configManager
}
