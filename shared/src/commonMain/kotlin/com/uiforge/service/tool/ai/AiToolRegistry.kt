package com.uiforge.service.tool.ai

import kotlinx.serialization.json.*
import com.uiforge.service.ai.GeminiToolConfig
import com.uiforge.service.game.createEmbeddedBrowserControlBridge
import com.uiforge.service.game.createEmbeddedPreviewBridge
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolExposurePolicy
import com.uiforge.service.tool.ToolGatePolicyEvaluator
import com.uiforge.service.tool.ToolHub
import com.uiforge.service.tool.ai.exclusive.*
import com.uiforge.service.tool.browser.buildBrowserMcpTools
import com.uiforge.service.tool.shared.*

/**
 * AI 专属工具注册中心
 *
 * 聚合全量可供 AI 智能体调用的业务工具（包含跨通道共享工具与 AI 专属工具），
 * 负责依据 [ToolExposurePolicy] 实施核心分级暴露，并将工具定义转化为 Gemini 官方 Function Calling 声明。
 *
 * 【架构红线】
 * 1. 彻底废除全量字典暴露函数 (buildFullGeminiTools)，彻底消除工具列表膨胀引发的模型幻觉与上下文浪费；
 * 2. 严禁反向 import [com.uiforge.service.tool.mcp.*]，AI 域工具与 MCP 域工具物理隔离。
 */
object AiToolRegistry {

    /** AI 专属基础与被动发现工具集合 */
    val builtinAiTools: List<ToolDefinition> = listOf(
        DiscoverToolsTool(),
        GetCurrentTimeTool(),
        CalculateGeometryTool(),
        WebFetchTool(),
        ReadProjectFileTool(),
        ListAssetsTool(),
        SearchSkillsTool(),
        ReadSkillSpecTool(),
        // 游戏工程源码读写、导出、编译与日志回捞工具（通过 discover_tools 按需发现）
        ListGameProjectFilesTool(),
        ReadGameProjectFileTool(),
        WriteGameProjectFileTool(),
        ExportUiToGameProjectTool(),
        BuildGameProjectTool(),
        GetGameRuntimeLogsTool()
    )

    init {
        // 向全局工具中枢注册 AI 工具源
        ToolHub.registerSource("ai") { getAllAvailableTools() }
    }

    /**
     * 获取全部供 AI 调用的可用工具集（过滤掉禁止暴露给 AI 的内部工具）
     */
    fun getAllAvailableTools(): List<ToolDefinition> {
        val sharedTools = listOf(
            // 模板与图元编辑共享工具
            CreateTemplateTool(),
            GetTemplateTool(),
            ListTemplatesTool(),
            SaveProjectTool(),
            AddBlockTool(),
            UpdateBlockTool(),
            MoveBlockTool(),
            DeleteBlockTool(),
            ImportAssetSheetPipelineTool(),
            ManageAssetLibraryTool(),
            ManageBitmapFontTool(),
            GetAssetsTool(),

            // 图像生成与处理共享工具
            GenerateImageTool(),
            QueryImageJobTool(),
            RemoveBackgroundTool(),
            BakeNinePatchTool(),
            ProcessImageSkiaTool(),
            ExecuteScriptTool(),
            SaveImageToAssetLibraryTool(),

            // 离屏渲染与视觉比对共享工具
            ComposePageScreenshotTool(),
            CompareWithReferenceTool(),
            CaptureUiSnapshotTool(),

            // 会话通信与运行状态感知共享工具
            ListChatSessionsTool(),
            GetTrafficRecordTool(),
            GetRuntimeStatusTool(),
            CheckEnvTool(),
            GetJobStatusTool(),
            CancelJobTool(),

            // 提示词资产管理共享工具
            ListPromptsTool(),
            GetPromptTool(),
            SavePromptTool(),
            ResetPromptTool(),
            ListMattingPresetsTool(),
            InvokeAiTextTool(),

            // 交互问询与桌面通知共享工具
            AskUserQuestionTool(),
            AskUserChoiceTool(),
            AskUserConfirmationTool(),
            NotifyUserTool(),

            // 万能视图排版共享工具
            EditViewLayoutTool(),

            // 视图数据异常诊断工具
            DiagnoseViewDataTool()
        ).filter { it.name !in ToolExposurePolicy.EXCLUDED_AI_TOOL_NAMES }

        // 当内置浏览器环境未下载安装（isKernelReady() == false）时，不向内置 AI 注册和提供任何 browser_* 工具
        val browserTools = if (
            createEmbeddedBrowserControlBridge().isPlatformSupported() &&
            createEmbeddedPreviewBridge().isKernelReady()
        ) {
            buildBrowserMcpTools().filter { it.name !in ToolExposurePolicy.EXCLUDED_AI_TOOL_NAMES }
        } else {
            emptyList()
        }

        val builtinNames = builtinAiTools.map { it.name }.toSet()
        val uniqueSharedTools = sharedTools.filter { it.name !in builtinNames }
        val existingNames = builtinNames + uniqueSharedTools.map { it.name }.toSet()
        val uniqueBrowserTools = browserTools.filter { it.name !in existingNames }
        return builtinAiTools + uniqueSharedTools + uniqueBrowserTools
    }

