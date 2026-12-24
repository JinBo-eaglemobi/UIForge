package com.uiforge.model.app

/**
 * 全局后台异步任务状态条目。
 *
 * @property id 任务唯一标识（同 ID 重复 start 将覆盖更新该任务，避免重复堆积）
 * @property title 任务主标题（展示在底部状态栏与任务面板）
 * @property detail 当前步骤或结果摘要
 * @property category 任务所属业务域分类
 * @property progress 确定进度（0f..1f），为 null 时表示不确定脉冲进度
 * @property status 当前运行状态
 * @property cancellable 是否支持在后台任务面板中取消
 * @property startedAtMs 启动时间戳（毫秒）
 * @property finishedAtMs 结束时间戳（毫秒），运行中为 null
 * @property logs 任务执行期间收集的完整指令或过程日志（由 BackgroundTaskManager 限长保留）
 */
data class BackgroundTaskItem(
    val id: String,
    val title: String,
    val detail: String = "",
    val category: BackgroundTaskCategory = BackgroundTaskCategory.SYSTEM,
    val progress: Float? = null,
    val status: BackgroundTaskStatus = BackgroundTaskStatus.RUNNING,
    val cancellable: Boolean = false,
    val startedAtMs: Long = 0L,
    val finishedAtMs: Long? = null,
    val logs: List<String> = emptyList()
)
