package com.uiforge.ui.uistudio.dialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.model.cert.CertTrustStatus
import com.uiforge.model.cert.CertTrustTarget
import com.uiforge.model.cert.LocalSslCertStatus
import com.uiforge.model.export.AtlasMetadataFormat
import com.uiforge.model.export.UIExportConfig
import com.uiforge.model.export.UIExportFormat
import com.uiforge.model.gameproject.GameProjectKind
import com.uiforge.service.cert.LocalSslCertBridge
import com.uiforge.service.cert.createLocalSslCertBridge
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.UIStudioViewModel
import com.uiforge.ui.uistudio.dialog.component.ActivationLogConsole
import com.uiforge.ui.uistudio.dialog.component.ActivationProjectSection
import com.uiforge.ui.uistudio.dialog.component.AtlasExportConfigSection
import com.uiforge.ui.uistudio.dialog.component.ExportFormatCard
import com.uiforge.ui.uistudio.dialog.component.GithubTokenConfigSection
import com.uiforge.ui.uistudio.dialog.component.MainPageConfigSection
import com.uiforge.ui.uistudio.dialog.component.PreviewHttpsConfigSection
import com.uiforge.ui.uistudio.dialog.component.PreviewParamsConfigSection
import com.uiforge.utils.Toast
import com.uiforge.utils.rememberFilePicker
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * UI Studio 游戏项目关联激活与纯代码资源导出一体化融合弹窗组件 (GameProjectActivationDialog)。
 *
 * 核心功能融合：
 * 1. 游戏项目名称与宿主机外部物理保存目录设定（含私有缓存目录拦截防呆）；
 * 2. 智能工程特征探测（完整已有项目 / 半成品源码 / 全新脚手架）；
 * 3. 纯代码 UIFactory 资源导出二元编码格式定制 (明文 JSON / 二进制压缩包)；
 * 4. 首次使用时由系统自动弹出引导，确认后持久化记忆并作为后续默认导出模式；
 * 5. 全套环境检测、自动安装、脚手架写入与流式终端日志查看。
 */
