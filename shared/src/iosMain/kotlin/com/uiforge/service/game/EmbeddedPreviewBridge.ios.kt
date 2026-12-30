package com.uiforge.service.game

import androidx.compose.runtime.Composable
import com.uiforge.model.export.EmbeddedPreviewPresentation

private object NoOpEmbeddedPreviewBridge : EmbeddedPreviewBridge {
    override fun isPlatformSupported(): Boolean = false
    override fun isKernelReady(): Boolean = false
    override fun startKernelDownloadInBackground(): Boolean = false

    @Composable
    override fun RenderPreviewHost(
        url: String,
        presentation: EmbeddedPreviewPresentation,
        title: String,
        isVisible: Boolean,
        reloadSeq: Int,
        onDismiss: () -> Unit,
        onOpenExternal: () -> Unit
    ) = Unit
}

actual fun createEmbeddedPreviewBridge(): EmbeddedPreviewBridge = NoOpEmbeddedPreviewBridge
