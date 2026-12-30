package com.uiforge.model.app

import kotlinx.serialization.Serializable

/**
 * 持久化待删除模板目录队列条目（落盘于 `.pending_deletes/queue.json`）。
 *
 * 用于支持“界面瞬时移除 + 后台并发清理磁盘文件 + 崩溃/重启后自动续删”机制。
 */
@Serializable
data class PendingDeletionEntry(
    /** 队列唯一标识 */
    val id: String,
    /** 原模板名称（已规范化或展示名） */
    val templateName: String,
    /** 相对于数据根目录的暂存路径（如 `.pending_deletes/foo_1735500000`） */
    val relativeTrashPath: String,
    /** 发起删除的时间戳（毫秒） */
    val requestedAt: Long,
    /** 已重试次数 */
    val retryCount: Int = 0,
    /** 最近一次失败原因（成功或未失败时为 null） */
    val lastError: String? = null
)
