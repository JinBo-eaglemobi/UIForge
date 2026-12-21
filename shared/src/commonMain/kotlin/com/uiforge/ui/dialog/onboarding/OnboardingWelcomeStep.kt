package com.uiforge.ui.dialog.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ViewCompact
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.model.app.LayoutMode
import com.uiforge.model.app.ThemeMode
import com.uiforge.state.app.AppGlobalState
import com.uiforge.ui.dialog.onboarding.component.OnboardingSegmentedTabs
import com.uiforge.ui.dialog.onboarding.component.OnboardingThemePreviewCards
import com.uiforge.ui.dialog.system.settings.component.SettingItemRow
import com.uiforge.ui.dialog.system.settings.component.SettingSectionCard
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.viewmodel.AppSettingsViewModel
import com.uiforge.viewmodel.AppViewModel
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 首次引导：欢迎与基础外观偏好配置步骤。
 *
 * 覆盖：界面语言偏好、外观主题模式与排版密度模式。
 */
@Composable
fun OnboardingWelcomeStep(
    globalState: AppGlobalState,
    appViewModel: AppViewModel,
    settingsViewModel: AppSettingsViewModel,
    onLanguageChanged: () -> Unit
) {
    val spacing = LocalAppSpacing.current

    Column(verticalArrangement = Arrangement.spacedBy(spacing.medium)) {
        // 欢迎横幅卡片
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.medium,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.20f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
        ) {
            Row(
                modifier = Modifier.padding(spacing.medium),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.medium)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.WavingHand,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.onboarding_welcome_heading),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(Res.string.onboarding_welcome_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 基础偏好与界面外观配置区块
        SettingSectionCard(title = "界面与外观偏好") {
            // 1. 界面语言选择
            val langOptions = listOf(
                "auto" to stringResource(Res.string.settings_language_auto),
                "zh" to stringResource(Res.string.language_chinese),
                "en" to stringResource(Res.string.language_english)
            )

            SettingItemRow(
                title = stringResource(Res.string.settings_language),
                subtitle = "选择软件界面多语言显示偏好",
                controlMaxWidth = 560.dp
            ) {
                OnboardingSegmentedTabs(
                    options = langOptions,
                    selectedValue = globalState.languageCode,
                    onSelected = { code ->
                        settingsViewModel.saveLanguage(code)
                        appViewModel.setLanguage(code)
                        onLanguageChanged()
                    }
                )
            }

            // 2. 外观主题模式
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Column {
                    Text(
                        text = stringResource(Res.string.settings_appearance_theme),
                        style = if (spacing.isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "切换深色暗夜、浅色明亮或跟随系统设置",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OnboardingThemePreviewCards(
                    selectedMode = globalState.themeMode,
                    systemLabel = stringResource(Res.string.theme_system),
                    lightLabel = stringResource(Res.string.theme_light),
                    darkLabel = stringResource(Res.string.theme_dark),
                    onSelectMode = { mode ->
                        settingsViewModel.saveThemeMode(mode)
                        appViewModel.setThemeMode(mode)
                    }
                )
            }

            // 3. 布局密度模式
            val layoutOptions = listOf(
                LayoutMode.AUTO to stringResource(Res.string.layout_mode_auto),
                LayoutMode.TOUCH to stringResource(Res.string.layout_mode_touch),
                LayoutMode.COMPACT to stringResource(Res.string.layout_mode_compact)
            )

            SettingItemRow(
                title = stringResource(Res.string.settings_layout_mode),
                subtitle = "触控手势热区或桌面紧凑模式智能切换",
                controlMaxWidth = 560.dp
            ) {
                OnboardingSegmentedTabs(
                    options = layoutOptions,
                    selectedValue = globalState.layoutMode,
                    onSelected = { mode ->
                        settingsViewModel.saveLayoutMode(mode)
                        appViewModel.setLayoutMode(mode)
                    },
                    iconProvider = { mode ->
                        when (mode) {
                            LayoutMode.AUTO -> Icons.Default.AutoAwesome
                            LayoutMode.TOUCH -> Icons.Default.TouchApp
                            LayoutMode.COMPACT -> Icons.Default.ViewCompact
                        }
                    }
                )
            }
        }
    }
}
