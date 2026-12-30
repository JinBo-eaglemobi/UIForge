package com.uiforge.service.ai

import com.uiforge.model.app.ApiFlavor
import com.uiforge.model.ai.AiModelRole
import com.uiforge.model.chat.ChatCompressionRecord
import com.uiforge.model.chat.ChatToolCallRecord
import com.uiforge.model.chat.VisualChatMessage
import com.uiforge.model.chat.VisualChatSession
import com.uiforge.utils.AppLogger
import com.uiforge.getCurrentTimeMillis

/**
 * 长对话上下文压缩指标快照
 */
data class CompressionStats(
    val totalCount: Int,
    val compressedCount: Int,
    val uncompressedCount: Int,
    val estimatedTokensSaved: Int,
    val hasMemoryContext: Boolean
)

/**
 * UI Studio 长对话智能体上下文压缩与修剪控制器
 *
 * 遵循《AI 智能体通信协议与多层载荷解耦架构规范 (Four-Tier AI Payload Decoupling Specification)》：
 * 1. 【系统人设纯净守恒】：提炼过程与后续生成中，systemInstruction 保持 100% 静态纯净，绝不将动态记忆注入人设；
 * 2. 【记忆数据属性隔离】：提炼产出的设计决策与拓扑结构作为结构化数据存入 [VisualChatSession.designMemoryContext]；
 * 3. 【双通信协议深度适配】：
 *    - [ApiFlavor.GENERATE_CONTENT]：标记旧消息 isCompressed=true，请求 history 仅下发未压缩消息，提问 payload 挂载结晶记忆；
 *    - [ApiFlavor.INTERACTIONS]：执行交互树换锚（Pivot），将 latestInteractionId 置空，在保留本地完整记录的前提下，云端以新根轻量展开。
 */
object ChatCompressionManager {
    private const val TAG = "ChatCompressionManager"

    /** 业界标准缓冲比例 (15%) */
    const val DEFAULT_BUFFER_RATIO = 0.15

    /** 业界标准最小缓冲 Token 门限 (16k) */
    const val MIN_BUFFER_TOKENS = 16_000L

    /** 压缩后保留的最新高保真消息 Token 预算 (15,000 Token) */
    const val DEFAULT_KEEP_TOKENS = 15_000L

    /**
     * 根据模型上下文窗口计算压缩触发阈值
     *
     * @param modelWindowTokens 模型总上下文窗口 Token 容量
     * @param bufferRatio 预留给输出与单轮 Prompt 的动态缓冲比例
     * @return 触发压缩的上下文 Token 阈值
     */
    fun resolveCompressThreshold(
        modelWindowTokens: Long,
        bufferRatio: Double = DEFAULT_BUFFER_RATIO
    ): Long {
        if (modelWindowTokens <= 0L) return Long.MAX_VALUE
        val bufferTokens = maxOf((modelWindowTokens * bufferRatio).toLong(), MIN_BUFFER_TOKENS)
        return (modelWindowTokens - bufferTokens).coerceAtLeast(1L)
    }

    /**
     * 判断当前已知上下文 Token 数是否已达压缩门限
     */
    fun shouldCompress(knownContextTokens: Long, modelWindowTokens: Long): Boolean {
        return knownContextTokens >= resolveCompressThreshold(modelWindowTokens)
    }

    /**
     * 判断当前会话是否满足手动触发压缩条件（存在未压缩消息且消息总数 >= 2）
     */
    fun canCompressManually(session: VisualChatSession): Boolean {
        return session.messages.any { !it.isCompressed } && session.messages.size >= 2
    }

