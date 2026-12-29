package com.uiforge.ui.dialog.system.settings.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.model.cert.CertTrustProbeResult
import com.uiforge.model.cert.CertTrustStatus
import com.uiforge.model.cert.CertTrustTarget
import com.uiforge.model.cert.LocalSslCertStatus
import com.uiforge.service.cert.LocalSslCertBridge
import com.uiforge.service.cert.createLocalSslCertBridge
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.tip
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.cardBackground
import com.uiforge.utils.Toast
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 设置中心内嵌本地 SSL 证书与信任发布管理卡片 (SslCertManagerCard)。
 *
 * 核心能力：
 * 1. OpenSSL/CLI 工具链探测与一键流式自动安装；
 * 2. Root CA 与服务端叶子证书状态指纹与有效期总览；
 * 3. SAN 域名/IP 配置与局域网 IP 自动侦测填入；
 * 4. 叶子证书签发更新与 Root CA 破坏性轮换；
 * 5. 跨平台开发信任库（Windows CurrentUser / JVM cacerts / Node.js 环境变量）一键发布与回滚。
 */
@Composable
fun SslCertManagerCard(
    modifier: Modifier = Modifier,
    lanAddresses: List<String> = emptyList(),
    onCertChanged: () -> Unit = {}
) {
    val spacing = LocalAppSpacing.current
    val theme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    val bridge = remember { createLocalSslCertBridge() }
    val coroutineScope = rememberCoroutineScope()

    var status by remember { mutableStateOf<LocalSslCertStatus?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var isInstallingOpenssl by remember { mutableStateOf(false) }
    var opensslInstallLogs by remember { mutableStateOf<List<String>>(emptyList()) }
    var sanInput by remember { mutableStateOf("localhost, 127.0.0.1, ::1") }
    var selectedTargets by remember { mutableStateOf(setOf<CertTrustTarget>()) }

    var showRotateCaConfirm by remember { mutableStateOf(false) }
    var showPublishConfirm by remember { mutableStateOf(false) }
    var showRevokeConfirm by remember { mutableStateOf(false) }
    var installOpensslError by remember { mutableStateOf<String?>(null) }
    val installOpensslSuccessToast = stringResource(Res.string.ssl_cert_install_openssl_success)

    if (installOpensslError != null) {
        val errToast = stringResource(Res.string.ssl_cert_install_openssl_failed, installOpensslError.orEmpty())
        LaunchedEffect(installOpensslError) {
            Toast.show(errToast, ToastType.ERROR)
            installOpensslError = null
        }
    }

    fun refreshStatus() {
        coroutineScope.launch {
            isLoading = true
            try {
                val newStatus = bridge.probeStatus()
                status = newStatus
                if (newStatus.leafSanEntries.isNotEmpty()) {
                    sanInput = newStatus.leafSanEntries.joinToString(", ") { entry ->
                        entry.removePrefix("DNS:").removePrefix("IP:")
                    }
                }
                if (selectedTargets.isEmpty()) {
                    selectedTargets = newStatus.trustResults
                        .filter { it.status != CertTrustStatus.UNSUPPORTED }
                        .map { it.target }
                        .toSet()
                }
            } catch (e: Exception) {
                Toast.show("探测证书状态失败: ${e.message}", ToastType.ERROR)
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshStatus()
    }

    fun parseSanEntries(input: String): List<String> {
        val parsed = input.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { entry ->
                when {
                    entry.startsWith("DNS:", ignoreCase = true) || entry.startsWith("IP:", ignoreCase = true) -> entry
                    entry.matches(Regex("^[0-9]+\\.[0-9]+\\.[0-9]+\\.[0-9]+$")) -> "IP:$entry"
                    entry.contains(":") -> "IP:$entry"
                    else -> "DNS:$entry"
                }
            }
        return if (parsed.isEmpty()) LocalSslCertBridge.DEFAULT_SAN_ENTRIES else parsed
    }

    val currentStatus = status

    SettingSectionCard(
        title = stringResource(Res.string.server_settings_cert_title),
        subtitle = stringResource(Res.string.ssl_cert_dialog_desc),
        modifier = modifier,
        actions = {
            AppIconButton(
                imageVector = Icons.Default.FolderOpen,
                onClick = {
                    val res = bridge.openCertDirectory()
                    res.onFailure {
                        Toast.show(it.message ?: "无法打开证书目录", ToastType.ERROR)
                    }
                },
                tier = AppIconButtonTier.COMPACT,
                tooltip = stringResource(Res.string.ssl_cert_open_dir_btn)
            )
            AppIconButton(
                imageVector = Icons.Default.Refresh,
                onClick = { refreshStatus() },
                tier = AppIconButtonTier.COMPACT,
                tooltip = stringResource(Res.string.ssl_cert_refresh_btn)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.medium),
            verticalArrangement = Arrangement.spacedBy(spacing.medium)
        ) {
            // 不受支持环境警告
            if (currentStatus != null && !currentStatus.isSupported) {
                Surface(
                    shape = RoundedCornerShape(spacing.small),
                    color = theme.errorContainer.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, theme.error.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(spacing.medium),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = theme.error)
                        Text(
                            text = stringResource(Res.string.ssl_cert_unsupported_msg),
                            style = typography.bodySmall,
                            color = theme.onErrorContainer
                        )
                    }
                }
            }

            // 浏览器受信任说明条
            Surface(
                shape = RoundedCornerShape(spacing.small),
                color = theme.surfaceVariant.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, theme.outlineVariant.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(spacing.small),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(spacing.iconCompactSize).padding(top = 2.dp)
                    )
                    Text(
                        text = stringResource(Res.string.ssl_cert_browser_tip),
                        style = typography.labelSmall,
                        color = theme.onSurfaceVariant
                    )
                }
            }

            // 板块一：环境工具与证书状态总览
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(spacing.small))
                    .background(theme.cardBackground)
                    .border(1.dp, theme.outlineVariant.copy(alpha = 0.35f), RoundedCornerShape(spacing.small))
                    .padding(spacing.medium),
                verticalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(Res.string.ssl_cert_tools_section),
                        style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = theme.onSurface
                    )

                    // CLI 工具可用性徽章
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)) {
                        ToolAvailabilityBadge("openssl", currentStatus?.opensslAvailable == true)
                        ToolAvailabilityBadge("keytool", currentStatus?.keytoolAvailable == true)
                        ToolAvailabilityBadge("certutil", currentStatus?.certutilAvailable == true)
                    }
                }

                // 缺失 OpenSSL 强引导卡片与自动安装按钮/进度
                if (currentStatus != null && !currentStatus.opensslAvailable) {
                    Surface(
                        shape = RoundedCornerShape(spacing.extraSmall),
                        color = theme.errorContainer.copy(alpha = 0.25f),
                        border = BorderStroke(1.dp, theme.error.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(spacing.small),
                            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = theme.error,
                                    modifier = Modifier.size(spacing.iconCompactSize).padding(top = 2.dp)
                                )
                                Text(
                                    text = stringResource(Res.string.ssl_cert_missing_openssl_hint),
                                    style = typography.bodySmall,
                                    color = theme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (isInstallingOpenssl) {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(2.dp))
                                )
                            }

                            AnimatedVisibility(visible = opensslInstallLogs.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = theme.surfaceContainerLowest,
                                    border = BorderStroke(1.dp, theme.outlineVariant.copy(alpha = 0.3f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 120.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    Column(modifier = Modifier.padding(spacing.extraSmall)) {
                                        opensslInstallLogs.forEach { logLine ->
                                            Text(
                                                text = logLine,
                                                style = typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = theme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                AppButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            isInstallingOpenssl = true
                                            opensslInstallLogs = emptyList()
                                            val res = bridge.ensureEnvironment { log ->
                                                opensslInstallLogs = (opensslInstallLogs + log).takeLast(40)
                                            }
                                            res.fold(
                                                onSuccess = { updated ->
                                                    status = updated
                                                    onCertChanged()
                                                    Toast.show(installOpensslSuccessToast, ToastType.SUCCESS)
                                                    refreshStatus()
                                                },
                                                onFailure = { error ->
                                                    installOpensslError = error.message ?: "unknown"
                                                }
                                            )
                                            isInstallingOpenssl = false
                                        }
                                    },
                                    text = stringResource(Res.string.ssl_cert_btn_install_openssl),
                                    icon = Icons.Default.Security,
                                    tier = AppButtonTier.COMPACT,
                                    variant = AppButtonVariant.PRIMARY,
                                    enabled = !isLoading && !isInstallingOpenssl,
                                    isLoading = isInstallingOpenssl
                                )
                            }
                        }
                    }
                }

                // 缺失 keytool / certutil 紧凑提示
                val missingOtherComponents = remember(currentStatus) {
                    if (currentStatus == null) emptyList<String>()
                    else {
                        val list = mutableListOf<String>()
                        if (!currentStatus.keytoolAvailable) list.add("keytool")
                        if (!currentStatus.certutilAvailable) list.add("certutil")
                        list
                    }
                }
                if (missingOtherComponents.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(spacing.extraSmall),
                        color = theme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, theme.outlineVariant.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.small, vertical = spacing.extraSmall),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = theme.onSurfaceVariant,
                                modifier = Modifier.size(spacing.iconCompactSize)
                            )
                            Text(
                                text = stringResource(Res.string.ssl_cert_missing_components_hint, missingOtherComponents.joinToString(", ")),
                                style = typography.labelSmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 证书物理存储路径
                val certDirPath = currentStatus?.certDir?.ifBlank { bridge.getCertDirectoryPath() }
                    ?: bridge.getCertDirectoryPath()
                Text(
                    text = stringResource(Res.string.ssl_cert_dir_label, certDirPath),
                    style = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = theme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Root CA 与 叶子证书信息卡片
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    // Root CA 卡片
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(spacing.extraSmall),
                        color = theme.surfaceVariant.copy(alpha = 0.25f),
                        border = BorderStroke(1.dp, theme.outlineVariant.copy(alpha = 0.2f))
                    ) {
                        Column(modifier = Modifier.padding(spacing.small), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(Res.string.ssl_cert_root_ca_label),
                                style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = theme.onSurface
                            )
                            if (currentStatus?.hasRootCa == true) {
                                Text(
                                    text = currentStatus.rootCaFingerprint.orEmpty(),
                                    style = typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = theme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(Res.string.ssl_cert_expires_label, currentStatus.rootCaExpiresAt.orEmpty()),
                                    style = typography.labelSmall,
                                    color = theme.onSurfaceVariant
                                )
                            } else {
                                Text(
                                    text = stringResource(Res.string.ssl_cert_not_generated),
                                    style = typography.labelSmall,
                                    color = theme.error
                                )
                            }
                        }
                    }

                    // 叶子证书卡片
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(spacing.extraSmall),
                        color = theme.surfaceVariant.copy(alpha = 0.25f),
                        border = BorderStroke(1.dp, theme.outlineVariant.copy(alpha = 0.2f))
                    ) {
                        Column(modifier = Modifier.padding(spacing.small), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(Res.string.ssl_cert_leaf_label),
                                style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = theme.onSurface
                            )
                            if (currentStatus?.hasLeafCert == true) {
                                Text(
                                    text = stringResource(Res.string.ssl_cert_expires_label, currentStatus.leafCertExpiresAt.orEmpty()),
                                    style = typography.labelSmall,
                                    color = theme.onSurfaceVariant
                                )
                            } else {
                                Text(
                                    text = stringResource(Res.string.ssl_cert_not_generated),
                                    style = typography.labelSmall,
                                    color = theme.error
                                )
                            }
                        }
                    }
                }
            }

            // 板块二：SAN 域名与 IP 配置及签发操作
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(spacing.small))
                    .background(theme.cardBackground)
                    .border(1.dp, theme.outlineVariant.copy(alpha = 0.35f), RoundedCornerShape(spacing.small))
                    .padding(spacing.medium),
                verticalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(Res.string.ssl_cert_san_title),
                            style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = theme.onSurface
                        )
                        Text(
                            text = stringResource(Res.string.ssl_cert_san_desc),
                            style = typography.bodySmall,
                            color = theme.onSurfaceVariant
                        )
                    }

                    // 自动填入局域网 IP 按钮
                    val fillLanSanNoneText = stringResource(Res.string.server_settings_cert_fill_lan_san_none)
                    val fillLanSanDoneTemplate = stringResource(Res.string.server_settings_cert_fill_lan_san_done, -1)
                    AppButton(
                        onClick = {
                            val currentTokens = sanInput.split(",")
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                            val existingIps = currentTokens.map { token ->
                                token.removePrefix("IP:").removePrefix("DNS:").trim().lowercase()
                            }.toSet()

                            val rawLanIps = (if (lanAddresses.isNotEmpty()) lanAddresses else bridge.getLocalIpv4Addresses())
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                                .distinct()

                            val missingLanIps = rawLanIps.filter { ip -> ip.lowercase() !in existingIps }

                            if (missingLanIps.isEmpty()) {
                                Toast.show(fillLanSanNoneText, ToastType.INFO)
                            } else {
                                val appendedEntries = missingLanIps.map { "IP:$it" }
                                val newSanInput = if (currentTokens.isEmpty()) {
                                    appendedEntries.joinToString(", ")
                                } else {
                                    (currentTokens + appendedEntries).joinToString(", ")
                                }
                                sanInput = newSanInput
                                Toast.show(
                                    fillLanSanDoneTemplate.replace("-1", missingLanIps.size.toString()),
                                    ToastType.SUCCESS
                                )
                            }
                        },
                        text = stringResource(Res.string.server_settings_cert_fill_lan_san_btn),
                        icon = Icons.Default.AddLink,
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.OUTLINED,
                        tooltip = stringResource(Res.string.server_settings_cert_fill_lan_san_tip)
                    )
                }

                SelectAllOutlinedTextField(
                    value = sanInput,
                    onValueChange = { sanInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(stringResource(Res.string.ssl_cert_san_hint)) }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppButton(
                        onClick = {
                            coroutineScope.launch {
                                isLoading = true
                                val entries = parseSanEntries(sanInput)
                                val result = bridge.ensureCertificates(sanEntries = entries, rotateRootCa = false)
                                result.fold(
                                    onSuccess = { updated ->
                                        status = updated
                                        onCertChanged()
                                        Toast.show("叶子证书与密钥对已生成并就绪", ToastType.SUCCESS)
                                    },
                                    onFailure = {
                                        Toast.show("证书签发失败: ${it.message}", ToastType.ERROR)
                                    }
                                )
                                isLoading = false
                            }
                        },
                        text = stringResource(Res.string.ssl_cert_btn_generate),
                        icon = Icons.Default.VerifiedUser,
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.PRIMARY,
                        enabled = !isLoading && currentStatus?.isSupported == true,
                        isLoading = isLoading,
                        tooltip = stringResource(Res.string.ssl_cert_btn_generate_tip)
                    )

                    AppButton(
                        onClick = { showRotateCaConfirm = true },
                        text = stringResource(Res.string.ssl_cert_btn_rotate_ca),
                        icon = Icons.Default.RestartAlt,
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.DESTRUCTIVE_OUTLINED,
                        enabled = !isLoading && currentStatus?.isSupported == true,
                        tooltip = stringResource(Res.string.ssl_cert_btn_rotate_ca_tip)
                    )
                }
            }

            // 板块三：开发环境信任库发布与吊销
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(spacing.small))
                    .background(theme.cardBackground)
                    .border(1.dp, theme.outlineVariant.copy(alpha = 0.35f), RoundedCornerShape(spacing.small))
                    .padding(spacing.medium),
                verticalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Text(
                    text = stringResource(Res.string.ssl_cert_trust_section),
                    style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = theme.onSurface
                )

                val results = currentStatus?.trustResults.orEmpty()
                if (results.isEmpty()) {
                    Text(
                        text = stringResource(Res.string.ssl_cert_not_generated),
                        style = typography.bodySmall,
                        color = theme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)) {
                        results.forEach { item ->
                            TrustTargetRow(
                                item = item,
                                isSelected = item.target in selectedTargets,
                                onToggle = { isChecked ->
                                    selectedTargets = if (isChecked) {
                                        selectedTargets + item.target
                                    } else {
                                        selectedTargets - item.target
                                    }
                                }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = spacing.extraSmall),
                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    AppButton(
                        onClick = { showPublishConfirm = true },
                        text = stringResource(Res.string.ssl_cert_trust_publish_btn),
                        icon = Icons.Default.Check,
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.PRIMARY,
                        enabled = !isLoading && selectedTargets.isNotEmpty() && currentStatus?.hasRootCa == true,
                        isLoading = isLoading
                    )

                    AppButton(
                        onClick = { showRevokeConfirm = true },
                        text = stringResource(Res.string.ssl_cert_trust_revoke_btn),
                        icon = Icons.Default.Close,
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.DESTRUCTIVE_OUTLINED,
                        enabled = !isLoading && selectedTargets.isNotEmpty()
                    )
                }
            }
        }
    }

    // 二次确认弹窗：轮换 Root CA
    if (showRotateCaConfirm) {
        AppConfirmDialog(
            title = stringResource(Res.string.ssl_cert_confirm_rotate_title),
            message = stringResource(Res.string.ssl_cert_confirm_rotate_msg),
            confirmText = stringResource(Res.string.ssl_cert_btn_rotate_ca),
            isDestructive = true,
            onConfirm = {
                showRotateCaConfirm = false
                coroutineScope.launch {
                    isLoading = true
                    val entries = parseSanEntries(sanInput)
                    val result = bridge.ensureCertificates(sanEntries = entries, rotateRootCa = true)
                    result.fold(
                        onSuccess = { updated ->
                            status = updated
                            onCertChanged()
                            Toast.show("Root CA 轮换完成，请重新发布信任库", ToastType.SUCCESS)
                        },
                        onFailure = {
                            Toast.show("轮换失败: ${it.message}", ToastType.ERROR)
                        }
                    )
                    isLoading = false
                }
            },
            onDismiss = { showRotateCaConfirm = false }
        )
    }

    // 二次确认弹窗：发布信任库
    if (showPublishConfirm) {
        val targetsDesc = selectedTargets.joinToString(", ") { target ->
            currentStatus?.trustResults?.find { it.target == target }?.displayName ?: target.name
        }
        AppConfirmDialog(
            title = stringResource(Res.string.ssl_cert_confirm_publish_title),
            message = stringResource(Res.string.ssl_cert_confirm_publish_msg, targetsDesc),
            confirmText = stringResource(Res.string.ssl_cert_trust_publish_btn),
            isDestructive = false,
            onConfirm = {
                showPublishConfirm = false
                coroutineScope.launch {
                    isLoading = true
                    val result = bridge.publishTrust(selectedTargets)
                    result.fold(
                        onSuccess = {
                            Toast.show("信任库发布完成", ToastType.SUCCESS)
                            refreshStatus()
                            onCertChanged()
                        },
                        onFailure = {
                            Toast.show("部分或全部信任库发布失败: ${it.message}", ToastType.ERROR)
                            refreshStatus()
                            onCertChanged()
                        }
                    )
                }
            },
            onDismiss = { showPublishConfirm = false }
        )
    }

    // 二次确认弹窗：回滚信任库
    if (showRevokeConfirm) {
        val targetsDesc = selectedTargets.joinToString(", ") { target ->
            currentStatus?.trustResults?.find { it.target == target }?.displayName ?: target.name
        }
        AppConfirmDialog(
            title = stringResource(Res.string.ssl_cert_confirm_revoke_title),
            message = stringResource(Res.string.ssl_cert_confirm_revoke_msg, targetsDesc),
            confirmText = stringResource(Res.string.ssl_cert_trust_revoke_btn),
            isDestructive = true,
            onConfirm = {
                showRevokeConfirm = false
                coroutineScope.launch {
                    isLoading = true
                    val result = bridge.revokeTrust(selectedTargets)
                    result.fold(
                        onSuccess = {
                            Toast.show("所选信任库已回滚", ToastType.SUCCESS)
                            refreshStatus()
                            onCertChanged()
                        },
                        onFailure = {
                            Toast.show("回滚失败: ${it.message}", ToastType.ERROR)
                            refreshStatus()
                            onCertChanged()
                        }
                    )
                }
            },
            onDismiss = { showRevokeConfirm = false }
        )
    }
}

