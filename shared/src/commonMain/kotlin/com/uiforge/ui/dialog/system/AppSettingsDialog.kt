package com.uiforge.ui.dialog.system

import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.dialog.system.settings.*
import com.uiforge.ui.dialog.system.settings.ServerAndCertSettings
import com.uiforge.service.game.createEmbeddedPreviewBridge
import com.uiforge.extension.AppExtensionSlots
import com.uiforge.extension.LocalAppExtensionRegistry
import com.uiforge.extension.SettingsCategoryExtension
import com.uiforge.extension.SettingsExtensionContext

import androidx.compose.foundation.*
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.component.tip
import androidx.compose.foundation.gestures.*
import com.uiforge.ui.common.VerticalScrollbarAdapter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.draggableDialogHandle
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import uiforge.composeapp.generated.resources.*
import com.uiforge.ProjectConfig
import com.uiforge.ResizeHorizontalIcon
import org.jetbrains.compose.resources.stringResource
import com.uiforge.model.app.*
import androidx.compose.material3.HorizontalDivider
import kotlinx.coroutines.launch
import org.jetbrains.skiko.hostOs

/**
 * 应用程序全局设置对话框。
 *
 * 包含常规、AI、环境、快捷键和关于等多个设置分类面板的切换和展示。
 *
 * @param globalState 全局状态管理对象，包含各项底层设置的当前状态
 * @param appViewModel 全局 App 视图模型，负责全局操作状态的下发
 * @param settingsViewModel 设置相关的业务逻辑视图模型，控制通用/AI/快捷键持久化配置
 * @param envViewModel 环境依赖与包管理的视图模型，维护核心依赖检测和 Python 生态状态
 * @param updateViewModel 应用程序检查更新的视图模型，负责升级检测和升级动作触发
 * @param initialCategory 打开对话框时默认选中的设置分类。
 * @param onDismiss 关闭对话框的回调。
 * @param onLanguageChanged 语言改变时的回调，用于通知父组件刷新资源
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsDialog(
    globalState: com.uiforge.state.app.AppGlobalState,
    appViewModel: com.uiforge.viewmodel.AppViewModel,
    settingsViewModel: com.uiforge.viewmodel.AppSettingsViewModel,
    envViewModel: com.uiforge.viewmodel.AppEnvViewModel,
    updateViewModel: com.uiforge.viewmodel.AppUpdateViewModel,
    initialCategory: SettingCategory = SettingCategory.GENERAL,
    initialExtensionCategoryId: String? = null,
    onDismiss: () -> Unit,
    onLanguageChanged: () -> Unit
) {
    val isPc = remember { hostOs.isWindows || hostOs.isMacOS || hostOs.isLinux }
    val spacing = LocalAppSpacing.current
    val registry = LocalAppExtensionRegistry.current

    var currentJvmXmx by remember { mutableStateOf("2G") }
    val configManager = remember { settingsViewModel.getConfigManager() }
    LaunchedEffect(Unit) {
        currentJvmXmx = configManager.loadJvmXmx()
    }

    val extensionContext = remember(
        globalState,
        appViewModel,
        settingsViewModel,
        envViewModel,
        updateViewModel,
        onDismiss,
        onLanguageChanged
    ) {
        SettingsExtensionContext(
            globalState = globalState,
            appViewModel = appViewModel,
            settingsViewModel = settingsViewModel,
            envViewModel = envViewModel,
            updateViewModel = updateViewModel,
            onDismiss = onDismiss,
            onLanguageChanged = onLanguageChanged
        )
    }

    val builtInCategories = remember(currentJvmXmx, isPc) {
        SettingCategory.entries.map { category ->
            SettingsCategoryExtension(
                id = category.name,
                title = { stringResource(category.labelRes) },
                icon = category.icon,
                isVisible = {
                    when (category) {
                        SettingCategory.SHORTCUTS -> isPc
                        SettingCategory.BROWSER -> createEmbeddedPreviewBridge().isPlatformSupported()
                        else -> true
                    }
                },
                content = { ctx ->
                    when (category) {
                        SettingCategory.GENERAL -> GeneralSettings(
                            globalState = ctx.globalState,
                            currentJvmXmx = currentJvmXmx,
                            appViewModel = ctx.appViewModel,
                            settingsViewModel = ctx.settingsViewModel,
                            onLanguageChanged = ctx.onLanguageChanged,
                            extensionContext = ctx
                        )
                        SettingCategory.AI -> AISettings(
                            globalState = ctx.globalState,
                            appViewModel = ctx.appViewModel,
                            settingsViewModel = ctx.settingsViewModel
                        )
                        SettingCategory.PROMPTS -> PromptSettings(
                            appViewModel = ctx.appViewModel
                        )
                        SettingCategory.ENVIRONMENT -> EnvironmentSettings(
                            envViewModel = ctx.envViewModel
                        )
                        SettingCategory.SERVER -> ServerAndCertSettings(
                            globalState = ctx.globalState,
                            settingsViewModel = ctx.settingsViewModel
                        )
                        SettingCategory.BROWSER -> BrowserSettings(
                            settingsViewModel = ctx.settingsViewModel
                        )
                        SettingCategory.SHORTCUTS -> ShortcutSettings(
                            globalState = ctx.globalState,
                            appViewModel = ctx.appViewModel,
                            settingsViewModel = ctx.settingsViewModel
                        )
                        SettingCategory.DIAGNOSTICS -> DiagnosticsSettings(
                            globalState = ctx.globalState,
                            appViewModel = ctx.appViewModel,
                            settingsViewModel = ctx.settingsViewModel
                        )
                        SettingCategory.ABOUT -> AboutSection(
                            updateViewModel = ctx.updateViewModel,
                            updateCheckIntervalMinutes = ctx.globalState.updateCheckIntervalMinutes,
                            onUpdateCheckIntervalChange = { ctx.appViewModel.setUpdateCheckIntervalMinutes(it) },
                            onRerunOnboarding = {
                                onDismiss()
                                ctx.appViewModel.openOnboardingWizard()
                            }
                        )
                    }
                }
            )
        }
    }

    val visibleCategories = remember(registry, builtInCategories) {
        registry.mergeOrdered(AppExtensionSlots.SETTINGS_CATEGORIES, builtInCategories).filter { it.isVisible() }
    }

    var selectedCategoryId by remember(initialExtensionCategoryId, initialCategory) {
        mutableStateOf(
            initialExtensionCategoryId ?: if (!isPc && initialCategory == SettingCategory.SHORTCUTS) SettingCategory.GENERAL.name else initialCategory.name
        )
    }

    val activeCategoryId = if (visibleCategories.any { it.id == selectedCategoryId }) {
        selectedCategoryId
    } else {
        visibleCategories.firstOrNull()?.id ?: selectedCategoryId
    }

    LaunchedEffect(Unit) {
        com.uiforge.utils.AppLogger.d("AppSettingsDialog", "Current Project Version: ${ProjectConfig.VERSION}")
    }

    val draggableState = rememberDraggableDialogState(
        resizable = true,
        cacheKey = "app_settings_dialog",
        minWidth = 720.dp,
        minHeight = 480.dp,
        initialWidthRatio = 0.70f,
        initialHeightRatio = 0.80f
    )

    AppDraggableDialog(
        onDismissRequest = onDismiss,
        state = draggableState
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = AppShapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header 顶栏 (工业流线徽章与拖拽手柄)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .draggableDialogHandle(draggableState)
                            .padding(horizontal = spacing.large, vertical = spacing.medium),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = AppShapes.small,
                                color = MaterialTheme.colorScheme.selectedBackground,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.selectedBorder),
                                modifier = Modifier.size(30.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Settings,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(spacing.medium))
                            Text(
                                text = stringResource(Res.string.settings_app_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        AppIconButton(
                            imageVector = Icons.Default.Close,
                            onClick = onDismiss,
                            tier = AppIconButtonTier.STANDARD,
                            variant = AppIconButtonVariant.GHOST,
                            tooltip = "关闭设置"
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f), thickness = 0.5.dp)

                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        // 1. 左侧导航栏：工业流线紧凑侧边栏 (200dp 宽度)
                        Surface(
                            modifier = Modifier.width(200.dp).fillMaxHeight(),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.20f)
                        ) {
                            val leftScrollState = rememberScrollState()
                            Box(modifier = Modifier.fillMaxSize()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(leftScrollState)
                                        .padding(
                                            start = spacing.extraSmall,
                                            end = spacing.extraSmall,
                                            top = spacing.large,
                                            bottom = spacing.small
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    visibleCategories.forEach { category ->
                                        val isSelected = activeCategoryId == category.id
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(36.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable { selectedCategoryId = category.id },
                                            color = if (isSelected) MaterialTheme.colorScheme.selectedBackground else Color.Transparent
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxSize(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                // 左侧 3dp 垂直高光指示胶囊
                                                Box(
                                                    modifier = Modifier
                                                        .width(3.dp)
                                                        .height(16.dp)
                                                        .clip(RoundedCornerShape(1.5.dp))
                                                        .background(if (isSelected) MaterialTheme.colorScheme.selectedBorder else Color.Transparent)
                                                )
                                                Spacer(Modifier.width(9.dp))
                                                Icon(
                                                    imageVector = category.icon,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                    tint = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                                                )
                                                Spacer(Modifier.width(10.dp))
                                                Text(
                                                    text = category.title(),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                                VerticalScrollbarAdapter(
                                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                                    scrollState = leftScrollState
                                )
                            }
                        }

                        // 垂直精致分割线
                        VerticalDivider(
                            modifier = Modifier.fillMaxHeight(),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                            thickness = 0.5.dp
                        )

                        // 2. 右侧主工作区：铺满剩余全部空间 (weight 1f)，空间充裕舒展
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            val rightScrollState = rememberScrollState()

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rightScrollState)
                                    .padding(spacing.large),
                                verticalArrangement = Arrangement.spacedBy(spacing.large)
                            ) {
                                val activeCategory = visibleCategories.firstOrNull { it.id == activeCategoryId }
                                activeCategory?.content?.invoke(extensionContext)
                            }
                            VerticalScrollbarAdapter(
                                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                                scrollState = rightScrollState
                            )
                        }
                    }
                }
            }
        }
    }
