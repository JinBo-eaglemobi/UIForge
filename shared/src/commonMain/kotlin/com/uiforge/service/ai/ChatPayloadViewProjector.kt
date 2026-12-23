package com.uiforge.service.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.encodeToString
import com.uiforge.service.tool.ai.AiToolExecutionDispatcher
import com.uiforge.ui.component.chat.cards.LayoutArtifactData
import com.uiforge.ui.component.chat.cards.LayoutModuleSummary

/**
 * 投影展示内容模型
 *
 * @param text 提纯后的核心回答文本 (人类可读排版/内容)
 * @param thoughtText 提取出的思维链思考过程文本 (若存在)
 * @param thoughtSignature 官方防篡改思考加密签名 (若存在)
 */
data class ProjectedChatContent(
    val text: String,
    val thoughtText: String? = null,
    val thoughtSignature: String? = null
)

/**
 * 会话报文视图投影提取器 (单例)
 *
 * 核心架构思想：
 * 遵循“原始报文作为唯一事实源，渲染时只按需投影提取指定内容展示”的设计。
 * 数据存储层无损保留完整的原始回复 JSON；本提取器在 UI 渲染时，动态从原始 JSON 的标准路径
 * (`steps -> model_output -> content -> text` 与 `steps -> thought`) 中提取指定内容赋值给 UI 组件，
 * 绝不向用户倾倒未解析的纯 JSON，同时具备轻量级缓存防止高频重复解析。
 */
