package com.uiforge.ui.uistudio.delegate

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import com.uiforge.data.TemplateFile
import com.uiforge.data.isFileExistsInternal
import com.uiforge.getCurrentTimeMillis
import com.uiforge.manager.AppConfigStore
import com.uiforge.manager.ConfigManager
import com.uiforge.manager.PromptManager
import com.uiforge.manager.SessionTrafficStore
import com.uiforge.manager.UiStudioSkillManager
import com.uiforge.model.ai.AiModelInfo
import com.uiforge.model.ai.AiModelRole
import com.uiforge.model.app.ApiFlavor
import com.uiforge.model.chat.ChatMentionTag
import com.uiforge.model.chat.ChatTimelineStep
import com.uiforge.model.chat.ChatTimelineStepType
import com.uiforge.model.chat.ChatToolCallRecord
import com.uiforge.model.chat.MentionPayload
import com.uiforge.model.chat.TrafficDirection
import com.uiforge.model.chat.TrafficRecord
import com.uiforge.model.chat.VisualChatMessage
import com.uiforge.model.chat.VisualChatSession
import com.uiforge.service.tool.ai.AiToolExecutionDispatcher
import com.uiforge.service.ai.AiModelRegistry
import com.uiforge.service.ai.ChatCompressionManager
import com.uiforge.service.ai.ChatPayloadAssembler
import com.uiforge.service.ai.InteractionsInputSanitizer
import com.uiforge.service.chat.ChatErrorClassifier
import com.uiforge.service.chat.ChatErrorType
import com.uiforge.service.ai.GeminiChatAttachment
import com.uiforge.service.ai.GeminiChatEngine
import com.uiforge.service.ai.GeminiChatHistoryItem
import com.uiforge.service.ai.GeminiChatRequest
import com.uiforge.service.ai.GeminiChatResult
import com.uiforge.service.ai.GeminiFunctionCallRecord
import com.uiforge.service.ai.GeminiGenerationConfig
import com.uiforge.service.ai.ImageGenIntentDetector
import com.uiforge.service.canvas.CanvasScreenshotService
import com.uiforge.service.canvas.CanvasSnapshotMode
import com.uiforge.service.mcp.McpInteractionBridge
import com.uiforge.service.tool.ToolResult
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.chat.CommonChatAttachment
import com.uiforge.ui.uistudio.UIStudioState
import com.uiforge.ui.uistudio.model.PendingAiTurnSnapshot
import com.uiforge.ui.uistudio.model.PendingAiTurnSnapshot.PendingFunctionCallItem
import com.uiforge.utils.AppLogger
import com.uiforge.utils.SecretRedactor
import com.uiforge.utils.Toast
import com.uiforge.utils.TrafficSummaryExtractor
import com.uiforge.utils.asset.AssetManifestHelper
import com.uiforge.utils.readLocalFileBytes

/**
 * AI 智能体领域委托：承载 AI 对话消息发送、流式思考生成、多轮工具调用循环、
 * 用户续轮确认通道、画布多模态快照挂载、生成中止、消息版本切换/删除/重新生成
 * 等 UI Studio 核心 AI 交互能力。
 *
 * 构造注入各兄弟域委托引用以完成跨域协同（素材库刷新、会话持久化、
 * Mention 上下文、布局工具装配），方法体自宿主零改动平移。
 */
