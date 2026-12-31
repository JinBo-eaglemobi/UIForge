package com.uiforge.service.app

import com.uiforge.data.repository.TemplateRepository
import com.uiforge.installAwtEventDispatchProtection
import com.uiforge.manager.ConfigManager
import com.uiforge.manager.DeviceIdManager
import com.uiforge.manager.EnvironmentCacheManager
import com.uiforge.manager.PromptManager
import com.uiforge.manager.UiStudioSkillManager
import com.uiforge.service.SystemPerformanceMonitor
import com.uiforge.service.ai.AiModelRegistry
import com.uiforge.service.game.createPreviewServerBridge
import com.uiforge.service.mcp.UiRoadmapRegistry
import com.uiforge.service.template.PendingDeletionService
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import com.uiforge.viewmodel.AppSettingsViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * 进程级异步启动引导协调器。
 *
 * 将原本混写在 `App()` 与 `HomeScreen()` 中的「随程序启动就必须异步后台运行」的操作统一收口至此，
 * 通过进程级幂等标记确保：
 * 1. 多窗口 PC 模式下不会因打开多个工作窗口而重复启动服务/端口/轮询；
 * 2. 关闭/隐藏项目管理窗口时不会取消这些全局后台任务；
 * 3. 原位于 `HomeScreen` 进入大厅时才触发的 `PendingDeletionService.resumePendingDeletions()`
 *    提升至进程启动阶段异步续删，避免跳过大厅直接进工作窗口时遗漏。
 */
object AppBootstrapCoordinator {
    private val bootstrapScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var hasBootstrapped = false

    fun ensureBootstrapped(
        storage: LocalFileStorage,
        configManager: ConfigManager,
        templateRepo: TemplateRepository,
        settingsViewModel: AppSettingsViewModel
    ) {
        if (hasBootstrapped) return
        hasBootstrapped = true

        AppLogger.d("AppBootstrap", "启动进程级一次性异步后台引导任务")

        // 1. 立即安装全局 AWT/EDT 安全拦截器（仅安装 1 次）
        installAwtEventDispatchProtection()

        // 2. 启动系统与进程性能监控（1.5s 实时轮询，全局唯一）
        SystemPerformanceMonitor.start()

        // 3. 后台异步执行环境缓存加载 + 错峰校验
        bootstrapScope.launch {
            try {
                EnvironmentCacheManager.loadBoundCache(storage)
                delay(1500.milliseconds)
                EnvironmentCacheManager.verifyAllInBackground(storage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.w("AppBootstrap", "环境缓存与后台校验异常", e)
            }
        }

        // 4. 恢复上次未完成的待删除队列（原在 HomeScreen 进入大厅时触发，现提升至进程启动异步续删）
        bootstrapScope.launch {
            try {
                PendingDeletionService.resumePendingDeletions()
            } catch (e: Exception) {
                AppLogger.w("AppBootstrap", "恢复后台待删除队列异常", e)
            }
        }

        // 5. 加载持久化 MCP 前台视觉跟随开关
        bootstrapScope.launch {
            try {
                val savedFollow = configManager.loadKey("MCP_UI_FOLLOW_ENABLED")
                if (savedFollow != null) {
                    UiRoadmapRegistry.setUiFollowEnabled(savedFollow.toBoolean())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.w("AppBootstrap", "读取 MCP_UI_FOLLOW_ENABLED 失败", e)
            }
        }

        // 6. 采集跨平台设备唯一标识
        bootstrapScope.launch {
            try {
                DeviceIdManager.ensureInitialized()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.w("AppBootstrap", "启动采集设备唯一标识失败", e)
            }
        }

        // 7. 预热日志级别、AI 模型注册表、提示词与技能出厂种子
        bootstrapScope.launch {
            try {
                AppLogger.ensureActiveLogTabLoaded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.w("AppBootstrap", "预热加载日志查看级别异常", e)
            }
            try {
                AiModelRegistry.initialize()
                PromptManager(templateRepo.fileStorage).ensurePromptsSyncedToCache()
                UiStudioSkillManager.getRegisteredSkills(bypassCache = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.w("AppBootstrap", "启动同步出厂种子资源失败", e)
            }
        }

        // 8. 应用并按配置自动启动本地 Web 预览服务（全局端口唯一）
        bootstrapScope.launch {
            try {
                val previewServerConfig = settingsViewModel.loadPreviewServerConfig()
                val previewServerBridge = createPreviewServerBridge()
                previewServerBridge.applyConfig(
                    allowLan = previewServerConfig.allowLan,
                    preferredHttpPort = previewServerConfig.httpPort,
                    preferredHttpsPort = previewServerConfig.httpsPort,
                    restartIfRunning = false
                )
                if (previewServerConfig.autoStart) {
                    previewServerBridge.startServers(
                        allowLan = previewServerConfig.allowLan,
                        preferredHttpPort = previewServerConfig.httpPort,
                        preferredHttpsPort = previewServerConfig.httpsPort
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.w("AppBootstrap", "初始化/自启本地预览服务失败", e)
            }
        }
    }
}
