package com.uiforge.service.tool.mcp.exclusive

import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolContent
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import com.uiforge.accessibility.ComposeAccessibilityGateway
import com.uiforge.service.mcp.UiRoadmapRegistry

/**
 * 真实 UI 输入框文本直填工具
 * 直接将目标文本填入指定输入框的内部 State，无需逐字打字动画，高效且真实触发 onValueChange
 */
class SetUiInputTextTool : ToolDefinition {
    override val name: String = "set_ui_input_text"
    override val description: String =
        "Set text directly on an input field in the active UI via semantic node ID, testTag, or roadmap ID (e.g. input_template_name), triggering onValueChange."
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("nodeId", buildJsonObject {
                put("type", "string")
                put("description", "Required: Target input node selector (numeric ID, testTag, or roadmap ID).")
            })
            put("text", buildJsonObject {
                put("type", "string")
                put("description", "Required: Full text string to set.")
            })
            put("windowId", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Target window ID for multi-window roadmap routing (defaults to the focused window).")
            })
        })
        put("required", kotlinx.serialization.json.buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive("nodeId"))
            add(kotlinx.serialization.json.JsonPrimitive("text"))
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val nodeId = arguments["nodeId"]?.jsonPrimitive?.content ?: return ToolResult.error("缺少必需参数 nodeId")
        val text = arguments["text"]?.jsonPrimitive?.content ?: return ToolResult.error("缺少必需参数 text")
        val windowId = arguments["windowId"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }

        // 若显式指定 windowId，优先定向路由到对应窗口注册动作处理器
        if (windowId != null) {
            val routed = UiRoadmapRegistry.setInputText(nodeId, text, windowId)
            if (routed) {
                return ToolResult.text("成功向窗口 [$windowId] 输入框 [$nodeId] 填入文本 (长度: ${text.length})")
            }
        }

        // 通道 1：原生 Compose SemanticsActions.SetText 直接注入
        val gatewaySuccess = ComposeAccessibilityGateway.setText(nodeId, text)
        if (gatewaySuccess) {
            return ToolResult.text("✅ 已成功通过原生语义通道向输入框 [$nodeId] 填入文本 (长度: ${text.length})")
        }

        // 通道 2：UiRoadmapRegistry 手写注册通道兜底
        val success = UiRoadmapRegistry.setInputText(nodeId, text, windowId)
        return if (success) {
            ToolResult.text("成功向输入框 [$nodeId] 填入文本 (长度: ${text.length})")
        } else {
            ToolResult.error("填入文本失败，当前界面未挂载或不支持该输入节点: $nodeId (可调用 get_semantic_tree 查询)")
        }
    }
}

