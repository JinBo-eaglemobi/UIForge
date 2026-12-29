package com.uiforge.service.tool.shared

import kotlinx.serialization.json.*
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.service.mcp.McpUiActionPipeline
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import com.uiforge.state.ui.ProjectState
import com.uiforge.ui.uistudio.model.UIStudioDataErrorType
import com.uiforge.ui.uistudio.utils.StudioDataDiagnostics

/**
 * UI Studio 页面数据完整性与架构异常诊断工具 (diagnose_view_data)
 *
 * 供外部 MCP 客户端或内置 AI 架构师以结构化方式查询指定视图或全工程的数据完整性问题（如冗余 children、悬空引用等），并提供具体修复指引。
 */
class DiagnoseViewDataTool(
    private val repository: TemplateRepository = TemplateRepository()
) : ToolDefinition {

    override val name: String = "diagnose_view_data"

    override val description: String =
        "Authoritative diagnostic source for UI Studio data integrity warnings (same engine as the canvas warning banner) and unified layout validation. Scans the active project or a specific view and returns all structured issues (errorType, location, message) with actionable repair guidance. Call this first whenever troubleshooting errors or warnings."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = true,
        idempotentHint = true
    )

    override val timeoutMs: Long = 30_000L

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("projectName", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Target project name. Defaults to the currently active workspace project.")
            })
            put("viewName", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Filter by target view name (e.g. 'MainPage'). Scans all views if omitted.")
            })
            put("viewId", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Filter by target view ID. Scans all views if omitted.")
            })
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        onProgress?.invoke(0.2f, "正在定位目标工程状态...")

        val reqProjectName = arguments["projectName"]?.jsonPrimitive?.contentOrNull?.trim()
        val viewName = arguments["viewName"]?.jsonPrimitive?.contentOrNull?.trim()
        val viewId = arguments["viewId"]?.jsonPrimitive?.contentOrNull?.trim()

        val activeVm = McpUiActionPipeline.getActiveUiStudioViewModel()
        val activeProj = activeVm?.state?.project

        val targetProject: ProjectState? = if (reqProjectName.isNullOrBlank()) {
            if (activeProj != null) {
                if (activeVm != null && activeVm.state.unloadedPageIds.isNotEmpty()) {
                    repository.hydrateUnloadedPages(activeProj, activeVm.state.unloadedPageIds)
                } else {
                    activeProj
                }
            } else {
                repository.getTemplates().firstOrNull()?.second
            }
        } else {
            if (activeProj?.projectId?.equals(reqProjectName, ignoreCase = true) == true) {
                if (activeVm != null && activeVm.state.unloadedPageIds.isNotEmpty()) {
                    repository.hydrateUnloadedPages(activeProj, activeVm.state.unloadedPageIds)
                } else {
                    activeProj
                }
            } else {
                repository.getTemplateByName(reqProjectName)
            }
        }

        if (targetProject == null) {
            return ToolResult.error("未找到目标工程状态。请确认项目名称是否正确，或当前是否已打开有效工程。")
        }

        onProgress?.invoke(0.5f, "正在对工程 [${targetProject.projectId}] 进行深度数据完整性扫描...")

        val isTargetActiveProject = activeProj != null && (
            targetProject === activeProj ||
            reqProjectName.isNullOrBlank() ||
            activeProj.projectId.equals(reqProjectName, ignoreCase = true)
        )
        val targetAssetLibrary = if (isTargetActiveProject) activeVm?.state?.assetLibrary else null
        val allErrors = StudioDataDiagnostics.diagnoseProject(targetProject, targetAssetLibrary)

        // 根据 viewName 或 viewId 定向过滤
        val filteredErrors = allErrors.filter { err ->
            var match = true
            if (!viewId.isNullOrBlank() && !err.pageId.equals(viewId, ignoreCase = true)) {
                match = false
            }
            if (!viewName.isNullOrBlank() && !err.pageName.equals(viewName, ignoreCase = true) && !err.pageId.equals(viewName, ignoreCase = true)) {
                match = false
            }
            match
        }

        onProgress?.invoke(0.9f, "正在组装结构化诊断报告与修复指引...")

        val issuesArray = buildJsonArray {
            filteredErrors.forEach { err ->
                add(buildJsonObject {
                    put("pageId", err.pageId)
                    put("pageName", err.pageName)
                    put("blockId", err.blockId)
                    if (err.blockName != null) {
                        put("blockName", err.blockName)
                    }
                    if (err.targetPageId != null) {
                        put("targetPageId", err.targetPageId)
                    }
                    put("errorType", err.errorType.name)
                    put("message", err.message)
                    put("repairGuidance", when (err.errorType) {
                        UIStudioDataErrorType.INLINE_PAGE_NESTED ->
                            "界面级复合单元必须拆分为独立页面！请使用 edit_view_layout 的 operations 流水线：① 以 REPLACE_PAGE 模式新建目标独立页面 (例如 '${err.blockId.replaceFirstChar { it.uppercase() }}View')，将该组件的 children 作为新页面的顶层 elements 迁入；② 在当前页面中将该组件改为 'type: \"COMPONENT\", targetPageId: \"<新建页面ID>\", children: []' 引用实例。画布横幅亦提供一键自动拆分修复入口。"
                        UIStudioDataErrorType.CONTRACT_CHILD_INVALID ->
                            "该图元违反官方复合组件契约：仅 BUTTON/PROGRESS_BAR/SLIDER/SCROLL_BAR 契约子节点与 LIST 预置 item 允许携带 children，且契约子节点必须为叶子。请移除多余 children 或将其重构成叶子图元。"
                        UIStudioDataErrorType.CONTROLLER_ON_NON_ROOT ->
                            "控制器与动效属于 Root-Only 契约属性，严禁挂载在任何图元子节点上。请移至所属独立页面的根节点声明。"
                        UIStudioDataErrorType.ROOT_CONFIG_INVALID ->
                            "页面根级控制器(controllers)或动效(transitions)配置格式不合规或 target 未命中页面内图元。请检查必填 name/pages/items 字段并确保动效 target 与页面图元 ID 一致。"
                        UIStudioDataErrorType.REFERENCE_WITH_CHILDREN ->
                            "该图元为组件实例，其子组件必须在独立页面 [${err.targetPageId}] 中维护。若需修复并清理宿主冗余子图元，可使用 edit_view_layout 工具对该视图发起排版，保持 targetPageId 不变并将 children 设为空数组，或通过 PATCH 仅保留引用外壳。"
                        UIStudioDataErrorType.TARGET_PAGE_NOT_FOUND ->
                            "引用的独立页面 [${err.targetPageId}] 在工程中不存在。请检查页面 ID 是否拼写错误，或通过 edit_view_layout 的 REPLACE_PAGE 模式新建该页面，或修改 targetPageId 指向已有合法视图。"
                        UIStudioDataErrorType.LAYOUT_SCHEMA_ERROR ->
                            "统一布局校验器报告了 Schema/拓扑错误（ERROR），请严格依据报错字段路径与规则说明修正后重新提交 edit_view_layout。"
                        UIStudioDataErrorType.LAYOUT_SCHEMA_WARNING ->
                            "统一布局校验器报告了布局警告（WARNING），AI 应用布局时同样会拒绝含警告的提交；请按提示修正（如确保像素/字号为整数、移除 layout 与 x/y 冲突等）后重试。"
                        UIStudioDataErrorType.EXTENSION_TYPE_MISMATCH ->
                            "引用节点的 type 与目标页面 [${err.targetPageId}] 的 extensionType 不一致。请将目标页面的 extensionType 调整为与引用节点匹配的类型（如 BUTTON/LABEL/SCROLL_BAR），或将引用节点的 type 改为与目标页面一致（如 PANEL 对应 COMPONENT）。"
                        UIStudioDataErrorType.IMAGE_OVERSIZED_WARNING ->
                            "该图片素材真实原始像素尺寸超过了组件自身尺寸的 1.5 倍（+50%，未豁免九宫格/平铺）。可点击画布警告横幅中的「一键缩放」等比缩小原图（旧图自动备份至 30 天回收站且 hash 不变；含 BUTTON、PROGRESS_BAR 等图元及 LIST.listItems 引用，一键缩放会自动按全工程最大引用尺寸保护）；若确认符合预期，可点击「屏蔽此类」对该页面持久化忽略此类检查。"
                        UIStudioDataErrorType.UNUSED_ASSET_WARNING ->
                            "该素材在当前工程所有视图图元及 LIST 列表数据中均未被引用。若为运行期动态按名/Hash 加载的资源，可在画布诊断横幅点击「屏蔽此类」忽略；若确为废弃资源，建议核实后从素材库清理。"
                        UIStudioDataErrorType.DUPLICATE_ASSET_NAME_WARNING ->
                            "检测到多份同名或同词干多版本素材（如 _t / _v2 / 数字后缀变体）。请核对各文件路径、尺寸与引用状态，确认无用旧版本后可按需清理，或点击「屏蔽此类」忽略该审计。"
                    })
                })
            }
        }

        val countsByType = filteredErrors
            .groupingBy { it.errorType.name }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .joinToString(", ") { "${it.key}: ${it.value}" }

        val filterDesc = when {
            !viewName.isNullOrBlank() -> "视图 [$viewName]"
            !viewId.isNullOrBlank() -> "视图 ID [$viewId]"
            else -> "全工程所有视图"
        }

        val summaryText = if (filteredErrors.isEmpty()) {
            "工程 [${targetProject.projectId}] $filterDesc 数据完全健康，未检测到任何异常！"
        } else {
            "在工程 [${targetProject.projectId}] $filterDesc 中检测到 ${filteredErrors.size} 处异常 ($countsByType)。"
        }

        val resultJson = buildJsonObject {
            put("isHealthy", filteredErrors.isEmpty())
            put("projectName", targetProject.projectId)
            if (!viewName.isNullOrBlank() || !viewId.isNullOrBlank()) {
                put("targetViewFilter", viewName ?: viewId ?: "")
            }
            put("totalIssues", filteredErrors.size)
            put("summary", summaryText)
            put("issues", issuesArray)
        }

        onProgress?.invoke(1.0f, "诊断完成")
        return ToolResult.text(resultJson.toString())
    }
}
