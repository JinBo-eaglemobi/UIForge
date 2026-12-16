package com.uiforge.service.tool.shared

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import com.uiforge.data.TemplateFile
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.manager.ConfigManager
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolContent
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import com.uiforge.ui.uistudio.model.UIAssetLibrary
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.asset.AssetManifestHelper
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * 批量获取素材资产详细信息与图像数据工具 (GetAssetsTool)。
 *
 * 核心契约：
 * 遵循资产唯一 Hash 驱动铁律，接收一组素材哈希 [assetHashes]，
 * 批量返回其完备规格（文件名、真实尺寸、推断角色、所属目录树路径、页面图元引用反查）
 * 以及可选的图像视觉内容（includeImageData=true 时按请求顺序最多 [MAX_INLINE_IMAGES] 张以 [ToolContent.Image] 附带，
 * 由分发器统一缩略后供大模型多模态视觉直接审阅材质，响应文本不含 base64）。
 */
class GetAssetsTool(
    private val fileStorage: LocalFileStorage = LocalFileStorage()
) : ToolDefinition {

    companion object {
        /** 单次调用最多附带为视觉内容的图片数量，超出部分仅返回元数据 */
        private const val MAX_INLINE_IMAGES = 8

        private const val IMAGE_NOTE =
            "Images are attached as visual content; base64 data is never returned in text."
    }

    override val name: String = "get_assets"

    override val description: String =
        "Batch query asset metadata (fileName, dimensions, role, folder, page references) by assetHashes. When includeImageData=true, matched images are automatically returned to you as visual content (auto-downscaled thumbnails, up to $MAX_INLINE_IMAGES images per call in request order); the response text never contains base64 data."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = true,
        idempotentHint = true
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("required", buildJsonArray {
            add("assetHashes")
        })
        put("properties", buildJsonObject {
            put("assetHashes", buildJsonObject {
                put("type", "array")
                put("description", "Required: List of immutable asset hashes to query.")
                put("items", buildJsonObject {
                    put("type", "string")
                })
            })
            put("includeImageData", buildJsonObject {
                put("type", "boolean")
                put("description", "Optional: Return matched images (up to $MAX_INLINE_IMAGES per call, in request order) as visual content thumbnails instead of text; each asset carries a 0-based imageIndex, default false.")
            })
            put("projectName", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Target project name. Defaults to the active project.")
            })
        })
    }

    @OptIn(ExperimentalEncodingApi::class)
    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult = withContext(Dispatchers.Default) {
        val projName = arguments["projectName"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }
            ?: ConfigManager().loadKey("CURRENT_ACTIVE_PROJECT")?.ifBlank { null }
            ?: "DefaultProject"

        val sanitized = projName.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")

        val rawHashes = arguments["assetHashes"]?.jsonArray?.mapNotNull {
            it.jsonPrimitive.contentOrNull?.trim()?.ifBlank { null }
        } ?: emptyList()

        if (rawHashes.isEmpty()) {
            return@withContext ToolResult(
                isError = true,
                content = listOf(ToolContent.Text(text = "❌ 参数 'assetHashes' 为空，必须传入至少一个素材唯一 Hash。"))
            )
        }

        val targetHashSet = rawHashes.toSet()
        val includeImage = arguments["includeImageData"]?.jsonPrimitive?.booleanOrNull ?: false

        onProgress?.invoke(0.2f, "正在检索工程 [$sanitized] 的素材库账本...")

        val library = com.uiforge.service.studio.StudioAssetManagerService.loadLibrary(
            projectName = sanitized,
            storage = fileStorage,
            preferActiveMemory = true
        )
        if (library.items.isEmpty()) {
            return@withContext ToolResult(
                isError = true,
                content = listOf(ToolContent.Text(text = "❌ 工程 [$sanitized] 素材库为空或未找到 asset_library.json 素材库账本。"))
            )
        }

        onProgress?.invoke(0.5f, "正在批量匹配 ${targetHashSet.size} 个素材哈希...")

        // 尝试加载当前工程的视图页面，用于反查图元对素材的引用
        val templateRepo = TemplateRepository(fileStorage)
        val project = templateRepo.getTemplateByName(sanitized)
        val usageMap = mutableMapOf<String, MutableList<JsonObject>>()

        project?.studioPages?.forEach { page: UIStudioPage ->
            fun scanBlock(block: UIStudioBlock) {
                val blockHash = block.assetHash
                if (!blockHash.isNullOrBlank() && blockHash in targetHashSet) {
                    val list = usageMap.getOrPut(blockHash) { mutableListOf() }
                    list.add(buildJsonObject {
                        put("viewId", page.id)
                        put("id", block.id)
                    })
                }
                block.children.forEach { scanBlock(it) }
            }
            page.blocks.forEach { scanBlock(it) }
        }

        val folderMap = library.folders.associateBy { it.id }
        // includeImageData=true 时按请求顺序排列命中项，使附图配额优先分配给请求靠前的素材
        val requestOrder = targetHashSet.toList()
        val matchedItems = library.items.filter { it.hash in targetHashSet }
            .let { hits -> if (includeImage) hits.sortedBy { requestOrder.indexOf(it.hash) } else hits }
        val attachedImages = mutableListOf<ToolContent.Image>()

        val assetsJsonArray = buildJsonArray {
            for (item in matchedItems) {
                val folder = item.folderId?.let { folderMap[it] }
                val folderDisplayPath = if (folder != null) library.getFolderDisplayPath(folder.id) else ""
                val role = AssetManifestHelper.inferAssetRole(item.name)
                val usedList = usageMap[item.hash] ?: emptyList()

                var imageIndex: Int? = null
                var imageOmitted = false
                if (includeImage && item.relativePath.isNotBlank()) {
                    if (attachedImages.size < MAX_INLINE_IMAGES) {
                        try {
                            val bytes = TemplateFile(item.relativePath).readBytes()
                            if (bytes != null && bytes.isNotEmpty()) {
                                val mime = when {
                                    item.relativePath.endsWith(".webp", ignoreCase = true) -> "image/webp"
                                    item.relativePath.endsWith(".jpg", ignoreCase = true) || item.relativePath.endsWith(".jpeg", ignoreCase = true) -> "image/jpeg"
                                    else -> "image/png"
                                }
                                attachedImages.add(ToolContent.Image(base64Data = Base64.encode(bytes), mimeType = mime))
                                imageIndex = attachedImages.size - 1
                            }
                        } catch (e: Exception) {
                            AppLogger.w("GetAssetsTool", "读取素材 [${item.name}] 图像数据失败: ${e.message}")
                        }
                    } else {
                        imageOmitted = true
                    }
                }

                add(buildJsonObject {
                    put("hash", item.hash)
                    put("name", item.name)
                    put("width", item.width)
                    put("height", item.height)
                    put("category", item.category)
                    if (role != null) {
                        put("role", role)
                    } else {
                        put("role", JsonNull)
                    }
                    put("folderId", item.folderId)
                    put("folderName", folder?.name ?: "根目录")
                    put("folderPath", folderDisplayPath.ifBlank { "/" })
                    put("usedInBlocks", JsonArray(usedList))
                    if (includeImage) {
                        put("imageIndex", imageIndex?.let { JsonPrimitive(it) } ?: JsonNull)
                        if (imageOmitted) {
                            put("imageOmitted", true)
                        }
                    }
                })
            }
        }

        onProgress?.invoke(1.0f, "检索完成，命中 ${matchedItems.size}/${targetHashSet.size} 个素材。")

        val notFoundHashes = targetHashSet - matchedItems.map { it.hash }.toSet()

        val resultJson = buildJsonObject {
            put("projectName", sanitized)
            put("requestedCount", targetHashSet.size)
            put("foundCount", matchedItems.size)
            put("assets", assetsJsonArray)
            if (includeImage) {
                put("attachedImageCount", attachedImages.size)
                put("imageNote", IMAGE_NOTE)
            }
            if (notFoundHashes.isNotEmpty()) {
                put("notFoundHashes", buildJsonArray {
                    notFoundHashes.forEach { add(it) }
                })
            }
        }

        ToolResult(content = buildList {
            add(ToolContent.Text(text = resultJson.toString()))
            if (includeImage) addAll(attachedImages)
        })
    }
}
