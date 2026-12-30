package com.uiforge.service.tool.ai.exclusive

import com.uiforge.service.game.createGameScaffoldBridge
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * AI 专属工具：安全写入或局部精确编辑目标游戏工程源码/配置文件。
 */
class WriteGameProjectFileTool : ToolDefinition {

    override val name: String = "write_game_project_file"

    override val description: String =
        "安全写入（mode='write'）或局部精确替换编辑（mode='edit'）目标游戏工程内的文本文件。优先使用 edit 做增量修改；禁止路径穿越、二进制覆盖，禁止修改 .git/node_modules、编译产物（build/、dist/、out/、*.min.js、*.min.css、*.js.map、*.css.map）及依赖库/清单（libs/、vendor/、bower_components/、*.d.ts、package.json 与锁文件）。如需更新编译产物请修改源码后调用 export_ui_to_game_project 或 build_game_project。"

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
            putJsonObject("relativePath") {
                put("type", "string")
                put("description", "必填：相对于游戏工程根目录的文件路径，例如 'game/src/views/MainView.ts'。")
            }
            putJsonObject("mode") {
                put("type", "string")
                put("description", "必填：写入模式，'edit'（局部精确替换，推荐）或 'write'（新建或整文件写入）。")
            }
            putJsonObject("content") {
                put("type", "string")
                put("description", "mode='write' 时填入完整文件内容。")
            }
            putJsonObject("oldText") {
                put("type", "string")
                put("description", "mode='edit' 时必填：待替换的精确原文片段。")
            }
            putJsonObject("newText") {
                put("type", "string")
                put("description", "mode='edit' 时必填：替换后的新文本片段。")
            }
            putJsonObject("replaceAll") {
                put("type", "boolean")
                put("description", "可选：mode='edit' 时是否替换全部匹配项，默认 false。")
            }
        }
        put("required", buildJsonArray {
            add(JsonPrimitive("relativePath"))
            add(JsonPrimitive("mode"))
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val relativePath = arguments["relativePath"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val mode = arguments["mode"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (relativePath.isEmpty() || mode.isEmpty()) {
            return ToolResult.error("缺少必填参数 relativePath 或 mode。")
        }
        val projectPath = GameToolPathResolver.resolve(arguments["projectPath"]?.jsonPrimitive?.contentOrNull)
            ?: return ToolResult.error("未找到目标游戏工程路径：请在参数中传入 projectPath，或先在 UI 工程中绑定 gameProjectPath。")
        val content = arguments["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val oldText = arguments["oldText"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val newText = arguments["newText"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val replaceAll = arguments["replaceAll"]?.jsonPrimitive?.booleanOrNull ?: false

        onProgress?.invoke(0.4f, "正在${if (mode.equals("edit", true)) "编辑" else "写入"} $relativePath...")
        val bridge = createGameScaffoldBridge()
        return bridge.writeGameProjectFile(
            gameRootDirPath = projectPath,
            relativePath = relativePath,
            mode = mode,
            content = content,
            oldText = oldText,
            newText = newText,
            replaceAll = replaceAll
        ).fold(
            onSuccess = { msg ->
                onProgress?.invoke(1.0f, msg)
                ToolResult.success(msg)
            },
            onFailure = { err ->
                ToolResult.error("写入游戏工程文件失败: ${err.message ?: err::class.simpleName}")
            }
        )
    }
}