    /**
     * 根据工具名称查找对应实现（仅限 AI 可用工具池，物理阻断跨界执行 MCP 专属工具）
     */
    fun findTool(name: String): ToolDefinition? =
        getAllAvailableTools().firstOrNull { it.name == name }

    /**
     * 将 [ToolDefinition] 转化为 Gemini 官方标准的 FunctionDeclaration JSON 对象
     */
    fun toGeminiFunctionDeclaration(tool: ToolDefinition, presetImageModel: String? = null): JsonObject {
        val effectivePreset = presetImageModel
        val finalSchema = if (tool.name == "generate_image") {
            patchImageGenSchema(tool.inputSchema, effectivePreset)
        } else {
            tool.inputSchema
        }
        return buildJsonObject {
            put("name", tool.name)
            put("description", tool.description)
            put("parameters", finalSchema)
        }
    }

    /**
     * 针对生图类工具，根据默认生图模型预设动态调整 inputSchema 的 modelName 参数
     */
    private fun patchImageGenSchema(originalSchema: JsonObject, presetModel: String?): JsonObject {
        val originalProps = originalSchema["properties"]?.jsonObject ?: return originalSchema
        val modelProp = originalProps["modelName"]?.jsonObject ?: return originalSchema

        val newModelProp = buildJsonObject {
            modelProp.forEach { (k, v) -> put(k, v) }
            if (!presetModel.isNullOrBlank()) {
                put("description", "Preset image generation model locked by system: $presetModel. Must use this model.")
                put("enum", buildJsonArray { add(presetModel) })
            } else {
                val specializedModels = com.uiforge.model.ai.AiModelResolver.resolveModels()
                    .filter { it.group == com.uiforge.model.ai.AiModelGroup.IMAGE_SPECIALIZED }
                    .map { it.model.modelName }
                if (specializedModels.isNotEmpty()) {
                    put("description", "Optional image generation model. Default: ${specializedModels.first()}. Available: ${specializedModels.joinToString(", ")}")
                    put("enum", buildJsonArray { specializedModels.forEach { add(it) } })
                }
            }
        }

        val newProps = buildJsonObject {
            originalProps.forEach { (k, v) ->
                if (k == "modelName") put(k, newModelProp) else put(k, v)
            }
        }

        return buildJsonObject {
            originalSchema.forEach { (k, v) ->
                if (k == "properties") put(k, newProps) else put(k, v)
            }
        }
    }

    /**
     * UI Studio 默认下发的精炼核心工具与元工具集（严格遵循 ToolExposurePolicy 核心清单）
     * 过滤一切噪声工具，仅下发系统核心交互工具与 DiscoverToolsTool 元工具。
     */
    suspend fun buildStudioCoreGeminiTools(
        enableGoogleSearch: Boolean = true,
        presetImageModel: String? = null,
        extraExplicitToolNames: Set<String> = emptySet(),
        activeChatModel: String? = null,
        activeImageModel: String? = presetImageModel
    ): List<GeminiToolConfig> {
        ToolGatePolicyEvaluator.ensureLoaded()
        val effectiveImageModel = activeImageModel ?: presetImageModel
        val blockedTools = ToolGatePolicyEvaluator.evaluateBlockedTools(
            activeChatModel = activeChatModel,
            activeImageModel = effectiveImageModel
        ).keys
        val allTools = getAllAvailableTools()
        val filteredTools = allTools.filter { tool ->
            ToolExposurePolicy.isExposedWithExtra(tool.name, extraExplicitToolNames, blockedTools)
        }
        val declarations = filteredTools.map { toGeminiFunctionDeclaration(it, presetImageModel) }

        val configs = mutableListOf<GeminiToolConfig>()
        configs.add(
            GeminiToolConfig(
                functionDeclarations = declarations,
                googleSearch = if (enableGoogleSearch) buildJsonObject {} else null
            )
        )
        return configs
    }
}
