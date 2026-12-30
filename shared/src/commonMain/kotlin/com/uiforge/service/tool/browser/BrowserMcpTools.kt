package com.uiforge.service.tool.browser

import com.uiforge.service.game.EmbeddedBrowserControlBridge
import com.uiforge.service.game.createEmbeddedBrowserControlBridge
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import kotlinx.serialization.json.*

class BrowserStatusTool(private val bridge: EmbeddedBrowserControlBridge) : ToolDefinition {
    override val name: String = "browser_status"
    override val description: String =
        "Get current embedded browser status (platform support, active page URL, CDP debugging port, connection state, buffer counts)."
    override val annotations: ToolAnnotations = ToolAnnotations(readOnlyHint = true)
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {})
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        return ToolResult.success(bridge.getStatus())
    }
}

class BrowserNavigateTool(private val bridge: EmbeddedBrowserControlBridge) : ToolDefinition {
    override val name: String = "browser_navigate"
    override val description: String =
        "Navigate embedded browser: goto, reload, back, or forward."
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("action", buildJsonObject {
                put("type", "string")
                put("description", "Navigation action: goto, reload, back, forward")
                put("enum", buildJsonArray {
                    add(JsonPrimitive("goto"))
                    add(JsonPrimitive("reload"))
                    add(JsonPrimitive("back"))
                    add(JsonPrimitive("forward"))
                })
            })
            put("url", buildJsonObject {
                put("type", "string")
                put("description", "Target URL to navigate to (required for 'goto')")
            })
            put("ignoreCache", buildJsonObject {
                put("type", "boolean")
                put("description", "Whether to ignore browser cache on reload (default: false)")
            })
        })
        put("required", buildJsonArray { add(JsonPrimitive("action")) })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val action = arguments["action"]?.jsonPrimitive?.content ?: return ToolResult.error("Missing required parameter: action")
        val url = arguments["url"]?.jsonPrimitive?.contentOrNull
        val ignoreCache = arguments["ignoreCache"]?.jsonPrimitive?.booleanOrNull ?: false
        return ToolResult.success(bridge.navigate(action, url, ignoreCache))
    }
}

class BrowserEvalJsTool(private val bridge: EmbeddedBrowserControlBridge) : ToolDefinition {
    override val name: String = "browser_eval_js"
    override val description: String =
        "Evaluate arbitrary JavaScript expression in the embedded browser via CDP Runtime.evaluate without restrictions."
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("expression", buildJsonObject {
                put("type", "string")
                put("description", "JavaScript expression or statement to evaluate")
            })
            put("awaitPromise", buildJsonObject {
                put("type", "boolean")
                put("description", "Whether execution should wait for promise resolution (default: true)")
            })
        })
        put("required", buildJsonArray { add(JsonPrimitive("expression")) })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val expression = arguments["expression"]?.jsonPrimitive?.content ?: return ToolResult.error("Missing required parameter: expression")
        val awaitPromise = arguments["awaitPromise"]?.jsonPrimitive?.booleanOrNull ?: true
        return ToolResult.success(bridge.evalJs(expression, awaitPromise))
    }
}

class BrowserSendCdpTool(private val bridge: EmbeddedBrowserControlBridge) : ToolDefinition {
    override val name: String = "browser_send_cdp"
    override val description: String =
        "Send raw Chrome DevTools Protocol (CDP) command directly to Chromium 146 without restrictions."
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("method", buildJsonObject {
                put("type", "string")
                put("description", "CDP method name (e.g. Page.captureScreenshot, DOM.getDocument, Network.getCookies)")
            })
            put("params", buildJsonObject {
                put("description", "Optional parameters JSON object or JSON string")
            })
        })
        put("required", buildJsonArray { add(JsonPrimitive("method")) })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val method = arguments["method"]?.jsonPrimitive?.content ?: return ToolResult.error("Missing required parameter: method")
        val paramsElem = arguments["params"]
        val paramsJson = when {
            paramsElem == null -> null
            paramsElem is JsonObject -> paramsElem.toString()
            paramsElem is JsonPrimitive && paramsElem.isString -> paramsElem.content
            else -> paramsElem.toString()
        }
        return ToolResult.success(bridge.sendCdp(method, paramsJson))
    }
}

