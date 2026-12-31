package com.uiforge.ui.component.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val HISTORY_INITIAL_CHUNK_SIZE = 16
private const val HISTORY_LOAD_MORE_CHUNK_SIZE = 16
private const val HISTORY_LOAD_MORE_MIN_DELAY_MS = 350L

@OptIn(ExperimentalFoundationApi::class)
private val NoOpBringIntoViewSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/**
 * 全场景通用 AI 对话消息气泡流组件 (一文件一 Composable)
 *
 * 核心特性：
 * 1. 【步骤级虚拟化容器】：采用 [LazyColumn]，实现按消息与长思维链步骤级的虚拟化渲染，彻底根除深层嵌套海量布局导致的性能卡顿；
 * 2. 【反向分段加载历史数据】：默认仅加载末尾一批消息/步骤，向上滑动到顶自动前置加载上一批并保持视口不跳动，直到加载至最开头；
 * 3. 【官方原生垂直滚动条】：接入 Compose 官方原生 [VerticalScrollbarAdapter](LazyListState)，滑块长度恒定稳定，拖拽极致丝滑；
 * 4. 【会话滚动位置记忆】：依托 [ChatScrollMemoryManager] 记录离开位置，退出去再进入无缝恢复，初次进入默认吸底看最新消息；
 * 5. 【悬浮直达底部胶囊】：向上翻阅历史时优雅浮现，新消息/打字中带未读红点，点击平滑直达最新；
 * 6. 【阅读保护吸底机制】：历史阅读中不扯拽视口，自发消息无条件吸底；
 * 7. 【智能时间分组标签】：相隔超 5 分钟自动插入轻量居中时间标签；
 * 8. 【按正文隔离划选与多答版本】：划选容器下沉至各气泡正文（避免整表共享 SelectionRegistrar 与滚动条/卡片顶栏干扰），完整支持 < 1/2 > 翻页与右键菜单。
 */
