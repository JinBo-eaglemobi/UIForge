package com.uiforge.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.getPlatform
import com.uiforge.rendering.*
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.DropdownInputField
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.dialog.system.settings.component.SettingSectionCard
import com.uiforge.ui.settings.component.SkikoSettingRowWrapper
import com.uiforge.ui.settings.component.SkikoTextSettingControl
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.appSwitchColors
import com.uiforge.utils.Toast
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*
import kotlin.math.abs

/**
 * 桌面端 Skiko 底层渲染引擎配置面板。
 * 统一管理 27 项图形渲染、硬件加速、VSync、FPS 诊断及底层路径参数。
 */
@Composable
fun DesktopSkikoRenderingSettings() {
    val spacing = LocalAppSpacing.current
    var config by remember { mutableStateOf(SkikoVmOptionsStore.load()) }
    val default = SkikoRenderingConfig.DEFAULT

    val savedToastText = stringResource(Res.string.skiko_saved_toast)
    val resetToastText = stringResource(Res.string.skiko_reset_toast)

    val updateConfig: (SkikoRenderingConfig, Boolean) -> Unit = { newConfig, isReset ->
        config = newConfig
        SkikoVmOptionsStore.save(newConfig)
        if (isReset) {
            Toast.show(resetToastText, ToastType.INFO)
        } else {
            Toast.show(savedToastText, ToastType.SUCCESS)
        }
    }

    val activeBackend = remember {
        val prop = System.getProperty("skiko.renderApi")?.trim()
        if (prop.isNullOrBlank() || prop.equals("AUTO", ignoreCase = true)) {
            SkikoRenderApiOption.platformDefault().name
        } else {
            prop
        }
    }
    val modifiedCount = config.modifiedCount()
    val needsRestart = config != SkikoVmOptionsStore.startupConfig
    var showRestartConfirmDialog by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.medium)) {
        // ── 顶部状态横幅 ──
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(spacing.medium),
                verticalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(Res.string.skiko_banner_active_backend, activeBackend),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (modifiedCount > 0) {
                                stringResource(Res.string.skiko_banner_modified_count, modifiedCount)
                            } else {
                                stringResource(Res.string.skiko_banner_all_default)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (modifiedCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AppButton(
                        text = stringResource(Res.string.skiko_action_reset_all),
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.TONAL,
                        enabled = modifiedCount > 0,
                        onClick = {
                            config = SkikoVmOptionsStore.resetToDefaults()
                            Toast.show(resetToastText, ToastType.INFO)
                        }
                    )
                }

                if (needsRestart) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.50f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.medium, vertical = spacing.small),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(Res.string.skiko_banner_restart_required),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f).padding(end = spacing.small)
                            )
                            AppButton(
                                text = stringResource(Res.string.skiko_action_restart_now),
                                tier = AppButtonTier.COMPACT,
                                variant = AppButtonVariant.PRIMARY,
                                onClick = { showRestartConfirmDialog = true }
                            )
                        }
                    }
                }
            }
        }

        // ── 分组 1：渲染引擎与 GPU 硬件 ──
        SettingSectionCard(
            title = stringResource(Res.string.skiko_section_engine_title),
            subtitle = stringResource(Res.string.skiko_section_engine_subtitle),
            initiallyExpanded = true
        ) {
            // 1. renderApi
            val platformDefaultApi = SkikoRenderApiOption.platformDefault()
            val effectiveRenderApi = SkikoRenderApiOption.resolveEffective(config.renderApi)
            val defaultRenderApiTag = stringResource(Res.string.skiko_option_default_tag, platformDefaultApi.name)
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_render_api_title),
                subtitle = stringResource(Res.string.skiko_prop_render_api_desc),
                isModified = config.renderApi != default.renderApi,
                onReset = { updateConfig(config.copy(renderApi = default.renderApi), true) }
            ) {
                DropdownInputField(
                    value = if (effectiveRenderApi == platformDefaultApi) defaultRenderApiTag else effectiveRenderApi.name,
                    onValueChange = {},
                    readOnly = true,
                    items = SkikoRenderApiOption.availableForCurrentOs(),
                    itemLabel = { option ->
                        if (option == platformDefaultApi) defaultRenderApiTag else option.name
                    },
                    isSelected = { it == effectiveRenderApi },
                    onItemSelected = { selected ->
                        val toSave = if (selected == platformDefaultApi) SkikoRenderApiOption.AUTO else selected
                        if (config.renderApi != toSave) {
                            updateConfig(config.copy(renderApi = toSave), false)
                        }
                    }
                )
            }

            // 2. gpuPriority
            val autoGpuPriorityText = stringResource(Res.string.skiko_option_auto)
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_gpu_priority_title),
                subtitle = stringResource(Res.string.skiko_prop_gpu_priority_desc),
                isModified = config.gpuPriority != default.gpuPriority,
                onReset = { updateConfig(config.copy(gpuPriority = default.gpuPriority), true) }
            ) {
                DropdownInputField(
                    value = if (config.gpuPriority == SkikoGpuPriorityOption.AUTO) autoGpuPriorityText else config.gpuPriority.propertyValue,
                    onValueChange = {},
                    readOnly = true,
                    items = SkikoGpuPriorityOption.entries,
                    itemLabel = { if (it == SkikoGpuPriorityOption.AUTO) autoGpuPriorityText else it.propertyValue },
                    isSelected = { it == config.gpuPriority },
                    onItemSelected = { selected ->
                        if (config.gpuPriority != selected) {
                            updateConfig(config.copy(gpuPriority = selected), false)
                        }
                    }
                )
            }

            // 3. gpuResourceCacheLimit
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_gpu_resource_cache_limit_title),
                subtitle = stringResource(Res.string.skiko_prop_gpu_resource_cache_limit_desc),
                isModified = config.gpuResourceCacheLimit.trim() != default.gpuResourceCacheLimit,
                onReset = { updateConfig(config.copy(gpuResourceCacheLimit = default.gpuResourceCacheLimit), true) }
            ) {
                SkikoTextSettingControl(
                    value = config.gpuResourceCacheLimit,
                    placeholder = stringResource(Res.string.skiko_placeholder_empty_default),
                    validator = SkikoRenderingConfig.Companion::isValidResourceCacheLimit,
                    invalidMessage = stringResource(Res.string.skiko_error_invalid_cache_limit),
                    onCommit = { updateConfig(config.copy(gpuResourceCacheLimit = it), false) }
                )
            }

            // 4. renderingAngleEnabled
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_rendering_angle_enabled_title),
                subtitle = stringResource(Res.string.skiko_prop_rendering_angle_enabled_desc),
                isModified = config.renderingAngleEnabled != default.renderingAngleEnabled,
                onReset = { updateConfig(config.copy(renderingAngleEnabled = default.renderingAngleEnabled), true) }
            ) {
                Switch(
                    checked = config.renderingAngleEnabled,
                    onCheckedChange = { updateConfig(config.copy(renderingAngleEnabled = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 5. macosOpenglEnabled
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_macos_opengl_enabled_title),
                subtitle = stringResource(Res.string.skiko_prop_macos_opengl_enabled_desc),
                isModified = config.macosOpenglEnabled != default.macosOpenglEnabled,
                onReset = { updateConfig(config.copy(macosOpenglEnabled = default.macosOpenglEnabled), true) },
                showBottomDivider = false
            ) {
                Switch(
                    checked = config.macosOpenglEnabled,
                    onCheckedChange = { updateConfig(config.copy(macosOpenglEnabled = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }
        }

        // ── 分组 2：垂直同步与帧缓冲 ──
        SettingSectionCard(
            title = stringResource(Res.string.skiko_section_vsync_title),
            subtitle = stringResource(Res.string.skiko_section_vsync_subtitle),
            initiallyExpanded = true
        ) {
            // 6. vsyncEnabled
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_vsync_enabled_title),
                subtitle = stringResource(Res.string.skiko_prop_vsync_enabled_desc),
                isModified = config.vsyncEnabled != default.vsyncEnabled,
                onReset = { updateConfig(config.copy(vsyncEnabled = default.vsyncEnabled), true) }
            ) {
                Switch(
                    checked = config.vsyncEnabled,
                    onCheckedChange = { updateConfig(config.copy(vsyncEnabled = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 7. vsyncFramelimitFallbackEnabled
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_vsync_framelimit_fallback_enabled_title),
                subtitle = stringResource(Res.string.skiko_prop_vsync_framelimit_fallback_enabled_desc),
                isModified = config.vsyncFramelimitFallbackEnabled != default.vsyncFramelimitFallbackEnabled,
                onReset = { updateConfig(config.copy(vsyncFramelimitFallbackEnabled = default.vsyncFramelimitFallbackEnabled), true) }
            ) {
                Switch(
                    checked = config.vsyncFramelimitFallbackEnabled,
                    onCheckedChange = { updateConfig(config.copy(vsyncFramelimitFallbackEnabled = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 8. buffering
            val defaultBufferingText = stringResource(Res.string.skiko_option_default)
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_buffering_title),
                subtitle = stringResource(Res.string.skiko_prop_buffering_desc),
                isModified = config.buffering != default.buffering,
                onReset = { updateConfig(config.copy(buffering = default.buffering), true) }
            ) {
                DropdownInputField(
                    value = if (config.buffering == SkikoBufferingOption.DEFAULT) defaultBufferingText else config.buffering.propertyValue,
                    onValueChange = {},
                    readOnly = true,
                    items = SkikoBufferingOption.entries,
                    itemLabel = { if (it == SkikoBufferingOption.DEFAULT) defaultBufferingText else it.propertyValue },
                    isSelected = { it == config.buffering },
                    onItemSelected = { selected ->
                        if (config.buffering != selected) {
                            updateConfig(config.copy(buffering = selected), false)
                        }
                    }
                )
            }

            // 9. windowsWaitForFrameVsync
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_windows_wait_for_frame_vsync_title),
                subtitle = stringResource(Res.string.skiko_prop_windows_wait_for_frame_vsync_desc),
                isModified = config.windowsWaitForFrameVsync != default.windowsWaitForFrameVsync,
                onReset = { updateConfig(config.copy(windowsWaitForFrameVsync = default.windowsWaitForFrameVsync), true) }
            ) {
                Switch(
                    checked = config.windowsWaitForFrameVsync,
                    onCheckedChange = { updateConfig(config.copy(windowsWaitForFrameVsync = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 10. macosWaitForPreviousFrameVsync
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_macos_wait_for_previous_frame_vsync_title),
                subtitle = stringResource(Res.string.skiko_prop_macos_wait_for_previous_frame_vsync_desc),
                isModified = config.macosWaitForPreviousFrameVsync != default.macosWaitForPreviousFrameVsync,
                onReset = { updateConfig(config.copy(macosWaitForPreviousFrameVsync = default.macosWaitForPreviousFrameVsync), true) }
            ) {
                Switch(
                    checked = config.macosWaitForPreviousFrameVsync,
                    onCheckedChange = { updateConfig(config.copy(macosWaitForPreviousFrameVsync = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 11. linuxWaitForFrameVsync
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_linux_wait_for_frame_vsync_title),
                subtitle = stringResource(Res.string.skiko_prop_linux_wait_for_frame_vsync_desc),
                isModified = config.linuxWaitForFrameVsync != default.linuxWaitForFrameVsync,
                onReset = { updateConfig(config.copy(linuxWaitForFrameVsync = default.linuxWaitForFrameVsync), true) },
                showBottomDivider = false
            ) {
                Switch(
                    checked = config.linuxWaitForFrameVsync,
                    onCheckedChange = { updateConfig(config.copy(linuxWaitForFrameVsync = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }
        }

        // ── 分组 3：FPS 监控与长帧分析 ──
        SettingSectionCard(
            title = stringResource(Res.string.skiko_section_fps_title),
            subtitle = stringResource(Res.string.skiko_section_fps_subtitle),
            initiallyExpanded = true
        ) {
            // 12. fpsEnabled
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_fps_enabled_title),
                subtitle = stringResource(Res.string.skiko_prop_fps_enabled_desc),
                isModified = config.fpsEnabled != default.fpsEnabled,
                onReset = { updateConfig(config.copy(fpsEnabled = default.fpsEnabled), true) }
            ) {
                Switch(
                    checked = config.fpsEnabled,
                    onCheckedChange = { updateConfig(config.copy(fpsEnabled = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 13. fpsPeriodSeconds
            val fpsPeriodDisplay = if (config.fpsPeriodSeconds % 1.0 == 0.0) {
                config.fpsPeriodSeconds.toLong().toString()
            } else {
                config.fpsPeriodSeconds.toString()
            }
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_fps_period_seconds_title),
                subtitle = stringResource(Res.string.skiko_prop_fps_period_seconds_desc),
                isModified = abs(config.fpsPeriodSeconds - default.fpsPeriodSeconds) > 0.0001,
                onReset = { updateConfig(config.copy(fpsPeriodSeconds = default.fpsPeriodSeconds), true) }
            ) {
                SkikoTextSettingControl(
                    value = fpsPeriodDisplay,
                    placeholder = "2.0",
                    validator = SkikoRenderingConfig.Companion::isValidPositiveDouble,
                    invalidMessage = stringResource(Res.string.skiko_error_invalid_positive_number),
                    onCommit = {
                        it.toDoubleOrNull()?.let { num ->
                            updateConfig(config.copy(fpsPeriodSeconds = num), false)
                        }
                    }
                )
            }

            // 14. fpsLongFramesShow
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_fps_long_frames_show_title),
                subtitle = stringResource(Res.string.skiko_prop_fps_long_frames_show_desc),
                isModified = config.fpsLongFramesShow != default.fpsLongFramesShow,
                onReset = { updateConfig(config.copy(fpsLongFramesShow = default.fpsLongFramesShow), true) }
            ) {
                Switch(
                    checked = config.fpsLongFramesShow,
                    onCheckedChange = { updateConfig(config.copy(fpsLongFramesShow = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 15. fpsLongFramesMillis
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_fps_long_frames_millis_title),
                subtitle = stringResource(Res.string.skiko_prop_fps_long_frames_millis_desc),
                isModified = config.fpsLongFramesMillis.trim() != default.fpsLongFramesMillis,
                onReset = { updateConfig(config.copy(fpsLongFramesMillis = default.fpsLongFramesMillis), true) },
                showBottomDivider = false
            ) {
                SkikoTextSettingControl(
                    value = config.fpsLongFramesMillis,
                    placeholder = stringResource(Res.string.skiko_placeholder_empty_default),
                    validator = SkikoRenderingConfig.Companion::isValidOptionalPositiveDouble,
                    invalidMessage = stringResource(Res.string.skiko_error_invalid_positive_number),
                    onCommit = { updateConfig(config.copy(fpsLongFramesMillis = it), false) }
                )
            }
        }

        // ── 分组 4：窗口集成与资源回收 ──
        SettingSectionCard(
            title = stringResource(Res.string.skiko_section_window_gc_title),
            subtitle = stringResource(Res.string.skiko_section_window_gc_subtitle),
            initiallyExpanded = false
        ) {
            // 16. gcAuto
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_gc_auto_title),
                subtitle = stringResource(Res.string.skiko_prop_gc_auto_desc),
                isModified = config.gcAuto != default.gcAuto,
                onReset = { updateConfig(config.copy(gcAuto = default.gcAuto), true) }
            ) {
                Switch(
                    checked = config.gcAuto,
                    onCheckedChange = { updateConfig(config.copy(gcAuto = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 17. renderingNoEraseBackground
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_rendering_no_erase_background_title),
                subtitle = stringResource(Res.string.skiko_prop_rendering_no_erase_background_desc),
                isModified = config.renderingNoEraseBackground != default.renderingNoEraseBackground,
                onReset = { updateConfig(config.copy(renderingNoEraseBackground = default.renderingNoEraseBackground), true) }
            ) {
                Switch(
                    checked = config.renderingNoEraseBackground,
                    onCheckedChange = { updateConfig(config.copy(renderingNoEraseBackground = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 18. renderingLafGlobal
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_rendering_laf_global_title),
                subtitle = stringResource(Res.string.skiko_prop_rendering_laf_global_desc),
                isModified = config.renderingLafGlobal != default.renderingLafGlobal,
                onReset = { updateConfig(config.copy(renderingLafGlobal = default.renderingLafGlobal), true) }
            ) {
                Switch(
                    checked = config.renderingLafGlobal,
                    onCheckedChange = { updateConfig(config.copy(renderingLafGlobal = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 19. renderingUseScreenMenuBar
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_rendering_use_screen_menu_bar_title),
                subtitle = stringResource(Res.string.skiko_prop_rendering_use_screen_menu_bar_desc),
                isModified = config.renderingUseScreenMenuBar != default.renderingUseScreenMenuBar,
                onReset = { updateConfig(config.copy(renderingUseScreenMenuBar = default.renderingUseScreenMenuBar), true) }
            ) {
                Switch(
                    checked = config.renderingUseScreenMenuBar,
                    onCheckedChange = { updateConfig(config.copy(renderingUseScreenMenuBar = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 20. linuxAutoDpi
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_linux_auto_dpi_title),
                subtitle = stringResource(Res.string.skiko_prop_linux_auto_dpi_desc),
                isModified = config.linuxAutoDpi != default.linuxAutoDpi,
                onReset = { updateConfig(config.copy(linuxAutoDpi = default.linuxAutoDpi), true) }
            ) {
                Switch(
                    checked = config.linuxAutoDpi,
                    onCheckedChange = { updateConfig(config.copy(linuxAutoDpi = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 21. resourcePropertiesEnabled
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_resource_props_title),
                subtitle = stringResource(Res.string.skiko_prop_resource_props_desc),
                isModified = config.resourcePropertiesEnabled != default.resourcePropertiesEnabled,
                onReset = { updateConfig(config.copy(resourcePropertiesEnabled = default.resourcePropertiesEnabled), true) },
                showBottomDivider = false
            ) {
                Switch(
                    checked = config.resourcePropertiesEnabled,
                    onCheckedChange = { updateConfig(config.copy(resourcePropertiesEnabled = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }
        }

        // ── 分组 5：底层路径与诊断日志 ──
        SettingSectionCard(
            title = stringResource(Res.string.skiko_section_diag_title),
            subtitle = stringResource(Res.string.skiko_section_diag_subtitle),
            initiallyExpanded = false
        ) {
            // 22. hardwareInfoEnabled
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_hardware_info_enabled_title),
                subtitle = stringResource(Res.string.skiko_prop_hardware_info_enabled_desc),
                isModified = config.hardwareInfoEnabled != default.hardwareInfoEnabled,
                onReset = { updateConfig(config.copy(hardwareInfoEnabled = default.hardwareInfoEnabled), true) }
            ) {
                Switch(
                    checked = config.hardwareInfoEnabled,
                    onCheckedChange = { updateConfig(config.copy(hardwareInfoEnabled = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 23. winExceptionLoggerEnabled
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_win_exception_logger_enabled_title),
                subtitle = stringResource(Res.string.skiko_prop_win_exception_logger_enabled_desc),
                isModified = config.winExceptionLoggerEnabled != default.winExceptionLoggerEnabled,
                onReset = { updateConfig(config.copy(winExceptionLoggerEnabled = default.winExceptionLoggerEnabled), true) }
            ) {
                Switch(
                    checked = config.winExceptionLoggerEnabled,
                    onCheckedChange = { updateConfig(config.copy(winExceptionLoggerEnabled = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 24. collectStat
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_collect_stat_title),
                subtitle = stringResource(Res.string.skiko_prop_collect_stat_desc),
                isModified = config.collectStat != default.collectStat,
                onReset = { updateConfig(config.copy(collectStat = default.collectStat), true) }
            ) {
                Switch(
                    checked = config.collectStat,
                    onCheckedChange = { updateConfig(config.copy(collectStat = it), false) },
                    colors = MaterialTheme.colorScheme.appSwitchColors()
                )
            }

            // 25. libraryPath
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_library_path_title),
                subtitle = stringResource(Res.string.skiko_prop_library_path_desc),
                isModified = config.libraryPath.trim() != default.libraryPath,
                onReset = { updateConfig(config.copy(libraryPath = default.libraryPath), true) }
            ) {
                SkikoTextSettingControl(
                    value = config.libraryPath,
                    placeholder = stringResource(Res.string.skiko_placeholder_empty_default),
                    validator = { true },
                    invalidMessage = "",
                    onCommit = { updateConfig(config.copy(libraryPath = it), false) }
                )
            }

            // 26. dataPath
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_data_path_title),
                subtitle = stringResource(Res.string.skiko_prop_data_path_desc),
                isModified = config.dataPath.trim() != default.dataPath,
                onReset = { updateConfig(config.copy(dataPath = default.dataPath), true) }
            ) {
                SkikoTextSettingControl(
                    value = config.dataPath,
                    placeholder = stringResource(Res.string.skiko_placeholder_empty_default),
                    validator = { true },
                    invalidMessage = "",
                    onCommit = { updateConfig(config.copy(dataPath = it), false) }
                )
            }

            // 27. dataCleanupDays
            SkikoSettingRowWrapper(
                title = stringResource(Res.string.skiko_prop_data_cleanup_days_title),
                subtitle = stringResource(Res.string.skiko_prop_data_cleanup_days_desc),
                isModified = config.dataCleanupDays != default.dataCleanupDays,
                onReset = { updateConfig(config.copy(dataCleanupDays = default.dataCleanupDays), true) },
                showBottomDivider = false
            ) {
                SkikoTextSettingControl(
                    value = config.dataCleanupDays.toString(),
                    placeholder = "31",
                    validator = SkikoRenderingConfig.Companion::isValidNonNegativeInt,
                    invalidMessage = stringResource(Res.string.skiko_error_invalid_non_negative_int),
                    onCommit = {
                        it.toIntOrNull()?.let { days ->
                            updateConfig(config.copy(dataCleanupDays = days), false)
                        }
                    }
                )
            }
        }
    }

    if (showRestartConfirmDialog) {
        AppConfirmDialog(
            title = stringResource(Res.string.skiko_restart_dialog_title),
            message = stringResource(Res.string.skiko_restart_dialog_message),
            confirmText = stringResource(Res.string.skiko_action_restart_now),
            onConfirm = {
                showRestartConfirmDialog = false
                getPlatform().applyUpdateAndRestart("")
            },
            onDismiss = {
                showRestartConfirmDialog = false
            }
        )
    }
}
