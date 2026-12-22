package com.uiforge.ui.component.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uiforge.model.chat.ChatTimelineStep
import com.uiforge.model.chat.ChatTimelineStepType
import com.uiforge.model.chat.VisualChatMessage
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.chat.bubble.CommonGeneratingBubble
import com.uiforge.ui.component.chat.bubble.CommonModelBubble
import com.uiforge.ui.component.chat.bubble.CommonUserBubble
import com.uiforge.ui.component.chat.bubble.ThinkingProcessCard
import com.uiforge.ui.component.chat.bubble.ToolExecutionStatusCard
import com.uiforge.ui.component.chat.empty.CommonChatEmptyWelcomeView
import com.uiforge.ui.component.chat.scroll.ChatScrollMemoryManager
import com.uiforge.ui.component.chat.scroll.ChatScrollToBottomButton
import com.uiforge.ui.component.chat.scroll.ChatTimeDivider
import com.uiforge.ui.component.markdown.AppMarkdown
import com.uiforge.ui.theme.LocalAppSpacing
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.chat_timeline_steps_collapse
import uiforge.composeapp.generated.resources.chat_timeline_steps_collapsed
import uiforge.composeapp.generated.resources.chat_timeline_steps_expand

private const val TIMELINE_COLLAPSE_THRESHOLD = 10
private const val TIMELINE_KEEP_TAIL_STEPS = 4

/**
 * 全场景通用 AI 对话消息气泡流组件 (一文件一 Composable)
 *
 * 核心特性：
 * 1. 【步骤级虚拟化容器】：采用 [LazyColumn]，实现按消息与长思维链步骤级的虚拟化渲染，彻底根除深层嵌套海量布局导致的性能卡顿；
 * 2. 【超长中间步骤默认折叠】：超过阈值自动收起历史中间步骤，展示精简摘要，保持视口高度轻盈可读；
 * 3. 【官方原生垂直滚动条】：接入 Compose 官方原生 [VerticalScrollbarAdapter](LazyListState)，滑块长度恒定稳定，拖拽极致丝滑；
 * 4. 【会话滚动位置记忆】：依托 [ChatScrollMemoryManager] 记录离开位置，退出去再进入无缝恢复，初次进入默认吸底看最新消息；
 * 5. 【悬浮直达底部胶囊】：向上翻阅历史时优雅浮现，新消息/打字中带未读红点，点击平滑直达最新；
 * 6. 【阅读保护吸底机制】：历史阅读中不扯拽视口，自发消息无条件吸底；
 * 7. 【智能时间分组标签】：相隔超 5 分钟自动插入轻量居中时间标签；
 * 8. 【按正文隔离划选与多答版本】：划选容器下沉至各气泡正文（避免整表共享 SelectionRegistrar 与滚动条/卡片顶栏干扰），完整支持 < 1/2 > 翻页与右键菜单。
 */