@OptIn(ExperimentalFoundationApi::class)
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
    autoBringIntoViewOnClick: Boolean = false,
    imageActions: (@Composable (imageUri: String) -> Unit)? = null,
    messageActions: @Composable RowScope.(message: VisualChatMessage) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val lazyListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val defaultBringIntoViewSpec = LocalBringIntoViewSpec.current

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

    val compressedCount = messages.count { it.isCompressed && it.compressionRecord == null }
    val hasInlineCompressionMarkers = remember(messages) {
        messages.any { it.compressionRecord != null }
    }
    val effectiveMessages = remember(messages) {
        if (messages.any { it.isCompressed && it.compressionRecord == null }) {
            messages.filter { it.compressionRecord != null || !it.isCompressed }
        } else {
            messages
        }
    }

    // 将 effectiveMessages 展平为虚拟化显示单元列表 (msgIndex, unitType, stepIndex)
    // unitType: 0 - 时间分割线, 1 - 用户气泡或无 steps 模型气泡, 2 - 模型气泡单 step, 3 - 模型气泡 body, 4 - 常驻压缩标记卡片
    val allUnits = remember(effectiveMessages) {
        val list = mutableListOf<Triple<Int, Int, Int>>()
        effectiveMessages.forEachIndexed { msgIdx, msg ->
            if (msg.compressionRecord != null) {
                list.add(Triple(msgIdx, 4, -1))
                return@forEachIndexed
            }
            val prevMsg = if (msgIdx > 0) effectiveMessages[msgIdx - 1] else null
            val showTimeDivider = prevMsg == null || prevMsg.compressionRecord != null || (msg.timestamp - prevMsg.timestamp > 300_000L)
            if (showTimeDivider && msg.timestamp > 0L) {
                list.add(Triple(msgIdx, 0, -1))
            }
            if (msg.role == "user" || msg.timelineSteps.isEmpty()) {
                list.add(Triple(msgIdx, 1, -1))
            } else {
                msg.timelineSteps.indices.forEach { stepIdx ->
                    list.add(Triple(msgIdx, 2, stepIdx))
                }
                list.add(Triple(msgIdx, 3, -1))
            }
        }
        list
    }

    // 反向分段加载历史数据状态机（按 sessionId 隔离）
    var visibleUnitCount by remember(sessionId) { mutableStateOf(HISTORY_INITIAL_CHUNK_SIZE) }
    var isLoadingMoreHistory by remember(sessionId) { mutableStateOf(false) }
    val totalUnits = allUnits.size
    val effectiveStart = (totalUnits - visibleUnitCount).coerceAtLeast(0)
    val hasMoreHistory = effectiveStart > 0
    val visibleUnits = remember(allUnits, effectiveStart) {
        if (effectiveStart > 0) allUnits.subList(effectiveStart, totalUnits) else allUnits
    }

    fun computeUnitKey(unit: Triple<Int, Int, Int>): String? {
        val (msgIdx, unitType, stepIdx) = unit
        val msg = effectiveMessages.getOrNull(msgIdx) ?: return null
        return when (unitType) {
            0 -> "time_divider_${msg.id}_${msg.timestamp}"
            4 -> msg.id
            1 -> msg.id
            2 -> {
                val step = msg.timelineSteps.getOrNull(stepIdx) ?: return null
                "${msg.id}_step_${stepIdx}_${step.id}"
            }
            3 -> "${msg.id}_body"
            else -> null
        }
    }

    fun loadMoreHistoryChunk() {
        if (!hasMoreHistory || isLoadingMoreHistory) return
        isLoadingMoreHistory = true
        shouldStickToBottom = false
        isUserInteracted = true
        val prevStart = effectiveStart
        val nextVisibleCount = (visibleUnitCount + HISTORY_LOAD_MORE_CHUNK_SIZE).coerceAtMost(totalUnits)
        val newStart = (totalUnits - nextVisibleCount).coerceAtLeast(0)
        val prepended = prevStart - newStart
        if (prepended <= 0) {
            isLoadingMoreHistory = false
            return
        }
        scope.launch {
            try {
                // 保证至少展示短暂加载动画，避免瞬间切换让用户误以为未触发加载
                delay(HISTORY_LOAD_MORE_MIN_DELAY_MS)
                // 在真正修改 visibleUnitCount 前的最后一刻抓取首个可见真实消息单元作为物理锚点
                val anchorItem = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                    item.key != "history_load_more_indicator" && item.key != "compressed_history_card"
                }
                val anchorKey = anchorItem?.key as? String
                val anchorOffset = if (anchorItem != null) (-anchorItem.offset).coerceAtLeast(0) else 0

                val newVisibleUnits = if (newStart > 0) allUnits.subList(newStart, totalUnits) else allUnits
                val willHaveHeader = newStart > 0 || (!hasInlineCompressionMarkers && (compressedCount > 0 || !designMemoryContext.isNullOrBlank()))
                val newHeaderCount = if (willHaveHeader) 1 else 0
                val targetIdxByKey = if (anchorKey != null) {
                    val foundUnitIdx = newVisibleUnits.indexOfFirst { computeUnitKey(it) == anchorKey }
                    if (foundUnitIdx >= 0) foundUnitIdx + newHeaderCount else null
                } else null

                visibleUnitCount = nextVisibleCount
                // 等待新列表测量完成，再按真实 key 锚点精确回位，彻底杜绝跳底或错位
                withFrameNanos { }
                withFrameNanos { }
                val currentTotal = lazyListState.layoutInfo.totalItemsCount
                if (targetIdxByKey != null && currentTotal > 0) {
                    shouldStickToBottom = false
                    lazyListState.scrollToItem(
                        index = targetIdxByKey.coerceIn(0, currentTotal - 1),
                        scrollOffset = anchorOffset
                    )
                }
            } finally {
                isLoadingMoreHistory = false
            }
        }
    }

    // 向上滑动到顶自动前置加载上一批并保持视口不跳动
    val currentHasMoreHistory by rememberUpdatedState(hasMoreHistory)
    val currentIsLoadingMore by rememberUpdatedState(isLoadingMoreHistory)
    LaunchedEffect(sessionId, hasRestoredScrollPosition) {
        if (!hasRestoredScrollPosition) return@LaunchedEffect
        snapshotFlow {
            lazyListState.firstVisibleItemIndex to lazyListState.isScrollInProgress
        }.collect { (firstIdx, _) ->
            if (firstIdx <= 1 && currentHasMoreHistory && !currentIsLoadingMore) {
                loadMoreHistoryChunk()
            }
        }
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

    // 核心物理高度监听：每当列表项撑大，只要处于吸底锁定态且处于生成态，贴紧最新内容
    LaunchedEffect(totalItemsCount, shouldStickToBottom, isGenerating) {
        if (hasRestoredScrollPosition && shouldStickToBottom && isGenerating && totalItemsCount > 0) {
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

    // 2. 新消息数量发生变化时 (仅在真正新增消息时吸底；避免进入会话或加载历史时误拽到底部)
    var previousMessagesSize by remember(sessionId) { mutableStateOf(messages.size) }
    LaunchedEffect(messages.size) {
        val isNewMessageAppended = messages.size > previousMessagesSize
        previousMessagesSize = messages.size
        if (isNewMessageAppended && messages.isNotEmpty()) {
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

    // 定向跳转至指定消息位置（来自 AI 生图资产管理等外部导航）
    LaunchedEffect(targetScrollMessageId) {
        val targetId = targetScrollMessageId ?: return@LaunchedEffect
        // 找到该消息的首个单元全局下标
        val globalIdx = allUnits.indexOfFirst { unit ->
            val msg = effectiveMessages.getOrNull(unit.first)
            msg?.id == targetId
        }
        if (globalIdx >= 0) {
            // 若该单元尚未处于可见视口窗口，自动扩容以包含该单元
            if (globalIdx < effectiveStart) {
                visibleUnitCount = (totalUnits - globalIdx).coerceAtLeast(visibleUnitCount)
                withFrameNanos { }
            }
            // 重新计算可见列表中的目标项 index
            val currentEffectiveStart = (totalUnits - visibleUnitCount).coerceAtLeast(0)
            val visibleUnitIndex = (globalIdx - currentEffectiveStart).coerceAtLeast(0)
            val headerDelta = if (currentEffectiveStart > 0) {
                1 // history_load_more_indicator
            } else if (compressedCount > 0 || !designMemoryContext.isNullOrBlank()) {
                1 // compressed_history_card
            } else {
                0
            }
            val targetItemIndex = visibleUnitIndex + headerDelta
            shouldStickToBottom = false
            lazyListState.animateScrollToItem(targetItemIndex)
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
                        CompositionLocalProvider(
                            LocalBringIntoViewSpec provides if (autoBringIntoViewOnClick) defaultBringIntoViewSpec else NoOpBringIntoViewSpec
                        ) {
                            LazyColumn(
                                state = lazyListState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 12.dp),
                                contentPadding = PaddingValues(vertical = spacing.medium),
                                verticalArrangement = Arrangement.spacedBy(spacing.medium)
                            ) {
                            // 1. 历史加载指示器 / 结晶与摘要卡片
                            if (hasMoreHistory) {
                                item(key = "history_load_more_indicator") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !isLoadingMoreHistory) {
                                                loadMoreHistoryChunk()
                                            }
                                            .padding(vertical = spacing.small),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (isLoadingMoreHistory) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(Modifier.width(spacing.small))
                                            Text(
                                                text = "正在加载更早记录...",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        } else {
                                            Text(
                                                text = "加载更早记录 (剩余 ${effectiveStart} 条)",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            } else if (!hasInlineCompressionMarkers && (compressedCount > 0 || !designMemoryContext.isNullOrBlank())) {
                                val estimatedTokensSaved = messages.filter { it.isCompressed && it.compressionRecord == null }.sumOf {
                                    it.prompt.length + it.textZh.length + it.textEn.length
                                } / 2
                                item(key = "compressed_history_card") {
                                    CompressedHistoryCard(
                                        compressedCount = compressedCount,
                                        summaryMarkdown = designMemoryContext ?: "",
                                        estimatedTokensSaved = estimatedTokensSaved,
                                        onRecompress = onRecompressRequested
                                    )
                                }
                            }

                            // 2. 虚拟化可见单元流渲染
                            visibleUnits.forEach { unit ->
                                val (msgIdx, unitType, stepIdx) = unit
                                val msg = effectiveMessages.getOrNull(msgIdx)
                                if (msg != null) {
                                    when (unitType) {
                                        0 -> {
                                            // 时间分割线
                                            item(key = "time_divider_${msg.id}_${msg.timestamp}") {
                                                ChatTimeDivider(timestamp = msg.timestamp)
                                            }
                                        }
                                        4 -> {
                                            // 常驻上下文压缩标记卡片（对齐 OpenCode 时间线风格）
                                            val record = msg.compressionRecord
                                            if (record != null) {
                                                item(key = msg.id) {
                                                    CompressedHistoryCard(
                                                        compressedCount = record.compressedCount,
                                                        summaryMarkdown = record.summaryMarkdown,
                                                        estimatedTokensSaved = record.estimatedTokensSaved.toInt(),
                                                        record = record,
                                                        timestamp = msg.timestamp,
                                                        onRecompress = onRecompressRequested
                                                    )
                                                }
                                            }
                                        }
                                        1 -> {
                                            // 用户气泡或无 steps 模型气泡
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
                                            } else {
                                                val isCurrentModelGenerating = isGenerating && (msgIdx == effectiveMessages.lastIndex)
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
                                            }
                                        }
                                        2 -> {
                                            // 模型气泡的单个 timeline step
                                            val step = msg.timelineSteps.getOrNull(stepIdx)
                                            if (step != null) {
                                                val isCurrentModelGenerating = isGenerating && (msgIdx == effectiveMessages.lastIndex)
                                                val modelText = msg.effectiveText
                                                val effectiveDisplayText = if (modelText.isNotBlank()) modelText else if (isCurrentModelGenerating) streamingText else ""
                                                item(key = "${msg.id}_step_${stepIdx}_${step.id}") {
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
                                        }
                                        3 -> {
                                            // 模型气泡的 body 项
                                            val isCurrentModelGenerating = isGenerating && (msgIdx == effectiveMessages.lastIndex)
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
                                }
                            }

                            // 流式打字中或正在生成气泡 (仅当列表末尾不是当前正在生成的实时模型气泡时，才由外部独立气泡兜底渲染)
                            if (isGenerating && effectiveMessages.lastOrNull()?.role != "model") {
                                item(key = "generating_bubble") {
                                    CommonGeneratingBubble(streamingText = streamingText)
                                }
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
