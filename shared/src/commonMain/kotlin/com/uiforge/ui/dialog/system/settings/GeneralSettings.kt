package com.uiforge.ui.dialog.system.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import uiforge.composeapp.generated.resources.*
import com.uiforge.getPlatform
import com.uiforge.model.app.LayoutMode
import com.uiforge.model.app.ThemeMode
import com.uiforge.model.app.UIStyleMode
import com.uiforge.extension.AppExtensionSlots
import com.uiforge.extension.LocalAppExtensionRegistry
import com.uiforge.extension.SettingsExtensionContext
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.DropdownInputField
import com.uiforge.ui.component.NumberOutlinedTextField
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.dialog.system.settings.component.SettingItemRow
import com.uiforge.ui.dialog.system.settings.component.SettingSectionCard
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.appSwitchColors
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.utils.rememberFilePicker
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.launch
import org.jetbrains.skiko.KotlinBackend
import org.jetbrains.skiko.hostOs
import org.jetbrains.skiko.kotlinBackend

/**
 * 通用设置区块 (工业流线风格重塑版)。
 *
 * 覆盖：JVM 最大堆内存、管理员特权、外观主题、排版布局、工作台排版风格、语言偏好与项目存储目录。
 * 严格遵循 220dp 双列绝对垂直共线与 32dp 紧凑流线控件规范。
 */