    /**
     * 纯本地兜底摘要（绝不调用网络/LLM，保证永不失败）
     * 提取最近未压缩用户目标（最多 3 条）、既有设计背景记忆与关键工具轨迹
     */
    fun buildLocalFallbackMemory(
        session: VisualChatSession,
        toolRecords: List<ChatToolCallRecord> = emptyList()
    ): String {
        // 1. 既有设计背景记忆 (最多 1200 字)
        val existingMemory = session.designMemoryContext?.trim()?.takeIf { it.isNotEmpty() }?.take(1200)

        // 2. 最近未压缩用户目标 (最多 3 条, take(200))
        val recentGoals = session.messages
            .filter { !it.isCompressed && it.role.equals("user", ignoreCase = true) }
            .takeLast(3)
            .mapNotNull { msg ->
                val text = msg.effectiveText.trim().take(200)
                if (text.isNotBlank()) text else null
            }

        // 3. 最近关键工具轨迹 (优先 toolRecords.takeLast(10)，否则从 session.messages 收集最近 10 条 toolCalls)
        val targetToolCalls = if (toolRecords.isNotEmpty()) {
            toolRecords.takeLast(10)
        } else {
            session.messages.flatMap { it.toolCalls }.takeLast(10)
        }
        val toolSummaries = targetToolCalls.map { tc ->
            val status = if (tc.isSuccess) "success" else "failed"
            val summary = tc.resultSummary?.trim()?.take(120) ?: ""
            "- ${tc.toolName}($status): $summary"
        }

        return buildString {
            appendLine("<design_memory>")
            if (!existingMemory.isNullOrBlank()) {
                appendLine("### 既有设计背景")
                appendLine(existingMemory)
            }
            if (recentGoals.isNotEmpty()) {
                appendLine("### 近期用户目标")
                recentGoals.forEach { goal ->
                    appendLine("- $goal")
                }
            }
            if (toolSummaries.isNotEmpty()) {
                appendLine("### 关键工具轨迹")
                toolSummaries.forEach { item ->
                    appendLine(item)
                }
            }
            append("</design_memory>")
        }
    }

    /**
     * 估算单条消息的文本 Token 消耗（忽略图片二进制，只计 effectiveText + 精简 toolCalls 文本）
     */
    private fun estimateMessageTokens(msg: VisualChatMessage): Long {
        var charCount = msg.effectiveText.length.toLong()
        for (tc in msg.toolCalls) {
            charCount += tc.toolName.length
            val summary = tc.resultSummary
            if (summary != null) {
                charCount += summary.length.coerceAtMost(120)
            }
        }
        // 粗略估算：2 字符约折合 1 Token
        return (charCount / 2).coerceAtLeast(1L)
    }

    /**
     * 计算当前会话的上下文压缩健康度指标（跳过纯 UI 留痕的压缩标记消息）
     */
    fun calculateStats(session: VisualChatSession): CompressionStats {
        val contentMessages = session.messages.filter { it.compressionRecord == null }
        val total = contentMessages.size
        val compressed = contentMessages.count { it.isCompressed }
        val uncompressed = total - compressed
        val compressedChars = contentMessages.filter { it.isCompressed }.sumOf {
            it.prompt.length + it.textZh.length + it.textEn.length
        }
        val estimatedSaved = compressedChars / 2
        return CompressionStats(
            totalCount = total,
            compressedCount = compressed,
            uncompressedCount = uncompressed,
            estimatedTokensSaved = estimatedSaved,
            hasMemoryContext = !session.designMemoryContext.isNullOrBlank()
        )
    }

    /**
     * 在会话时间线末尾追加一条「压缩进行中」常驻标记消息，返回更新后的会话与标记消息 ID。
     */
    fun appendRunningMarker(
        session: VisualChatSession,
        triggerSource: String,
        tokensBefore: Long = 0L,
        windowLimit: Long = 0L,
        healAttempt: Int? = null,
        healMaxAttempts: Int? = null,
        triggerDetail: String = ""
    ): Pair<VisualChatSession, String> {
        val now = getCurrentTimeMillis()
        val markerId = "compression_${now}_${session.messages.size}"
        val markerMsg = VisualChatMessage(
            id = markerId,
            role = "system_compression",
            isCompressed = false,
            timestamp = now,
            compressionRecord = ChatCompressionRecord(
                triggerSource = triggerSource,
                mode = "llm_summary",
                isRunning = true,
                tokensBefore = tokensBefore,
                windowLimit = windowLimit,
                healAttempt = healAttempt,
                healMaxAttempts = healMaxAttempts,
                triggerDetail = triggerDetail
            )
        )
        return session.copy(
            messages = session.messages + markerMsg,
            updatedAt = now
        ) to markerId
    }

