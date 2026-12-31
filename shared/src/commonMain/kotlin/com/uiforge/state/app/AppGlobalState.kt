package com.uiforge.state.app

import com.uiforge.model.app.ApiFlavor
import com.uiforge.model.app.AppScreen
import com.uiforge.model.app.DeviceIdentity
import com.uiforge.model.app.PromptLanguage
import com.uiforge.model.app.ShortcutAction
import com.uiforge.model.app.ThemeMode
import com.uiforge.model.app.LayoutMode

/**
 * 应用全局状态模型
 * @property currentScreen 当前正在显示的页面
 * @property themeMode 当前应用的主题模式设置
 * @property languageCode 应用界面的语言设置 (zh, en)
 * @property promptLangPref 提示词显示的语言偏好选项 (AUTO, ZH, EN)
 * @property apiKey 从设置中加载的 Gemini API 密钥
 * @property effectiveApiKey 实际生效的密钥 (apiKey 或环境变量)
 * @property templateStorageDir 模板数据的存储目录
 * @property maxRetries API 请求的最大重试次数
 * @property imageGenCount 单次生成候选图片的数量
 * @property shortcuts 快捷键映射表 (Action -> 组合键描述)
 * @property layoutMode 视口与人机工程学排版模式 (AUTO, TOUCH, COMPACT)
 * @property apiFlavor Gemini API 通信风格 (INTERACTIONS, GENERATE_CONTENT)
 * @property maxHistorySteps 画布最大历史撤销步数
 * @property bringSelectedBlockToFrontInCanvas 画布选中图元时是否临时置顶显示（默认关闭）
 * @property deviceIdentity 当前设备唯一标识及多维指纹摘要
 * @property showFpsHud 是否开启全平台通用实时帧率监控 (FPS HUD)
 * @property frameDropMonitorEnabled 是否开启全平台通用掉帧监控与堆栈采样
 * @property hasCompletedOnboarding 是否已完成首次启动引导向导
 * @property showOnboardingWizard 是否正在展示首次启动引导向导弹窗
 * @property updateCheckIntervalMinutes 自动检查更新的运行时间间隔（分钟，0为永不检查，默认 10）
 * @property previewServerAllowLan Web 预览服务是否允许局域网设备跨机访问（默认开启）
 * @property previewServerHttpPort Web 预览服务指定的 HTTP 监听端口（0 为动态随机分配，默认 0）
 * @property previewServerHttpsPort Web 预览服务指定的 HTTPS 监听端口（0 为动态随机分配，默认 0）
 * @property previewServerAutoStart Web 预览服务是否在应用启动时自动开启（默认关闭）
 */
data class AppGlobalState(
    val currentScreen: AppScreen = AppScreen.PROJECT_MANAGER,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val languageCode: String = "zh",
    val promptLangPref: PromptLanguage = PromptLanguage.AUTO,
    val apiKey: String = "",
    val effectiveApiKey: String = "",
    val templateStorageDir: String = "",
    val maxRetries: Int = 0,
    val imageGenCount: Int = 4,
    val shortcuts: Map<ShortcutAction, String> = ShortcutAction.entries.associateWith { it.defaultKey },
    val layoutMode: LayoutMode = LayoutMode.AUTO,
    val apiFlavor: ApiFlavor = ApiFlavor.INTERACTIONS,
    val defaultImageGenModel: String? = null,
    val isAutoSwitchImageGenModelEnabled: Boolean = true,
    val promptOptimizeModel: String? = null,
    val maxHistorySteps: Int = 500,
    val bringSelectedBlockToFrontInCanvas: Boolean = false,
    val deviceIdentity: DeviceIdentity = DeviceIdentity(),
    val showFpsHud: Boolean = false,
    val frameDropMonitorEnabled: Boolean = false,
    val hasCompletedOnboarding: Boolean = true,
    val showOnboardingWizard: Boolean = false,
    val updateCheckIntervalMinutes: Int = 10,
    val previewServerAllowLan: Boolean = true,
    val previewServerHttpPort: Int = 0,
    val previewServerHttpsPort: Int = 0,
    val previewServerAutoStart: Boolean = false,
    val disabledDiagnosticTypes: Set<String> = com.uiforge.ui.uistudio.model.UIStudioDataErrorType.DEFAULT_DISABLED_TYPES
)