@Composable
fun GameProjectActivationDialog(
    viewModel: UIStudioViewModel,
    templateRepo: TemplateRepository,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val state = viewModel.state
    val currentProject = state.project
    val initialProjectName = currentProject?.projectId ?: "NewGameProject"
    val defaultProjectName = if (currentProject?.gameProjectPath.isNullOrBlank()) {
        "${initialProjectName}_Runtime"
    } else {
        initialProjectName
    }

    var inputProjectName by remember { mutableStateOf(defaultProjectName) }
    var inputParentPath by remember {
        val existingPath = currentProject?.gameProjectPath?.replace('\\', '/')
        val defaultParent = if (!existingPath.isNullOrBlank()) {
            existingPath.substringBeforeLast('/', "").ifBlank { existingPath }
        } else {
            val sanitized = (currentProject?.projectId ?: initialProjectName).trim().replace(" ", "_")
            (currentProject?.projectDir?.takeIf { it.isNotBlank() }
                ?: com.uiforge.utils.GlobalAppEnv.resolveProjectDir(sanitized))
                .replace('\\', '/')
                .trimEnd('/')
        }
        mutableStateOf(defaultParent)
    }

    // 导出格式与图集打包选择状态 (从工程持久化配置中恢复默认值)
    val existingExportConfig = currentProject?.exportConfig ?: UIExportConfig()
    var selectedFormat by remember { mutableStateOf(existingExportConfig.format) }
    var packAtlas by remember { mutableStateOf(existingExportConfig.packAtlas) }
    var atlasMaxSize by remember { mutableStateOf(existingExportConfig.atlasMaxSize.takeIf { it > 0 } ?: 2048) }
    var atlasPadding by remember { mutableStateOf(existingExportConfig.atlasPadding) }
    var atlasPowerOfTwo by remember { mutableStateOf(existingExportConfig.atlasPowerOfTwo) }
    var atlasMetadataFormat by remember { mutableStateOf(existingExportConfig.atlasMetadataFormat) }
    var atlasSingleMetadata by remember { mutableStateOf(existingExportConfig.atlasSingleMetadata) }
    var mainPageId by remember { mutableStateOf(existingExportConfig.mainPageId) }
    var previewParams by remember { mutableStateOf(existingExportConfig.previewParams) }
    var useHttps by remember { mutableStateOf(existingExportConfig.useHttps) }
    var isCertDialogVisible by remember { mutableStateOf(false) }
    var certStatus by remember { mutableStateOf<LocalSslCertStatus?>(null) }
    val certBridge = remember { createLocalSslCertBridge() }
    val coroutineScope = rememberCoroutineScope()
    var isCertInstallConfirmVisible by remember { mutableStateOf(false) }
    var certNeedsEnvInstall by remember { mutableStateOf(false) }
    var isCertInstalling by remember { mutableStateOf(false) }
    var certInstallStep by remember { mutableStateOf(0) }
    var certInstallTotalSteps by remember { mutableStateOf(4) }
    var certInstallMessage by remember { mutableStateOf("") }
    var pendingCertInstallError by remember { mutableStateOf<String?>(null) }
    var pendingEnvInstallError by remember { mutableStateOf<String?>(null) }

    val certUnsupportedMsg = stringResource(Res.string.ssl_cert_unsupported_msg)
    val certStepProbeMsg = stringResource(Res.string.https_auto_install_step_probe)
    val certStepEnvMsg = stringResource(Res.string.https_auto_install_step_env)
    val certStepGenerateMsg = stringResource(Res.string.https_auto_install_step_generate)
    val certStepPublishMsg = stringResource(Res.string.https_auto_install_step_publish)
    val certInstallSuccessToast = stringResource(Res.string.https_auto_install_success_toast)

    if (pendingCertInstallError != null) {
        val errMsg = stringResource(Res.string.https_auto_install_failed_toast, pendingCertInstallError.orEmpty())
        LaunchedEffect(pendingCertInstallError) {
            Toast.show(errMsg, ToastType.ERROR)
            pendingCertInstallError = null
        }
    }

    if (pendingEnvInstallError != null) {
        val errMsg = stringResource(Res.string.https_auto_install_env_failed_msg, pendingEnvInstallError.orEmpty())
        LaunchedEffect(pendingEnvInstallError) {
            Toast.show(errMsg, ToastType.ERROR)
            pendingEnvInstallError = null
        }
    }

    fun isCertReadyAndTrusted(status: LocalSslCertStatus): Boolean =
        status.hasRootCa && status.hasLeafCert && (
            status.trustResults.find { it.target == CertTrustTarget.WINDOWS_CURRENT_USER }?.status == CertTrustStatus.TRUSTED ||
            status.trustResults.any { it.status == CertTrustStatus.TRUSTED }
        )

    var isConsoleFullscreen by remember { mutableStateOf(false) }
    var githubToken by remember(state.isGameActivationDialogVisible) { mutableStateOf("") }
    var isGithubTokenConfigured by remember(state.isGameActivationDialogVisible) { mutableStateOf(false) }
    var showGithubTokenError by remember(state.isGameActivationDialogVisible) { mutableStateOf(false) }
    LaunchedEffect(state.isGameActivationDialogVisible) {
        isGithubTokenConfigured = viewModel.scaffoldBridge.isGithubPackagesTokenConfigured()
        try {
            certStatus = certBridge.probeStatus()
        } catch (_: Throwable) {}
    }
    val copyToClipboard = rememberClipboardAction()

    val finalProjectDirectory = remember(inputParentPath, inputProjectName) {
        val cleanParent = inputParentPath.trim().replace('\\', '/').trimEnd('/')
        val cleanName = inputProjectName.trim()
        when {
            cleanParent.isNotBlank() && cleanName.isNotBlank() -> "$cleanParent/$cleanName"
            cleanParent.isNotBlank() -> cleanParent
            else -> ""
        }
    }

    val parentEmptyErrorMsg = stringResource(Res.string.game_activation_path_parent_empty_error)
    val nameEmptyErrorMsg = stringResource(Res.string.game_activation_project_name_blank_error)
    val pathErrorMsg = remember(inputParentPath, inputProjectName, finalProjectDirectory, parentEmptyErrorMsg, nameEmptyErrorMsg) {
        when {
            inputParentPath.isBlank() -> parentEmptyErrorMsg
            inputProjectName.isBlank() -> nameEmptyErrorMsg
            else -> viewModel.scaffoldBridge.validateGamePath(finalProjectDirectory)
        }
    }
    val isPathValid = pathErrorMsg == null

    // 智能探测当前路径下是否已有成熟工程或源码（随弹窗打开与激活状态实时刷新，不复用陈旧磁盘探测）
    val inspection = remember(finalProjectDirectory, isPathValid, state.isGameActivationDialogVisible, state.isGameActivating) {
        if (isPathValid && finalProjectDirectory.isNotBlank()) {
            viewModel.scaffoldBridge.inspectGameProject(finalProjectDirectory)
        } else null
    }

    LaunchedEffect(inspection?.detectedName) {
        val detected = inspection?.detectedName
        if (!detected.isNullOrBlank() && inputProjectName == defaultProjectName) {
            inputProjectName = detected
        }
    }

    val isCompleteProjectTop = inspection?.kind == GameProjectKind.COMPLETE_PROJECT
    val isAlreadyActivatedTop = inspection?.kind == GameProjectKind.ALREADY_ACTIVATED
    val isGithubTokenRequired = !isAlreadyActivatedTop && !isCompleteProjectTop

    val isActivating = state.isGameActivating
    val canConfirm = isPathValid && inputProjectName.isNotBlank() && !isActivating
    val logListState = rememberLazyListState()

    val dirPicker = rememberFilePicker(
        title = stringResource(Res.string.gp_form_save_path_pick),
        isFolder = true,
        onResult = { selectedPath ->
            if (!selectedPath.isNullOrBlank()) inputParentPath = selectedPath.replace('\\', '/').trimEnd('/')
        }
    )

    LaunchedEffect(state.gameActivationLogs.size) {
        if (state.gameActivationLogs.isNotEmpty()) logListState.animateScrollToItem(state.gameActivationLogs.size - 1)
    }

    val dialogWidth = if (isConsoleFullscreen) spacing.dialogHugeWidth else spacing.dialogLargeWidth

    AppDraggableAlertDialog(
        onDismissRequest = { if (!isActivating) viewModel.gameExport.dismissGameActivationDialog() },
        modifier = modifier.width(dialogWidth),
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                    Icon(Icons.Default.Tune, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(spacing.large))
                    Text(
                        text = stringResource(Res.string.export_settings_dialog_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)) {
                    AppIconButton(
                        imageVector = if (isConsoleFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        onClick = { isConsoleFullscreen = !isConsoleFullscreen },
                        tier = AppIconButtonTier.STANDARD,
                        tooltip = stringResource(if (isConsoleFullscreen) Res.string.game_activation_console_exit_fullscreen else Res.string.game_activation_console_fullscreen)
                    )
                    AppIconButton(
                        imageVector = Icons.Default.Close,
                        onClick = { if (!isActivating) viewModel.gameExport.dismissGameActivationDialog() },
                        enabled = !isActivating,
                        tier = AppIconButtonTier.STANDARD,
                        tooltip = stringResource(Res.string.game_activation_btn_cancel)
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = spacing.small),
                verticalArrangement = Arrangement.spacedBy(spacing.medium)
            ) {
                if (!isConsoleFullscreen) {
                    val fixedContentHeight = (spacing.viewportHeight * 0.80f).coerceIn(480.dp, (spacing.viewportHeight * 0.85f).coerceAtLeast(480.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(fixedContentHeight)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(spacing.medium)
                    ) {
                        // 顶部说明提示条（Unity / Figma 工业中性深炭灰风格）
                        Surface(
                            shape = RoundedCornerShape(spacing.small),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(spacing.small),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.small)
                            ) {
                                Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(spacing.iconStandardSize))
                                Text(stringResource(Res.string.game_activation_dialog_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        // 板块一：游戏工程关联物理路径与智能特征探测
                        ActivationProjectSection(
                            inputProjectName = inputProjectName, onProjectNameChange = { inputProjectName = it },
                            inputParentPath = inputParentPath, onParentPathChange = { inputParentPath = it },
                            finalProjectDirectory = finalProjectDirectory, isPathValid = isPathValid,
                            pathErrorMsg = pathErrorMsg, isActivating = isActivating, inspection = inspection,
                            showInspectionCard = false,
                            onPickDirectory = dirPicker, onCopyFullPath = { text, toast -> copyToClipboard(text, toast) }
                        )

                        // 板块二：主入口界面 (Main JSON, type == panel) 选择与持久化缓存
                        MainPageConfigSection(
                            pages = currentProject?.studioPages.orEmpty(),
                            folders = currentProject?.studioViewFolders.orEmpty(),
                            selectedMainPageId = mainPageId,
                            onMainPageChange = { mainPageId = it },
                            inspection = inspection
                        )

                        if (isGithubTokenRequired) {
                            GithubTokenConfigSection(
                                token = githubToken,
                                onTokenChange = {
                                    githubToken = it
                                    if (it.isNotBlank()) showGithubTokenError = false
                                },
                                isRequired = !isGithubTokenConfigured,
                                isConfigured = isGithubTokenConfigured,
                                showError = showGithubTokenError && githubToken.isBlank() && !isGithubTokenConfigured,
                                enabled = !isActivating
                            )
                        }

                        // 板块三：运行预览 URL 参数配置与缓存
                        PreviewParamsConfigSection(
                            params = previewParams,
                            onParamsChange = { previewParams = it }
                        )

                        // 板块三点一：HTTPS 协议与本地证书配置
                        PreviewHttpsConfigSection(
                            useHttps = useHttps,
                            onUseHttpsChange = { enabled ->
                                if (!enabled) {
                                    useHttps = false
                                } else {
                                    useHttps = true
                                    coroutineScope.launch {
                                        val probed = try {
                                            certBridge.probeStatus()
                                        } catch (_: Throwable) {
                                            null
                                        }
                                        if (probed == null || !probed.isSupported) {
                                            useHttps = false
                                            Toast.show(certUnsupportedMsg, ToastType.ERROR)
                                        } else if (isCertReadyAndTrusted(probed)) {
                                            useHttps = true
                                            certStatus = probed
                                        } else {
                                            certStatus = probed
                                            certNeedsEnvInstall = !probed.opensslAvailable
                                            isCertInstallConfirmVisible = true
                                        }
                                    }
                                }
                            },
                            certStatus = certStatus,
                            onOpenCertDialog = { isCertDialogVisible = true }
                        )

                        // 板块四：纯代码 UIFactory 资源导出格式定制
                        Text(
                            text = stringResource(Res.string.export_settings_format_section),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                            ExportFormatCard(
                                title = stringResource(Res.string.export_format_plain_title),
                                description = stringResource(Res.string.export_format_plain_desc),
                                icon = Icons.Default.Description,
                                tag = stringResource(Res.string.export_format_plain_tag),
                                isSelected = selectedFormat == UIExportFormat.PLAIN_JSON,
                                onClick = { selectedFormat = UIExportFormat.PLAIN_JSON },
                                modifier = Modifier.weight(1f)
                            )
                            ExportFormatCard(
                                title = stringResource(Res.string.export_format_binary_title),
                                description = stringResource(Res.string.export_format_binary_desc),
                                icon = Icons.Default.Bolt,
                                tag = stringResource(Res.string.export_format_binary_tag),
                                isSelected = selectedFormat == UIExportFormat.BINARY,
                                onClick = { selectedFormat = UIExportFormat.BINARY },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // 板块五：图集打包导出选项
                        AtlasExportConfigSection(
                            packAtlas = packAtlas,
                            onPackAtlasChange = { packAtlas = it },
                            atlasMaxSize = atlasMaxSize,
                            onAtlasMaxSizeChange = { atlasMaxSize = it },
                            atlasPadding = atlasPadding,
                            onAtlasPaddingChange = { atlasPadding = it },
                            atlasPowerOfTwo = atlasPowerOfTwo,
                            onAtlasPowerOfTwoChange = { atlasPowerOfTwo = it },
                            atlasMetadataFormat = atlasMetadataFormat,
                            onAtlasMetadataFormatChange = { atlasMetadataFormat = it },
                            atlasSingleMetadata = atlasSingleMetadata,
                            onAtlasSingleMetadataChange = { atlasSingleMetadata = it }
                        )
                    }
                } else {
                    // 全屏模式下展示紧凑单行状态摘要
                    Surface(
                        shape = RoundedCornerShape(spacing.small),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.medium, vertical = spacing.small),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.small),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Folder, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(spacing.iconStandardSize))
                                Text(
                                    text = stringResource(Res.string.game_activation_console_summary, inputProjectName, finalProjectDirectory, selectedFormat.name),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            AppButton(
                                onClick = { isConsoleFullscreen = false },
                                text = stringResource(Res.string.game_activation_console_exit_fullscreen),
                                icon = Icons.Default.FullscreenExit,
                                tier = AppButtonTier.COMPACT,
                                variant = AppButtonVariant.GHOST,
                                tooltip = stringResource(Res.string.game_activation_console_exit_fullscreen)
                            )
                        }
                    }
                }

                // 激活流水线进度与日志展示区域
                ActivationLogConsole(
                    isActivating = isActivating, currentStep = state.gameActivationStep,
                    totalSteps = state.gameActivationTotalSteps, statusMessage = state.gameActivationMessage,
                    logs = state.gameActivationLogs, isConsoleFullscreen = isConsoleFullscreen,
                    onToggleFullscreen = { isConsoleFullscreen = !isConsoleFullscreen },
                    onCopyLogs = { text, toast -> copyToClipboard(text, toast) }, logListState = logListState
                )

                if (!state.gameActivationError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(spacing.small),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(spacing.small),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.small)
                        ) {
                            Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(spacing.iconStandardSize))
                            Text(state.gameActivationError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }
        },
        confirmButton = {
            val isCompleteProject = inspection?.kind == GameProjectKind.COMPLETE_PROJECT
            val isSourceProject = inspection?.kind == GameProjectKind.PARTIAL_SOURCE_PROJECT
            val isAlreadyActivated = inspection?.kind == GameProjectKind.ALREADY_ACTIVATED

            val updatedExportConfig = existingExportConfig.copy(
                format = selectedFormat,
                packAtlas = packAtlas,
                atlasMaxSize = atlasMaxSize,
                atlasPadding = atlasPadding,
                atlasPowerOfTwo = atlasPowerOfTwo,
                atlasMetadataFormat = atlasMetadataFormat,
                atlasSingleMetadata = atlasSingleMetadata,
                mainPageId = mainPageId,
                previewParams = previewParams,
                useHttps = useHttps
            )

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                AppButton(
                    onClick = {
                        viewModel.gameExport.updateGameProjectAndExportConfig(finalProjectDirectory, updatedExportConfig, templateRepo)
                        viewModel.gameExport.dismissGameActivationDialog()
                    },
                    text = stringResource(Res.string.export_settings_btn_save), tier = AppButtonTier.STANDARD,
                    variant = AppButtonVariant.OUTLINED, enabled = canConfirm,
                    tooltip = stringResource(Res.string.export_settings_btn_save_tip)
                )

                val defaultActivatingText = stringResource(Res.string.game_activation_step_installing_deps)
                val confirmText = if (isActivating) {
                    state.gameActivationMessage.ifBlank { defaultActivatingText }
                } else {
                    stringResource(
                        when {
                            isAlreadyActivated -> Res.string.export_settings_btn_save_and_export
                            isCompleteProject -> Res.string.game_activation_btn_bind_existing
                            isSourceProject -> Res.string.game_activation_btn_build_existing
                            else -> Res.string.game_activation_btn_confirm
                        }
                    )
                }
                val confirmIcon = when {
                    isActivating -> null
                    isAlreadyActivated -> Icons.Default.PlayArrow
                    isCompleteProject -> Icons.Default.Link
                    isSourceProject -> Icons.Default.Build
                    else -> Icons.Default.PlayArrow
                }

                AppButton(
                    onClick = {
                        when {
                            isAlreadyActivated -> viewModel.gameExport.exportAndPreviewGame(finalProjectDirectory, updatedExportConfig, templateRepo)
                            isCompleteProject -> viewModel.gameExport.bindExistingGameProject(templateRepo, inputProjectName.trim(), finalProjectDirectory, updatedExportConfig)
                            else -> {
                                val trimmedToken = githubToken.trim()
                                if (trimmedToken.isEmpty() && !isGithubTokenConfigured) {
                                    showGithubTokenError = true
                                } else {
                                    if (trimmedToken.isNotEmpty()) {
                                        viewModel.scaffoldBridge.saveGithubPackagesToken(trimmedToken)
                                        isGithubTokenConfigured = true
                                    }
                                    viewModel.gameExport.activateGameProject(
                                        templateRepo,
                                        inputProjectName.trim(),
                                        finalProjectDirectory,
                                        updatedExportConfig,
                                        githubToken = trimmedToken.ifEmpty { null }
                                    )
                                }
                            }
                        }
                    },
                    text = confirmText,
                    icon = confirmIcon,
                    tier = AppButtonTier.STANDARD,
                    variant = AppButtonVariant.PRIMARY,
                    enabled = canConfirm,
                    isLoading = isActivating,
                    tooltip = stringResource(if (isAlreadyActivated) Res.string.export_settings_btn_save_and_export_tip else Res.string.game_activation_btn_confirm_tip)
                )
            }
        },
        dismissButton = {
            if (!isActivating && !currentProject?.gameProjectPath.isNullOrBlank()) {
                AppButton(
                    onClick = { viewModel.gameExport.clearGameProjectPath(templateRepo) },
                    text = stringResource(Res.string.game_activation_btn_clear_config),
                    tier = AppButtonTier.STANDARD,
                    variant = AppButtonVariant.DESTRUCTIVE_OUTLINED,
                    tooltip = stringResource(Res.string.game_activation_btn_clear_config_tip)
                )
            }
        }
    )

    if (isCertDialogVisible) {
        LocalSslCertDialog(
            onDismiss = { isCertDialogVisible = false },
            onStatusChanged = { certStatus = it }
        )
    }

    if (isCertInstallConfirmVisible) {
        val confirmMsg = if (certNeedsEnvInstall) {
            stringResource(Res.string.https_auto_install_confirm_msg_with_env)
        } else {
            stringResource(Res.string.https_auto_install_confirm_msg)
        }
        AppConfirmDialog(
            title = stringResource(Res.string.https_auto_install_confirm_title),
            message = confirmMsg,
            confirmText = stringResource(Res.string.https_auto_install_confirm_btn),
            isDestructive = false,
            onConfirm = {
                isCertInstallConfirmVisible = false
                isCertInstalling = true
                certInstallTotalSteps = 4
                coroutineScope.launch {
                    try {
                        // 步骤 1 / 4：探测本机环境与证书状态
                        certInstallStep = 1
                        certInstallMessage = certStepProbeMsg
                        var probed = certBridge.probeStatus()
                        certStatus = probed

                        // 步骤 2 / 4：缺少 OpenSSL 时自动安装环境
                        certInstallStep = 2
                        certInstallMessage = certStepEnvMsg
                        if (!probed.opensslAvailable) {
                            val envResult = certBridge.ensureEnvironment { msg ->
                                if (msg.isNotBlank()) certInstallMessage = msg
                            }
                            val updatedStatus = envResult.getOrElse { error ->
                                useHttps = false
                                pendingEnvInstallError = error.message ?: "unknown"
                                return@launch
                            }
                            probed = updatedStatus
                            certStatus = updatedStatus
                        }

                        // 步骤 3 / 4：签发本地 Root CA 与服务端叶子证书
                        certInstallStep = 3
                        certInstallMessage = certStepGenerateMsg
                        val generated = certBridge.ensureCertificates(
                            sanEntries = LocalSslCertBridge.DEFAULT_SAN_ENTRIES,
                            rotateRootCa = false
                        ).getOrThrow()
                        certStatus = generated

                        // 步骤 4 / 4：发布根证书到本地信任库
                        certInstallStep = 4
                        certInstallMessage = certStepPublishMsg
                        val targets = generated.trustResults
                            .filter { it.status != CertTrustStatus.UNSUPPORTED }
                            .map { it.target }
                            .toSet()
                            .ifEmpty { setOf(CertTrustTarget.WINDOWS_CURRENT_USER) }
                        val publishResult = certBridge.publishTrust(targets)
                        val finalStatus = certBridge.probeStatus()
                        certStatus = finalStatus

                        publishResult.fold(
                            onSuccess = { probeResults ->
                                val failures = probeResults.filter { it.status == CertTrustStatus.FAILED }
                                if (failures.isNotEmpty()) {
                                    val failedDetails = failures.mapNotNull {
                                        it.detail?.takeIf { d -> d.isNotBlank() } ?: "${it.displayName}: ${it.status}"
                                    }
                                    Toast.show(failedDetails.joinToString("; "), ToastType.ERROR)
                                }
                            },
                            onFailure = { error ->
                                Toast.show(error.message ?: "发布信任库部分失败", ToastType.ERROR)
                            }
                        )

                        useHttps = true
                        Toast.show(certInstallSuccessToast, ToastType.SUCCESS)
                    } catch (e: Throwable) {
                        useHttps = false
                        pendingCertInstallError = e.message ?: "unknown"
                    } finally {
                        isCertInstalling = false
                    }
                }
            },
            onDismiss = {
                isCertInstallConfirmVisible = false
                useHttps = false
            }
        )
    }

    if (isCertInstalling) {
        CertInstallProgressDialog(
            step = certInstallStep,
            totalSteps = certInstallTotalSteps,
            message = certInstallMessage
        )
    }
}

/**
 * 本地 SSL 证书自动安装与发布进度弹窗
 */
@Composable
private fun CertInstallProgressDialog(
    step: Int,
    totalSteps: Int,
    message: String,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    AppDraggableAlertDialog(
        onDismissRequest = {},
        confirmButton = {},
        modifier = modifier.width(spacing.dialogMediumWidth),
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        ),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(spacing.large)
                )
                Text(
                    text = stringResource(Res.string.https_auto_install_progress_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = spacing.small),
                verticalArrangement = Arrangement.spacedBy(spacing.medium)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.medium)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 3.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(Res.string.https_auto_install_progress_step, step, totalSteps),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    )
}