object ChatPayloadViewProjector {

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val jsonPrettyParser = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    /**
     * 将原始数据载荷动态投影为用户可读的展示内容。
     */
    fun projectDisplayContent(rawPayload: String): ProjectedChatContent {
        if (rawPayload.isBlank()) {
            return ProjectedChatContent(text = "")
        }

        // 优先拦截排版布局数据报文：提取纯净排版数据并使用标准 Markdown ```json 代码框包裹呈现
        // 门禁铁律：必须严格验证确实包含有效的 operations / blocks / elements 数组图元数据，严禁仅凭名称误伤普通自然语言对话
        val layoutArgsObj = if (rawPayload.contains("edit_view_layout") || rawPayload.contains("apply_view_layout") || (rawPayload.contains("assetFileName") && (rawPayload.contains("viewName") || rawPayload.contains("operations")))) {
            extractLayoutToolArgs(rawPayload)
        } else {
            null
        }

        val hasValidLayoutData = layoutArgsObj != null && (
            layoutArgsObj["operations"]?.jsonArray?.isNotEmpty() == true ||
            layoutArgsObj["blocks"]?.jsonArray?.isNotEmpty() == true ||
            layoutArgsObj["elements"]?.jsonArray?.isNotEmpty() == true
        )

        if (hasValidLayoutData) {
            val viewNameMatch = layoutArgsObj["viewName"]?.jsonPrimitive?.contentOrNull
                ?: layoutArgsObj["operations"]?.jsonArray?.firstOrNull()?.jsonObject?.get("viewName")?.jsonPrimitive?.contentOrNull
                ?: Regex("""(?:\\?"|")viewName(?:\\?"|")\s*:\s*(?:\\?"|")([^"\\]+)""").find(rawPayload)?.groupValues?.get(1)
                ?: "Main"
            val descMatch = layoutArgsObj["description"]?.jsonPrimitive?.contentOrNull
                ?: layoutArgsObj["operations"]?.jsonArray?.firstOrNull()?.jsonObject?.get("description")?.jsonPrimitive?.contentOrNull
                ?: Regex("""(?:\\?"|")description(?:\\?"|")\s*:\s*(?:\\?"|")([^"\\]+)""").find(rawPayload)?.groupValues?.get(1)
                ?: "已完成界面结构规划与图元排版。"

            val cleanJson = try {
                jsonPrettyParser.encodeToString(layoutArgsObj)
            } catch (_: Exception) {
                extractCleanJsonString(rawPayload, viewNameMatch, descMatch)
            }

            val customMarkdown = buildString {
                append("🛠️ **已完成界面排版规划方案: [$viewNameMatch]**\n\n")
                append(descMatch)
                append("\n\n```json\n")
                append(cleanJson)
                append("\n```")
            }
            return ProjectedChatContent(text = customMarkdown)
        }

        val trimmed = rawPayload.trim()
        val isExplicitJson = (trimmed.startsWith("{") && trimmed.endsWith("}")) ||
            (trimmed.startsWith("[") && trimmed.endsWith("]"))

        if (!isExplicitJson) {
            // 文本内容（即便包含内嵌代码块或局部大括号），直接作为排版好的正文返回，严禁误提取局部代码块导致正文被清空
            return ProjectedChatContent(text = rawPayload)
        }

        val rootElement = try {
            jsonParser.parseToJsonElement(trimmed)
        } catch (_: Exception) {
            null
        }

        if (rootElement == null) {
            return ProjectedChatContent(text = rawPayload)
        }

        val projected = try {
            var extractedText = ""
            var extractedThought: String? = null
            var extractedSignature: String? = null
            var hasToolCall = false

            fun processStep(stepObj: JsonObject) {
                val stepType = stepObj["type"]?.jsonPrimitive?.contentOrNull
                if (stepType == "model_output") {
                    val contentArr = stepObj["content"]?.jsonArray
                    val stepText = contentArr?.mapNotNull { c ->
                        c.jsonObject["text"]?.jsonPrimitive?.contentOrNull
                    }?.joinToString("\n") ?: ""

                    if (stepText.isNotBlank()) {
                        extractedText = if (extractedText.isBlank()) stepText else "$extractedText\n$stepText"
                    }
                } else if (stepType == "thought") {
                    val sig = stepObj["signature"]?.jsonPrimitive?.contentOrNull
                    if (!sig.isNullOrBlank()) extractedSignature = sig

                    val thoughtStr = stepObj["thought"]?.jsonPrimitive?.contentOrNull
                        ?: stepObj["text"]?.jsonPrimitive?.contentOrNull
                    if (!thoughtStr.isNullOrBlank()) {
                        extractedThought = (extractedThought ?: "") + thoughtStr
                    }
                } else if (stepType == "function_call" || stepType == "tool_call") {
                    hasToolCall = true
                }
            }

            fun processJsonObject(obj: JsonObject) {
                // 0. 优先拦截 Google 官方错误对象 (error: { message, code, status })
                val errorObj = obj["error"]?.jsonObject
                if (errorObj != null) {
                    val errMsg = errorObj["message"]?.jsonPrimitive?.contentOrNull
                        ?: obj["message"]?.jsonPrimitive?.contentOrNull
                        ?: "未知服务端错误"
                    val errCode = errorObj["code"]?.jsonPrimitive?.contentOrNull
                        ?: errorObj["status"]?.jsonPrimitive?.contentOrNull
                    val formattedError = if (!errCode.isNullOrBlank()) "[$errCode] $errMsg" else errMsg
                    extractedText = formattedError
                    return
                }

                // 1. Google Interactions API 官方真实标准：steps 数组或单个 step
                obj["step"]?.jsonObject?.let { processStep(it) }

                val steps = obj["steps"]?.jsonArray
                    ?: obj["interaction"]?.jsonObject?.get("steps")?.jsonArray
                if (steps != null) {
                    for (step in steps) {
                        if (step is JsonObject) {
                            processStep(step)
                        }
                    }
                }

                // 2. 兼容兜底：outputs 数组
                if (extractedText.isBlank()) {
                    val outputs = obj["outputs"]?.jsonArray
                    val outText = outputs?.mapNotNull { item ->
                        item.jsonObject["text"]?.jsonPrimitive?.contentOrNull
                    }?.joinToString("\n") ?: ""
                    if (outText.isNotBlank()) extractedText = outText
                }

                // 3. 兼容兜底：candidates 数组 (官方标准 generateContent 格式)
                if (extractedText.isBlank()) {
                    val candidates = obj["candidates"]?.jsonArray
                    val candText = candidates?.firstOrNull()?.jsonObject
                        ?.get("content")?.jsonObject
                        ?.get("parts")?.jsonArray
                        ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                        ?.joinToString("\n") ?: ""
                    if (candText.isNotBlank()) extractedText = candText

                    // 检查 generateContent 的 functionCall
                    val hasFc = candidates?.firstOrNull()?.jsonObject
                        ?.get("content")?.jsonObject
                        ?.get("parts")?.jsonArray
                        ?.any { it.jsonObject.containsKey("functionCall") } == true
                    if (hasFc) hasToolCall = true
                }

                // 4. 若上述特定字段均未命中，检查直接 text 字段
                if (extractedText.isBlank()) {
                    val directText = obj["text"]?.jsonPrimitive?.contentOrNull
                    if (!directText.isNullOrBlank()) {
                        extractedText = directText
                    }
                }
            }

            when (rootElement) {
                is JsonObject -> processJsonObject(rootElement)
                is JsonArray -> {
                    for (item in rootElement) {
                        if (item is JsonObject) {
                            processJsonObject(item)
                        }
                    }
                }
                else -> {}
            }

            ProjectedChatContent(
                text = extractedText,
                thoughtText = extractedThought,
                thoughtSignature = extractedSignature
            )
        } catch (_: Exception) {
            // 解析失败（非合法 JSON），且若包含大括号等特征时避免原样倾倒整段 JSON
            if (rawPayload.contains("\"event_type\"") || rawPayload.contains("\"interaction\"")) {
                ProjectedChatContent(text = "")
            } else {
                ProjectedChatContent(text = rawPayload)
            }
        }

        return projected
    }

