package com.uiforge.ui.dialog.system.settings.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import uiforge.composeapp.generated.resources.*
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.Toast
import org.jetbrains.compose.resources.stringResource

/**
 * 跨设备网络访问方案指引卡片组件 (CrossNetworkAccessGuideCard)。
 *
 * 覆盖：
 * 1. 方式一：局域网分发根证书（推荐）说明、安全红线警示条、只读 root-ca.pem 路径与快捷操作、局域网访问示例；
 * 2. 方式二：虚拟专网 / 异地组网方案说明；
 * 3. 方式三：公网反向代理 / 内网穿透方案说明。
 */
@Composable
fun CrossNetworkAccessGuideCard(
    rootCaPemPath: String,
    lanAddresses: List<String>,
    activeHttpPort: Int,
    activeHttpsPort: Int,
    onOpenCertDirectory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val clipboardAction = rememberClipboardAction()
    val caPathCopiedToast = stringResource(Res.string.server_settings_guide_ca_path_copied)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // ── 卡片头部 ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.50f))
                    .padding(horizontal = spacing.medium, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Public,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(spacing.small))
                Text(
                    text = stringResource(Res.string.server_settings_guide_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.medium),
                verticalArrangement = Arrangement.spacedBy(spacing.medium)
            ) {
                // ── 方式一：局域网分发根证书（推荐） ──
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    Text(
                        text = stringResource(Res.string.server_settings_guide_ca_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(Res.string.server_settings_guide_ca_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // 安全红线警示条
                    Surface(
                        shape = AppShapes.small,
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.40f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.medium, vertical = spacing.small),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.small)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(Res.string.server_settings_guide_ca_warning),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }

                    // CA 路径只读展示条与操作按钮
                    if (rootCaPemPath.isNotBlank()) {
                        Surface(
                            shape = AppShapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.50f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = spacing.medium, vertical = spacing.small),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = rootCaPemPath,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(spacing.small),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppButton(
                                onClick = {
                                    clipboardAction(rootCaPemPath)
                                    Toast.show(caPathCopiedToast, ToastType.SUCCESS)
                                },
                                text = stringResource(Res.string.server_settings_guide_copy_ca_path),
                                icon = Icons.Default.ContentCopy,
                                tier = AppButtonTier.COMPACT,
                                variant = AppButtonVariant.OUTLINED,
                                tooltip = stringResource(Res.string.server_settings_guide_copy_ca_path)
                            )
                            AppButton(
                                onClick = onOpenCertDirectory,
                                text = stringResource(Res.string.ssl_cert_open_dir_btn),
                                icon = Icons.Default.FolderOpen,
                                tier = AppButtonTier.COMPACT,
                                variant = AppButtonVariant.OUTLINED,
                                tooltip = stringResource(Res.string.ssl_cert_open_dir_btn)
                            )
                        }
                    }

                    // 局域网访问示例展示
                    val primaryLanIp = lanAddresses.firstOrNull { it.isNotBlank() }
                    if (primaryLanIp != null && (activeHttpPort > 0 || activeHttpsPort > 0)) {
                        val sampleUrls = buildList {
                            if (activeHttpsPort > 0) {
                                add("https://$primaryLanIp:$activeHttpsPort/")
                            }
                            if (activeHttpPort > 0) {
                                add("http://$primaryLanIp:$activeHttpPort/")
                            }
                        }
                        if (sampleUrls.isNotEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(top = spacing.extraSmall),
                                verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                            ) {
                                sampleUrls.forEach { sampleUrl ->
                                    val copySampleTip = stringResource(Res.string.server_settings_copied_url, sampleUrl)
                                    Surface(
                                        shape = AppShapes.small,
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f),
                                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = spacing.medium, vertical = spacing.extraSmall),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = sampleUrl,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(spacing.small))
                                            AppIconButton(
                                                onClick = {
                                                    clipboardAction(sampleUrl)
                                                    Toast.show(copySampleTip, ToastType.SUCCESS)
                                                },
                                                imageVector = Icons.Default.ContentCopy,
                                                tooltip = copySampleTip,
                                                modifier = Modifier.tip(copySampleTip),
                                                tier = AppIconButtonTier.COMPACT,
                                                variant = AppIconButtonVariant.GHOST
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                // ── 方式二：虚拟专网 / 异地组网 ──
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                ) {
                    Text(
                        text = stringResource(Res.string.server_settings_guide_vpn_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(Res.string.server_settings_guide_vpn_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                // ── 方式三：公网反向代理 / 内网穿透 ──
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                ) {
                    Text(
                        text = stringResource(Res.string.server_settings_guide_proxy_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(Res.string.server_settings_guide_proxy_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