    /**
     * 原地更新指定 ID 的常驻压缩标记消息，写入最终统计指标、执行模式与摘要正文。
     */
    fun finalizeMarker(
        session: VisualChatSession,
        markerId: String,
        triggerSource: String,
        mode: String,
        tokensBefore: Long,
        windowLimit: Long,
        clearedInteractionAnchor: Boolean,
        healAttempt: Int? = null,
        healMaxAttempts: Int? = null,
        triggerDetail: String = "",
        summaryMarkdown: String? = null
    ): VisualChatSession {
        val contentMsgs = session.messages.filter { it.compressionRecord == null }
        val compressedCount = contentMsgs.count { it.isCompressed }
        val keptCount = contentMsgs.count { !it.isCompressed }
        val estimatedSaved = contentMsgs.filter { it.isCompressed }.sumOf { estimateMessageTokens(it) }
        val effectiveSummary = (summaryMarkdown ?: session.designMemoryContext.orEmpty()).trim()
        val finalRecord = ChatCompressionRecord(
            triggerSource = triggerSource,
            mode = mode,
            isRunning = false,
            compressedCount = compressedCount,
            keptCount = keptCount,
            estimatedTokensSaved = estimatedSaved,
            tokensBefore = tokensBefore,
            windowLimit = windowLimit,
            clearedInteractionAnchor = clearedInteractionAnchor,
            healAttempt = healAttempt,
            healMaxAttempts = healMaxAttempts,
            triggerDetail = triggerDetail,
            summaryMarkdown = effectiveSummary
        )
        val hasMarker = session.messages.any { it.id == markerId }
        val updatedMessages = if (hasMarker) {
            session.messages.map { msg ->
                if (msg.id == markerId) msg.copy(compressionRecord = finalRecord) else msg
            }
        } else {
            session.messages + VisualChatMessage(
                id = markerId,
                role = "system_compression",
                isCompressed = false,
                timestamp = getCurrentTimeMillis(),
                compressionRecord = finalRecord
            )
        }
        return session.copy(
            messages = updatedMessages,
            updatedAt = getCurrentTimeMillis()
        )
    }