    /**
     * 智能识别并解析排版方案工坊卡片数据 (用于对标 Claude Artifacts 的主流呈现方式)
     */
    fun parseLayoutArtifact(rawPayload: String): LayoutArtifactData? {
        if (!rawPayload.contains("apply_view_layout") && !rawPayload.contains("blocks")) {
            return null
        }

        val argsObj = extractLayoutToolArgs(rawPayload)
        // 门禁铁律：必须包含非空的 blocks 数组才认定为合法的工坊卡片数据
        val blocksArr = argsObj?.get("blocks")?.jsonArray
        if (blocksArr.isNullOrEmpty()) {
            return null
        }

        val viewName = argsObj["viewName"]?.jsonPrimitive?.contentOrNull
            ?: Regex("""(?:\\?"|")viewName(?:\\?"|")\s*:\s*(?:\\?"|")([^"\\]+)""").find(rawPayload)?.groupValues?.get(1)
            ?: "Main"
        val desc = argsObj["description"]?.jsonPrimitive?.contentOrNull
            ?: Regex("""(?:\\?"|")description(?:\\?"|")\s*:\s*(?:\\?"|")([^"\\]+)""").find(rawPayload)?.groupValues?.get(1)
            ?: "已完成界面结构规划与图元排版。"

        val width = argsObj["width"]?.jsonPrimitive?.contentOrNull
            ?: Regex("""(?:\\?"|")width(?:\\?"|")\s*:\s*(\d+)""").find(rawPayload)?.groupValues?.get(1)
            ?: "1920"
        val height = argsObj["height"]?.jsonPrimitive?.contentOrNull
            ?: Regex("""(?:\\?"|")height(?:\\?"|")\s*:\s*(\d+)""").find(rawPayload)?.groupValues?.get(1)
            ?: "1080"

        val modules = mutableListOf<LayoutModuleSummary>()
        for (item in blocksArr.take(15)) {
            val obj = item.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: continue
            val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: "BLOCK"
            val assetName = obj["assetFileName"]?.jsonPrimitive?.contentOrNull
            modules.add(
                LayoutModuleSummary(
                    title = id,
                    typeName = type,
                    detailCount = assetName ?: (if (type == "COMPONENT" || type == "CONTAINER") "组合容器" else null)
                )
            )
        }

        return LayoutArtifactData(
            viewName = viewName,
            resolution = "$width × $height",
            description = desc,
            modules = modules,
            rawJsonSnippet = rawPayload.take(3000)
        )
    }

