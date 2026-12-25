package com.uiforge.ui.uistudio.dialog.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.uiforge.model.cert.CertTrustStatus
import com.uiforge.model.cert.LocalSslCertStatus
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.cardBackground
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 项目配置弹窗中的「预览协议与 HTTPS 证书」配置区块 (PreviewHttpsConfigSection)。
 *
 * 核心能力：
 * 1. 切换内置预览服务器 HTTP / HTTPS 传输协议；
 * 2. 状态徽章直观反馈当前证书就绪度与信任库导入状态；
 * 3. 一键打开本地 SSL 证书管理与信任发布对话框。
 */
@Composable
fun PreviewHttpsConfigSection(
    useHttps: Boolean,
    onUseHttpsChange: (Boolean) -> Unit,
    certStatus: LocalSslCertStatus?,
    onOpenCertDialog: () -> Unit,
    previewPort: Int,
    onPreviewPortChange: (Int) -> Unit,
    previewHttpsPort: Int,
    onPreviewHttpsPortChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val theme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val cardShape = RoundedCornerShape(spacing.small)
    val badgeShape = RoundedCornerShape(spacing.extraSmall)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(theme.cardBackground)
            .border(1.dp, theme.outlineVariant.copy(alpha = 0.35f), cardShape)
            .padding(spacing.medium),
        verticalArrangement = Arrangement.spacedBy(spacing.small)
    ) {
        // 顶部标题行与证书管理按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Icon(
                    imageVector = if (useHttps) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = null,
                    tint = if (useHttps) theme.primary else theme.onSurface,
                    modifier = Modifier.size(spacing.iconStandardSize)
                )
                Column(verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)) {
                    Text(
                        text = stringResource(Res.string.project_config_preview_https_title),
                        style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = theme.onSurface
                    )
                    Text(
                        text = stringResource(Res.string.project_config_preview_https_desc),
                        style = typography.bodySmall,
                        color = theme.onSurfaceVariant
                    )
                }
            }

            AppButton(
                onClick = onOpenCertDialog,
                text = stringResource(Res.string.project_config_preview_https_manage_btn),
                icon = Icons.Default.Security,
                tier = AppButtonTier.COMPACT,
                variant = AppButtonVariant.OUTLINED,
                tooltip = stringResource(Res.string.project_config_preview_https_manage_tip)
            )
        }

        // 下方行：HTTPS 启用开关与证书状态徽章
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Switch(
                    checked = useHttps,
                    onCheckedChange = onUseHttpsChange,
                    modifier = Modifier.tip(stringResource(Res.string.project_config_preview_https_toggle_tip))
                )
                Text(
                    text = stringResource(Res.string.project_config_preview_https_toggle),
                    style = typography.bodyMedium,
                    color = theme.onSurface
                )
            }

            // 证书状态徽章
            val (badgeText, badgeBgColor, badgeTextColor) = when {
                certStatus != null && certStatus.hasLeafCert && certStatus.trustResults.any { it.status == CertTrustStatus.TRUSTED } -> {
                    Triple(
                        stringResource(Res.string.project_config_preview_https_status_trusted),
                        theme.primaryContainer.copy(alpha = 0.6f),
                        theme.onPrimaryContainer
                    )
                }
                certStatus != null && certStatus.hasLeafCert -> {
                    Triple(
                        stringResource(Res.string.project_config_preview_https_status_ready),
                        theme.secondaryContainer.copy(alpha = 0.6f),
                        theme.onSecondaryContainer
                    )
                }
                else -> {
                    Triple(
                        stringResource(Res.string.project_config_preview_https_status_missing),
                        theme.surfaceVariant.copy(alpha = 0.6f),
                        theme.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = badgeShape,
                color = badgeBgColor,
                border = androidx.compose.foundation.BorderStroke(1.dp, badgeTextColor.copy(alpha = 0.2f))
            ) {
                Text(
                    text = badgeText,
                    style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = badgeTextColor,
                    modifier = Modifier.padding(horizontal = spacing.small, vertical = spacing.extraSmall)
                )
            }
        }

        // 紧凑的端口设置 Row：始终展示 HTTP 服务端口，启用 HTTPS 时在右侧展示 HTTPS 服务端口
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.small)
        ) {
            // HTTP 服务端口输入
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Text(
                    text = stringResource(Res.string.project_config_preview_http_port_label),
                    style = typography.bodySmall,
                    color = theme.onSurface
                )
                SelectAllOutlinedTextField(
                    value = if (previewPort > 0) previewPort.toString() else "",
                    onValueChange = { input ->
                        val digits = input.filter { it.isDigit() }.take(5)
                        if (digits.isEmpty()) {
                            onPreviewPortChange(0)
                        } else {
                            val parsed = digits.toIntOrNull() ?: 0
                            onPreviewPortChange(parsed.coerceAtMost(65535))
                        }
                    },
                    placeholder = {
                        Text(
                            text = stringResource(Res.string.project_config_preview_port_placeholder),
                            style = typography.bodySmall
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier
                        .weight(1f)
                        .tip(stringResource(Res.string.project_config_preview_port_tip))
                )
            }

            if (useHttps) {
                // HTTPS 服务端口输入
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    Text(
                        text = stringResource(Res.string.project_config_preview_https_port_label),
                        style = typography.bodySmall,
                        color = theme.onSurface
                    )
                    SelectAllOutlinedTextField(
                        value = if (previewHttpsPort > 0) previewHttpsPort.toString() else "",
                        onValueChange = { input ->
                            val digits = input.filter { it.isDigit() }.take(5)
                            if (digits.isEmpty()) {
                                onPreviewHttpsPortChange(0)
                            } else {
                                val parsed = digits.toIntOrNull() ?: 0
                                onPreviewHttpsPortChange(parsed.coerceAtMost(65535))
                            }
                        },
                        placeholder = {
                            Text(
                                text = stringResource(Res.string.project_config_preview_port_placeholder),
                                style = typography.bodySmall
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier
                            .weight(1f)
                            .tip(stringResource(Res.string.project_config_preview_port_tip))
                    )
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}
