package com.uiforge.ui.dialog.system.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uiforge.composeapp.generated.resources.*
import com.uiforge.ProjectConfig
import com.uiforge.isDevMode
import com.uiforge.model.app.*
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.DropdownInputField
import com.uiforge.ui.dialog.system.settings.component.SettingItemRow
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.theme.success
import com.uiforge.utils.ChunkStatus
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** 字节数人性化格式，供 IDM 下载监控行展示 */
private fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "${((bytes * 10L) / 1073741824L) / 10.0} GB"
    bytes >= 1L shl 20 -> "${((bytes * 10L) / 1048576L) / 10.0} MB"
    bytes >= 1L shl 10 -> "${((bytes * 10L) / 1024L) / 10.0} KB"
    else -> "$bytes B"
}

/**
 * “关于”设置区块 (工业流线风格重塑版)。
 *
 * 覆盖：软件 Logo 徽章、版本信息、DevMode 本地调试特权说明、生产环境升级检测中心、
 * IDM 式多连接分块并行下载监控网格、软件功能定位长卡片与版权信息。
 */
@Composable
fun AboutSection(
    updateViewModel: com.uiforge.viewmodel.AppUpdateViewModel,
    updateCheckIntervalMinutes: Int = 10,
    onUpdateCheckIntervalChange: (Int) -> Unit = {},
    onRerunOnboarding: (() -> Unit)? = null
) {
    val statusState by updateViewModel.status.collectAsState()
    val spacing = LocalAppSpacing.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.medium)
    ) {
        // ── 1. 软件核心标识 Bento 卡片 ──
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(spacing.large),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 真实应用图标容器
                Surface(
                    modifier = Modifier.size(56.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                ) {
                    Image(
                        painter = painterResource(Res.drawable.app_icon),
                        contentDescription = stringResource(Res.string.app_name),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(Modifier.height(spacing.small))

                Text(
                    text = stringResource(Res.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(4.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = stringResource(Res.string.about_version, ProjectConfig.VERSION),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium
                    )
                    if (isDevMode) {
                        Spacer(Modifier.width(spacing.small))
                        Surface(
                            shape = AppShapes.small,
                            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = stringResource(Res.string.update_dev_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        // ── 2. 更新检测中心 ──
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.20f),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(spacing.medium),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (val status = statusState) {
                    is UpdateStatus.DevMode -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Code,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                            Spacer(Modifier.width(spacing.extraSmall))
                            Text(
                                text = stringResource(Res.string.update_dev_mode_title),
                                color = MaterialTheme.colorScheme.tertiary,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = stringResource(Res.string.update_dev_mode_desc),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(vertical = spacing.extraSmall)
                        )
                        Spacer(Modifier.height(spacing.extraSmall))
                        AppButton(
                            text = stringResource(Res.string.update_force_check_action),
                            icon = Icons.Default.Refresh,
                            tier = AppButtonTier.COMPACT,
                            variant = AppButtonVariant.TONAL,
                            onClick = { updateViewModel.checkForUpdates(isManual = true, force = true) }
                        )
                    }

                    is UpdateStatus.Idle -> {
                        if (isDevMode) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Code,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.tertiary
                                )
                                Spacer(Modifier.width(spacing.extraSmall))
                                Text(
                                    text = stringResource(Res.string.update_dev_mode_title),
                                    color = MaterialTheme.colorScheme.tertiary,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = stringResource(Res.string.update_dev_mode_desc),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(vertical = spacing.extraSmall)
                            )
                            Spacer(Modifier.height(spacing.extraSmall))
                            AppButton(
                                text = stringResource(Res.string.update_force_check_action),
                                icon = Icons.Default.Refresh,
                                tier = AppButtonTier.COMPACT,
                                variant = AppButtonVariant.TONAL,
                                onClick = { updateViewModel.checkForUpdates(isManual = true, force = true) }
                            )
                        } else {
                            AppButton(
                                text = stringResource(Res.string.update_check_action),
                                icon = Icons.Default.SystemUpdateAlt,
                                tier = AppButtonTier.STANDARD,
                                variant = AppButtonVariant.PRIMARY,
                                onClick = updateViewModel::checkForUpdates
                            )
                        }
                    }

                    is UpdateStatus.Checking -> {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        Text(
                            text = stringResource(Res.string.update_checking),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = spacing.small)
                        )
                    }

                    is UpdateStatus.Available -> {
                        Text(
                            text = stringResource(Res.string.update_available_title, status.info.version),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = status.info.releaseNotes,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = spacing.small)
                        )
                        AppButton(
                            text = stringResource(Res.string.update_action_now),
                            tier = AppButtonTier.STANDARD,
                            variant = AppButtonVariant.PRIMARY,
                            onClick = { updateViewModel.performUpdate(status.info) }
                        )
                    }

                    is UpdateStatus.Downloading -> {
                        LinearProgressIndicator(
                            progress = { status.progress },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape)
                        )
                        Text(
                            text = stringResource(Res.string.update_downloading, (status.progress * 100).toInt()),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = spacing.small)
                        )
                        // IDM 式分块下载明细
                        val snapshot = status.snapshot
                        if (snapshot != null && snapshot.totalBytes > 0) {
                            Text(
                                text = stringResource(
                                    Res.string.update_dl_stats,
                                    formatBytes(snapshot.downloadedBytes),
                                    formatBytes(snapshot.totalBytes),
                                    formatBytes(snapshot.speedBps),
                                    snapshot.activeConnections,
                                    snapshot.chunks.size
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = spacing.extraSmall)
                            )
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(top = spacing.extraSmall),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                snapshot.chunks.forEach { chunk ->
                                    val chunkProgress = if (chunk.totalBytes > 0) {
                                        (chunk.downloadedBytes.toFloat() / chunk.totalBytes).coerceIn(0f, 1f)
                                    } else 0f
                                    val barColor = when (chunk.status) {
                                        ChunkStatus.ACTIVE -> MaterialTheme.colorScheme.onSurface
                                        ChunkStatus.DONE -> MaterialTheme.colorScheme.success
                                        ChunkStatus.SKIPPED -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                        ChunkStatus.PENDING -> MaterialTheme.colorScheme.outlineVariant
                                    }
                                    LinearProgressIndicator(
                                        progress = { chunkProgress },
                                        modifier = Modifier.fillMaxWidth().height(3.dp),
                                        color = barColor,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    is UpdateStatus.ReadyToInstall -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = MaterialTheme.colorScheme.onSurface,
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = stringResource(Res.string.update_preparing),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = spacing.small)
                        )
                    }

                    is UpdateStatus.UpToDate -> {
                        Text(
                            text = stringResource(Res.string.update_latest),
                            color = MaterialTheme.colorScheme.success,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(spacing.extraSmall))
                        AppButton(
                            text = stringResource(Res.string.update_check_action),
                            tier = AppButtonTier.COMPACT,
                            variant = AppButtonVariant.GHOST,
                            onClick = updateViewModel::checkForUpdates
                        )
                    }

                    is UpdateStatus.Error -> {
                        Text(text = status.message, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(spacing.small))
                        AppButton(
                            text = stringResource(Res.string.update_check_action),
                            tier = AppButtonTier.COMPACT,
                            variant = AppButtonVariant.TONAL,
                            onClick = updateViewModel::checkForUpdates
                        )
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.fillMaxWidth().padding(vertical = spacing.small),
                    thickness = 0.8.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )

                val intervalOptions = remember { listOf(0, 5, 10, 15, 30, 60, 120, 360, 720, 1440) }
                val optionLabels = intervalOptions.associateWith { m ->
                    when {
                        m <= 0 -> stringResource(Res.string.update_check_interval_option_never)
                        m % 60 == 0 -> stringResource(Res.string.update_check_interval_option_hours, m / 60, m)
                        else -> stringResource(Res.string.update_check_interval_option_minutes, m)
                    }
                }
                val currentFormattedLabel = when {
                    updateCheckIntervalMinutes <= 0 -> stringResource(Res.string.update_check_interval_option_never)
                    updateCheckIntervalMinutes % 60 == 0 -> stringResource(
                        Res.string.update_check_interval_option_hours,
                        updateCheckIntervalMinutes / 60,
                        updateCheckIntervalMinutes
                    )
                    else -> stringResource(Res.string.update_check_interval_option_minutes, updateCheckIntervalMinutes)
                }
                var textBuffer by remember { mutableStateOf<String?>(null) }
                val displayValue = textBuffer ?: currentFormattedLabel

                SettingItemRow(
                    title = stringResource(Res.string.update_check_interval_title),
                    subtitle = stringResource(Res.string.update_check_interval_desc),
                    showBottomDivider = false
                ) {
                    DropdownInputField<Int>(
                        value = displayValue,
                        onValueChange = { input ->
                            val digits = input.filter { it.isDigit() }
                            textBuffer = digits
                            if (digits.isNotEmpty()) {
                                digits.toIntOrNull()?.let { num ->
                                    val clamped = num.coerceIn(0, 1440)
                                    onUpdateCheckIntervalChange(clamped)
                                }
                            }
                        },
                        readOnly = false,
                        items = intervalOptions,
                        itemLabel = { m ->
                            optionLabels[m] ?: if (m == updateCheckIntervalMinutes) currentFormattedLabel else "$m"
                        },
                        isSelected = { it == updateCheckIntervalMinutes },
                        onItemSelected = { selected ->
                            textBuffer = null
                            val clamped = selected.coerceIn(0, 1440)
                            onUpdateCheckIntervalChange(clamped)
                        },
                        placeholder = stringResource(Res.string.update_check_interval_placeholder),
                        modifier = Modifier
                            .widthIn(min = 160.dp, max = 220.dp)
                            .onFocusChanged { focusState ->
                                if (!focusState.isFocused) {
                                    textBuffer = null
                                }
                            }
                    )
                }
            }
        }

        // ── 3. 重新运行首次启动引导向导 ──
        if (onRerunOnboarding != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = AppShapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.20f),
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.medium),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = spacing.medium)
                    ) {
                        Text(
                            text = stringResource(Res.string.onboarding_rerun_button),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(Res.string.onboarding_rerun_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    AppButton(
                        text = stringResource(Res.string.onboarding_rerun_button),
                        icon = Icons.Default.RestartAlt,
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.TONAL,
                        onClick = onRerunOnboarding
                    )
                }
            }
        }

        // ── 4. 软件定位说明长卡片与版权 ──
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
        ) {
            Column(modifier = Modifier.padding(spacing.medium)) {
                Text(
                    text = stringResource(Res.string.about_description),
                    style = MaterialTheme.typography.bodySmall,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(spacing.small))
                Text(
                    text = "© 2026 UIForge Team. 保留所有权利。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        }
    }
}
