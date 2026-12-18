package com.uiforge.service.tool.shared

import androidx.compose.ui.unit.IntRect
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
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
import com.uiforge.utils.CompactImage
import com.uiforge.utils.ImageCacheManager
import com.uiforge.utils.UiGeometryHelper
import com.uiforge.utils.bindParents
import com.uiforge.utils.compressToCompactImage
import com.uiforge.utils.findBlockById
import kotlin.io.encoding.Base64

/**
 * 应用界面原生快照截图工具（供 AI 调试、视觉审查与状态对账）
 *
 * 支持两种模式：
 * 1. offscreen (默认)：Skia 离屏软件重绘 Compose 视图层 (界面最小化或后台运行同样有效，绝不截取操作系统桌面)；
 * 2. native：操作系统级物理窗口像素截图 (反映真实 GPU Swapchain 输出与窗口边框，需窗口可见或指定 bringToFront=true)。
 *
 * 支持按原生语义节点/图元 (targetNodeId) 或视口像素区域 (region) 精准裁剪特写，亦可缺省截取整窗全貌。
 */
class CaptureUiSnapshotTool(
    private val offscreenCapturer: (IntRect?) -> ByteArray? = { AppWindowHolder.captureWindowBytes(it) },
    private val nativeCapturer: (IntRect?, Boolean) -> Result<ByteArray> = { region, bringToFront ->
        AppWindowHolder.captureNativeWindowBytes(region, bringToFront)
    },
    private val screenFallbackCapturer: () -> ByteArray? = { captureActiveScreenShot() },
    private val imageCompressor: suspend (ByteArray) -> CompactImage = { compressToCompactImage(it) },
    private val imageSaver: suspend (String, CompactImage, String?) -> String? = { prefix, compact, projectName ->
        ImageCacheManager.saveCache(prefix, compact, projectName = projectName)
    }
) : ToolDefinition {

    override val name: String = "capture_ui_snapshot"

    override val description: String =
        "Capture live window snapshot. Prefer default mode='offscreen' (non-intrusive); " +
            "use mode='native' (prefer bringToFront=true) ONLY for severe rendering/flicker issues. " +
            "Params: targetNodeId, region {left,top,right,bottom}, mode, bringToFront. " +
            "Unsupported: viewName/pageId/projectName (use compose_page_screenshot for pages)."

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
            put("mode", buildJsonObject {
                put("type", "string")
                put("enum", buildJsonArray {
                    add(JsonPrimitive("offscreen"))
                    add(JsonPrimitive("native"))
                })
                put("description", "'offscreen' (default, preferred): Skia Compose capture, non-intrusive. 'native': OS window capture; use ONLY for severe GPU/rendering issues (prefer bringToFront=true).")
            })
            put("bringToFront", buildJsonObject {
                put("type", "boolean")
                put("description", "For mode='native' only; prefer true when using native to surface the window (default false).")
            })
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val mode = arguments["mode"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase() ?: "offscreen"
        if (mode !in setOf("offscreen", "native")) {
            return ToolResult.error("不支持的截图模式: $mode，仅支持 offscreen 或 native")
        }
        val bringToFront = arguments["bringToFront"]?.jsonPrimitive?.booleanOrNull ?: false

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

        val shotBytes: ByteArray
        val prefix: String
        val messagePrefix: String

        if (mode == "native") {
            onProgress?.invoke(0.3f, "正在执行原生应用窗口截图 ($regionDesc)...")
            val nativeResult = nativeCapturer(region, bringToFront)
            if (nativeResult.isFailure) {
                val err = nativeResult.exceptionOrNull()
                return ToolResult.error("原生应用窗口截图失败: ${err?.message ?: "窗口不可见或平台不支持"}")
            }
            shotBytes = nativeResult.getOrThrow()
            val basePrefix = blockFilePrefix ?: if (region != null) "ui_region" else "ui_snapshot"
            prefix = "${basePrefix}_native"
            messagePrefix = "📸 原生应用窗口截图完成"
        } else {
            onProgress?.invoke(0.3f, "正在离屏渲染应用窗口 ($regionDesc)...")
            shotBytes = offscreenCapturer(region)
                // 兜底：窗口未就绪时降级为物理屏幕抓取 (仅整窗模式)
                ?: (if (region == null) screenFallbackCapturer() else null)
                ?: return ToolResult.error("应用窗口未就绪或区域无效，截图失败")
            prefix = blockFilePrefix ?: if (region != null) "ui_region" else "ui_snapshot"
            messagePrefix = "📸 应用界面快照完成"
        }

        onProgress?.invoke(0.7f, "正在压缩编码 (WEBP 优先) 并缓存到磁盘...")
        val compact = imageCompressor(shotBytes)
        val currentProjectName = studioVm?.state?.project?.projectId?.takeIf { it.isNotBlank() }
        val cachedPath = imageSaver(prefix, compact, currentProjectName)

        val b64 = Base64.encode(compact.bytes)
        onProgress?.invoke(1.0f, if (mode == "native") "原生应用窗口截图捕获就绪" else "应用界面画面快照捕获就绪")

        return ToolResult.image(
            base64Data = b64,
            mimeType = compact.mimeType,
            message = "$messagePrefix [$regionDesc] (${compact.extension.uppercase()} 压缩, ${compact.bytes.size / 1024}KB)" +
                (cachedPath?.let { "，磁盘缓存: $it" } ?: "")
        )
    }
}
