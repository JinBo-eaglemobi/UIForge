package com.uiforge.service.mcp

import com.uiforge.service.tool.ToolExposurePolicy
import com.uiforge.service.tool.mcp.McpToolRegistry

/**
 * MCP 通信指令类别分类枚举
 */
enum class McpCommandCategory(val displayName: String) {
    ALL("全部"),
    PROTOCOL("协议核心"),
    BROWSER("内置浏览器"),
    TEMPLATE("模板与架构"),
    ASSET("资产与生成"),
    INTERACTION("人机交互"),
    AI_PROMPT("AI与提示词"),
    RUNTIME("系统与感知"),
    UI_ACTION("前端真实UI驱动")
}

/**
 * MCP 指令/工具结构化展示条目
 */
data class McpCommandEntry(
    val name: String,
    val category: McpCommandCategory,
    val description: String,
    val isTool: Boolean = true,
    val isCoreExposed: Boolean = false
)

/**
 * MCP 通信指令与业务工具说明字典
 * 支持连接 [McpToolRegistry] 动态响应并获取所有实时生效的工具，
 * 供调试监控界面与帮助手册实时展示每次交互的操作含义与业务意图。
 */
object McpCommandDictionary {

    /** 协议级基础交互指令映射 */
    private val protocolCommands: Map<String, String> = mapOf(
        "initialize" to "客户端初次建立连接，协商协议版本 (2024-11-05) 与客户端能力 (Capabilities)",
        "notifications/initialized" to "客户端确认协议握手完成，正式进入通信就绪状态",
        "tools/list" to "客户端查询当前服务器注册开放的所有可用 MCP 业务工具清单及参数 Schema",
        "ping" to "连通性轻量心跳探测",
        "disconnect" to "管理员手动终止该客户端的会话连接"
    )

