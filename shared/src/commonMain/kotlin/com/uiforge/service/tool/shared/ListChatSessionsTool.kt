package com.uiforge.service.tool.shared

import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolContent
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult

import kotlinx.serialization.json.*
import com.uiforge.manager.SessionCacheManager
import com.uiforge.utils.LocalFileStorage

/**
 * 历史会话清单查询工具
 */
class ListChatSessionsTool(
    private val storage: LocalFileStorage = LocalFileStorage()
) : ToolDefinition {

    override val name: String = "list_chat_sessions"

    override val description: String =
        "List saved AI chat sessions under a given scopeId (block or project domain), returning session IDs, titles, timestamps, and message counts."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = true,
        idempotentHint = true
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("scopeId", buildJsonObject {
                put("type", "string")
                put("description", "Required: Target block ID or project scope ID (e.g. 'btn_spin' or 'New_UI_Project').")
            })
        })
        put("required", buildJsonArray { add("scopeId") })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val scopeId = arguments["scopeId"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult.error("参数 'scopeId' 不能为空")

        onProgress?.invoke(0.3f, "正在检索会话归档...")
        val candidateProjKey = scopeId.removePrefix("uistudio_").trim().replace(" ", "_")
        val projectSessionManager = SessionCacheManager(
            storage = storage,
            customRootDir = "templates/$candidateProjKey/sessions"
        )
        val projectSessions = projectSessionManager.listSessions(scopeId)
        val sessions = if (projectSessions.isNotEmpty()) {
            projectSessions
        } else {
            SessionCacheManager(storage).listSessions(scopeId)
        }

        onProgress?.invoke(0.8f, "正在组装会话摘要 (${sessions.size} 条)...")
        val jsonArray = buildJsonArray {
            sessions.forEach { s ->
                add(buildJsonObject {
                    put("id", s.id)
                    put("title", s.title)
                    put("scopeId", s.scopeId)
                    put("messageCount", s.messages.size)
                    put("createdAt", s.createdAt)
                    put("updatedAt", s.updatedAt)
                })
            }
        }

        onProgress?.invoke(1.0f, "会话列表查询就绪")
        return ToolResult.text(jsonArray.toString())
    }
}

