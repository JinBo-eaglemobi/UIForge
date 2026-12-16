package com.uiforge.model.app

/**
 * 后台异步任务执行状态枚举。
 */
enum class BackgroundTaskStatus {
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCELLED
}
