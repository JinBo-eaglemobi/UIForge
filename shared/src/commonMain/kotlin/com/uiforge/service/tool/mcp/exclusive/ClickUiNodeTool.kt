package com.uiforge.service.tool.mcp.exclusive

import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolContent
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import com.uiforge.AppWindowHolder
import com.uiforge.accessibility.ComposeAccessibilityGateway
import com.uiforge.service.mcp.UiRoadmapRegistry

/**
 * 模拟真实 UI 节点点击工具
 * 触发当前界面的按钮、Tab、菜单或关闭操作，驱动真实的 UI 状态机
 *
 * 三级点击通道 (按优先级)：
 * 1. 原生语义动作直调 (ComposeAccessibilityGateway)：支持数字 id / testTag / 按钮文本(如 "指令说明手册") / contentDescription，
 *    直接原生调用 Compose SemanticsActions.OnClick，零代码侵入且免疫最小化与遮挡；
 * 2. 显式携带 x/y 屏幕绝对像素坐标 → 直接坐标注入点击；
 * 3. 兜底走 UiRoadmapRegistry 手写注册节点 (btn_* 系列)。
 */
class ClickUiNodeTool : ToolDefinition {
    override val name: String = "click_ui_node"
    override val description: String =
        "Simulate clicking a UI node in the active window. Supports semantic selectors (numeric ID, testTag, visible text, contentDescription), explicit x/y window coordinates, or registered roadmap IDs (e.g. btn_back, btn_save)."
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("nodeId", buildJsonObject {
                put("type", "string")
                put("description", "Required: Target node selector (numeric ID, testTag, visible text, or roadmap ID from get_semantic_tree).")
            })
            put("x", buildJsonObject {
                put("type", "number")
                put("description", "Optional: Window pixel X coordinate (used together with y for direct coordinate click).")
            })
            put("y", buildJsonObject {
                put("type", "number")
                put("description", "Optional: Window pixel Y coordinate (used together with x for direct coordinate click).")
            })
            put("windowId", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Target window ID for multi-window roadmap routing (defaults to the focused window).")
            })
        })
        put("required", kotlinx.serialization.json.buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive("nodeId"))
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val nodeId = arguments["nodeId"]?.jsonPrimitive?.content
            ?: return ToolResult.error("缺少必需参数 nodeId")
        val x = arguments["x"]?.jsonPrimitive?.doubleOrNull
        val y = arguments["y"]?.jsonPrimitive?.doubleOrNull
        val windowId = arguments["windowId"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }

        // 若显式指定 windowId，优先定向路由到对应窗口注册动作处理器
        if (windowId != null) {
            val routed = UiRoadmapRegistry.clickNode(nodeId, windowId)
            if (routed) {
                return ToolResult.text("成功向窗口 [$windowId] 点击 UI 节点: $nodeId")
            }
        }

        // 通道 1：Compose 原生语义动作直调 (零侵入、全自动、全平台)
        val clickSuccess = ComposeAccessibilityGateway.click(nodeId)
        if (clickSuccess) {
            return ToolResult.text("✅ 已成功触发原生语义节点 [$nodeId] 的 OnClick 点击动作 (零侵入原生事件分发)")
        }

        // 如果动作触发未直接生效，尝试获取原生语义节点中心坐标物理注入
        val bounds = ComposeAccessibilityGateway.getNodeBounds(nodeId)
        if (bounds != null) {
            val cx = bounds.left + bounds.width / 2f
            val cy = bounds.top + bounds.height / 2f
            val ok = AppWindowHolder.tapAt(cx, cy)
            if (ok) {
                return ToolResult.text("✅ 已在原生语义节点 [$nodeId] 窗口位置 (${cx.toInt()},${cy.toInt()}) 注入点击")
            }
        }

        // 通道 2：显式屏幕绝对像素坐标点击
        if (x != null && y != null) {
            val ok = AppWindowHolder.tapAt(x.toFloat(), y.toFloat())
            return if (ok) {
                ToolResult.text("✅ 已在窗口坐标 (${x.toInt()},${y.toInt()}) 注入真实点击")
            } else {
                ToolResult.error("坐标点击注入失败: (${x},$y) 超出窗口范围或窗口未就绪")
            }
        }

        // 通道 3：兜底手写注册节点 (btn_* 系列)
        val success = UiRoadmapRegistry.clickNode(nodeId, windowId)
        return if (success) {
            ToolResult.text("成功点击 UI 节点: $nodeId")
        } else {
            ToolResult.error("点击 UI 节点失败或当前界面未找到匹配节点: $nodeId (可调用 get_semantic_tree 审查当前界面全部可见语义节点)")
        }
    }
}

