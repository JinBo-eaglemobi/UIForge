package com.uiforge.ui.dialog.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*
import com.uiforge.model.app.ApiFlavor
import com.uiforge.model.app.FullEnvironmentStatus
import com.uiforge.state.app.AppGlobalState
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.DropdownInputField
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.dialog.system.settings.component.SettingItemRow
import com.uiforge.ui.dialog.system.settings.component.SettingSectionCard
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.success
import com.uiforge.viewmodel.AppEnvViewModel
import com.uiforge.viewmodel.AppSettingsViewModel
import com.uiforge.viewmodel.AppViewModel

/**
 * 首次启动引导向导 - AI 引擎与本地抠图环境配置步骤。
 *
 * 覆盖：
 * 1. AI 引擎与凭证（Gemini API Key 输入、环境变量已检测提示、通信协议选择器）；
 * 2. 本地智能抠图环境检查与后台免阻塞安装（Python / RemBG / ONNX 等核心依赖）。
 */
@Composable
fun OnboardingAiEnvStep(
    globalState: AppGlobalState,
    appViewModel: AppViewModel,
    settingsViewModel: AppSettingsViewModel,
    envViewModel: AppEnvViewModel,
    envStatus: FullEnvironmentStatus,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val isZh = globalState.languageCode.startsWith("zh")

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.medium)
    ) {
        // ── 1. AI 引擎与凭证分组 ──
        SettingSectionCard(
            title = stringResource(Res.string.onboarding_ai_heading),
            subtitle = stringResource(Res.string.onboarding_ai_desc)
        ) {
            if (globalState.apiKey.isBlank() && globalState.effectiveApiKey.isNotBlank()) {
                Surface(
                    shape = AppShapes.small,
                    color = MaterialTheme.colorScheme.success.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.success.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = spacing.small, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.success,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(Res.string.onboarding_ai_env_detected),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.success,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            var keyInput by remember(globalState.apiKey) { mutableStateOf(globalState.apiKey) }
            var keyVisible by remember { mutableStateOf(false) }

            SettingItemRow(
                title = stringResource(Res.string.settings_gemini_key_title),
                subtitle = "Google AI Studio 申请的 Gemini API 密钥凭证"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    SelectAllOutlinedTextField(
                        value = keyInput,
                        onValueChange = {
                            keyInput = it
                            settingsViewModel.saveApiKey(it)
                            appViewModel.updateApiKey(it)
                        },
                        placeholder = if (globalState.apiKey.isBlank() && globalState.effectiveApiKey.isNotBlank()) {
                            {
                                Text(
                                    text = stringResource(Res.string.onboarding_ai_key_env_placeholder),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.success.copy(alpha = 0.85f)
                                )
                            }
                        } else null,
                        visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    AppIconButton(
                        imageVector = if (keyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        onClick = { keyVisible = !keyVisible },
                        tier = AppIconButtonTier.STANDARD,
                        variant = AppIconButtonVariant.GHOST,
                        tooltip = if (keyVisible) "隐藏密钥明文" else "查看密钥明文"
                    )
                }
            }

            val currentFlavorLabel = if (isZh) globalState.apiFlavor.displayNameZh else globalState.apiFlavor.displayNameEn
            SettingItemRow(
                title = stringResource(Res.string.settings_api_flavor_title),
                subtitle = "选择下一代 Interactions 实时交互协议或传统 GenerateContent"
            ) {
                DropdownInputField(
                    value = currentFlavorLabel,
                    onValueChange = {},
                    readOnly = true,
                    items = ApiFlavor.entries,
                    itemLabel = { if (isZh) it.displayNameZh else it.displayNameEn },
                    isSelected = { it == globalState.apiFlavor },
                    onItemSelected = { flavor ->
                        settingsViewModel.saveApiFlavor(flavor)
                        appViewModel.updateApiFlavorState(flavor)
                    }
                )
            }
        }

        // ── 2. 本地智能抠图环境分组 ──
        SettingSectionCard(
            title = stringResource(Res.string.env_python_check_title),
            subtitle = stringResource(Res.string.onboarding_env_desc)
        ) {
            val uninstalledItems = envStatus.items.filter { !it.isInstalled }
            val isAllReady = envStatus.items.isNotEmpty() && uninstalledItems.isEmpty()
            val isInstalling = envStatus.items.any { it.isInstalling }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.medium, vertical = spacing.small),
                verticalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                if (isAllReady) {
                    Surface(
                        shape = AppShapes.small,
                        color = MaterialTheme.colorScheme.success.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.success.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.small),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.small)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.success,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(Res.string.onboarding_env_ready),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.success,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else {
                    val missingNames = if (uninstalledItems.isEmpty()) {
                        "Python / Rembg"
                    } else {
                        uninstalledItems.joinToString(", ") { it.name }
                    }

                    Surface(
                        shape = AppShapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.small),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.small)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(Res.string.onboarding_env_missing, missingNames),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    AppButton(
                        text = if (isInstalling) {
                            stringResource(Res.string.onboarding_env_installing)
                        } else {
                            stringResource(Res.string.onboarding_env_install_bg)
                        },
                        icon = if (isInstalling) null else Icons.Default.Download,
                        isLoading = isInstalling,
                        tier = AppButtonTier.STANDARD,
                        variant = AppButtonVariant.PRIMARY,
                        onClick = {
                            val toInstall = if (uninstalledItems.isNotEmpty()) uninstalledItems else envStatus.items
                            toInstall.forEach { item ->
                                envViewModel.installEnvironmentItem(item.name)
                            }
                        }
                    )
                }
            }
        }
    }
}
