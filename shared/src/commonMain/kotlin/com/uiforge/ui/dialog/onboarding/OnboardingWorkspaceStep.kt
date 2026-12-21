package com.uiforge.ui.dialog.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.state.app.AppGlobalState
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.dialog.system.settings.component.SettingItemRow
import com.uiforge.ui.dialog.system.settings.component.SettingSectionCard
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.rememberFilePicker
import com.uiforge.viewmodel.AppSettingsViewModel
import com.uiforge.viewmodel.AppViewModel
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 首次引导：工作空间与工程存储目录配置步骤。
 *
 * 供用户指定或浏览选择本地游戏工程与切片资产的主存储目录。
 */
@Composable
fun OnboardingWorkspaceStep(
    globalState: AppGlobalState,
    appViewModel: AppViewModel,
    settingsViewModel: AppSettingsViewModel
) {
    val spacing = LocalAppSpacing.current
    val coroutineScope = rememberCoroutineScope()

    Column(verticalArrangement = Arrangement.spacedBy(spacing.medium)) {
        // 说明横幅卡片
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
                            imageVector = Icons.Default.FolderSpecial,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.onboarding_workspace_heading),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(Res.string.onboarding_workspace_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 存储目录配置卡片
        SettingSectionCard(title = "工程存储与数据位置") {
            var pathInput by remember(globalState.templateStorageDir) { mutableStateOf(globalState.templateStorageDir) }
            val dirPicker = rememberFilePicker(stringResource(Res.string.settings_storage_dir_title), isFolder = true) { path ->
                if (path != null) {
                    pathInput = path
                    coroutineScope.launch {
                        if (settingsViewModel.updateStorageDir(path)) {
                            appViewModel.updateStorageDirState(path)
                        }
                    }
                }
            }

            SettingItemRow(
                title = stringResource(Res.string.settings_storage_dir_title),
                subtitle = "存放所有本地游戏工程、图元切片与模板数据"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    SelectAllOutlinedTextField(
                        value = pathInput,
                        onValueChange = { path ->
                            pathInput = path
                            coroutineScope.launch {
                                if (settingsViewModel.updateStorageDir(path)) {
                                    appViewModel.updateStorageDirState(path)
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    AppIconButton(
                        imageVector = Icons.Default.FolderOpen,
                        onClick = { dirPicker() },
                        tier = AppIconButtonTier.STANDARD,
                        variant = AppIconButtonVariant.FILLED_TONAL,
                        tooltip = "浏览选择目录"
                    )
                }
            }
        }
    }
}
