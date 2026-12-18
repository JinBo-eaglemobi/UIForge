package com.uiforge.service.tool

/**
 * 统一工具暴露策略（双通道唯一策略源）
 *
 * 规范主动声明层（MCP tools/list 与 AI Function Calling 声明）的暴露范围。
 * 核心工具直接开箱可见，非核心工具通过唯一的被动查询工具 [discover_tools] 发现，
 * 但执行层全量通畅，不受此名单限制。
 */
object ToolExposurePolicy {

    /**
     * 双通道统一的核心工具名单。
     * 改动此集合，MCP 与 AI Function Calling 主动声明下次请求同步生效。
     */
    val CORE_TOOL_NAMES: Set<String> = setOf(
        // 1. 唯一全量被动发现元工具
        "discover_tools",
        // 2. 运行态感知与实机自审
        "get_runtime_status",
        "get_performance_metrics",
        "capture_ui_snapshot",
        "compose_page_screenshot",
        // 3. 项目模板全貌查询与素材资产发现提取
        "list_templates",
        "get_template",
        "list_assets",
        "get_assets",
        "save_image_to_asset_library",
        "import_asset_sheet_pipeline",
        "process_image_skia",
        "execute_script",
        // 4. 人机协同问询与通知
        "ask_user_question",
        "notify_user",
        // 5. 图像生成与异步查询
        "generate_image",
        "query_image_job",
        // 6. 视图排版与局部微调核心工具
        "edit_view_layout",
        // 7. 视图数据异常诊断与文件/技能查阅
        "diagnose_view_data",
        "read_project_file",
        "search_skills",
        "read_skill_spec",
        // 8. 工程原子持久化落盘
        "save_project"
    )

    /**
     * AI 通道硬性排除的黑名单（防止递归自调用死循环或纯底层 MCP 宿主窗口自动化探测）。
     * MCP 客户端不受此限制。
     */
    val EXCLUDED_AI_TOOL_NAMES: Set<String> = setOf(
        "invoke_ai_text",
        "get_semantic_tree",
        "click_ui_node",
        "set_ui_input_text",
        "get_ui_roadmap",
        "set_project_generating_status"
    )

    /**
     * 判定工具是否属于核心暴露集
     */
    fun isCoreExposed(name: String): Boolean =
        name in CORE_TOOL_NAMES

    /**
     * 判定工具是否对 AI 声明可见
     */
    fun isExposedToAi(name: String): Boolean =
        isCoreExposed(name) && name !in EXCLUDED_AI_TOOL_NAMES

    /**
     * 判定工具是否在动态门禁过滤后对 AI 声明可见
     */
    fun isExposedToAi(name: String, blockedTools: Set<String>): Boolean =
        isCoreExposed(name) && name !in EXCLUDED_AI_TOOL_NAMES && name !in blockedTools

    /**
     * 判定工具是否在核心/额外显式白名单与动态门禁过滤后对 AI 声明可见
     */
    fun isExposedWithExtra(
        name: String,
        extraExplicitToolNames: Set<String>,
        blockedTools: Set<String>
    ): Boolean = (isCoreExposed(name) || name in extraExplicitToolNames) &&
        name !in EXCLUDED_AI_TOOL_NAMES &&
        name !in blockedTools
}
