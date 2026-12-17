package com.uiforge.service.tool.shared

import kotlinx.serialization.json.*
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult

/**
 * 万能视图排版与局部微调工具 (edit_view_layout)
 *
 * 整合整页替换重构 (REPLACE_PAGE)、局部容器替换 (REPLACE_CONTAINER) 与节点增删改补丁 (PATCH)，
 * 统一以 operations 操作单元集合为核心入参，支持单次调用并发下发多项操作。
 */
class EditViewLayoutTool : ToolDefinition {

    override val name: String = "edit_view_layout"

    override val description: String =
        "Edit or assemble UI Studio view layouts. Modes: REPLACE_PAGE (full page replace/create), REPLACE_CONTAINER (replace children inside targetId), PATCH (targeted UPDATE/ADD/REMOVE). Ask user confirmation via ask_user_question before full-page rebuild/creation, and call save_project after editing."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = false,
        idempotentHint = false
    )

    override val timeoutMs: Long = 60_000L

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("operations", buildJsonObject {
                put("type", "array")
                put("description", "Required: Ordered list of layout edit operations to execute.")
                put("items", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("mode", buildJsonObject {
                            put("type", "string")
                            put("description", "Required: Operation mode: 'REPLACE_PAGE', 'REPLACE_CONTAINER', 'PATCH', or 'DELETE_PAGE'.")
                        })
                        put("viewName", buildJsonObject {
                            put("type", "string")
                            put("description", "Target view ID (alphanumeric/underscore). Required for DELETE_PAGE; optional for others (defaults to active canvas view).")
                        })
                        put("targetId", buildJsonObject {
                            put("type", "string")
                            put("description", "Required when mode='REPLACE_CONTAINER': Target container element ID.")
                        })
                        put("canvasWidth", buildJsonObject {
                            put("type", "number")
                            put("description", "View width in pixels (for REPLACE_PAGE, e.g. 1280 or 1920).")
                        })
                        put("canvasHeight", buildJsonObject {
                            put("type", "number")
                            put("description", "View height in pixels (for REPLACE_PAGE, e.g. 720 or 1080).")
                        })
                        put("description", buildJsonObject {
                            put("type", "string")
                            put("description", "Optional: Brief design summary for this layout operation.")
                        })
                        put("controllers", buildJsonObject {
                            put("type", "array")
                            put("description", "Optional (REPLACE_PAGE, Root-Only): Page-level state controllers [{ name, pages, selectedIndex }].")
                            put("items", buildJsonObject { put("type", "object") })
                        })
                        put("transitions", buildJsonObject {
                            put("type", "array")
                            put("description", "Optional (REPLACE_PAGE, Root-Only): Page-level tween transitions [{ name, items: [{ type, target, startValue, endValue, duration }] }].")
                            put("items", buildJsonObject { put("type", "object") })
                        })
                        put("elements", buildJsonObject {
                            put("type", "array")
                            put("description", "List of UI elements for the operation (required for REPLACE_PAGE, REPLACE_CONTAINER, and PATCH; omitted for DELETE_PAGE).")
                            put("items", buildJsonObject {
                                put("type", "object")
                                put("properties", buildJsonObject {
                                    put("id", buildJsonObject { put("type", "string"); put("description", "Required: Unique element ID.") })
                                    put("type", buildJsonObject { put("type", "string"); put("description", "Component type: BUTTON, VIEW, TEXT, IMAGE, LIST, SPINE, COMBO_BOX, PROGRESS_BAR, POPUP_MENU, LOADER, SCROLL_BAR, SLIDER, INPUT.") })
                                    put("x", buildJsonObject { put("type", "number"); put("description", "Local X relative to direct parent.") })
                                    put("y", buildJsonObject { put("type", "number"); put("description", "Local Y relative to direct parent.") })
                                    put("width", buildJsonObject { put("type", "number"); put("description", "Width in pixels (> 0).") })
                                    put("height", buildJsonObject { put("type", "number"); put("description", "Height in pixels (> 0).") })
                                    put("name", buildJsonObject { put("type", "string"); put("description", "Display name.") })
                                    put("isVisible", buildJsonObject { put("type", "boolean"); put("description", "Optional: Editor-only layer visibility on canvas and preview (default true, never exported to game UI JSON).") })
                                    put("visible", buildJsonObject { put("type", "boolean"); put("description", "Optional: Exported game UI runtime visibility (FGObject visible, default true). Independent from editor isVisible; set to false for initially hidden nodes such as unused SPINE placeholders.") })
                                    put("assetHash", buildJsonObject { put("type", "string"); put("description", "Asset library slice hash (highest priority binding).") })
                                    put("assetFileName", buildJsonObject { put("type", "string"); put("description", "Asset file name (e.g. 'Back_Button.png').") })
                                    put("targetPageId", buildJsonObject { put("type", "string"); put("description", "Referenced sibling page ID. Never pass children when targetPageId is set (except LIST default item).") })
                                    put("slotRole", buildJsonObject { put("type", "string"); put("description", "Semantic slot role: BACKGROUND, SPIN_BUTTON, REEL_SYMBOL, BUTTON, HUD_FRAME, TITLE_LOGO, BET_CONTROL.") })
                                    put("op", buildJsonObject { put("type", "string"); put("description", "PATCH verb: UPDATE (default), ADD, or REMOVE. Use id='__page_root__' to update root controllers/transitions.") })
                                    put("parentBlockId", buildJsonObject { put("type", "string"); put("description", "Target parent container ID for PATCH ADD.") })
                                    put("properties", buildJsonObject {
                                        put("type", "object")
                                        put("description", "Component-specific BlockProperties (e.g. LIST listLayout/lineGap/columnGap, BUTTON text/downEffect, TEXT fontSize/color/align).")
                                    })
                                    put("children", buildJsonObject {
                                        put("type", "array")
                                        put("description", "Nested child elements. Only allowed for official composite leaves (BUTTON/PROGRESS_BAR/SLIDER/SCROLL_BAR) and LIST items; never on reference nodes.")
                                        put("items", buildJsonObject { put("type", "object") })
                                    })
                                })
                                put("required", buildJsonArray {
                                    add("id")
                                })
                            })
                        })
                    })
                    put("required", buildJsonArray {
                        add("mode")
                    })
                })
            })
            put("viewName", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Fallback target view ID applied to every operation that omits its own viewName (defaults to the active canvas view).")
            })
        })
        put("required", buildJsonArray {
            add("operations")
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val studioVm = com.uiforge.service.mcp.McpUiActionPipeline.getActiveUiStudioViewModel()
            ?: return ToolResult.error("当前未打开 UI Studio 工作台")
        val editResult = studioVm.aiLayout.executeEditViewLayout(arguments)
        return if (editResult.isSuccess) {
            ToolResult.success(editResult.summary)
        } else {
            ToolResult.error(editResult.errorMessage ?: "排版执行失败")
        }
    }
}
