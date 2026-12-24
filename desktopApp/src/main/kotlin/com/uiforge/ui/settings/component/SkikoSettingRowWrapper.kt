package com.uiforge.ui.settings.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.dialog.system.settings.component.SettingItemRow
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.skiko_action_reset_item
import uiforge.composeapp.generated.resources.skiko_modified_badge

/**
 * Skiko 属性设置行统一容器包装器。
 * 嵌入 [SettingItemRow]，并在属性值发生非默认变更时展示紧凑主色徽标与一键复位图标按钮。
 */
@Composable
fun SkikoSettingRowWrapper(
    title: String,
    subtitle: String,
    isModified: Boolean,
    onReset: () -> Unit,
    showBottomDivider: Boolean = true,
    controlMaxWidth: Dp = 320.dp,
    content: @Composable RowScope.() -> Unit
) {
    val spacing = LocalAppSpacing.current
    SettingItemRow(
        title = title,
        subtitle = subtitle,
        controlMaxWidth = if (isModified && controlMaxWidth < 380.dp) 380.dp else controlMaxWidth
    ) {
        Box(
            modifier = Modifier.weight(1f, fill = false),
            contentAlignment = Alignment.CenterEnd
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                content()
            }
        }
        if (isModified) {
            Spacer(Modifier.width(spacing.small))
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Text(
                    text = stringResource(Res.string.skiko_modified_badge),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
            Spacer(Modifier.width(spacing.extraSmall))
            AppIconButton(
                imageVector = Icons.Default.Refresh,
                onClick = onReset,
                tier = AppIconButtonTier.COMPACT,
                variant = AppIconButtonVariant.GHOST,
                tooltip = stringResource(Res.string.skiko_action_reset_item)
            )
        }
    }
    if (showBottomDivider) {
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
        )
    }
}