class BrowserSnapshotTool(private val bridge: EmbeddedBrowserControlBridge) : ToolDefinition {
    override val name: String = "browser_snapshot"
    override val description: String =
        "Capture simplified interactive DOM tree / accessibility snapshot of the embedded browser page."
    override val annotations: ToolAnnotations = ToolAnnotations(readOnlyHint = true)
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("maxNodes", buildJsonObject {
                put("type", "integer")
                put("description", "Maximum number of DOM nodes to return (default: 100)")
            })
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val maxNodes = arguments["maxNodes"]?.jsonPrimitive?.intOrNull ?: 100
        return ToolResult.success(bridge.snapshot(maxNodes))
    }
}

class BrowserInteractTool(private val bridge: EmbeddedBrowserControlBridge) : ToolDefinition {
    override val name: String = "browser_interact"
    override val description: String =
        "Perform user interaction in the embedded browser: click, double_click, hover, fill, type_text, press_key, scroll, or drag."
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("action", buildJsonObject {
                put("type", "string")
                put("description", "Interaction type: click, double_click, hover, fill, type_text, press_key, scroll, drag")
                put("enum", buildJsonArray {
                    add(JsonPrimitive("click"))
                    add(JsonPrimitive("double_click"))
                    add(JsonPrimitive("hover"))
                    add(JsonPrimitive("fill"))
                    add(JsonPrimitive("type_text"))
                    add(JsonPrimitive("press_key"))
                    add(JsonPrimitive("scroll"))
                    add(JsonPrimitive("drag"))
                })
            })
            put("selector", buildJsonObject {
                put("type", "string")
                put("description", "Target CSS selector for click, fill, or type_text")
            })
            put("text", buildJsonObject {
                put("type", "string")
                put("description", "Text to input for fill or type_text")
            })
            put("key", buildJsonObject {
                put("type", "string")
                put("description", "Key name for press_key (e.g. Enter, Escape, ArrowDown, KeyA)")
            })
            put("x", buildJsonObject {
                put("type", "number")
                put("description", "X coordinate in viewport for click, hover, or drag start")
            })
            put("y", buildJsonObject {
                put("type", "number")
                put("description", "Y coordinate in viewport for click, hover, or drag start")
            })
            put("endX", buildJsonObject {
                put("type", "number")
                put("description", "End X coordinate for drag")
            })
            put("endY", buildJsonObject {
                put("type", "number")
                put("description", "End Y coordinate for drag")
            })
            put("deltaY", buildJsonObject {
                put("type", "number")
                put("description", "Vertical scroll delta for scroll (default: 100)")
            })
        })
        put("required", buildJsonArray { add(JsonPrimitive("action")) })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val action = arguments["action"]?.jsonPrimitive?.content ?: return ToolResult.error("Missing required parameter: action")
        val selector = arguments["selector"]?.jsonPrimitive?.contentOrNull
        val text = arguments["text"]?.jsonPrimitive?.contentOrNull
        val key = arguments["key"]?.jsonPrimitive?.contentOrNull
        val x = arguments["x"]?.jsonPrimitive?.doubleOrNull
        val y = arguments["y"]?.jsonPrimitive?.doubleOrNull
        val endX = arguments["endX"]?.jsonPrimitive?.doubleOrNull
        val endY = arguments["endY"]?.jsonPrimitive?.doubleOrNull
        val deltaY = arguments["deltaY"]?.jsonPrimitive?.doubleOrNull

        return ToolResult.success(
            bridge.interact(
                action = action,
                selector = selector,
                text = text,
                key = key,
                x = x,
                y = y,
                endX = endX,
                endY = endY,
                deltaY = deltaY
            )
        )
    }
}

class BrowserScreenshotTool(private val bridge: EmbeddedBrowserControlBridge) : ToolDefinition {
    override val name: String = "browser_screenshot"
    override val description: String =
        "Capture screenshot of the embedded browser page or a specific element via CDP Page.captureScreenshot and save to disk."
    override val annotations: ToolAnnotations = ToolAnnotations(readOnlyHint = true)
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("selector", buildJsonObject {
                put("type", "string")
                put("description", "Optional CSS selector to clip screenshot to specific element")
            })
            put("fullPage", buildJsonObject {
                put("type", "boolean")
                put("description", "Whether to capture full scrollable page (default: false)")
            })
            put("savePath", buildJsonObject {
                put("type", "string")
                put("description", "Optional destination file path on disk (PNG). If omitted, saves to temp folder.")
            })
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val selector = arguments["selector"]?.jsonPrimitive?.contentOrNull
        val fullPage = arguments["fullPage"]?.jsonPrimitive?.booleanOrNull ?: false
        val savePath = arguments["savePath"]?.jsonPrimitive?.contentOrNull
        return ToolResult.success(bridge.screenshot(selector, fullPage, savePath))
    }
}

