package com.uiforge.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.ui.component.tip
import com.uiforge.getPlatform
import com.uiforge.service.mcp.PreviewRuntimeRegistry
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.theme.success
import com.uiforge.ui.theme.successContainer

private data class AccessiblePreviewUrl(
    val label: String,
    val url: String,
    val isHttps: Boolean,
    val isLan: Boolean
)

/**
 * 底部状态栏内置 Web 预览服务运行态指示微胶囊
 *
 * 核心特性：
 * 1. 仅当预览服务正在运行时（[snapshot.isRunning] 为 true）渲染展示；
 * 2. 视觉风格与 MCP 胶囊深度对齐（圆角 [AppShapes.small]、绿色呼吸指示灯、网络图标与局域网/仅本机徽章）；
 * 3. 悬停（Hover）双区防抖向上弹出轻量卡片，展示当前本机与局域网全部可访问地址（支持活跃工程子路径直接打开）；
 * 4. 点击胶囊直达「服务与证书」全局设置面板。
 */
@Composable
fun PreviewServerStatusCapsule(
    onOpenServerSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val snapshot by PreviewRuntimeRegistry.snapshot.collectAsState()
    if (!snapshot.isRunning) return

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current

    // 双区协同悬停保活状态机 (250ms 防抖缓冲)
    var isCapsuleHovered by remember { mutableStateOf(false) }
    var isPopupHovered by remember { mutableStateOf(false) }
    var isPopupVisible by remember { mutableStateOf(false) }
    var dismissJob by remember { mutableStateOf<Job?>(null) }

    fun dismissPopup() {
        dismissJob?.cancel()
        isCapsuleHovered = false
        isPopupHovered = false
        isPopupVisible = false
    }

    fun scheduleDismissCheck() {
        dismissJob?.cancel()
        dismissJob = scope.launch {
            delay(250)
            if (!isCapsuleHovered && !isPopupHovered) {
                isPopupVisible = false
            }
        }
    }

    fun onCapsuleHoverChanged(hovered: Boolean) {
        isCapsuleHovered = hovered
        if (hovered) {
            dismissJob?.cancel()
            isPopupVisible = true
        } else {
            scheduleDismissCheck()
        }
    }

    fun onPopupHoverChanged(hovered: Boolean) {
        isPopupHovered = hovered
        if (hovered) {
            dismissJob?.cancel()
            isPopupVisible = true
        } else {
            scheduleDismissCheck()
        }
    }

    // 胶囊与浮层的尺寸物理测量
    var capsuleWidthPx by remember { mutableStateOf(0) }
    var popupWidthPx by remember { mutableStateOf(0) }
    var popupHeightPx by remember { mutableStateOf(0) }
    val gapPx = with(density) { 8.dp.roundToPx() }

    // 计算当前所有可访问的完整地址列表
    val localBadgeText = stringResource(Res.string.statusbar_preview_server_local_badge)
    val lanBadgeText = stringResource(Res.string.statusbar_preview_server_lan_badge)
    val accessibleUrls = remember(snapshot, localBadgeText, lanBadgeText) {
        val list = mutableListOf<AccessiblePreviewUrl>()
        val activeRawPath = snapshot.mountedPreviews.values.firstOrNull()?.rawUrl
        val subPath = if (!activeRawPath.isNullOrBlank()) {
            if (activeRawPath.startsWith("/")) activeRawPath else "/$activeRawPath"
        } else {
            ""
        }

        // 1. 本机 HTTP
        if (snapshot.httpPort > 0) {
            list.add(
                AccessiblePreviewUrl(
                    label = "$localBadgeText HTTP",
                    url = "http://127.0.0.1:${snapshot.httpPort}$subPath",
                    isHttps = false,
                    isLan = false
                )
            )
        }

        // 2. 本机 HTTPS
        if (snapshot.httpsPort > 0) {
            list.add(
                AccessiblePreviewUrl(
                    label = "$localBadgeText HTTPS",
                    url = "https://localhost:${snapshot.httpsPort}$subPath",
                    isHttps = true,
                    isLan = false
                )
            )
        }

        // 3. 局域网地址 (仅当开启局域网时)
        if (snapshot.allowLan && snapshot.lanAddresses.isNotEmpty()) {
            snapshot.lanAddresses.forEach { ip ->
                if (snapshot.httpPort > 0) {
                    list.add(
                        AccessiblePreviewUrl(
                            label = "$lanBadgeText HTTP ($ip)",
                            url = "http://$ip:${snapshot.httpPort}$subPath",
                            isHttps = false,
                            isLan = true
                        )
                    )
                }
                if (snapshot.httpsPort > 0) {
                    list.add(
                        AccessiblePreviewUrl(
                            label = "$lanBadgeText HTTPS ($ip)",
                            url = "https://$ip:${snapshot.httpsPort}$subPath",
                            isHttps = true,
                            isLan = true
                        )
                    )
                }
            }
        }
        list
    }

    val clipboardAction = rememberClipboardAction()

    Box(
        modifier = modifier
            .onGloballyPositioned {
                capsuleWidthPx = it.size.width
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Enter -> onCapsuleHoverChanged(true)
                            PointerEventType.Exit -> onCapsuleHoverChanged(false)
                        }
                    }
                }
            }
    ) {
        // 常驻胶囊外壳 (外观与 MCP 胶囊对齐)
        Surface(
            shape = AppShapes.small,
            color = MaterialTheme.colorScheme.successContainer,
            border = BorderStroke(
                width = 1.dp,
                color = if (isPopupVisible) MaterialTheme.colorScheme.selectedBorder
                else MaterialTheme.colorScheme.success.copy(alpha = 0.35f)
            ),
            modifier = Modifier
                .clip(AppShapes.small)
                .clickable { onOpenServerSettings() }
                .tip(stringResource(Res.string.statusbar_preview_server_tip))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                // 运行状态指示绿点
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(MaterialTheme.colorScheme.success, shape = CircleShape)
                )
                Spacer(Modifier.width(6.dp))

                // 图标
                Icon(
                    imageVector = if (snapshot.allowLan) Icons.Default.Lan else Icons.Default.Dns,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.success,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(4.dp))

                // 简短文字
                Text(
                    text = stringResource(Res.string.statusbar_preview_server_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.success,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(4.dp))

                // 局域网/仅本机小徽章
                Surface(
                    shape = AppShapes.extraSmall,
                    color = MaterialTheme.colorScheme.success.copy(alpha = 0.15f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.success.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = if (snapshot.allowLan) lanBadgeText else localBadgeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = MaterialTheme.colorScheme.success,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 3.dp, vertical = 0.5.dp)
                    )
                }
            }
        }

        // 向上紧凑弹出的预览地址快速访问浮层
        if (isPopupVisible) {
            val effectivePopupHeight = if (popupHeightPx > 0) popupHeightPx else with(density) { 160.dp.roundToPx() }
            val capsuleWidthDp = with(density) { capsuleWidthPx.toDp() }
            val effectiveWidthDp = maxOf(420.dp, capsuleWidthDp)
            val effectivePopupWidthPx = with(density) { effectiveWidthDp.roundToPx() }

            val targetY = -(effectivePopupHeight + gapPx)
            val targetX = ((capsuleWidthPx - effectivePopupWidthPx) / 2)

            // spec-exempt: 底部状态栏指示胶囊向上浮动卡片需要精确定位 targetX 与 targetY 及协同防抖保活
            Popup(
                offset = IntOffset(targetX, targetY),
                properties = PopupProperties(
                    focusable = false,
                    dismissOnClickOutside = true
                ),
                onDismissRequest = {
                    dismissPopup()
                }
            ) {
                Surface(
                    shape = AppShapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .width(effectiveWidthDp)
                        .onGloballyPositioned {
                            popupWidthPx = it.size.width
                            popupHeightPx = it.size.height
                        }
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    when (event.type) {
                                        PointerEventType.Enter -> onPopupHoverChanged(true)
                                        PointerEventType.Exit -> onPopupHoverChanged(false)
                                    }
                                }
                            }
                        }
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp)
                    ) {
                        // 顶部标题栏
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (snapshot.allowLan) Icons.Default.Lan else Icons.Default.Dns,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(Res.string.statusbar_preview_server_popup_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            AppButton(
                                text = stringResource(Res.string.statusbar_preview_server_open_settings),
                                tier = AppButtonTier.COMPACT,
                                variant = AppButtonVariant.GHOST,
                                icon = Icons.Default.Settings,
                                onClick = {
                                    dismissPopup()
                                    onOpenServerSettings()
                                }
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        Spacer(Modifier.height(8.dp))

                        // 可访问地址列表
                        if (accessibleUrls.isEmpty()) {
                            Text(
                                text = stringResource(Res.string.statusbar_preview_server_no_port),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 240.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                accessibleUrls.forEach { item ->
                                    val copiedMsg = stringResource(Res.string.server_settings_copied_url, item.url)
                                    Surface(
                                        shape = AppShapes.small,
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(AppShapes.small)
                                            .clickable {
                                                runCatching {
                                                    uriHandler.openUri(item.url)
                                                }.onFailure {
                                                    getPlatform().openInBrowser(item.url)
                                                }
                                            }
                                            .tip(item.url)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // 协议徽章
                                            Surface(
                                                shape = AppShapes.extraSmall,
                                                color = if (item.isHttps) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                                else MaterialTheme.colorScheme.surfaceVariant,
                                                border = BorderStroke(
                                                    0.5.dp,
                                                    if (item.isHttps) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                                )
                                            ) {
                                                Text(
                                                    text = if (item.isHttps) "HTTPS" else "HTTP",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                    color = if (item.isHttps) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }

                                            Spacer(Modifier.width(6.dp))

                                            // 作用域标签
                                            Text(
                                                text = item.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontWeight = FontWeight.Medium
                                            )

                                            Spacer(Modifier.width(6.dp))

                                            // 完整 URL
                                            Text(
                                                text = item.url,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )

                                            Spacer(Modifier.width(6.dp))

                                            // 紧凑复制按钮
                                            AppIconButton(
                                                imageVector = Icons.Default.ContentCopy,
                                                contentDescription = stringResource(Res.string.shortcut_copy),
                                                tooltip = stringResource(Res.string.shortcut_copy),
                                                tier = AppIconButtonTier.MICRO,
                                                variant = AppIconButtonVariant.GHOST,
                                                onClick = {
                                                    clipboardAction(item.url, copiedMsg)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