@Composable
fun CommonChatMessageList(
    messages: List<VisualChatMessage>,
    isGenerating: Boolean,
    sessionId: String? = null,
    streamingText: String = "",
    emptyTipText: String = "开始与 AI 助手对话，探索无限创意...",
    viewName: String = "",
    viewSizeText: String = "",
    readyAssetCount: Int = 0,
    onSuggestionClick: (String) -> Unit = {},
    onImageClick: ((String) -> Unit)? = null,
    onEditRequested: ((VisualChatMessage) -> Unit)? = null,
    onRegenerateRequested: ((VisualChatMessage) -> Unit)? = null,
    onDeleteRequested: ((VisualChatMessage) -> Unit)? = null,
    onVariantIndexChanged: ((message: VisualChatMessage, newIndex: Int) -> Unit)? = null,
    onOpenViewRequested: ((String) -> Unit)? = null,
    onMentionClick: ((com.uiforge.model.chat.ChatMentionTag) -> Unit)? = null,
    onContinueExecution: ((VisualChatMessage) -> Unit)? = null,
    designMemoryContext: String? = null,
    onRecompressRequested: (() -> Unit)? = null,
    targetScrollMessageId: String? = null,
    onTargetScrollConsumed: () -> Unit = {},
    imageActions: (@Composable (imageUri: String) -> Unit)? = null,
    messageActions: @Composable RowScope.(message: VisualChatMessage) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val lazyListState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val expandedStepGroups = remember(sessionId) { mutableStateMapOf<String, Boolean>() }

    // 标记当前 session 是否已有主动的用户滚动介入与是否已完成初次历史位置恢复
    var isUserInteracted by remember(sessionId) { mutableStateOf(false) }
    var hasRestoredScrollPosition by remember(sessionId) { mutableStateOf(false) }
    val cachedOffset = remember(sessionId) { ChatScrollMemoryManager.getScrollOffset(sessionId) }

    // 智能吸底锁定状态机：如果有历史缓存记录，初次挂载优先等待精准恢复位置，防止被吸底抢跑拽至末尾
    var shouldStickToBottom by remember(sessionId) { mutableStateOf(cachedOffset == null) }
    var previousFirstVisibleIndex by remember(sessionId) { mutableStateOf(0) }
    var previousScrollOffset by remember(sessionId) { mutableStateOf(0) }

    // 自动吸底感知：判断当前列表是否贴近底部 (距底 <= 80px)
    val isNearBottom by remember {
        derivedStateOf {
            val info = lazyListState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            last == null || (last.index >= info.totalItemsCount - 1 && (last.offset + last.size) <= info.viewportEndOffset + 80)
        }
    }

    // 监听用户手势拖拽与滚动：用户主动向上翻阅历史时解除吸底锁定；滚回底部时重新恢复吸底锁定
    LaunchedEffect(lazyListState.firstVisibleItemIndex, lazyListState.firstVisibleItemScrollOffset, lazyListState.isScrollInProgress) {
        if (lazyListState.isScrollInProgress) {
            isUserInteracted = true
            val isScrollingUp = lazyListState.firstVisibleItemIndex < previousFirstVisibleIndex ||
                (lazyListState.firstVisibleItemIndex == previousFirstVisibleIndex && lazyListState.firstVisibleItemScrollOffset < previousScrollOffset)
            if (isScrollingUp || !isNearBottom) {
                // 用户向上滑动或已离开底部：锁定解除，保护历史阅读体验
                shouldStickToBottom = false
            } else if (isNearBottom) {
                // 用户主动滑动贴底：恢复吸底模式
                shouldStickToBottom = true
            }
        }
        previousFirstVisibleIndex = lazyListState.firstVisibleItemIndex
        previousScrollOffset = lazyListState.firstVisibleItemScrollOffset
    }

    val compressedCount = messages.count { it.isCompressed }
    val effectiveMessages = remember(messages) {
        if (messages.any { it.isCompressed }) messages.filter { !it.isCompressed } else messages
    }

    // 会话进入或布局测量完成时的滚动位置记忆恢复：绝不无脑把页面拽到最极限底端
    val totalItemsCount = lazyListState.layoutInfo.totalItemsCount
    LaunchedEffect(sessionId, totalItemsCount) {
        if (totalItemsCount > 0 && !hasRestoredScrollPosition) {
            if (cachedOffset != null) {
                // 存在历史离开位置：若用户尚未手动介入滚动，精准恢复至上次位置
                if (!isUserInteracted) {
                    val targetIndex = cachedOffset.coerceIn(0, totalItemsCount - 1)
                    lazyListState.scrollToItem(targetIndex)
                    shouldStickToBottom = targetIndex >= totalItemsCount - 1
                }
            } else {
                // 初次进入会话或软件重启无缓存：
                // 若已有历史消息，默认滚动至最底部最新消息处并激活吸底锁定；空会话则停留在首屏顶部
                if (!isUserInteracted) {
                    if (messages.isNotEmpty()) {
                        lazyListState.scrollToItem((totalItemsCount - 1).coerceAtLeast(0))
                        shouldStickToBottom = true
                    } else {
                        lazyListState.scrollToItem(0)
                        shouldStickToBottom = false
                    }
                }
            }
            hasRestoredScrollPosition = true
        }
    }

    // 核心物理高度监听：每当列表项撑大，只要处于吸底锁定态，贴紧最新内容
    LaunchedEffect(totalItemsCount, shouldStickToBottom) {
        if (hasRestoredScrollPosition && shouldStickToBottom && totalItemsCount > 0) {
            lazyListState.scrollToItem(totalItemsCount - 1)
        }
    }

    // 实时缓存用户滑动的位置：只有在历史位置恢复完成之后，才允许写回保存，防止初始未就绪时被脏数据冲刷
    LaunchedEffect(lazyListState.firstVisibleItemIndex, hasRestoredScrollPosition) {
        if (hasRestoredScrollPosition && lazyListState.layoutInfo.totalItemsCount > 0) {
            ChatScrollMemoryManager.saveScrollOffset(sessionId, lazyListState.firstVisibleItemIndex)
        }
    }

    // 记录是否有在非底部产生的新内容
    var hasUnseenBottomContent by remember { mutableStateOf(false) }

    // 智能平滑吸底：
    // 1. 生成状态变化时（刚进入生成态时重置为吸底锁定）
    LaunchedEffect(isGenerating) {
        if (isGenerating) {
            shouldStickToBottom = true
            hasUnseenBottomContent = false
            val count = lazyListState.layoutInfo.totalItemsCount
            if (count > 0) {
                lazyListState.animateScrollToItem(count - 1)
            }
        }
    }

    // 2. 新消息数量发生变化时 (自身发送提问时吸底；若是大模型完成消息入库，根据吸底锁定状态平滑贴底收尾)
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            val lastMsg = messages.lastOrNull()
            val count = lazyListState.layoutInfo.totalItemsCount
            if (lastMsg?.role == "user") {
                shouldStickToBottom = true
                hasUnseenBottomContent = false
                if (count > 0) {
                    lazyListState.animateScrollToItem(count - 1)
                }
            } else {
                if (shouldStickToBottom) {
                    // 模型消息完整入库收尾：平滑滚动到最新底部，确保内容完整呈现
                    if (count > 0) {
                        lazyListState.animateScrollToItem(count - 1)
                    }
                    hasUnseenBottomContent = false
                } else {
                    // 用户正在上方翻看历史，不强行扯拽视口，点亮未读红点
                    hasUnseenBottomContent = !isNearBottom
                }
            }
        }
    }

    // 3. 流式打字期间：跟随吸底锁定
    LaunchedEffect(streamingText) {
        if (isGenerating && streamingText.isNotBlank()) {
            if (shouldStickToBottom) {
                val count = lazyListState.layoutInfo.totalItemsCount
                if (count > 0) {
                    lazyListState.scrollToItem(count - 1)
                }
                hasUnseenBottomContent = false
            } else {
                hasUnseenBottomContent = true
            }
        }
    }

    // 一旦滚动回底部，清除未读状态
    LaunchedEffect(isNearBottom) {
        if (isNearBottom) {
            hasUnseenBottomContent = false
        }
    }

    // 预计算每条消息对应的首个 LazyColumn item index，支持精确定向跳转
    val messageItemIndexMap = remember(
        effectiveMessages,
        expandedStepGroups.toMap(),
        compressedCount,
        designMemoryContext
    ) {
        val map = mutableMapOf<String, Int>()
        var currentIndex = 0
        if (compressedCount > 0 || !designMemoryContext.isNullOrBlank()) {
            currentIndex++
        }
        effectiveMessages.forEachIndexed { index, msg ->
            val prevMsg = if (index > 0) effectiveMessages[index - 1] else null
            val showTimeDivider = prevMsg == null || (msg.timestamp - prevMsg.timestamp > 300_000L)
            if (showTimeDivider && msg.timestamp > 0L) {
                currentIndex++
            }
            map[msg.id] = currentIndex
            if (msg.role == "user" || msg.timelineSteps.isEmpty()) {
                currentIndex++
            } else {
                val isCollapsible = msg.timelineSteps.size > TIMELINE_COLLAPSE_THRESHOLD
                val isGroupExpanded = expandedStepGroups[msg.id] == true
                if (isCollapsible && !isGroupExpanded) {
                    currentIndex++ // summary
                    val hiddenCount = msg.timelineSteps.size - TIMELINE_KEEP_TAIL_STEPS
                    val visibleCount = msg.timelineSteps.size - hiddenCount
                    currentIndex += visibleCount
                } else {
                    if (isCollapsible) {
                        currentIndex++ // toggle
                    }
                    currentIndex += msg.timelineSteps.size
                }
                currentIndex++ // body
            }
        }
        map
    }

    // 定向跳转至指定消息位置（来自 AI 生图资产管理等外部导航）
    val targetIndex = targetScrollMessageId?.let { messageItemIndexMap[it] }
    LaunchedEffect(targetScrollMessageId, targetIndex) {
        if (targetScrollMessageId != null && targetIndex != null) {
            shouldStickToBottom = false
            lazyListState.animateScrollToItem(targetIndex)
            onTargetScrollConsumed()
        }
    }

    val codeCoordinator = remember { com.uiforge.ui.component.markdown.CodeBlockScrollCoordinator() }

    Box(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(horizontal = spacing.medium)) {
            val maxBubbleWidth = (maxWidth * 0.85f).coerceAtLeast(320.dp)
            val currentViewportHeight = maxHeight

            androidx.compose.runtime.CompositionLocalProvider(
                com.uiforge.ui.component.markdown.LocalChatViewportHeight provides currentViewportHeight,
                com.uiforge.ui.component.markdown.LocalCodeScrollCoordinator provides codeCoordinator
            ) {
                if (messages.isEmpty() && !isGenerating) {
                    CommonChatEmptyWelcomeView(
                        viewName = viewName,
                        viewSizeText = viewSizeText,
                        readyAssetCount = readyAssetCount,
                        onSuggestionClick = onSuggestionClick
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        LazyColumn(
                            state = lazyListState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 12.dp),
                            contentPadding = PaddingValues(vertical = spacing.medium),
                            verticalArrangement = Arrangement.spacedBy(spacing.medium)
                        ) {
                            val estimatedTokensSaved = messages.filter { it.isCompressed }.sumOf {
                                it.prompt.length + it.textZh.length + it.textEn.length
                            } / 2

                            // 若存在长对话结晶或设计记忆摘要，在列表最顶部以折叠卡片形式渲染
                            if (compressedCount > 0 || !designMemoryContext.isNullOrBlank()) {
                                item(key = "compressed_history_card") {
                                    CompressedHistoryCard(
                                        compressedCount = compressedCount,
                                        summaryMarkdown = designMemoryContext ?: "",
                                        estimatedTokensSaved = estimatedTokensSaved,
                                        onRecompress = onRecompressRequested
                                    )
                                }
                            }

                            effectiveMessages.forEachIndexed { index, msg ->
                                // 智能时间分组标签 (相隔超 5 分钟自动插入居中标签)
                                val prevMsg = if (index > 0) effectiveMessages[index - 1] else null
                                val showTimeDivider = prevMsg == null || (msg.timestamp - prevMsg.timestamp > 300_000L)
                                if (showTimeDivider && msg.timestamp > 0L) {
                                    item(key = "time_divider_${msg.id}_${msg.timestamp}") {
                                        ChatTimeDivider(timestamp = msg.timestamp)
                                    }
                                }

                                if (msg.role == "user") {
                                    item(key = msg.id) {
                                        CommonUserBubble(
                                            message = msg,
                                            maxBubbleWidth = maxBubbleWidth,
                                            onImageClick = onImageClick,
                                            onMentionClick = onMentionClick,
                                            onEditRequested = onEditRequested,
                                            onRegenerateRequested = onRegenerateRequested,
                                            onDeleteRequested = onDeleteRequested
                                        )
                                    }
                                } else if (msg.timelineSteps.isEmpty()) {
                                    // 兼容历史旧会话 JSON：直接走原版 CommonModelBubble
                                    val isCurrentModelGenerating = isGenerating && (index == effectiveMessages.lastIndex)
                                    item(key = msg.id) {
                                        CommonModelBubble(
                                            message = msg,
                                            maxBubbleWidth = maxBubbleWidth,
                                            isGenerating = isCurrentModelGenerating,
                                            streamingText = if (isCurrentModelGenerating) streamingText else "",
                                            onImageClick = onImageClick,
                                            onVariantIndexChanged = { newIdx ->
                                                onVariantIndexChanged?.invoke(msg, newIdx)
                                            },
                                            onRegenerateRequested = onRegenerateRequested,
                                            onDeleteRequested = onDeleteRequested,
                                            onOpenViewRequested = onOpenViewRequested,
                                            onContinueExecution = onContinueExecution,
                                            imageActions = imageActions,
                                            messageActions = messageActions
                                        )
                                    }
                                } else {
                                    val isCurrentModelGenerating = isGenerating && (index == effectiveMessages.lastIndex)
                                    val modelText = msg.effectiveText
                                    val effectiveDisplayText = if (modelText.isNotBlank()) modelText else if (isCurrentModelGenerating) streamingText else ""

                                    val isCollapsible = msg.timelineSteps.size > TIMELINE_COLLAPSE_THRESHOLD
                                    val isGroupExpanded = expandedStepGroups[msg.id] == true

                                    val visibleSteps: List<ChatTimelineStep>
                                    val startIndex: Int

                                    if (isCollapsible && !isGroupExpanded) {
                                        val hiddenCount = msg.timelineSteps.size - TIMELINE_KEEP_TAIL_STEPS
                                        val hiddenSteps = msg.timelineSteps.subList(0, hiddenCount)
                                        val toolCount = hiddenSteps.count { it.type == ChatTimelineStepType.TOOL_CALL }
                                        val thinkCount = hiddenSteps.count { it.type == ChatTimelineStepType.THINKING }

                                        item(key = "${msg.id}_collapsed_summary") {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(start = 40.dp),
                                                horizontalArrangement = Arrangement.Start
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                                                    modifier = Modifier.widthIn(max = maxBubbleWidth)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.small),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(
                                                            text = stringResource(
                                                                Res.string.chat_timeline_steps_collapsed,
                                                                hiddenCount,
                                                                toolCount,
                                                                thinkCount
                                                            ),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                        Spacer(Modifier.width(spacing.small))
                                                        TextButton(
                                                            onClick = { expandedStepGroups[msg.id] = true },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                                        ) {
                                                            Text(
                                                                text = stringResource(Res.string.chat_timeline_steps_expand),
                                                                style = MaterialTheme.typography.labelMedium,
                                                                color = MaterialTheme.colorScheme.primary
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        startIndex = hiddenCount
                                        visibleSteps = msg.timelineSteps.subList(hiddenCount, msg.timelineSteps.size)
                                    } else {
                                        if (isCollapsible) {
                                            item(key = "${msg.id}_collapse_toggle") {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(start = 40.dp),
                                                    horizontalArrangement = Arrangement.Start
                                                ) {
                                                    TextButton(
                                                        onClick = { expandedStepGroups[msg.id] = false },
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                    ) {
                                                        Text(
                                                            text = stringResource(Res.string.chat_timeline_steps_collapse),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        startIndex = 0
                                        visibleSteps = msg.timelineSteps
                                    }

                                    visibleSteps.forEachIndexed { relativeIndex, step ->
                                        val stepIndex = startIndex + relativeIndex
                                        item(key = "${msg.id}_step_${stepIndex}_${step.id}") {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(start = 40.dp),
                                                horizontalArrangement = Arrangement.Start
                                            ) {
                                                Box(modifier = Modifier.widthIn(max = maxBubbleWidth)) {
                                                    when (step.type) {
                                                        ChatTimelineStepType.THINKING -> {
                                                            val stepThought = step.thought.orEmpty()
                                                            val stepThinking = isCurrentModelGenerating && !step.isThinkingComplete && !msg.isError
                                                            if (stepThought.isNotBlank() || stepThinking) {
                                                                ThinkingProcessCard(
                                                                    thought = stepThought,
                                                                    isThinking = stepThinking,
                                                                    durationMs = step.durationMs,
                                                                    cardKey = "${msg.id}_${step.id}"
                                                                )
                                                            }
                                                        }
                                                        ChatTimelineStepType.TOOL_CALL -> {
                                                            val matchedRecord = step.toolCallIndex?.let { msg.toolCalls.getOrNull(it) }
                                                                ?: step.toolCallId?.let { targetId ->
                                                                    msg.toolCalls.firstOrNull {
                                                                        (it.callId != null && it.callId == targetId) ||
                                                                            (it.id.isNotBlank() && it.id == targetId)
                                                                    }
                                                                }
                                                            if (matchedRecord != null) {
                                                                ToolExecutionStatusCard(
                                                                    record = matchedRecord,
                                                                    onImageClick = onImageClick,
                                                                    imageActions = imageActions
                                                                )
                                                            }
                                                        }
                                                        ChatTimelineStepType.TEXT -> {
                                                            val stepText = step.text?.takeIf { it.isNotBlank() }
                                                            if (stepText != null && stepText != effectiveDisplayText) {
                                                                SelectionContainer {
                                                                    AppMarkdown(content = stepText)
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // 正文/尾部 body 项：复用 CommonModelBubble 完整能力
                                    item(key = "${msg.id}_body") {
                                        val bodyMessage = msg.copy(
                                            timelineSteps = emptyList(),
                                            toolCalls = emptyList(),
                                            thought = null,
                                            interactionId = msg.interactionId ?: if (msg.toolCalls.isNotEmpty()) "recoverable_${msg.id}" else null
                                        )
                                        CommonModelBubble(
                                            message = bodyMessage,
                                            maxBubbleWidth = maxBubbleWidth,
                                            isGenerating = isCurrentModelGenerating,
                                            streamingText = if (isCurrentModelGenerating) streamingText else "",
                                            onImageClick = onImageClick,
                                            onVariantIndexChanged = { newIdx ->
                                                onVariantIndexChanged?.invoke(msg, newIdx)
                                            },
                                            onRegenerateRequested = onRegenerateRequested,
                                            onDeleteRequested = onDeleteRequested,
                                            onOpenViewRequested = onOpenViewRequested,
                                            onContinueExecution = onContinueExecution,
                                            imageActions = imageActions,
                                            messageActions = messageActions
                                        )
                                    }
                                }
                            }

                            // 流式打字中或正在生成气泡 (仅当列表末尾不是当前正在生成的实时模型气泡时，才由外部独立气泡兜底渲染)
                            if (isGenerating && effectiveMessages.lastOrNull()?.role != "model") {
                                item(key = "generating_bubble") {
                                    CommonGeneratingBubble(streamingText = streamingText)
                                }
                            }
                        }

                        // 1. 桌面端官方原生垂直滚动条 (LazyListState 重载)
                        VerticalScrollbarAdapter(
                            scrollState = lazyListState,
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                        )

                        // 2. 悬浮「回到底部」直达胶囊按钮
                        ChatScrollToBottomButton(
                            visible = !isNearBottom,
                            hasNewMessage = hasUnseenBottomContent || (isGenerating && !isNearBottom),
                            onClick = {
                                shouldStickToBottom = true
                                hasUnseenBottomContent = false
                                scope.launch {
                                    val count = lazyListState.layoutInfo.totalItemsCount
                                    if (count > 0) {
                                        lazyListState.animateScrollToItem(count - 1)
                                    }
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(bottom = 16.dp, end = 20.dp)
                        )
                    }
                }
            }
        }
    }
}
