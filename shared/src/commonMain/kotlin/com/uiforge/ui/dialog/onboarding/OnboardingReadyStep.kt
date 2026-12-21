package com.uiforge.ui.dialog.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*
import com.uiforge.getPlatform
import com.uiforge.model.app.FullEnvironmentStatus
import com.uiforge.model.app.ThemeMode
import com.uiforge.state.app.AppGlobalState
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.theme.success

/**
 * 首次启动引导向导 - 最终就绪摘要步骤。
 *
 * 覆盖：
 * 1. 顶部就绪欢迎卡片（流线高光图标徽章、标题与说明）；
 * 2. 4 项紧凑状态摘要卡片（界面偏好、工作空间目录、AI 凭证配置状态、抠图依赖环境就绪状态）。
 */
@Composable
fun OnboardingReadyStep(
    globalState: AppGlobalState,
    envStatus: FullEnvironmentStatus,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.medium)
    ) {
        // ── 1. 顶部就绪欢迎头部 ──
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.large),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.selectedBackground)
                        .border(1.dp, MaterialTheme.colorScheme.selectedBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(Modifier.height(spacing.small))

                Text(
                    text = stringResource(Res.string.onboarding_ready_heading),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(4.dp))

                Text(
                    text = stringResource(Res.string.onboarding_ready_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ── 2. 紧凑状态摘要卡片组 ──
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 2.1 偏好摘要：语言与主题
            val currentLangText = when {
                globalState.languageCode == "auto" || globalState.languageCode.isBlank() -> stringResource(Res.string.settings_language_auto)
                globalState.languageCode.startsWith("zh") -> stringResource(Res.string.language_chinese)
                else -> stringResource(Res.string.language_english)
            }
            val currentThemeText = when (globalState.themeMode) {
                ThemeMode.SYSTEM -> stringResource(Res.string.theme_system)
                ThemeMode.LIGHT -> stringResource(Res.string.theme_light)
                ThemeMode.DARK -> stringResource(Res.string.theme_dark)
            }
            OnboardingSummaryCard(
                title = stringResource(Res.string.onboarding_summary_pref),
                value = "$currentLangText / $currentThemeText",
                icon = Icons.Default.Tune
            )

            // 2.2 工作空间目录（非 Web 平台）
            if (getPlatform().name != "Web with Kotlin/JS") {
                OnboardingSummaryCard(
                    title = stringResource(Res.string.onboarding_summary_workspace),
                    value = globalState.templateStorageDir.ifBlank { stringResource(Res.string.settings_storage_dir) },
                    icon = Icons.Default.FolderOpen
                )
            }

            // 2.3 AI 引擎凭证配置摘要
            val hasAiKey = globalState.effectiveApiKey.isNotBlank()
            OnboardingSummaryCard(
                title = stringResource(Res.string.onboarding_summary_ai),
                value = stringResource(
                    if (hasAiKey) Res.string.onboarding_ai_configured else Res.string.onboarding_ai_not_configured
                ),
                icon = if (hasAiKey) Icons.Default.CheckCircle else Icons.Default.SmartToy,
                valueColor = if (hasAiKey) MaterialTheme.colorScheme.success else MaterialTheme.colorScheme.onSurfaceVariant,
                isSuccess = hasAiKey
            )

            // 2.4 本地智能抠图环境摘要
            val isEnvReady = envStatus.isAllReady
            val uninstalled = envStatus.items.filter { !it.isInstalled }
            val envValue = if (isEnvReady) {
                stringResource(Res.string.onboarding_env_ready)
            } else if (uninstalled.isNotEmpty()) {
                uninstalled.joinToString(", ") { it.name }
            } else {
                stringResource(Res.string.onboarding_env_ready)
            }
            OnboardingSummaryCard(
                title = stringResource(Res.string.onboarding_summary_env),
                value = envValue,
                icon = if (isEnvReady) Icons.Default.CheckCircle else Icons.Default.Terminal,
                valueColor = if (isEnvReady) MaterialTheme.colorScheme.success else MaterialTheme.colorScheme.onSurfaceVariant,
                isSuccess = isEnvReady
            )
        }
    }
}

/**
 * 引导摘要紧凑信息行卡片
 */
@Composable
private fun OnboardingSummaryCard(
    title: String,
    value: String,
    icon: ImageVector,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    isSuccess: Boolean = false
) {
    val spacing = LocalAppSpacing.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.20f),
        border = BorderStroke(
            0.8.dp,
            if (isSuccess) MaterialTheme.colorScheme.success.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.medium, vertical = spacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSuccess) MaterialTheme.colorScheme.success else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isSuccess) FontWeight.SemiBold else FontWeight.Normal,
                color = valueColor
            )
        }
    }
}
