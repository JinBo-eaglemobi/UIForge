package com.uiforge.service.tool.shared

import kotlinx.serialization.json.*
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.service.canvas.CanvasScreenshotService
import com.uiforge.service.mcp.McpUiActionPipeline
import com.uiforge.service.studio.StudioAssetManagerService
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import com.uiforge.utils.ImageCacheManager
import com.uiforge.utils.LocalFileStorage
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * 离屏 Skia 真实图元拼装整页截图渲染工具（100% 复用 CanvasScreenshotService.renderPageToImage 公用函数）
 */
class ComposePageScreenshotTool(
    private val repository: TemplateRepository = TemplateRepository(),
    private val storage: LocalFileStorage = LocalFileStorage()
) : ToolDefinition {

    override val name: String = "compose_page_screenshot"

    override val description: String =
        "Render a complete UI Studio view page (including referenced sub-pages and bound textures) offscreen via Skia into a full-page screenshot. " +
            "The rendered image is automatically sent back to the model for visual comparison against the reference image."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = true,
        idempotentHint = true
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("projectName", buildJsonObject {
                put("type", "string")
                put("description", "Required: Target project name.")
            })
            put("pageId", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Target view ID to render (e.g. 'MainPage'). Defaults to the first view.")
            })
        })
        put("required", buildJsonArray { add("projectName") })
    }

    @OptIn(ExperimentalEncodingApi::class)
    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val projectName = arguments["projectName"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: return ToolResult.error("参数 'projectName' 不能为空")
        val targetPageId = arguments["pageId"]?.jsonPrimitive?.contentOrNull?.trim()

        onProgress?.invoke(0.2f, "正在加载工程视图与素材库...")
        val activeVm = McpUiActionPipeline.getActiveUiStudioViewModel()
        val activeProj = activeVm?.state?.project
        val sanitized = repository.sanitizeName(projectName)
        val state = if (activeProj != null && repository.sanitizeName(activeProj.projectId).equals(sanitized, ignoreCase = true)) {
            if (activeVm.state.unloadedPageIds.isNotEmpty()) {
                repository.hydrateUnloadedPages(activeProj, activeVm.state.unloadedPageIds)
            } else {
                activeProj
            }
        } else {
            repository.getTemplateByName(projectName)
                ?: return ToolResult.error("未找到工程 '$projectName'")
        }

        val page = if (!targetPageId.isNullOrBlank()) {
            state.studioPages.find { it.id.equals(targetPageId, ignoreCase = true) }
        } else {
            state.studioPages.firstOrNull()
        } ?: return ToolResult.error("在工程 '$projectName' 中未找到目标视图 '${targetPageId ?: "MainPage"}'")

        val assetLib = StudioAssetManagerService.loadLibrary(sanitized, storage, preferActiveMemory = true)
        val assetMap = assetLib.items.associateBy { it.hash }

        onProgress?.invoke(0.6f, "正在调用公用 Skia 离屏渲染引擎绘制视图 [${page.id}]...")
        val compactImage = CanvasScreenshotService().renderPageToImage(
            page = page,
            availablePages = state.studioPages,
            assetPathResolver = { hash -> if (hash != null) assetMap[hash]?.relativePath else null }
        ) ?: return ToolResult.error("离屏渲染视图 [${page.id}] 失败")

        val cachedPath = ImageCacheManager.saveCache(
            prefix = "page_render_${page.id}",
            image = compactImage,
            projectName = sanitized
        )

        val base64 = Base64.encode(compactImage.bytes)
        onProgress?.invoke(1.0f, "整页离屏渲染完成")
        return ToolResult.image(
            base64Data = base64,
            mimeType = compactImage.mimeType,
            message = "🎨 视图 [${page.id}] (${page.width.toInt()}×${page.height.toInt()}) 离屏拼装渲染完成 (${compactImage.bytes.size / 1024}KB)，缓存路径: $cachedPath"
        )
    }
}
