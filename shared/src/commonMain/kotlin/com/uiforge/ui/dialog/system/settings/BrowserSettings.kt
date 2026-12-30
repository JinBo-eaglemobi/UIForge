package com.uiforge.ui.dialog.system.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.model.export.EmbeddedPreviewPresentation
import com.uiforge.model.export.PreviewBrowserMode
import com.uiforge.service.game.createEmbeddedPreviewBridge
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.NumberOutlinedTextField
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.appSwitchColors
import com.uiforge.ui.uistudio.dialog.component.PreviewBrowserConfigSection
import com.uiforge.utils.Toast
import com.uiforge.viewmodel.AppSettingsViewModel
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 内置浏览器设置面板 (BrowserSettings)。
 *
 * 聚合管理运行预览浏览器偏好、多标签页生命周期与内存回收策略，以及 AI / MCP 远程调试 (CDP) 端口与开关。
 *
 * @param settingsViewModel 设置中心业务视图模型，负责浏览器配置持久化
 * @param modifier 外部排版修饰符
 */
@Composable
fun BrowserSettings(
    settingsViewModel: AppSettingsViewModel,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val embeddedPreviewBridge = remember { createEmbeddedPreviewBridge() }
    val copyAction = rememberClipboardAction()

    var previewBrowserMode by remember { mutableStateOf(PreviewBrowserMode.EXTERNAL) }
    var embeddedPreviewPresentation by remember { mutableStateOf(EmbeddedPreviewPresentation.WINDOW) }
    val isEmbeddedKernelReady = remember(previewBrowserMode) { embeddedPreviewBridge.isKernelReady() }

    var destroyOnTabSwitch by remember { mutableStateOf(false) }
    var cdpEnabled by remember { mutableStateOf(true) }
    var cdpPortText by remember { mutableStateOf("19222") }

    val cdpCopySuccessToast = stringResource(Res.string.browser_settings_cdp_copy_success)
    val cdpSaveSuccessToast = stringResource(Res.string.browser_settings_cdp_save_success)
    val cdpPortInvalidToast = stringResource(Res.string.browser_settings_cdp_port_invalid)
    val cdpRestartHintText = stringResource(Res.string.browser_settings_cdp_restart_hint)

    LaunchedEffect(Unit) {
        previewBrowserMode = settingsViewModel.loadPreviewBrowserMode()
        embeddedPreviewPresentation = settingsViewModel.loadEmbeddedPreviewPresentation()
        destroyOnTabSwitch = settingsViewModel.loadBrowserDestroyOnTabSwitch()
        cdpEnabled = settingsViewModel.loadBrowserCdpEnabled()
        cdpPortText = settingsViewModel.loadBrowserCdpPort().toString()
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val scrollState = rememberScrollState()
        val hasBoundedHeight = maxHeight < Dp.Infinity

        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (hasBoundedHeight) Modifier.verticalScroll(scrollState) else Modifier)
                .padding(end = if (hasBoundedHeight) spacing.small else 0.dp),
            verticalArrangement = Arrangement.spacedBy(spacing.medium)
        ) {
            // 1. 运行预览浏览器偏好（外置系统浏览器 / 内置 Chromium + 独立窗口 / 页面浮层）
            PreviewBrowserConfigSection(
                browserMode = previewBrowserMode,
                onBrowserModeChange = { mode ->
                    previewBrowserMode = mode
                    settingsViewModel.savePreviewBrowserMode(mode)
                },
                presentation = embeddedPreviewPresentation,
                onPresentationChange = { presentation ->
                    embeddedPreviewPresentation = presentation
                    settingsViewModel.saveEmbeddedPreviewPresentation(presentation)
                },
                isKernelReady = isEmbeddedKernelReady
            )

            // 2. 标签页生命周期卡片
            Surface(
                modifier = Modifier.fillMaxWidth(),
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
                    // 卡片头部
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Layers,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(spacing.iconLargeSize)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(Res.string.browser_settings_tab_lifecycle_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(Res.string.browser_settings_tab_lifecycle_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
                            )
                        }
                    }

                    // 切换标签页销毁开关
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = spacing.medium)
                        ) {
                            Text(
                                text = stringResource(Res.string.browser_settings_destroy_on_tab_switch_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(Res.string.browser_settings_destroy_on_tab_switch_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = destroyOnTabSwitch,
                            onCheckedChange = { checked ->
                                destroyOnTabSwitch = checked
                                settingsViewModel.saveBrowserDestroyOnTabSwitch(checked)
                            },
                            colors = MaterialTheme.colorScheme.appSwitchColors()
                        )
                    }

                    // 补充说明
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(spacing.extraSmall)
                            )
                            .padding(spacing.small),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(spacing.iconCompactSize)
                        )
                        Text(
                            text = stringResource(Res.string.browser_settings_tab_close_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 3. AI / MCP 远程调试 (CDP) 卡片
            Surface(
                modifier = Modifier.fillMaxWidth(),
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
                    // 卡片头部
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Terminal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(spacing.iconLargeSize)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(Res.string.browser_settings_cdp_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(Res.string.browser_settings_cdp_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
                            )
                        }
                    }

                    // 启用 CDP 远程调试开关
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = spacing.medium)
                        ) {
                            Text(
                                text = stringResource(Res.string.browser_settings_cdp_enable_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(Res.string.browser_settings_cdp_enable_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = cdpEnabled,
                            onCheckedChange = { checked ->
                                cdpEnabled = checked
                                settingsViewModel.saveBrowserCdpEnabled(checked)
                                Toast.show(cdpRestartHintText, ToastType.INFO)
                            },
                            colors = MaterialTheme.colorScheme.appSwitchColors()
                        )
                    }

                    // CDP 端口输入与保存按钮
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                        NumberOutlinedTextField(
                            value = cdpPortText,
                            onValueChange = { cdpPortText = it },
                            label = { Text(stringResource(Res.string.browser_settings_cdp_port_label)) },
                            isFloat = false,
                            minVal = 1f,
                            maxVal = 65535f,
                            modifier = Modifier.weight(1f)
                        )

                        AppButton(
                            text = stringResource(Res.string.browser_settings_cdp_save_button),
                            tier = AppButtonTier.STANDARD,
                            variant = AppButtonVariant.PRIMARY,
                            tooltip = stringResource(Res.string.browser_settings_cdp_save_button),
                            onClick = {
                                val port = cdpPortText.trim().toIntOrNull()
                                if (port != null && port in 1..65535) {
                                    settingsViewModel.saveBrowserCdpPort(port)
                                    Toast.show(cdpSaveSuccessToast, ToastType.SUCCESS)
                                } else {
                                    Toast.show(cdpPortInvalidToast, ToastType.ERROR)
                                }
                            }
                        )
                    }

                    // 一键复制连接地址
                    val effectivePort = cdpPortText.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 19222
                    val endpointUrl = "http://127.0.0.1:$effectivePort"

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(spacing.extraSmall)
                            )
                            .padding(horizontal = spacing.medium, vertical = spacing.small),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = spacing.small)
                        ) {
                            Text(
                                text = stringResource(Res.string.browser_settings_cdp_endpoint_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = endpointUrl,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        AppButton(
                            text = stringResource(Res.string.browser_settings_cdp_copy_button),
                            icon = Icons.Default.ContentCopy,
                            tier = AppButtonTier.COMPACT,
                            variant = AppButtonVariant.TONAL,
                            tooltip = stringResource(Res.string.browser_settings_cdp_copy_button),
                            onClick = {
                                copyAction(endpointUrl, cdpCopySuccessToast)
                            }
                        )
                    }

                    // 重启生效说明提示
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(spacing.extraSmall)
                            )
                            .padding(spacing.small),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(spacing.iconCompactSize)
                        )
                        Text(
                            text = stringResource(Res.string.browser_settings_cdp_restart_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (hasBoundedHeight) {
            VerticalScrollbarAdapter(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight(),
                scrollState = scrollState
            )
        }
    }
}