    /** 业务工具的高质感中文简注兜底（若工具自身的 description 包含详细 schema 说明，可优先融合） */
    private val toolShortNotes: Map<String, String> = mapOf(
        "discover_tools" to "【统一工具发现】被动按需检索或分类浏览全部可用的业务工具定义与参数契约",
        "create_template" to "在工程库中新建一个 UI 模板工程，初始化画布基准尺寸 (宽/高) 与根容器图元",
        "get_template" to "获取指定模板的完整 ProjectState 架构树（包含所有页面、图元坐标、属性及资源路径）",
        "list_templates" to "列出本地工程库中的所有 UI 模板及其创建时间、页面规模与基础元数据",
        "update_block" to "精确修改指定图元的属性配置、显示文本、生图提示词 (Prompt) 或组件类型",
        "move_block" to "调整指定图元的相对层级关系（置顶、置底、上移、下移）或改变其局部相对矩形 (Bounds)",
        "delete_block" to "从工程当前页面的层级树中安全移除指定的图元节点",
        "bake_nine_patch" to "对图元资产执行九宫格拉伸安全区烘焙，保证大屏缩放时边缘与圆角不发生形变",
        "remove_background" to "调用本地离线 Python AI 引擎 (rembg) 对指定图像执行高精度透明抠图去背",
        "compare_with_reference" to "将实机页面截图与原始设计参考图执行逐像素对齐与网格差异比对分析",
        "compose_page_screenshot" to "通过 Skia 引擎离屏渲染拼装整页所有图元，生成高清晰度的完整全景预览截图",
        "capture_ui_snapshot" to "执行应用程序界面原生快照截图，获取当前软件界面的视觉呈现（支持整窗与局部组件）",
        "check_env" to "诊断本地运行环境（Python, rembg, pillow 依赖自检与版本状态）",
        "list_chat_sessions" to "读取指定图元的多轮视觉微调设计历史会话记录与思维链状态",
        "get_traffic_record" to "读取大模型推理时上行发送的 Prompt 文本与下行返回的原始通信报文",
        "ask_user_confirmation" to "【安全门禁】向桌面操作者弹出拟真二元确认弹窗，等待用户显式授权或拒绝",
        "ask_user_choice" to "【决策单选】向桌面操作者弹出带有圆角微卡片选项的决策弹窗，等待用户做出一项选择",
        "notify_user" to "【轻量通知】向桌面端全局分发浮动 Toast 气泡或系统通知，向用户汇报当前进展",
        "invoke_ai_text" to "【大模型文本直调】直接调用 Gemini 大语言模型生成结构化文本、分析代码或翻译",
        "list_prompts" to "【提示词资产】列出应用内置的所有高质量提示词模板元数据及其类别",
        "get_prompt" to "【提示词读取】读取指定系统内置或用户自定义的高阶提示词模板内容",
        "save_prompt" to "【提示词保存】持久化保存用户微调或全新编写的高级提示词模板",
        "reset_prompt" to "【提示词重置】将指定的提示词恢复为出厂官方初始版本",
        "list_matting_presets" to "【抠图预设】列出高质量透明抠图与材质风格预设清单",
        "get_runtime_status" to "【系统感知】感知当前桌面端运行状态（内存、活跃模板、MCP 节点、窗口尺寸）",
        "get_performance_metrics" to "【性能感知】读取应用帧率、内存与渲染性能指标",
        "get_job_status" to "【任务监控】查询后台异步任务执行进度与状态",
        "cancel_job" to "【任务控制】取消正在执行中的后台异步任务",
        "save_project" to "【工程持久化】保存当前项目模板工程状态到磁盘",
        "add_block" to "【图元新增】在指定父节点下新增 UI 图元块",
        "import_asset_sheet_pipeline" to "【图集导入】自动切片导入图集并完成资产入库",
        "manage_asset_library" to "【素材库管理】查询、移动、重命名或删除素材库资产",
        "manage_bitmap_font" to "【位图字体】管理位图字体文件与字符映射配置",
        "get_assets" to "【资产读取】获取项目关联的素材资源列表与元数据",
        "edit_view_layout" to "【排版编辑】批量调整视图内图元布局属性与约束",
        "diagnose_view_data" to "【数据诊断】检查视图数据绑定、资源引用与潜在异常",
        "generate_image" to "【AI 生图】调用多模态模型生成游戏 UI 图像资产",
        "query_image_job" to "【生图任务】查询异步 AI 生图任务状态与输出路径",
        "process_image_skia" to "【图像处理】基于 Skia 离线执行裁剪、缩放、滤镜等图像变换",
        "execute_script" to "【脚本执行】执行受控自动化处理脚本",
        "ask_user_question" to "【自由提问】向桌面操作者弹出带自由输入的交互问题卡片",
        "get_ui_roadmap" to "【UI 路由图】获取应用当前可交互页面与界面导航拓扑",
        "click_ui_node" to "【UI 驱动】按节点 ID 触发界面真实点击交互",
        "set_ui_input_text" to "【UI 驱动】向指定输入节点写入文本内容",
        "get_semantic_tree" to "【语义树】获取当前界面完整的可访问语义节点树与坐标",
        "set_project_generating_status" to "【状态标记】设置工程大厅中项目的生成中状态标记",
        "browser_status" to "【内置浏览器】查询活跃浏览器状态、URL、CDP 端口与缓冲统计",
        "browser_navigate" to "【内置浏览器】执行 URL 跳转、刷新、忽略缓存重载、前进/后退",
        "browser_eval_js" to "【内置浏览器】在页面上下文中无限制执行任意 JavaScript（支持 Promise）",
        "browser_send_cdp" to "【内置浏览器】零限制直通任意 Chromium 146 原生 CDP 协议指令",
        "browser_snapshot" to "【内置浏览器】采集页面 DOM 与可交互节点精简快照（含选择器与坐标）",
        "browser_interact" to "【内置浏览器】执行点击、双击、悬停、输入、按键、滚动与拖拽",
        "browser_screenshot" to "【内置浏览器】截取整页、可视区或指定选择器元素图像（落盘或 Base64）",
        "browser_get_console" to "【内置浏览器】读取全量环形缓冲的 Console 日志（支持过滤与清空）",
        "browser_get_network" to "【内置浏览器】读取全量环形缓冲的网络请求/响应列表与单条详情",
        "browser_storage" to "【内置浏览器】无限制读写 localStorage / sessionStorage / Cookies",
        "browser_performance" to "【内置浏览器】采集实时 FPS、JS Heap 内存、DOM 节点数与 CDP 性能指标",
        "browser_laya_inspect" to "【内置浏览器】检查 Laya 游戏引擎节点树或运行时读写节点属性",
        "browser_tab_control" to "【内置浏览器】控制内置预览标签页的查询、刷新与关闭释放"
    )