class BrowserGetConsoleTool(private val bridge: EmbeddedBrowserControlBridge) : ToolDefinition {
    override val name: String = "browser_get_console"
    override val description: String =
        "Retrieve buffered console log messages (log, warn, error, info) from the embedded browser."
    override val annotations: ToolAnnotations = ToolAnnotations(readOnlyHint = true)
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("level", buildJsonObject {
                put("type", "string")
                put("description", "Filter by level (log, info, warn, error, debug)")
            })
            put("clear", buildJsonObject {
                put("type", "boolean")
                put("description", "Clear buffer after retrieving (default: false)")
            })
            put("limit", buildJsonObject {
                put("type", "integer")
                put("description", "Maximum number of logs to return (default: 100)")
            })
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val level = arguments["level"]?.jsonPrimitive?.contentOrNull
        val clear = arguments["clear"]?.jsonPrimitive?.booleanOrNull ?: false
        val limit = arguments["limit"]?.jsonPrimitive?.intOrNull ?: 100
        return ToolResult.success(bridge.getConsole(level, clear, limit))
    }
}

class BrowserGetNetworkTool(private val bridge: EmbeddedBrowserControlBridge) : ToolDefinition {
    override val name: String = "browser_get_network"
    override val description: String =
        "Retrieve buffered network activity and requests from the embedded browser."
    override val annotations: ToolAnnotations = ToolAnnotations(readOnlyHint = true)
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("filter", buildJsonObject {
                put("type", "string")
                put("description", "Filter by URL keyword or resource MIME type")
            })
            put("requestId", buildJsonObject {
                put("type", "string")
                put("description", "Filter by specific request ID")
            })
            put("clear", buildJsonObject {
                put("type", "boolean")
                put("description", "Clear network buffer after retrieving (default: false)")
            })
            put("limit", buildJsonObject {
                put("type", "integer")
                put("description", "Maximum entries to return (default: 100)")
            })
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val filter = arguments["filter"]?.jsonPrimitive?.contentOrNull
        val requestId = arguments["requestId"]?.jsonPrimitive?.contentOrNull
        val clear = arguments["clear"]?.jsonPrimitive?.booleanOrNull ?: false
        val limit = arguments["limit"]?.jsonPrimitive?.intOrNull ?: 100
        return ToolResult.success(bridge.getNetwork(filter, requestId, clear, limit))
    }
}

class BrowserStorageTool(private val bridge: EmbeddedBrowserControlBridge) : ToolDefinition {
    override val name: String = "browser_storage"
    override val description: String =
        "Inspect or manipulate web storage (localStorage, sessionStorage, cookies) in the embedded browser."
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("action", buildJsonObject {
                put("type", "string")
                put("description", "Storage action: get, set, remove, clear, list")
                put("enum", buildJsonArray {
                    add(JsonPrimitive("get"))
                    add(JsonPrimitive("set"))
                    add(JsonPrimitive("remove"))
                    add(JsonPrimitive("clear"))
                    add(JsonPrimitive("list"))
                })
            })
            put("scope", buildJsonObject {
                put("type", "string")
                put("description", "Storage scope: localStorage, sessionStorage, cookies (default: localStorage)")
                put("enum", buildJsonArray {
                    add(JsonPrimitive("localStorage"))
                    add(JsonPrimitive("sessionStorage"))
                    add(JsonPrimitive("cookies"))
                })
            })
            put("key", buildJsonObject {
                put("type", "string")
                put("description", "Key name for get, set, remove")
            })
            put("value", buildJsonObject {
                put("type", "string")
                put("description", "Value string for set")
            })
        })
        put("required", buildJsonArray { add(JsonPrimitive("action")) })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val action = arguments["action"]?.jsonPrimitive?.content ?: return ToolResult.error("Missing required parameter: action")
        val scope = arguments["scope"]?.jsonPrimitive?.contentOrNull ?: "localStorage"
        val key = arguments["key"]?.jsonPrimitive?.contentOrNull
        val value = arguments["value"]?.jsonPrimitive?.contentOrNull
        return ToolResult.success(bridge.storage(action, scope, key, value))
    }
}

