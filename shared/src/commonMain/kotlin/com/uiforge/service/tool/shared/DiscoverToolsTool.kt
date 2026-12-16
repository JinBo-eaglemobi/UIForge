package com.uiforge.service.tool.shared

import kotlinx.serialization.json.*
import com.uiforge.manager.ConfigManager
import com.uiforge.model.ai.AiModelRole
import com.uiforge.service.ai.AiModelRegistry
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolExposurePolicy
import com.uiforge.service.tool.ToolGatePolicyEvaluator
import com.uiforge.service.tool.ToolHub
import com.uiforge.service.tool.ToolResult

/**
 * 双通道唯一的全量被动发现与工具检索元工具 (discover_tools)。
 *
 * 彻底合并并废弃原有的 [search_tools] 与 [list_tools]，作为唯一被动发现入口：
 * 1. 开箱即用：未传参数时列出系统中全量注册工具概览；
 * 2. 类别定向：支持按 [category] 一键筛选特定业务域（如 'asset', 'view', 'template' 等）；
 * 3. 关键词检索：支持单词 [query] 或列表 [queries] 进行并发模糊匹配；
 * 4. 紧凑精简：仅下发名称、分类、描述与简短参数名摘要，杜绝冗长 JsonSchema 浪费 Token。
 */
class DiscoverToolsTool : ToolDefinition {

    override val name: String = "discover_tools"

    override val description: String =
        "Discover and search all registered tools in the system. Filter by business category or search by functional keywords (query/queries). Returns tool names, categories, descriptions, required fields, and parameter schemas."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = true,
        idempotentHint = true
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("category") {
                put("type", "string")
                putJsonArray("enum") {
                    add("asset")
                    add("view")
                    add("template")
                    add("runtime")
                    add("interaction")
                    add("discovery")
                }
                put(
                    "description",
                    "Optional: Filter by tool domain category: 'asset' (image generation/matting/slicing/library), 'view' (block CRUD, layout, geometry, annotated screenshot), 'template' (project/template CRUD, spritesheet pipeline), 'runtime' (UI snapshot, runtime status, job polling), 'interaction' (user dialogs, toast, UI automation), 'discovery' (skills, project files, web fetch, time)."
                )
            }
            putJsonObject("query") {
                put("type", "string")
                put("description", "Optional: Search keywords (e.g. 'slice', 'atlas', 'screenshot', 'session'), comma or space separated. Lists all tools if both category and query are omitted.")
            }
            putJsonObject("queries") {
                put("type", "array")
                put("items", buildJsonObject { put("type", "string") })
                put(
                    "description",
                    "Optional: Array of search keywords or intents (e.g. ['slice', 'template']) to match and merge results in one call."
                )
            }
        }
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val categoryInput = arguments["category"]?.jsonPrimitive?.contentOrNull
        val normalizedCategory = ToolCategoryDictionary.normalizeCategory(categoryInput)

        // Extract and expand search keywords with English synonyms
        val rawKeywords = mutableSetOf<String>()
        arguments["queries"]?.jsonArray?.forEach { element ->
            element.jsonPrimitive.contentOrNull?.trim()?.lowercase()?.takeIf { it.isNotBlank() }?.let {
                rawKeywords.add(it)
            }
        }
        arguments["query"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase()?.let { rawQuery ->
            rawQuery.split(',', '，', ';', '；', ' ').map { it.trim() }.filter { it.isNotBlank() }.forEach {
                rawKeywords.add(it)
            }
        }
        val expandedKeywords = expandKeywords(rawKeywords)

        ToolGatePolicyEvaluator.ensureLoaded()
        val activeImageModel = ConfigManager().loadKey("DEFAULT_IMAGE_GEN_MODEL")?.ifBlank { null }
            ?: AiModelRegistry.getDefaultModelId(AiModelRole.IMAGE)
        val blockedTools = ToolGatePolicyEvaluator.evaluateBlockedTools(
            activeChatModel = null,
            activeImageModel = activeImageModel
        ).keys

        val allTools = ToolHub.getAllTools().filter {
            it.name !in ToolExposurePolicy.EXCLUDED_AI_TOOL_NAMES && it.name !in blockedTools
        }

        val matchedTools = allTools.filter { tool ->
            val toolCat = ToolCategoryDictionary.getToolCategory(tool.name)

            val matchCategory = normalizedCategory.isNullOrBlank() || toolCat == normalizedCategory
            if (!matchCategory) return@filter false

            if (expandedKeywords.isEmpty()) {
                true
            } else {
                val nameLower = tool.name.lowercase()
                val descLower = tool.description.lowercase()
                expandedKeywords.any { kw ->
                    nameLower.contains(kw) || descLower.contains(kw) || toolCat.contains(kw)
                }
            }
        }

        val resultArray = buildJsonArray {
            matchedTools.forEach { tool ->
                val requiredKeys = tool.inputSchema["required"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?: emptyList()
                val propertiesObj = tool.inputSchema["properties"]?.jsonObject

                addJsonObject {
                    put("name", tool.name)
                    put("category", ToolCategoryDictionary.getToolCategory(tool.name))
                    put("description", tool.description)
                    if (requiredKeys.isNotEmpty()) {
                        put("required", buildJsonArray { requiredKeys.forEach { add(it) } })
                    }
                    if (propertiesObj != null && propertiesObj.isNotEmpty()) {
                        put("parameters", buildJsonObject {
                            propertiesObj.forEach { (paramName, paramSchema) ->
                                val pObj = paramSchema as? JsonObject
                                put(paramName, buildJsonObject {
                                    pObj?.get("type")?.let { put("type", it) }
                                    pObj?.get("enum")?.let { put("enum", it) }
                                    val rawDesc = pObj?.get("description")?.jsonPrimitive?.contentOrNull
                                    if (!rawDesc.isNullOrBlank()) {
                                        put("description", if (rawDesc.length > 140) rawDesc.take(137) + "..." else rawDesc)
                                    }
                                })
                            }
                        })
                    }
                }
            }
        }

        val response = buildJsonObject {
            if (normalizedCategory != null) {
                put("category", normalizedCategory)
            }
            if (rawKeywords.isNotEmpty()) {
                put("keywords", buildJsonArray { rawKeywords.forEach { add(it) } })
            }
            put("total", resultArray.size)
            put("tools", resultArray)
        }

        return ToolResult.success(response.toString())
    }

    private fun expandKeywords(keywords: Set<String>): Set<String> {
        if (keywords.isEmpty()) return emptySet()
        val result = keywords.toMutableSet()
        for (kw in keywords) {
            for (group in SYNONYM_GROUPS) {
                if (group.any { it == kw || it.contains(kw) || kw.contains(it) }) {
                    result.addAll(group)
                }
            }
        }
        return result
    }

    companion object {
        private val SYNONYM_GROUPS: List<Set<String>> = listOf(
            setOf("slice", "crop", "atlas", "spritesheet", "sheet", "cutout", "matting", "split"),
            setOf("file", "dir", "directory", "folder", "list", "read", "ls"),
            setOf("layout", "view", "block", "ui", "canvas", "element", "node"),
            setOf("template", "project", "page", "create", "save"),
            setOf("snapshot", "screenshot", "capture", "preview", "render"),
            setOf("ask", "confirm", "choice", "question", "dialog", "notify"),
            setOf("session", "chat", "history", "traffic", "log")
        )
    }
}
