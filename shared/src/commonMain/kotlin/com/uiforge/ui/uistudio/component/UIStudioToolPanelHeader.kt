package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.UIStudioToolWindow
import com.uiforge.ui.uistudio.icon
import com.uiforge.ui.uistudio.titleRes
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * UI Studio 停靠工具面板统一头部栏组件。
 */
@Composable
fun UIStudioToolPanelHeader(
    tool: UIStudioToolWindow,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenFullDialog: (() -> Unit)? = null,
    isAiChatDialogVisible: Boolean = false,
    onAddTransition: (() -> Unit)? = null
) {
    val spacing = LocalAppSpacing.current

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .height(spacing.toolPanelHeaderHeight)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = spacing.small)
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = null,
                    modifier = Modifier.size(spacing.inspectorInlineIconSize),
                    tint = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.width(spacing.extraSmall))

                Text(
                    text = stringResource(tool.titleRes),
                    style = if (spacing.isCompact) {
                        MaterialTheme.typography.labelMedium
                    } else {
                        MaterialTheme.typography.labelLarge
                    },
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (tool == UIStudioToolWindow.AI_CHAT && onOpenFullDialog != null) {
                    AppIconButton(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = onOpenFullDialog,
                        tier = AppIconButtonTier.COMPACT,
                        enabled = !isAiChatDialogVisible,
                        contentDescription = stringResource(Res.string.ui_studio_tab_open_dialog_tip),
                        tooltip = stringResource(Res.string.ui_studio_tab_open_dialog_tip)
                    )
                }

                if (tool == UIStudioToolWindow.TRANSITIONS && onAddTransition != null) {
                    AppIconButton(
                        imageVector = Icons.Default.Add,
                        onClick = onAddTransition,
                        tier = AppIconButtonTier.COMPACT,
                        contentDescription = stringResource(Res.string.uistudio_transition_add),
                        tooltip = stringResource(Res.string.uistudio_transition_add)
                    )
                }

                AppIconButton(
                    imageVector = Icons.Default.Remove,
                    onClick = onCollapse,
                    tier = AppIconButtonTier.COMPACT,
                    contentDescription = stringResource(Res.string.ui_studio_tool_collapse_tip),
                    tooltip = stringResource(Res.string.ui_studio_tool_collapse_tip)
                )
            }

            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
        }
    }
}
