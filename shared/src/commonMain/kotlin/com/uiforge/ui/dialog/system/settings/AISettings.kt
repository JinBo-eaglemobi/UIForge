package com.uiforge.ui.dialog.system.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import uiforge.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.formatTimestamp
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.model.ai.AiModelGroup
import com.uiforge.model.ai.AiModelResolver
import com.uiforge.model.app.*
import com.uiforge.service.ai.AiModelRegistry
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.DropdownInputField
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.component.ToastType
import com.uiforge.utils.Toast
import com.uiforge.ui.dialog.system.settings.component.SettingSectionCard
import com.uiforge.ui.dialog.system.settings.component.SettingItemRow
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.appSwitchColors

/**
 * AI 相关设置区块 (工业流线风格重塑版)。
 *
 * 覆盖：Gemini API 密钥、通信协议架构、生图专属模型自动切换、默认生图模型、生图数量、提示词语言、
 * 生图任务请求重试、Agent 探索轮数与长会话弱网自动续跑重试。
 * 严格遵循 220dp 双列绝对垂直共线与 32dp 紧凑流线控件规范。
 */
@Composable
fun AISettings(
    globalState: com.uiforge.state.app.AppGlobalState,
    appViewModel: com.uiforge.viewmodel.AppViewModel,
    settingsViewModel: com.uiforge.viewmodel.AppSettingsViewModel
) {
    val copyAction = rememberClipboardAction()
    val isZh = globalState.languageCode.startsWith("zh")

    Column(verticalArrangement = Arrangement.spacedBy(LocalAppSpacing.current.medium)) {
        // ── 1. API 凭证与协议分组 ──
        SettingSectionCard(title = "API 凭证与协议") {
            // Gemini API Key
            var keyInput by remember(globalState.apiKey) { mutableStateOf(globalState.apiKey) }
            var keyVisible by remember { mutableStateOf(false) }

            SettingItemRow(
                title = stringResource(Res.string.settings_gemini_key_title),
                subtitle = "Google AI Studio 申请的 Gemini API 密钥凭证"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LocalAppSpacing.current.small)
                ) {
                    SelectAllOutlinedTextField(
                        value = keyInput,
                        onValueChange = {
                            keyInput = it
                            settingsViewModel.saveApiKey(it)
                            appViewModel.updateApiKey(it)
                        },
                        visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    AppIconButton(
                        imageVector = if (keyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        onClick = { keyVisible = !keyVisible },
                        tier = AppIconButtonTier.STANDARD,
                        variant = AppIconButtonVariant.GHOST,
                        tooltip = if (keyVisible) "隐藏密钥明文" else "查看密钥明文"
                    )
                    AppIconButton(
                        imageVector = Icons.Default.ContentCopy,
                        onClick = { copyAction(keyInput, "API Key 已复制到剪贴板") },
                        tier = AppIconButtonTier.STANDARD,
                        variant = AppIconButtonVariant.GHOST,
                        tooltip = "复制密钥"
                    )
                }
            }

            // AI 通信协议驱动架构
            val currentFlavorLabel = if (isZh) globalState.apiFlavor.displayNameZh else globalState.apiFlavor.displayNameEn
            SettingItemRow(
                title = stringResource(Res.string.settings_api_flavor_title),
                subtitle = "选择下一代 Interactions 实时交互协议或传统 GenerateContent",
                showBottomDivider = false
            ) {
                DropdownInputField(
                    value = currentFlavorLabel,
                    onValueChange = {},
                    readOnly = true,
                    items = ApiFlavor.entries,
                    itemLabel = { if (isZh) it.displayNameZh else it.displayNameEn },
                    isSelected = { it == globalState.apiFlavor },
                    onItemSelected = { flavor ->
                        settingsViewModel.saveApiFlavor(flavor)
                        appViewModel.updateApiFlavorState(flavor)
                    }
                )
            }
        }

        // ── 2. 模型与生图参数分组 ──
        SettingSectionCard(title = "模型与生图参数") {
            // 动态 AI 模型列表与手动更新
            val scope = rememberCoroutineScope()
            val allModels by AiModelRegistry.modelsFlow.collectAsState()
            val modelsUpdatedAt by AiModelRegistry.updatedAtEpochMsFlow.collectAsState()
            val isRefreshingModels by AiModelRegistry.isRefreshingFlow.collectAsState()
            val modelsStatusSubtitle = if (modelsUpdatedAt > 0L) {
                stringResource(Res.string.settings_ai_models_status_updated, allModels.size, formatTimestamp(modelsUpdatedAt))
            } else {
                stringResource(Res.string.settings_ai_models_status_bundled, allModels.size)
            }

            SettingItemRow(
                title = stringResource(Res.string.settings_ai_models_title),
                subtitle = modelsStatusSubtitle
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppButton(
                        onClick = {
                            scope.launch {
                                val bgTaskId = "ai_refresh_models"
                                BackgroundTaskManager.startTask(
                                    id = bgTaskId,
                                    title = "刷新远端 AI 模型列表",
                                    detail = "正在请求远端可用模型列表...",
                                    category = BackgroundTaskCategory.AI
                                )
                                try {
                                    val result = AiModelRegistry.refreshFromRemote(globalState.effectiveApiKey)
                                    result.fold(
                                        onSuccess = { models ->
                                            BackgroundTaskManager.completeTask(bgTaskId, "已同步 ${models.size} 个可用模型")
                                            Toast.show(
                                                getString(Res.string.ai_models_refresh_success, models.size),
                                                ToastType.SUCCESS
                                            )
                                        },
                                        onFailure = { error ->
                                            BackgroundTaskManager.failTask(bgTaskId, error.message ?: "刷新模型列表失败")
                                            Toast.show(
                                                getString(Res.string.ai_models_refresh_failed, error.message ?: "Unknown error"),
                                                ToastType.ERROR
                                            )
                                        }
                                    )
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    BackgroundTaskManager.cancelTask(bgTaskId, "已取消刷新")
                                    throw e
                                } catch (t: Throwable) {
                                    BackgroundTaskManager.failTask(bgTaskId, t.message ?: "刷新模型列表异常")
                                    throw t
                                }
                            }
                        },
                        text = if (isRefreshingModels) {
                            stringResource(Res.string.settings_ai_models_updating_btn)
                        } else {
                            stringResource(Res.string.settings_ai_models_update_btn)
                        },
                        icon = Icons.Default.Refresh,
                        tier = AppButtonTier.STANDARD,
                        variant = AppButtonVariant.TONAL,
                        isLoading = isRefreshingModels,
                        tooltip = stringResource(Res.string.settings_ai_models_update_tip)
                    )
                }
            }

            // 生图意图前端自动切换开关
            SettingItemRow(
                title = stringResource(Res.string.settings_auto_switch_image_gen_model_title),
                subtitle = stringResource(Res.string.settings_auto_switch_image_gen_model_desc)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = globalState.isAutoSwitchImageGenModelEnabled,
                        onCheckedChange = { checked ->
                            settingsViewModel.saveAutoSwitchImageGenModel(checked)
                            appViewModel.updateAutoSwitchImageGenModel(checked)
                        },
                        colors = MaterialTheme.colorScheme.appSwitchColors()
                    )
                }
            }

            // 默认生图模型预设
            val specializedImageModels = remember(allModels) {
                AiModelResolver.resolveModels(allModels)
                    .filter { it.group == AiModelGroup.IMAGE_SPECIALIZED }
            }
            val autoLabel = stringResource(Res.string.settings_default_image_gen_model_auto)
            val modelOptions = listOf<String?>(null) + specializedImageModels.map { it.model.modelName }
            val currentImageModelLabel = if (globalState.defaultImageGenModel.isNullOrBlank()) {
                autoLabel
            } else {
                specializedImageModels.firstOrNull { it.model.modelName == globalState.defaultImageGenModel }?.let {
                    "${it.model.displayName} (${it.model.modelName})"
                } ?: globalState.defaultImageGenModel ?: autoLabel
            }

            SettingItemRow(
                title = stringResource(Res.string.settings_default_image_gen_model_title),
                subtitle = "预设绘图专属模型，锁定聊天对话与 AI 生图工具调用"
            ) {
                DropdownInputField(
                    value = currentImageModelLabel,
                    onValueChange = {},
                    readOnly = true,
                    items = modelOptions,
                    itemLabel = { name ->
                        if (name == null) autoLabel
                        else specializedImageModels.firstOrNull { it.model.modelName == name }?.let {
                            "${it.model.displayName} (${it.model.modelName})"
                        } ?: name
                    },
                    isSelected = { it == globalState.defaultImageGenModel },
                    onItemSelected = { selectedModel ->
                        settingsViewModel.saveDefaultImageGenModel(selectedModel)
                        appViewModel.updateDefaultImageGenModel(selectedModel)
                    }
                )
            }

            // 输入文案优化模型
            val chatAndReasoningModels = remember(allModels) {
                AiModelResolver.resolveModels(allModels)
                    .filter { it.group != AiModelGroup.IMAGE_SPECIALIZED }
            }
            val optimizeModelOptions = listOf<String?>(null) + chatAndReasoningModels.map { it.model.modelName }
            val defaultOptimizeModelLabel = stringResource(Res.string.settings_prompt_optimize_model_default)
            val currentOptimizeModelLabel = if (globalState.promptOptimizeModel.isNullOrBlank()) {
                defaultOptimizeModelLabel
            } else {
                chatAndReasoningModels.firstOrNull { it.model.modelName == globalState.promptOptimizeModel }?.let {
                    "${it.model.displayName} (${it.model.modelName})"
                } ?: globalState.promptOptimizeModel ?: defaultOptimizeModelLabel
            }

            SettingItemRow(
                title = stringResource(Res.string.settings_prompt_optimize_model_title),
                subtitle = stringResource(Res.string.settings_prompt_optimize_model_desc)
            ) {
                DropdownInputField(
                    value = currentOptimizeModelLabel,
                    onValueChange = {},
                    readOnly = true,
                    items = optimizeModelOptions,
                    itemLabel = { name ->
                        if (name == null) defaultOptimizeModelLabel
                        else chatAndReasoningModels.firstOrNull { it.model.modelName == name }?.let {
                            "${it.model.displayName} (${it.model.modelName})"
                        } ?: name
                    },
                    isSelected = { it == globalState.promptOptimizeModel },
                    onItemSelected = { selectedModel ->
                        settingsViewModel.savePromptOptimizeModel(selectedModel)
                        appViewModel.updatePromptOptimizeModelState(selectedModel)
                    }
                )
            }

            // 单次生图数量
            val genCountOptions = listOf(1, 2, 4, 8, 12, 16)
            SettingItemRow(
                title = stringResource(Res.string.settings_image_gen_count_title),
                subtitle = "每次生成任务并发产出的候选图像张数 (推荐 4 张)"
            ) {
                DropdownInputField(
                    value = "${globalState.imageGenCount} 张",
                    onValueChange = {},
                    readOnly = true,
                    items = genCountOptions,
                    itemLabel = { "$it 张" },
                    isSelected = { it == globalState.imageGenCount },
                    onItemSelected = { count ->
                        settingsViewModel.saveImageGenCount(count)
                        appViewModel.updateImageGenCountState(count)
                    }
                )
            }

            // 提示词优化语言偏好
            SettingItemRow(
                title = stringResource(Res.string.settings_prompt_language),
                subtitle = "生图前 AI 提示词一键精炼优化时的偏好输出语言"
            ) {
                DropdownInputField(
                    value = globalState.promptLangPref.displayName,
                    onValueChange = {},
                    readOnly = true,
                    items = PromptLanguage.entries,
                    itemLabel = { it.displayName },
                    isSelected = { it == globalState.promptLangPref },
                    onItemSelected = { lang ->
                        settingsViewModel.savePromptLanguagePref(lang)
                        appViewModel.setPromptLanguagePref(lang)
                    }
                )
            }

            // 生图任务请求重试 (底层 HTTP 生图任务重试)
            val retryOptions = listOf(0, 1, 2, 3, 5, 10)
            SettingItemRow(
                title = "生图任务请求重试",
                subtitle = "独立文生图与切片重构任务失败时的自动重试次数 (出厂默认 3 次)",
                showBottomDivider = false
            ) {
                DropdownInputField(
                    value = "${globalState.maxRetries} 次",
                    onValueChange = {},
                    readOnly = true,
                    items = retryOptions,
                    itemLabel = { "$it 次" },
                    isSelected = { it == globalState.maxRetries },
                    onItemSelected = { count ->
                        settingsViewModel.saveMaxRetries(count)
                        appViewModel.updateMaxRetriesState(count)
                    }
                )
            }
        }

        // ── 3. Agent 运行与容错分组 ──
        SettingSectionCard(title = "Agent 运行与容错") {
            // AI Agent 最大工具轮询次数
            var maxToolRoundsInput by remember { mutableStateOf("50") }
            LaunchedEffect(Unit) {
                maxToolRoundsInput = settingsViewModel.getAiAgentMaxToolRounds().toString()
            }

            SettingItemRow(
                title = "AI Agent 最大探索轮数",
                subtitle = "单次排版推理与多轮工具调用循环上限 (允许 5..500 轮，默认 50 轮)"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LocalAppSpacing.current.small)
                ) {
                    SelectAllOutlinedTextField(
                        value = maxToolRoundsInput,
                        onValueChange = { input ->
                            val clean = input.filter { it.isDigit() }
                            maxToolRoundsInput = clean
                            clean.toIntOrNull()?.let { num ->
                                if (num in 5..500) {
                                    settingsViewModel.saveAiAgentMaxToolRounds(num)
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.width(120.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "轮",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // AI 会话网络抖动重试 (对话助手长连接与弱网容错)
            var maxRetryCountInput by remember { mutableStateOf("10") }
            LaunchedEffect(Unit) {
                maxRetryCountInput = settingsViewModel.getAiMaxRetryCount().toString()
            }

            SettingItemRow(
                title = "AI 会话网络抖动重试",
                subtitle = "AI 对话与 Agent 遇到网络抖动或超时时的自动续跑上限 (出厂默认 10 次，填 0 不重试)",
                showBottomDivider = false
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LocalAppSpacing.current.small)
                ) {
                    SelectAllOutlinedTextField(
                        value = maxRetryCountInput,
                        onValueChange = { input ->
                            val clean = input.filter { it.isDigit() }
                            maxRetryCountInput = clean
                            clean.toIntOrNull()?.let { num ->
                                if (num >= 0) {
                                    settingsViewModel.saveAiMaxRetryCount(num)
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.width(120.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "次",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // ── 4. 工具门禁分组 ──
        SettingSectionCard(
            title = stringResource(Res.string.settings_tool_gate_group_title),
            subtitle = stringResource(Res.string.settings_tool_gate_group_desc)
        ) {
            // AI 脚本自动执行授权开关
            var allowScriptAutoExec by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                allowScriptAutoExec = settingsViewModel.getAllowAiScriptAutoExecution()
            }

            SettingItemRow(
                title = stringResource(Res.string.settings_allow_ai_script_auto_exec_title),
                subtitle = stringResource(Res.string.settings_allow_ai_script_auto_exec_desc)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = allowScriptAutoExec,
                        onCheckedChange = { checked ->
                            allowScriptAutoExec = checked
                            settingsViewModel.saveAllowAiScriptAutoExecution(checked)
                        },
                        colors = MaterialTheme.colorScheme.appSwitchColors()
                    )
                }
            }

            // AI 生图免确认授权开关
            var allowImageGenAutoExec by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                allowImageGenAutoExec = settingsViewModel.getAllowAiImageGenAutoExecution()
            }

            SettingItemRow(
                title = stringResource(Res.string.settings_allow_ai_image_gen_auto_exec_title),
                subtitle = stringResource(Res.string.settings_allow_ai_image_gen_auto_exec_desc),
                showBottomDivider = false
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = allowImageGenAutoExec,
                        onCheckedChange = { checked ->
                            allowImageGenAutoExec = checked
                            settingsViewModel.saveAllowAiImageGenAutoExecution(checked)
                        },
                        colors = MaterialTheme.colorScheme.appSwitchColors()
                    )
                }
            }
        }
    }
}