@Composable
fun GeneralSettings(
    globalState: com.uiforge.state.app.AppGlobalState,
    currentJvmXmx: String = "2G",
    appViewModel: com.uiforge.viewmodel.AppViewModel,
    settingsViewModel: com.uiforge.viewmodel.AppSettingsViewModel,
    onLanguageChanged: () -> Unit,
    extensionContext: SettingsExtensionContext? = null
) {
    val coroutineScope = rememberCoroutineScope()
    val isDesktop = hostOs.isWindows || hostOs.isMacOS || hostOs.isLinux
    val registry = LocalAppExtensionRegistry.current

    Column(verticalArrangement = Arrangement.spacedBy(LocalAppSpacing.current.medium)) {
        // ── 1. 系统性能分组 ──
        SettingSectionCard(title = "系统性能") {
            // JVM 最大堆内存
            if (kotlinBackend == KotlinBackend.JVM && isDesktop) {
                var showRestartDialog by remember { mutableStateOf(false) }
                var jvmXmxInput by remember(currentJvmXmx) { mutableStateOf(currentJvmXmx) }
                val memoryOptions = listOf("1G", "2G", "4G", "8G", "12G", "16G")

                if (showRestartDialog) {
                    AppDraggableAlertDialog(
                        onDismissRequest = { showRestartDialog = false },
                        modifier = Modifier.width(LocalAppSpacing.current.dialogConfirmWidth),
                        title = { Text(stringResource(Res.string.dialog_restart_confirm_title)) },
                        text = { Text(stringResource(Res.string.dialog_restart_confirm_message)) },
                        confirmButton = {
                            TextButton(onClick = {
                                coroutineScope.launch {
                                    registry.getAction(AppExtensionSlots.APP_RESTART_ACTION)?.invoke("")
                                        ?: getPlatform().applyUpdateAndRestart("")
                                }
                            }) {
                                Text(stringResource(Res.string.action_restart_now))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showRestartDialog = false }) {
                                Text(stringResource(Res.string.action_restart_later))
                            }
                        }
                    )
                }

                SettingItemRow(
                    title = stringResource(Res.string.settings_jvm_xmx),
                    subtitle = "调整分配给应用的堆内存上限，需重启后生效"
                ) {
                    DropdownInputField(
                        value = jvmXmxInput,
                        onValueChange = {},
                        readOnly = true,
                        items = memoryOptions,
                        itemLabel = { it },
                        isSelected = { it == jvmXmxInput },
                        onItemSelected = { option ->
                            if (jvmXmxInput != option) {
                                coroutineScope.launch {
                                    settingsViewModel.getConfigManager().saveJvmXmx(option)
                                    jvmXmxInput = option
                                    showRestartDialog = true
                                }
                            }
                        }
                    )
                }
            }

            // Windows 管理员身份启动
            if (getPlatform().isRunAsAdminSupported) {
                var runAsAdmin by remember { mutableStateOf(getPlatform().isRunAsAdminEnabled()) }
                var showAdminRestartDialog by remember { mutableStateOf(false) }

                if (showAdminRestartDialog) {
                    AppDraggableAlertDialog(
                        onDismissRequest = { showAdminRestartDialog = false },
                        modifier = Modifier.width(LocalAppSpacing.current.dialogConfirmWidth),
                        title = { Text(stringResource(Res.string.dialog_run_as_admin_restart_title)) },
                        text = { Text(stringResource(Res.string.dialog_run_as_admin_restart_desc)) },
                        confirmButton = {
                            TextButton(onClick = {
                                coroutineScope.launch {
                                    registry.getAction(AppExtensionSlots.APP_RESTART_ACTION)?.invoke("")
                                        ?: getPlatform().applyUpdateAndRestart("")
                                }
                            }) {
                                Text(stringResource(Res.string.action_restart_now))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showAdminRestartDialog = false }) {
                                Text(stringResource(Res.string.action_restart_later))
                            }
                        }
                    )
                }

                SettingItemRow(
                    title = stringResource(Res.string.settings_run_as_admin_title),
                    subtitle = stringResource(Res.string.settings_run_as_admin_desc)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Switch(
                            checked = runAsAdmin,
                            onCheckedChange = { checked ->
                                runAsAdmin = checked
                                getPlatform().setRunAsAdminEnabled(checked)
                                showAdminRestartDialog = true
                            },
                            colors = MaterialTheme.colorScheme.appSwitchColors()
                        )
                    }
                }
            }

            // 最大历史撤销步数（默认 500）
            var historyStepsInput by remember(globalState.maxHistorySteps) {
                mutableStateOf(globalState.maxHistorySteps.toString())
            }
            SettingItemRow(
                title = stringResource(Res.string.settings_max_history_steps_title),
                subtitle = stringResource(Res.string.settings_max_history_steps_subtitle),
                showBottomDivider = false
            ) {
                NumberOutlinedTextField(
                    value = historyStepsInput,
                    onValueChange = { text ->
                        historyStepsInput = text
                        text.toIntOrNull()?.let { parsed ->
                            val clamped = parsed.coerceIn(10, 2000)
                            settingsViewModel.saveMaxHistorySteps(clamped)
                            appViewModel.setMaxHistorySteps(clamped)
                        }
                    },
                    isFloat = false,
                    step = 10f,
                    minVal = 10f,
                    maxVal = 2000f,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // ── 2. 界面与外观分组 ──
        SettingSectionCard(title = "界面与外观") {
            // 外观主题
            val themeOptions = listOf(
                ThemeMode.SYSTEM to stringResource(Res.string.theme_system),
                ThemeMode.LIGHT to stringResource(Res.string.theme_light),
                ThemeMode.DARK to stringResource(Res.string.theme_dark)
            )
            val currentThemePair = themeOptions.find { it.first == globalState.themeMode } ?: themeOptions.first()

            SettingItemRow(
                title = stringResource(Res.string.settings_appearance_theme),
                subtitle = "切换深色暗夜、浅色明亮或跟随系统设置"
            ) {
                DropdownInputField(
                    value = currentThemePair.second,
                    onValueChange = {},
                    readOnly = true,
                    items = themeOptions,
                    itemLabel = { it.second },
                    isSelected = { it.first == globalState.themeMode },
                    onItemSelected = { (mode, _) ->
                        settingsViewModel.saveThemeMode(mode)
                        appViewModel.setThemeMode(mode)
                    }
                )
            }

            // 布局模式
            val layoutOptions = listOf(
                LayoutMode.AUTO to stringResource(Res.string.layout_mode_auto),
                LayoutMode.TOUCH to stringResource(Res.string.layout_mode_touch),
                LayoutMode.COMPACT to stringResource(Res.string.layout_mode_compact)
            )
            val currentLayoutPair = layoutOptions.find { it.first == globalState.layoutMode } ?: layoutOptions.first()

            SettingItemRow(
                title = stringResource(Res.string.settings_layout_mode),
                subtitle = "触控手势热区或桌面紧凑模式智能切换"
            ) {
                DropdownInputField(
                    value = currentLayoutPair.second,
                    onValueChange = {},
                    readOnly = true,
                    items = layoutOptions,
                    itemLabel = { it.second },
                    isSelected = { it.first == globalState.layoutMode },
                    onItemSelected = { (mode, _) ->
                        settingsViewModel.saveLayoutMode(mode)
                        appViewModel.setLayoutMode(mode)
                    }
                )
            }

            // 工作台排版风格
            var currentStyleMode by remember { mutableStateOf(UIStyleMode.STUDIO_COMPACT) }
            val styleOptions = listOf(
                UIStyleMode.STUDIO_COMPACT to UIStyleMode.STUDIO_COMPACT.displayNameZh
            )

            SettingItemRow(
                title = "工作台排版风格",
                subtitle = "系统官方唯一标准流线排版"
            ) {
                DropdownInputField(
                    value = currentStyleMode.displayNameZh,
                    onValueChange = {},
                    readOnly = true,
                    items = styleOptions,
                    itemLabel = { it.second },
                    isSelected = { it.first == currentStyleMode },
                    onItemSelected = { (mode, _) ->
                        currentStyleMode = mode
                    }
                )
            }

            // 语言偏好
            val langOptions = listOf(
                "auto" to stringResource(Res.string.settings_language_auto),
                "zh" to stringResource(Res.string.language_chinese),
                "en" to stringResource(Res.string.language_english)
            )
            val currentLangPair = langOptions.find { it.first == globalState.languageCode } ?: langOptions.first()

            SettingItemRow(
                title = stringResource(Res.string.settings_language),
                subtitle = "选择软件界面多语言显示偏好"
            ) {
                DropdownInputField(
                    value = currentLangPair.second,
                    onValueChange = {},
                    readOnly = true,
                    items = langOptions,
                    itemLabel = { it.second },
                    isSelected = { it.first == globalState.languageCode },
                    onItemSelected = { (code, _) ->
                        settingsViewModel.saveLanguage(code)
                        appViewModel.setLanguage(code)
                        onLanguageChanged()
                    }
                )
            }

            // 桌面端专属：全屏覆盖任务栏设置
            if (isDesktop) {
                var isCoverTaskbar by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    isCoverTaskbar = settingsViewModel.getConfigManager().loadKey("COVER_TASKBAR_ON_FULLSCREEN") == "true"
                }

                SettingItemRow(
                    title = "全屏覆盖任务栏",
                    subtitle = "开启后最大化窗口将铺满整个显示器并遮盖系统任务栏；默认关闭（保留系统底部任务栏可见）"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Switch(
                            checked = isCoverTaskbar,
                            onCheckedChange = { checked ->
                                isCoverTaskbar = checked
                                coroutineScope.launch {
                                    settingsViewModel.getConfigManager().saveKey("COVER_TASKBAR_ON_FULLSCREEN", checked.toString())
                                }
                            },
                            colors = MaterialTheme.colorScheme.appSwitchColors()
                        )
                    }
                }
            }

            // 画布选中图元时临时置顶显示（默认关闭）
            SettingItemRow(
                title = "画布选中图元时临时置顶显示",
                subtitle = "开启后，画布中被选中的图元将临时浮于兄弟图元最上层以便拖拽；关闭时严格按真实图层顺序渲染（默认关闭）"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = globalState.bringSelectedBlockToFrontInCanvas,
                        onCheckedChange = { checked ->
                            settingsViewModel.saveBringSelectedBlockToFrontInCanvas(checked)
                            appViewModel.setBringSelectedBlockToFrontInCanvas(checked)
                        },
                        colors = MaterialTheme.colorScheme.appSwitchColors()
                    )
                }
            }

            // 实时帧率监控 (FPS HUD)
            SettingItemRow(
                title = stringResource(Res.string.settings_fps_hud_title),
                subtitle = stringResource(Res.string.settings_fps_hud_subtitle)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = globalState.showFpsHud,
                        onCheckedChange = { checked ->
                            settingsViewModel.saveShowFpsHud(checked)
                            appViewModel.setShowFpsHud(checked)
                        },
                        colors = MaterialTheme.colorScheme.appSwitchColors()
                    )
                }
            }

            // 掉帧监控与堆栈采样
            SettingItemRow(
                title = stringResource(Res.string.settings_frame_drop_monitor_title),
                subtitle = stringResource(Res.string.settings_frame_drop_monitor_desc),
                showBottomDivider = false
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = globalState.frameDropMonitorEnabled,
                        onCheckedChange = { checked ->
                            settingsViewModel.saveFrameDropMonitorEnabled(checked)
                            appViewModel.setFrameDropMonitorEnabled(checked)
                        },
                        colors = MaterialTheme.colorScheme.appSwitchColors()
                    )
                }
            }
        }

        // ── 3. 存储与数据分组 ──
        if (getPlatform().name != "Web with Kotlin/JS") {
            SettingSectionCard(title = "存储与数据") {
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
                    subtitle = "存放所有本地游戏工程、图元切片与模板数据",
                    showBottomDivider = false
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(LocalAppSpacing.current.small)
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

        if (extensionContext != null) {
            val generalSections = remember(registry, extensionContext) {
                registry.mergeOrdered(AppExtensionSlots.GENERAL_SETTINGS_SECTIONS, emptyList()).filter { it.isVisible() }
            }
            generalSections.forEach { section ->
                section.content(extensionContext)
            }
        }
    }
}
