package com.uiforge.ui.component.chat.bubble

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.model.chat.ChatTimelineStepType
import com.uiforge.model.chat.VisualChatMessage
import com.uiforge.service.chat.ChatErrorClassifier
import com.uiforge.ui.component.markdown.AppMarkdown
import com.uiforge.ui.component.tip
import com.uiforge.ui.component.AppMenu
import com.uiforge.ui.component.AppMenuItemRow
import com.uiforge.ui.component.AppMenuTier
import androidx.compose.ui.text.font.FontWeight
import com.uiforge.ui.theme.LocalAppSpacing

/**
 * 全场景通用 AI 模型回复气泡组件 (一文件一 Composable)
 *
 * 核心特性：
 * 1. 鼠标文字自由划选与复制，Initial 阶段拦截右键彻底阻断原生系统 copy 弹窗；
 * 2. 回复底部最开头展示：回复模型标签、耗时、Token 统计情况；
 * 3. 回复底部最后展示：单问多答子对话版本翻页条 (< 1/3 >) 以及一键复制所有文案图标；
 * 4. 思维链思考过程折叠/展开；
 * 5. 支持右键/长按弹出高级二级操作菜单（复制、重新生成、删除本轮）。
 */
@Composable
fun CommonModelBubble(
    message: VisualChatMessage,
    maxBubbleWidth: Dp,
    isGenerating: Boolean = false,
    streamingText: String = "",
    onImageClick: ((String) -> Unit)? = null,
    onVariantIndexChanged: ((newIndex: Int) -> Unit)? = null,
    onRegenerateRequested: ((VisualChatMessage) -> Unit)? = null,
    onDeleteRequested: ((VisualChatMessage) -> Unit)? = null,
    onOpenViewRequested: ((String) -> Unit)? = null,
    onContinueExecution: ((VisualChatMessage) -> Unit)? = null,
    imageActions: (@Composable (imageUri: String) -> Unit)? = null,
    messageActions: @Composable RowScope.(message: VisualChatMessage) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val density = LocalDensity.current
    val copy = rememberClipboardAction()
    var showContextMenu by remember { mutableStateOf(false) }
    var menuOffset by remember { mutableStateOf(DpOffset.Zero) }

    val modelText = message.effectiveText
    val effectiveDisplayText = if (modelText.isNotBlank()) modelText else if (isGenerating) streamingText else ""
    val variants = message.effectiveVariants
    val hasVariants = variants.size > 1
    val currentVariantIdx = message.activeVariantIndex.coerceIn(0, (variants.size - 1).coerceAtLeast(0))

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(32.dp).tip(if (isGenerating) "AI 思考与生成中" else "Gemini AI 助手")
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isGenerating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = "AI",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }
        Spacer(Modifier.width(spacing.small))

        Column(
            horizontalAlignment = Alignment.Start,
            modifier = Modifier.widthIn(max = maxBubbleWidth)
        ) {
            Box {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    shape = RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                    modifier = Modifier.pointerInput(message.id) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                    val pos = event.changes.firstOrNull()?.position ?: Offset.Zero
                                    menuOffset = DpOffset(
                                        with(density) { pos.x.toDp() },
                                        with(density) { pos.y.toDp() }
                                    )
                                    event.changes.forEach { it.consume() }
                                    showContextMenu = true
                                }
                            }
                        }
                    }
                ) {
                    Column(modifier = Modifier.padding(spacing.medium)) {
                        if (message.timelineSteps.isNotEmpty()) {
                            // 按实际产出顺序穿插渲染：思考链 / 工具调用 / 中间正文
                            Column(
                                modifier = Modifier.padding(bottom = if (effectiveDisplayText.isNotBlank() || isGenerating) spacing.small else 0.dp),
                                verticalArrangement = Arrangement.spacedBy(spacing.small)
                            ) {
                                message.timelineSteps.forEach { step ->
                                    when (step.type) {
                                        ChatTimelineStepType.THINKING -> {
                                            val stepThought = step.thought.orEmpty()
                                            val stepThinking = isGenerating && !step.isThinkingComplete && !message.isError
                                            if (stepThought.isNotBlank() || stepThinking) {
                                                ThinkingProcessCard(
                                                    thought = stepThought,
                                                    isThinking = stepThinking,
                                                    durationMs = step.durationMs,
                                                    cardKey = "${message.id}_${step.id}"
                                                )
                                            }
                                        }
                                        ChatTimelineStepType.TOOL_CALL -> {
                                            val matchedRecord = step.toolCallIndex?.let { message.toolCalls.getOrNull(it) }
                                                ?: step.toolCallId?.let { targetId ->
                                                    message.toolCalls.firstOrNull {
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
                        } else {
                            // 兼容历史旧会话 JSON：顶部汇总思维链 + 工具调用卡片列表
                            // 1. 思维链思考过程 (Thought Chain，高阶折叠与耗时呈现)
                            // 去伪存真铁律：
                            // ① 仅当模型真正输出了明文思维链内容时 (!message.thought.isNullOrBlank())，生成结束后才展示思考卡片并支持折叠；
                            // ② 若模型未输出明文思维链，绝不凭空拼凑伪造凭据卡片；
                            // ③ 若当前正处于生成中且正文尚未输出，呈现微光呼吸脉冲动画与秒表计时，绝不展现空 Surface
                            val hasRealThought = !message.thought.isNullOrBlank()
                            val isThinkingNow = isGenerating && effectiveDisplayText.isBlank() && !message.isError
                            val shouldShowThinking = hasRealThought || (isThinkingNow && message.toolCalls.isEmpty())
                            if (shouldShowThinking) {
                                ThinkingProcessCard(
                                    thought = message.thought ?: "",
                                    isThinking = isThinkingNow,
                                    durationMs = message.durationMs,
                                    cardKey = "${message.id}_legacy",
                                    modifier = Modifier.padding(bottom = if (effectiveDisplayText.isNotBlank() || message.toolCalls.isNotEmpty()) spacing.small else 0.dp)
                                )
                            }

                            // 1.5 工具调用状态与结果卡片
                            if (message.toolCalls.isNotEmpty()) {
                                Column(
                                    modifier = Modifier.padding(bottom = if (effectiveDisplayText.isNotBlank() || isGenerating) spacing.small else 0.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    message.toolCalls.forEach { record ->
                                        ToolExecutionStatusCard(
                                            record = record,
                                            onImageClick = onImageClick,
                                            imageActions = imageActions
                                        )
                                    }
                                }
                            }
                        }

                        // 2. 模型核心正文 或 专属错误卡片
                        // 核心防误判铁律：
                        // ① 严禁在消息处于初始占位或流式推演未完成阶段 (isGenerating == true) 误报为服务响应异常；
                        // ② 生成结束后，只要被明确标记为异常且非用户主动取消 (message.isError || errorMessage != null)，即使此前执行过部分工具，
                        //    也必须完整呈现 ChatErrorActionCard，杜绝异常被工具记录静默吞没；用户主动中止则仅呈现取消提示，绝不弹出错误红框；
                        val isCancelled = message.isCancelled || effectiveDisplayText.contains("用户已主动中止本次生成")
                        val isCurrentVariantFailed = !isGenerating && !isCancelled && (
                            message.isError ||
                            (!message.errorMessage.isNullOrBlank()) ||
                            modelText.startsWith("⚠️")
                        )
                        if (isCurrentVariantFailed) {
                            val errDetail = message.errorMessage?.ifBlank { null }
                                ?: modelText.ifBlank { null }
                                ?: "未捕获到服务正文（可点击顶部工具栏核验原始响应）"
                            val classified = remember(errDetail) { ChatErrorClassifier.classify(errDetail) }
                            ChatErrorActionCard(
                                classifiedError = classified,
                                hasRecoverableContext = message.toolCalls.isNotEmpty() || !message.interactionId.isNullOrBlank(),
                                onContinueExecution = onContinueExecution?.let { cb -> { cb(message) } }
                            )
                        } else if (effectiveDisplayText.isNotBlank()) {
                            SelectionContainer {
                                AppMarkdown(
                                    content = effectiveDisplayText
                                )
                            }

                            // 门禁铁律：若该消息包含界面排版方案，必须同时包含排版标记与标准 json 代码块，绝不因普通对话中包含工具名就误挂按钮
                            if (effectiveDisplayText.contains("已完成界面排版规划方案") && effectiveDisplayText.contains("```json")) {
                                val viewName = Regex("""🛠️ \*\*已完成界面排版规划方案: \[([^\]]+)\]\*\*""").find(effectiveDisplayText)?.groupValues?.get(1)
                                    ?: Regex("""(?:\\?"|")viewName(?:\\?"|")\s*:\s*(?:\\?"|")([^"\\]+)""").find(message.prompt)?.groupValues?.get(1)
                                    ?: "Main"

                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = { onOpenViewRequested?.invoke(viewName) },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.onSurface,
                                        contentColor = MaterialTheme.colorScheme.surface
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("应用排版方案到画布 [$viewName]", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                }
                            }
                        } else if (isGenerating && message.toolCalls.isNotEmpty()) {
                            // 多轮工具调用执行后，正在等待模型生成最终文本答复时的微光加载态
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = spacing.extraSmall)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.5.dp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.width(spacing.small))
                                Text(
                                    text = "正在分析整理最终答复...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // 3. 用户主动中止/取消的专属视觉标记 (在数据下方居中呈现，低饱和度克制优雅，杜绝刺眼红框)
                        if (isCancelled) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = spacing.small),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "-- 取消 --",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                )
                            }
                        }

                        // 4. 模型生成的图片兜底展示（仅当未被工具调用卡片就地内联呈现时展示，杜绝重复渲染）
                        val hasInlinedToolImage = message.toolCalls.any { !it.imageUri.isNullOrBlank() && it.imageUri == message.generatedImageUri }
                        if (!hasInlinedToolImage) {
                            message.generatedImageUri?.takeIf { it.isNotBlank() }?.let { imgUri ->
                                Spacer(Modifier.height(spacing.small))
                                AsyncImage(
                                    model = imgUri,
                                    contentDescription = "生成结果图片",
                                    modifier = Modifier
                                        .size(200.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                        .clickable { onImageClick?.invoke(imgUri) },
                                    contentScale = ContentScale.Fit
                                )
                                imageActions?.invoke(imgUri)
                            }
                        }
                    }
                }

                // 右键上下文菜单 (阻断原生系统 copy 弹窗，跟随光标偏移)
                if (onRegenerateRequested != null || onDeleteRequested != null) {
                    AppMenu(
                        expanded = showContextMenu,
                        onDismissRequest = { showContextMenu = false },
                        tier = AppMenuTier.COMPACT,
                        title = "消息操作"
                    ) {
                        if (onRegenerateRequested != null) {
                            AppMenuItemRow(
                                title = "重新生成回答",
                                icon = Icons.Default.Refresh,
                                onClick = {
                                    showContextMenu = false
                                    onRegenerateRequested(message)
                                }
                            )
                        }

                        if (onDeleteRequested != null) {
                            if (onRegenerateRequested != null) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            }
                            AppMenuItemRow(
                                title = "删除本轮对话",
                                icon = Icons.Default.DeleteOutline,
                                iconTint = MaterialTheme.colorScheme.error,
                                onClick = {
                                    showContextMenu = false
                                    onDeleteRequested(message)
                                }
                            )
                        }
                    }
                }
            }

            // 底部元数据状态条 (紧凑跟随于气泡左下方，零横向跨屏割裂)
            Row(
                modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // 1. 模型名称胶囊
                val displayModel = message.modelName?.ifBlank { "Gemini" } ?: "Gemini"
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                ) {
                    Text(
                        text = displayModel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                    )
                }

                // 2. 推理耗时
                message.durationMs?.let { ms ->
                    val timeStr = if (ms >= 1000L) {
                        "${ms / 1000}.${(ms % 1000) / 100}s"
                    } else {
                        "${ms}ms"
                    }
                    Text(
                        text = timeStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }

                // 3. Token 消耗情况
                val tokenCount = message.totalTokens ?: message.candidatesTokens
                if (tokenCount != null && tokenCount > 0) {
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    )
                    Text(
                        text = "$tokenCount tokens",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }

                // 4. 子对话版本翻页条 (< 1/3 >)
                if (hasVariants) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f),
                        modifier = Modifier.height(24.dp).padding(start = 2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    if (currentVariantIdx > 0) {
                                        onVariantIndexChanged?.invoke(currentVariantIdx - 1)
                                    }
                                },
                                enabled = currentVariantIdx > 0,
                                modifier = Modifier.size(18.dp).tip("查看上一个回答版本")
                            ) {
                                Icon(
                                    Icons.Default.ChevronLeft,
                                    contentDescription = "上一版",
                                    modifier = Modifier.size(14.dp)
                                )
                            }

                            Text(
                                text = "${currentVariantIdx + 1}/${variants.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            )

                            IconButton(
                                onClick = {
                                    if (currentVariantIdx < variants.size - 1) {
                                        onVariantIndexChanged?.invoke(currentVariantIdx + 1)
                                    }
                                },
                                enabled = currentVariantIdx < variants.size - 1,
                                modifier = Modifier.size(18.dp).tip("查看下一个回答版本")
                            ) {
                                Icon(
                                    Icons.Default.ChevronRight,
                                    contentDescription = "下一版",
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                messageActions(message)

                // 5. 一键复制所有文案图标 (紧贴在翻页与信息右侧)
                IconButton(
                    onClick = { copy(modelText, "已复制全部回复文案") },
                    modifier = Modifier.size(20.dp).tip("一键复制全部文案")
                ) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = "复制全部文案",
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}
