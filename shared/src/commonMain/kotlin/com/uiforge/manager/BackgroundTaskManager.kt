package com.uiforge.manager

import com.uiforge.getCurrentTimeMillis
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.model.app.BackgroundTaskItem
import com.uiforge.model.app.BackgroundTaskStatus
import com.uiforge.utils.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 全局后台异步任务统一监控中心。
 *
 * 职责：
 * 1. 为全应用 6 大业务域的后台耗时任务提供统一的注册、阶段进度更新、完成/失败/取消上报；
 * 2. 供底部状态栏 [BackgroundTaskCapsule] 与 [BackgroundTasksDialog] 实时订阅展示；
 * 3. 自动裁剪已结束历史记录（最多保留最近 15 条），防止长期运行内存膨胀。
 */
object BackgroundTaskManager {
    private const val MAX_HISTORY_COUNT = 15
    private const val MAX_LOG_LINES = 500

    private val _tasks = MutableStateFlow<List<BackgroundTaskItem>>(emptyList())
    val tasks: StateFlow<List<BackgroundTaskItem>> = _tasks.asStateFlow()

    private val cancelCallbacks = mutableMapOf<String, () -> Unit>()

    /**
     * 注册并启动一个后台任务。若相同 [id] 已存在，则重置为最新运行态。
     */
    fun startTask(
        id: String,
        title: String,
        detail: String = "",
        category: BackgroundTaskCategory = BackgroundTaskCategory.SYSTEM,
        progress: Float? = null,
        cancellable: Boolean = false,
        onCancel: (() -> Unit)? = null
    ) {
        AppLogger.d("BackgroundTaskManager", "[启动任务] 注册后台任务: id=$id, title=$title, category=$category, cancellable=$cancellable")
        val now = getCurrentTimeMillis()
        if (cancellable && onCancel != null) {
            cancelCallbacks[id] = onCancel
        } else {
            cancelCallbacks.remove(id)
        }
        val item = BackgroundTaskItem(
            id = id,
            title = title,
            detail = detail,
            category = category,
            progress = progress?.coerceIn(0f, 1f),
            status = BackgroundTaskStatus.RUNNING,
            cancellable = cancellable && onCancel != null,
            startedAtMs = now,
            finishedAtMs = null
        )
        _tasks.update { current ->
            trimTasks(listOf(item) + current.filterNot { it.id == id })
        }
    }

    /**
     * 更新运行中任务的步骤文案、进度百分比或标题。
     */
    fun updateTask(
        id: String,
        detail: String? = null,
        progress: Float? = null,
        title: String? = null,
        clearProgressToIndeterminate: Boolean = false
    ) {
        _tasks.update { current ->
            current.map { item ->
                if (item.id == id && item.status == BackgroundTaskStatus.RUNNING) {
                    item.copy(
                        title = title ?: item.title,
                        detail = detail ?: item.detail,
                        progress = when {
                            clearProgressToIndeterminate -> null
                            progress != null -> progress.coerceIn(0f, 1f)
                            else -> item.progress
                        }
                    )
                } else {
                    item
                }
            }
        }
    }

    /**
     * 向运行中任务追加一行指令或过程日志（单任务最多保留最近 [MAX_LOG_LINES] 条）。
     *
     * @param id 任务唯一标识
     * @param line 日志行内容（空行会被忽略）
     * @param updateDetail 是否同步将最新日志行更新为折叠态简略 [BackgroundTaskItem.detail]
     */
    fun appendLog(
        id: String,
        line: String,
        updateDetail: Boolean = true
    ) {
        val trimmed = line.trimEnd()
        if (trimmed.isBlank()) return
        _tasks.update { current ->
            current.map { item ->
                if (item.id == id && item.status == BackgroundTaskStatus.RUNNING) {
                    val updatedLogs = (item.logs + trimmed).let { logs ->
                        if (logs.size > MAX_LOG_LINES) logs.takeLast(MAX_LOG_LINES) else logs
                    }
                    item.copy(
                        detail = if (updateDetail) trimmed else item.detail,
                        logs = updatedLogs
                    )
                } else {
                    item
                }
            }
        }
    }

