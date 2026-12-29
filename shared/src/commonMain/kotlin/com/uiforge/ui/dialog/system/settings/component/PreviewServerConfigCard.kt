package com.uiforge.ui.dialog.system.settings.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.service.game.PreviewNetworkInterfaceInfo
import com.uiforge.service.mcp.PreviewRuntimeSnapshot
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.NumberOutlinedTextField
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.appSwitchColors
import com.uiforge.ui.theme.success
import com.uiforge.ui.theme.warning
import com.uiforge.ui.theme.warningContainer
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 预览服务与局域网网络配置卡片组件 (PreviewServerConfigCard)。
 *
 * 覆盖：
 * 1. 运行态状态指示（运行中/未启动徽章）；
 * 2. 局域网访问监听与自启动开关配置；
 * 3. 全局 HTTP / HTTPS 端口设置与回退实际绑定状态；
 * 4. 本机局域网 IPv4 地址列表（自动发现系统网卡名称与一键复制）；
 * 5. 启动、停止、重启运行中服务与保存应用操作栏。
 */
@Composable
fun PreviewServerConfigCard(
    autoStart: Boolean,
    onAutoStartChange: (Boolean) -> Unit,
    allowLan: Boolean,
    onAllowLanChange: (Boolean) -> Unit,
    httpPortText: String,
    onHttpPortTextChange: (String) -> Unit,
    httpsPortText: String,
    onHttpsPortTextChange: (String) -> Unit,
    snapshot: PreviewRuntimeSnapshot,
    networkEntries: List<PreviewNetworkInterfaceInfo>,
    onRefreshLanIps: () -> Unit,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onRestartServer: () -> Unit,
    onSaveAndApply: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.medium),
            verticalArrangement = Arrangement.spacedBy(spacing.medium)
        ) {
            // ── 1. 卡片头部：图标 + 标题 + 描述 + 运行状态徽章 ──
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Lan,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(spacing.small))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.server_settings_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(Res.string.server_settings_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
                    )
                }
                Spacer(Modifier.width(spacing.small))
                val statusText = if (snapshot.isRunning) {
                    stringResource(Res.string.server_settings_status_running)
                } else {
                    stringResource(Res.string.server_settings_status_stopped)
                }
                val statusColor = if (snapshot.isRunning) {
                    MaterialTheme.colorScheme.success
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
                }
                val statusBg = if (snapshot.isRunning) {
                    MaterialTheme.colorScheme.success.copy(alpha = 0.15f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)
                }
                val statusBorder = if (snapshot.isRunning) {
                    MaterialTheme.colorScheme.success.copy(alpha = 0.40f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)
                }

                Surface(
                    color = statusBg,
                    shape = AppShapes.small,
                    border = BorderStroke(0.8.dp, statusBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = if (snapshot.isRunning) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            // ── 1. 服务启动管理（手动启停/重启 + 跟随程序自启动，置于首个内容区） ──
            Column(verticalArrangement = Arrangement.spacedBy(spacing.small)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = spacing.medium)
                    ) {
                        Text(
                            text = stringResource(Res.string.server_settings_auto_start_title),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(Res.string.server_settings_auto_start_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
                        )
                    }
                    Switch(
                        checked = autoStart,
                        onCheckedChange = onAutoStartChange,
                        colors = MaterialTheme.colorScheme.appSwitchColors()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!snapshot.isRunning) {
                        AppButton(
                            onClick = onStartServer,
                            text = stringResource(Res.string.server_settings_start_btn),
                            icon = Icons.Default.PlayArrow,
                            variant = AppButtonVariant.PRIMARY,
                            tier = AppButtonTier.COMPACT
                        )
                    } else {
                        AppButton(
                            onClick = onStopServer,
                            text = stringResource(Res.string.server_settings_stop_btn),
                            icon = Icons.Default.Stop,
                            variant = AppButtonVariant.OUTLINED,
                            tier = AppButtonTier.COMPACT
                        )
                        AppButton(
                            onClick = onRestartServer,
                            text = stringResource(Res.string.server_settings_restart_btn),
                            icon = Icons.Default.RestartAlt,
                            variant = AppButtonVariant.OUTLINED,
                            tier = AppButtonTier.COMPACT
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            // ── 2. 允许局域网 / 其他网络访问开关 ──
            Column(verticalArrangement = Arrangement.spacedBy(spacing.small)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = spacing.medium)
                    ) {
                        Text(
                            text = stringResource(Res.string.server_settings_allow_lan_title),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(Res.string.server_settings_allow_lan_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
                        )
                    }
                    Switch(
                        checked = allowLan,
                        onCheckedChange = onAllowLanChange,
                        colors = MaterialTheme.colorScheme.appSwitchColors()
                    )
                }

                AnimatedVisibility(
                    visible = allowLan,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.warningContainer.copy(alpha = 0.25f),
                        shape = AppShapes.small,
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.warning.copy(alpha = 0.50f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.medium, vertical = spacing.small),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.warning,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(spacing.small))
                            Text(
                                text = stringResource(Res.string.server_settings_allow_lan_warning),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.warning
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            // ── 3. 全局端口配置 ──
            Column(verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.medium)
                ) {
                    NumberOutlinedTextField(
                        value = httpPortText,
                        onValueChange = onHttpPortTextChange,
                        label = { Text(stringResource(Res.string.server_settings_http_port)) },
                        isFloat = false,
                        minVal = 0f,
                        maxVal = 65535f,
                        modifier = Modifier.weight(1f)
                    )
                    NumberOutlinedTextField(
                        value = httpsPortText,
                        onValueChange = onHttpsPortTextChange,
                        label = { Text(stringResource(Res.string.server_settings_https_port)) },
                        isFloat = false,
                        minVal = 0f,
                        maxVal = 65535f,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = stringResource(Res.string.server_settings_port_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
                )

                if (snapshot.httpPort > 0 || snapshot.httpsPort > 0) {
                    Spacer(Modifier.height(spacing.extraSmall))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(spacing.small),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (snapshot.httpPort > 0) {
                            val httpText = if (snapshot.httpPortFallback) {
                                "HTTP: ${snapshot.httpPort} (actual port)"
                            } else {
                                "HTTP: ${snapshot.httpPort}"
                            }
                            val httpColor = if (snapshot.httpPortFallback) {
                                MaterialTheme.colorScheme.warning
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                            Surface(
                                color = httpColor.copy(alpha = 0.12f),
                                shape = AppShapes.small,
                                border = BorderStroke(0.6.dp, httpColor.copy(alpha = 0.40f))
                            ) {
                                Text(
                                    text = httpText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = httpColor,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        if (snapshot.httpsPort > 0) {
                            val httpsText = if (snapshot.httpsPortFallback) {
                                "HTTPS: ${snapshot.httpsPort} (actual port)"
                            } else {
                                "HTTPS: ${snapshot.httpsPort}"
                            }
                            val httpsColor = if (snapshot.httpsPortFallback) {
                                MaterialTheme.colorScheme.warning
                            } else {
                                MaterialTheme.colorScheme.secondary
                            }
                            Surface(
                                color = httpsColor.copy(alpha = 0.12f),
                                shape = AppShapes.small,
                                border = BorderStroke(0.6.dp, httpsColor.copy(alpha = 0.40f))
                            ) {
                                Text(
                                    text = httpsText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = httpsColor,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            // ── 4. 本机局域网 IPv4 地址列表 ──
            Column(verticalArrangement = Arrangement.spacedBy(spacing.small)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(Res.string.server_settings_lan_ips_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    AppButton(
                        onClick = onRefreshLanIps,
                        text = stringResource(Res.string.server_settings_lan_ips_refresh_btn),
                        icon = Icons.Default.Refresh,
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.OUTLINED
                    )
                }

                if (networkEntries.isEmpty()) {
                    Text(
                        text = stringResource(Res.string.server_settings_lan_ips_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.60f)
                    )
                } else {
                    val clipboardAction = rememberClipboardAction()
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        networkEntries.forEach { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(AppShapes.small)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f))
                                    .padding(horizontal = spacing.small, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = entry.ip,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (entry.interfaceName.isNotBlank()) {
                                    Spacer(Modifier.width(spacing.small))
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.40f),
                                        shape = AppShapes.small,
                                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                                        modifier = Modifier.weight(1f, fill = false)
                                    ) {
                                        Text(
                                            text = entry.interfaceName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                val copiedToast = stringResource(Res.string.server_settings_copied_url, entry.ip)
                                AppIconButton(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = stringResource(Res.string.shortcut_copy),
                                    tooltip = stringResource(Res.string.shortcut_copy),
                                    tier = AppIconButtonTier.COMPACT,
                                    onClick = {
                                        clipboardAction(entry.ip, copiedToast)
                                    }
                                )
                            }
                        }
                    }
                }

                Text(
                    text = stringResource(Res.string.server_settings_lan_firewall_tip),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            // ── 5. 底部操作栏 ──
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.small, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppButton(
                    onClick = onSaveAndApply,
                    text = stringResource(Res.string.server_settings_apply_btn),
                    variant = AppButtonVariant.PRIMARY,
                    tier = AppButtonTier.COMPACT
                )
            }
        }
    }
}
