package com.uiforge.service.tool.shared

import kotlinx.serialization.json.*
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.model.ui.SerialRect
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.service.studio.UiStudioLayoutService
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import com.uiforge.utils.looseJson

/**
 * 向指定 UI Studio 工程视图中新增图元组件块工具（100% 复用 UiStudioLayoutService.addStudioBlock 公用函数）
 */
class AddBlockTool(
    private val repository: TemplateRepository = TemplateRepository()
) : ToolDefinition {

    override val name: String = "add_block"

    override val description: String =
        "Add a new UI block to a UI Studio project view. Supports parent container placement (parentId) or root level, bounds, assetHash, and child page references, automatically syncing the active workspace."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = false,
        destructiveHint = false
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("projectName", buildJsonObject {
                put("type", "string")
                put("description", "Required: Target project name.")
            })
            put("viewName", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Target view ID (e.g. 'MainPage'). Defaults to the first view.")
            })
            put("parentId", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Parent container block ID. Omit to add at the view root.")
            })
            put("id", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Unique ID for the new block.")
            })
            put("type", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Block type such as VIEW, BUTTON, IMAGE, TEXT, etc. Default 'IMAGE'.")
            })
            put("bounds", buildJsonObject {
                put("description", "Required: Local relative rectangle as [left, top, right, bottom] array or { left, top, right, bottom } object.")
            })
            put("assetHash", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Asset slice hash to bind.")
            })
            put("targetPageId", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Referenced sibling page ID.")
            })
            put("insertIndex", buildJsonObject {
                put("type", "integer")
                put("description", "Optional: Insertion index. Appends to end by default.")
            })
        })
        put("required", buildJsonArray {
            add("projectName")
            add("bounds")
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val projectName = arguments["projectName"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult.error("参数 'projectName' 不能为空")
        val viewName = arguments["viewName"]?.jsonPrimitive?.contentOrNull?.trim()
        val localBounds = parseSerialRect(arguments["bounds"])
            ?: return ToolResult.error("参数 'bounds' 必须是 [left, top, right, bottom] 数组或包含 left, top, right, bottom 的对象")

        val parentId = arguments["parentId"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }
        val insertIndex = arguments["insertIndex"]?.jsonPrimitive?.intOrNull
        val typeStr = arguments["type"]?.jsonPrimitive?.contentOrNull ?: "IMAGE"
        val blockType = runCatching { UIBlockType.valueOf(typeStr.uppercase()) }.getOrDefault(UIBlockType.IMAGE)

        val rawId = arguments["id"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }
        val finalId = rawId ?: "${blockType.name.lowercase()}_${kotlin.random.Random.nextInt(1000, 9999)}"
        val assetHash = arguments["assetHash"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }
        val targetPageId = arguments["targetPageId"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }

        val newBlock = UIStudioBlock(
            id = finalId,
            type = if (targetPageId != null) UIBlockType.COMPONENT else blockType,
            bounds = localBounds,
            url = assetHash,
            targetPageId = targetPageId
        )

        val res = UiStudioLayoutService.addStudioBlock(
            projectName = projectName,
            viewName = viewName,
            parentId = parentId,
            block = newBlock,
            insertIndex = insertIndex,
            repository = repository,
            recordUndo = true,
            syncActiveWorkspace = true
        )

        return res.fold(
            onSuccess = { (viewId, added) ->
                ToolResult.text(buildJsonObject {
                    put("success", true)
                    put("viewId", viewId)
                    put("addedBlock", looseJson.encodeToJsonElement(added))
                    put("parentId", parentId)
                }.toString())
            },
            onFailure = { err -> ToolResult.error(err.message ?: "添加图元失败") }
        )
    }

    private fun parseSerialRect(element: JsonElement?): SerialRect? {
        if (element == null) return null
        if (element is JsonArray && element.size >= 4) {
            val l = element[0].jsonPrimitive.floatOrNull ?: return null
            val t = element[1].jsonPrimitive.floatOrNull ?: return null
            val r = element[2].jsonPrimitive.floatOrNull ?: return null
            val b = element[3].jsonPrimitive.floatOrNull ?: return null
            return SerialRect(l, t, r, b)
        }
        if (element is JsonObject) {
            val l = element["left"]?.jsonPrimitive?.floatOrNull ?: return null
            val t = element["top"]?.jsonPrimitive?.floatOrNull ?: return null
            val r = element["right"]?.jsonPrimitive?.floatOrNull ?: return null
            val b = element["bottom"]?.jsonPrimitive?.floatOrNull ?: return null
            return SerialRect(l, t, r, b)
        }
        return null
    }
}
