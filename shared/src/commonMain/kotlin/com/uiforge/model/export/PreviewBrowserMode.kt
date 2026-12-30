package com.uiforge.model.export

import kotlinx.serialization.Serializable

/**
 * 运行预览时打开浏览器的模式偏好。
 */
@Serializable
enum class PreviewBrowserMode {
    /** 使用系统默认外置浏览器（默认） */
    EXTERNAL,

    /** 使用应用内置 Chromium (JCEF) 浏览器；内核未就绪时自动后台下载并暂用外置浏览器打开 */
    EMBEDDED
}