    /**
     * 标记任务成功完成。
     */
    fun completeTask(id: String, detail: String = "已完成") {
        AppLogger.d("BackgroundTaskManager", "[完成任务] 后台任务完成: id=$id, detail=$detail")
        cancelCallbacks.remove(id)
        val now = getCurrentTimeMillis()
        _tasks.update { current ->
            trimTasks(
                current.map { item ->
                    if (item.id == id && item.status == BackgroundTaskStatus.RUNNING) {
                        item.copy(
                            detail = detail,
                            progress = 1f,
                            status = BackgroundTaskStatus.SUCCEEDED,
                            cancellable = false,
                            finishedAtMs = now
                        )
                    } else {
                        item
                    }
                }
            )
        }
    }

    /**
     * 标记任务失败。
     */
    fun failTask(id: String, errorDetail: String = "执行失败") {
        AppLogger.d("BackgroundTaskManager", "[任务失败] 后台任务异常: id=$id, error=$errorDetail")
        cancelCallbacks.remove(id)
        val now = getCurrentTimeMillis()
        _tasks.update { current ->
            trimTasks(
                current.map { item ->
                    if (item.id == id && item.status == BackgroundTaskStatus.RUNNING) {
                        item.copy(
                            detail = errorDetail,
                            status = BackgroundTaskStatus.FAILED,
                            cancellable = false,
                            finishedAtMs = now
                        )
                    } else {
                        item
                    }
                }
            )
        }
    }

    /**
     * 触发取消指定任务（若已注册取消回调则执行之）。
     */
    fun cancelTask(id: String, detail: String = "已取消") {
        AppLogger.d("BackgroundTaskManager", "[取消任务] 后台任务取消: id=$id, detail=$detail")
        val callback = cancelCallbacks.remove(id)
        runCatching { callback?.invoke() }
        val now = getCurrentTimeMillis()
        _tasks.update { current ->
            trimTasks(
                current.map { item ->
                    if (item.id == id && item.status == BackgroundTaskStatus.RUNNING) {
                        item.copy(
                            detail = detail,
                            status = BackgroundTaskStatus.CANCELLED,
                            cancellable = false,
                            finishedAtMs = now
                        )
                    } else {
                        item
                    }
                }
            )
        }
    }

    /**
     * 清除所有已结束（成功/失败/取消）的历史任务记录。
     */
    fun clearCompleted() {
        _tasks.update { current ->
            current.filter { it.status == BackgroundTaskStatus.RUNNING }
        }
    }

    /**
     * 便捷包装器：在挂起块前后自动管理任务注册、成功、取消与异常上报。
     */
    suspend inline fun <T> runTracked(
        id: String,
        title: String,
        detail: String = "",
        category: BackgroundTaskCategory = BackgroundTaskCategory.SYSTEM,
        progress: Float? = null,
        cancellable: Boolean = false,
        noinline onCancel: (() -> Unit)? = null,
        successDetail: String = "已完成",
        block: () -> T
    ): T {
        startTask(
            id = id,
            title = title,
            detail = detail,
            category = category,
            progress = progress,
            cancellable = cancellable,
            onCancel = onCancel
        )
        return try {
            val result = block()
            completeTask(id, successDetail)
            result
        } catch (e: CancellationException) {
            cancelTask(id, "已取消")
            throw e
        } catch (e: Throwable) {
            failTask(id, e.message?.takeIf { it.isNotBlank() } ?: "执行异常")
            throw e
        }
    }

    private fun trimTasks(list: List<BackgroundTaskItem>): List<BackgroundTaskItem> {
        val running = list.filter { it.status == BackgroundTaskStatus.RUNNING }
        val finished = list
            .filter { it.status != BackgroundTaskStatus.RUNNING }
            .sortedByDescending { it.finishedAtMs ?: it.startedAtMs }
            .take(MAX_HISTORY_COUNT)
        return running + finished
    }
}