    /**
     * 执行双通信协议适配的长对话上下文压缩与语义结晶
     *
     * @param session 当前会话实体
     * @param apiFlavor 当前生效的通信协议模式
     * @param chatEngine 推理引擎实例
     * @param apiKey 有效 API Key
     * @param customSystemPrompt 项目专属系统人设
     * @param keepTokens 压缩后保留的最新高保真消息 Token 预算
     * @param forcePivot 是否强制触发换锚
     * @param fallbackToolRecords 本地兜底工具调用记录
     * @return 压缩后更新的 [VisualChatSession]
     */
    suspend fun compressSession(
        session: VisualChatSession,
        apiFlavor: ApiFlavor,
        chatEngine: GeminiChatEngine,
        apiKey: String,
        customSystemPrompt: String? = null,
        keepTokens: Long = DEFAULT_KEEP_TOKENS,
        forcePivot: Boolean = false,
        fallbackToolRecords: List<ChatToolCallRecord> = emptyList()
    ): VisualChatSession {
        val rawMsgs = session.messages
        val totalMsgs = rawMsgs.filter { it.compressionRecord == null }
        if (totalMsgs.isEmpty()) {
            return session
        }

        // 倒序累加估算文本 Token，计算保留窗口与切分点
        var accumulatedTokens = 0L
        var splitIndex = totalMsgs.size

        for (i in totalMsgs.indices.reversed()) {
            val msgTokens = estimateMessageTokens(totalMsgs[i])
            if (splitIndex < totalMsgs.size && accumulatedTokens + msgTokens > keepTokens) {
                break
            }
            accumulatedTokens += msgTokens
            splitIndex = i
        }

        // 至少保留最新 1 条消息；若 messages.size == 1 且 forcePivot == true，允许 splitIndex = 1
        if (totalMsgs.size == 1 && forcePivot) {
            splitIndex = 1
        } else {
            splitIndex = splitIndex.coerceAtMost(totalMsgs.size - 1)
        }

        // 若 splitIndex <= 0 且未要求 forcePivot，说明全部消息在 keepTokens 预算内，直接返回原 session
        if (splitIndex <= 0 && !forcePivot) {
            AppLogger.d(TAG, "当前会话在保留预算内且未触发强制换锚，无需压缩 (tokens=$accumulatedTokens, keepTokens=$keepTokens)")
            return session
        }

        // 若 forcePivot 且没有消息落在切分前，则仅更新 designMemoryContext 并置 latestInteractionId = null
        if (splitIndex <= 0) {
            val fallbackMemory = session.designMemoryContext?.takeIf { it.isNotBlank() }
                ?: buildLocalFallbackMemory(session, fallbackToolRecords)
            val now = getCurrentTimeMillis()
            AppLogger.i(TAG, "forcePivot 触发换锚，历史未超预算，直接置空 interactionId 并更新记忆")
            return session.copy(
                designMemoryContext = fallbackMemory,
                latestInteractionId = if (apiFlavor == ApiFlavor.INTERACTIONS) null else session.latestInteractionId,
                updatedAt = now
            )
        }

        val messagesToCompress = totalMsgs.subList(0, splitIndex)
        val preservedMessages = totalMsgs.subList(splitIndex, totalMsgs.size)
        val compressedIds = messagesToCompress.mapTo(mutableSetOf()) { it.id }

        AppLogger.i(TAG, "正在提炼压缩前序 ${messagesToCompress.size} 条历史消息, 保留 ${preservedMessages.size} 条, 当前协议: $apiFlavor")

        // 构建紧凑对话历史流，除 msg.effectiveText.take(800) 外额外附带该消息最近 <=8 条 toolCalls 摘要
        val conversationText = messagesToCompress.joinToString("\n") { msg ->
            val role = if (msg.role.equals("user", ignoreCase = true)) "USER" else "AI"
            val text = msg.effectiveText.take(800).trim()
            val toolsSummary = if (msg.toolCalls.isNotEmpty()) {
                val recentTools = msg.toolCalls.takeLast(8).joinToString("; ") { tc ->
                    val status = if (tc.isSuccess) "success" else "failed"
                    val summary = tc.resultSummary?.take(120)?.trim() ?: ""
                    "${tc.toolName}($status): $summary"
                }
                " [Tools: $recentTools]"
            } else {
                ""
            }
            "[$role]: $text$toolsSummary"
        }

        val summarizePrompt = """
            你是一位资深的 UI/UX 架构与上下文提炼专家。请对以下前序多轮 UI 界面设计与交互讨论进行结构化权威提炼：
            ---
            $conversationText
            ---
            【提炼要求】：
            1. 核心设计风格与色彩体系：提炼整体视觉基调、主色调、强调色与圆角阴影要求；
            2. 关键图元拓扑与页面资产：提炼已创建或调整的核心组件名、图元 ID 结构、资产路径、Hash 及空间布局；
            3. 用户明确偏好与禁忌：提炼用户强调的规范约束（如特定分辨率、网格对齐、不可变动项）；
            4. 当前推进阶段：提炼下一阶段待完成的核心交互任务；
            5. 输出规范：严格使用清晰精炼的 Markdown 分级列表输出，去除冗余废话，字数控制在 400 字以内。
        """.trimIndent()

        val effectiveSystemPrompt = customSystemPrompt?.takeIf { it.isNotBlank() }
            ?: "你是一个高效的信息压缩与 UI 设计上下文提炼专家。输出内容务必严谨、结构清晰。"

        val summaryResult = try {
            chatEngine.executeChat(
                request = GeminiChatRequest(
                    apiKey = apiKey,
                    model = AiModelRegistry.getDefaultModel(AiModelRole.CHAT),
                    apiFlavor = ApiFlavor.GENERATE_CONTENT, // 摘要提炼统一使用高性价比 REST 模式
                    prompt = summarizePrompt,
                    systemInstruction = effectiveSystemPrompt
                )
            )
        } catch (e: Exception) {
            AppLogger.e(TAG, "调用 Gemini 提炼会话摘要失败", e)
            null
        }

        val summaryMarkdown = if (summaryResult != null && summaryResult.isSuccess && summaryResult.text.isNotBlank()) {
            summaryResult.text.trim()
        } else {
            // LLM 失败或返回为空时回退至本地兜底记忆提取，确保永不失败
            buildLocalFallbackMemory(session, fallbackToolRecords)
        }

        // 标记前序被压缩的历史消息（保留既有压缩标记节点原位置不变）
        val updatedMessages = rawMsgs.map { msg ->
            if (msg.compressionRecord == null && msg.id in compressedIds) {
                msg.copy(isCompressed = true)
            } else {
                msg
            }
        }
        val now = getCurrentTimeMillis()

        val newLatestInteractionId = if (apiFlavor == ApiFlavor.INTERACTIONS) {
            null
        } else {
            session.latestInteractionId
        }

        return session.copy(
            messages = updatedMessages,
            designMemoryContext = summaryMarkdown,
            latestInteractionId = newLatestInteractionId,
            updatedAt = now
        )
    }
}
