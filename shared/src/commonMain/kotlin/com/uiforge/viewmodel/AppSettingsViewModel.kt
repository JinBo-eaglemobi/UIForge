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
import com.uiforge.model.app.ThemeMode
import com.uiforge.service.PerformanceMonitor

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
    }

    /**
     * 保存 API 密钥
     */
    fun saveApiKey(newKey: String) {
        viewModelScope.launch {
            configManager.saveKey("GEMINI_API_KEY", newKey)
        }
    }

    /**
     * 设置界面语言持久化
     */
    fun saveLanguage(code: String) {
        viewModelScope.launch {
            configManager.saveKey("APP_LANGUAGE", code)
        }
    }

    /**
     * 更新存储目录
     */
    suspend fun updateStorageDir(newPath: String): Boolean {
        return templateRepo.updateStorageDir(newPath)
    }

    /**
     * 设置 API 最大重试次数
     */
    fun saveMaxRetries(count: Int) {
        viewModelScope.launch {
            configManager.saveKey("API_MAX_RETRIES", count.toString())
        }
    }

    /**
     * 保存全局主题模式偏好（跟随系统/暗黑/亮色）
     */
    fun saveThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            configManager.saveKey("APP_THEME_MODE", mode.name)
            AppConfigStore.notifyConfigChanged()
        }
    }

    /**
     * 保存排版布局模式偏好持久化（自动/触控/紧凑）
     */
    fun saveLayoutMode(mode: com.uiforge.model.app.LayoutMode) {
        viewModelScope.launch {
            configManager.saveKey("APP_LAYOUT_MODE", mode.name)
        }
    }

    /**
     * 保存快捷键映射
     */
    fun saveShortcut(action: ShortcutAction, keyChord: String) {
        viewModelScope.launch {
            configManager.saveKey("SHORTCUT_${action.name}", keyChord)
        }
    }

    /**
     * 保存提示词语言偏好
     */
    fun savePromptLanguagePref(pref: PromptLanguage) {
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("PROMPT_LANGUAGE_PREF", pref.name, configManager = configManager)
        }
    }

    /**
     * 保存默认生图数量
     */
    fun saveImageGenCount(count: Int) {
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("IMAGE_GEN_COUNT", count.toString(), configManager = configManager)
        }
    }

    /**
     * 保存默认生图模型预设持久化（null 或特定模型名）
     */
    fun saveDefaultImageGenModel(modelName: String?) {
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("DEFAULT_IMAGE_GEN_MODEL", modelName ?: "", configManager = configManager)
        }
    }

    /**
     * 保存是否开启生图意图自动切换模型持久化
     */
    fun saveAutoSwitchImageGenModel(enabled: Boolean) {
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("AUTO_SWITCH_IMAGE_GEN_MODEL", enabled.toString(), configManager = configManager)
        }
    }

    /**
     * 保存输入文案优化模型偏好（null 或空串表示使用当前选中的对话模型）
     */
    fun savePromptOptimizeModel(modelName: String?) {
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("PROMPT_OPTIMIZE_MODEL", modelName.orEmpty(), configManager = configManager)
        }
    }

    /**
     * 保存 AI 底层通信协议架构 (generateContent / Interactions API)
     */
    fun saveApiFlavor(flavor: com.uiforge.model.app.ApiFlavor) {
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("API_FLAVOR", flavor.name, configManager = configManager)
        }
    }

    /**
     * 保存 AI Agent 工具调用最大轮询次数（5..500 轮，出厂默认 50）
     */
    fun saveAiAgentMaxToolRounds(rounds: Int) {
        val safeRounds = rounds.coerceIn(5, 500)
        viewModelScope.launch {
            AppConfigStore.saveEffectiveKey("AI_AGENT_MAX_TOOL_ROUNDS", safeRounds.toString(), configManager = configManager)
        }
    }

    /**
     * 获取 AI Agent 工具调用最大轮询次数（默认 50）
     */
    suspend fun getAiAgentMaxToolRounds(): Int {
        return AppConfigStore.loadEffectiveKey("AI_AGENT_MAX_TOOL_ROUNDS", configManager = configManager)?.toIntOrNull()?.coerceIn(5, 500) ?: 50
    }

    /**
     * 保存是否允许 AI 免确认自动执行本地脚本（默认 false）
     */
    fun saveAllowAiScriptAutoExecution(allowed: Boolean) {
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
     * 保存是否开启实时帧率监控 (FPS HUD)
     */
    fun saveShowFpsHud(enabled: Boolean) {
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
        return FrameDropThresholdConfig.fromMinFps(minFps, stackMs).copy(
            maxFrameMsThreshold = maxMs
        )
    }
    
    /**
     * 获取 ConfigManager 实例，用于初始化加载
     */
    fun getConfigManager() = configManager
}
