package com.uiforge.model.app

import com.uiforge.ui.component.ToastType

/**
 * 全局通知中心单条 Toast 历史记录实体。
 */
data class NotificationRecord(
    val id: String,
    val timestampMillis: Long,
    val formattedTime: String,
    val sourceLocation: String,
    val message: String,
    val type: ToastType,
    val isRead: Boolean = false
)
