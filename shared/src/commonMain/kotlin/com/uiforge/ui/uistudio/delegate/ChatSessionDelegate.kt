package com.uiforge.ui.uistudio.delegate

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.uiforge.getCurrentTimeMillis
import com.uiforge.data.TemplateFile
import com.uiforge.manager.ConfigManager
import com.uiforge.manager.SessionTrafficStore
import com.uiforge.model.ai.AiModelRole
import com.uiforge.model.app.ApiFlavor
import com.uiforge.model.chat.TrafficDirection
import com.uiforge.model.chat.VisualChatSession
import com.uiforge.service.ai.AiModelRegistry
import com.uiforge.service.ai.ChatCompressionManager
import com.uiforge.service.ai.GeminiChatEngine
import com.uiforge.service.ai.InteractionsInputSanitizer
import com.uiforge.service.chat.ChatErrorClassifier
import com.uiforge.service.chat.ChatErrorType
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.uistudio.UIStudioState
import com.uiforge.utils.AppLogger
import com.uiforge.utils.Toast
import com.uiforge.utils.listFilesInLocalDirectory

/**
 * UI Studio 会话域委托：专职承载项目级 AI Chat 会话的完整生命周期管理。
 *
 * 职责范围：
 * 1. 会话 CRUD 与持久化（templates/{proj}/sessions/{sessionId}.json）；
 * 2. 会话加载自愈（历史遗留清洗、错误报文回填修复、全局外溢档案迁移）；
 * 3. 会话删除确认弹窗的状态编排；
 * 4. 聊天附件增删与当前会话消息清空确认链；
 * 5. 长对话上下文压缩与设计记忆结晶。
 *
 * 与宿主及其它领域委托解耦：通过构造注入状态读写桥、协程作用域、
 * 序列化器、通信报文存储、配置中心与 AI 引擎，实现零业务耦合平移。
 */
