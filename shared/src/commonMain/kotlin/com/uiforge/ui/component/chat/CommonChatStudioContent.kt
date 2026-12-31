package com.uiforge.ui.component.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerticalAlignCenter
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.model.ai.AiModelInfo
import com.uiforge.model.app.ApiFlavor
import com.uiforge.model.chat.ThinkingLevel
import com.uiforge.model.chat.ChatMentionTag
import com.uiforge.model.chat.MentionItem
import com.uiforge.model.chat.VisualChatMessage
import com.uiforge.model.chat.VisualChatSession
import com.uiforge.state.MentionState
import com.uiforge.model.skill.SkillActivationMode
import com.uiforge.model.skill.UiStudioSkill
import com.uiforge.model.chat.MentionCategory
import com.uiforge.model.chat.MentionPayload
import com.uiforge.ui.component.chat.mention.MentionHoverPreviewConfig
import com.uiforge.ui.component.chat.drop.onFileDrop
import com.uiforge.ui.component.AppDropdownMenu
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppMenuItemRow
import com.uiforge.ui.component.VerticalSplitter
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.tip
import com.uiforge.ui.dialog.doc.DocumentPreviewDialog
import com.uiforge.service.canvas.CanvasSnapshotMode
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.utils.Toast
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.chat_auto_bring_into_view_cd
import uiforge.composeapp.generated.resources.chat_auto_bring_into_view_off_tip
import uiforge.composeapp.generated.resources.chat_auto_bring_into_view_on_tip
import uiforge.composeapp.generated.resources.chat_open_ai_settings_cd
import uiforge.composeapp.generated.resources.chat_open_ai_settings_tip

/**
 * 附件文档与详情预览数据载荷
 */
private data class DocumentPreviewData(
    val title: String,
    val filePath: String? = null,
    val content: String? = null
)

/**
 * 全场景通用 AI 对话工作室响应式纯净内容容器
 *
 * 核心架构特性：
 * 1. 彻底解耦 Dialog，纯 Composable 容器，可在全屏页面、侧边栏、局部卡片或弹窗中自由嵌入；
 * 2. 响应式自适应布局：根据宿主可用宽度 [BoxWithConstraints] 智能分流：
 *    - 宽屏模式 (>= 640dp)：左右双栏并列（左侧会话侧栏 + 右侧主对话区）；
 *    - 窄屏/侧栏模式 (< 640dp)：会话侧栏自动折叠为覆盖层切换，主对话区独占 100% 宽度，杜绝侧栏被挤压；
 * 3. 完整插槽可定制化：开放 [topBarActions]、[messageActions]、[inputLeadingActions]、[inputTrailingActions] 插槽。
 *
 * @param sessions 全部会话列表
 * @param currentSessionId 当前选中的会话 ID
 * @param onSessionSelected 会话选择回调
 * @param onNewSession 新建会话回调
 * @param onDeleteSession 删除会话回调
 * @param messages 当前活跃会话的消息列表
 * @param isGenerating 是否正在生成中
 * @param streamingText 实时流式打字文本
 * @param selectedModel 当前选中的 AI 模型
 * @param onModelSelected 模型选择回调
 * @param selectedApiFlavor 当前选中的通信协议
 * @param onApiFlavorSelected 协议选择回调
 * @param onSendMessage 触发发送消息回调 (text, attachments)
 * @param config 通用配置参数
 * @param onImageClick 点击图片放大回调
 * @param topBarActions 顶部导航栏右侧自定义动作插槽（如人设指令、状态指示等）
 * @param messageActions 每条 AI 消息气泡底部的自定义动作插槽（如应用到图元、保存至素材库等）
 * @param inputLeadingActions 输入控制栏前置自定义动作插槽
 * @param inputTrailingActions 输入控制栏后置自定义动作插槽
 * @param modifier 修饰符
 */
