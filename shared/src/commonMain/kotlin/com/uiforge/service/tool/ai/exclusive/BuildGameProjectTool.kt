package com.uiforge.service.tool.ai.exclusive

import com.uiforge.service.game.createGameScaffoldBridge
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * AI 专属工具：编排调用现有 `GameScaffoldService.compileGameSourceIfNeeded` 编译打包游戏工程。
 */
class BuildGameProjectTool : ToolDefinition {

    override val name: String = "build_game_project"

    override val description: String =
        "调用既有 GameScaffoldService 执行目标游戏工程源码依赖检查与增量编译打包，并返回编译结果与尾部日志（完整日志同步写入 GameRuntimeLogBuffer）。"

    override val timeoutMs: Long = 300_000L

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = false,
        destructiveHint = false
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("projectPath") {
                put("type", "string")
                put("description", "可选：目标游戏工程绝对路径；省略时自动使用当前活跃 UI 工程绑定的 gameProjectPath。")
            }
            putJsonObject("force") {
                put("type", "boolean")
                put("description", "可选：是否强制重新编译（忽略时间戳增量跳过），默认 false。")
            }
        }
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val projectPath = GameToolPathResolver.resolve(arguments["projectPath"]?.jsonPrimitive?.contentOrNull)
            ?: return ToolResult.error("未找到目标游戏工程路径：请在参数中传入 projectPath，或先在 UI 工程中绑定 gameProjectPath。")
        val force = arguments["force"]?.jsonPrimitive?.booleanOrNull ?: false

        val bridge = createGameScaffoldBridge()
        val logs = mutableListOf<String>()
        onProgress?.invoke(0.1f, "正在启动游戏工程编译...")
        val result = bridge.compileGameSourceIfNeeded(
            gameRootDirPath = projectPath,
            force = force,
            onLog = { line ->
                logs.add(line)
                onProgress?.invoke(0.5f, line)
            }
        )

        val tail = logs.takeLast(40).joinToString("\n")
        return result.fold(
            onSuccess = { didCompile ->
                val summary = if (didCompile) {
                    "游戏工程编译成功 ($projectPath)"
                } else {
                    "游戏工程源码无变化，已跳过重复编译 ($projectPath，如需强制重编请传 force=true)"
                }
                val payload = buildJsonObject {
                    put("projectPath", projectPath)
                    put("didCompile", didCompile)
                    put("logLines", logs.size)
                    put("summary", summary)
                    put("tailLogs", tail)
                }
                onProgress?.invoke(1.0f, summary)
                ToolResult.success(payload.toString())
            },
            onFailure = { err ->
                ToolResult.error("游戏工程编译失败: ${err.message ?: err::class.simpleName}\n$tail".trim())
            }
        )
    }
}
