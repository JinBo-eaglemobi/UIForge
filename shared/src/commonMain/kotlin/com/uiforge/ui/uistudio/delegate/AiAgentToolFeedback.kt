package com.uiforge.ui.uistudio.delegate

import com.uiforge.model.chat.ChatToolCallRecord
import com.uiforge.model.chat.VisualChatMessage
import com.uiforge.service.ai.GeminiChatHistoryItem
import com.uiforge.service.ai.GeminiFunctionCallRecord
import com.uiforge.service.ai.GeminiFunctionImage
import com.uiforge.service.ai.GeminiFunctionResponse
import com.uiforge.service.tool.ToolContent
import com.uiforge.service.tool.ToolResult
import com.uiforge.service.tool.ai.AiToolRegistry
import com.uiforge.utils.AppLogger
import com.uiforge.utils.ImageDownscaler
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * AI 智能体工具反馈子域：承载 viewName 注入判定、execute_script 后置完整性校验，
 * 以及本轮工具执行记录到模型回传轮（FunctionResponse 与历史项）的装配。
 */
object AiAgentToolFeedback {

    /** schema 顶层未声明 viewName、但执行链仍读取顶层 viewName 作为兜底目标视图的工具：保持注入旧行为，待其 schema 补齐声明后移除 */
    val VIEW_NAME_INJECTION_EXCEPTIONS: Set<String> = setOf("edit_view_layout")

    /** 仅向 schema 顶层声明了 viewName 的工具（及例外集合）注入当前视图名，避免向无关工具塞入未声明参数 */
    fun acceptsViewNameInjection(toolName: String): Boolean {
        if (toolName in VIEW_NAME_INJECTION_EXCEPTIONS) return true
        val properties = (AiToolRegistry.findTool(toolName)?.inputSchema?.get("properties")) as? JsonObject
        return properties?.containsKey("viewName") == true
    }

    /**
     * execute_script 执行后的工程文件完整性校验：脚本可能绕过官方工具直接改写素材文件，
     * 此处只做「可检测 + 自愈 + 回传模型警示」而不硬拦截；校验自身的任何异常都不得影响工具结果与主流程
     */
    suspend fun withScriptIntegrityCheck(toolName: String, result: ToolResult, assetLibrary: AssetLibraryDelegate): ToolResult {
        if (toolName != "execute_script") return result
        val repaired = try {
            assetLibrary.revalidateAssetHashes("execute_script").repaired
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w("AiAgentDelegate", "execute_script 后置素材完整性校验失败，已跳过", e)
            0
        }
        if (repaired <= 0) return result
        return result.copy(
            content = result.content + ToolContent.Text(
                "[系统警告] 检测到脚本执行期间 $repaired 个素材文件被外部改写，已自动重算哈希并迁移页面引用。" +
                    "请勿使用脚本直接改写工程文件，应使用 save_image_to_asset_library / edit_view_layout 等官方工具。"
            )
        )
    }

    /**
     * 把本轮工具执行记录映射为模型回传轮的 FunctionResponse（主循环 / 断点恢复 / 重新生成三路共用）
     *
     * 失败项统一包成 {"error": <JSON 字符串>}；工具产出的缩略图解码为图片载荷随结果内联，
     * 单次调用（即单次模型请求）内全部响应的图片合计不超过 [imageBudget] 张，超出部分丢弃。
     */
    fun buildFunctionResponses(
        records: List<ChatToolCallRecord>,
        imageBudget: Int = 6
    ): List<GeminiFunctionResponse> {
        var remainingImageBudget = imageBudget.coerceAtLeast(0)
        return records.map { rec ->
            val raw = rec.rawOutput?.ifBlank { null } ?: rec.resultSummary ?: "{}"
            val finalRespJson = if (rec.isSuccess) {
                raw
            } else {
                "{\"error\":${Json.encodeToString(raw)}}"
            }
            val images = mutableListOf<GeminiFunctionImage>()
            for (uri in rec.modelImageUris) {
                if (remainingImageBudget <= 0) break
                // decodeDataUri 返回 Pair(mimeType, base64Data)，first 为 MIME 类型、second 为 Base64 数据，切勿写反解构顺序
                val (previewMime, previewBase64) = ImageDownscaler.decodeDataUri(uri) ?: continue
                if (previewBase64.isBlank()) continue
                images.add(GeminiFunctionImage(base64Data = previewBase64, mimeType = previewMime))
                remainingImageBudget--
            }
            GeminiFunctionResponse(
                name = rec.toolName,
                callId = rec.callId,
                responseJson = finalRespJson,
                images = images
            )
        }
    }

    /**
     * 追加本轮「model + user(functionResults)」历史项
     *
     * 视觉上下文窗口：每次模型请求只携带最近一轮（即当前轮）的工具图片。既有历史项只清空 functionResults 的 images
     * （text / responseJson / callId 一律不变）；本轮图片仅由 GeminiChatRequest.functionResults 携带，history 副本不存 images，
     * 否则 GenerateContent 回放 history 后再追加 functionResults 时同一批图片会被发送两次。
     */
    fun appendToolRoundHistory(
        history: List<GeminiChatHistoryItem>,
        modelText: String,
        functionCalls: List<GeminiFunctionCallRecord>,
        functionResponses: List<GeminiFunctionResponse>
    ): List<GeminiChatHistoryItem> {
        val windowed = history.map { item ->
            item.copy(functionResults = item.functionResults.map { it.copy(images = emptyList()) })
        }
        return windowed + listOf(
            GeminiChatHistoryItem(
                role = "model",
                text = modelText,
                functionCalls = functionCalls
            ),
            GeminiChatHistoryItem(
                role = "user",
                text = "",
                functionResults = functionResponses.map { it.copy(images = emptyList()) }
            )
        )
    }