@Composable
fun CommonChatStudioContent(
    sessions: List<VisualChatSession>,
    currentSessionId: String?,
    onSessionSelected: (String) -> Unit,
    onNewSession: () -> Unit,
    onDeleteSession: (String) -> Unit,
    messages: List<VisualChatMessage>,
    isGenerating: Boolean,
    streamingText: String = "",
    selectedModel: AiModelInfo,
    onModelSelected: (AiModelInfo) -> Unit,
    selectedApiFlavor: ApiFlavor,
    onApiFlavorSelected: (ApiFlavor) -> Unit,
    currentThinkingLevel: ThinkingLevel = ThinkingLevel.DEFAULT,
    onThinkingLevelSelected: (ThinkingLevel) -> Unit = {},
    onSendMessage: (text: String, attachments: List<CommonChatAttachment>) -> Unit,
    modifier: Modifier = Modifier,
    config: CommonChatStudioConfig = CommonChatStudioConfig(),
    viewName: String = "",
    viewSizeText: String = "",
    readyAssetCount: Int = 0,
    onImageClick: ((String) -> Unit)? = null,
    onSwitchVariant: ((messageId: String, variantIndex: Int) -> Unit)? = null,
    onRegenerate: ((messageId: String) -> Unit)? = null,
    onDeleteMessage: ((messageId: String) -> Unit)? = null,
    onContinueExecution: ((messageId: String) -> Unit)? = null,
    onOpenViewRequested: ((String) -> Unit)? = null,
    mentionState: MentionState? = null,
    mentionCandidates: List<MentionItem> = emptyList(),
    onFilesDropped: ((List<String>) -> Unit)? = null,
    onDeleteExternalDoc: ((filePath: String) -> Unit)? = null,
    activeSkills: List<UiStudioSkill> = emptyList(),
    allSkills: List<UiStudioSkill> = emptyList(),
    enabledSkillIds: Set<String> = emptySet(),
    onToggleSkill: (String, Boolean) -> Unit = { _, _ -> },
    onRefreshSkills: (() -> Unit)? = null,
    onOpenSkillsDirectory: (() -> Unit)? = null,
    skillMode: SkillActivationMode = SkillActivationMode.AUTO,
    onSkillModeChanged: (SkillActivationMode) -> Unit = {},
    onStopGeneration: (() -> Unit)? = null,
    designMemoryContext: String? = null,
    onCompressRequested: (() -> Unit)? = null,
    onCaptureCanvasSnapshotRequested: ((CanvasSnapshotMode, (CommonChatAttachment) -> Unit) -> Unit)? = null,
    isCapturingCanvasSnapshot: Boolean = false,
    onOpenAiSettings: (() -> Unit)? = null,
    onOptimizePrompt: (suspend (String) -> String?)? = null,
    hoverPreviewConfig: MentionHoverPreviewConfig? = null,
    topBarActions: @Composable RowScope.() -> Unit = {},
    chatNoticeContent: @Composable ColumnScope.() -> Unit = {},
    imageActions: (@Composable (imageUri: String) -> Unit)? = null,
    messageActions: @Composable RowScope.(message: VisualChatMessage) -> Unit = {},
    inputLeadingActions: @Composable RowScope.() -> Unit = {},
    inputTrailingActions: @Composable RowScope.() -> Unit = {},
    draggableModifier: Modifier = Modifier,
    targetScrollMessageId: String? = null,
    onTargetScrollConsumed: () -> Unit = {}
) {
    val spacing = LocalAppSpacing.current
    val density = LocalDensity.current
    val currentSession = remember(sessions, currentSessionId) {
        sessions.find { it.id == currentSessionId }
    }

    // 窄屏抽屉式会话覆盖层控制（非嵌入模式下兜底）
    var isNarrowSessionDrawerOpen by remember { mutableStateOf(false) }

    // 沉浸式图片灯箱激活状态（内置开箱即用）
    var lightboxImageUri by remember { mutableStateOf<String?>(null) }

    // 附件文档/详情预览弹窗数据载荷
    var previewDocumentData by remember { mutableStateOf<DocumentPreviewData?>(null) }

    // 宽屏模式下会话侧栏拖拽宽度（自由拖拽，安全范围 180dp ~ 420dp，默认 240dp）
    var sidebarWidthDp by remember { mutableStateOf(240.dp) }

    // 重新编辑消息回填至输入框的中间状态
    var inputTextToInject by remember { mutableStateOf<String?>(null) }

    // 全局拖拽文件透传至底部输入框附件的中间状态
    var filesToInject by remember { mutableStateOf<List<String>?>(null) }

    // 待删除会话对象（统一由最外层全景模态覆层处理，杜绝多窗口与层级遮挡）
    var sessionToDelete by remember { mutableStateOf<VisualChatSession?>(null) }

    var autoBringIntoViewOnClick by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onFileDrop(
                onDragStateChanged = {},
                onFilesDropped = { paths ->
                    filesToInject = paths
                }
            )
    ) {
        val studioMaxHeight = maxHeight
        val isNarrowMode = config.enableNarrowModeAutoFold && maxWidth < config.narrowBreakpointDp.dp
        val shouldShowPermanentSidebar = !config.isEmbeddedMode && !isNarrowMode
        val isCompactHeader = maxWidth < 460.dp || config.isEmbeddedMode

        // 嵌入模式/窄屏模式下的内联会话选择器展开状态
        var isSessionMenuExpanded by remember { mutableStateOf(false) }

        Row(modifier = Modifier.fillMaxSize()) {
            // 宽屏模式：左侧可拖拽会话侧栏
            if (shouldShowPermanentSidebar) {
                CommonChatSessionSidebar(
                    sessions = sessions,
                    currentSessionId = currentSessionId,
                    onSessionSelected = onSessionSelected,
                    onNewSession = onNewSession,
                    onDeleteSession = onDeleteSession,
                    config = config,
                    onDeleteRequest = { sessionToDelete = it },
                    modifier = Modifier.width(sidebarWidthDp)
                )

                // 纵向拖拽分割线（遵循 column-resizer 规范）
                VerticalSplitter(
                    onDrag = { deltaPx ->
                        val deltaDp = with(density) { deltaPx.toDp() }
                        sidebarWidthDp = (sidebarWidthDp + deltaDp).coerceIn(180.dp, 420.dp)
                    }
                )
            }

            // 主对话区（独占整宽或自适应右半区）
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // 1. 顶部标题栏
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth().height(44.dp).then(draggableModifier)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = spacing.medium),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.small)
                            ) {
                                // 标题文案（在极端紧凑下可省略或缩小）
                                if (!isCompactHeader) {
                                    Text(
                                        text = config.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                // 嵌入模式或窄屏模式下的内联会话选择器 (AppDropdownMenu)
                                if (!shouldShowPermanentSidebar && config.showInlineSessionSelector) {
                                    AppDropdownMenu(
                                        expanded = isSessionMenuExpanded,
                                        onDismissRequest = { isSessionMenuExpanded = false },
                                        onExpandRequest = { isSessionMenuExpanded = true },
                                        matchAnchorWidth = false,
                                        contentWidthDp = 300.dp,
                                        trigger = { _, toggle ->
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { isSessionMenuExpanded = !isSessionMenuExpanded }
                                                    .tip("点击切换或新建会话")
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.ChatBubbleOutline,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(13.dp),
                                                        tint = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(
                                                        text = currentSession?.title ?: "默认会话",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.widthIn(max = if (isCompactHeader) 140.dp else 200.dp),
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Spacer(Modifier.width(2.dp))
                                                    Icon(
                                                        Icons.Default.KeyboardArrowDown,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(13.dp),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        },
                                        menuContent = { dismiss ->
                                            AppMenuItemRow(
                                                title = "新建对话",
                                                subtitle = "创建空白上下文会话",
                                                icon = Icons.Default.Add,
                                                onClick = {
                                                    dismiss()
                                                    onNewSession()
                                                }
                                            )
                                            HorizontalDivider(
                                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                                thickness = 1.dp,
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                            )
                                            sessions.forEach { sess ->
                                                AppMenuItemRow(
                                                    title = sess.title,
                                                    subtitle = "${sess.messages.size} 条对话",
                                                    icon = Icons.Default.ChatBubbleOutline,
                                                    isSelected = (sess.id == currentSessionId),
                                                    onClick = {
                                                        dismiss()
                                                        onSessionSelected(sess.id)
                                                    },
                                                    trailingAction = if (sessions.size > 1) {
                                                        {
                                                            IconButton(
                                                                onClick = {
                                                                    dismiss()
                                                                    sessionToDelete = sess
                                                                },
                                                                modifier = Modifier.size(24.dp).tip("删除此对话")
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Default.DeleteOutline,
                                                                    contentDescription = "删除会话",
                                                                    modifier = Modifier.size(15.dp),
                                                                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                                                                )
                                                            }
                                                        }
                                                    } else null
                                                )
                                            }
                                        }
                                    )
                                } else if (currentSession != null) {
                                    // 宽屏模式下展示普通药丸徽章
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = currentSession.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }

                            // 顶部中间弹性空白区（专职作为拖拽安全抓手）
                            Spacer(modifier = Modifier.weight(1f).fillMaxHeight().then(draggableModifier))

                            // 顶部自定义动作插槽
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.small)
                            ) {
                                // 长对话智能压缩快捷入口
                                if (onCompressRequested != null) {
                                    val uncompressedCount = messages.count { !it.isCompressed }
                                    val isHighContext = uncompressedCount >= 12

                                    if (isCompactHeader) {
                                        // 紧凑模式：小巧胶囊/图标按钮
                                        IconButton(
                                            onClick = onCompressRequested,
                                            modifier = Modifier
                                                .size(32.dp)
                                                .tip(if (isHighContext) "当前有 $uncompressedCount 条未压缩消息，建议执行长对话结晶压缩以大幅降低 Token 消耗" else "手动提炼长对话设计记忆并压缩上下文")
                                        ) {
                                            BadgedBox(
                                                badge = {
                                                    if (isHighContext) {
                                                        Badge { Text(uncompressedCount.toString()) }
                                                    }
                                                }
                                            ) {
                                                Icon(
                                                    Icons.Default.AutoAwesome,
                                                    contentDescription = "智能压缩",
                                                    modifier = Modifier.size(19.dp),
                                                    tint = if (isHighContext) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    } else {
                                        // 宽屏模式：展开 TextButton
                                        TextButton(
                                            onClick = onCompressRequested,
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = spacing.small, vertical = 4.dp),
                                            colors = if (isHighContext) {
                                                ButtonDefaults.textButtonColors(
                                                    containerColor = MaterialTheme.colorScheme.selectedBackground,
                                                    contentColor = MaterialTheme.colorScheme.onSurface
                                                )
                                            } else {
                                                ButtonDefaults.textButtonColors(
                                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            },
                                            modifier = Modifier
                                                .height(30.dp)
                                                .tip(if (isHighContext) "当前有 $uncompressedCount 条未压缩消息，建议执行长对话结晶压缩以大幅降低 Token 消耗并加速响应" else "手动提炼长对话设计记忆并压缩上下文")
                                        ) {
                                            Icon(
                                                Icons.Default.AutoAwesome,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(Modifier.width(spacing.extraSmall))
                                            Text(
                                                text = if (isHighContext) "压缩记忆 ($uncompressedCount)" else "智能压缩",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }

                                AppIconButton(
                                    imageVector = Icons.Default.VerticalAlignCenter,
                                    contentDescription = stringResource(Res.string.chat_auto_bring_into_view_cd),
                                    onClick = { autoBringIntoViewOnClick = !autoBringIntoViewOnClick },
                                    tier = AppIconButtonTier.STANDARD,
                                    tooltip = stringResource(
                                        if (autoBringIntoViewOnClick) Res.string.chat_auto_bring_into_view_on_tip
                                        else Res.string.chat_auto_bring_into_view_off_tip
                                    ),
                                    tint = if (autoBringIntoViewOnClick) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                )

                                if (onOpenAiSettings != null) {
                                    AppIconButton(
                                        imageVector = Icons.Default.Tune,
                                        contentDescription = stringResource(Res.string.chat_open_ai_settings_cd),
                                        onClick = onOpenAiSettings,
                                        tier = AppIconButtonTier.STANDARD,
                                        tooltip = stringResource(Res.string.chat_open_ai_settings_tip),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                topBarActions()
                            }
                        }
                    }

                    // 2. 中间消息气泡流
                    CommonChatMessageList(
                        messages = messages,
                        isGenerating = isGenerating,
                        sessionId = currentSessionId,
                        streamingText = streamingText,
                        emptyTipText = config.emptyTipText,
                        viewName = viewName,
                        viewSizeText = viewSizeText,
                        readyAssetCount = readyAssetCount,
                        designMemoryContext = designMemoryContext,
                        onRecompressRequested = onCompressRequested,
                        targetScrollMessageId = targetScrollMessageId,
                        onTargetScrollConsumed = onTargetScrollConsumed,
                        autoBringIntoViewOnClick = autoBringIntoViewOnClick,
                        onSuggestionClick = { suggestion ->
                            inputTextToInject = suggestion
                        },
                        onImageClick = { clickedUri ->
                            if (onImageClick != null) {
                                onImageClick(clickedUri)
                            } else {
                                lightboxImageUri = clickedUri
                            }
                        },
                        onVariantIndexChanged = { msg, newIdx ->
                            onSwitchVariant?.invoke(msg.id, newIdx)
                        },
                        onRegenerateRequested = { msg ->
                            onRegenerate?.invoke(msg.id)
                        },
                        onDeleteRequested = { msg ->
                            onDeleteMessage?.invoke(msg.id)
                        },
                        onContinueExecution = { msg ->
                            onContinueExecution?.invoke(msg.id)
                        },
                        onEditRequested = { msg ->
                            // 1. 回填文案
                            inputTextToInject = msg.effectiveText

                            // 2. 回填 @ 引用的上下文资源
                            if (mentionState != null) {
                                mentionState.clearMentions()
                                msg.attachedMentions.forEach { tag ->
                                    val rawPath = tag.path.orEmpty()
                                    val cleanTagTitle = tag.title.trim()
                                        .removePrefix("📁").removePrefix("📦").removePrefix("📄")
                                        .removePrefix("❖").removePrefix("🗖").trim()
                                    val matched = mentionCandidates.find { candidate ->
                                        (rawPath.isNotBlank() && (
                                            candidate.id == rawPath ||
                                            (candidate.payload as? MentionPayload.DocPayload)?.absolutePath == rawPath ||
                                            (candidate.payload as? MentionPayload.AssetPayload)?.assetHash == rawPath ||
                                            "asset_folder:${(candidate.payload as? MentionPayload.AssetFolderPayload)?.folderId}" == rawPath
                                        )) || candidate.title.equals(tag.title, ignoreCase = true) ||
                                            candidate.title.contains(cleanTagTitle, ignoreCase = true)
                                    } ?: if (rawPath.isNotBlank()) {
                                        val fileName = rawPath.replace('\\', '/').substringAfterLast('/').ifBlank { cleanTagTitle }
                                        MentionItem(
                                            id = rawPath,
                                            title = cleanTagTitle.ifBlank { fileName },
                                            subtitle = rawPath,
                                            category = MentionCategory.DOC,
                                            payload = MentionPayload.DocPayload(
                                                fileName = fileName,
                                                absolutePath = rawPath
                                            )
                                        )
                                    } else null

                                    if (matched != null) {
                                        mentionState.attachMention(matched)
                                    }
                                }
                            }

                            // 3. 回填附带的图片/文件资产
                            if (msg.inputImageUris.isNotEmpty()) {
                                filesToInject = msg.inputImageUris
                            }

                            // 4. 直接删除本轮对话（含用户提问及其紧随的 AI 回复）
                            onDeleteMessage?.invoke(msg.id)
                        },
                        onOpenViewRequested = onOpenViewRequested,
                        onMentionClick = { tag ->
                            val rawPath = tag.path.orEmpty()
                            val rawTitle = tag.title.trim()

                            // 1. 判断是否是素材库全量清单 (无论是新发送的标记还是历史消息的标题)
                            val isAllAssetsManifest = rawTitle.contains("全部素材库清单", ignoreCase = true) ||
                                                      rawTitle.contains("All Assets", ignoreCase = true) ||
                                                      rawPath.equals("all_assets_manifest", ignoreCase = true) ||
                                                      rawPath.equals("ALL", ignoreCase = true)

                            if (isAllAssetsManifest) {
                                val assetItems = mentionCandidates.filter { it.category == MentionCategory.ASSET && it.id != "all_assets_manifest" }
                                val sb = StringBuilder()
                                sb.appendLine("# 📦 项目素材库切片全量清单\n")
                                sb.appendLine("> 共计 **${assetItems.size}** 个已切片资产，AI排版统一通过 `assetHash` 精准装配。\n")
                                sb.appendLine("| 序号 | 切片文件名 | 资产唯一 Hash | 尺寸 (WxH) | 智能推断角色 |")
                                sb.appendLine("|:---:|:---|:---|:---:|:---|")
                                assetItems.forEachIndexed { index, item ->
                                    val p = item.payload as? MentionPayload.AssetPayload
                                    val dims = if (p != null && p.width > 0 && p.height > 0) "${p.width}x${p.height}" else "未知"
                                    val role = item.subtitle?.let { sub ->
                                        if (sub.contains("角色: ")) sub.substringAfter("角色: ").trim() else null
                                    } ?: "未标识 (待AI视觉审阅)"
                                    val hash = p?.assetHash.orEmpty().ifBlank { "未知" }
                                    sb.appendLine("| ${index + 1} | `${item.title.removePrefix("📦").trim()}` | `$hash` | $dims | $role |")
                                }
                                previewDocumentData = DocumentPreviewData(
                                    title = "项目素材库清单 (共 ${assetItems.size} 项)",
                                    content = sb.toString()
                                )
                                return@CommonChatMessageList
                            }

                            // 1.2 判断是否是素材库文件夹清单
                            val matchedFolderCandidate = mentionCandidates.find {
                                it.payload is MentionPayload.AssetFolderPayload && (
                                    it.id == rawPath ||
                                    "asset_folder:${(it.payload as MentionPayload.AssetFolderPayload).folderId}" == rawPath ||
                                    it.title.equals(rawTitle, ignoreCase = true) ||
                                    it.title.contains(rawTitle, ignoreCase = true) ||
                                    rawTitle.contains(it.title, ignoreCase = true)
                                )
                            }
                            val isFolderManifest = matchedFolderCandidate != null ||
                                    rawPath.startsWith("asset_folder:") ||
                                    (rawTitle.contains("📁") && !rawTitle.endsWith(".png") && !rawTitle.endsWith(".webp"))

                            if (isFolderManifest) {
                                val folderPayload = matchedFolderCandidate?.payload as? MentionPayload.AssetFolderPayload
                                val folderName = folderPayload?.folderName
                                    ?: rawTitle.removePrefix("📁").substringBefore("(").trim()
                                val folderPath = folderPayload?.folderPath.orEmpty()

                                val folderItems = mentionCandidates.filter {
                                    val p = it.payload as? MentionPayload.AssetPayload
                                    if (p == null || it.id == "all_assets_manifest") return@filter false
                                    if (folderPath.isNotBlank() && (p.filePath.contains("/$folderPath/") || p.filePath.contains("\\$folderPath\\") || p.filePath.endsWith("/$folderPath") || p.filePath.contains(folderPath))) {
                                        true
                                    } else {
                                        p.filePath.contains("/$folderName/") || p.filePath.contains("\\$folderName\\")
                                    }
                                }

                                val sb = StringBuilder()
                                sb.appendLine("# 📁 素材库文件夹清单: $folderName\n")
                                sb.appendLine("> 包含当前目录及其全部深度子文件夹，共计 **${folderItems.size}** 个切片资产，AI排版统一通过 `assetHash` 精准装配。\n")
                                sb.appendLine("| 序号 | 切片文件名 | 资产唯一 Hash | 尺寸 (WxH) | 智能推断角色 |")
                                sb.appendLine("|:---:|:---|:---|:---:|:---|")
                                folderItems.forEachIndexed { index, item ->
                                    val p = item.payload as? MentionPayload.AssetPayload
                                    val dims = if (p != null && p.width > 0 && p.height > 0) "${p.width}x${p.height}" else "未知"
                                    val role = item.subtitle?.let { sub ->
                                        if (sub.contains("角色: ")) sub.substringAfter("角色: ").trim() else null
                                    } ?: "未标识 (待AI视觉审阅)"
                                    val hash = p?.assetHash.orEmpty().ifBlank { "未知" }
                                    sb.appendLine("| ${index + 1} | `${item.title.removePrefix("📁").removePrefix("📦").trim()}` | `$hash` | $dims | $role |")
                                }

                                previewDocumentData = DocumentPreviewData(
                                    title = "文件夹素材清单: $folderName (共 ${folderItems.size} 项)",
                                    content = sb.toString()
                                )
                                return@CommonChatMessageList
                            }

                            // 2. 匹配候选列表尝试自愈真实实体 (兼容历史消息丢失路径的自愈)
                            val matchedCandidate = mentionCandidates.find {
                                it.title.equals(rawTitle, ignoreCase = true) ||
                                it.title.contains(rawTitle, ignoreCase = true) ||
                                rawTitle.contains(it.title, ignoreCase = true) ||
                                (it.payload as? MentionPayload.DocPayload)?.fileName.equals(rawTitle, ignoreCase = true)
                            }

                            // 3. 判断是否是切片图片素材
                            val isExplicitImage = rawPath.endsWith(".png", ignoreCase = true) ||
                                                  rawPath.endsWith(".webp", ignoreCase = true) ||
                                                  rawPath.endsWith(".jpg", ignoreCase = true) ||
                                                  rawPath.endsWith(".jpeg", ignoreCase = true)
                            val candidateAssetPath = (matchedCandidate?.payload as? MentionPayload.AssetPayload)?.filePath

                            val finalImagePath = if (isExplicitImage && rawPath.isNotBlank()) {
                                rawPath
                            } else if (!candidateAssetPath.isNullOrBlank() && (candidateAssetPath.endsWith(".png", ignoreCase = true) || candidateAssetPath.endsWith(".webp", ignoreCase = true))) {
                                candidateAssetPath
                            } else null

                            if (!finalImagePath.isNullOrBlank()) {
                                if (onImageClick != null) {
                                    onImageClick(finalImagePath)
                                } else {
                                    lightboxImageUri = finalImagePath
                                }
                                return@CommonChatMessageList
                            }

                            // 4. 判断是否是视图跳转
                            val viewId = (matchedCandidate?.payload as? MentionPayload.ViewPayload)?.viewId ?: if (tag.categoryName == "VIEW") rawPath else null
                            if (!viewId.isNullOrBlank() && onOpenViewRequested != null) {
                                onOpenViewRequested(viewId)
                                return@CommonChatMessageList
                            }

                            // 5. 普通外部规范文档查看 (如 UX_LAYOUT_SPEC.md)
                            val resolvedDocPath = (matchedCandidate?.payload as? MentionPayload.DocPayload)?.absolutePath
                                ?.ifBlank { null }
                                ?: rawPath.ifBlank { null }

                            previewDocumentData = DocumentPreviewData(
                                title = rawTitle.removePrefix("📄").removePrefix("📦").trim(),
                                filePath = resolvedDocPath,
                                content = if (resolvedDocPath == null && matchedCandidate == null) "附件信息：\n- 名称：$rawTitle\n- 类型：${tag.categoryName}\n（未能解析到本地磁盘路径）" else null
                            )
                        },
                        messageActions = messageActions,
                        imageActions = imageActions,
                        modifier = Modifier.weight(1f)
                    )

                    // 2.5 顶部通知/变更摘要插槽（如 AI 排版 Diff 与一键撤回卡片）
                    chatNoticeContent()

                    // 3. 底部多模态输入控制栏
                    // 根据宿主剩余可视范围动态计算联想浮层最大高度：取 55% 黄金视口比例，最低 240dp，最高 640dp
                    val dynamicMentionMaxHeight = remember(studioMaxHeight) {
                        (studioMaxHeight * 0.55f).coerceIn(240.dp, 640.dp)
                    }

                    val handleFileOrImagePreview: (String) -> Unit = { uriOrPath ->
                        val ext = uriOrPath.substringAfterLast('.', "").lowercase()
                        val isImage = ext in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "svg")
                        if (isImage) {
                            if (onImageClick != null) {
                                onImageClick(uriOrPath)
                            } else {
                                lightboxImageUri = uriOrPath
                            }
                        } else {
                            val fileName = uriOrPath.replace('\\', '/').substringAfterLast('/')
                            previewDocumentData = DocumentPreviewData(
                                title = fileName.ifBlank { "文档预览" },
                                filePath = uriOrPath
                            )
                        }
                    }

                    CommonChatInputBar(
                        isGenerating = isGenerating,
                        selectedModel = selectedModel,
                        onModelSelected = onModelSelected,
                        selectedApiFlavor = selectedApiFlavor,
                        onApiFlavorSelected = onApiFlavorSelected,
                        currentThinkingLevel = currentThinkingLevel,
                        onThinkingLevelSelected = onThinkingLevelSelected,
                        onSendMessage = onSendMessage,
                        config = config,
                        inputTextOverride = inputTextToInject,
                        onInputTextConsumed = { inputTextToInject = null },
                        onImagePreviewRequested = handleFileOrImagePreview,
                        onDeleteMentionItem = { item ->
                            val docPayload = item.payload as? MentionPayload.DocPayload
                            if (docPayload != null && docPayload.absolutePath.isNotBlank()) {
                                onDeleteExternalDoc?.invoke(docPayload.absolutePath)
                            }
                        },
                        mentionState = mentionState,
                        mentionCandidates = mentionCandidates,
                        mentionMaxHeight = dynamicMentionMaxHeight,
                        hoverPreviewConfig = hoverPreviewConfig,
                        onFilesDropped = onFilesDropped,
                        externalDroppedFiles = filesToInject,
                        onExternalDroppedFilesConsumed = { filesToInject = null },
                        activeSkills = activeSkills,
                        allSkills = allSkills,
                        enabledSkillIds = enabledSkillIds,
                        onToggleSkill = onToggleSkill,
                        onRefreshSkills = onRefreshSkills,
                        onOpenSkillsDirectory = onOpenSkillsDirectory,
                        skillMode = skillMode,
                        onSkillModeChanged = onSkillModeChanged,
                        onStopGeneration = onStopGeneration,
                        onCaptureCanvasSnapshotRequested = onCaptureCanvasSnapshotRequested,
                        isCapturingCanvasSnapshot = isCapturingCanvasSnapshot,
                        onOptimizePrompt = onOptimizePrompt,
                        leadingActions = inputLeadingActions,
                        trailingActions = inputTrailingActions
                    )
                }

                // 窄屏模式下弹出的会话覆盖层抽屉（仅在非嵌入模式兜底）
                if (!config.isEmbeddedMode && isNarrowMode && isNarrowSessionDrawerOpen) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f))
                            .clickable { isNarrowSessionDrawerOpen = false }
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp),
                            modifier = Modifier
                                .fillMaxHeight()
                                .widthIn(min = 260.dp, max = 320.dp)
                                .clickable(enabled = false) {}
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(spacing.small),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    IconButton(
                                        onClick = { isNarrowSessionDrawerOpen = false },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "关闭抽屉", modifier = Modifier.size(16.dp))
                                    }
                                }
                                CommonChatSessionSidebar(
                                    sessions = sessions,
                                    currentSessionId = currentSessionId,
                                    onSessionSelected = {
                                        onSessionSelected(it)
                                        isNarrowSessionDrawerOpen = false
                                    },
                                    onNewSession = {
                                        onNewSession()
                                        isNarrowSessionDrawerOpen = false
                                    },
                                    onDeleteSession = onDeleteSession,
                                    config = config,
                                    onDeleteRequest = {
                                        isNarrowSessionDrawerOpen = false
                                        sessionToDelete = it
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 内置通用原寸沉浸式图片灯箱（全屏大图、滚轮缩放、复制与资源管理器定位）
        lightboxImageUri?.let { uri ->
            CommonImageLightbox(
                imageUri = uri,
                onDismiss = { lightboxImageUri = null }
            )
        }

        // 附件文档与详情预览弹窗
        previewDocumentData?.let { data ->
            DocumentPreviewDialog(
                title = data.title,
                filePath = data.filePath,
                content = data.content,
                onDismissRequest = { previewDocumentData = null }
            )
        }

        // 删除会话通用模态覆层（居中置顶，完全杜绝系统 JDialog 嵌套层级遮蔽）
        sessionToDelete?.let { session ->
            CommonConfirmModalOverlay(
                title = "删除对话确认",
                message = "确定要删除对话 \"${session.title}\" 吗？此操作无法撤销。",
                confirmText = "确认删除",
                isDestructive = true,
                onConfirm = {
                    onDeleteSession(session.id)
                    sessionToDelete = null
                    Toast.show("会话已安全删除", ToastType.INFO)
                },
                onDismiss = {
                    sessionToDelete = null
                }
            )
        }
    }
}
