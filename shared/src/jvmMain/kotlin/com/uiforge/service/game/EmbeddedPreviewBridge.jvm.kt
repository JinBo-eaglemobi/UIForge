package com.uiforge.service.game

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.model.export.EmbeddedPreviewPresentation
import com.uiforge.service.CefEnvironment
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.dialog.AppDialogHeader
import com.uiforge.ui.feature.gameproject.preview.GameHtmlPreview
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.AppLogger
import com.uiforge.utils.DownloadResult
import com.uiforge.utils.FileDownloader
import com.uiforge.utils.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.embedded_preview_devtools_tip
import uiforge.composeapp.generated.resources.embedded_preview_mute_tip
import uiforge.composeapp.generated.resources.embedded_preview_open_external_tip
import uiforge.composeapp.generated.resources.embedded_preview_refresh_tip
import uiforge.composeapp.generated.resources.embedded_preview_unmute_tip
import uiforge.composeapp.generated.resources.embedded_preview_volume_muted_tip
import uiforge.composeapp.generated.resources.embedded_preview_volume_tip
import java.util.concurrent.atomic.AtomicBoolean

private object JvmEmbeddedPreviewBridge : EmbeddedPreviewBridge {
    private const val TAG = "EmbeddedPreviewBridge"
    private const val DOWNLOAD_TASK_ID = "cef_kernel_download"
    private val downloading = AtomicBoolean(false)
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun isPlatformSupported(): Boolean = true

    override fun isKernelReady(): Boolean = CefEnvironment.isExtracted()

    override fun startKernelDownloadInBackground(): Boolean {
        if (CefEnvironment.isExtracted()) return false
        if (!downloading.compareAndSet(false, true)) return false

        val fileName = CefEnvironment.NATIVES_URL_WINDOWS.substringAfterLast('/')
        BackgroundTaskManager.startTask(
            id = DOWNLOAD_TASK_ID,
            title = "下载内置浏览器内核",
            detail = "正在准备下载 Chromium (JCEF)...",
            category = BackgroundTaskCategory.SYSTEM,
            progress = 0f
        )

        downloadScope.launch {
            try {
                AppLogger.i(TAG, "开始后台下载内置浏览器内核: ${CefEnvironment.NATIVES_URL_WINDOWS}")
                val result = FileDownloader().download(
                    url = CefEnvironment.NATIVES_URL_WINDOWS,
                    destinationDir = CefEnvironment.installDirPath,
                    fileName = fileName
                ) { p ->
                    val ratio = if (p.totalBytes > 0L) {
                        (p.downloadedBytes.toFloat() / p.totalBytes.toFloat()).coerceIn(0f, 0.92f)
                    } else null
                    val downloadedMb = p.downloadedBytes / (1024f * 1024f)
                    val totalText = if (p.totalBytes > 0L) {
                        "%.1f / %.1f MB".format(downloadedMb, p.totalBytes / (1024f * 1024f))
                    } else {
                        "%.1f MB".format(downloadedMb)
                    }
                    BackgroundTaskManager.updateTask(
                        id = DOWNLOAD_TASK_ID,
                        detail = "正在下载 Chromium 内核 ($totalText)",
                        progress = ratio
                    )
                }

                when (result) {
                    is DownloadResult.Success -> {
                        BackgroundTaskManager.updateTask(
                            id = DOWNLOAD_TASK_ID,
                            detail = "正在解压 Chromium 内核...",
                            progress = 0.95f
                        )
                        val extracted = CefEnvironment.extractPlacedArchives { line ->
                            BackgroundTaskManager.appendLog(DOWNLOAD_TASK_ID, line, updateDetail = false)
                        }
                        if (extracted || CefEnvironment.isExtracted()) {
                            CefEnvironment.ensureInstalledMarkers()
                            BackgroundTaskManager.completeTask(
                                DOWNLOAD_TASK_ID,
                                "内置浏览器内核已就绪，下次预览将直接内置打开"
                            )
                            Toast.show(
                                "内置浏览器内核下载完成，下次预览将使用内置浏览器打开",
                                ToastType.SUCCESS
                            )
                        } else {
                            BackgroundTaskManager.failTask(
                                DOWNLOAD_TASK_ID,
                                "内核解压失败，请在 ${CefEnvironment.installDirPath} 检查压缩包"
                            )
                            Toast.show("内置浏览器内核解压失败", ToastType.ERROR)
                        }
                    }

                    is DownloadResult.Failed -> {
                        AppLogger.w(TAG, "内置浏览器内核下载失败: ${result.message}")
                        BackgroundTaskManager.failTask(DOWNLOAD_TASK_ID, "下载失败: ${result.message}")
                        Toast.show("内置浏览器内核下载失败: ${result.message}", ToastType.ERROR)
                    }
                }
            } catch (e: Exception) {
                AppLogger.e(TAG, "内置浏览器内核后台下载异常: ${e.message}", e)
                BackgroundTaskManager.failTask(DOWNLOAD_TASK_ID, "下载异常: ${e.message ?: e.javaClass.simpleName}")
                Toast.show("内置浏览器内核下载异常", ToastType.ERROR)
            } finally {
                downloading.set(false)
            }
        }
        return true
    }

