package com.uiforge.model.app

/**
 * 全局通知中心消息类型筛选枚举。
 */
enum class NotificationFilterType(val displayName: String) {
    ALL("全部"),
    SUCCESS("成功"),
    INFO("提示"),
    WARNING("警告"),
    ERROR("错误")
}