class BrowserPerformanceTool(private val bridge: EmbeddedBrowserControlBridge) : ToolDefinition {
    override val name: String = "browser_performance"
    override val description: String =
        "Get real-time performance metrics (FPS, JS Heap memory, DOM node count, CDP performance metrics) from the embedded browser."
    override val annotations: ToolAnnotations = ToolAnnotations(readOnlyHint = true)
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {})
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        return ToolResult.success(bridge.performance())
    }
}

class BrowserLayaInspectTool(private val bridge: EmbeddedBrowserControlBridge) : ToolDefinition {
    override val name: String = "browser_laya_inspect"
    override val description: String =
        "Inspect LayaAir / HTML5 game engine scene tree, node hierarchy, and read/modify node properties at runtime."
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("action", buildJsonObject {
                put("type", "string")
                put("description", "Inspection action: status, tree, get_prop, set_prop")
                put("enum", buildJsonArray {
                    add(JsonPrimitive("status"))
                    add(JsonPrimitive("tree"))
                    add(JsonPrimitive("get_prop"))
                    add(JsonPrimitive("set_prop"))
                })
            })
            put("nodeId", buildJsonObject {
                put("type", "string")
                put("description", "Node ID, name, or ${'$'}_GID for get_prop / set_prop")
            })
            put("propName", buildJsonObject {
                put("type", "string")
                put("description", "Property name to read or modify")
            })
            put("propValue", buildJsonObject {
                put("type", "string")
                put("description", "Property value to set (JSON or string literal)")
            })
        })
        put("required", buildJsonArray { add(JsonPrimitive("action")) })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val action = arguments["action"]?.jsonPrimitive?.content ?: return ToolResult.error("Missing required parameter: action")
        val nodeId = arguments["nodeId"]?.jsonPrimitive?.contentOrNull
        val propName = arguments["propName"]?.jsonPrimitive?.contentOrNull
        val propValue = arguments["propValue"]?.jsonPrimitive?.contentOrNull
        return ToolResult.success(bridge.layaInspect(action, nodeId, propName, propValue))
    }
}

class BrowserTabControlTool(private val bridge: EmbeddedBrowserControlBridge) : ToolDefinition {
    override val name: String = "browser_tab_control"
    override val description: String =
        "Manage tabs and targets in the embedded browser (list, status, new, close, activate, open_preview)."
    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("action", buildJsonObject {
                put("type", "string")
                put("description", "Tab action: list, status, new, close, activate, open_preview (open standalone embedded preview window on demand without changing user EXTERNAL/EMBEDDED preference)")
                put("enum", buildJsonArray {
                    add(JsonPrimitive("list"))
                    add(JsonPrimitive("status"))
                    add(JsonPrimitive("new"))
                    add(JsonPrimitive("close"))
                    add(JsonPrimitive("activate"))
                    add(JsonPrimitive("open_preview"))
                })
            })
            put("url", buildJsonObject {
                put("type", "string")
                put("description", "URL for new tab (optional)")
            })
        })
        put("required", buildJsonArray { add(JsonPrimitive("action")) })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val action = arguments["action"]?.jsonPrimitive?.content ?: return ToolResult.error("Missing required parameter: action")
        val url = arguments["url"]?.jsonPrimitive?.contentOrNull
        return ToolResult.success(bridge.tabControl(action, url))
    }
}

/**
 * 构造全套 13 个浏览器运行态受控 MCP 工具实例。
 */
fun buildBrowserMcpTools(
    bridge: EmbeddedBrowserControlBridge = createEmbeddedBrowserControlBridge()
): List<ToolDefinition> {
    return listOf(
        BrowserStatusTool(bridge),
        BrowserNavigateTool(bridge),
        BrowserEvalJsTool(bridge),
        BrowserSendCdpTool(bridge),
        BrowserSnapshotTool(bridge),
        BrowserInteractTool(bridge),
        BrowserScreenshotTool(bridge),
        BrowserGetConsoleTool(bridge),
        BrowserGetNetworkTool(bridge),
        BrowserStorageTool(bridge),
        BrowserPerformanceTool(bridge),
        BrowserLayaInspectTool(bridge),
        BrowserTabControlTool(bridge)
    )
}