class ChatSessionDelegate(
    private val getState: () -> UIStudioState,
    private val setState: (UIStudioState) -> Unit,
    private val scope: CoroutineScope,
    private val jsonHelper: Json,
    private val trafficStore: SessionTrafficStore,
    private val trafficScopeIdProvider: () -> String,
    private val configManager: ConfigManager,
    private val chatEngine: GeminiChatEngine,
    private val onSessionsLoaded: (() -> Unit)? = null,
) {
    private val saveSessionMutex = Mutex()
    /** 已执行过打开时自动修复的 Token 超限消息 ID（内存防重入） */
    private val autoRepairedOverflowMessageIds = mutableSetOf<String>()
    /** 当前正在执行压缩/修复的会话 ID（防止并发重复写入标记） */
    private val activeCompressionSessionIds = mutableSetOf<String>()

    /** 状态桥接属性：使方法体内 state 读写与原宿主实现零改动平移 */
    private var state: UIStudioState
        get() = getState()
        set(value) = setState(value)

    /** 通信归档作用域标识：动态求值（依赖当前已加载工程），杜绝构造期快照错位 */
    private val trafficScopeId: String
        get() = trafficScopeIdProvider()

    // ====== 会话删除与消息清空确认弹窗 ======

    fun requestDeleteChatSession(session: VisualChatSession) {
        state = state.copy(deletingSession = session)
    }

    fun cancelDeleteChatSession() {
        state = state.copy(deletingSession = null)
    }

    fun confirmDeleteChatSession() {
        val target = state.deletingSession ?: return
        state = state.copy(deletingSession = null)
        deleteChatSession(target.id)
    }

    fun requestClearChatMessages() {
        state = state.copy(isClearingCurrentSession = true)
    }

    fun cancelClearChatMessages() {
        state = state.copy(isClearingCurrentSession = false)
    }

    fun confirmClearChatMessages() {
        state = state.copy(isClearingCurrentSession = false)
        clearCurrentChatSessionMessages()
    }

    // ====== 聊天附件管理 ======

    fun addChatAttachment(path: String) {
        if (path.isNotBlank() && !state.aiChatAttachments.contains(path)) {
            state = state.copy(aiChatAttachments = state.aiChatAttachments + path)
        }
    }

    fun removeChatAttachment(path: String) {
        state = state.copy(aiChatAttachments = state.aiChatAttachments - path)
    }

    fun clearChatHistory() {
        requestClearChatMessages()
    }

    // ====== 项目专属会话存储与持久化 (templates/{proj}/sessions/{sessionId}.json) ======

    fun loadChatSessions() {
        AppLogger.d("ChatSession", "[加载会话] 加载项目会话列表: projectId=${state.project?.projectId}")
        if (state.isAiChatSending && state.chatSessions.isNotEmpty()) return
        val proj = state.project ?: return
        val sanitized = proj.projectId.trim().replace(" ", "_")
        val sessionsDirRel = "templates/$sanitized/sessions"
        scope.launch(Dispatchers.Default) {
            try {
                // 1. 自动自愈迁移历史遗留在全局根目录 sessions/uistudio_xxx 的外溢通信档案至项目私有目录
                migrateLegacyGlobalTraffic(sanitized)

                val files = listFilesInLocalDirectory(sessionsDirRel)
                val loadedSessions = files.filter { it.endsWith(".json", ignoreCase = true) }.mapNotNull { absPath ->
                    try {
                        val fileName = absPath.substringAfterLast("/").substringAfterLast("\\")
                        val sessionId = fileName.removeSuffix(".json")
                        val sessionFile = TemplateFile("$sessionsDirRel/$sessionId.json")
                        val text = sessionFile.readBytes()?.decodeToString()
                        if (!text.isNullOrBlank()) {
                            jsonHelper.decodeFromString(VisualChatSession.serializer(), text)
                        } else null
                    } catch (e: Exception) {
                        AppLogger.w("UIStudioViewModel", "加载单个会话文件失败: $absPath", e)
                        null
                    }
                }.sortedByDescending { it.updatedAt }

                if (loadedSessions.isNotEmpty()) {
                    val healedSessions = healSessionErrors(loadedSessions)
                    val activeId = state.currentChatSessionId ?: healedSessions.first().id
                    state = state.copy(
                        chatSessions = healedSessions,
                        currentChatSessionId = activeId
                    )
                    onSessionsLoaded?.invoke()
                    checkAndAutoRepairOverflowSession(activeId)
                    return@launch
                }

                // 首次进入无会话，生成默认初始会话并持久化
                val now = getCurrentTimeMillis()
                val initialSession = VisualChatSession(
                    id = "session_${now}",
                    scopeId = sanitized,
                    title = "主界面架构与排版规划",
                    messages = emptyList(),
                    createdAt = now,
                    updatedAt = now
                )
                val newSessions = listOf(initialSession)
                state = state.copy(
                    chatSessions = newSessions,
                    currentChatSessionId = initialSession.id
                )
                saveSession(initialSession)
            } catch (e: Exception) {
                AppLogger.e("UIStudioViewModel", "加载项目 Chat 会话失败", e)
            }
        }
    }

    fun saveSession(session: VisualChatSession) {
        AppLogger.d("ChatSession", "[保存会话] 保存会话数据: sessionId=${session.id}, messageCount=${session.messages.size}")
        val proj = state.project ?: return
        val sanitized = proj.projectId.trim().replace(" ", "_")
        val path = "templates/$sanitized/sessions/${session.id}.json"
        scope.launch(Dispatchers.Default) {
            saveSessionMutex.withLock {
                try {
                    val text = jsonHelper.encodeToString(VisualChatSession.serializer(), session)
                    TemplateFile(path).writeBytes(text.encodeToByteArray())
                } catch (e: Exception) {
                    AppLogger.e("UIStudioViewModel", "保存会话文件失败: ${session.id}", e)
                }
            }
        }
    }

    private suspend fun healSessionErrors(sessions: List<VisualChatSession>): List<VisualChatSession> {
        return sessions.map { session ->
            // 若该会话仅有 1 条消息且为历史生成的欢迎消息，将其过滤清洗为纯净空会话
            val isSingleLegacyWelcome = session.messages.size == 1 &&
                    session.messages.first().let { it.id.contains("welcome") || it.prompt.contains("已开启新的排版讨论会话") || it.prompt.contains("UI Studio 智能设计助理") || it.prompt.contains("UI Studio 智能排版设计助理") }
            if (isSingleLegacyWelcome) {
                val cleaned = session.copy(messages = emptyList())
                saveSession(cleaned)
                return@map cleaned
            }

            val hasUnresolvedError = session.messages.any { msg ->
                msg.role == "model" && (msg.effectiveText.isBlank() || msg.isError) && msg.errorMessage.isNullOrBlank()
            }
            if (!hasUnresolvedError) return@map session

            val records = trafficStore.listRecords(trafficScopeId, session.id)
            val respErrors = records.filter { it.direction == TrafficDirection.RESP }.mapNotNull { r ->
                try {
                    val root = jsonHelper.parseToJsonElement(r.body).jsonObject
                    val errObj = root["error"]?.jsonObject
                    if (errObj != null) {
                        val msg = errObj["message"]?.jsonPrimitive?.contentOrNull ?: "未知服务端错误"
                        val code = errObj["code"]?.jsonPrimitive?.contentOrNull ?: errObj["status"]?.jsonPrimitive?.contentOrNull
                        val formatted = if (!code.isNullOrBlank()) "[$code] $msg" else msg
                        r.timestamp to formatted
                    } else null
                } catch (_: Exception) {
                    null
                }
            }

            if (respErrors.isEmpty()) return@map session

            var sessionHealed = false
            val updatedMessages = session.messages.map { msg ->
                if (msg.role == "model" && (msg.effectiveText.isBlank() || msg.isError) && msg.errorMessage.isNullOrBlank()) {
                    val matchedErr = respErrors.minByOrNull { kotlin.math.abs(it.first - msg.timestamp) }?.second
                    if (matchedErr != null) {
                        sessionHealed = true
                        msg.copy(isError = true, errorMessage = matchedErr)
                    } else msg
                } else msg
            }

            val healedSession = if (sessionHealed) session.copy(messages = updatedMessages) else session
            if (sessionHealed) {
                saveSession(healedSession)
            }
            healedSession
        }
    }

    /**
     * 自愈迁移历史遗留在全局根目录 sessions/uistudio_{projectId} 下的外溢通信档案至项目私有目录。
     */
    private suspend fun migrateLegacyGlobalTraffic(sanitizedProjId: String) {
        val legacyScopeId = "uistudio_$sanitizedProjId"
        val targetRootDir = "templates/$sanitizedProjId/sessions"
        try {
            trafficStore.migrateLegacyTraffic(legacyScopeId, targetRootDir)
        } catch (e: Exception) {
            AppLogger.w("UIStudioViewModel", "自愈迁移全局遗留通信报文失败: ${e.message}")
        }
    }

    // ====== 会话切换、新建与删除 ======

    fun createNewChatSession(title: String = "新布局讨论") {
        AppLogger.d("ChatSession", "[创建会话] 创建新对话会话: title=$title, projectId=${state.project?.projectId}")
        val proj = state.project ?: return
        val sanitized = proj.projectId.trim().replace(" ", "_")
        val now = getCurrentTimeMillis()
        val newSession = VisualChatSession(
            id = "session_${now}",
            scopeId = sanitized,
            title = title,
            messages = emptyList(),
            createdAt = now,
            updatedAt = now
        )
        val updatedSessions = listOf(newSession) + state.chatSessions
        state = state.copy(
            chatSessions = updatedSessions,
            currentChatSessionId = newSession.id
        )
        saveSession(newSession)
        Toast.show("已创建新会话: $title", ToastType.SUCCESS)
    }

    fun selectChatSession(sessionId: String) {
        AppLogger.d("ChatSession", "[切换会话] 选中对话会话: sessionId=$sessionId")
        state = state.copy(currentChatSessionId = sessionId)
        checkAndAutoRepairOverflowSession(sessionId)
    }

    fun deleteChatSession(sessionId: String) {
        AppLogger.d("ChatSession", "[删除会话] 删除对话会话: sessionId=$sessionId, projectId=${state.project?.projectId}")
        val proj = state.project ?: return
        val sanitized = proj.projectId.trim().replace(" ", "_")
        val path = "templates/$sanitized/sessions/$sessionId.json"
        val targetSession = state.chatSessions.firstOrNull { it.id == sessionId }
        val interactionIds = (targetSession?.messages?.mapNotNull { it.interactionId } ?: emptyList())
            .plus(listOfNotNull(targetSession?.latestInteractionId))
            .filter { it.isNotBlank() }
            .distinct()

        scope.launch(Dispatchers.Default) {
            try {
                TemplateFile(path).delete()
                // 同步彻底清理该会话在项目目录内的通信报文归档 (traffic/)
                trafficStore.deleteAll(trafficScopeId, sessionId)
            } catch (e: Exception) {
                AppLogger.w("UIStudioViewModel", "删除会话文件失败: $sessionId", e)
            }
            // 同步异步注销 Google 云端 Interactions 实体
            interactionIds.forEach { id ->
                try {
                    chatEngine.deleteInteraction(id)
                } catch (e: Exception) {
                    AppLogger.w("UIStudioViewModel", "注销云端交互失败: $id", e)
                }
            }
        }

        val remaining = state.chatSessions.filter { it.id != sessionId }
        val newSessions = if (remaining.isEmpty()) {
            val now = getCurrentTimeMillis()
            val initial = VisualChatSession(
                id = "session_${now}",
                scopeId = sanitized,
                title = "主界面排版讨论",
                messages = emptyList(),
                createdAt = now,
                updatedAt = now
            )
            saveSession(initial)
            listOf(initial)
        } else remaining
        val nextActiveId = if (state.currentChatSessionId == sessionId) newSessions.first().id else state.currentChatSessionId
        state = state.copy(
            chatSessions = newSessions,
            currentChatSessionId = nextActiveId
        )
        Toast.show("会话已删除", ToastType.INFO)
    }

    fun clearCurrentChatSessionMessages() {
        val activeSession = state.currentChatSession ?: return
        val interactionIds = activeSession.messages.mapNotNull { it.interactionId }
            .plus(listOfNotNull(activeSession.latestInteractionId))
            .filter { it.isNotBlank() }
            .distinct()

        scope.launch(Dispatchers.Default) {
            interactionIds.forEach { id ->
                try {
                    chatEngine.deleteInteraction(id)
                } catch (e: Exception) {
                    AppLogger.w("UIStudioViewModel", "注销云端交互失败: $id", e)
                }
            }
        }

        val updated = activeSession.copy(
            messages = emptyList(),
            latestInteractionId = null,
            updatedAt = getCurrentTimeMillis()
        )
        val updatedSessions = state.chatSessions.map { if (it.id == updated.id) updated else it }
        state = state.copy(chatSessions = updatedSessions)
        saveSession(updated)
        Toast.show("当前会话消息已清空", ToastType.INFO)
    }

    fun updateChatSearchQuery(query: String) {
        state = state.copy(chatSearchQuery = query)
    }

    // ====== 长对话上下文压缩 ======

    /**
     * 打开 AI 界面或切换会话时，自动检测目标会话最新一轮是否因 INPUT_TOKEN_EXCEEDED 中止。
     * 若命中且尚未修复过，自动执行「压缩 + 清空 latestInteractionId 换锚」并写入常驻修复卡片（不自动重发用户提问）。
     */
    fun checkAndAutoRepairOverflowSession(sessionId: String) {
        if (state.isAiChatSending) return
        if (sessionId in activeCompressionSessionIds) return
        val session = state.chatSessions.find { it.id == sessionId } ?: return
        val lastContentIndex = session.messages.indexOfLast { it.compressionRecord == null }
        if (lastContentIndex < 0) return
        val lastContentMsg = session.messages[lastContentIndex]
        if (lastContentMsg.role != "model" || !lastContentMsg.isError) return
        if (ChatErrorClassifier.classify(lastContentMsg.errorMessage).type != ChatErrorType.INPUT_TOKEN_EXCEEDED) return

        // 持久化守卫：若该报错消息之后已存在压缩修复卡片，不再重复修复
        val alreadyRepairedAfterError = session.messages.drop(lastContentIndex + 1).any { it.compressionRecord != null }
        if (alreadyRepairedAfterError) return

        // 内存守卫：同一次运行周期内对同一条报错消息仅自动修复一次
        if (!autoRepairedOverflowMessageIds.add(lastContentMsg.id)) return

        val detail = lastContentMsg.errorMessage?.take(140)?.trim().orEmpty()
            .ifBlank { "检测到上次会话因 INPUT_TOKEN_EXCEEDED 中止，打开时自动压缩换锚修复" }
        AppLogger.i("ChatSession", "[打开自动修复] 命中 Token 超限会话: sessionId=$sessionId, msgId=${lastContentMsg.id}")
        runCompressionWithMarker(
            targetSession = session,
            triggerSource = "open_auto_repair",
            triggerDetail = detail,
            requireApiKey = false,
            startToast = "检测到上次会话因 Token 超限中止，正在自动压缩换锚修复...",
            successToast = "已自动修复 Token 超限会话，可直接点击继续或发送新消息"
        )
    }

    /**
     * 手动触发长对话上下文压缩与设计记忆结晶
     */
    fun compressCurrentSession() {
        AppLogger.d("ChatSession", "[压缩会话] 压缩当前对话上下文: sessionId=${state.currentChatSession?.id}, messageCount=${state.currentChatSession?.messages?.size}")
        val currentSession = state.currentChatSession ?: return
        if (!ChatCompressionManager.canCompressManually(currentSession)) {
            Toast.show("当前会话消息较少，无需压缩", ToastType.INFO)
            return
        }
        runCompressionWithMarker(
            targetSession = currentSession,
            triggerSource = "manual",
            triggerDetail = "用户手动触发上下文压缩",
            requireApiKey = true,
            startToast = "正在提炼设计记忆并压缩上下文...",
            successToast = null
        )
    }

    /**
     * 统一执行带常驻时间线卡片的上下文压缩与换锚（供手动压缩与打开时自动修复复用）。
     */
    private fun runCompressionWithMarker(
        targetSession: VisualChatSession,
        triggerSource: String,
        triggerDetail: String,
        requireApiKey: Boolean,
        startToast: String,
        successToast: String?
    ) {
        if (!activeCompressionSessionIds.add(targetSession.id)) return

        scope.launch(Dispatchers.Default) {
            try {
                val effectiveApiKey = configManager.loadKey("GEMINI_API_KEY") ?: configManager.loadGlobalGeminiKey() ?: ""
                if (requireApiKey && effectiveApiKey.isBlank()) {
                    Toast.show("请先在设置中配置有效 API Key", ToastType.ERROR)
                    return@launch
                }

                val selectedModelId = state.projectAgentConfig.modelName.ifBlank {
                    AiModelRegistry.getDefaultModelId(AiModelRole.CHAT)
                }
                val currentModel = AiModelRegistry.resolveOrFallback(
                    selectedModelId,
                    fallbackRole = AiModelRole.CHAT
                )
                val windowLimit = InteractionsInputSanitizer.resolveModelWindowTokens(currentModel)
                val lastModelForTokens = targetSession.messages.lastOrNull {
                    it.role == "model" && !it.isCompressed && it.compressionRecord == null
                }
                val tokensBefore = (lastModelForTokens?.totalTokens ?: lastModelForTokens?.promptTokens)?.toLong() ?: 0L
                val apiFlavor = state.projectAgentConfig.apiFlavor

                // 立即在消息时间线写入「压缩中」常驻标记卡片
                val (sessionWithMarker, markerId) = ChatCompressionManager.appendRunningMarker(
                    session = targetSession,
                    triggerSource = triggerSource,
                    tokensBefore = tokensBefore,
                    windowLimit = windowLimit,
                    triggerDetail = triggerDetail
                )
                state = state.copy(
                    chatSessions = state.chatSessions.map {
                        if (it.id == sessionWithMarker.id) sessionWithMarker else it
                    }
                )
                saveSession(sessionWithMarker)
                Toast.show(startToast, ToastType.INFO)

                val updatedSession = if (effectiveApiKey.isBlank()) {
                    // 无 API Key 时（如打开时自动修复）：直接执行零网络纯本地兜底记忆换锚
                    val fallbackMemory = ChatCompressionManager.buildLocalFallbackMemory(sessionWithMarker)
                    val fallbackSession = sessionWithMarker.copy(
                        designMemoryContext = fallbackMemory,
                        latestInteractionId = null
                    )
                    ChatCompressionManager.finalizeMarker(
                        session = fallbackSession,
                        markerId = markerId,
                        triggerSource = triggerSource,
                        mode = "local_fallback",
                        tokensBefore = tokensBefore,
                        windowLimit = windowLimit,
                        clearedInteractionAnchor = true,
                        triggerDetail = "$triggerDetail（未配置 API Key，已执行本地兜底换锚）",
                        summaryMarkdown = fallbackMemory
                    )
                } else {
                    try {
                        val compressedSession = ChatCompressionManager.compressSession(
                            session = sessionWithMarker,
                            apiFlavor = apiFlavor,
                            chatEngine = chatEngine,
                            apiKey = effectiveApiKey,
                            customSystemPrompt = state.projectAgentConfig.systemPrompt,
                            forcePivot = true
                        )
                        ChatCompressionManager.finalizeMarker(
                            session = compressedSession,
                            markerId = markerId,
                            triggerSource = triggerSource,
                            mode = "llm_summary",
                            tokensBefore = tokensBefore,
                            windowLimit = windowLimit,
                            clearedInteractionAnchor = apiFlavor == ApiFlavor.INTERACTIONS,
                            triggerDetail = triggerDetail
                        )
                    } catch (e: Exception) {
                        AppLogger.e("UIStudioViewModel", "长对话远程摘要失败，自动降级为纯本地换锚", e)
                        val fallbackMemory = ChatCompressionManager.buildLocalFallbackMemory(sessionWithMarker)
                        val fallbackSession = sessionWithMarker.copy(
                            designMemoryContext = fallbackMemory,
                            latestInteractionId = null
                        )
                        ChatCompressionManager.finalizeMarker(
                            session = fallbackSession,
                            markerId = markerId,
                            triggerSource = triggerSource,
                            mode = "local_fallback",
                            tokensBefore = tokensBefore,
                            windowLimit = windowLimit,
                            clearedInteractionAnchor = true,
                            triggerDetail = "远程摘要失败，降级为本地换锚：${e.message?.take(120) ?: "未知异常"}",
                            summaryMarkdown = fallbackMemory
                        )
                    }
                }

                state = state.copy(
                    chatSessions = state.chatSessions.map {
                        if (it.id == updatedSession.id) updatedSession else it
                    }
                )
                saveSession(updatedSession)

                val finalMode = updatedSession.messages.lastOrNull { it.id == markerId }?.compressionRecord?.mode
                if (finalMode == "local_fallback") {
                    Toast.show(
                        successToast ?: "远程摘要失败，已自动执行本地换锚压缩，可直接继续对话",
                        if (successToast != null) ToastType.SUCCESS else ToastType.WARNING
                    )
                } else {
                    val stats = ChatCompressionManager.calculateStats(updatedSession)
                    Toast.show(
                        successToast ?: "长对话压缩成功！已提炼设计记忆，预估节省约 ${stats.estimatedTokensSaved} Tokens",
                        ToastType.SUCCESS
                    )
                }
            } finally {
                activeCompressionSessionIds.remove(targetSession.id)
            }
        }
    }

    // ====== 当前会话清理（清空会话消息） ======

    fun requestClearCurrentSession() {
        state = state.copy(isClearingCurrentSession = true)
    }

    fun cancelClearCurrentSession() {
        state = state.copy(isClearingCurrentSession = false)
    }

    fun confirmClearCurrentSession() {
        val current = state.currentChatSession ?: return
        val updated = current.copy(messages = emptyList(), updatedAt = getCurrentTimeMillis())
        state = state.copy(
            isClearingCurrentSession = false,
            chatSessions = state.chatSessions.map { if (it.id == updated.id) updated else it }
        )
        saveSession(updated)
        scope.launch(Dispatchers.Default) {
            trafficStore.deleteAll(trafficScopeId, current.id)
        }
        Toast.show("当前会话消息已清空", ToastType.INFO)
    }

    // ====== AI 生图资产管理弹窗与对话定位跳转 ======

    fun openAiAssetGallery() {
        state = state.copy(isAiAssetGalleryVisible = true)
    }

    fun closeAiAssetGallery() {
        state = state.copy(isAiAssetGalleryVisible = false)
    }

    /**
     * 聚合收集 AI 对话回合中返回的生成图片条目，保留其所在会话与消息位置索引。
     */
    fun collectAiGeneratedAssets(scopeToCurrentSession: Boolean): List<com.uiforge.ui.uistudio.model.AiGeneratedAssetEntry> {
        val targetSessions = if (scopeToCurrentSession) {
            listOfNotNull(state.currentChatSession)
        } else {
            state.chatSessions
        }
        val entries = mutableListOf<com.uiforge.ui.uistudio.model.AiGeneratedAssetEntry>()
        targetSessions.forEach { session ->
            val msgs = session.messages
            msgs.forEachIndexed { idx, msg ->
                val imgUri = msg.generatedImageUri?.takeIf { it.isNotBlank() }
                if (msg.role == "model" && imgUri != null) {
                    val userPrompt = msgs.take(idx).lastOrNull { it.role == "user" }?.effectiveText
                        ?: msg.effectiveText
                    entries.add(
                        com.uiforge.ui.uistudio.model.AiGeneratedAssetEntry(
                            imageUri = imgUri,
                            messageId = msg.id,
                            sessionId = session.id,
                            sessionTitle = session.title,
                            promptSummary = userPrompt.replace("\n", " ").take(60),
                            modelName = msg.modelName,
                            timestamp = msg.timestamp,
                            isMessageStillExists = true
                        )
                    )
                }
            }
        }
        return entries.sortedByDescending { it.timestamp }
    }

    /**
     * 跳转到指定生成图片所在的对话消息位置（若消息仍在当前或目标会话中）。
     */
    fun jumpToChatMessage(sessionId: String, messageId: String) {
        val targetSession = state.chatSessions.find { it.id == sessionId }
        val exists = targetSession?.messages?.any { it.id == messageId } == true
        if (!exists) {
            Toast.show("该生图记录对应的对话消息已不存在或已被清理", ToastType.INFO)
            return
        }
        state = state.copy(
            currentChatSessionId = sessionId,
            targetScrollChatMessageId = messageId,
            isAiAssetGalleryVisible = false
        )
    }

    fun consumeTargetScrollMessage() {
        if (state.targetScrollChatMessageId != null) {
            state = state.copy(targetScrollChatMessageId = null)
        }
    }

    /**
     * 从会话消息中移除已删除的生成图片引用（并同步落盘会话）。
     */
    fun clearGeneratedImageReference(imageUri: String) {
        val updatedSessions = state.chatSessions.map { session ->
            val hasHit = session.messages.any { it.generatedImageUri == imageUri }
            if (!hasHit) session
            else {
                val updatedMsgs = session.messages.map { m ->
                    if (m.generatedImageUri == imageUri) m.copy(generatedImageUri = null) else m
                }
                val updated = session.copy(messages = updatedMsgs, updatedAt = getCurrentTimeMillis())
                saveSession(updated)
                updated
            }
        }
        state = state.copy(chatSessions = updatedSessions)
    }
}
