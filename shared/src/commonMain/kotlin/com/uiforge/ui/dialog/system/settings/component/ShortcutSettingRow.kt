package com.uiforge.ui.dialog.system.settings.component

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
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
import com.uiforge.model.app.ShortcutAction
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.ShortcutUtils
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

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

    val actionLabels = mapOf(
        ShortcutAction.UNDO to stringResource(Res.string.shortcut_undo),
        ShortcutAction.REDO to stringResource(Res.string.shortcut_redo),
        ShortcutAction.SAVE to stringResource(Res.string.shortcut_save),
        ShortcutAction.COPY to stringResource(Res.string.shortcut_copy),
        ShortcutAction.PASTE to stringResource(Res.string.shortcut_paste),
        ShortcutAction.CUT to stringResource(Res.string.shortcut_cut),
        ShortcutAction.DUPLICATE to stringResource(Res.string.shortcut_duplicate),
        ShortcutAction.SELECT_ALL to stringResource(Res.string.shortcut_select_all),
        ShortcutAction.RENAME to stringResource(Res.string.shortcut_rename),
        ShortcutAction.DELETE to stringResource(Res.string.shortcut_delete),
        ShortcutAction.TOGGLE_TRANSFORM to stringResource(Res.string.shortcut_toggle_transform),
        ShortcutAction.MOVE_UP to stringResource(Res.string.shortcut_move_up),
        ShortcutAction.MOVE_UP_FAST to stringResource(Res.string.shortcut_move_up_fast),
        ShortcutAction.MOVE_DOWN to stringResource(Res.string.shortcut_move_down),
        ShortcutAction.MOVE_DOWN_FAST to stringResource(Res.string.shortcut_move_down_fast),
        ShortcutAction.MOVE_LEFT to stringResource(Res.string.shortcut_move_left),
        ShortcutAction.MOVE_LEFT_FAST to stringResource(Res.string.shortcut_move_left_fast),
        ShortcutAction.MOVE_RIGHT to stringResource(Res.string.shortcut_move_right),
        ShortcutAction.MOVE_RIGHT_FAST to stringResource(Res.string.shortcut_move_right_fast)
    )

    val labelStr = actionLabels[action] ?: action.label

    val conflicts = if (editingKey.isNotBlank()) {
        ShortcutUtils.findConflicts(action, editingKey, globalShortcuts)
    } else {
        emptyList()
    }
    val hasConflict = conflicts.isNotEmpty()

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
            ) {
                SelectAllOutlinedTextField(
                    value = editingKey,
                    onValueChange = { newValue ->
                        editingKey = newValue
                        if (newValue.isNotBlank()) {
                            val normalized = ShortcutUtils.normalizeShortcut(newValue)
                            if (normalized.isNotBlank()) {
                                onSave(normalized)
                            }
                        }
                    },
                    modifier = Modifier.width(120.dp).height(26.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (hasConflict) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    ),
                    singleLine = true
                )

                if (editingKey != action.defaultKey) {
                    AppIconButton(
                        imageVector = Icons.Default.RestartAlt,
                        tooltip = stringResource(Res.string.shortcut_reset_default),
                        tier = AppIconButtonTier.COMPACT,
                        variant = AppIconButtonVariant.GHOST,
                        onClick = {
                            editingKey = action.defaultKey
                            onSave(action.defaultKey)
                        }
                    )
                }
            }
        }

        if (hasConflict) {
            val conflictNames = conflicts.joinToString(", ") { item ->
                item.let { actionLabels[it] } ?: item.toString()
            }
            Text(
                text = stringResource(Res.string.shortcut_conflict_warning, conflictNames),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 10.sp
                ),
                modifier = Modifier.padding(start = spacing.extraSmall, bottom = 4.dp)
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
