package com.uiforge.service.tool.ai.exclusive

import com.uiforge.service.game.GameRuntimeLogBuffer
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * AI 专属工具：分级检索游戏工程构建日志、UI 导出日志与 Web 预览控制台运行日志。
 */
class GetGameRuntimeLogsTool : ToolDefinition {

    override val name: String = "get_game_runtime_logs"

    override val description: String =
        "按级别（ALL/INFO/WARN/ERROR）、来源（ALL/BUILD/PREVIEW/SYSTEM）、关键词与条数上限回捞游戏工程构建与预览运行日志，用于报错定位与自愈排障。"

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = true,
        idempotentHint = true
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("level") {
                put("type", "string")
                put("description", "可选：日志级别过滤，ALL / INFO / WARN / ERROR，默认 ALL。")
            }
            putJsonObject("source") {
                put("type", "string")
                put("description", "可选：日志来源过滤，ALL / BUILD / PREVIEW / SYSTEM，默认 ALL。")
            }
            putJsonObject("keyword") {
                put("type", "string")
                put("description", "可选：大小写不敏感的关键词过滤。")
            }
            putJsonObject("limit") {
                put("type", "integer")
                put("description", "可选：返回最新条数上限（1~300，默认 100）。")
            }
        }
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val level = arguments["level"]?.jsonPrimitive?.contentOrNull ?: "ALL"
        val source = arguments["source"]?.jsonPrimitive?.contentOrNull ?: "ALL"
        val keyword = arguments["keyword"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val limit = arguments["limit"]?.jsonPrimitive?.intOrNull ?: 100

        val logs = GameRuntimeLogBuffer.query(
            level = level,
            source = source,
            keyword = keyword,
            limit = limit
        )

        val payload = buildJsonObject {
            put("count", logs.size)
            put("level", level.uppercase())
            put("source", source.uppercase())
            put("entries", JsonArray(logs.map { entry ->
                buildJsonObject {
                    put("timestampMs", entry.timestampMs)
                    put("level", entry.level)
                    put("source", entry.source)
                    put("message", entry.message)
                    put("projectPath", entry.projectPath)
                }
            }))
        }
        return ToolResult.success(payload.toString())
    }
}
