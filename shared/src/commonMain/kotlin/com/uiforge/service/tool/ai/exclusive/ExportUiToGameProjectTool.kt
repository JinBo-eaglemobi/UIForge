package com.uiforge.service.tool.ai.exclusive

import com.uiforge.model.export.UIExportConfig
import com.uiforge.service.game.createGameScaffoldBridge
import com.uiforge.service.mcp.McpUiActionPipeline
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * AI 专属工具：编排调用现有 `GameUiExportService` 执行纯静态 UI 导出（不篡改游戏业务源码）。
 */
class ExportUiToGameProjectTool : ToolDefinition {

    override val name: String = "export_ui_to_game_project"

    override val description: String =
        "将当前活跃 UI Studio 工程的指定视图（或当前打开视图）通过既有 GameUiExportService 导出为纯静态 UI 配置、图集与 export_manifest.json。"

    override val timeoutMs: Long = 180_000L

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
            putJsonObject("pageId") {
                put("type", "string")
                put("description", "可选：待导出的 UI 视图 pageId；省略时导出当前打开的活跃视图。")
            }
        }
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val vm = McpUiActionPipeline.getActiveUiStudioViewModel()
            ?: return ToolResult.error("当前无活跃 UI Studio 工程实例，无法执行 UI 导出。")
        val project = vm.state.project
            ?: return ToolResult.error("当前 UI Studio 未打开任何项目。")

        val projectPath = GameToolPathResolver.resolve(arguments["projectPath"]?.jsonPrimitive?.contentOrNull)
            ?: return ToolResult.error("未绑定目标游戏工程路径：请先在 UI 工程中绑定 gameProjectPath，或传入 projectPath 参数。")

        val targetPageId = arguments["pageId"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: vm.state.currentView?.id
        val targetPage = project.studioPages.firstOrNull { it.id == targetPageId }
            ?: vm.state.currentView
            ?: project.studioPages.firstOrNull()
            ?: return ToolResult.error("未找到可导出的 UI 视图页面。")

        val bridge = createGameScaffoldBridge()
        if (!bridge.isGameProjectActivated(projectPath)) {
            return ToolResult.error("目标游戏工程尚未激活初始化（缺少激活产物）: $projectPath。请先调用 init_or_bind_game_project 完成首次激活与绑定。")
        }

        val exportConfig = project.exportConfig ?: UIExportConfig()
        val logs = mutableListOf<String>()
        onProgress?.invoke(0.15f, "正在导出视图 '${targetPage.displayName}'...")
        val result = bridge.exportCurrentPageToGame(
            gameRootDirPath = projectPath,
            page = targetPage,
            assetLibrary = vm.state.assetLibrary,
            allPages = project.studioPages,
            viewFolders = project.studioViewFolders,
            exportConfig = exportConfig,
            onLog = { line ->
                logs.add(line)
                onProgress?.invoke(0.6f, line)
            }
        )

        val tail = logs.takeLast(30).joinToString("\n")
        return result.fold(
            onSuccess = {
                onProgress?.invoke(1.0f, "UI 静态导出完成")
                ToolResult.success("UI 静态导出成功：视图 '${targetPage.displayName}' (${targetPage.id}) -> $projectPath\n$tail".trim())
            },
            onFailure = { err ->
                ToolResult.error("UI 静态导出失败: ${err.message ?: err::class.simpleName}\n$tail".trim())
            }
        )
    }
}
