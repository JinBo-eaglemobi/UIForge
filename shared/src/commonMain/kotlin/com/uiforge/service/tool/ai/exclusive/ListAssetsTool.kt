package com.uiforge.service.tool.ai.exclusive

import kotlinx.serialization.json.*
import com.uiforge.manager.ConfigManager
import com.uiforge.service.mcp.McpUiActionPipeline
import com.uiforge.service.studio.StudioAssetManagerService
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import com.uiforge.utils.LocalFileStorage

/**
 * 查询当前项目中用来拼接界面的素材资产清单工具（统一复用 StudioAssetManagerService.loadLibrary）。
 */
class ListAssetsTool(
    private val fileStorage: LocalFileStorage = LocalFileStorage()
) : ToolDefinition {
    override val name: String = "list_assets"
    override val description: String =
        "List prepared visual assets in the project asset library. Returns fileName, dimensions (width x height), asset hash, and folder/category so you can bind them via assetHash or assetFileName in edit_view_layout."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = true,
        idempotentHint = true
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("projectName", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Project ID/name. Defaults to the currently active UI Studio project if omitted.")
            })
            put("query", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Fuzzy search filter by asset name or file name.")
            })
            put("category", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Filter by category tag (e.g. 'button', 'icon', 'symbol', 'default').")
            })
            put("folder", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Filter by folder name or relative path (e.g. 'game', 'ui/buttons'). Case-insensitive; also supports parent directory prefix matching (e.g. 'god_cup' matches 'god_cup/ui') and trailing folder name matching (e.g. 'buttons' matches 'ui/buttons'). Leading and trailing slashes are ignored.")
            })
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val activeProj = McpUiActionPipeline.getActiveUiStudioViewModel()?.state?.project?.projectId
        val projName = arguments["projectName"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }
            ?: activeProj?.ifBlank { null }
            ?: ConfigManager().loadKey("CURRENT_ACTIVE_PROJECT")?.ifBlank { null }
            ?: "DefaultProject"

        val query = arguments["query"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase()
        val categoryFilter = arguments["category"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase()
        val folderFilter = arguments["folder"]?.jsonPrimitive?.contentOrNull?.trim()?.trim('/', '\\')?.lowercase()?.ifBlank { null }

        onProgress?.invoke(0.2f, "正在检索项目 [$projName] 的素材资产清单...")
        val library = StudioAssetManagerService.loadLibrary(projName, fileStorage, preferActiveMemory = true)
        if (library.items.isEmpty()) {
            return ToolResult.success(
                buildJsonObject {
                    put("total", 0)
                    put("projectName", projName)
                    put("assets", buildJsonArray {})
                    put("message", "当前项目 [$projName] 素材库为空或未找到素材。")
                }.toString()
            )
        }

        val filteredItems = library.items.filter { item ->
            val fileName = item.relativePath.substringAfterLast("/").substringAfterLast("\\")
            val folderPath = item.folderId?.let { library.getFolderDisplayPath(it) } ?: ""

            val matchQuery = query.isNullOrBlank() ||
                item.name.lowercase().contains(query) ||
                fileName.lowercase().contains(query) ||
                folderPath.lowercase().contains(query)

            val matchCategory = categoryFilter.isNullOrBlank() ||
                item.category.lowercase() == categoryFilter

            val lowerFolderPath = folderPath.lowercase()
            val matchFolder = folderFilter.isNullOrBlank() ||
                lowerFolderPath == folderFilter ||
                lowerFolderPath.startsWith("$folderFilter/") ||
                lowerFolderPath.endsWith("/$folderFilter")

            matchQuery && matchCategory && matchFolder
        }

        onProgress?.invoke(0.8f, "正在组装素材资产数据 (共 ${filteredItems.size} 项)...")

        val assetArray = buildJsonArray {
            filteredItems.forEach { item ->
                val fileName = item.relativePath.substringAfterLast("/").substringAfterLast("\\")
                val folderPath = item.folderId?.let { library.getFolderDisplayPath(it) }?.ifBlank { "default" } ?: "default"
                add(
                    buildJsonObject {
                        put("fileName", fileName)
                        put("name", item.name)
                        put("hash", item.hash)
                        put("width", item.width)
                        put("height", item.height)
                        put("category", item.category)
                        put("folder", folderPath)
                    }
                )
            }
        }

        val summaryLines = filteredItems.joinToString("\n") { item ->
            val fileName = item.relativePath.substringAfterLast("/").substringAfterLast("\\")
            val folderPath = item.folderId?.let { library.getFolderDisplayPath(it) }?.ifBlank { "root" } ?: "root"
            "- [$fileName] (${item.width}x${item.height}) hash: ${item.hash} | 目录: $folderPath"
        }

        val responseJson = buildJsonObject {
            put("total", filteredItems.size)
            put("projectName", projName)
            put("assets", assetArray)
            put(
                "summary",
                "项目 [$projName] 共有 ${filteredItems.size} 个可用来拼接界面的素材资产：\n$summaryLines\n\n提示：在 edit_view_layout 装配图元时，可通过 assetFileName=\"<文件名>\" 或 assetHash=\"<哈希>\" 直接绑定对应素材。"
            )
        }

        onProgress?.invoke(1.0f, "素材清单查询完成")
        return ToolResult.success(responseJson.toString())
    }
}
