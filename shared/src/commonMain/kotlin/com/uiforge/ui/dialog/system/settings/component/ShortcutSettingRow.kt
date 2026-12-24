package com.uiforge.ui.dialog.system.settings.component

import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uiforge.composeapp.generated.resources.*
import com.uiforge.model.app.ShortcutAction
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource

/**
 * 快捷键高密度流线行项组件 (ShortcutSettingRow)。
 *
 * 紧凑收敛：单行高度严格锁定 28dp，单行垂直内边距仅 1dp，键帽录入胶囊 120dp×26dp，
 * 彻底消除空洞间隙，对齐 Unity/Blender 键位映射表高密度一屏全览。
 */
@Composable
fun ShortcutSettingRow(
    action: ShortcutAction,
    globalShortcuts: Map<ShortcutAction, String>,
    onSave: (String) -> Unit,
    modifier: Modifier = Modifier,
    showBottomDivider: Boolean = true
) {
    val currentKey = globalShortcuts[action] ?: action.defaultKey
    var editingKey by remember(currentKey) { mutableStateOf(currentKey) }
    val spacing = LocalAppSpacing.current

    val labelStr = when (action) {
        ShortcutAction.UNDO -> stringResource(Res.string.shortcut_undo)
        ShortcutAction.REDO -> stringResource(Res.string.shortcut_redo)
        ShortcutAction.SAVE -> stringResource(Res.string.shortcut_save)
        ShortcutAction.RENAME -> stringResource(Res.string.shortcut_rename)
        ShortcutAction.DELETE -> stringResource(Res.string.shortcut_delete)
        ShortcutAction.COPY -> stringResource(Res.string.shortcut_copy)
        ShortcutAction.PASTE -> stringResource(Res.string.shortcut_paste)
        ShortcutAction.CUT -> stringResource(Res.string.shortcut_cut)
        else -> action.label
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = labelStr,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                )
                Text(
                    text = action.name,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    )
                )
            }

            SelectAllOutlinedTextField(
                value = editingKey,
                onValueChange = {
                    editingKey = it
                    onSave(it)
                },
                modifier = Modifier.width(120.dp).height(26.dp),
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                ),
                singleLine = true
            )
        }

        if (showBottomDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
            )
        }
    }
}
