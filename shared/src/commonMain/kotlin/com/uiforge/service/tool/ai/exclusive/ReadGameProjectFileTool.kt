package com.uiforge.service.tool.ai.exclusive

import com.uiforge.service.game.createGameScaffoldBridge
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * AI 专属工具：安全按行号切片读取绑定游戏工程内的源码或配置文件。
 */
class ReadGameProjectFileTool : ToolDefinition {

    override val name: String = "read_game_project_file"

    override val description: String =
        "安全读取外部目标游戏工程内指定相对路径的文本文件（支持 offset/limit 分段读取，严格禁止路径穿越与访问 .git/node_modules）。"

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = true,
        idempotentHint = true
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("projectPath") {
                put("type", "string")
                put("description", "可选：目标游戏工程绝对路径；省略时自动使用当前活跃 UI 工程绑定的 gameProjectPath。")
            }
            putJsonObject("relativePath") {
                put("type", "string")
                put("description", "必填：相对于游戏工程根目录的文件路径，例如 'game/src/Main.ts' 或 'forge-game.json'。")
            }
            putJsonObject("offset") {
                put("type", "integer")
                put("description", "可选：起始行号（从 1 开始，默认 1）。")
            }
            putJsonObject("limit") {
                put("type", "integer")
                put("description", "可选：最大读取行数（1~2000，默认 400）。")
            }
        }
        put("required", buildJsonArray { add(JsonPrimitive("relativePath")) })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val relativePath = arguments["relativePath"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (relativePath.isEmpty()) {
            return ToolResult.error("缺少必填参数 relativePath。")
        }
        val projectPath = GameToolPathResolver.resolve(arguments["projectPath"]?.jsonPrimitive?.contentOrNull)
            ?: return ToolResult.error("未找到目标游戏工程路径：请在参数中传入 projectPath，或先在 UI 工程中绑定 gameProjectPath。")
        val offset = arguments["offset"]?.jsonPrimitive?.intOrNull ?: 1
        val limit = arguments["limit"]?.jsonPrimitive?.intOrNull ?: 400

        onProgress?.invoke(0.3f, "正在读取 $relativePath...")
        val bridge = createGameScaffoldBridge()
        return bridge.readGameProjectFile(
            gameRootDirPath = projectPath,
            relativePath = relativePath,
            offset = offset,
            limit = limit
        ).fold(
            onSuccess = { text ->
                onProgress?.invoke(1.0f, "读取完成")
                ToolResult.success("=== $relativePath (offset=$offset, limit=$limit) ===\n$text")
            },
            onFailure = { err ->
                ToolResult.error("读取游戏工程文件失败: ${err.message ?: err::class.simpleName}")
            }
        )
    }
}
