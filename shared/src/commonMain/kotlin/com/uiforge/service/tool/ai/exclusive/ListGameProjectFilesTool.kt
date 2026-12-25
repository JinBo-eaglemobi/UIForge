package com.uiforge.service.tool.ai.exclusive

import com.uiforge.service.game.createGameScaffoldBridge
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
 * AI 专属工具：扫描绑定游戏工程的目录树与关键配置文件（自动排除 `.git` 与 `node_modules`）。
 */
class ListGameProjectFilesTool : ToolDefinition {

    override val name: String = "list_game_project_files"

    override val description: String =
        "扫描外部目标游戏工程目录结构（默认自动解析当前 UI 工程绑定的 gameProjectPath，排除 .git 与 node_modules）。"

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
            putJsonObject("subPath") {
                put("type", "string")
                put("description", "可选：相对工程根目录的子目录路径，例如 'game/src' 或 'src'。")
            }
            putJsonObject("maxDepth") {
                put("type", "integer")
                put("description", "可选：最大扫描深度（1~8，默认 4）。")
            }
            putJsonObject("maxEntries") {
                put("type", "integer")
                put("description", "可选：最大返回条目数（1~1000，默认 300）。")
            }
        }
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val projectPath = GameToolPathResolver.resolve(arguments["projectPath"]?.jsonPrimitive?.contentOrNull)
            ?: return ToolResult.error("未找到目标游戏工程路径：请在参数中传入 projectPath，或先在 UI 工程中绑定 gameProjectPath。")
        val subPath = arguments["subPath"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val maxDepth = arguments["maxDepth"]?.jsonPrimitive?.intOrNull ?: 4
        val maxEntries = arguments["maxEntries"]?.jsonPrimitive?.intOrNull ?: 300

        onProgress?.invoke(0.2f, "正在扫描游戏工程目录...")
        val bridge = createGameScaffoldBridge()
        return bridge.listGameProjectFiles(
            gameRootDirPath = projectPath,
            subPath = subPath,
            maxDepth = maxDepth,
            maxEntries = maxEntries
        ).fold(
            onSuccess = { entries ->
                val listText = if (entries.isEmpty()) {
                    "（目录为空）"
                } else {
                    entries.joinToString("\n") { entry ->
                        val prefix = if (entry.isDirectory) "[D]" else "[F]"
                        "$prefix ${entry.relativePath}"
                    }
                }
                val payload = buildJsonObject {
                    put("projectPath", projectPath)
                    put("subPath", subPath)
                    put("count", entries.size)
                    put("entries", JsonArray(entries.map { e ->
                        buildJsonObject {
                            put("name", e.name)
                            put("relativePath", e.relativePath)
                            put("isDirectory", e.isDirectory)
                        }
                    }))
                    put("summary", listText)
                }
                onProgress?.invoke(1.0f, "扫描完成（共 ${entries.size} 项）")
                ToolResult.success(payload.toString())
            },
            onFailure = { err ->
                ToolResult.error("扫描游戏工程目录失败: ${err.message ?: err::class.simpleName}")
            }
        )
    }
}
