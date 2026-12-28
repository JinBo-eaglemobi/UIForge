package com.uiforge.ui.dialog.system.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.uiforge.model.app.ShortcutAction
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.dialog.system.settings.component.SettingSectionCard
import com.uiforge.ui.dialog.system.settings.component.ShortcutSettingRow
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 快捷键配置设置区块 (工业流线高密度重塑版)。
 *
 * 允许用户查看并修改应用内各项核心操作绑定的全局快捷键。
 * 严格遵循 28dp 行高、2dp 极小间距与 120dp 紧凑键盘录入胶囊规范，一屏全览。
 */
@Composable
fun ShortcutSettings(
    globalState: com.uiforge.state.app.AppGlobalState,
    appViewModel: com.uiforge.viewmodel.AppViewModel,
    settingsViewModel: com.uiforge.viewmodel.AppSettingsViewModel
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LocalAppSpacing.current.medium)
    ) {
        // ── 顶部操作栏：全部恢复默认 ──
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppButton(
                text = stringResource(Res.string.shortcut_reset_all_defaults),
                icon = Icons.Default.RestartAlt,
                tier = AppButtonTier.COMPACT,
                variant = AppButtonVariant.OUTLINED,
                onClick = {
                    ShortcutAction.entries.forEach { action ->
                        settingsViewModel.saveShortcut(action, action.defaultKey)
                        appViewModel.updateShortcutState(action, action.defaultKey)
                    }
                }
            )
        }

        // ── 1. 历史操作分组 ──
        SettingSectionCard(title = stringResource(Res.string.shortcut_group_history)) {
            val historyActions = listOf(ShortcutAction.UNDO, ShortcutAction.REDO)
            historyActions.forEachIndexed { index, action ->
                ShortcutSettingRow(
                    action = action,
                    globalShortcuts = globalState.shortcuts,
                    onSave = { key ->
                        settingsViewModel.saveShortcut(action, key)
                        appViewModel.updateShortcutState(action, key)
                    },
                    showBottomDivider = index < historyActions.lastIndex
                )
            }
        }

        // ── 2. 工程与文件分组 ──
        SettingSectionCard(title = stringResource(Res.string.shortcut_group_file)) {
            ShortcutSettingRow(
                action = ShortcutAction.SAVE,
                globalShortcuts = globalState.shortcuts,
                onSave = { key ->
                    settingsViewModel.saveShortcut(ShortcutAction.SAVE, key)
                    appViewModel.updateShortcutState(ShortcutAction.SAVE, key)
                },
                showBottomDivider = false
            )
        }

        // ── 3. 编辑与图层分组 ──
        SettingSectionCard(title = stringResource(Res.string.shortcut_group_edit)) {
            val editActions = listOf(
                ShortcutAction.COPY,
                ShortcutAction.PASTE,
                ShortcutAction.CUT,
                ShortcutAction.DUPLICATE,
                ShortcutAction.SELECT_ALL,
                ShortcutAction.RENAME,
                ShortcutAction.DELETE
            )
            editActions.forEachIndexed { index, action ->
                ShortcutSettingRow(
                    action = action,
                    globalShortcuts = globalState.shortcuts,
                    onSave = { key ->
                        settingsViewModel.saveShortcut(action, key)
                        appViewModel.updateShortcutState(action, key)
                    },
                    showBottomDivider = index < editActions.lastIndex
                )
            }
        }

        // ── 4. 工具与方向微调分组 ──
        SettingSectionCard(title = stringResource(Res.string.shortcut_group_view_and_nudge)) {
            val viewAndNudgeActions = listOf(
                ShortcutAction.TOGGLE_TRANSFORM,
                ShortcutAction.MOVE_UP,
                ShortcutAction.MOVE_UP_FAST,
                ShortcutAction.MOVE_DOWN,
                ShortcutAction.MOVE_DOWN_FAST,
                ShortcutAction.MOVE_LEFT,
                ShortcutAction.MOVE_LEFT_FAST,
                ShortcutAction.MOVE_RIGHT,
                ShortcutAction.MOVE_RIGHT_FAST
            )
            viewAndNudgeActions.forEachIndexed { index, action ->
                ShortcutSettingRow(
                    action = action,
                    globalShortcuts = globalState.shortcuts,
                    onSave = { key ->
                        settingsViewModel.saveShortcut(action, key)
                        appViewModel.updateShortcutState(action, key)
                    },
                    showBottomDivider = index < viewAndNudgeActions.lastIndex
                )
            }
        }
    }
}
