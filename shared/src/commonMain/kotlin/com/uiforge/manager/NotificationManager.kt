package com.uiforge.manager

import com.uiforge.formatTimestamp
import com.uiforge.getCurrentTimeMillis
import com.uiforge.model.app.NotificationRecord
import com.uiforge.ui.component.ToastType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet

/**
 * 全局通知中心管理器（单例）。
 *
 * 职责：
 * 1. 自动收集全应用通过 [com.uiforge.utils.Toast.show] 触发的所有轻量级通知记录（倒序最新在前，上限 200 条）；
 * 2. 支持通过 [publish] 直接发布系统公告与业务通知记录；
 * 3. 维护实时未读计数 [unreadCount]，供 UI Studio 右侧工具条 [com.uiforge.ui.uistudio.component.UIStudioToolStripeBar] 展示未读角标；
 * 4. 提供全部已读、单条删除与一键清空能力，供 [com.uiforge.ui.uistudio.component.UIStudioNotificationsPanel] 消费。
 */
object NotificationManager {
    private const val MAX_NOTIFICATIONS = 200

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val seqGenerator = MutableStateFlow(0L)

    private val _notifications = MutableStateFlow<List<NotificationRecord>>(emptyList())
    val notifications: StateFlow<List<NotificationRecord>> = _notifications.asStateFlow()

    val unreadCount: StateFlow<Int> = _notifications
        .map { list -> list.count { !it.isRead } }
        .stateIn(scope, SharingStarted.Eagerly, 0)

    /**
     * 直接发布一条通知记录至通知中心。
     *
     * @param message 通知正文
     * @param type 通知类型，默认为 [ToastType.INFO]
     * @param sourceLocation 触发源位置说明，默认为“系统通知”
     */
    fun publish(
        message: String,
        type: ToastType = ToastType.INFO,
        sourceLocation: String = "系统通知"
    ) {
        val now = getCurrentTimeMillis()
        val seq = seqGenerator.updateAndGet { it + 1L }
        val formattedTime = formatTimestamp(now, "HH:mm:ss").ifBlank { "--:--:--" }
        val cleanLocation = sourceLocation.ifBlank { "未知位置" }
        val record = NotificationRecord(
            id = "notif_${now}_$seq",
            timestampMillis = now,
            formattedTime = formattedTime,
            sourceLocation = cleanLocation,
            message = message,
            type = type,
            isRead = false
        )
        _notifications.update { current ->
            (listOf(record) + current).take(MAX_NOTIFICATIONS)
        }
    }

    /**
     * 记录一条新触发的 Toast 通知（委托调用 [publish]）。
     */
    fun recordToast(
        message: String,
        type: ToastType,
        sourceLocation: String
    ) {
        publish(message = message, type = type, sourceLocation = sourceLocation)
    }

    /**
     * 将当前全部通知标记为已读。
     */
    fun markAllRead() {
        _notifications.update { current ->
            if (current.none { !it.isRead }) {
                current
            } else {
                current.map { item -> if (item.isRead) item else item.copy(isRead = true) }
            }
        }
    }

    /**
     * 清空全部通知记录。
     */
    fun clearAll() {
        _notifications.value = emptyList()
    }

    /**
     * 移除指定 ID 的单条通知记录。
     */
    fun removeNotification(id: String) {
        _notifications.update { current ->
            current.filterNot { it.id == id }
        }
    }
}