/**
 * CLI 工具可用性状态徽章
 */
@Composable
private fun ToolAvailabilityBadge(
    name: String,
    available: Boolean,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val theme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    val bgColor = if (available) theme.primaryContainer.copy(alpha = 0.5f) else theme.surfaceVariant.copy(alpha = 0.5f)
    val contentColor = if (available) theme.primary else theme.onSurfaceVariant.copy(alpha = 0.6f)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(spacing.extraSmall),
        color = bgColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.extraSmall, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = if (available) Icons.Default.Check else Icons.Default.Close,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(10.dp)
            )
            Text(
                text = name,
                style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = contentColor
            )
        }
    }
}

/**
 * 信任库发布目标单项行
 */
@Composable
private fun TrustTargetRow(
    item: CertTrustProbeResult,
    isSelected: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val theme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    val isEnabled = item.status != CertTrustStatus.UNSUPPORTED

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(spacing.extraSmall))
            .clickable(enabled = isEnabled) { onToggle(!isSelected) },
        color = if (isSelected) theme.primaryContainer.copy(alpha = 0.15f) else theme.surfaceVariant.copy(alpha = 0.2f),
        border = BorderStroke(
            1.dp,
            if (isSelected) theme.primary.copy(alpha = 0.35f) else theme.outlineVariant.copy(alpha = 0.2f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
            ) {
                Checkbox(
                    checked = isSelected && isEnabled,
                    onCheckedChange = if (isEnabled) onToggle else null,
                    enabled = isEnabled,
                    colors = CheckboxDefaults.colors(
                        checkedColor = theme.primary,
                        uncheckedColor = theme.outline
                    )
                )

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.displayName,
                        style = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isEnabled) theme.onSurface else theme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                    if (item.path.isNotBlank()) {
                        Text(
                            text = item.path,
                            style = typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = theme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!item.detail.isNullOrBlank()) {
                        Text(
                            text = item.detail,
                            style = typography.labelSmall,
                            color = theme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 状态徽章
            TrustStatusBadge(status = item.status)
        }
    }
}

/**
 * 信任状态徽章
 */
@Composable
private fun TrustStatusBadge(
    status: CertTrustStatus,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val theme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    val (labelRes, bgColor, textColor) = when (status) {
        CertTrustStatus.TRUSTED -> Triple(Res.string.ssl_cert_status_trusted, theme.primaryContainer.copy(alpha = 0.6f), theme.onPrimaryContainer)
        CertTrustStatus.MISSING -> Triple(Res.string.ssl_cert_status_missing, theme.surfaceVariant.copy(alpha = 0.6f), theme.onSurfaceVariant)
        CertTrustStatus.MISMATCH -> Triple(Res.string.ssl_cert_status_mismatch, theme.errorContainer.copy(alpha = 0.6f), theme.error)
        CertTrustStatus.UPDATED -> Triple(Res.string.ssl_cert_status_updated, theme.primaryContainer.copy(alpha = 0.6f), theme.onPrimaryContainer)
        CertTrustStatus.REVOKED -> Triple(Res.string.ssl_cert_status_revoked, theme.surfaceVariant.copy(alpha = 0.6f), theme.onSurfaceVariant)
        CertTrustStatus.SKIPPED -> Triple(Res.string.ssl_cert_status_skipped, theme.surfaceVariant.copy(alpha = 0.4f), theme.onSurfaceVariant)
        CertTrustStatus.FAILED -> Triple(Res.string.ssl_cert_status_failed, theme.errorContainer.copy(alpha = 0.7f), theme.error)
        CertTrustStatus.UNSUPPORTED -> Triple(Res.string.ssl_cert_status_unsupported, theme.surfaceVariant.copy(alpha = 0.3f), theme.onSurfaceVariant.copy(alpha = 0.5f))
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(spacing.extraSmall),
        color = bgColor,
        border = BorderStroke(1.dp, textColor.copy(alpha = 0.25f))
    ) {
        Text(
            text = stringResource(labelRes),
            style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = textColor,
            modifier = Modifier.padding(horizontal = spacing.small, vertical = 2.dp)
        )
    }
}
