package com.uiforge.service.tool.mcp

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolHub
import com.uiforge.service.tool.mcp.exclusive.*
import com.uiforge.service.tool.shared.*
import com.uiforge.service.game.createEmbeddedBrowserControlBridge
import com.uiforge.service.tool.browser.buildBrowserMcpTools

/**
 * MCP 专属工具注册中心
 *
 * 聚合全量供 MCP 协议客户端调用的业务工具（包含 34 个跨通道共享工具、10 个 MCP 专属人机与 UI 自动化工具，
 * 以及 DiscoverToolsTool 统一被动发现元工具），并向全局 [ToolHub] 注册本源。
 *
 * 【架构红线】
 * 本文件属于 MCP 通道层，严禁任何形式反向 import [com.uiforge.service.tool.ai.*]，
 * 彻底杜绝 MCP 与 AI 专属域的跨域耦合。
 */
object McpToolRegistry {

    private val _tools = MutableStateFlow<List<ToolDefinition>>(emptyList())
    val tools: StateFlow<List<ToolDefinition>> = _tools.asStateFlow()

    /** 供底层活跃服务监听 tools/list_changed 通知的回调 */
    var onToolsChangedListener: (() -> Unit)? = null

    init {
        registerBuiltinTools()
        // 向中立聚合中心登记 MCP 领域数据源
        ToolHub.registerSource("mcp") { _tools.value }
    }

    private fun registerBuiltinTools() {
        val builtin = listOf(
            // 元工具：统一工具发现
            DiscoverToolsTool(),

            // 模板与工程管理共享工具
            ListTemplatesTool(),
            GetTemplateTool(),
            CreateTemplateTool(),
            SaveProjectTool(),
            AddBlockTool(),
            UpdateBlockTool(),
            MoveBlockTool(),
            DeleteBlockTool(),
            ImportAssetSheetPipelineTool(),
            ManageAssetLibraryTool(),
            ManageBitmapFontTool(),
            GetAssetsTool(),

            // 视图排版与数据诊断共享工具
            EditViewLayoutTool(),
            DiagnoseViewDataTool(),

            // 图像生成与资产处理共享工具
            GenerateImageTool(),
            QueryImageJobTool(),
            RemoveBackgroundTool(),
            BakeNinePatchTool(),
            ProcessImageSkiaTool(),
            ExecuteScriptTool(),

            // 离屏渲染与视觉比对共享工具
            ComposePageScreenshotTool(),
            CompareWithReferenceTool(),
            CaptureUiSnapshotTool(),

            // 会话通信与运行感知共享工具
            ListChatSessionsTool(),
            GetTrafficRecordTool(),
            GetRuntimeStatusTool(),
            GetPerformanceMetricsTool(),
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

            // MCP 专属：人机交互与决策确认工具 (4 个)
            AskUserConfirmationTool(),
            AskUserChoiceTool(),
            AskUserQuestionTool(),
            NotifyUserTool(),

            // MCP 专属：桌面 UI 自动化驱动与路线图感知工具 (5 个)
            GetUiRoadmapTool(),
            ClickUiNodeTool(),
            SetUiInputTextTool(),
            GetSemanticTreeTool(),
            SetProjectGeneratingStatusTool()
        )

        // 仅在桌面端 (JVM) 平台且内核支持时注册 13 个浏览器运行态受控 MCP 工具（严格平台门禁）
        val browserTools = if (createEmbeddedBrowserControlBridge().isPlatformSupported()) {
            buildBrowserMcpTools()
        } else {
            emptyList()
        }

        _tools.value = builtin + browserTools
    }

    fun registerTool(tool: ToolDefinition) {
        if (_tools.value.none { it.name == tool.name }) {
            _tools.value = _tools.value + tool
            onToolsChangedListener?.invoke()
        }
    }

    fun registerTools(newTools: List<ToolDefinition>) {
        val existingNames = _tools.value.map { it.name }.toSet()
        val toAdd = newTools.filter { it.name !in existingNames }
        if (toAdd.isNotEmpty()) {
            _tools.value = _tools.value + toAdd
            onToolsChangedListener?.invoke()
        }
    }

    fun findTool(name: String): ToolDefinition? =
        _tools.value.firstOrNull { it.name == name }
}