    /**
     * 获取指定方法或工具的中文功能解释
     */
    fun getCommandDescription(methodOrTool: String): String {
        val cleanName = methodOrTool.trim().removePrefix("tools/call: ").removePrefix("tools/call:").trim()

        // 1. 优先查阅协议级
        protocolCommands[cleanName]?.let { return it }

        // 2. 查阅本地精炼中文释义表
        toolShortNotes[cleanName]?.let { return it }

        // 3. 动态查阅当前注册的 MCP 工具定义
        val dynamicTool = McpToolRegistry.findTool(cleanName)
        if (dynamicTool != null && dynamicTool.description.isNotBlank()) {
            return dynamicTool.description
        }

        // 4. 模糊协议前缀兜底
        return when {
            cleanName.startsWith("tools/call") -> "调用 MCP 业务工具执行具体操作"
            cleanName.startsWith("tools/") -> "MCP 工具子系统协议交互"
            cleanName.startsWith("resources/") -> "MCP 资源子系统查询交互"
            cleanName.startsWith("prompts/") -> "MCP 提示词子系统交互"
            else -> "MCP 标准协议交互指令"
        }
    }

    /**
     * 自动归类工具所属分类
     */
    fun categorizeCommand(name: String): McpCommandCategory {
        return when {
            protocolCommands.containsKey(name) -> McpCommandCategory.PROTOCOL
            name.startsWith("browser_") -> McpCommandCategory.BROWSER
            name in setOf(
                "create_template", "get_template", "list_templates", "save_project",
                "add_block", "update_block", "move_block", "delete_block",
                "edit_view_layout", "diagnose_view_data"
            ) -> McpCommandCategory.TEMPLATE
            name in setOf(
                "remove_background", "bake_nine_patch", "compose_page_screenshot",
                "compare_with_reference", "capture_ui_snapshot", "list_matting_presets",
                "import_asset_sheet_pipeline", "manage_asset_library", "manage_bitmap_font",
                "get_assets", "generate_image", "query_image_job", "process_image_skia"
            ) -> McpCommandCategory.ASSET
            name in setOf("ask_user_confirmation", "ask_user_choice", "ask_user_question", "notify_user") -> McpCommandCategory.INTERACTION
            name in setOf("invoke_ai_text", "list_prompts", "get_prompt", "save_prompt", "reset_prompt") -> McpCommandCategory.AI_PROMPT
            name in setOf(
                "get_ui_roadmap", "click_ui_node", "set_ui_input_text",
                "get_semantic_tree", "set_project_generating_status"
            ) -> McpCommandCategory.UI_ACTION
            name in setOf(
                "check_env", "list_chat_sessions", "get_traffic_record",
                "get_runtime_status", "get_performance_metrics", "get_job_status",
                "cancel_job", "execute_script", "discover_tools"
            ) -> McpCommandCategory.RUNTIME
            else -> McpCommandCategory.RUNTIME
        }
    }

    /**
     * 获取所有实时支持的指令与工具条目（协议指令 + 动态注册中心工具全量融合）
     */
    fun getAllDynamicEntries(): List<McpCommandEntry> {
        val result = mutableListOf<McpCommandEntry>()

        // 1. 注入协议级指令
        for ((cmd, desc) in protocolCommands) {
            result.add(
                McpCommandEntry(
                    name = cmd,
                    category = McpCommandCategory.PROTOCOL,
                    description = desc,
                    isTool = false,
                    isCoreExposed = false
                )
            )
        }

        // 2. 从 McpToolRegistry 动态读取所有已注册的工具
        val currentRegisteredTools = McpToolRegistry.tools.value
        val handledToolNames = mutableSetOf<String>()

        for (tool in currentRegisteredTools) {
            val shortNote = toolShortNotes[tool.name]
            val desc = if (!shortNote.isNullOrBlank()) {
                shortNote
            } else {
                tool.description
            }
            result.add(
                McpCommandEntry(
                    name = tool.name,
                    category = categorizeCommand(tool.name),
                    description = desc,
                    isTool = true,
                    isCoreExposed = ToolExposurePolicy.isCoreExposed(tool.name)
                )
            )
            handledToolNames.add(tool.name)
        }

        // 3. 容错补齐：仅补齐非平台专属（或未注册但有历史文档说明）的工具；浏览器工具仅以实际注册为准，严格遵守平台门禁
        for ((toolName, desc) in toolShortNotes) {
            if (toolName !in handledToolNames && !toolName.startsWith("browser_")) {
                result.add(
                    McpCommandEntry(
                        name = toolName,
                        category = categorizeCommand(toolName),
                        description = desc,
                        isTool = true,
                        isCoreExposed = ToolExposurePolicy.isCoreExposed(toolName)
                    )
                )
            }
        }

        return result
    }

    /**
     * 兼容旧版调用，返回所有指令条目的 (name, description) 键值对
     */
    fun getAllEntries(): List<Pair<String, String>> =
        getAllDynamicEntries().map { it.name to it.description }
}
