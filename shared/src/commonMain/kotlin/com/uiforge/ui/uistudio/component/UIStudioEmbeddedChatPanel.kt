package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import com.uiforge.manager.PromptManager
import com.uiforge.model.ai.AiModelRole
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.service.ai.AiModelRegistry
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.chat.CommonChatStudioConfig
import com.uiforge.ui.component.chat.CommonChatStudioContent
import com.uiforge.ui.component.chat.CommonConfirmModalOverlay
import com.uiforge.ui.component.chat.CommonSystemInstructionDialog
import com.uiforge.ui.component.chat.LayoutDiffSummaryCard
import com.uiforge.ui.component.chat.mention.MentionHoverPreviewConfig
import com.uiforge.ui.component.tip
import com.uiforge.ui.component.chat.traffic.StudioSessionLogDialog
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.UIStudioViewModel
import com.uiforge.utils.Toast
import com.uiforge.utils.findBlockById

import com.uiforge.ui.uistudio.component.ChatImageActionRow
import com.uiforge.ui.uistudio.dialog.SaveChatImageToAssetDialog
import com.uiforge.utils.readLocalFileBytes
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.launch
import com.uiforge.model.chat.VisualChatMessage
import com.uiforge.getCurrentTimeMillis
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.uistudio_chat_ai_gallery_tip
import uiforge.composeapp.generated.resources.uistudio_chat_system_instruction_cd
import uiforge.composeapp.generated.resources.uistudio_chat_system_instruction_tip
import uiforge.composeapp.generated.resources.uistudio_chat_traffic_log_cd
import uiforge.composeapp.generated.resources.uistudio_chat_traffic_log_tip

/**
 * UI Studio 右侧边栏嵌入式 AI 对话面板 (Embedded AI Chat Panel)。
 *
 * 遵循一文件一 Composable 铁律与架构规范：
 * - 纯净复用 [CommonChatStudioContent]，与独立大弹窗 [UIProjectAiStudioDialog] 保持 100% 状态与能力对称；
 * - 嵌入右侧边栏，支持随边栏自由拉伸宽度；
 * - 具备外部文档、@ 跨页面引用、悬停预览、工具执行反哺及快照捕获完整能力；
 * - 顶部紧凑操作栏支持人设配置、清空会话与通信抓包。
 *
 * @param viewModel UI Studio 核心业务视图模型
 * @param modifier 外部修饰符
 */
