package com.uiforge.model.export

import kotlinx.serialization.Serializable

/**
 * 内置 Chromium 浏览器打开预览时的承载形态。
 */
@Serializable
enum class EmbeddedPreviewPresentation {
    /** 独立桌面子窗口（推荐：不遮挡画布，支持拖拽缩放与双屏） */
    WINDOW,

    /** 应用内页面浮层弹窗（不新建系统窗口） */
    PAGE
}
