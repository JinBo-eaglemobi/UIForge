package com.uiforge.ui.uistudio.chat

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.ViewSidebar
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.ui_studio_dialog_dock_to_sidebar_tip
import org.jetbrains.compose.resources.stringResource
import com.uiforge.model.ai.AiModelRole
import com.uiforge.service.ai.AiModelRegistry
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.draggableDialogHandle
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import com.uiforge.ui.component.chat.CommonChatStudioConfig
import com.uiforge.ui.component.chat.CommonChatStudioContent
import com.uiforge.ui.component.chat.CommonConfirmModalOverlay
import com.uiforge.ui.component.chat.CommonSystemInstructionDialog
import com.uiforge.ui.component.tip
import com.uiforge.ui.component.chat.traffic.StudioSessionLogDialog
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.uistudio.UIStudioViewModel
import com.uiforge.ui.uistudio.dialog.ApplyLayoutConfirmDialog
import com.uiforge.manager.PromptManager
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.Toast
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.chat.mention.MentionHoverPreviewConfig
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.utils.findBlockById
import kotlinx.coroutines.launch
import com.uiforge.model.chat.VisualChatMessage
import com.uiforge.utils.readLocalFileBytes
import com.uiforge.getCurrentTimeMillis
import com.uiforge.ui.uistudio.component.ChatImageActionRow
import com.uiforge.ui.uistudio.dialog.SaveChatImageToAssetDialog

/**
 * UI Studio 专属项目级 AI 智能工作台全景弹窗
 *
 * 彻底解耦私有业务，100% 装配全新的通用对话组件库 [CommonChatStudioContent]。
 * 继承响应式自适应布局（支持宽屏双列与窄屏抽屉）与全部高级自定义插槽，
 * 聊天数据与专属配置完全持久化至项目本地目录。
 */
