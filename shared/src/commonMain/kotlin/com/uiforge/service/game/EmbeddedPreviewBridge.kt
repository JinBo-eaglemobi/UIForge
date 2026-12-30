package com.uiforge.service.game

import androidx.compose.runtime.Composable
import com.uiforge.model.export.EmbeddedPreviewPresentation

/**
 * 内置 Chromium (JCEF) 游戏预览与内核后台下载跨平台桥接接口。
 * 桌面端 (JVM) 提供完整实现；其余平台按桌面优先契约提供轻量空实现。
 */
interface EmbeddedPreviewBridge {
    /** 判断当前平台是否支持内置浏览器（桌面端 JVM 返回 true，其余平台返回 false）。 */
    fun isPlatformSupported(): Boolean

    /** 判断内置浏览器内核是否已解压就绪（立即可用）。 */
    fun isKernelReady(): Boolean

    /**
     * 在后台启动内置浏览器内核下载与解压任务（单实例防重，挂载至 [com.uiforge.manager.BackgroundTaskManager]）。
     * 若当前已有下载任务在进行中，直接忽略重复触发。
     * @return 是否成功新启动下载任务（已在下载中或内核已就绪时返回 false）。
     */
    fun startKernelDownloadInBackground(): Boolean

    /**
     * 渲染内置浏览器预览宿主（仅支持 [EmbeddedPreviewPresentation.WINDOW] 独立桌面窗口形态）。
     * @param reloadSeq 重载序列号；用于窗口已打开时触发置前聚焦及同 URL 自动刷新。
     */
    @Composable
    fun RenderPreviewHost(
        url: String,
        presentation: EmbeddedPreviewPresentation,
        title: String,
        isVisible: Boolean = true,
        reloadSeq: Int = 0,
        onDismiss: () -> Unit,
        onOpenExternal: () -> Unit
    )
}

expect fun createEmbeddedPreviewBridge(): EmbeddedPreviewBridge
