package com.uiforge.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.io.files.Path
import com.uiforge.ProjectConfig
import com.uiforge.getPlatform
import com.uiforge.isDevMode
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.model.app.UpdateStatus
import com.uiforge.model.app.UpdateInfo
import com.uiforge.service.UpdateService
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.utils.AppLogger
import kotlin.time.Duration.Companion.milliseconds

/**
 * 专门负责软件更新业务的独立 ViewModel
 * 整合了所有的检测、下载及重启安装逻辑
 */
class AppUpdateViewModel(
    private val templateRepo: TemplateRepository = TemplateRepository(),
    private val updateService: UpdateService = UpdateService(ProjectConfig.VERSION)
) : ViewModel() {

    private val _status = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val status: StateFlow<UpdateStatus> = _status.asStateFlow()

    /**
     * 检查软件更新
     *
     * @param isManual 是否由用户在界面显式手动点击触发（默认 false，启动时自动触发）
     * @param force 是否强制跳过开发模式检查直接请求远程接口（默认 false）
     */
    fun checkForUpdates(isManual: Boolean = false, force: Boolean = false) {
        viewModelScope.launch {
            if (isDevMode && !force) {
                AppLogger.i("AppUpdateViewModel", "🛠️ 当前处于开发调试模式 (isDevMode=true)，已自动免除版本更新检测。")
                _status.update { UpdateStatus.DevMode }
                return@launch
            }

            AppLogger.i("AppUpdateViewModel", if (isManual) "🔄 正在手动触发更新检查..." else "🔄 启动自检更新...")
            _status.update {
                UpdateStatus.Checking
            }
            val taskId = "app_update_check"
            BackgroundTaskManager.startTask(
                id = taskId,
                title = "检查软件更新",
                detail = "正在查询最新版本...",
                category = BackgroundTaskCategory.CLOUD_UPDATE
            )
            try {
                val info = updateService.checkUpdate()
                if (info != null) {
                    AppLogger.i("AppUpdateViewModel", "🔔 发现可用更新: v${info.version}")
                    _status.update {
                        UpdateStatus.Available(info)
                    }
                    BackgroundTaskManager.completeTask(taskId, "发现新版本 v${info.version}")
                } else {
                    AppLogger.i("AppUpdateViewModel", "✅ 检查完成：当前版本已是最新。")
                    _status.update {
                        UpdateStatus.UpToDate
                    }
                    BackgroundTaskManager.completeTask(taskId, "当前已是最新版本")
                }
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask(taskId, "已取消")
                throw e
            } catch (e: Exception) {
                BackgroundTaskManager.failTask(taskId, e.message ?: "检查更新失败")
                throw e
            }
        }
    }

    /**
     * 执行下载与重启安装流
     */
    fun performUpdate(info: UpdateInfo) {
        viewModelScope.launch(Dispatchers.Default) {
            AppLogger.i("AppUpdateViewModel", "🚀 用户确认更新，开始处理版本: v${info.version}")
            // 立即更新状态为下载中，避免 UI 停留在 Available 导致用户重复点击或认为无响应
            _status.update {
                UpdateStatus.Downloading(null)
            }
            val taskId = "app_update_download"
            BackgroundTaskManager.startTask(
                id = taskId,
                title = "下载更新 v${info.version}",
                detail = "正在准备下载...",
                category = BackgroundTaskCategory.CLOUD_UPDATE,
                progress = 0f
            )
            try {
                // 1. 获取临时存放目录
                val storageDir = templateRepo.getDataDir()
                val tempPath = Path(storageDir, "update_" + info.fileName)
                AppLogger.d("AppUpdateViewModel", "📂 临时更新包路径: $tempPath")

                // 2. 执行流式下载并报告进度
                updateService.downloadUpdate(info.downloadUrl, tempPath).collect { progress ->
                    _status.update { UpdateStatus.Downloading(progress) }
                    val ratio = if (progress.totalBytes > 0L) {
                        (progress.downloadedBytes.toDouble() / progress.totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                    } else null
                    val pct = ratio?.let { (it * 100).toInt() }
                    BackgroundTaskManager.updateTask(
                        id = taskId,
                        detail = if (pct != null) "正在下载更新包 ($pct%)..." else "正在下载更新包...",
                        progress = ratio,
                        clearProgressToIndeterminate = ratio == null
                    )
                }
                // 3. 准备就绪
                AppLogger.i("AppUpdateViewModel", "💾 更新包下载已校验，准备交由平台接力脚本执行替换重启...")
                _status.update {
                    UpdateStatus.ReadyToInstall
                }
                BackgroundTaskManager.completeTask(taskId, "更新包已就绪，准备重启安装")
                delay(1500.milliseconds) // 给 UI 一点反馈时间

                // 4. 触发跨平台重启接力
                getPlatform().applyUpdateAndRestart(tempPath.toString())
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask(taskId, "已取消")
                throw e
            } catch (e: Exception) {
                AppLogger.e("AppUpdateViewModel", "❌ 更新安装流程中断", e)
                BackgroundTaskManager.failTask(taskId, e.message ?: "更新下载失败")
                _status.update {
                    UpdateStatus.Error(e.message ?: "Unknown Error")
                }
            }
        }
    }
}
