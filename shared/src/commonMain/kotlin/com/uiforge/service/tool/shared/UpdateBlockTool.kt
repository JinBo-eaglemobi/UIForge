package com.uiforge.service.tool.shared

import kotlinx.serialization.json.*
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.model.ui.*
import com.uiforge.service.studio.StudioAssetManagerService
import com.uiforge.service.studio.UiStudioLayoutService
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.looseJson

/**
 * 更新 UI Studio 图元属性与元数据工具（100% 复用 UiStudioLayoutService.updateStudioBlock 公用函数）
 */
class UpdateBlockTool(
    private val repository: TemplateRepository = TemplateRepository(),
    private val fileStorage: LocalFileStorage = LocalFileStorage()
) : ToolDefinition {

    override val name: String = "update_block"

    override val description: String =
        "Update properties of a specific UI block in a UI Studio project view, including bounds, component type, assetHash/assetFileName binding, parentId reparenting, isVisible (editor layer), visible (exported UI runtime visibility), and opacity."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = false,
        destructiveHint = true
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("projectName", buildJsonObject {
                put("type", "string")
                put("description", "Target project name.")
            })
            put("viewName", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Target view ID (e.g. 'MainPage').")
            })
            put("id", buildJsonObject {
                put("type", "string")
                put("description", "Unique ID of the target block.")
            })
            put("type", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Block component type (e.g. 'VIEW', 'BUTTON', 'IMAGE', 'TEXT').")
            })
            put("assetHash", buildJsonObject {
                put("type", "string")
                put("description", "Optional: UI Studio asset SHA-256 hash; pass empty string \"\" to unbind.")
            })
            put("assetFileName", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Asset library filename (e.g. 'icon_gem.png') to automatically match and bind its hash.")
            })
            put("parentId", buildJsonObject {
                put("type", "string")
                put("description", "Optional: New parent container block ID. Pass \"\" or \"null\" to move to page root.")
            })
            put("isVisible", buildJsonObject {
                put("type", "boolean")
                put("description", "Optional: Editor-only layer visibility on canvas and preview (never exported to UI JSON).")
            })
            put("visible", buildJsonObject {
                put("type", "boolean")
                put("description", "Optional: Exported UI runtime visibility (FGObject visible, default true). Independent from editor layer isVisible.")
            })
            put("opacity", buildJsonObject {
                put("type", "number")
                put("description", "Optional: Independent opacity (0.0 ~ 1.0).")
            })
            put("bounds", buildJsonObject {
                put("description", "Optional: Local relative coordinates and size as [left, top, right, bottom] or { left, top, right, bottom }.")
            })
            put("cropRect", buildJsonObject {
                put("description", "Optional: Local crop region as [left, top, right, bottom] or { left, top, right, bottom }.")
            })
        })
        put("required", buildJsonArray {
            add("projectName")
            add("id")
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val rawProjectName = arguments["projectName"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: return ToolResult.error("参数 'projectName' 不能为空")
        val targetId = arguments["id"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: return ToolResult.error("参数 'id' 不能为空")
        val viewNameArg = arguments["viewName"]?.jsonPrimitive?.contentOrNull?.trim()

        val assetHashArg = arguments["assetHash"]?.jsonPrimitive?.contentOrNull
        val assetFileNameArg = arguments["assetFileName"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val parentIdArg = arguments["parentId"]?.jsonPrimitive?.contentOrNull
        val isVisibleArg = arguments["isVisible"]?.jsonPrimitive?.booleanOrNull
        val visibleArg = arguments["visible"]?.jsonPrimitive?.booleanOrNull
        val opacityArg = arguments["opacity"]?.jsonPrimitive?.floatOrNull?.coerceIn(0f, 1f)
        val targetType = arguments["type"]?.jsonPrimitive?.contentOrNull?.let {
            runCatching { UIBlockType.valueOf(it.uppercase()) }.getOrNull()
        }

        val parsedBounds = parseSerialRect(arguments["bounds"])
        val parsedCropRect = parseSerialRect(arguments["cropRect"])

        var resolvedAssetHash: String? = null
        var shouldUpdateAssetHash = false

        if (assetHashArg != null) {
            shouldUpdateAssetHash = true
            resolvedAssetHash = if (assetHashArg.isBlank()) null else assetHashArg
        } else if (assetFileNameArg != null) {
            val library = StudioAssetManagerService.loadLibrary(rawProjectName, fileStorage, preferActiveMemory = true)
            val queryClean = assetFileNameArg.trim().lowercase()
            val matches = library.items.filter { item ->
                val pureName = item.name.lowercase()
                val fileName = item.relativePath.substringAfterLast('/').substringAfterLast('\\').lowercase()
                pureName == queryClean || fileName == queryClean ||
                    pureName == queryClean.substringBeforeLast('.') ||
                    fileName.substringBeforeLast('.') == queryClean.substringBeforeLast('.')
            }
            if (matches.isEmpty()) {
                return ToolResult.error("在素材库中未找到名称匹配 '$assetFileNameArg' 的切片素材")
            }
            if (matches.size > 1) {
                val candidateList = matches.joinToString(", ") { "${it.name} [hash=${it.hash}]" }
                return ToolResult.error("在素材库中匹配到多个同名切片 ($candidateList)，请传入具体的 'assetHash' 以消除歧义")
            }
            shouldUpdateAssetHash = true
            resolvedAssetHash = matches.first().hash
        }

        val res = UiStudioLayoutService.updateStudioBlock(
            projectName = rawProjectName,
            viewName = viewNameArg,
            id = targetId,
            parentId = parentIdArg,
            hasExplicitBounds = parsedBounds != null,
            repository = repository,
            recordUndo = true,
            syncActiveWorkspace = true
        ) { existing ->
            var updated = existing
            if (shouldUpdateAssetHash) updated = updated.copy(assetHash = resolvedAssetHash)
            isVisibleArg?.let { updated = updated.copy(isVisible = it) }
            opacityArg?.let { updated = updated.copy(opacity = it) }
            targetType?.let { updated = updated.copy(type = it) }
            if (targetType != null || visibleArg != null) {
                updated = updated.copy(
                    properties = UiStudioLayoutService.withCommonProperties(updated.properties, updated.type) { c ->
                        if (visibleArg != null) c.copy(visible = visibleArg) else c
                    }
                )
            }
            parsedBounds?.let { updated = updated.copy(bounds = it) }
            parsedCropRect?.let { updated = updated.copy(cropRect = it) }
            updated
        }

        return res.fold(
            onSuccess = { (viewId, updatedBlock) ->
                ToolResult.text(buildJsonObject {
                    put("success", true)
                    put("viewId", viewId)
                    put("updatedBlock", looseJson.encodeToJsonElement(updatedBlock))
                }.toString())
            },
            onFailure = { err -> ToolResult.error(err.message ?: "更新图元失败") }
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