    /**
     * 从原始报文中反序列化提取 edit_view_layout / apply_view_layout 工具调用的原生 arguments 参数对象 (保持 100% 真实入参，杜绝硬编码篡改)
     */
    fun extractLayoutToolArgs(rawPayload: String): JsonObject? {
        if (!rawPayload.contains("edit_view_layout") && !rawPayload.contains("apply_view_layout") && !rawPayload.contains("operations") && !rawPayload.contains("blocks")) {
            return null
        }

        // 0. 优先使用统一工具分发器精准组装的官方 Interactions 流式/非流式入参
        try {
            val fcs = AiToolExecutionDispatcher.extractFunctionCallRecords(rawPayload, "")
            val fc = fcs.firstOrNull { it.name == "edit_view_layout" || it.name == "apply_view_layout" }
            if (fc != null && fc.argsJson.isNotBlank()) {
                val parsed = com.uiforge.utils.looseJson.parseToJsonElement(fc.argsJson)
                if (parsed is JsonObject && (parsed.containsKey("operations") || parsed.containsKey("blocks") || parsed.containsKey("elements"))) {
                    return parsed
                }
            }
        } catch (_: Exception) {}

        // 1. 尝试使用 looseJson 整体反序列化并深层检索
        try {
            val root = com.uiforge.utils.looseJson.parseToJsonElement(rawPayload)
            val foundArgs = findLayoutArgsRecursive(root)
            if (foundArgs != null) return foundArgs
        } catch (_: Exception) {}

        // 2. 尝试从 Markdown 代码块中提取
        try {
            val codeBlockRegex = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
            for (match in codeBlockRegex.findAll(rawPayload)) {
                val snippet = match.groupValues[1].trim()
                if (snippet.startsWith("{") && (snippet.contains("operations") || snippet.contains("blocks") || snippet.contains("elements"))) {
                    val parsed = com.uiforge.utils.looseJson.parseToJsonElement(snippet)
                    if (parsed is JsonObject) {
                        if (parsed.containsKey("operations") || parsed.containsKey("blocks") || parsed.containsKey("elements")) return parsed
                        val inner = parsed["arguments"]?.jsonObject ?: parsed["args"]?.jsonObject
                        if (inner != null && (inner.containsKey("operations") || inner.containsKey("blocks") || inner.containsKey("elements"))) return inner
                    }
                }
            }
        } catch (_: Exception) {}

        // 3. 尝试从 arguments_delta 或 arguments 内部提取未转义的 JSON
        try {
            val argsPattern = Regex("""(?:\\?"|")arguments(?:\\?"|")\s*:\s*"([\s\S]*?)",\s*(?:\\?"|")type(?:\\?"|")""")
            val match = argsPattern.find(rawPayload)
            if (match != null) {
                val unescaped = match.groupValues[1]
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\")
                    .replace("\\n", "\n")
                val parsed = com.uiforge.utils.looseJson.parseToJsonElement(unescaped)
                if (parsed is JsonObject && (parsed.containsKey("operations") || parsed.containsKey("blocks") || parsed.containsKey("elements"))) {
                    return parsed
                }
            }
        } catch (_: Exception) {}

        return null
    }