@Composable
fun UIStudioEmbeddedChatPanel(
    viewModel: UIStudioViewModel,
    appViewModel: com.uiforge.viewmodel.AppViewModel? = null,
    modifier: Modifier = Modifier
) {
    val state = viewModel.state
    val appState = appViewModel?.state?.collectAsState()?.value
    val spacing = LocalAppSpacing.current
    val coroutineScope = rememberCoroutineScope()
    val currentSession = state.currentChatSession
    var showTrafficLogDialog by remember { mutableStateOf(false) }
    var pendingSaveImageUri by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.project?.projectId) {
        viewModel.aiConfig.loadExternalDocs(state.project?.projectId ?: "default")
        viewModel.aiConfig.loadProjectAgentConfig()
        viewModel.chatSession.loadChatSessions()
    }

    val registeredModels by AiModelRegistry.modelsFlow.collectAsState()
    val currentModel = remember(state.projectAgentConfig.modelName, registeredModels) {
        AiModelRegistry.resolveOrFallback(
            state.projectAgentConfig.modelName,
            fallbackRole = AiModelRole.CHAT
        )
    }

    val studioConfig = remember(currentModel, state.projectAgentConfig.apiFlavor) {
        CommonChatStudioConfig(
            title = "AI 智能设计助理",
            emptyTipText = "我是当前工程专属 AI 架构师，向我提问页面布局、样式规划或组件生成建议...",
            defaultModel = currentModel,
            defaultApiFlavor = state.projectAgentConfig.apiFlavor,
            showCanvasSnapshotAction = true,
            isEmbeddedMode = true
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) {
        CommonChatStudioContent(
            sessions = state.chatSessions,
            currentSessionId = state.currentChatSessionId,
            onSessionSelected = { viewModel.chatSession.selectChatSession(it) },
            onNewSession = { viewModel.chatSession.createNewChatSession() },
            onDeleteSession = { viewModel.chatSession.deleteChatSession(it) },
            messages = currentSession?.messages ?: emptyList(),
            isGenerating = state.isAiChatSending,
            streamingText = state.streamingAiText,
            selectedModel = currentModel,
            onModelSelected = { viewModel.aiConfig.updateProjectModel(it) },
            currentThinkingLevel = state.projectAgentConfig.thinkingLevel,
            onThinkingLevelSelected = { viewModel.aiConfig.updateProjectThinkingLevel(it) },
            selectedApiFlavor = state.projectAgentConfig.apiFlavor,
            onApiFlavorSelected = { viewModel.aiConfig.updateProjectApiFlavor(it) },
            onSendMessage = { text, attachments ->
                viewModel.aiAgent.sendChatMessage(text, attachments)
            },
            onStopGeneration = {
                viewModel.aiAgent.cancelCurrentChatGeneration()
            },
            designMemoryContext = currentSession?.designMemoryContext,
            onCompressRequested = {
                viewModel.chatSession.compressCurrentSession()
            },
            onSwitchVariant = { messageId, variantIndex ->
                viewModel.aiAgent.switchChatMessageVariant(messageId, variantIndex)
            },
            onRegenerate = { messageId ->
                viewModel.aiAgent.regenerateChatMessage(messageId)
            },
            onDeleteMessage = { messageId ->
                viewModel.aiAgent.deleteChatMessage(messageId)
            },
            onOpenViewRequested = { viewName ->
                val lastLayoutMsg = currentSession?.messages?.lastOrNull {
                    it.effectiveText.contains("已完成界面排版规划方案") || it.effectiveText.contains("apply_view_layout")
                }
                if (lastLayoutMsg != null) {
                    viewModel.aiLayout.reapplyLayoutFromText(lastLayoutMsg.effectiveText)
                } else {
                    val matchedPage = state.project?.studioPages?.find {
                        it.id.equals(viewName, ignoreCase = true)
                    }
                    if (matchedPage != null) {
                        viewModel.pageManager.selectView(matchedPage.id)
                        Toast.show("已切换至视图 [${matchedPage.id}]", ToastType.SUCCESS)
                    } else {
                        Toast.show("未找到视图: $viewName", ToastType.INFO)
                    }
                }
            },
            mentionState = viewModel.aiConfig.mentionState,
            mentionCandidates = viewModel.aiConfig.getMentionCandidates(viewModel.aiConfig.mentionState.searchQuery),
            hoverPreviewConfig = remember(state.project, state.currentView, state.assetLibrary) {
                MentionHoverPreviewConfig(
                    resolveAssetPathByHash = { hash -> viewModel.assetLibrary.findAssetByHash(hash)?.relativePath },
                    resolveViewBlocks = { viewId -> state.project?.studioPages?.find { it.id == viewId }?.blocks },
                    resolveBlockById = { id ->
                        (state.currentView?.blocks?.findBlockById(id) as? UIStudioBlock)
                            ?: state.project?.studioPages?.asSequence()
                                ?.mapNotNull { it.blocks.findBlockById(id) as? UIStudioBlock }
                                ?.firstOrNull()
                    }
                )
            },
            onFilesDropped = { paths ->
                paths.forEach { viewModel.aiConfig.handleFileDropped(it) }
            },
            onDeleteExternalDoc = { viewModel.aiConfig.deleteExternalDoc(it) },
            activeSkills = viewModel.aiConfig.activeSkills,
            allSkills = viewModel.aiConfig.allSkills,
            enabledSkillIds = viewModel.aiConfig.enabledSkillIds,
            onToggleSkill = { skillId, isEnabled -> viewModel.aiConfig.toggleSkill(skillId, isEnabled) },
            onRefreshSkills = { viewModel.aiConfig.refreshSkills(userInitiated = true) },
            onOpenSkillsDirectory = { viewModel.aiConfig.openSkillsDirectory() },
            skillMode = viewModel.aiConfig.skillMode,
            onSkillModeChanged = { viewModel.aiConfig.skillMode = it },
            onFallbackFlashModelRequested = { msg -> viewModel.aiConfig.fallbackToFlashAndRetry(msg) },
            onSwitchProtocolRequested = { msg -> viewModel.aiConfig.fallbackProtocolAndRetry(msg) },
            onOpenAiSettings = appViewModel?.let { vm -> { vm.openSettings(com.uiforge.model.app.SettingCategory.AI) } },
            onOptimizePrompt = { text ->
                viewModel.aiAgent.optimizeChatInputPrompt(
                    text,
                    currentModel,
                    appState?.globalState?.promptOptimizeModel,
                    state.projectAgentConfig.apiFlavor
                )
            },
            onCaptureCanvasSnapshotRequested = { mode, onAttachmentReady ->
                viewModel.aiAgent.captureAndAttachCanvas(mode) { attachment ->
                    onAttachmentReady(attachment)
                }
            },
            isCapturingCanvasSnapshot = viewModel.aiAgent.isCapturingCanvasSnapshot,
            viewName = state.currentView?.id ?: "",
            viewSizeText = if (state.currentView != null) "${state.currentView?.width?.toInt() ?: 0} × ${state.currentView?.height?.toInt() ?: 0}" else "",
            readyAssetCount = state.assetLibrary.items.size,
            config = studioConfig,
            targetScrollMessageId = state.targetScrollChatMessageId,
            onTargetScrollConsumed = { viewModel.chatSession.consumeTargetScrollMessage() },
            imageActions = { uri ->
                ChatImageActionRow(
                    imageUri = uri,
                    onSaveToAsset = { pendingSaveImageUri = uri }
                )
            },
            chatNoticeContent = {
                state.pendingAiResumeStatus?.takeIf { it.isNotBlank() }?.let { statusText ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.small),
                            modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.small)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
                state.lastLayoutUndoSnapshot?.let { snapshot ->
                    LayoutDiffSummaryCard(
                        diffResult = snapshot.diff,
                        onUndo = { viewModel.aiLayout.undoLastLayoutChanges() },
                        modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
                    )
                }
            },
            topBarActions = {
                // 0. AI 生图资产管理入口
                AppIconButton(
                    imageVector = Icons.Default.PhotoLibrary,
                    onClick = { viewModel.chatSession.openAiAssetGallery() },
                    tier = AppIconButtonTier.STANDARD,
                    tooltip = stringResource(Res.string.uistudio_chat_ai_gallery_tip),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // 1. 系统人设配置
                AppIconButton(
                    imageVector = Icons.Default.Psychology,
                    contentDescription = stringResource(Res.string.uistudio_chat_system_instruction_cd),
                    onClick = { viewModel.aiConfig.openSystemInstructionDialog() },
                    tier = AppIconButtonTier.STANDARD,
                    tooltip = stringResource(Res.string.uistudio_chat_system_instruction_tip),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // 2. 清空当前会话
                val canClear = (currentSession?.messages?.isNotEmpty() == true) && !state.isAiChatSending
                var isClearHovered by remember { mutableStateOf(false) }
                AppIconButton(
                    imageVector = Icons.Default.DeleteSweep,
                    onClick = { viewModel.chatSession.requestClearCurrentSession() },
                    enabled = canClear,
                    tier = AppIconButtonTier.STANDARD,
                    tooltip = "清空当前会话历史",
                    tint = when {
                        !canClear -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        isClearHovered -> MaterialTheme.colorScheme.error.copy(alpha = 0.9f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                when (event.type) {
                                    PointerEventType.Enter -> isClearHovered = true
                                    PointerEventType.Exit -> isClearHovered = false
                                }
                            }
                        }
                    }
                )

                // 3. 通信抓包与报文日志
                AppIconButton(
                    imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                    contentDescription = stringResource(Res.string.uistudio_chat_traffic_log_cd),
                    onClick = { showTrafficLogDialog = true },
                    tier = AppIconButtonTier.STANDARD,
                    tooltip = stringResource(Res.string.uistudio_chat_traffic_log_tip),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            modifier = Modifier.fillMaxSize()
        )

        // 独立通信报文与 API 真实日志查看器
        if (showTrafficLogDialog) {
            StudioSessionLogDialog(
                scopeId = viewModel.trafficScopeId,
                sessionId = currentSession?.id ?: "default_sess",
                trafficStore = viewModel.trafficStore,
                onDismiss = { showTrafficLogDialog = false }
            )
        }

        // 项目系统人设指令弹窗（独立全景居中大弹窗，彻底脱离右侧栏物理宽度限制）
        if (state.isSystemInstructionDialogVisible) {
            var defaultInstruction by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                defaultInstruction = PromptManager.getUiStudioAgentPrompt()
            }

            CommonSystemInstructionDialog(
                currentInstruction = state.projectAgentConfig.systemPrompt.ifBlank { defaultInstruction },
                defaultInstruction = defaultInstruction,
                onConfirm = { newPrompt ->
                    viewModel.aiConfig.updateProjectSystemPrompt(newPrompt)
                },
                onDismiss = {
                    viewModel.aiConfig.closeSystemInstructionDialog()
                }
            )
        }

        // 清空会话消息二次确认模态覆层（零系统窗口竞争）
        if (state.isClearingCurrentSession) {
            CommonConfirmModalOverlay(
                title = "清空对话记录确认",
                message = "确定要清空当前会话的全部聊天记录吗？此操作将立即覆盖磁盘文件，不可恢复。",
                confirmText = "确认清空",
                isDestructive = true,
                onConfirm = { viewModel.chatSession.confirmClearCurrentSession() },
                onDismiss = { viewModel.chatSession.cancelClearCurrentSession() }
            )
        }

        // 保存图片至项目素材库对话框
        val saveUri = pendingSaveImageUri
        if (saveUri != null) {
            val autoName = remember(saveUri) { "ai_img_${getCurrentTimeMillis()}" }
            SaveChatImageToAssetDialog(
                isOpen = true,
                initialFileName = autoName,
                folders = state.assetLibrary.folders,
                onDismissRequest = { pendingSaveImageUri = null },
                onConfirmSave = { fileName, subPath ->
                    coroutineScope.launch {
                        @OptIn(ExperimentalEncodingApi::class)
                        val bytes = if (saveUri.startsWith("data:image")) {
                            val pureB64 = if (saveUri.contains(",")) saveUri.substringAfter(",") else saveUri
                            try { Base64.decode(pureB64) } catch (_: Throwable) { null }
                        } else {
                            readLocalFileBytes(saveUri)
                        }
                        if (bytes != null) {
                            val isPng = saveUri.contains("png", ignoreCase = true)
                            viewModel.assetLibrary.saveChatImageToAssetLibrary(
                                imageBytes = bytes,
                                fileName = fileName,
                                subPath = subPath,
                                isPng = isPng
                            )
                        }
                        pendingSaveImageUri = null
                    }
                }
            )
        }
    }
}