@Composable
fun UIProjectAiStudioDialog(
    viewModel: UIStudioViewModel,
    appViewModel: com.uiforge.viewmodel.AppViewModel,
    onDismiss: () -> Unit
) {
    val state = viewModel.state
    val appState by appViewModel.state.collectAsState()
    val spacing = LocalAppSpacing.current
    val currentSession = state.currentChatSession
    var showTrafficLogDialog by remember { mutableStateOf(false) }

    val registeredModels by AiModelRegistry.modelsFlow.collectAsState()
    val currentModel = remember(state.projectAgentConfig.modelName, registeredModels) {
        AiModelRegistry.resolveOrFallback(
            state.projectAgentConfig.modelName,
            fallbackRole = AiModelRole.CHAT
        )
    }

    val studioConfig = CommonChatStudioConfig(
        title = "UI Studio 智能设计助理",
        emptyTipText = "我是当前工程专属 AI 架构师，向我提问页面布局、样式规划或组件生成建议...",
        defaultModel = currentModel,
        defaultApiFlavor = state.projectAgentConfig.apiFlavor,
        showCanvasSnapshotAction = true
    )

    // LIFO 模态栈智能分流器：按视觉层级自顶向下逐层消费 Esc 键关闭请求
    val handleModalDismiss: () -> Unit = {
        when {
            state.isSystemInstructionDialogVisible -> {
                viewModel.aiConfig.closeSystemInstructionDialog()
            }
            state.isClearingCurrentSession -> {
                viewModel.chatSession.cancelClearCurrentSession()
            }
            showTrafficLogDialog -> {
                showTrafficLogDialog = false
            }
            state.pendingLayoutResult != null -> {
                viewModel.aiLayout.cancelApplyLayout()
            }
            else -> {
                onDismiss()
            }
        }
    }

    val draggableState = rememberDraggableDialogState(
        resizable = true,
        cacheKey = "ui_project_ai_studio_dialog",
        minWidth = 760.dp,
        minHeight = 500.dp,
        initialWidthRatio = 0.70f,
        initialHeightRatio = 0.80f
    )

    AppDraggableDialog(
        onDismissRequest = handleModalDismiss,
        state = draggableState,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // 待存入素材库的聊天图片 URI
        var pendingSaveImageUri by remember { mutableStateOf<String?>(null) }
        val coroutineScope = rememberCoroutineScope()

        LaunchedEffect(Unit) {
            viewModel.aiConfig.loadExternalDocs(state.project?.projectId ?: "default")
            viewModel.chatSession.loadChatSessions()
        }
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 6.dp,
            shadowElevation = 24.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(16.dp))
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
                    onContinueExecution = { messageId ->
                        viewModel.aiAgent.resumeInterruptedTurn(messageId)
                    },
                    onDeleteMessage = { messageId ->
                        viewModel.aiAgent.deleteChatMessage(messageId)
                    },
                    onOpenViewRequested = { viewName ->
                        // 优先检查当前会话是否存在排版方案，若存在则重新调起排版应用决策弹窗，让用户选择替换当前视图或新建视图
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
                                onDismiss()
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
                    onOpenAiSettings = { appViewModel.openSettings(com.uiforge.model.app.SettingCategory.AI) },
                    onOptimizePrompt = { text ->
                        viewModel.aiAgent.optimizeChatInputPrompt(
                            text,
                            currentModel,
                            appState.globalState.promptOptimizeModel,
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
                            com.uiforge.ui.component.chat.LayoutDiffSummaryCard(
                                diffResult = snapshot.diff,
                                onUndo = { viewModel.aiLayout.undoLastLayoutChanges() },
                                modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
                            )
                        }
                    },
                    topBarActions = {
                        // 1. 当前视图标签胶囊
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = "🖼️ 视图: ${state.currentView?.id ?: "未选视图"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }

                        // 2. 项目系统人设指令弹窗入口
                        IconButton(
                            onClick = { viewModel.aiConfig.openSystemInstructionDialog() },
                            modifier = Modifier.size(32.dp).tip("配置当前项目 AI 系统人设指令")
                        ) {
                            Icon(
                                Icons.Default.Psychology,
                                contentDescription = "系统指令",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // 3. 真实网络通信日志入口
                        IconButton(
                            onClick = { showTrafficLogDialog = true },
                            modifier = Modifier.size(32.dp).tip("查看网络通信报文与 API 真实日志")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ReceiptLong,
                                contentDescription = "通信报文",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // 4. 清空当前会话消息按钮（二次确认保护）
                        if (currentSession != null && currentSession.messages.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.chatSession.requestClearCurrentSession() },
                                modifier = Modifier.size(32.dp).tip("清空当前对话记录")
                            ) {
                                Icon(
                                    Icons.Default.CleaningServices,
                                    contentDescription = "清空对话",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        // 5. 收纳至右侧边栏按钮 (一键将大窗收纳回右侧边栏 AI Tab)
                        IconButton(
                            onClick = {
                                if (state.isSystemInstructionDialogVisible) {
                                    viewModel.aiConfig.closeSystemInstructionDialog()
                                }
                                viewModel.pageManager.dockAiChatToSidebar()
                            },
                            modifier = Modifier.size(32.dp).tip(stringResource(Res.string.ui_studio_dialog_dock_to_sidebar_tip))
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ViewSidebar,
                                contentDescription = stringResource(Res.string.ui_studio_dialog_dock_to_sidebar_tip),
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // 6. 关闭工作室按钮
                        IconButton(
                            onClick = {
                                if (state.isSystemInstructionDialogVisible) {
                                    viewModel.aiConfig.closeSystemInstructionDialog()
                                }
                                onDismiss()
                            },
                            modifier = Modifier.size(32.dp).tip("关闭工作室")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "关闭", modifier = Modifier.size(18.dp))
                        }
                    },
                    imageActions = { uri ->
                        com.uiforge.ui.uistudio.component.ChatImageActionRow(
                            imageUri = uri,
                            onSaveToAsset = { pendingSaveImageUri = uri },
                            onAddToPage = { targetUri ->
                                coroutineScope.launch {
                                    val bytes = if (targetUri.startsWith("data:image")) {
                                        @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
                                        kotlin.io.encoding.Base64.decode(if (targetUri.contains(",")) targetUri.substringAfter(",") else targetUri)
                                    } else {
                                        com.uiforge.utils.readLocalFileBytes(targetUri)
                                    } ?: return@launch
                                    val isPng = targetUri.contains("image/png", ignoreCase = true) || targetUri.endsWith(".png", ignoreCase = true)
                                    val autoName = "ai_chat_${getCurrentTimeMillis()}"
                                    viewModel.assetLibrary.addChatImageToCurrentView(
                                        imageBytes = bytes,
                                        fileName = autoName,
                                        width = 256f,
                                        height = 256f,
                                        subPath = "",
                                        isPng = isPng
                                    )
                                }
                            }
                        )
                    },
                    draggableModifier = Modifier.draggableDialogHandle(draggableState)
                )
            }

            // 按需存入素材库弹窗
            val saveUri = pendingSaveImageUri
            if (saveUri != null) {
                val autoName = remember(saveUri) { "ai_img_${getCurrentTimeMillis()}" }
                com.uiforge.ui.uistudio.dialog.SaveChatImageToAssetDialog(
                    isOpen = true,
                    initialFileName = autoName,
                    folders = state.assetLibrary.folders,
                    onDismissRequest = { pendingSaveImageUri = null },
                    onConfirmSave = { fileName, subPath ->
                        coroutineScope.launch {
                            val bytes = if (saveUri.startsWith("data:image")) {
                                @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
                                kotlin.io.encoding.Base64.decode(if (saveUri.contains(",")) saveUri.substringAfter(",") else saveUri)
                            } else {
                                com.uiforge.utils.readLocalFileBytes(saveUri)
                            }
                            if (bytes != null) {
                                val isPng = saveUri.contains("image/png", ignoreCase = true) || saveUri.endsWith(".png", ignoreCase = true)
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

            // 项目系统人设指令弹窗（统一独立居中大弹窗，与侧边栏完全对称一致）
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

            // 清空会话消息二次确认模态覆层（零系统窗口竞争，绝对置顶）
            if (state.isClearingCurrentSession) {
                CommonConfirmModalOverlay(
                    title = "清空对话记录确认",
                    message = "确定要清空当前会话的全部聊天记录吗？此操作将立即持久化覆盖磁盘文件，不可恢复。",
                    confirmText = "确认清空",
                    isDestructive = true,
                    onConfirm = { viewModel.chatSession.confirmClearCurrentSession() },
                    onDismiss = { viewModel.chatSession.cancelClearCurrentSession() }
                )
            }

            // 最大工具轮询续轮确认模态覆层
            if (state.showMaxToolRoundsContinueDialog) {
                CommonConfirmModalOverlay(
                    title = "工具轮询上限提醒",
                    message = "AI Agent 已达到当前单次最大轮询上限（${state.currentToolLoopRound} 轮），当前仍在全力推演中。\n\n是否继续追加 ${state.maxToolLoopRoundLimit} 轮继续推演？",
                    confirmText = "继续执行 (+${state.maxToolLoopRoundLimit}轮)",
                    onConfirm = { viewModel.aiAgent.continueToolLoop() },
                    onDismiss = { viewModel.aiAgent.cancelToolLoop() }
                )
            }

            // 真实网络通信报文与 API 日志查看弹窗
            if (showTrafficLogDialog) {
                StudioSessionLogDialog(
                    scopeId = viewModel.trafficScopeId,
                    sessionId = currentSession?.id ?: "default_sess",
                    trafficStore = viewModel.trafficStore,
                    onDismiss = { showTrafficLogDialog = false }
                )
            }

            // AI 界面排版方案应用确认弹窗
            val pendingLayout = state.pendingLayoutResult
            if (pendingLayout != null) {
                ApplyLayoutConfirmDialog(
                    layoutResult = pendingLayout,
                    currentViewName = state.currentView?.id ?: "当前视图",
                    existingViewNames = state.project?.studioPages?.map { it.id } ?: emptyList(),
                    onDismiss = { viewModel.aiLayout.cancelApplyLayout() },
                    onConfirm = { replaceCurrent, customName ->
                        viewModel.aiLayout.confirmApplyLayout(replaceCurrent, customName)
                    }
                )
            }
        }
    }
