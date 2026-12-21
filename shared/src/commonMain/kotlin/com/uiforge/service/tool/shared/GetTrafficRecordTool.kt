package com.uiforge.service.tool.shared

import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolContent
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult

import kotlinx.serialization.json.*
import com.uiforge.manager.SessionTrafficStore
import com.uiforge.utils.GlobalAppEnv
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.looseJson

/**
 * 原始网络通信报文归档查询工具
 */
class GetTrafficRecordTool(
    private val storage: LocalFileStorage = LocalFileStorage()
) : ToolDefinition {

    override val name: String = "get_traffic_record"

    override val description: String =
        "Query archived raw HTTP request/response traffic records by scopeId and sessionId, optionally filtered by sequence number."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = true,
        idempotentHint = true
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("scopeId", buildJsonObject {
                put("type", "string")
                put("description", "Required: Scope or project/block ID.")
            })
            put("sessionId", buildJsonObject {
                put("type", "string")
                put("description", "Required: Target session ID.")
            })
            put("seq", buildJsonObject {
                put("type", "integer")
                put("description", "Optional: Sequence number to filter a specific request/response pair.")
            })
        })
        put("required", buildJsonArray {
            add("scopeId")
            add("sessionId")
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val scopeId = arguments["scopeId"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult.error("参数 'scopeId' 不能为空")
        val sessionId = arguments["sessionId"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult.error("参数 'sessionId' 不能为空")
        val targetSeq = arguments["seq"]?.jsonPrimitive?.intOrNull

        onProgress?.invoke(0.3f, "正在从本地磁盘分流读取通信报文...")
        val candidateKey = scopeId.removePrefix("uistudio_").trim().replace(" ", "_")
        val shouldTryProject = candidateKey.isNotBlank() && (
            scopeId.startsWith("uistudio_") ||
                GlobalAppEnv.getCustomProjectDir(candidateKey) != null
        )
        val records = if (shouldTryProject) {
            val projectStore = SessionTrafficStore(
                storage = storage,
                customRootDir = "templates/$candidateKey/sessions"
            )
            val projectRecords = projectStore.listRecords(scopeId, sessionId)
            if (projectRecords.isNotEmpty()) {
                projectRecords
            } else {
                SessionTrafficStore(storage).listRecords(scopeId, sessionId)
            }
        } else {
            SessionTrafficStore(storage).listRecords(scopeId, sessionId)
        }

        val filtered = if (targetSeq != null) {
            records.filter { it.seq == targetSeq }
        } else {
            records
        }

        onProgress?.invoke(0.8f, "正在序列化报文数据 (${filtered.size} 条)...")
        val jsonArray = buildJsonArray {
            filtered.forEach { r ->
                add(looseJson.encodeToJsonElement(r))
            }
        }

        onProgress?.invoke(1.0f, "通信报文查询就绪")
        return ToolResult.text(jsonArray.toString())
    }
}