class AiAgentDelegate(
    private val getState: () -> UIStudioState,
    private val setState: (UIStudioState) -> Unit,
    private val scope: CoroutineScope,
    private val jsonHelper: Json,
    private val configManager: ConfigManager,
    private val chatEngine: GeminiChatEngine,
    private val toolDispatcher: AiToolExecutionDispatcher,
    private val trafficStore: SessionTrafficStore,
    private val trafficScopeIdProvider: () -> String,
    private val canvasScreenshotService: CanvasScreenshotService,
    private val assetLibrary: AssetLibraryDelegate,
    private val chatSession: ChatSessionDelegate,
    private val aiConfig: AiConfigDelegate,
    private val aiLayout: AiLayoutDelegate,
) {

    /** 状态桥接属性：使方法体内 state 读写与原宿主实现零改动平移 */
    private var state: UIStudioState
        get() = getState()
        set(value) = setState(value)

    /** 当前对话轮次是否已获准调用 generate_image（显式生图意图 / 生图专属模型 / 用户弹窗确认） */
    private var currentTurnImageGenAuthorized: Boolean = false

    /** 通信归档作用域标识：动态求值（依赖当前已加载工程），杜绝构造期快照错位 */
    private val trafficScopeId: String
        get() = trafficScopeIdProvider()

    /** 当前是否正在捕获画布快照 */
    var isCapturingCanvasSnapshot by mutableStateOf(false)
        private set

    /** 达到最大轮询次数时的用户确认续轮通道 */
    private var toolLoopContinueDeferred: CompletableDeferred<Boolean>? = null

    /** 当前活跃的 AI 流式生成后台作业，用于支持实时中止 */
    private var activeChatJob: Job? = null

    /** 防重入标志：避免并发触发 Pending AI Turn 断点续跑 */
    private var isResumingPendingTurn: Boolean = false

    /** 显式恢复指定断点消息的 ID（用于手动触发继续执行时的目标消息对齐） */
    private var pendingExplicitResumeMessageId: String? = null

    /** 标记是否为用户主动点击停止按钮触发的协程取消（区分于返回大厅等作用域销毁） */
    private var isUserExplicitStop: Boolean = false

    private fun pendingTurnFileRelPath(projectId: String): String =
        "templates/${projectId.trim().replace(" ", "_")}/pending_ai_turn.json"

    private suspend fun savePendingTurnSnapshot(snapshot: PendingAiTurnSnapshot) {
        if (snapshot.projectId.isBlank() || snapshot.interactionId.isBlank()) return
        try {
            val file = TemplateFile(pendingTurnFileRelPath(snapshot.projectId))
            file.createParentDirs()
            val encoded = jsonHelper.encodeToString(snapshot)
            file.writeBytes(encoded.encodeToByteArray())
        } catch (e: Exception) {
            AppLogger.w("AiAgentDelegate", "保存 pending_ai_turn 快照失败: ${e.message}")
        }
    }

    private suspend fun clearPendingTurnSnapshot(projectId: String?) {
        if (projectId.isNullOrBlank()) return
        try {
            TemplateFile(pendingTurnFileRelPath(projectId)).delete()
        } catch (e: Exception) {
            AppLogger.w("AiAgentDelegate", "清理 pending_ai_turn 快照失败: ${e.message}")
        }
    }

    private suspend fun loadPendingTurnSnapshot(projectId: String): PendingAiTurnSnapshot? {
        if (projectId.isBlank()) return null
        return try {
            val file = TemplateFile(pendingTurnFileRelPath(projectId))
            if (!file.exists()) return null
            val bytes = file.readBytes() ?: return null
            val raw = bytes.decodeToString()
            if (raw.isBlank()) return null
            jsonHelper.decodeFromString<PendingAiTurnSnapshot>(raw)
        } catch (e: Exception) {
            AppLogger.w("AiAgentDelegate", "读取 pending_ai_turn 快照失败: ${e.message}")
            null
        }
    }

    /** 用户授权继续添加轮询 */
    fun continueToolLoop() {
        toolLoopContinueDeferred?.complete(true)
    }

    /** 用户选择结束或取消轮询 */
    fun cancelToolLoop() {
        toolLoopContinueDeferred?.complete(false)
    }

    /**
     * 捕获画布快照并挂载到聊天附件
     */
    fun captureAndAttachCanvas(
        mode: CanvasSnapshotMode = CanvasSnapshotMode.OFFSCREEN_COMPOSITE,
        onSuccess: (CommonChatAttachment) -> Unit
    ) {
        val project = state.project ?: return
        val currentView = state.currentView ?: return

        scope.launch(Dispatchers.Default) {
            isCapturingCanvasSnapshot = true
            try {
                val attachment = canvasScreenshotService.captureSnapshot(
                    projectName = project.projectId,
                    currentPage = currentView,
                    windowBounds = state.canvasWindowBounds,
                    mode = mode,
                    assetPathResolver = { hash -> assetLibrary.findAssetByHash(hash)?.relativePath }
                )
                if (attachment != null) {
                    onSuccess(attachment)
                    Toast.show("📸 画布快照已挂载", ToastType.SUCCESS)
                } else {
                    Toast.show("❌ 快照生成失败", ToastType.ERROR)
                }
            } catch (e: Exception) {
                AppLogger.e("AiAgentDelegate", "捕获画布快照失败", e)
                Toast.show("快照失败: ${e.message}", ToastType.ERROR)
            } finally {
                isCapturingCanvasSnapshot = false
            }
        }
    }

    /**
     * 主动中止当前正在进行的 AI 流式生成或网络长请求
     */
    fun cancelCurrentChatGeneration() {
        AppLogger.d("AiAgent", "[中止生成] 取消当前对话生成: hasActiveJob=${activeChatJob?.isActive == true}")
        isUserExplicitStop = true
        val job = activeChatJob
        if (job != null && job.isActive) {
            job.cancel()
            activeChatJob = null
        }
        val activeSession = state.currentChatSession
        if (activeSession != null) {
            val lastMsg = activeSession.messages.lastOrNull()
            if (lastMsg != null && lastMsg.role == "model") {
                val updatedLastMsg = lastMsg.copy(
                    isCancelled = true,
                    isError = false,
                    errorMessage = null
                )
                val updatedSession = activeSession.copy(
                    messages = activeSession.messages.dropLast(1) + updatedLastMsg,
                    updatedAt = getCurrentTimeMillis()
                )
                val updatedSessions = state.chatSessions.map { if (it.id == updatedSession.id) updatedSession else it }
                state = state.copy(
                    chatSessions = updatedSessions,
                    isAiChatSending = false,
                    pendingAiResumeStatus = null,
                    streamingAiText = "",
                    streamingAiThought = ""
                )
                chatSession.saveSession(updatedSession)
            } else {
                state = state.copy(
                    isAiChatSending = false,
                    pendingAiResumeStatus = null,
                    streamingAiText = "",
                    streamingAiThought = ""
                )
            }
        } else {
            state = state.copy(
                isAiChatSending = false,
                pendingAiResumeStatus = null,
                streamingAiText = "",
                streamingAiThought = ""
            )
        }
        val projectId = state.project?.projectId
        if (!projectId.isNullOrBlank()) {
            scope.launch(Dispatchers.Default) {
                clearPendingTurnSnapshot(projectId)
            }
        }
        Toast.show("已停止 AI 生成", ToastType.INFO)
    }

    /**
     * 自动检测并执行大模型调用的全量系统工具（MCP + 内置通用标配工具）
     */
    private suspend fun executeDetectedAiTools(
        rawResponseJson: String,
        responseText: String,
        detectedFunctionCalls: List<GeminiFunctionCallRecord> = emptyList(),
        onBeforeToolExecute: (suspend (remainingCalls: List<GeminiFunctionCallRecord>, executedSoFar: List<ChatToolCallRecord>) -> Unit)? = null
    ): List<ChatToolCallRecord> {
        val records = mutableListOf<ChatToolCallRecord>()
        val detected = if (detectedFunctionCalls.isNotEmpty()) {
            detectedFunctionCalls
        } else {
            toolDispatcher.extractFunctionCallRecords(rawResponseJson, responseText)
        }
        for ((idx, fc) in detected.withIndex()) {
            onBeforeToolExecute?.invoke(detected.drop(idx), records.toList())
            val name = fc.name
            val args = runCatching { jsonHelper.parseToJsonElement(fc.argsJson).jsonObject }.getOrElse { buildJsonObject {} }
            // 自动注入当前 UI Studio 工作区的工程与视图上下文（兜底纠偏模型可能缺省或虚构的工程名）
            val enrichedArgs = buildJsonObject {
                args.forEach { (k, v) -> put(k, v) }
                val currentProj = state.project?.projectId
                if (!currentProj.isNullOrBlank()) {
                    put("projectName", currentProj)
                }
                if (!args.containsKey("viewName") && AiAgentToolFeedback.acceptsViewNameInjection(name)) {
                    state.currentView?.id?.let { put("viewName", it) }
                }
            }

            if (name == "edit_view_layout") {
                val t0 = getCurrentTimeMillis()
                val editResult = aiLayout.executeEditViewLayout(enrichedArgs)
                val dur = getCurrentTimeMillis() - t0
                val record = toolDispatcher.buildToolCallRecord(
                    id = "tool_${getCurrentTimeMillis()}_$name",
                    toolName = name,
                    arguments = enrichedArgs,
                    result = if (editResult.isSuccess) {
                        ToolResult.success(editResult.summary)
                    } else {
                        ToolResult.error(editResult.errorMessage ?: "排版执行失败")
                    },
                    durationMs = dur,
                    callId = fc.callId
                )
                records.add(record)
                continue
            }
            if (name == "generate_image" && !currentTurnImageGenAuthorized) {
                val confirmResult = McpInteractionBridge.requestConfirmation(
                    title = "AI 请求调用生图模型",
                    message = "当前对话未检测到明确的生图指令，但 AI 准备调用 generate_image 生成新图片。\n\n是否允许执行本次生图？（若仅需对附带图片进行切片或优化，请点击拒绝）\n\n> 可在 **设置 → AI → 工具门禁** 中开启「允许 AI 免确认调用生图」",
                    confirmText = "允许生图",
                    dismissText = "拒绝",
                    isDestructive = false,
                    rememberOptionLabel = "以后允许 AI 免确认调用生图（可在 设置 → AI → 工具门禁 中关闭）"
                )
                if (!confirmResult.approved) {
                    val deniedRecord = toolDispatcher.buildToolCallRecord(
                        id = "tool_${getCurrentTimeMillis()}_$name",
                        toolName = name,
                        arguments = enrichedArgs,
                        result = ToolResult.error("User denied image generation permission. Do NOT call generate_image again in this turn. Instead, use 'import_asset_sheet_pipeline' or 'process_image_skia' on the attached image or existing project assets."),
                        durationMs = 0L,
                        callId = fc.callId
                    )
                    records.add(deniedRecord)
                    continue
                }
                if (confirmResult.rememberSelected) {
                    runCatching {
                        AppConfigStore.saveEffectiveKey(
                            "ALLOW_AI_IMAGE_GEN_AUTO_EXECUTION",
                            "true",
                            state.project?.projectId,
                            configManager
                        )
                    }
                }
                currentTurnImageGenAuthorized = true
            }
            state = state.copy(streamingAiText = "🛠️ 正在执行系统工具 [$name] 并保存到素材库...")
            val t0 = getCurrentTimeMillis()
            val toolResult = toolDispatcher.dispatchToolCall(name, enrichedArgs)
            val dur = getCurrentTimeMillis() - t0
            val record = toolDispatcher.buildToolCallRecord(
                id = "tool_${getCurrentTimeMillis()}_$name",
                toolName = name,
                arguments = enrichedArgs,
                result = AiAgentToolFeedback.withScriptIntegrityCheck(name, toolResult, assetLibrary),
                durationMs = dur,
                callId = fc.callId
            )
            records.add(record)
        }
        if (records.isNotEmpty()) {
            state = state.copy(streamingAiText = "")
        }
        return records
    }

    /**
     * 针对当前用户发送的文本意图与配置，自适应解析本次请求实际应调度的 Gemini 模型
     * 若检测到纯生图意图且 baseModel 非生图模型，静默分流至 Imagen 或指定生图模型
     */
    private suspend fun resolveChatRequestModel(baseModel: AiModelInfo, userText: String): AiModelInfo {
        val autoSwitch = AppConfigStore.loadEffectiveKey("AUTO_SWITCH_IMAGE_GEN_MODEL", state.project?.projectId, configManager)?.toBooleanStrictOrNull() ?: true
        if (!autoSwitch) return baseModel
        if (ImageGenIntentDetector.isImageSpecialized(baseModel)) return baseModel
        if (!ImageGenIntentDetector.isImageGenIntent(userText)) return baseModel

        val preset = AppConfigStore.loadEffectiveKey("DEFAULT_IMAGE_GEN_MODEL", state.project?.projectId, configManager)?.ifBlank { null }
        return ImageGenIntentDetector.resolveTargetModel(preset)
    }

    /**
     * 将 AI 生成的内联 Base64 图像持久化落盘至当前项目的 chat_attachments 目录
     */
    @OptIn(ExperimentalEncodingApi::class)
    private suspend fun persistGeneratedChatImage(base64Data: String): String? {
        return try {
            val proj = state.project
            val sanitized = proj?.projectId?.trim()?.replace(" ", "_") ?: "default"
            val tempDir = "templates/$sanitized/chat_attachments"
            val pureB64 = if (base64Data.contains(",")) base64Data.substringAfter(",") else base64Data
            val bytes = Base64.decode(pureB64)
            if (bytes.isEmpty()) return null
            val fileName = "gen_${getCurrentTimeMillis()}.png"
            val fileRelPath = "$tempDir/$fileName"
            val file = TemplateFile(fileRelPath)
            file.writeBytes(bytes)
            file.getAbsolutePath()
        } catch (e: Exception) {
            AppLogger.e("AiAgentDelegate", "持久化 AI 生成图像失败", e)
            null
        }
    }

    /**
     * 【生图执行引擎合一】生图专属模型轮次的统一执行入口。
     *
     * 生图轮不再经 GeminiChatEngine chat 直连出图，而是构造合成 generate_image 工具调用，
     * 复用 ToolHub → GenerateImageTool → ImageJobManager 统一生图管道，
     * 完整获得批次重试、本地透明抠图与素材库归档能力；
     * 界面交互（模型菜单自由选择、消息卡片呈现）保持现状不变。
     *
     * @param requestModel 用户当前选择的生图专属模型（作为执行引擎透传）
     * @param userText 用户本轮生图描述文本
     * @return 三元组：合成结果 / 落盘图像路径 / 工具调用记录
     */
    private suspend fun executeImageGenTurnViaUnifiedTool(
        requestModel: AiModelInfo,
        userText: String
    ): Triple<GeminiChatResult, String?, List<ChatToolCallRecord>> {
        return try {
            state = state.copy(streamingAiThought = "🎨 正在通过统一生图引擎渲染图像...")
            // 构造合成 generate_image 调用：执行引擎仍为用户所选生图专属模型，仅编排管道统一
            val syntheticCall = GeminiFunctionCallRecord(
                name = "generate_image",
                argsJson = buildJsonObject {
                    put("prompt", userText)
                    put("modelName", requestModel.modelName)
                    put("isPng", true)
                    put("waitSeconds", 120)
                }.toString(),
                callId = "agent_img_${getCurrentTimeMillis()}"
            )
            val records = executeDetectedAiTools("", userText, listOf(syntheticCall))
            val record = records.firstOrNull { it.toolName == "generate_image" }
            if (record == null || !record.isSuccess) {
                val error = record?.resultSummary?.ifBlank { null } ?: "生图工具执行失败"
                Triple(
                    GeminiChatResult(
                        text = "",
                        rawResponseJson = "",
                        isSuccess = false,
                        errorMessage = error,
                        modelName = requestModel.modelName
                    ),
                    null,
                    records
                )
            } else {
                // 从工具返回 JSON 中提取 Base64 图像并落盘至会话附件目录（保证会话持久化轻量）
                val diskPath = runCatching {
                    val raw = record.rawOutput ?: ""
                    val base64 = if (raw.startsWith("{")) {
                        jsonHelper.parseToJsonElement(raw).jsonObject["base64Data"]?.jsonPrimitive?.contentOrNull
                    } else {
                        null
                    }
                    base64?.let { persistGeneratedChatImage(it) }
                }.getOrNull()
                if (diskPath.isNullOrBlank()) {
                    Triple(
                        GeminiChatResult(
                            text = "",
                            rawResponseJson = "",
                            isSuccess = false,
                            errorMessage = "生图工具未返回有效图像数据",
                            modelName = requestModel.modelName
                        ),
                        null,
                        records
                    )
                } else {
                    Triple(
                        GeminiChatResult(
                            text = "",
                            rawResponseJson = "",
                            isSuccess = true,
                            modelName = requestModel.modelName
                        ),
                        diskPath,
                        records
                    )
                }
            }
        } catch (e: Exception) {
            AppLogger.e("AiAgentDelegate", "统一生图引擎执行异常", e)
            Triple(
                GeminiChatResult(
                    text = "",
                    rawResponseJson = "",
                    isSuccess = false,
                    errorMessage = e.message ?: "生图执行异常",
                    modelName = requestModel.modelName
                ),
                null,
                emptyList()
            )
        } finally {
            state = state.copy(streamingAiThought = "")
        }
    }

    /**
     * 从执行完毕的系统工具记录中提取最新生成的图像物理落盘路径
     */
    private fun extractGeneratedImageUri(toolRecords: List<ChatToolCallRecord>): String? {
        for (record in toolRecords) {
            if (record.isSuccess && (record.toolName == "generate_image" || record.toolName == "query_image_job" || record.toolName == "chat_refine_image" || record.toolName == "generate_block_asset")) {
                // 1. 优先直接使用工具返回的高清多模态 imageUri (Data URI)
                if (!record.imageUri.isNullOrBlank()) {
                    return record.imageUri
                }
                // 2. 兼容落盘路径解析
                val summary = record.resultSummary
                if (!summary.isNullOrBlank()) {
                    val diskMarker = when {
                        summary.contains("📁 物理落盘: ") -> "📁 物理落盘: "
                        summary.contains("📁 素材库归档: ") -> "📁 素材库归档: "
                        summary.contains("📁 本地落盘: ") -> "📁 本地落盘: "
                        else -> null
                    }
                    if (diskMarker != null) {
                        val rawPath = summary.substringAfter(diskMarker).trim().lines().firstOrNull()?.trim()?.removeSurrounding("`")?.trim()
                        if (!rawPath.isNullOrBlank()) {
                            return rawPath
                        }
                    }
                }
            }
        }
        return null
    }

    /**
     * 切换某条消息的版本展示（例如用户针对单条提问重新生成多次后，在 < 1/2 > 之间翻页切换）。
     */
    fun switchChatMessageVariant(messageId: String, variantIndex: Int) {
        val activeSession = state.currentChatSession ?: return
        val updatedMessages = activeSession.messages.map { msg ->
            if (msg.id == messageId) {
                val clamped = variantIndex.coerceIn(0, (msg.variants.size - 1).coerceAtLeast(0))
                val targetVariantText = msg.variants.getOrNull(clamped) ?: ""
                val isTargetFailed = targetVariantText.isBlank() || targetVariantText.startsWith("⚠️")
                msg.copy(
                    activeVariantIndex = clamped,
                    isError = isTargetFailed
                )
            } else msg
        }
        val updatedSession = activeSession.copy(messages = updatedMessages, updatedAt = getCurrentTimeMillis())
        val updatedSessions = state.chatSessions.map { if (it.id == updatedSession.id) updatedSession else it }
        state = state.copy(chatSessions = updatedSessions)
        chatSession.saveSession(updatedSession)
    }

    /**
     * 将工程全部视图页面、磁盘 template.json 与 pages/{id}.json、素材库账本与物理图片增删改
     * 在 10ms 内极速原子还原至指定轮次检查点状态（即使中途已执行过 save_project 亦 100% 还原）。
     */
    suspend fun restoreTurnCheckpoint(
        checkpoint: com.uiforge.ui.uistudio.model.TurnCheckpoint,
        showToast: Boolean = false
    ) {
        AppLogger.d("AiAgent", "[还原检查点] 还原轮次检查点: userMessageId=${checkpoint.userMessageId}, projectId=${checkpoint.projectId}")
        try {
            // 1. 极速还原素材库物理图片（增/删/改/重命名/移动）与文件夹及 asset_library.json
            com.uiforge.service.studio.StudioAssetManagerService.restoreAssetLibrarySnapshot(
                projectName = checkpoint.projectId,
                snapshotLib = checkpoint.assetLibrarySnapshot,
                syncActiveWorkspace = true
            )

            // 2. 原子重写 template.json 与 pages/{id}.json（跳过未加载卸载页面，防止空图元覆写磁盘）
            val repo = com.uiforge.data.repository.TemplateRepository()
            repo.saveTemplate(checkpoint.projectId, checkpoint.projectSnapshot, unloadedPageIds = checkpoint.unloadedPageIds)

            // 3. 恢复工作区内存状态
            val restoredPage = checkpoint.projectSnapshot.studioPages.find { it.id == checkpoint.currentViewId }
                ?: checkpoint.projectSnapshot.studioPages.firstOrNull()
            withContext(Dispatchers.Main) {
                state = state.copy(
                    project = checkpoint.projectSnapshot,
                    assetLibrary = checkpoint.assetLibrarySnapshot,
                    unloadedPageIds = checkpoint.unloadedPageIds,
                    dirtyPageIds = emptySet(),
                    currentViewId = restoredPage?.id,
                    openViewIds = checkpoint.openViewIds.filter { openId ->
                        checkpoint.projectSnapshot.studioPages.any { it.id == openId }
                    },
                    canvasWidth = restoredPage?.width ?: state.canvasWidth,
                    canvasHeight = restoredPage?.height ?: state.canvasHeight,
                    lastLayoutUndoSnapshot = null,
                    isDirty = false
                )
                if (showToast) {
                    Toast.show("↩️ 已将工程页面与素材资源完整还原至本轮对话前状态", ToastType.SUCCESS)
                }
            }
        } catch (e: Exception) {
            AppLogger.e("AiAgentDelegate", "还原轮次检查点异常", e)
        }
    }

    /**
     * 删除单条对话记录或一整轮对话。
     * 若删除的是用户提问，连带其后直接紧随的 AI 回答一并移除。
     * 同步在后台异步注销云端对应 Interactions 实体，并回退会话的 latestInteractionId。
     */
    fun deleteChatMessage(messageId: String) {
        val activeSession = state.currentChatSession ?: return
        val targetIndex = activeSession.messages.indexOfFirst { it.id == messageId }
        if (targetIndex < 0) return
        val targetMsg = activeSession.messages[targetIndex]

        val deletedMessages = if (targetMsg.role == "user") {
            val nextMsg = activeSession.messages.getOrNull(targetIndex + 1)
            if (nextMsg?.role == "model") listOf(targetMsg, nextMsg) else listOf(targetMsg)
        } else {
            listOf(targetMsg)
        }

        val updatedMessages = if (targetMsg.role == "user") {
            activeSession.messages.filterIndexed { index, _ ->
                index != targetIndex && !(index == targetIndex + 1 && activeSession.messages.getOrNull(index)?.role == "model")
            }
        } else {
            activeSession.messages.filterIndexed { index, _ -> index != targetIndex }
        }

        // 提取被移除消息的 interactionId 并异步注销云端节点
        val removedInteractionIds = deletedMessages.mapNotNull { it.interactionId }.filter { it.isNotBlank() }
        if (removedInteractionIds.isNotEmpty()) {
            scope.launch(Dispatchers.Default) {
                removedInteractionIds.forEach { id ->
                    try {
                        chatEngine.deleteInteraction(id)
                    } catch (e: Exception) {
                        AppLogger.w("AiAgentDelegate", "撤销对话时注销云端交互失败: $id", e)
                    }
                }
            }
        }

        // 重新对齐最新生效的 interactionId（取剩余消息中最后一条有效的 interactionId）
        val recalculatedLatestInteractionId = updatedMessages
            .lastOrNull { !it.interactionId.isNullOrBlank() }
            ?.interactionId

        val updatedSession = activeSession.copy(
            messages = updatedMessages,
            latestInteractionId = recalculatedLatestInteractionId,
            updatedAt = getCurrentTimeMillis()
        )
        val updatedSessions = state.chatSessions.map { if (it.id == updatedSession.id) updatedSession else it }
        state = state.copy(chatSessions = updatedSessions)
        chatSession.saveSession(updatedSession)
        Toast.show("已删除该条对话记录", ToastType.INFO)
    }

    fun sendChatMessage(
        userText: String,
        attachmentsList: List<CommonChatAttachment> = emptyList(),
        apiKey: String = ""
    ) {
        AppLogger.d("AiAgent", "[发送消息] 发送对话消息: textLength=${userText.length}, attachmentsCount=${attachmentsList.size}")
        if (userText.isBlank() && attachmentsList.isEmpty()) return
        val activeSession = state.currentChatSession ?: run {
            chatSession.createNewChatSession()
            state.currentChatSession!!
        }

        val rawAttachments = if (attachmentsList.isNotEmpty()) {
            attachmentsList.mapNotNull { it.localUri }
        } else {
            state.aiChatAttachments
        }
        val now = getCurrentTimeMillis()
        val modelDisplayName = AiModelRegistry.findByName(state.projectAgentConfig.modelName)?.displayName
            ?: state.projectAgentConfig.modelName.ifBlank {
                AiModelRegistry.getDefaultModel(AiModelRole.CHAT).displayName
            }

        val attachedMentionsList = aiConfig.mentionState.attachedMentions.toList()

        val mentionTags = attachedMentionsList.map {
            val resolvedPath = when (val p = it.payload) {
                is MentionPayload.DocPayload -> p.absolutePath
                is MentionPayload.AssetPayload -> if (it.id == "all_assets_manifest") "all_assets_manifest" else p.filePath
                is MentionPayload.ViewPayload -> p.viewId
                is MentionPayload.BlockPayload -> p.blockId
                is MentionPayload.AssetFolderPayload -> "asset_folder:${p.folderId}"
            }
            ChatMentionTag(
                title = it.title,
                categoryName = it.category.name,
                path = resolvedPath
            )
        }

        val userMsg = VisualChatMessage(
            id = "msg_${now}_user",
            role = "user",
            prompt = userText,
            attachedMentions = mentionTags,
            inputImageUris = rawAttachments,
            timestamp = now,
            modelName = modelDisplayName
        )

        val updatedMessages = activeSession.messages + userMsg
        val updatedSession = activeSession.copy(
            messages = updatedMessages,
            title = if (activeSession.messages.isEmpty() || activeSession.title == "新布局讨论") userText.take(16) else activeSession.title,
            updatedAt = now
        )
        val updatedSessions = state.chatSessions.map { if (it.id == updatedSession.id) updatedSession else it }

        // 零开销拍下本轮对话开始前的工程与素材库不可变引用检查点（< 0.01ms，零磁盘拷贝）
        val currentProj = state.project
        val turnCheckpoint = if (currentProj != null) {
            com.uiforge.ui.uistudio.model.TurnCheckpoint(
                userMessageId = userMsg.id,
                projectId = currentProj.projectId,
                projectSnapshot = currentProj,
                assetLibrarySnapshot = state.assetLibrary,
                currentViewId = state.currentViewId,
                openViewIds = state.openViewIds,
                unloadedPageIds = state.unloadedPageIds
            )
        } else null

        state = state.copy(
            chatSessions = updatedSessions,
            aiChatAttachments = emptyList(),
            isAiChatSending = true,
            lastTurnCheckpoint = turnCheckpoint ?: state.lastTurnCheckpoint,
            turnCheckpoints = if (turnCheckpoint != null) state.turnCheckpoints + (userMsg.id to turnCheckpoint) else state.turnCheckpoints
        )
        chatSession.saveSession(updatedSession)

        isUserExplicitStop = false
        activeChatJob = scope.launch(Dispatchers.Default) {
            try {
                // 新一轮正常提问启动时，清理上一轮残留的 .turn_trash 临时备份目录
                currentProj?.projectId?.let {
                    com.uiforge.service.studio.StudioAssetManagerService.clearTurnTrash(it)
                }
                // 若存在无 localUri 仅有 bytes 的内存附件，协程内异步落盘并补齐持久化 URI
                val persistedLocalImagePaths = mutableListOf<String>()
                attachmentsList.mapNotNull { it.localUri?.takeIf { u -> u.isNotBlank() } }.forEach { persistedLocalImagePaths.add(it) }
                if (attachmentsList.any { it.localUri.isNullOrBlank() && it.bytes != null && it.bytes.isNotEmpty() }) {
                    val proj = state.project
                    val sanitized = proj?.projectId?.trim()?.replace(" ", "_") ?: "default"
                    val tempDir = "templates/$sanitized/chat_attachments"
                    val persistedUris = attachmentsList.mapNotNull { attach ->
                        if (!attach.localUri.isNullOrBlank()) {
                            attach.localUri
                        } else if (attach.bytes != null && attach.bytes.isNotEmpty()) {
                            try {
                                val fileName = attach.name.ifBlank { "paste_${getCurrentTimeMillis()}.png" }
                                val fileRelPath = "$tempDir/$fileName"
                                val file = TemplateFile(fileRelPath)
                                file.writeBytes(attach.bytes)
                                file.getAbsolutePath()
                            } catch (_: Exception) {
                                null
                            }
                        } else null
                    }
                    if (persistedUris.isNotEmpty()) {
                        persistedUris.forEach { if (it !in persistedLocalImagePaths) persistedLocalImagePaths.add(it) }
                        val correctedUserMsg = userMsg.copy(inputImageUris = persistedUris)
                        val correctedMessages = updatedSession.messages.map { if (it.id == userMsg.id) correctedUserMsg else it }
                        val correctedSession = updatedSession.copy(messages = correctedMessages)
                        state = state.copy(chatSessions = state.chatSessions.map { if (it.id == correctedSession.id) correctedSession else it })
                        chatSession.saveSession(correctedSession)
                    }
                }
                val effectiveApiKey = apiKey.ifBlank {
                    configManager.loadKey("GEMINI_API_KEY") ?: configManager.loadGlobalGeminiKey() ?: ""
                }

                if (effectiveApiKey.isBlank()) {
                    val errorMsg = "⚠️ 尚未检测到有效 Gemini API Key。\n请点击主界面右上角「设置」并在「AI 模型与网络」中配置您的 Gemini API Key，或在系统环境变量中设置 GEMINI_API_KEY。"
                    Toast.show("未配置 Gemini API Key，无法发起真实网络请求", ToastType.ERROR)
                    val assistantMsg = VisualChatMessage(
                        id = "msg_${getCurrentTimeMillis()}_assistant",
                        role = "model",
                        prompt = errorMsg,
                        timestamp = getCurrentTimeMillis()
                    )
                    val sessionAfterReply = (state.chatSessions.find { it.id == updatedSession.id } ?: updatedSession).let { cur ->
                        cur.copy(
                            messages = cur.messages + assistantMsg,
                            updatedAt = getCurrentTimeMillis()
                        )
                    }
                    val finalSessions = state.chatSessions.map { if (it.id == sessionAfterReply.id) sessionAfterReply else it }
                    state = state.copy(chatSessions = finalSessions, isAiChatSending = false)
                    chatSession.saveSession(sessionAfterReply)
                    return@launch
                }

                val apiFlavor = state.projectAgentConfig.apiFlavor
                val systemPrompt = state.projectAgentConfig.systemPrompt.ifBlank {
                    PromptManager.getUiStudioAgentPrompt()
                }
                val selectedModel = state.projectAgentConfig.modelName.ifBlank { AiModelRegistry.getDefaultModelId(AiModelRole.CHAT) }

                val preferCloud = attachmentsList.any { it.preferCloudUpload }
                val chatAttachments = attachmentsList.map { attach ->
                    GeminiChatAttachment(
                        name = attach.name,
                        localUri = attach.localUri,
                        bytes = attach.bytes,
                        mimeType = attach.mimeType
                    )
                }.toMutableList()

                // 若用户引用了切片素材，提取其本地文件以附件发送；若引用了文档且尚未填充内容，则预读文档
                val processedMentions = attachedMentionsList.map { mention ->
                    when (val p = mention.payload) {
                        is MentionPayload.DocPayload -> {
                            if (p.content.isNullOrBlank() && isFileExistsInternal(p.absolutePath)) {
                                val content = try {
                                    readLocalFileBytes(p.absolutePath)?.decodeToString() ?: ""
                                } catch (_: Exception) { "" }
                                mention.copy(payload = p.copy(content = content))
                            } else {
                                mention
                            }
                        }
                        else -> mention
                    }
                }

                if (attachedMentionsList.isNotEmpty()) {
                    for (mention in attachedMentionsList) {
                        when (val p = mention.payload) {
                            is MentionPayload.AssetPayload -> {
                                if (p.fileName != "ALL_ASSETS_MANIFEST") {
                                    try {
                                        val assetBytes = readLocalFileBytes(p.filePath)
                                        if (assetBytes != null && assetBytes.isNotEmpty()) {
                                            val mime = when {
                                                p.filePath.endsWith(".png", true) -> "image/png"
                                                p.filePath.endsWith(".jpg", true) || p.filePath.endsWith(".jpeg", true) -> "image/jpeg"
                                                p.filePath.endsWith(".webp", true) -> "image/webp"
                                                else -> "image/png"
                                            }
                                            chatAttachments.add(
                                                GeminiChatAttachment(
                                                    name = p.fileName,
                                                    localUri = p.filePath,
                                                    bytes = assetBytes,
                                                    mimeType = mime
                                                )
                                            )
                                        }
                                    } catch (e: Exception) {
                                        AppLogger.w("AiAgentDelegate", "读取引用素材文件失败: ${p.filePath}, ${e.message}")
                                    }
                                }
                            }
                            is MentionPayload.DocPayload -> {
                                if (isFileExistsInternal(p.absolutePath)) {
                                    aiConfig.commitDocReference(fileName = p.fileName, absolutePath = p.absolutePath)
                                }
                            }
                            else -> {}
                        }
                    }
                    // 发送完毕后清空已挂载实体药丸
                    aiConfig.mentionState.clearMentions()
                }

                // 智能判定激活的技能并注入工具与系统指令补丁（同时感知当前会话历史上下文，防止多轮短指令丢失已激活规范）
                val sessionContextText = buildString {
                    updatedSession.messages.forEach { appendLine(it.prompt) }
                    appendLine(userText)
                }
                val triggeredSkills = UiStudioSkillManager.resolveActiveSkills(
                    prompt = sessionContextText,
                    attachedMentions = attachedMentionsList,
                    mode = aiConfig.skillMode,
                    enabledSkillIds = aiConfig.enabledSkillIds
                )

                // 严格遵循不自动注入铁律：彻底删除基于关键词或意图的私自注入；仅当用户显式附带全部素材药丸或指定素材文件夹药丸时才装配清单
                var autoAssetManifestXml: String? = null
                val manifestSb = StringBuilder()
                val hasAllAssetsMention = attachedMentionsList.any {
                    val p = it.payload
                    p is MentionPayload.AssetPayload && p.fileName == "ALL_ASSETS_MANIFEST"
                }
                if (hasAllAssetsMention) {
                    val manifest = AssetManifestHelper.buildCompactManifest(state.assetLibrary.items)
                    manifestSb.appendLine("  <asset_library_manifest total=\"${state.assetLibrary.items.size}\">")
                    manifestSb.appendLine(manifest)
                    manifestSb.appendLine("  </asset_library_manifest>")
                }

                val folderMentions = attachedMentionsList.mapNotNull { it.payload as? MentionPayload.AssetFolderPayload }
                for (folderMention in folderMentions) {
                    val folderItems = state.assetLibrary.getItemsInFolderRecursive(folderMention.folderId)
                    val manifest = AssetManifestHelper.buildCompactManifest(folderItems)
                    manifestSb.appendLine("  <asset_folder_manifest folder=\"${folderMention.folderName}\" total=\"${folderItems.size}\">")
                    manifestSb.appendLine(manifest)
                    manifestSb.appendLine("  </asset_folder_manifest>")
                }

                if (manifestSb.isNotBlank()) {
                    autoAssetManifestXml = manifestSb.toString().trimEnd()
                }

                val skillPromptAddition = triggeredSkills.joinToString("\n\n") { it.effectiveInstructions }
                val effectiveSystemPrompt = if (skillPromptAddition.isNotBlank()) {
                    "$systemPrompt\n\n$skillPromptAddition".trim()
                } else {
                    systemPrompt
                }
                val toolConfigs = UiStudioSkillManager.buildToolConfigs(triggeredSkills)

                // 构建四层解耦的多层载荷：系统指令保持纯净静态，环境与参考数据注入当前轮次用户提问载荷中
                val currentView = state.currentView
                val workspaceContextXml = if (currentView != null) {
                    "  <current_view name=\"${currentView.id}\" resolution=\"${currentView.width}x${currentView.height}\" block_count=\"${currentView.blocks.size}\" total_assets=\"${state.assetLibrary.items.size}\"/>"
                } else ""

                // 长对话智能上下文自愈与自动压缩：基于服务端真实 Token 水位（85% / buffer 15% min 16k）或上次 INPUT_TOKEN_EXCEEDED 报错自动换锚修复
                var sessionToUse = (state.chatSessions.find { it.id == updatedSession.id } ?: updatedSession)
                val preflightModel = AiModelRegistry.resolveOrFallback(selectedModel, fallbackRole = AiModelRole.CHAT)
                val preflightWindowTokens = InteractionsInputSanitizer.resolveModelWindowTokens(preflightModel)
                val lastModelForTokens = sessionToUse.messages.lastOrNull { it.role == "model" && !it.isCompressed }
                val lastUsageTokens = (lastModelForTokens?.totalTokens ?: lastModelForTokens?.promptTokens)?.toLong() ?: 0L
                val isLastTurnTokenExceeded = lastModelForTokens?.isError == true &&
                    ChatErrorClassifier.classify(lastModelForTokens.errorMessage).type == ChatErrorType.INPUT_TOKEN_EXCEEDED
                if (isLastTurnTokenExceeded || ChatCompressionManager.shouldCompress(lastUsageTokens, preflightWindowTokens)) {
                    val triggerSource = if (isLastTurnTokenExceeded) "preflight_repair" else "preflight_auto"
                    val triggerReason = if (isLastTurnTokenExceeded) "存量INPUT_TOKEN_EXCEEDED报错修复" else "真实Token水位达到阈值($lastUsageTokens/$preflightWindowTokens)"
                    AppLogger.i("AiAgentDelegate", "触发自动上下文压缩换锚 [$triggerReason]...")
                    val (sessionWithMarker, markerId) = ChatCompressionManager.appendRunningMarker(
                        session = sessionToUse,
                        triggerSource = triggerSource,
                        tokensBefore = lastUsageTokens,
                        windowLimit = preflightWindowTokens,
                        triggerDetail = triggerReason
                    )
                    sessionToUse = sessionWithMarker
                    state = state.copy(
                        chatSessions = state.chatSessions.map { if (it.id == sessionToUse.id) sessionToUse else it }
                    )
                    chatSession.saveSession(sessionToUse)
                    try {
                        val compressed = ChatCompressionManager.compressSession(
                            session = sessionToUse,
                            apiFlavor = apiFlavor,
                            chatEngine = chatEngine,
                            apiKey = effectiveApiKey,
                            customSystemPrompt = effectiveSystemPrompt,
                            forcePivot = true
                        )
                        sessionToUse = ChatCompressionManager.finalizeMarker(
                            session = compressed,
                            markerId = markerId,
                            triggerSource = triggerSource,
                            mode = "llm_summary",
                            tokensBefore = lastUsageTokens,
                            windowLimit = preflightWindowTokens,
                            clearedInteractionAnchor = apiFlavor == ApiFlavor.INTERACTIONS,
                            triggerDetail = triggerReason
                        )
                        chatSession.saveSession(sessionToUse)
                    } catch (e: Exception) {
                        AppLogger.w("AiAgentDelegate", "远程摘要压缩失败，降级为纯本地换锚记忆", e)
                        val fallbackMemory = ChatCompressionManager.buildLocalFallbackMemory(sessionToUse)
                        val fallbackSession = sessionToUse.copy(
                            designMemoryContext = fallbackMemory,
                            latestInteractionId = if (apiFlavor == ApiFlavor.INTERACTIONS) null else sessionToUse.latestInteractionId
                        )
                        sessionToUse = ChatCompressionManager.finalizeMarker(
                            session = fallbackSession,
                            markerId = markerId,
                            triggerSource = triggerSource,
                            mode = "local_fallback",
                            tokensBefore = lastUsageTokens,
                            windowLimit = preflightWindowTokens,
                            clearedInteractionAnchor = apiFlavor == ApiFlavor.INTERACTIONS,
                            triggerDetail = "$triggerReason（远程摘要失败，降级本地兜底：${e.message?.take(100) ?: "未知异常"}）",
                            summaryMarkdown = fallbackMemory
                        )
                        chatSession.saveSession(sessionToUse)
                    }
                    state = state.copy(
                        chatSessions = state.chatSessions.map { if (it.id == sessionToUse.id) sessionToUse else it }
                    )
                }

                val snapshotAttachment = attachmentsList.find { it.name.contains("画布") }
                val canvasSnapshotMeta = if (snapshotAttachment != null) {
                    "已随附当前视图【${state.currentView?.id ?: "当前视图"}】的画布快照 (${snapshotAttachment.name})。\n请结合该图片直接审视各图元的真实视觉渲染、切片重叠与层次关系、文字排版可读性与边距留白，并在回复中给出具象的视觉评估与改进建议。"
                } else null

                val assembledPayload = ChatPayloadAssembler.assemble(
                    baseSystemPrompt = effectiveSystemPrompt,
                    userRawText = userText,
                    workspaceContextXml = workspaceContextXml,
                    attachedMentions = processedMentions,
                    autoAssetManifestXml = autoAssetManifestXml,
                    priorDesignMemoryXml = sessionToUse.designMemoryContext,
                    canvasSnapshotMeta = canvasSnapshotMeta
                )

                // 注入历史消息（过滤已被压缩的消息及纯 UI 留痕的压缩标记节点，基于工具轨迹自愈投影）
                val historyItems = sessionToUse.messages.filter { !it.isCompressed && it.compressionRecord == null && it.id != userMsg.id }.map { msg ->
                    GeminiChatHistoryItem(
                        role = msg.role,
                        text = AiAgentToolFeedback.buildHistoryItemText(msg)
                    )
                }

                val resolvedModel = AiModelRegistry.resolveOrFallback(selectedModel, fallbackRole = AiModelRole.CHAT)
                val requestModel = resolveChatRequestModel(resolvedModel, userText)
                val isImageGenTurn = ImageGenIntentDetector.isImageSpecialized(requestModel)
                val allowImageGenAuto = AppConfigStore.loadEffectiveKey(
                    "ALLOW_AI_IMAGE_GEN_AUTO_EXECUTION",
                    state.project?.projectId,
                    configManager
                )?.toBooleanStrictOrNull() ?: false
                currentTurnImageGenAuthorized = allowImageGenAuto || isImageGenTurn || ImageGenIntentDetector.isImageGenIntent(userText)

                val attachedPathsHint = if (persistedLocalImagePaths.isNotEmpty()) {
                    "\n\n<attached_local_images>\n${persistedLocalImagePaths.joinToString("\n") { "  <image path=\"$it\"/>" }}\n</attached_local_images>"
                } else ""

                val explicitTargetId = pendingExplicitResumeMessageId
                pendingExplicitResumeMessageId = null
                val lastModelMsg = if (explicitTargetId != null) {
                    sessionToUse.messages.find { it.id == explicitTargetId && it.role == "model" }
                        ?: sessionToUse.messages.filter { it.id != userMsg.id }.lastOrNull { it.role == "model" }
                } else {
                    sessionToUse.messages.filter { it.id != userMsg.id }.lastOrNull { it.role == "model" }
                }
                val resumeContextHint = if (lastModelMsg != null &&
                    (lastModelMsg.isError || lastModelMsg.isCancelled || (lastModelMsg.toolCalls.isNotEmpty() && lastModelMsg.effectiveText.isBlank())) &&
                    AiAgentToolFeedback.isContinueExecutionIntent(userText)
                ) {
                    "\n\n" + AiAgentToolFeedback.buildResumeContextBlock(lastModelMsg.toolCalls, lastModelMsg.errorMessage)
                } else ""

                val chatRequest = GeminiChatRequest(
                    apiKey = effectiveApiKey,
                    model = requestModel,
                    apiFlavor = apiFlavor,
                    prompt = assembledPayload.compositeUserPrompt + attachedPathsHint + resumeContextHint,
                    systemInstruction = assembledPayload.pureSystemInstruction,
                    tools = if (isImageGenTurn) emptyList() else toolConfigs,
                    attachments = chatAttachments,
                    preferCloudUpload = preferCloud,
                    history = historyItems,
                    previousInteractionId = sessionToUse.latestInteractionId,
                    generationConfig = GeminiGenerationConfig(
                        temperature = state.projectAgentConfig.temperature.toDouble(),
                        thinkingConfig = if (isImageGenTurn) null else state.projectAgentConfig.thinkingLevel.toGeminiThinkingConfig(requestModel)
                    )
                )

                // 【生图执行引擎合一】生图专属模型轮次不再走 chat 直连出图，
                // 统一经 generate_image 工具管道执行（重试/抠图/素材库归档能力齐备），界面交互保持现状
                var imageGenTurnRecords: List<ChatToolCallRecord> = emptyList()
                var imageGenToolDiskPath: String? = null
                var imageGenSuccess = true
                var imageGenErrorMessage: String? = null
                if (isImageGenTurn) {
                    val (synthResult, diskPath, records) = executeImageGenTurnViaUnifiedTool(requestModel, userText)
                    imageGenTurnRecords = records
                    imageGenToolDiskPath = diskPath
                    imageGenSuccess = synthResult.isSuccess
                    imageGenErrorMessage = synthResult.errorMessage
                }

                val liveMsgId = "msg_${getCurrentTimeMillis()}_assistant"
                val liveAssistantMsg = VisualChatMessage(
                    id = liveMsgId,
                    role = "model",
                    prompt = "",
                    modelName = requestModel.modelName,
                    timestamp = getCurrentTimeMillis(),
                    toolCalls = emptyList()
                )
                val currentLiveSession = sessionToUse.copy(messages = sessionToUse.messages + liveAssistantMsg)
                state = state.copy(
                    chatSessions = state.chatSessions.map { if (it.id == currentLiveSession.id) currentLiveSession else it }
                )
                chatSession.saveSession(currentLiveSession)

                val toolRoundStep = configManager.loadKey("AI_AGENT_MAX_TOOL_ROUNDS")?.toIntOrNull()?.coerceIn(5, 500) ?: 200
                runToolLoopAndFinalize(
                    projectId = state.project?.projectId,
                    activeSession = activeSession,
                    initialLiveSession = currentLiveSession,
                    initialLiveAssistantMsg = liveAssistantMsg,
                    liveMsgId = liveMsgId,
                    requestModel = requestModel,
                    apiFlavor = apiFlavor,
                    isImageGenTurn = isImageGenTurn,
                    initialChatRequest = chatRequest,
                    historyItems = historyItems,
                    initialRound = 0,
                    initialMaxToolRounds = toolRoundStep,
                    toolRoundStep = toolRoundStep,
                    imageGenTurnRecords = imageGenTurnRecords,
                    imageGenToolDiskPath = imageGenToolDiskPath,
                    imageGenSuccess = imageGenSuccess,
                    imageGenErrorMessage = imageGenErrorMessage
                )
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    if (isUserExplicitStop) {
                        AppLogger.i("AiAgentDelegate", "AI Chat 已由用户主动中止")
                        val latestSession = state.currentChatSession
                        if (latestSession != null) {
                            val lastMsg = latestSession.messages.lastOrNull()
                            if (lastMsg != null && lastMsg.role == "model" && !lastMsg.isCancelled) {
                                val cancelledMsg = lastMsg.copy(
                                    isCancelled = true,
                                    isError = false,
                                    errorMessage = null
                                )
                                val updatedSession = latestSession.copy(
                                    messages = latestSession.messages.dropLast(1) + cancelledMsg,
                                    updatedAt = getCurrentTimeMillis()
                                )
                                withContext(NonCancellable) {
                                    chatSession.saveSession(updatedSession)
                                }
                                state = state.copy(
                                    chatSessions = state.chatSessions.map { if (it.id == updatedSession.id) updatedSession else it },
                                    isAiChatSending = false
                                )
                            } else {
                                state = state.copy(isAiChatSending = false)
                            }
                        } else {
                            state = state.copy(isAiChatSending = false)
                        }
                        withContext(NonCancellable) {
                            clearPendingTurnSnapshot(state.project?.projectId)
                        }
                    } else {
                        AppLogger.i("AiAgentDelegate", "AI Chat 协程作用域已退出，保留断点快照以便下次恢复")
                        state = state.copy(isAiChatSending = false)
                    }
                } else {
                    AppLogger.e("AiAgentDelegate", "AI Chat 处理异常", e)
                    state = state.copy(isAiChatSending = false)
                    withContext(NonCancellable) {
                        clearPendingTurnSnapshot(state.project?.projectId)
                    }
                }
            } finally {
                activeChatJob = null
            }
        }
    }

    /**
     * 检查并自动恢复因应用强杀或重启而中断的 Interactions API AI 会话（基于服务端探活）。
     */
    fun checkAndResumePendingAiTurn() {
        if (activeChatJob?.isActive == true || isResumingPendingTurn) return
        val projectId = state.project?.projectId ?: return

        isResumingPendingTurn = true
        isUserExplicitStop = false
        activeChatJob = scope.launch(Dispatchers.Default) {
            var acquiredResumeLock = false
            try {
                val acquired = activeResumeMutex.withLock {
                    if (projectId in activeResumeProjects) {
                        false
                    } else {
                        activeResumeProjects.add(projectId)
                        true
                    }
                }
                if (!acquired) {
                    AppLogger.i("AiAgentDelegate", "工程 $projectId 已有活跃的断点续跑探活任务，跳过重复触发")
                    return@launch
                }
                acquiredResumeLock = true

                val snapshot = loadPendingTurnSnapshot(projectId)
                if (snapshot == null || snapshot.interactionId.isBlank()) {
                    return@launch
                }

                // 从磁盘读取当前工程的真实 apiFlavor（避免在 loadProjectAgentConfig 未完成时误删快照）
                val effectiveApiFlavor = try {
                    val rawFlavor = AppConfigStore.loadEffectiveKey("API_FLAVOR", state.project?.projectId ?: projectId, configManager)
                    rawFlavor?.let { runCatching { ApiFlavor.valueOf(it) }.getOrNull() } ?: state.projectAgentConfig.apiFlavor
                } catch (e: Exception) {
                    AppLogger.w("AiAgentDelegate", "读取工程配置 API_FLAVOR 失败，回退当前配置: ${e.message}")
                    state.projectAgentConfig.apiFlavor
                }
                if (effectiveApiFlavor != ApiFlavor.INTERACTIONS) {
                    clearPendingTurnSnapshot(projectId)
                    return@launch
                }

                val effectiveApiKey = configManager.loadKey("GEMINI_API_KEY") ?: configManager.loadGlobalGeminiKey() ?: ""
                if (effectiveApiKey.isBlank()) {
                    return@launch
                }

                val matchedSession = state.chatSessions.find { it.id == snapshot.sessionId }
                state = state.copy(
                    currentChatSessionId = matchedSession?.id ?: state.currentChatSessionId,
                    isAiChatSending = true,
                    pendingAiResumeStatus = "检测到上次未完成的 AI 任务，正在向服务端确认进度...",
                    streamingAiText = "",
                    streamingAiThought = "🔄 正在向 Google 服务端确认上次未完成任务的缓存状态..."
                )
                Toast.show("检测到上次未完成的 AI 任务，正在向服务端确认进度…", ToastType.INFO)

                // 1. 定位目标会话
                val targetSession = state.chatSessions.find { it.id == snapshot.sessionId }
                if (targetSession == null) {
                    AppLogger.w("AiAgentDelegate", "未找到断点快照关联的会话 ${snapshot.sessionId}，清理快照")
                    clearPendingTurnSnapshot(snapshot.projectId)
                    state = state.copy(
                        isAiChatSending = false,
                        pendingAiResumeStatus = null,
                        streamingAiThought = ""
                    )
                    return@launch
                }

                // 2. 立即向 Google 服务器探活
                var remoteState = chatEngine.getInteraction(snapshot.interactionId, explicitKey = effectiveApiKey)

                val requestModel = AiModelRegistry.resolveOrFallback(snapshot.modelId, fallbackRole = AiModelRole.CHAT)
                val liveMsgId = snapshot.assistantMessageId
                val existingMsg = targetSession.messages.find { it.id == liveMsgId }
                val mergedToolCalls = if (snapshot.allExecutedToolRecords.isNotEmpty()) snapshot.allExecutedToolRecords else existingMsg?.toolCalls.orEmpty()
                val effectivePrompt = existingMsg?.prompt?.ifBlank { null } ?: snapshot.assistantPrompt
                val effectiveTimestamp = existingMsg?.timestamp?.takeIf { it > 0L } ?: snapshot.assistantTimestamp.takeIf { it > 0L } ?: getCurrentTimeMillis()
                val restoredTimelineSteps = existingMsg?.timelineSteps?.takeIf { it.isNotEmpty() }
                    ?: snapshot.timelineSteps.takeIf { it.isNotEmpty() }
                    ?: if (snapshot.previousRoundsThoughts.isNotEmpty() || mergedToolCalls.isNotEmpty()) {
                        buildList {
                            snapshot.previousRoundsThoughts.filter { it.isNotBlank() }.forEachIndexed { tIdx, tText ->
                                add(
                                    ChatTimelineStep(
                                        id = "step_thought_restored_$tIdx",
                                        type = ChatTimelineStepType.THINKING,
                                        thought = tText,
                                        isThinkingComplete = true
                                    )
                                )
                            }
                            mergedToolCalls.forEachIndexed { idx, rec ->
                                add(
                                    ChatTimelineStep(
                                        id = "step_tool_${idx}_${rec.id.ifBlank { rec.callId ?: rec.toolName }}",
                                        type = ChatTimelineStepType.TOOL_CALL,
                                        toolCallIndex = idx,
                                        toolCallId = rec.callId ?: rec.id.ifBlank { null }
                                    )
                                )
                            }
                        }
                    } else {
                        emptyList()
                    }

                val restoredMsg = existingMsg?.copy(
                    prompt = effectivePrompt,
                    timestamp = effectiveTimestamp,
                    timelineSteps = restoredTimelineSteps,
                    isError = false,
                    errorMessage = null,
                    isCancelled = false,
                    toolCalls = mergedToolCalls,
                    thought = if (snapshot.previousRoundsThoughts.isNotEmpty()) {
                        snapshot.previousRoundsThoughts.joinToString("\n\n---\n\n")
                    } else {
                        existingMsg.thought
                    }
                ) ?: VisualChatMessage(
                    id = liveMsgId,
                    role = "model",
                    prompt = effectivePrompt,
                    thought = if (snapshot.previousRoundsThoughts.isNotEmpty()) {
                        snapshot.previousRoundsThoughts.joinToString("\n\n---\n\n")
                    } else null,
                    modelName = requestModel.modelName,
                    timestamp = effectiveTimestamp,
                    toolCalls = mergedToolCalls,
                    timelineSteps = restoredTimelineSteps
                )

                val currentLiveSession = if (existingMsg != null) {
                    targetSession.copy(messages = targetSession.messages.map { if (it.id == liveMsgId) restoredMsg else it })
                } else {
                    targetSession.copy(messages = targetSession.messages + restoredMsg)
                }
                chatSession.saveSession(currentLiveSession)

                state = state.copy(
                    currentChatSessionId = targetSession.id,
                    chatSessions = state.chatSessions.map { if (it.id == currentLiveSession.id) currentLiveSession else it },
                    isAiChatSending = true,
                    pendingAiResumeStatus = if (remoteState != null) "已连接远端缓存，正在继续上次未完成的 AI 任务..." else "远端缓存已过期，正在降级从断点继续执行...",
                    streamingAiText = "",
                    streamingAiThought = "🔄 正在恢复中断的 AI 任务..."
                )

                currentTurnImageGenAuthorized = snapshot.currentTurnImageGenAuthorized
                val toolRoundStep = configManager.loadKey("AI_AGENT_MAX_TOOL_ROUNDS")?.toIntOrNull()?.coerceIn(5, 500) ?: 200

                // 重建工具配置与系统指令
                val sessionContextText = buildString {
                    targetSession.messages.forEach { appendLine(it.prompt) }
                }
                val triggeredSkills = UiStudioSkillManager.resolveActiveSkills(
                    prompt = sessionContextText,
                    attachedMentions = emptyList(),
                    mode = aiConfig.skillMode,
                    enabledSkillIds = aiConfig.enabledSkillIds
                )
                val toolConfigs = UiStudioSkillManager.buildToolConfigs(triggeredSkills)
                val systemInstruction = snapshot.systemInstruction.ifBlank {
                    val basePrompt = state.projectAgentConfig.systemPrompt.ifBlank { PromptManager.getUiStudioAgentPrompt() }
                    val addition = triggeredSkills.joinToString("\n\n") { it.effectiveInstructions }
                    if (addition.isNotBlank()) "$basePrompt\n\n$addition".trim() else basePrompt
                }

                if (remoteState == null) {
                    AppLogger.w("AiAgentDelegate", "远端 Interaction (${snapshot.interactionId}) 已过期或不存在，降级为本地历史恢复模式续跑")
                    Toast.show("上次中断的 AI 任务服务端缓存已过期，已降级为基于本地历史从断点继续执行", ToastType.INFO)

                    val historyItems = targetSession.messages.filter { !it.isCompressed && it.compressionRecord == null && it.id != liveMsgId }.map { msg ->
                        GeminiChatHistoryItem(
                            role = msg.role,
                            text = AiAgentToolFeedback.buildHistoryItemText(msg)
                        )
                    }
                    val pendingCalls = snapshot.pendingFunctionCalls.map {
                        GeminiFunctionCallRecord(it.name, it.argsJson, it.callId)
                    }
                    val resumeContextBlock = AiAgentToolFeedback.buildResumeContextBlock(
                        snapshot.allExecutedToolRecords,
                        "宿主重启或云端缓存已过期",
                        pendingCalls
                    )
                    val promptInstruction = "上次会话在执行过程中意外中断（宿主重启或缓存过期）。请先核对当前画布/工程最新状态，从断点继续执行，不要重复已完成的工作。"
                    val fallbackPrompt = "$promptInstruction\n\n$resumeContextBlock"

                    val resumeRequest = GeminiChatRequest(
                        apiKey = effectiveApiKey,
                        model = requestModel,
                        apiFlavor = ApiFlavor.INTERACTIONS,
                        prompt = fallbackPrompt,
                        systemInstruction = systemInstruction,
                        tools = toolConfigs,
                        previousInteractionId = null,
                        history = historyItems,
                        generationConfig = GeminiGenerationConfig(
                            temperature = state.projectAgentConfig.temperature.toDouble(),
                            thinkingConfig = state.projectAgentConfig.thinkingLevel.toGeminiThinkingConfig(requestModel)
                        )
                    )

                    runToolLoopAndFinalize(
                        projectId = snapshot.projectId,
                        activeSession = targetSession,
                        initialLiveSession = currentLiveSession,
                        initialLiveAssistantMsg = restoredMsg,
                        liveMsgId = liveMsgId,
                        requestModel = requestModel,
                        apiFlavor = ApiFlavor.INTERACTIONS,
                        isImageGenTurn = false,
                        initialChatRequest = resumeRequest,
                        historyItems = historyItems,
                        initialRound = snapshot.currentRound,
                        initialMaxToolRounds = snapshot.maxToolRounds.coerceAtLeast(snapshot.currentRound + 1),
                        toolRoundStep = toolRoundStep,
                        initialAllExecutedToolRecords = mergedToolCalls,
                        initialPreviousRoundsThoughts = snapshot.previousRoundsThoughts.toMutableList(),
                        initialPendingFunctionCalls = emptyList(),
                        initialCurrentRoundExecutedRecords = emptyList(),
                        initialPreFetchedResult = null
                    )
                    return@launch
                }

                Toast.show("已连接远端缓存，正在继续上次未完成的 AI 任务", ToastType.SUCCESS)

                val resumeRequest = GeminiChatRequest(
                    apiKey = effectiveApiKey,
                    model = requestModel,
                    apiFlavor = ApiFlavor.INTERACTIONS,
                    prompt = "",
                    systemInstruction = systemInstruction,
                    tools = toolConfigs,
                    previousInteractionId = snapshot.interactionId,
                    generationConfig = GeminiGenerationConfig(
                        temperature = state.projectAgentConfig.temperature.toDouble(),
                        thinkingConfig = state.projectAgentConfig.thinkingLevel.toGeminiThinkingConfig(requestModel)
                    )
                )

                var initialPendingCalls = snapshot.pendingFunctionCalls.map {
                    GeminiFunctionCallRecord(name = it.name, argsJson = it.argsJson, callId = it.callId)
                }
                var initialPreFetchedResult: GeminiChatResult? = null
                val restoredThoughts = snapshot.previousRoundsThoughts.toMutableList()

                if (initialPendingCalls.isEmpty()) {
                    var pollCount = 0
                    while (remoteState != null && remoteState.status.equals("in_progress", ignoreCase = true) && pollCount < 10 && isActive) {
                        pollCount++
                        delay(1500L)
                        remoteState = chatEngine.getInteraction(snapshot.interactionId, explicitKey = effectiveApiKey)
                    }
                    val finalRemote = remoteState
                    if (finalRemote == null) {
                        clearPendingTurnSnapshot(snapshot.projectId)
                        state = state.copy(
                            isAiChatSending = false,
                            pendingAiResumeStatus = null,
                            streamingAiText = "",
                            streamingAiThought = ""
                        )
                        return@launch
                    }
                    if (finalRemote.functionCalls.isNotEmpty()) {
                        initialPendingCalls = finalRemote.functionCalls
                        val remoteThought = finalRemote.thoughtText?.ifBlank { null }
                        if (remoteThought != null && restoredThoughts.lastOrNull()?.contains(remoteThought) != true) {
                            val labeled = if (snapshot.currentRound <= 1) remoteThought else "[第 ${snapshot.currentRound} 轮思考]\n$remoteThought"
                            restoredThoughts.add(labeled)
                        }
                    } else {
                        state = state.copy(pendingAiResumeStatus = null)
                        initialPreFetchedResult = GeminiChatResult(
                            text = finalRemote.text,
                            interactionId = finalRemote.id,
                            thoughtText = finalRemote.thoughtText,
                            rawResponseJson = finalRemote.rawJson,
                            isSuccess = true,
                            modelName = requestModel.modelName
                        )
                    }
                }

                runToolLoopAndFinalize(
                    projectId = snapshot.projectId,
                    activeSession = targetSession,
                    initialLiveSession = currentLiveSession,
                    initialLiveAssistantMsg = restoredMsg,
                    liveMsgId = liveMsgId,
                    requestModel = requestModel,
                    apiFlavor = ApiFlavor.INTERACTIONS,
                    isImageGenTurn = false,
                    initialChatRequest = resumeRequest,
                    historyItems = emptyList(),
                    initialRound = snapshot.currentRound,
                    initialMaxToolRounds = snapshot.maxToolRounds.coerceAtLeast(snapshot.currentRound + 1),
                    toolRoundStep = toolRoundStep,
                    initialAllExecutedToolRecords = mergedToolCalls,
                    initialPreviousRoundsThoughts = restoredThoughts,
                    initialPendingFunctionCalls = initialPendingCalls,
                    initialCurrentRoundExecutedRecords = snapshot.currentRoundExecutedRecords,
                    initialPreFetchedResult = initialPreFetchedResult
                )
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    if (isUserExplicitStop) {
                        AppLogger.i("AiAgentDelegate", "断点续跑 AI Chat 已由用户主动中止")
                        withContext(NonCancellable) {
                            clearPendingTurnSnapshot(projectId)
                        }
                    } else {
                        AppLogger.i("AiAgentDelegate", "断点续跑 AI Chat 协程作用域已退出，保留断点快照")
                    }
                } else {
                    AppLogger.e("AiAgentDelegate", "断点续跑 AI Chat 异常", e)
                    withContext(NonCancellable) {
                        clearPendingTurnSnapshot(projectId)
                    }
                }
                state = state.copy(
                    isAiChatSending = false,
                    pendingAiResumeStatus = null,
                    streamingAiText = "",
                    streamingAiThought = ""
                )
            } finally {
                state = state.copy(pendingAiResumeStatus = null)
                isResumingPendingTurn = false
                activeChatJob = null
                if (acquiredResumeLock) {
                    withContext(NonCancellable) {
                        activeResumeMutex.withLock {
                            activeResumeProjects.remove(projectId)
                        }
                    }
                }
            }
        }
    }

    /**
     * 手动触发断点续跑：定位目标 model 消息（或会话最后一条失败/中断的 model 消息），
     * 构建包含其 toolCalls 和 errorMessage 的恢复上下文，并调用 sendChatMessage 发送继续执行指令。
     * 若同时存在匹配当前会话的本地 PendingAiTurnSnapshot 且远端仍有效，优先走 checkAndResumePendingAiTurn 语义。
     */
    fun resumeInterruptedTurn(targetMessageId: String? = null) {
        AppLogger.d("AiAgent", "[断点续跑] 恢复中断的对话轮次: targetMessageId=$targetMessageId")
        if (activeChatJob?.isActive == true) return
        val currentSession = state.currentChatSession ?: return
        val projectId = state.project?.projectId

        scope.launch(Dispatchers.Default) {
            val snapshot = if (projectId != null) loadPendingTurnSnapshot(projectId) else null
            if (snapshot != null && snapshot.sessionId == currentSession.id && snapshot.interactionId.isNotBlank()) {
                val effectiveApiKey = configManager.loadKey("GEMINI_API_KEY") ?: configManager.loadGlobalGeminiKey() ?: ""
                if (effectiveApiKey.isNotBlank()) {
                    val remoteState = chatEngine.getInteraction(snapshot.interactionId, explicitKey = effectiveApiKey)
                    if (remoteState != null) {
                        withContext(Dispatchers.Main) {
                            checkAndResumePendingAiTurn()
                        }
                        return@launch
                    }
                }
            }

            withContext(Dispatchers.Main) {
                if (activeChatJob?.isActive == true) return@withContext
                val latestSession = state.currentChatSession ?: return@withContext
                val targetMsg = if (targetMessageId != null) {
                    latestSession.messages.find { it.id == targetMessageId && it.role == "model" }
                } else {
                    latestSession.messages.lastOrNull { it.role == "model" && (it.isError || it.isCancelled || (it.toolCalls.isNotEmpty() && it.effectiveText.isBlank())) }
                        ?: latestSession.messages.lastOrNull { it.role == "model" }
                }
                if (targetMsg == null) {
                    AppLogger.w("AiAgentDelegate", "未找到可供断点续跑的目标消息")
                    return@withContext
                }

                pendingExplicitResumeMessageId = targetMsg.id
                sendChatMessage("继续执行（从断点续跑，不重复已完成的工作）")
            }
        }
    }

    private fun upsertTimelineThinkingStep(
        steps: MutableList<ChatTimelineStep>,
        roundIdx: Int,
        thoughtText: String,
        isComplete: Boolean
    ) {
        val now = getCurrentTimeMillis()
        val stepId = "step_think_$roundIdx"
        val existingIdx = steps.indexOfFirst { it.id == stepId }
        if (existingIdx >= 0) {
            val existing = steps[existingIdx]
            val startedAt = existing.startedAtMs ?: now
            val resolvedDuration = if (isComplete && existing.durationMs == null) {
                (now - startedAt).coerceAtLeast(100L)
            } else {
                existing.durationMs
            }
            steps[existingIdx] = existing.copy(
                thought = thoughtText,
                isThinkingComplete = isComplete,
                startedAtMs = startedAt,
                durationMs = resolvedDuration
            )
        } else {
            completeAllTimelineThinkingSteps(steps)
            steps.add(
                ChatTimelineStep(
                    id = stepId,
                    type = ChatTimelineStepType.THINKING,
                    thought = thoughtText,
                    isThinkingComplete = isComplete,
                    startedAtMs = now,
                    durationMs = if (isComplete) 100L else null
                )
            )
        }
    }

    private fun completeAllTimelineThinkingSteps(steps: MutableList<ChatTimelineStep>): Boolean {
        var changed = false
        for (i in steps.indices) {
            val step = steps[i]
            if (step.type == ChatTimelineStepType.THINKING && !step.isThinkingComplete) {
                val resolvedDuration = step.durationMs ?: step.startedAtMs?.let {
                    (getCurrentTimeMillis() - it).coerceAtLeast(100L)
                }
                steps[i] = step.copy(
                    isThinkingComplete = true,
                    durationMs = resolvedDuration
                )
                changed = true
            }
        }
        return changed
    }

    private fun appendTimelineToolCallSteps(
        steps: MutableList<ChatTimelineStep>,
        records: List<ChatToolCallRecord>,
        startIndex: Int
    ) {
        completeAllTimelineThinkingSteps(steps)
        records.forEachIndexed { offset, rec ->
            val idx = startIndex + offset
            val stepId = "step_tool_${idx}_${rec.id.ifBlank { rec.callId ?: rec.toolName }}"
            if (steps.none { it.id == stepId }) {
                steps.add(
                    ChatTimelineStep(
                        id = stepId,
                        type = ChatTimelineStepType.TOOL_CALL,
                        toolCallIndex = idx,
                        toolCallId = rec.callId ?: rec.id.ifBlank { null }
                    )
                )
            }
        }
    }

    /**
     * 共用的多轮工具执行循环与结果收口逻辑（供 [sendChatMessage] 与 [checkAndResumePendingAiTurn] 共用）。
     */
    private suspend fun runToolLoopAndFinalize(
        projectId: String?,
        activeSession: VisualChatSession,
        initialLiveSession: VisualChatSession,
        initialLiveAssistantMsg: VisualChatMessage,
        liveMsgId: String,
        requestModel: AiModelInfo,
        apiFlavor: ApiFlavor,
        isImageGenTurn: Boolean,
        initialChatRequest: GeminiChatRequest,
        historyItems: List<GeminiChatHistoryItem>,
        initialRound: Int = 0,
        initialMaxToolRounds: Int = 200,
        toolRoundStep: Int = 200,
        initialAllExecutedToolRecords: List<ChatToolCallRecord> = emptyList(),
        initialPreviousRoundsThoughts: List<String> = emptyList(),
        initialPendingFunctionCalls: List<GeminiFunctionCallRecord> = emptyList(),
        initialCurrentRoundExecutedRecords: List<ChatToolCallRecord> = emptyList(),
        initialPreFetchedResult: GeminiChatResult? = null,
        imageGenTurnRecords: List<ChatToolCallRecord> = emptyList(),
        imageGenToolDiskPath: String? = null,
        imageGenSuccess: Boolean = true,
        imageGenErrorMessage: String? = null
    ) {
        var liveAssistantMsg = initialLiveAssistantMsg
        var currentLiveSession = initialLiveSession
        var currentChatRequest = initialChatRequest
        val allExecutedToolRecords = initialAllExecutedToolRecords.toMutableList()
        var round = initialRound
        var maxToolRounds = initialMaxToolRounds
        var lastResult: GeminiChatResult? = initialPreFetchedResult
        val previousRoundsThoughts = initialPreviousRoundsThoughts.toMutableList()
        val timelineSteps = liveAssistantMsg.timelineSteps.toMutableList()

        suspend fun persistSnapshot(
            interactionId: String?,
            roundIdx: Int,
            pendingCalls: List<GeminiFunctionCallRecord>,
            currentRoundRecords: List<ChatToolCallRecord>,
            accumulatedRecords: List<ChatToolCallRecord>
        ) {
            if (apiFlavor != ApiFlavor.INTERACTIONS || isImageGenTurn) return
            if (projectId.isNullOrBlank() || interactionId.isNullOrBlank()) return
            savePendingTurnSnapshot(
                PendingAiTurnSnapshot(
                    projectId = projectId,
                    sessionId = activeSession.id,
                    assistantMessageId = liveMsgId,
                    interactionId = interactionId,
                    modelId = requestModel.modelName,
                    systemInstruction = currentChatRequest.systemInstruction ?: "",
                    currentRound = roundIdx,
                    maxToolRounds = maxToolRounds,
                    currentTurnImageGenAuthorized = currentTurnImageGenAuthorized,
                    pendingFunctionCalls = pendingCalls.map {
                        PendingFunctionCallItem(name = it.name, argsJson = it.argsJson, callId = it.callId)
                    },
                    currentRoundExecutedRecords = currentRoundRecords,
                    allExecutedToolRecords = accumulatedRecords,
                    previousRoundsThoughts = previousRoundsThoughts.toList(),
                    updatedAt = getCurrentTimeMillis(),
                    timelineSteps = liveAssistantMsg.timelineSteps,
                    assistantPrompt = liveAssistantMsg.prompt,
                    assistantTimestamp = liveAssistantMsg.timestamp
                )
            )
        }

        var shouldEnterLoop = initialPreFetchedResult == null

        // 若从断点恢复且存在未执行完毕的 pendingFunctionCalls，优先补跑完本轮剩余工具再续接下一轮推理
        if (!isImageGenTurn && shouldEnterLoop && initialPendingFunctionCalls.isNotEmpty()) {
            val activeInteractionId = currentChatRequest.previousInteractionId
            state = state.copy(
                pendingAiResumeStatus = null,
                streamingAiThought = "🛠️ 正在恢复执行未完成的系统工具..."
            )
            val newlyExecuted = try {
                executeDetectedAiTools("", "", initialPendingFunctionCalls) { remaining, executedSoFar ->
                    persistSnapshot(
                        interactionId = activeInteractionId,
                        roundIdx = round,
                        pendingCalls = remaining,
                        currentRoundRecords = initialCurrentRoundExecutedRecords + executedSoFar,
                        accumulatedRecords = allExecutedToolRecords + executedSoFar
                    )
                }
            } finally {
                state = state.copy(streamingAiThought = "")
            }

            val newlyStartIdx = allExecutedToolRecords.size
            allExecutedToolRecords.addAll(newlyExecuted)
            val combinedRoundRecords = initialCurrentRoundExecutedRecords + newlyExecuted
            appendTimelineToolCallSteps(timelineSteps, newlyExecuted, newlyStartIdx)

            liveAssistantMsg = liveAssistantMsg.copy(
                toolCalls = allExecutedToolRecords.toList(),
                timelineSteps = timelineSteps.toList()
            )
            currentLiveSession = currentLiveSession.copy(
                messages = currentLiveSession.messages.map { if (it.id == liveMsgId) liveAssistantMsg else it }
            )
            state = state.copy(
                chatSessions = state.chatSessions.map { if (it.id == currentLiveSession.id) currentLiveSession else it }
            )
            chatSession.saveSession(currentLiveSession)

            val isUserTerminated = combinedRoundRecords.any { rec ->
                rec.toolName in setOf("ask_user_question", "ask_user_choice", "ask_user_confirmation") &&
                    (rec.rawOutput?.contains("\"user_terminated\"") == true ||
                        rec.rawOutput?.contains("\"user_cancelled_or_timeout\"") == true ||
                        rec.rawOutput?.contains("\"user_cancelled\"") == true)
            }
            if (isUserTerminated) {
                AppLogger.i("AiAgentDelegate", "🛑 [断点恢复] 用户在问询弹窗中选择结束任务或取消，已物理中止多轮工具循环")
                shouldEnterLoop = false
                lastResult = GeminiChatResult(
                    text = liveAssistantMsg.prompt,
                    interactionId = activeInteractionId,
                    isSuccess = true,
                    modelName = requestModel.modelName
                )
            } else {
                if (round >= maxToolRounds) {
                    state = state.copy(
                        showMaxToolRoundsContinueDialog = true,
                        currentToolLoopRound = round,
                        maxToolLoopRoundLimit = maxToolRounds
                    )
                    val deferred = CompletableDeferred<Boolean>()
                    toolLoopContinueDeferred = deferred
                    val shouldContinue = try {
                        deferred.await()
                    } finally {
                        toolLoopContinueDeferred = null
                        state = state.copy(showMaxToolRoundsContinueDialog = false)
                    }
                    if (shouldContinue) {
                        maxToolRounds += toolRoundStep
                        withContext(Dispatchers.Main) {
                            Toast.show("已继续追加 $toolRoundStep 轮推理...", ToastType.INFO)
                        }
                    } else {
                        shouldEnterLoop = false
                        lastResult = GeminiChatResult(
                            text = liveAssistantMsg.prompt,
                            interactionId = activeInteractionId,
                            isSuccess = true,
                            modelName = requestModel.modelName
                        )
                    }
                }

                if (shouldEnterLoop) {
                    val functionResponses = AiAgentToolFeedback.buildFunctionResponses(combinedRoundRecords)
                    val modelFunctionCalls = combinedRoundRecords.map {
                        GeminiFunctionCallRecord(
                            name = it.toolName,
                            argsJson = it.argumentsJson,
                            callId = it.callId
                        )
                    }
                    val updatedHistory = AiAgentToolFeedback.appendToolRoundHistory(
                        history = currentChatRequest.history,
                        modelText = "",
                        functionCalls = modelFunctionCalls,
                        functionResponses = functionResponses
                    )
                    currentChatRequest = currentChatRequest.copy(
                        history = updatedHistory,
                        prompt = "",
                        userPrompt = "",
                        attachments = emptyList(),
                        functionResults = functionResponses,
                        previousInteractionId = activeInteractionId
                    )
                }
            }
        }

        var autoCompressedRetries = 0
        val maxAutoCompressRetries = minOf(chatEngine.resolveEffectiveMaxRetryCount(), 3).coerceAtLeast(0)
        val loopModelWindowTokens = InteractionsInputSanitizer.resolveModelWindowTokens(currentChatRequest.model)
        val loopCompressThreshold = ChatCompressionManager.resolveCompressThreshold(loopModelWindowTokens)
        var knownContextTokens = currentLiveSession.messages
            .lastOrNull { it.role == "model" && !it.isCompressed }
            ?.let { it.totalTokens ?: it.promptTokens }
            ?.toLong()
            ?.takeIf { it > 0L && currentChatRequest.previousInteractionId != null }
            ?: InteractionsInputSanitizer.estimateInputTokens(currentChatRequest)

        while (!isImageGenTurn && shouldEnterLoop && round < maxToolRounds) {
            round++
            val currentRound = round
            var currentStreamingThoughtThisRound = ""

            // 【工具循环内事前主动换锚】：Interactions 协议下结合服务端真实 Token 校准 + 本轮增量预估，达到窗口 85%（buffer 15% / min 16k）提前换锚
            if (apiFlavor == ApiFlavor.INTERACTIONS && currentRound > 1 && currentChatRequest.previousInteractionId != null) {
                val projectedTokens = knownContextTokens + InteractionsInputSanitizer.estimateRoundDeltaTokens(currentChatRequest)
                if (projectedTokens >= loopCompressThreshold) {
                    val triggerDetail = "工具循环第 $currentRound 轮预计 Token ($projectedTokens) 达到主动换锚阈值 ($loopCompressThreshold/$loopModelWindowTokens)"
                    AppLogger.i("AiAgentDelegate", "$triggerDetail，执行预防性压缩换锚...")
                    val (sessionWithMarker, markerId) = ChatCompressionManager.appendRunningMarker(
                        session = currentLiveSession,
                        triggerSource = "loop_pivot",
                        tokensBefore = projectedTokens,
                        windowLimit = loopModelWindowTokens,
                        triggerDetail = triggerDetail
                    )
                    currentLiveSession = sessionWithMarker
                    state = state.copy(
                        chatSessions = state.chatSessions.map { if (it.id == sessionWithMarker.id) sessionWithMarker else it }
                    )
                    chatSession.saveSession(sessionWithMarker)
                    val pivotSession = try {
                        val compressed = ChatCompressionManager.compressSession(
                            session = currentLiveSession,
                            apiFlavor = apiFlavor,
                            chatEngine = chatEngine,
                            apiKey = currentChatRequest.apiKey,
                            customSystemPrompt = currentChatRequest.systemInstruction ?: "",
                            forcePivot = true,
                            fallbackToolRecords = allExecutedToolRecords
                        )
                        ChatCompressionManager.finalizeMarker(
                            session = compressed,
                            markerId = markerId,
                            triggerSource = "loop_pivot",
                            mode = "llm_summary",
                            tokensBefore = projectedTokens,
                            windowLimit = loopModelWindowTokens,
                            clearedInteractionAnchor = true,
                            triggerDetail = triggerDetail
                        )
                    } catch (e: Exception) {
                        AppLogger.w("AiAgentDelegate", "主动换锚远程摘要失败，降级为纯本地换锚", e)
                        val fallbackMemory = ChatCompressionManager.buildLocalFallbackMemory(currentLiveSession, allExecutedToolRecords)
                        val fallbackSession = currentLiveSession.copy(
                            designMemoryContext = fallbackMemory,
                            latestInteractionId = null
                        )
                        ChatCompressionManager.finalizeMarker(
                            session = fallbackSession,
                            markerId = markerId,
                            triggerSource = "loop_pivot",
                            mode = "local_fallback",
                            tokensBefore = projectedTokens,
                            windowLimit = loopModelWindowTokens,
                            clearedInteractionAnchor = true,
                            triggerDetail = "$triggerDetail（远程摘要失败，降级本地兜底：${e.message?.take(100) ?: "未知异常"}）",
                            summaryMarkdown = fallbackMemory
                        )
                    }
                    currentLiveSession = pivotSession
                    chatSession.saveSession(pivotSession)
                    state = state.copy(
                        chatSessions = state.chatSessions.map { if (it.id == pivotSession.id) pivotSession else it }
                    )
                    currentChatRequest = buildPivotRequest(
                        base = currentChatRequest,
                        designMemory = pivotSession.designMemoryContext,
                        toolRecords = allExecutedToolRecords,
                        errorMessage = null,
                        keepRecentHistoryCount = 0,
                        stripFunctionResults = false
                    )
                    knownContextTokens = InteractionsInputSanitizer.estimateInputTokens(currentChatRequest)
                }
            }

            if (currentChatRequest.previousInteractionId != null) {
                persistSnapshot(
                    interactionId = currentChatRequest.previousInteractionId,
                    roundIdx = currentRound,
                    pendingCalls = emptyList(),
                    currentRoundRecords = emptyList(),
                    accumulatedRecords = allExecutedToolRecords.toList()
                )
            }

            var actualResult = try {
                chatEngine.executeChat(
                    request = currentChatRequest,
                    onChunk = { chunk ->
                        val updatedPrompt = liveAssistantMsg.prompt + chunk
                        val thinkingClosed = completeAllTimelineThinkingSteps(timelineSteps)
                        liveAssistantMsg = liveAssistantMsg.copy(
                            prompt = updatedPrompt,
                            variants = listOf(updatedPrompt),
                            timelineSteps = if (thinkingClosed) timelineSteps.toList() else liveAssistantMsg.timelineSteps
                        )
                        currentLiveSession = currentLiveSession.copy(
                            messages = currentLiveSession.messages.map { if (it.id == liveMsgId) liveAssistantMsg else it }
                        )
                        state = state.copy(
                            chatSessions = state.chatSessions.map { if (it.id == currentLiveSession.id) currentLiveSession else it },
                            pendingAiResumeStatus = if (state.pendingAiResumeStatus != null) null else state.pendingAiResumeStatus,
                            streamingAiText = updatedPrompt
                        )
                    },
                    onThought = { thought: String, _ ->
                        if (thought.isNotBlank()) {
                            currentStreamingThoughtThisRound = thought
                            val fullThought = if (previousRoundsThoughts.isEmpty()) {
                                thought
                            } else {
                                "${previousRoundsThoughts.joinToString("\n\n---\n\n")}\n\n---\n\n[第 $currentRound 轮思考]\n$thought"
                            }
                            upsertTimelineThinkingStep(timelineSteps, currentRound, thought, isComplete = false)
                            liveAssistantMsg = liveAssistantMsg.copy(
                                thought = fullThought,
                                timelineSteps = timelineSteps.toList()
                            )
                            currentLiveSession = currentLiveSession.copy(
                                messages = currentLiveSession.messages.map { if (it.id == liveMsgId) liveAssistantMsg else it }
                            )
                            state = state.copy(
                                chatSessions = state.chatSessions.map { if (it.id == currentLiveSession.id) currentLiveSession else it },
                                pendingAiResumeStatus = if (state.pendingAiResumeStatus != null) null else state.pendingAiResumeStatus,
                                streamingAiThought = thought
                            )
                        }
                    },
                    onRawTraffic = { direction, rawUrl, body ->
                        scope.launch(Dispatchers.Default) {
                            val isReq = direction == TrafficDirection.REQ
                            val stageTag = if (currentRound <= 1 && isReq) {
                                "第 1 轮 · 意图输入"
                            } else if (isReq) {
                                "第 $currentRound 轮 · 工具结果反哺"
                            } else {
                                "第 $currentRound 轮 · 模型推理与工具决策"
                            }
                            val summary = TrafficSummaryExtractor.extractSummary(direction.name, body)
                            val record = TrafficRecord(
                                seq = 0,
                                direction = direction,
                                timestamp = getCurrentTimeMillis(),
                                url = SecretRedactor.redactUrl(rawUrl),
                                model = requestModel.modelName,
                                body = body,
                                roundIndex = currentRound,
                                stageTag = stageTag,
                                summary = summary
                            )
                            trafficStore.append(record, trafficScopeId, activeSession.id)
                        }
                    }
                )
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLogger.e("AiAgentDelegate", "Gemini API 调用异常", e)
                GeminiChatResult(
                    text = "",
                    rawResponseJson = e.message ?: "",
                    isSuccess = false,
                    errorMessage = e.message?.ifBlank { null } ?: "${e::class.simpleName ?: "Exception"}: 网络通信异常"
                )
            } finally {
                state = state.copy(streamingAiText = "", streamingAiThought = "")
            }

            // 【过期自愈机制】：若首轮遭遇云端交互 ID 失效/过期（404/not found/expired），自动将本地历史打包无缝重试
            if (currentRound == 1 && !actualResult.isSuccess && isInteractionExpiredOrNotFound(actualResult.errorMessage, actualResult.rawResponseJson, currentChatRequest.previousInteractionId)) {
                AppLogger.w("AiAgentDelegate", "🔄 检测到云端 previous_interaction_id (${currentChatRequest.previousInteractionId}) 已失效或过期，正在将本地历史打包执行无缝自愈重试...")
                state = state.copy(
                    streamingAiThought = "🔄 检测到云端交互节点已过期，正在自动打包本地历史会话无缝续接...",
                    streamingAiText = ""
                )
                val contextXmlBuilder = StringBuilder()
                if (historyItems.isNotEmpty()) {
                    contextXmlBuilder.append("<conversation_history>\n")
                    historyItems.takeLast(10).forEach { item ->
                        val roleTag = if (item.role == "user") "user" else "assistant"
                        val cleanText = item.text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                        contextXmlBuilder.append("  <$roleTag>${cleanText.take(1500)}</$roleTag>\n")
                    }
                    contextXmlBuilder.append("</conversation_history>\n\n")
                }
                val fallbackPrompt = contextXmlBuilder.toString() + currentChatRequest.prompt
                currentChatRequest = currentChatRequest.copy(
                    previousInteractionId = null,
                    prompt = fallbackPrompt
                )
                actualResult = try {
                    chatEngine.executeChat(
                        request = currentChatRequest,
                        onChunk = { chunk ->
                            val updatedPrompt = liveAssistantMsg.prompt + chunk
                            val thinkingClosed = completeAllTimelineThinkingSteps(timelineSteps)
                            liveAssistantMsg = liveAssistantMsg.copy(
                                prompt = updatedPrompt,
                                variants = listOf(updatedPrompt),
                                timelineSteps = if (thinkingClosed) timelineSteps.toList() else liveAssistantMsg.timelineSteps
                            )
                            currentLiveSession = currentLiveSession.copy(
                                messages = currentLiveSession.messages.map { if (it.id == liveMsgId) liveAssistantMsg else it }
                            )
                            state = state.copy(
                                chatSessions = state.chatSessions.map { if (it.id == currentLiveSession.id) currentLiveSession else it },
                                pendingAiResumeStatus = if (state.pendingAiResumeStatus != null) null else state.pendingAiResumeStatus,
                                streamingAiText = updatedPrompt
                            )
                        },
                        onThought = { thought: String, _ ->
                            if (thought.isNotBlank()) {
                                currentStreamingThoughtThisRound = thought
                                val fullThought = if (previousRoundsThoughts.isEmpty()) {
                                    thought
                                } else {
                                    "${previousRoundsThoughts.joinToString("\n\n---\n\n")}\n\n---\n\n[第 $currentRound 轮思考]\n$thought"
                                }
                                upsertTimelineThinkingStep(timelineSteps, currentRound, thought, isComplete = false)
                                liveAssistantMsg = liveAssistantMsg.copy(
                                    thought = fullThought,
                                    timelineSteps = timelineSteps.toList()
                                )
                                currentLiveSession = currentLiveSession.copy(
                                    messages = currentLiveSession.messages.map { if (it.id == liveMsgId) liveAssistantMsg else it }
                                )
                                state = state.copy(
                                    chatSessions = state.chatSessions.map { if (it.id == currentLiveSession.id) currentLiveSession else it },
                                    pendingAiResumeStatus = if (state.pendingAiResumeStatus != null) null else state.pendingAiResumeStatus,
                                    streamingAiThought = thought
                                )
                            }
                        },
                        onRawTraffic = { direction, rawUrl, body ->
                            scope.launch(Dispatchers.Default) {
                                val isReq = direction == TrafficDirection.REQ
                                val stageTag = if (isReq) "第 1 轮 (自愈重试) · 意图与历史输入" else "第 1 轮 (自愈重试) · 模型推理"
                                val summary = "[自愈重试] 模型: ${requestModel.displayName} | 方向: $direction"
                                val record = TrafficRecord(
                                    seq = 0,
                                    direction = direction,
                                    timestamp = getCurrentTimeMillis(),
                                    url = SecretRedactor.redactUrl(rawUrl),
                                    model = requestModel.modelName,
                                    body = body,
                                    stageTag = stageTag,
                                    summary = summary
                                )
                                trafficStore.append(record, trafficScopeId, activeSession.id)
                            }
                        }
                    )
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    AppLogger.e("AiAgentDelegate", "自愈重试调用异常", e)
                    GeminiChatResult(
                        text = "",
                        rawResponseJson = e.message ?: "",
                        isSuccess = false,
                        errorMessage = e.message?.ifBlank { null } ?: "${e::class.simpleName ?: "Exception"}: 网络通信异常"
                    )
                } finally {
                    state = state.copy(streamingAiText = "", streamingAiThought = "")
                }
            }

            // 【Token 超限分级自愈】：受设置面板 maxRetries 管控且物理封顶 3 次；严格切断旧云端链路并注入设计记忆与工具轨迹，严禁切换 API 协议
            if (!actualResult.isSuccess && ChatErrorClassifier.classify(actualResult.errorMessage).type == ChatErrorType.INPUT_TOKEN_EXCEEDED) {
                if (maxAutoCompressRetries > 0 && autoCompressedRetries < maxAutoCompressRetries) {
                    autoCompressedRetries++
                    val isFirstTier = autoCompressedRetries == 1
                    val triggerDetail = actualResult.errorMessage?.take(160)?.trim().orEmpty().ifBlank { "服务端返回 INPUT_TOKEN_EXCEEDED" }
                    AppLogger.w(
                        "AiAgentDelegate",
                        "检测到输入 Token 超限，执行第 $autoCompressedRetries/$maxAutoCompressRetries 级换锚自愈重试 (LLM摘要=$isFirstTier)..."
                    )
                    val (sessionWithMarker, markerId) = ChatCompressionManager.appendRunningMarker(
                        session = currentLiveSession,
                        triggerSource = "overflow_heal",
                        tokensBefore = knownContextTokens,
                        windowLimit = loopModelWindowTokens,
                        healAttempt = autoCompressedRetries,
                        healMaxAttempts = maxAutoCompressRetries,
                        triggerDetail = triggerDetail
                    )
                    currentLiveSession = sessionWithMarker
                    state = state.copy(
                        chatSessions = state.chatSessions.map { if (it.id == sessionWithMarker.id) sessionWithMarker else it }
                    )
                    chatSession.saveSession(sessionWithMarker)
                    val healedSession = if (isFirstTier) {
                        try {
                            val compressed = ChatCompressionManager.compressSession(
                                session = currentLiveSession,
                                apiFlavor = apiFlavor,
                                chatEngine = chatEngine,
                                apiKey = currentChatRequest.apiKey,
                                customSystemPrompt = currentChatRequest.systemInstruction ?: "",
                                forcePivot = true,
                                fallbackToolRecords = allExecutedToolRecords
                            )
                            ChatCompressionManager.finalizeMarker(
                                session = compressed,
                                markerId = markerId,
                                triggerSource = "overflow_heal",
                                mode = "llm_summary",
                                tokensBefore = knownContextTokens,
                                windowLimit = loopModelWindowTokens,
                                clearedInteractionAnchor = true,
                                healAttempt = autoCompressedRetries,
                                healMaxAttempts = maxAutoCompressRetries,
                                triggerDetail = triggerDetail
                            )
                        } catch (e: Exception) {
                            AppLogger.w("AiAgentDelegate", "Token超限后远程摘要异常，降级为纯本地换锚记忆", e)
                            val fallbackMemory = ChatCompressionManager.buildLocalFallbackMemory(currentLiveSession, allExecutedToolRecords)
                            val fallbackSession = currentLiveSession.copy(
                                designMemoryContext = fallbackMemory,
                                latestInteractionId = if (apiFlavor == ApiFlavor.INTERACTIONS) null else currentLiveSession.latestInteractionId
                            )
                            ChatCompressionManager.finalizeMarker(
                                session = fallbackSession,
                                markerId = markerId,
                                triggerSource = "overflow_heal",
                                mode = "local_fallback",
                                tokensBefore = knownContextTokens,
                                windowLimit = loopModelWindowTokens,
                                clearedInteractionAnchor = apiFlavor == ApiFlavor.INTERACTIONS,
                                healAttempt = autoCompressedRetries,
                                healMaxAttempts = maxAutoCompressRetries,
                                triggerDetail = "$triggerDetail（远程摘要异常，降级本地兜底：${e.message?.take(100) ?: "未知异常"}）",
                                summaryMarkdown = fallbackMemory
                            )
                        }
                    } else {
                        val fallbackMemory = ChatCompressionManager.buildLocalFallbackMemory(currentLiveSession, allExecutedToolRecords)
                        val fallbackSession = currentLiveSession.copy(
                            designMemoryContext = fallbackMemory,
                            latestInteractionId = if (apiFlavor == ApiFlavor.INTERACTIONS) null else currentLiveSession.latestInteractionId
                        )
                        ChatCompressionManager.finalizeMarker(
                            session = fallbackSession,
                            markerId = markerId,
                            triggerSource = "overflow_heal",
                            mode = "local_fallback",
                            tokensBefore = knownContextTokens,
                            windowLimit = loopModelWindowTokens,
                            clearedInteractionAnchor = apiFlavor == ApiFlavor.INTERACTIONS,
                            healAttempt = autoCompressedRetries,
                            healMaxAttempts = maxAutoCompressRetries,
                            triggerDetail = "$triggerDetail（第 $autoCompressedRetries 级直接剥离旧图片并本地换锚）",
                            summaryMarkdown = fallbackMemory
                        )
                    }
                    currentLiveSession = healedSession
                    chatSession.saveSession(healedSession)
                    state = state.copy(
                        chatSessions = state.chatSessions.map { if (it.id == healedSession.id) healedSession else it }
                    )
                    currentChatRequest = buildPivotRequest(
                        base = currentChatRequest,
                        designMemory = healedSession.designMemoryContext,
                        toolRecords = if (isFirstTier) allExecutedToolRecords else allExecutedToolRecords.takeLast(6),
                        errorMessage = actualResult.errorMessage,
                        keepRecentHistoryCount = if (isFirstTier && apiFlavor != ApiFlavor.INTERACTIONS) 2 else 0,
                        stripFunctionResults = !isFirstTier
                    )
                    knownContextTokens = InteractionsInputSanitizer.estimateInputTokens(currentChatRequest)
                    continue
                }
            }

            val result = actualResult
            lastResult = result

            // 用服务端真实返回的 Token 用量校准上下文水位；网关未返回 usage 时平滑回退至本地增量估算
            if (result.isSuccess) {
                val serverTokens = (result.totalTokens ?: result.promptTokens)?.toLong()
                knownContextTokens = if (serverTokens != null && serverTokens > 0L) {
                    serverTokens
                } else {
                    knownContextTokens + InteractionsInputSanitizer.estimateRoundDeltaTokens(currentChatRequest)
                }
            }

            // 沉淀本轮思考过程，保证多轮交互后完整呈现
            val resolvedThoughtText = result.thoughtText?.ifBlank { null } ?: currentStreamingThoughtThisRound.ifBlank { null }
            if (resolvedThoughtText != null) {
                val labeledThought = if (currentRound <= 1) resolvedThoughtText else "[第 $currentRound 轮思考]\n$resolvedThoughtText"
                previousRoundsThoughts.add(labeledThought)
                upsertTimelineThinkingStep(timelineSteps, currentRound, resolvedThoughtText, isComplete = true)
                liveAssistantMsg = liveAssistantMsg.copy(
                    thought = previousRoundsThoughts.joinToString("\n\n---\n\n"),
                    timelineSteps = timelineSteps.toList()
                )
            } else if (completeAllTimelineThinkingSteps(timelineSteps)) {
                liveAssistantMsg = liveAssistantMsg.copy(timelineSteps = timelineSteps.toList())
            }

            if (!result.isSuccess) {
                // 遵循规范：异常统一在会话气泡内通过 ChatErrorActionCard 呈现，绝不弹 Toast 烦扰用户，中断工具循环
                break
            }

            val activeInteractionId = result.interactionId ?: currentChatRequest.previousInteractionId
            val detectedCalls = if (result.functionCalls.isNotEmpty()) {
                result.functionCalls
            } else {
                toolDispatcher.extractFunctionCallRecords(result.rawResponseJson, result.text)
            }

            if (activeInteractionId != null && detectedCalls.isNotEmpty()) {
                persistSnapshot(
                    interactionId = activeInteractionId,
                    roundIdx = currentRound,
                    pendingCalls = detectedCalls,
                    currentRoundRecords = emptyList(),
                    accumulatedRecords = allExecutedToolRecords.toList()
                )
            }

            val executedToolRecords = if (detectedCalls.isNotEmpty()) {
                state = state.copy(streamingAiThought = "🛠️ 正在执行系统工具...")
                try {
                    executeDetectedAiTools(result.rawResponseJson, result.text, detectedCalls) { remaining, executedSoFar ->
                        if (state.pendingAiResumeStatus != null) {
                            state = state.copy(pendingAiResumeStatus = null)
                        }
                        persistSnapshot(
                            interactionId = activeInteractionId,
                            roundIdx = currentRound,
                            pendingCalls = remaining,
                            currentRoundRecords = executedSoFar,
                            accumulatedRecords = allExecutedToolRecords + executedSoFar
                        )
                    }
                } finally {
                    state = state.copy(streamingAiThought = "")
                }
            } else emptyList()

            val toolStartIdx = allExecutedToolRecords.size
            allExecutedToolRecords.addAll(executedToolRecords)
            if (executedToolRecords.isNotEmpty()) {
                appendTimelineToolCallSteps(timelineSteps, executedToolRecords, toolStartIdx)
            }

            // 实时将当前执行完毕的工具卡片同步刷新至正在展示的消息实体中
            liveAssistantMsg = liveAssistantMsg.copy(
                toolCalls = allExecutedToolRecords.toList(),
                timelineSteps = timelineSteps.toList()
            )
            currentLiveSession = currentLiveSession.copy(
                messages = currentLiveSession.messages.map { if (it.id == liveMsgId) liveAssistantMsg else it }
            )
            state = state.copy(
                chatSessions = state.chatSessions.map { if (it.id == currentLiveSession.id) currentLiveSession else it }
            )
            chatSession.saveSession(currentLiveSession)

            // 如果没有工具调用，跳出循环（模型已完成工具决策，收口输出文本）
            if (executedToolRecords.isEmpty()) {
                break
            }

            // 若用户在问询弹窗中明确选择了「结束任务」或问询被取消，立即物理阻断多轮工具循环，绝不继续自动往后执行
            val isUserTerminated = executedToolRecords.any { rec ->
                rec.toolName in setOf("ask_user_question", "ask_user_choice", "ask_user_confirmation") &&
                    (rec.rawOutput?.contains("\"user_terminated\"") == true ||
                        rec.rawOutput?.contains("\"user_cancelled_or_timeout\"") == true ||
                        rec.rawOutput?.contains("\"user_cancelled\"") == true)
            }
            if (isUserTerminated) {
                AppLogger.i("AiAgentDelegate", "🛑 用户在问询弹窗中选择结束任务或取消，已物理中止多轮工具循环")
                break
            }

            // 到达当前最大轮次上限时，弹窗询问用户是否追加继续
            if (round >= maxToolRounds) {
                state = state.copy(
                    showMaxToolRoundsContinueDialog = true,
                    currentToolLoopRound = round,
                    maxToolLoopRoundLimit = maxToolRounds
                )
                val deferred = CompletableDeferred<Boolean>()
                toolLoopContinueDeferred = deferred
                val shouldContinue = try {
                    deferred.await()
                } finally {
                    toolLoopContinueDeferred = null
                    state = state.copy(showMaxToolRoundsContinueDialog = false)
                }
                if (shouldContinue) {
                    maxToolRounds += toolRoundStep
                    withContext(Dispatchers.Main) {
                        Toast.show("已继续追加 $toolRoundStep 轮推理...", ToastType.INFO)
                    }
                } else {
                    break
                }
            }

            // 纯化反哺：对齐 Google Gemini 官方 Function Calling Turnaround 契约
            val functionResponses = AiAgentToolFeedback.buildFunctionResponses(executedToolRecords)

            val modelFunctionCalls = executedToolRecords.map {
                GeminiFunctionCallRecord(
                    name = it.toolName,
                    argsJson = it.argumentsJson,
                    callId = it.callId
                )
            }

            val updatedHistory = AiAgentToolFeedback.appendToolRoundHistory(
                history = currentChatRequest.history,
                modelText = result.text,
                functionCalls = modelFunctionCalls,
                functionResponses = functionResponses
            )

            currentChatRequest = currentChatRequest.copy(
                history = updatedHistory,
                prompt = "",
                userPrompt = "",
                attachments = emptyList(),
                functionResults = functionResponses,
                previousInteractionId = activeInteractionId
            )
        }

        // 生图轮：补挂统一生图引擎产出的工具记录卡片
        if (isImageGenTurn) {
            val imgToolStartIdx = allExecutedToolRecords.size
            allExecutedToolRecords.addAll(imageGenTurnRecords)
            appendTimelineToolCallSteps(timelineSteps, imageGenTurnRecords, imgToolStartIdx)
        }
        val finalResult = if (isImageGenTurn) {
            GeminiChatResult(
                text = "",
                rawResponseJson = "",
                isSuccess = imageGenSuccess,
                errorMessage = imageGenErrorMessage,
                modelName = requestModel.modelName
            )
        } else {
            lastResult ?: GeminiChatResult(
                text = "（无响应结果）",
                rawResponseJson = "",
                isSuccess = false
            )
        }

        val directGeneratedImageUri = imageGenToolDiskPath
            ?: finalResult.generatedImageData?.let { persistGeneratedChatImage(it) }
        val generatedImgPath = directGeneratedImageUri ?: extractGeneratedImageUri(allExecutedToolRecords)
        if (generatedImgPath != null) {
            state.project?.projectId?.let { assetLibrary.loadAssetLibrary(it) }
        }

        val finalAssistantText = if (liveAssistantMsg.prompt.isNotBlank()) {
            liveAssistantMsg.prompt
        } else if (finalResult.text.isNotBlank()) {
            finalResult.text
        } else if (allExecutedToolRecords.isNotEmpty()) {
            ""
        } else if (generatedImgPath != null) {
            ""
        } else if (!finalResult.isSuccess) {
            ""
        } else {
            "（未收到有效文本内容）"
        }

        val finalThoughtText = if (previousRoundsThoughts.isNotEmpty()) {
            previousRoundsThoughts.joinToString("\n\n---\n\n")
        } else {
            finalResult.thoughtText ?: liveAssistantMsg.thought
        }

        val latestMsgInState = state.currentChatSession?.messages?.find { it.id == liveMsgId }
        if (!kotlinx.coroutines.currentCoroutineContext().isActive || latestMsgInState?.isCancelled == true) {
            clearPendingTurnSnapshot(projectId)
            return
        }

        completeAllTimelineThinkingSteps(timelineSteps)
        val assistantMsg = liveAssistantMsg.copy(
            prompt = finalAssistantText,
            variants = if (finalAssistantText.isNotBlank()) listOf(finalAssistantText) else emptyList(),
            activeVariantIndex = 0,
            thought = finalThoughtText,
            thoughtSignature = finalResult.thoughtSignature,
            interactionId = finalResult.interactionId ?: currentChatRequest.previousInteractionId,
            modelName = finalResult.modelName ?: requestModel.modelName,
            durationMs = finalResult.durationMs,
            promptTokens = finalResult.promptTokens,
            candidatesTokens = finalResult.candidatesTokens,
            totalTokens = finalResult.totalTokens,
            timestamp = getCurrentTimeMillis(),
            isError = !finalResult.isSuccess,
            errorMessage = if (!finalResult.isSuccess) finalResult.errorMessage ?: "服务调用异常" else null,
            isCancelled = false,
            toolCalls = allExecutedToolRecords,
            timelineSteps = timelineSteps.toList(),
            generatedImageUri = generatedImgPath
        )

        val finalizedSession = currentLiveSession.copy(
            messages = currentLiveSession.messages.map { if (it.id == liveMsgId) assistantMsg else it },
            latestInteractionId = finalResult.interactionId ?: currentChatRequest.previousInteractionId ?: currentLiveSession.latestInteractionId,
            updatedAt = getCurrentTimeMillis()
        )
        chatSession.saveSession(finalizedSession)
        clearPendingTurnSnapshot(projectId)
        state = state.copy(
            chatSessions = state.chatSessions.map { if (it.id == finalizedSession.id) finalizedSession else it },
            isAiChatSending = false,
            streamingAiText = "",
            streamingAiThought = ""
        )

        // 自动检查大模型是否发起了 apply_view_layout 工具调用并自动装配（静默缓存，用户点击气泡才弹窗）
        if (finalResult.isSuccess) {
            aiLayout.checkAndExecuteLayoutTool(finalResult.rawResponseJson, finalResult.text, autoPromptDialog = false)
        }
    }

    /**
     * 重新生成某条消息的回答。
     * 若传入的是 AI 消息，则针对其对应的提问重新生成，并将新结果存入该 AI 消息的 variants 列表中追加版本；
     * 若传入的是用户提问，则直接重新触发回答。
     */
    fun regenerateChatMessage(messageId: String) {
        AppLogger.d("AiAgent", "[重新生成] 重新生成对话消息: messageId=$messageId")
        val activeSession = state.currentChatSession ?: return
        val targetIndex = activeSession.messages.indexOfFirst { it.id == messageId }
        if (targetIndex < 0) return

        val (userMsg, modelMsg) = if (activeSession.messages[targetIndex].role == "model") {
            val prevUser = activeSession.messages.take(targetIndex).lastOrNull { it.role == "user" }
            prevUser to activeSession.messages[targetIndex]
        } else {
            val nextModel = activeSession.messages.drop(targetIndex + 1).firstOrNull { it.role == "model" }
            activeSession.messages[targetIndex] to nextModel
        }

        if (userMsg == null) {
            Toast.show("未找到对应的用户提问，无法重新生成", ToastType.INFO)
            return
        }

        val liveMsgId = modelMsg?.id ?: "msg_${getCurrentTimeMillis()}_assistant"
        var liveAssistantMsg = modelMsg?.copy(
            isError = false,
            errorMessage = null,
            isCancelled = false,
            thought = null,
            toolCalls = emptyList(),
            timelineSteps = emptyList()
        ) ?: VisualChatMessage(
            id = liveMsgId,
            role = "model",
            prompt = "",
            variants = emptyList(),
            activeVariantIndex = 0,
            timestamp = getCurrentTimeMillis()
        )

        var currentLiveSession = activeSession.copy(
            messages = if (modelMsg != null) {
                activeSession.messages.map { if (it.id == modelMsg.id) liveAssistantMsg else it }
            } else {
                activeSession.messages + liveAssistantMsg
            }
        )

        state = state.copy(
            chatSessions = state.chatSessions.map { if (it.id == currentLiveSession.id) currentLiveSession else it },
            isAiChatSending = true,
            streamingAiText = ""
        )

        activeChatJob = scope.launch(Dispatchers.Default) {
            val effectiveApiKey = configManager.loadKey("GEMINI_API_KEY") ?: configManager.loadGlobalGeminiKey() ?: ""
            if (effectiveApiKey.isBlank()) {
                withContext(Dispatchers.Main) {
                    Toast.show("未配置 Gemini API Key，无法发起真实网络请求", ToastType.ERROR)
                    state = state.copy(isAiChatSending = false)
                }
                return@launch
            }
            try {
                // ★ 核心保护：点击「重新生成」时，若存在该轮提问关联的 TurnCheckpoint，
                // 自动将页面配置、画布状态、素材库账本及物理图片增删改 100% 极速还原至提问前的干净状态！
                val existingCheckpoint = state.turnCheckpoints[userMsg.id]
                if (existingCheckpoint != null) {
                    restoreTurnCheckpoint(existingCheckpoint, showToast = false)
                } else {
                    val curProj = state.project
                    if (curProj != null) {
                        val fallbackCp = com.uiforge.ui.uistudio.model.TurnCheckpoint(
                            userMessageId = userMsg.id,
                            projectId = curProj.projectId,
                            projectSnapshot = curProj,
                            assetLibrarySnapshot = state.assetLibrary,
                            currentViewId = state.currentViewId,
                            openViewIds = state.openViewIds,
                            unloadedPageIds = state.unloadedPageIds
                        )
                        state = state.copy(
                            lastTurnCheckpoint = fallbackCp,
                            turnCheckpoints = state.turnCheckpoints + (userMsg.id to fallbackCp)
                        )
                    }
                }

                val apiFlavor = state.projectAgentConfig.apiFlavor
                val systemPrompt = state.projectAgentConfig.systemPrompt.ifBlank {
                    PromptManager.getUiStudioAgentPrompt()
                }
                val selectedModel = state.projectAgentConfig.modelName.ifBlank { AiModelRegistry.getDefaultModelId(AiModelRole.CHAT) }

                val chatAttachments = userMsg.inputImageUris.map { uri ->
                    GeminiChatAttachment(
                        name = uri.substringAfterLast("/"),
                        localUri = uri,
                        bytes = readLocalFileBytes(uri),
                        mimeType = if (uri.endsWith(".png", true)) "image/png" else "image/jpeg"
                    )
                }

                val historyItems = activeSession.messages.take(targetIndex).filter { !it.isCompressed && it.id != userMsg.id }.map { msg ->
                    GeminiChatHistoryItem(
                        role = msg.role,
                        text = AiAgentToolFeedback.buildHistoryItemText(msg)
                    )
                }

                val resolvedModel = AiModelRegistry.resolveOrFallback(selectedModel, fallbackRole = AiModelRole.CHAT)
                val requestModel = resolveChatRequestModel(resolvedModel, userMsg.prompt)
                val isImageGenTurn = ImageGenIntentDetector.isImageSpecialized(requestModel)

                val previousInteractionId = activeSession.messages
                    .take(targetIndex)
                    .lastOrNull { !it.interactionId.isNullOrBlank() }
                    ?.interactionId ?: activeSession.latestInteractionId

                // 智能判定激活的技能并注入工具与系统指令补丁（感知会话历史上下文，确保重新生成不丢失技能规范）
                val sessionContextText = buildString {
                    activeSession.messages.take(targetIndex + 1).forEach { appendLine(it.prompt) }
                }
                val triggeredSkills = UiStudioSkillManager.resolveActiveSkills(
                    prompt = sessionContextText,
                    attachedMentions = emptyList(),
                    mode = aiConfig.skillMode,
                    enabledSkillIds = aiConfig.enabledSkillIds
                )
                val skillPromptAddition = triggeredSkills.joinToString("\n\n") { it.effectiveInstructions }
                val effectiveSystemPrompt = if (skillPromptAddition.isNotBlank()) {
                    "$systemPrompt\n\n$skillPromptAddition".trim()
                } else {
                    systemPrompt
                }

                // 构建四层解耦的多层载荷：系统指令保持纯净静态，环境与前序设计记忆注入当前轮次用户提问载荷中
                val currentView = state.currentView
                val workspaceContextXml = if (currentView != null) {
                    "  <current_view name=\"${currentView.id}\" resolution=\"${currentView.width}x${currentView.height}\" block_count=\"${currentView.blocks.size}\" total_assets=\"${state.assetLibrary.items.size}\"/>"
                } else ""
                val assembledPayload = ChatPayloadAssembler.assemble(
                    baseSystemPrompt = effectiveSystemPrompt,
                    userRawText = userMsg.prompt,
                    workspaceContextXml = workspaceContextXml,
                    priorDesignMemoryXml = activeSession.designMemoryContext
                )

                val toolConfigs = UiStudioSkillManager.buildToolConfigs(triggeredSkills, enableGoogleSearch = true)
                val allowImageGenAuto = AppConfigStore.loadEffectiveKey(
                    "ALLOW_AI_IMAGE_GEN_AUTO_EXECUTION",
                    state.project?.projectId,
                    configManager
                )?.toBooleanStrictOrNull() ?: false
                currentTurnImageGenAuthorized = allowImageGenAuto || isImageGenTurn || ImageGenIntentDetector.isImageGenIntent(userMsg.prompt)

                val chatRequest = GeminiChatRequest(
                    apiKey = effectiveApiKey,
                    model = requestModel,
                    apiFlavor = apiFlavor,
                    prompt = assembledPayload.compositeUserPrompt,
                    systemInstruction = assembledPayload.pureSystemInstruction,
                    tools = if (isImageGenTurn) emptyList() else toolConfigs,
                    attachments = chatAttachments,
                    preferCloudUpload = true,
                    history = historyItems,
                    previousInteractionId = previousInteractionId,
                    generationConfig = GeminiGenerationConfig(
                        temperature = state.projectAgentConfig.temperature.toDouble(),
                        thinkingConfig = if (isImageGenTurn) null else state.projectAgentConfig.thinkingLevel.toGeminiThinkingConfig(requestModel)
                    )
                )

                val toolRoundStep = configManager.loadKey("AI_AGENT_MAX_TOOL_ROUNDS")?.toIntOrNull()?.coerceIn(5, 500) ?: 200
                var maxToolRounds = toolRoundStep
                var round = 0
                var currentChatRequest = chatRequest
                val allExecutedToolRecords = mutableListOf<ChatToolCallRecord>()
                var lastResult: GeminiChatResult? = null
                val previousRoundsThoughts = mutableListOf<String>()
                val timelineSteps = mutableListOf<ChatTimelineStep>()
                var imageGenTurnRecords: List<ChatToolCallRecord> = emptyList()
                var imageGenToolDiskPath: String? = null

                if (isImageGenTurn) {
                    val (synthResult, diskPath, records) = executeImageGenTurnViaUnifiedTool(requestModel, userMsg.prompt)
                    lastResult = synthResult
                    imageGenTurnRecords = records
                    imageGenToolDiskPath = diskPath
                    allExecutedToolRecords.addAll(records)
                    appendTimelineToolCallSteps(timelineSteps, records, 0)
                } else {
                    while (round < maxToolRounds) {
                        round++
                        val currentRound = round
                        var currentStreamingThoughtThisRound = ""

                        val actualResult = try {
                            chatEngine.executeChat(
                                request = currentChatRequest,
                                onChunk = { chunk ->
                                    val currentPrompt = liveAssistantMsg.prompt
                                    val updatedPrompt = if (currentRound <= 1) currentPrompt + chunk else currentPrompt + chunk
                                    val thinkingClosed = completeAllTimelineThinkingSteps(timelineSteps)
                                    liveAssistantMsg = liveAssistantMsg.copy(
                                        prompt = updatedPrompt,
                                        timelineSteps = if (thinkingClosed) timelineSteps.toList() else liveAssistantMsg.timelineSteps
                                    )
                                    currentLiveSession = currentLiveSession.copy(
                                        messages = currentLiveSession.messages.map { if (it.id == liveMsgId) liveAssistantMsg else it }
                                    )
                                    state = state.copy(
                                        chatSessions = state.chatSessions.map { if (it.id == currentLiveSession.id) currentLiveSession else it },
                                        streamingAiText = updatedPrompt
                                    )
                                },
                                onThought = { thought: String, _ ->
                                    if (thought.isNotBlank()) {
                                        currentStreamingThoughtThisRound = thought
                                        val fullThought = if (previousRoundsThoughts.isEmpty()) {
                                            thought
                                        } else {
                                            "${previousRoundsThoughts.joinToString("\n\n---\n\n")}\n\n---\n\n[第 $currentRound 轮思考]\n$thought"
                                        }
                                        upsertTimelineThinkingStep(timelineSteps, currentRound, thought, isComplete = false)
                                        liveAssistantMsg = liveAssistantMsg.copy(
                                            thought = fullThought,
                                            timelineSteps = timelineSteps.toList()
                                        )
                                        currentLiveSession = currentLiveSession.copy(
                                            messages = currentLiveSession.messages.map { if (it.id == liveMsgId) liveAssistantMsg else it }
                                        )
                                        state = state.copy(
                                            chatSessions = state.chatSessions.map { if (it.id == currentLiveSession.id) currentLiveSession else it },
                                            streamingAiThought = thought
                                        )
                                    }
                                },
                                onRawTraffic = { direction, rawUrl, body ->
                                    scope.launch(Dispatchers.Default) {
                                        val isReq = direction == TrafficDirection.REQ
                                        val stageTag = if (currentRound <= 1 && isReq) {
                                            "第 1 轮 (重新生成) · 意图输入"
                                        } else if (isReq) {
                                            "第 $currentRound 轮 (重新生成) · 工具结果反哺"
                                        } else {
                                            "第 $currentRound 轮 (重新生成) · 模型推理与工具决策"
                                        }
                                        val summary = TrafficSummaryExtractor.extractSummary(direction.name, body)
                                        val record = TrafficRecord(
                                            seq = 0,
                                            direction = direction,
                                            timestamp = getCurrentTimeMillis(),
                                            url = SecretRedactor.redactUrl(rawUrl),
                                            model = requestModel.modelName,
                                            body = body,
                                            roundIndex = currentRound,
                                            stageTag = stageTag,
                                            summary = summary
                                        )
                                        trafficStore.append(record, trafficScopeId, activeSession.id)
                                    }
                                }
                            )
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            AppLogger.e("AiAgentDelegate", "重新生成调用异常", e)
                            GeminiChatResult(
                                text = "",
                                rawResponseJson = e.message ?: "",
                                isSuccess = false,
                                errorMessage = e.message?.ifBlank { null } ?: "${e::class.simpleName ?: "Exception"}: 网络通信异常"
                            )
                        } finally {
                            state = state.copy(streamingAiText = "", streamingAiThought = "")
                        }

                        // 【过期自愈机制】：若首轮遭遇云端交互 ID 失效/过期，自动打包本地历史重试
                        val result = if (currentRound == 1 && !actualResult.isSuccess && isInteractionExpiredOrNotFound(actualResult.errorMessage, actualResult.rawResponseJson, currentChatRequest.previousInteractionId)) {
                            AppLogger.w("AiAgentDelegate", "🔄 [重新生成] 检测到云端 previous_interaction_id (${currentChatRequest.previousInteractionId}) 已失效或过期，正在自动打包本地历史重试...")
                            state = state.copy(
                                streamingAiThought = "🔄 检测到云端交互节点已过期，正在自动打包本地历史会话无缝续接...",
                                streamingAiText = ""
                            )
                            val contextXmlBuilder = StringBuilder()
                            if (historyItems.isNotEmpty()) {
                                contextXmlBuilder.append("<conversation_history>\n")
                                historyItems.takeLast(10).forEach { item ->
                                    val roleTag = if (item.role == "user") "user" else "assistant"
                                    val cleanText = item.text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                                    contextXmlBuilder.append("  <$roleTag>${cleanText.take(1500)}</$roleTag>\n")
                                }
                                contextXmlBuilder.append("</conversation_history>\n\n")
                            }
                            val fallbackPrompt = contextXmlBuilder.toString() + currentChatRequest.prompt
                            currentChatRequest = currentChatRequest.copy(
                                previousInteractionId = null,
                                prompt = fallbackPrompt
                            )
                            try {
                                chatEngine.executeChat(
                                    request = currentChatRequest,
                                    onChunk = { chunk ->
                                        val current = if (state.streamingAiText.startsWith("🔄")) "" else state.streamingAiText
                                        val updatedPrompt = current + chunk
                                        state = state.copy(streamingAiText = updatedPrompt)
                                    },
                                    onThought = { thought: String, _ ->
                                        if (thought.isNotBlank()) {
                                            currentStreamingThoughtThisRound = thought
                                            upsertTimelineThinkingStep(timelineSteps, currentRound, thought, isComplete = false)
                                            liveAssistantMsg = liveAssistantMsg.copy(
                                                thought = thought,
                                                timelineSteps = timelineSteps.toList()
                                            )
                                            currentLiveSession = currentLiveSession.copy(
                                                messages = currentLiveSession.messages.map { if (it.id == liveMsgId) liveAssistantMsg else it }
                                            )
                                            state = state.copy(
                                                chatSessions = state.chatSessions.map { if (it.id == currentLiveSession.id) currentLiveSession else it },
                                                streamingAiThought = thought
                                            )
                                        }
                                    },
                                    onRawTraffic = { direction, rawUrl, body ->
                                        scope.launch(Dispatchers.Default) {
                                            val record = TrafficRecord(
                                                seq = 0,
                                                direction = direction,
                                                timestamp = getCurrentTimeMillis(),
                                                url = SecretRedactor.redactUrl(rawUrl),
                                                model = requestModel.modelName,
                                                body = body,
                                                stageTag = "第 1 轮 (重新生成自愈重试)",
                                                summary = "[自愈重试] 模型: ${requestModel.displayName}"
                                            )
                                            trafficStore.append(record, trafficScopeId, activeSession.id)
                                        }
                                    }
                                )
                            } catch (e: Exception) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                GeminiChatResult(text = "", rawResponseJson = e.message ?: "", isSuccess = false, errorMessage = e.message)
                            }
                        } else {
                            actualResult
                        }

                        lastResult = result

                        val resolvedThoughtText = result.thoughtText?.ifBlank { null } ?: currentStreamingThoughtThisRound.ifBlank { null }
                        if (resolvedThoughtText != null) {
                            val labeledThought = if (currentRound <= 1) resolvedThoughtText else "[第 $currentRound 轮思考]\n$resolvedThoughtText"
                            previousRoundsThoughts.add(labeledThought)
                            upsertTimelineThinkingStep(timelineSteps, currentRound, resolvedThoughtText, isComplete = true)
                            liveAssistantMsg = liveAssistantMsg.copy(
                                thought = previousRoundsThoughts.joinToString("\n\n---\n\n"),
                                timelineSteps = timelineSteps.toList()
                            )
                        } else if (completeAllTimelineThinkingSteps(timelineSteps)) {
                            liveAssistantMsg = liveAssistantMsg.copy(timelineSteps = timelineSteps.toList())
                        }

                        if (!result.isSuccess) {
                            break
                        }

                        val executedToolRecords = if (result.isSuccess) {
                            state = state.copy(streamingAiThought = "🛠️ 正在执行系统工具...")
                            try {
                                executeDetectedAiTools(result.rawResponseJson, result.text, result.functionCalls)
                            } finally {
                                state = state.copy(streamingAiThought = "")
                            }
                        } else emptyList()

                        val toolStartIdx = allExecutedToolRecords.size
                        allExecutedToolRecords.addAll(executedToolRecords)
                        if (executedToolRecords.isNotEmpty()) {
                            appendTimelineToolCallSteps(timelineSteps, executedToolRecords, toolStartIdx)
                        }

                        liveAssistantMsg = liveAssistantMsg.copy(
                            toolCalls = allExecutedToolRecords.toList(),
                            timelineSteps = timelineSteps.toList()
                        )
                        currentLiveSession = currentLiveSession.copy(
                            messages = currentLiveSession.messages.map { if (it.id == liveMsgId) liveAssistantMsg else it }
                        )
                        state = state.copy(
                            chatSessions = state.chatSessions.map { if (it.id == currentLiveSession.id) currentLiveSession else it }
                        )

                        if (executedToolRecords.isEmpty()) {
                            break
                        }

                        val isUserTerminated = executedToolRecords.any { rec ->
                            rec.toolName in setOf("ask_user_question", "ask_user_choice", "ask_user_confirmation") &&
                                (rec.rawOutput?.contains("\"user_terminated\"") == true ||
                                    rec.rawOutput?.contains("\"user_cancelled_or_timeout\"") == true ||
                                    rec.rawOutput?.contains("\"user_cancelled\"") == true)
                        }
                        if (isUserTerminated) {
                            AppLogger.i("AiAgentDelegate", "🛑 [重新生成] 用户在问询弹窗中选择结束任务或取消，已物理中止多轮工具循环")
                            break
                        }

                        val functionResponses = AiAgentToolFeedback.buildFunctionResponses(executedToolRecords)

                        val modelFunctionCalls = executedToolRecords.map {
                            GeminiFunctionCallRecord(
                                name = it.toolName,
                                argsJson = it.argumentsJson,
                                callId = it.callId
                            )
                        }

                        val updatedHistory = AiAgentToolFeedback.appendToolRoundHistory(
                            history = currentChatRequest.history,
                            modelText = result.text,
                            functionCalls = modelFunctionCalls,
                            functionResponses = functionResponses
                        )

                        currentChatRequest = currentChatRequest.copy(
                            history = updatedHistory,
                            prompt = "",
                            userPrompt = "",
                            attachments = emptyList(),
                            functionResults = functionResponses,
                            previousInteractionId = result.interactionId ?: currentChatRequest.previousInteractionId
                        )
                    }
                }

                val directGeneratedImageUri = imageGenToolDiskPath
                    ?: lastResult?.generatedImageData?.let { persistGeneratedChatImage(it) }
                val generatedImgPath = directGeneratedImageUri ?: extractGeneratedImageUri(allExecutedToolRecords)
                if (generatedImgPath != null) {
                    state.project?.projectId?.let { assetLibrary.loadAssetLibrary(it) }
                }

                val result = lastResult ?: GeminiChatResult(text = "", rawResponseJson = "", isSuccess = false, errorMessage = "未收到有效响应")
                val finalResultText = if (result.text.isNotBlank()) {
                    result.text
                } else if (allExecutedToolRecords.isNotEmpty()) {
                    "" // 工具执行状态由卡片呈现，不拼接机械废话
                } else if (generatedImgPath != null) {
                    "" // 图像已成功生成并挂载卡片，保持界面纯净
                } else if (!result.isSuccess) {
                    "" // 遵循零污染铁律：异常统一由 errorMessage 与 ChatErrorActionCard 呈现，绝不向 prompt 注入机械错误文本
                } else {
                    "（未收到有效文本内容）"
                }

                // 核心铁律：仅在重新生成成功且有非空正文时，才向 variants 追加新版本；
                // 若生成失败或未产出正文，绝不追加空白版本污染多版本树！
                val currentValidVariants = modelMsg?.variants?.filter { it.isNotBlank() } ?: emptyList()
                val newVariants = if (result.isSuccess && finalResultText.isNotBlank()) {
                    val baseList = if (currentValidVariants.isEmpty() && modelMsg != null && modelMsg.prompt.isNotBlank()) {
                        listOf(modelMsg.prompt)
                    } else {
                        currentValidVariants
                    }
                    baseList + finalResultText
                } else {
                    if (currentValidVariants.isNotEmpty()) currentValidVariants else if (modelMsg != null && modelMsg.prompt.isNotBlank()) listOf(modelMsg.prompt) else emptyList()
                }
                val activeIdx = if (newVariants.isNotEmpty()) newVariants.lastIndex else 0

                completeAllTimelineThinkingSteps(timelineSteps)
                val finalModelMsg = liveAssistantMsg.copy(
                    prompt = if (finalResultText.isNotBlank()) finalResultText else liveAssistantMsg.prompt,
                    variants = newVariants,
                    activeVariantIndex = activeIdx,
                    thought = liveAssistantMsg.thought ?: result.thoughtText,
                    thoughtSignature = result.thoughtSignature,
                    interactionId = result.interactionId ?: liveAssistantMsg.interactionId,
                    modelName = result.modelName ?: requestModel.modelName,
                    durationMs = result.durationMs,
                    promptTokens = result.promptTokens,
                    candidatesTokens = result.candidatesTokens,
                    totalTokens = result.totalTokens,
                    timestamp = getCurrentTimeMillis(),
                    isError = !result.isSuccess,
                    errorMessage = if (!result.isSuccess) result.errorMessage else null,
                    isCancelled = false,
                    toolCalls = allExecutedToolRecords.toList(),
                    timelineSteps = timelineSteps.toList(),
                    generatedImageUri = generatedImgPath ?: modelMsg?.generatedImageUri
                )

                val finalMessages = activeSession.messages.map { if (it.id == liveMsgId) finalModelMsg else it }
                val updatedSession = activeSession.copy(
                    messages = finalMessages,
                    latestInteractionId = result.interactionId ?: activeSession.latestInteractionId,
                    updatedAt = getCurrentTimeMillis()
                )
                val updatedSessions = state.chatSessions.map { if (it.id == updatedSession.id) updatedSession else it }
                state = state.copy(chatSessions = updatedSessions, isAiChatSending = false)
                chatSession.saveSession(updatedSession)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    AppLogger.i("AiAgentDelegate", "重新生成已由用户主动中止")
                    val cancelledMsg = liveAssistantMsg.copy(
                        isCancelled = true,
                        isError = false,
                        errorMessage = null
                    )
                    val updatedMessages = activeSession.messages.map { if (it.id == liveMsgId) cancelledMsg else it }
                    val updatedSession = activeSession.copy(messages = updatedMessages, updatedAt = getCurrentTimeMillis())
                    val updatedSessions = state.chatSessions.map { if (it.id == updatedSession.id) updatedSession else it }
                    state = state.copy(chatSessions = updatedSessions, isAiChatSending = false)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                        chatSession.saveSession(updatedSession)
                    }
                } else {
                    AppLogger.e("AiAgentDelegate", "重新生成失败", e)
                    val errorMsg = liveAssistantMsg.copy(
                        isError = true,
                        errorMessage = e.message ?: "未知异常",
                        isCancelled = false
                    )
                    val updatedMessages = activeSession.messages.map { if (it.id == liveMsgId) errorMsg else it }
                    val updatedSession = activeSession.copy(messages = updatedMessages, updatedAt = getCurrentTimeMillis())
                    val updatedSessions = state.chatSessions.map { if (it.id == updatedSession.id) updatedSession else it }
                    state = state.copy(chatSessions = updatedSessions, isAiChatSending = false)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                        chatSession.saveSession(updatedSession)
                    }
                }
            } finally {
                activeChatJob = null
                state = state.copy(streamingAiText = "", streamingAiThought = "")
            }
        }
    }

    /**
     * 统一构建上下文压缩换锚后的续接请求：切断旧云端节点 ID、清空图片载荷并注入设计记忆与工具进度
     */
    private fun buildPivotRequest(
        base: GeminiChatRequest,
        designMemory: String?,
        toolRecords: List<ChatToolCallRecord>,
        errorMessage: String?,
        keepRecentHistoryCount: Int = 0,
        stripFunctionResults: Boolean = false
    ): GeminiChatRequest {
        val pivotPrompt = AiAgentToolFeedback.buildPivotContinuationPrompt(
            designMemory = designMemory,
            toolRecords = toolRecords,
            errorMessage = errorMessage
        )
        val trimmedHistory = if (keepRecentHistoryCount <= 0) {
            emptyList()
        } else {
            base.history.takeLast(keepRecentHistoryCount).map { item ->
                item.copy(
                    attachments = emptyList(),
                    functionResults = item.functionResults.map { it.copy(images = emptyList()) }
                )
            }
        }
        val cleanedFunctionResults = if (stripFunctionResults) {
            emptyList()
        } else {
            base.functionResults.map { it.copy(images = emptyList()) }
        }
        return base.copy(
            previousInteractionId = null,
            history = trimmedHistory,
            prompt = pivotPrompt,
            userPrompt = pivotPrompt,
            attachments = emptyList(),
            functionResults = cleanedFunctionResults
        )
    }

    /**
     * 判断是否为云端 Interaction 节点已失效、过期或被淘汰（404 / expired / not found）
     */
    private fun isInteractionExpiredOrNotFound(
        errorMessage: String?,
        rawResponseJson: String?,
        previousInteractionId: String?
    ): Boolean {
        if (previousInteractionId.isNullOrBlank()) return false
        val combined = "${errorMessage ?: ""} ${rawResponseJson ?: ""}".lowercase()
        return combined.contains("404") ||
                combined.contains("not_found") ||
                combined.contains("not found") ||
                combined.contains("expired") ||
                combined.contains("interaction does not exist") ||
                (combined.contains("invalid_argument") && combined.contains("interaction"))
    }

    /**
     * 使用指定或当前对话模型对聊天输入文案进行结构化润色优化
     */
    suspend fun optimizeChatInputPrompt(
        rawText: String,
        selectedModel: AiModelInfo,
        optimizeModelOverride: String?,
        apiFlavor: com.uiforge.model.app.ApiFlavor
    ): String? {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return null
        val effectiveApiKey = configManager.loadKey("GEMINI_API_KEY") ?: configManager.loadGlobalGeminiKey() ?: ""
        if (effectiveApiKey.isBlank()) {
            Toast.show("请先在设置中配置 Gemini API 密钥", ToastType.INFO)
            return null
        }
        val targetModel = if (!optimizeModelOverride.isNullOrBlank()) {
            AiModelRegistry.resolveOrFallback(optimizeModelOverride, fallbackRole = AiModelRole.CHAT)
        } else {
            selectedModel
        }
        val systemPrompt = """
            You are an expert UI/UX prompt engineer. Refine and optimize the user's draft prompt so that it is clearer, better structured, and more actionable for an AI design assistant.
            Rules:
            1. Preserve the user's original intent, language (Chinese/English), and any `@` mention tags (e.g., `@[...]`, `@name`) verbatim.
            2. Output ONLY the optimized prompt text directly, without explanations, prefixes, or markdown code fences.
        """.trimIndent()
        val request = GeminiChatRequest(
            model = targetModel,
            userPrompt = trimmed,
            apiKey = effectiveApiKey,
            systemInstruction = systemPrompt,
            apiFlavor = apiFlavor,
            generationConfig = GeminiGenerationConfig(temperature = 0.4)
        )
        return withContext(Dispatchers.Default) {
            val result = chatEngine.executeText(request)
            if (!result.isSuccess) {
                throw IllegalStateException(result.errorMessage ?: "AI 优化请求失败")
            }
            result.text.trim().ifBlank { null }
        }
    }

    private companion object {
        private val activeResumeProjects = mutableSetOf<String>()
        private val activeResumeMutex = Mutex()
    }
}