    private val CONTINUE_EXECUTION_COMMANDS: Set<String> = setOf(
        "继续", "继续执行", "接着做", "接着执行", "从断点继续", "continue", "resume", "continue execution"
    )

    /**
     * 判断用户输入是否为「从断点继续执行」意图的短指令
     */
    fun isContinueExecutionIntent(userText: String): Boolean {
        return userText.trim().lowercase() in CONTINUE_EXECUTION_COMMANDS
    }

    /**
     * 构建历史项文本：基础文本为 msg.effectiveText；
     * 若角色为 model 且属于异常中断/取消/仅有工具无正文，则在基础文本后追加中断摘要 XML
     */
    fun buildHistoryItemText(msg: VisualChatMessage): String {
        val baseText = msg.effectiveText
        val needsSummary = msg.role == "model" && (
            msg.isError || msg.isCancelled || (msg.toolCalls.isNotEmpty() && baseText.isBlank())
        )
        if (!needsSummary) return baseText

        val status = if (msg.isCancelled) "cancelled" else "interrupted_with_error"
        val recentCalls = msg.toolCalls.takeLast(12)
        val sb = StringBuilder()
        sb.append("<interrupted_turn_summary status=\"$status\">\n")
        if (recentCalls.isNotEmpty()) {
            sb.append("  <tool_calls>\n")
            for (call in recentCalls) {
                val callStatus = if (call.isSuccess) "success" else "failed"
                val summary = call.resultSummary?.take(160).orEmpty()
                sb.append("    <tool name=\"${call.toolName}\" status=\"$callStatus\">$summary</tool>\n")
            }
            sb.append("  </tool_calls>\n")
        }
        msg.errorMessage?.take(200)?.let { err ->
            sb.append("  <error_message>$err</error_message>\n")
        }
        sb.append("</interrupted_turn_summary>")

        return if (baseText.isBlank()) {
            sb.toString()
        } else {
            "$baseText\n\n$sb"
        }
    }

    /**
     * 输出 <resume_context> XML 块，含已完成/失败工具记录、中断原因、挂起待执行工具（若有），以及强制约束指令
     */
    fun buildResumeContextBlock(
        toolRecords: List<ChatToolCallRecord>,
        errorMessage: String?,
        pendingCalls: List<GeminiFunctionCallRecord> = emptyList()
    ): String {
        val sb = StringBuilder()
        sb.append("<resume_context>\n")
        sb.append("  <instruction>上次执行在完成部分操作后意外中断。请先核对当前画布/工程最新状态，从断点继续执行，不要重复已完成的工作。</instruction>\n")
        if (!errorMessage.isNullOrBlank()) {
            sb.append("  <interruption_reason>${errorMessage.trim()}</interruption_reason>\n")
        }
        if (toolRecords.isNotEmpty()) {
            sb.append("  <executed_tools>\n")
            for (rec in toolRecords) {
                val status = if (rec.isSuccess) "success" else "failed"
                val summary = rec.resultSummary?.take(200).orEmpty()
                sb.append("    <tool name=\"${rec.toolName}\" status=\"$status\">$summary</tool>\n")
            }
            sb.append("  </executed_tools>\n")
        }
        if (pendingCalls.isNotEmpty()) {
            sb.append("  <pending_tools>\n")
            for (call in pendingCalls) {
                sb.append("    <tool name=\"${call.name}\">${call.argsJson}</tool>\n")
            }
            sb.append("  </pending_tools>\n")
        }
        sb.append("</resume_context>")
        return sb.toString()
    }

    /**
     * 构建上下文压缩与换锚提示词：集成设计记忆块、最近工具执行/错误恢复块及换锚提示
     */
    fun buildPivotContinuationPrompt(
        designMemory: String?,
        toolRecords: List<ChatToolCallRecord>,
        errorMessage: String?
    ): String {
        val sb = StringBuilder()

        if (!designMemory.isNullOrBlank()) {
            val trimmedMemory = designMemory.trim()
            if (trimmedMemory.contains("<design_memory>")) {
                sb.append(trimmedMemory)
            } else {
                sb.append("<design_memory>\n").append(trimmedMemory).append("\n</design_memory>")
            }
            sb.append("\n\n")
        }

        if (toolRecords.isNotEmpty() || !errorMessage.isNullOrBlank()) {
            val resumeBlock = buildResumeContextBlock(toolRecords.takeLast(12), errorMessage)
            sb.append(resumeBlock).append("\n\n")
        }

        sb.append("（系统提示：当前会话已自动完成上下文压缩与换锚，历史图片载荷已释放以防止超出 Token 上限。如需重新审视某张图片，请按需调用只读查询或截图工具。）")

        return sb.toString().trim()
    }
}