    @Composable
    override fun RenderPreviewHost(
        url: String,
        presentation: EmbeddedPreviewPresentation,
        title: String,
        isVisible: Boolean,
        reloadSeq: Int,
        onDismiss: () -> Unit,
        onOpenExternal: () -> Unit
    ) {
        when (presentation) {
            EmbeddedPreviewPresentation.WINDOW -> {
                val windowState = rememberWindowState(width = 1280.dp, height = 800.dp)
                Window(
                    onCloseRequest = onDismiss,
                    title = title,
                    state = windowState
                ) {
                    var lastHandledReloadSeq by remember { mutableIntStateOf(reloadSeq) }
                    LaunchedEffect(reloadSeq) {
                        if (reloadSeq != lastHandledReloadSeq) {
                            lastHandledReloadSeq = reloadSeq
                            val awtWindow = this@Window.window
                            if ((awtWindow.extendedState and java.awt.Frame.ICONIFIED) != 0) {
                                awtWindow.extendedState = awtWindow.extendedState and java.awt.Frame.ICONIFIED.inv()
                            }
                            awtWindow.toFront()
                            awtWindow.requestFocus()
                        }
                    }

                    val windowBgColor = MaterialTheme.colorScheme.surfaceVariant
                        .copy(alpha = 0.35f)
                        .compositeOver(MaterialTheme.colorScheme.background)
                    LaunchedEffect(windowBgColor) {
                        val awtBg = java.awt.Color(
                            (windowBgColor.red * 255f).toInt().coerceIn(0, 255),
                            (windowBgColor.green * 255f).toInt().coerceIn(0, 255),
                            (windowBgColor.blue * 255f).toInt().coerceIn(0, 255)
                        )
                        window.background = awtBg
                        window.contentPane?.background = awtBg
                    }

                    EmbeddedPreviewContent(
                        url = url,
                        title = title,
                        showDialogHeader = false,
                        dialogState = null,
                        isVisible = isVisible,
                        externalReloadSeq = reloadSeq,
                        onDismiss = onDismiss,
                        onOpenExternal = onOpenExternal
                    )
                }
            }
        }
    }
}

@Composable
private fun EmbeddedPreviewContent(
    url: String,
    title: String,
    showDialogHeader: Boolean,
    dialogState: com.uiforge.ui.component.dialog.DraggableDialogState?,
    isVisible: Boolean = true,
    externalReloadSeq: Int = 0,
    onDismiss: () -> Unit,
    onOpenExternal: () -> Unit
) {
    val spacing = LocalAppSpacing.current
    val audioState by EmbeddedPreviewAudioPreferences.state.collectAsState()
    var reloadTrigger by remember { mutableIntStateOf(0) }
    var devToolsTrigger by remember { mutableIntStateOf(0) }
    var lastExternalReloadSeq by remember { mutableIntStateOf(externalReloadSeq) }
    var lastExternalUrl by remember { mutableStateOf(url) }
    DisposableEffect(Unit) {
        onDispose {
            EmbeddedPreviewAudioPreferences.flushPendingPersist()
        }
    }
    LaunchedEffect(externalReloadSeq, url) {
        if (externalReloadSeq != lastExternalReloadSeq) {
            lastExternalReloadSeq = externalReloadSeq
            if (url == lastExternalUrl) {
                reloadTrigger++
            } else {
                lastExternalUrl = url
            }
        } else {
            lastExternalUrl = url
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (showDialogHeader) {
            AppDialogHeader(
                title = title,
                state = dialogState,
                icon = {
                    Icon(
                        imageVector = Icons.Default.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(spacing.iconStandardSize)
                    )
                },
                onClose = onDismiss
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }

        // 精简地址与操作工具条（使用不透明合成底色，与右侧 SwingPanel 严格对齐）
        val toolbarBg = MaterialTheme.colorScheme.surfaceVariant
            .copy(alpha = 0.35f)
            .compositeOver(MaterialTheme.colorScheme.background)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .background(toolbarBg)
                .padding(horizontal = spacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(spacing.extraSmall),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            ) {
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = spacing.small, vertical = 4.dp)
                )
            }

            val muteTooltip = if (audioState.isMuted) {
                stringResource(Res.string.embedded_preview_unmute_tip, audioState.volumePercent)
            } else {
                stringResource(Res.string.embedded_preview_mute_tip)
            }
            val volumeTooltip = if (audioState.isMuted) {
                stringResource(Res.string.embedded_preview_volume_muted_tip)
            } else {
                stringResource(Res.string.embedded_preview_volume_tip, audioState.displayVolumePercent)
            }

            EmbeddedPreviewToolbarActions(
                audioState = audioState,
                muteTooltip = muteTooltip,
                volumeTooltip = volumeTooltip,
                refreshTooltip = stringResource(Res.string.embedded_preview_refresh_tip),
                devToolsTooltip = stringResource(Res.string.embedded_preview_devtools_tip),
                openExternalTooltip = stringResource(Res.string.embedded_preview_open_external_tip),
                onToggleMute = { EmbeddedPreviewAudioPreferences.toggleMute() },
                onVolumeChange = { percent ->
                    EmbeddedPreviewAudioPreferences.setVolumePercent(percent, immediatePersist = false)
                },
                onVolumeChangeFinished = { percent ->
                    EmbeddedPreviewAudioPreferences.setVolumePercent(percent, immediatePersist = true)
                },
                onVolumeStep = { delta ->
                    EmbeddedPreviewAudioPreferences.adjustVolumeBy(delta)
                },
                onRefresh = { reloadTrigger++ },
                onOpenDevTools = { devToolsTrigger++ },
                onOpenExternal = onOpenExternal
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        GameHtmlPreview(
            htmlPath = null,
            directUrl = url,
            reloadTrigger = reloadTrigger,
            devToolsTrigger = devToolsTrigger,
            isVisible = isVisible,
            audioVolume = audioState.effectiveVolume,
            audioMuted = audioState.isMuted,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

actual fun createEmbeddedPreviewBridge(): EmbeddedPreviewBridge = JvmEmbeddedPreviewBridge
