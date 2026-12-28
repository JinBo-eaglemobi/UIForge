package com.uiforge.ui.uistudio

import kotlinx.serialization.Serializable

/**
 * UI Studio 工作台可停靠工具窗口枚举。
 * 每个工具窗口均可自由停靠于左侧或右侧工具条的顶部（TOP）或底部（BOTTOM）区域。
 */
@Serializable
enum class UIStudioToolWindow {
    /** 页面与文件夹视图管理 */
    VIEWS,
    /** 项目素材库 */
    ASSETS,
    /** 画布图层层级树 */
    HIERARCHY,
    /** 选中元素/画布实时预览 */
    PREVIEW,
    /** 选中元素属性检查器 */
    PROPERTY,
    /** 页面动画与时间轴 */
    TRANSITIONS,
    /** AI 布局与生图助手 */
    AI_CHAT,
    /** 项目通知中心 */
    NOTIFICATIONS
}