    private fun findLayoutArgsRecursive(element: JsonElement): JsonObject? {
        if (element is JsonObject) {
            // 直接检查是否是 arguments 载体本身
            if ((element.containsKey("operations") || element.containsKey("blocks") || element.containsKey("elements")) &&
                (element.containsKey("viewName") || element.containsKey("width") || element.containsKey("mode"))) {
                return element
            }
            // 检查 call / tool_call / function_call
            val callObj = element["call"]?.jsonObject
                ?: element["tool_call"]?.jsonObject
                ?: element["function_call"]?.jsonObject
                ?: element["functionCall"]?.jsonObject
            if (callObj != null) {
                val name = callObj["name"]?.jsonPrimitive?.contentOrNull
                if (name == "edit_view_layout" || name == "apply_view_layout" || name.isNullOrBlank()) {
                    val args = callObj["arguments"] ?: callObj["args"] ?: callObj["parameters"]
                    if (args is JsonObject && (args.containsKey("operations") || args.containsKey("blocks") || args.containsKey("elements"))) {
                        return args
                    } else if (args is JsonPrimitive && args.isString) {
                        try {
                            val parsed = com.uiforge.utils.looseJson.parseToJsonElement(args.content)
                            if (parsed is JsonObject && (parsed.containsKey("operations") || parsed.containsKey("blocks") || parsed.containsKey("elements"))) return parsed
                        } catch (_: Exception) {}
                    }
                }
            }
            // 遍历所有子项
            for (value in element.values) {
                val res = findLayoutArgsRecursive(value)
                if (res != null) return res
            }
        } else if (element is JsonArray) {
            for (item in element) {
                val res = findLayoutArgsRecursive(item)
                if (res != null) return res
            }
        }
        return null
    }

    /**
     * 提取纯净且格式化的排版 JSON 字符串 (美化缩进，供代码框高亮呈现)
     */
    private fun extractCleanJsonString(raw: String, fallbackViewName: String, desc: String): String {
        val detectedWidth = Regex("""(?:\\?"|")width(?:\\?"|")\s*:\s*(\d+)""").find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 1920
        val detectedHeight = Regex("""(?:\\?"|")height(?:\\?"|")\s*:\s*(\d+)""").find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 1080

        // 1. 优先通过平衡括号从报文中提取完整的 blocks 数组并重组为标准排版规范 JSON
        try {
            val blocksIdx = raw.indexOf("blocks")
            if (blocksIdx >= 0) {
                val arrayStart = raw.indexOf('[', blocksIdx)
                if (arrayStart >= 0) {
                    var depth = 0
                    var end = -1
                    for (i in arrayStart until raw.length) {
                        val c = raw[i]
                        if (c == '[') depth++
                        else if (c == ']') {
                            depth--
                            if (depth == 0) {
                                end = i
                                break
                            }
                        }
                    }
                    if (end > arrayStart) {
                        val rawArray = raw.substring(arrayStart, end + 1).replace("\\\"", "\"")
                        return try {
                            val parsedArray = com.uiforge.utils.looseJson.parseToJsonElement(rawArray)
                            val wrapperObj = buildJsonObject {
                                put("viewName", fallbackViewName)
                                put("width", detectedWidth)
                                put("height", detectedHeight)
                                put("description", desc)
                                put("blocks", parsedArray)
                            }
                            jsonPrettyParser.encodeToString(wrapperObj)
                        } catch (_: Exception) {
                            "{\n  \"viewName\": \"$fallbackViewName\",\n  \"width\": $detectedWidth,\n  \"height\": $detectedHeight,\n  \"description\": \"$desc\",\n  \"blocks\": $rawArray\n}"
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        // 2. 尝试从 arguments_delta 或 arguments 内部提取 JSON
        try {
            val argsPattern = Regex("""(?:\\?"|")arguments(?:\\?"|")\s*:\s*"([\s\S]*?)",\s*(?:\\?"|")type(?:\\?"|")""")
            val match = argsPattern.find(raw)
            if (match != null) {
                val unescaped = match.groupValues[1]
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\")
                    .replace("\\n", "\n")
                val parsed = jsonParser.parseToJsonElement(unescaped)
                return jsonPrettyParser.encodeToString(parsed)
            }
        } catch (_: Exception) {}

        return ""
    }
}
