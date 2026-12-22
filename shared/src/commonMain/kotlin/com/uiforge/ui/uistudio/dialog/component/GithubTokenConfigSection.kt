package com.uiforge.ui.uistudio.dialog.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.success
import com.uiforge.ui.theme.successContainer
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * GitHub Packages 鉴权 Token 配置区块 (GithubTokenConfigSection)。
 *
 * 用于在工程初始化或依赖拉取弹窗中输入并配置 Classic PAT，提供密码显隐切换与必填校验告警。
 */
@Composable
fun GithubTokenConfigSection(
    token: String,
    onTokenChange: (String) -> Unit,
    isRequired: Boolean,
    isConfigured: Boolean = false,
    showError: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val theme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    var passwordVisible by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.medium, vertical = spacing.small),
        verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
    ) {
        // 顶部标题行：VpnKey 图标 + 标题 + 可选必填红星 + 紧凑状态徽章
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
        ) {
            Icon(
                imageVector = Icons.Default.VpnKey,
                contentDescription = null,
                tint = theme.onSurface,
                modifier = Modifier.size(spacing.iconStandardSize)
            )
            Text(
                text = stringResource(Res.string.github_token_section_title),
                style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = theme.onSurface
            )
            if (isRequired) {
                Text(
                    text = "*",
                    style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = theme.error
                )
            }
            Spacer(Modifier.weight(1f))
            Surface(
                shape = AppShapes.extraSmall,
                color = if (isConfigured) MaterialTheme.colorScheme.successContainer else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = stringResource(
                        if (isConfigured) Res.string.github_token_status_configured
                        else Res.string.github_token_status_missing
                    ),
                    style = typography.labelSmall,
                    color = if (isConfigured) MaterialTheme.colorScheme.success else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = spacing.small, vertical = 2.dp)
                )
            }
        }

        // 说明文案
        Text(
            text = stringResource(Res.string.github_token_section_desc),
            style = typography.bodySmall,
            color = theme.onSurfaceVariant
        )

        // 单行密码掩码输入框
        OutlinedTextField(
            value = token,
            onValueChange = onTokenChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            singleLine = true,
            isError = showError,
            shape = AppShapes.small,
            placeholder = {
                Text(
                    text = stringResource(
                        if (isConfigured) Res.string.github_token_placeholder_configured
                        else Res.string.github_token_placeholder
                    ),
                    style = typography.bodySmall
                )
            },
            visualTransformation = if (passwordVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                AppIconButton(
                    onClick = { passwordVisible = !passwordVisible },
                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    enabled = enabled,
                    tier = AppIconButtonTier.COMPACT,
                    tooltip = stringResource(Res.string.github_token_toggle_visibility_cd),
                    contentDescription = stringResource(Res.string.github_token_toggle_visibility_cd)
                )
            }
        )

        // 必填错误提示
        if (showError) {
            Text(
                text = stringResource(Res.string.github_token_required_error),
                style = typography.bodySmall,
                color = theme.error
            )
        }
    }
}
