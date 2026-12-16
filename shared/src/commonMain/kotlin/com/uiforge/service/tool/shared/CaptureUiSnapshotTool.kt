package com.uiforge.service.tool.shared

import androidx.compose.ui.unit.IntRect
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import com.uiforge.AppWindowHolder
import com.uiforge.accessibility.ComposeAccessibilityGateway
import com.uiforge.captureActiveScreenShot
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.service.mcp.McpUiActionPipeline
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import com.uiforge.utils.ImageCacheManager
import com.uiforge.utils.UiGeometryHelper
import com.uiforge.utils.bindParents
import com.uiforge.utils.compressToCompactImage
import com.uiforge.utils.findBlockById
import kotlin.io.encoding.Base64

/**
 * 应用界面原生快照截图工具（供 AI 调试、视觉审查与状态对账）
 *
 * 截取对象为应用内部 Compose 视图层 (离屏重绘，界面最小化或后台运行同样有效，绝不截取操作系统桌面)，
 * 支持按原生语义节点/图元 (targetNodeId) 或视口像素区域 (region) 精准裁剪特写，亦可缺省截取整窗全貌。
 */
class CaptureUiSnapshotTool : ToolDefinition {

    override val name: String = "capture_ui_snapshot"

    override val description: String =
        "Capture an offscreen Compose snapshot of the live application window (works even when minimized); the screenshot is automatically returned to you as a downscaled thumbnail for visual verification. Accepts ONLY two parameters: targetNodeId (semantic node selector or block ID to crop around its bounds) and region (absolute window pixel crop { left, top, right, bottom }); parameters such as viewName, pageId or projectName are not supported. For page-level offscreen rendering use compose_page_screenshot instead."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = true,
        idempotentHint = true
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("targetNodeId", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Semantic node selector or block ID (e.g. numeric ID, 'block_xxx', visible text) to crop around its bounds.")
            })
            put("region", buildJsonObject {
                put("type", "object")
                put("description", "Optional: Absolute window pixel crop region { left, top, right, bottom }.")
                put("properties", buildJsonObject {
                    put("left", buildJsonObject { put("type", "number"); put("description", "Left X coordinate in pixels.") })
                    put("top", buildJsonObject { put("type", "number"); put("description", "Top Y coordinate in pixels.") })
                    put("right", buildJsonObject { put("type", "number"); put("description", "Right X coordinate in pixels.") })
                    put("bottom", buildJsonObject { put("type", "number"); put("description", "Bottom Y coordinate in pixels.") })
                })
            })
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        // 解析裁剪区域：原生语义节点/图元优先，其次显式像素区域，均缺省则整窗
        val nodeId = arguments["targetNodeId"]?.jsonPrimitive?.contentOrNull
        var blockFilePrefix: String? = null
        val studioVm = McpUiActionPipeline.getActiveUiStudioViewModel()
        val nodeRegion: Pair<IntRect, String>? = nodeId?.let { id ->
            val cleanId = id.removePrefix("block_")
            val st = studioVm?.state
            val rootBlocks = st?.activeContainerBlock?.children ?: st?.currentView?.blocks ?: emptyList()
            val allBlocks = rootBlocks.bindParents()
            val targetBlock = allBlocks.findBlockById(cleanId) as? UIStudioBlock
            if (targetBlock != null) {
                // 携带模块类型与唯一 ID，例如 block_button_btn_spin
                blockFilePrefix = "block_${targetBlock.type.name.lowercase()}_$cleanId"
                val r = UiGeometryHelper.getBlockCropRegionInWindow(targetBlock, paddingPx = 32)
                r to "图元 [$cleanId] 视口区域 (${r.width}x${r.height}px)"
            } else {
                blockFilePrefix = "node_$cleanId"
                ComposeAccessibilityGateway.getNodeBounds(id)?.let { bounds ->
                    IntRect(bounds.left.toInt(), bounds.top.toInt(), bounds.right.toInt(), bounds.bottom.toInt()) to "语义节点 [$id] 区域 (${bounds.width.toInt()}x${bounds.height.toInt()}px)"
                } ?: return ToolResult.error("未找到目标节点或图元: $id")
            }
        }
        val pixelRegion = (arguments["region"] as? JsonObject)?.let { jo ->
            fun field(fieldName: String) = jo[fieldName]?.jsonPrimitive?.doubleOrNull
            val l = field("left"); val t = field("top"); val r = field("right"); val b = field("bottom")
            if (l == null || t == null || r == null || b == null) null
            else IntRect(l.toInt(), t.toInt(), r.toInt(), b.toInt()) to "像素区域 [${l.toInt()},${t.toInt()} → ${r.toInt()},${b.toInt()}]"
        }
        val (region, regionDesc) = nodeRegion ?: pixelRegion ?: (null to "整窗画面")

        onProgress?.invoke(0.3f, "正在离屏渲染应用窗口 ($regionDesc)...")
        val shotBytes = AppWindowHolder.captureWindowBytes(region)
            // 兜底：窗口未就绪时降级为物理屏幕抓取 (仅整窗模式)
            ?: (if (region == null) captureActiveScreenShot() else null)
            ?: return ToolResult.error("应用窗口未就绪或区域无效，截图失败")

        onProgress?.invoke(0.7f, "正在压缩编码 (WEBP 优先) 并缓存到磁盘...")
        // 统一走公共工具压缩中枢：携带图元唯一 ID 与语义化名称，彻底消除无名匿名缓存
        val prefix = blockFilePrefix ?: if (region != null) "ui_region" else "ui_snapshot"
        val compact = compressToCompactImage(shotBytes)
        val currentProjectName = studioVm?.state?.project?.projectId?.takeIf { it.isNotBlank() }
        val cachedPath = ImageCacheManager.saveCache(prefix, compact, projectName = currentProjectName)

        val b64 = Base64.encode(compact.bytes)
        onProgress?.invoke(1.0f, "应用界面画面快照捕获就绪")

        return ToolResult.image(
            base64Data = b64,
            mimeType = compact.mimeType,
            message = "📸 应用界面快照完成 [$regionDesc] (${compact.extension.uppercase()} 压缩, ${compact.bytes.size / 1024}KB)，磁盘缓存: $cachedPath"
        )
    }
}
