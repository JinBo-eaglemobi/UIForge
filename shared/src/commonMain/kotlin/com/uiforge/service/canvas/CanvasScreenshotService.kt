package com.uiforge.service.canvas

import androidx.compose.ui.unit.IntRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.uiforge.AppWindowHolder
import com.uiforge.data.TemplateFile
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.ImageScaleMode
import com.uiforge.model.ui.SerialRect
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.ui.component.chat.CommonChatAttachment
import com.uiforge.ui.uistudio.model.StudioBlendMode
import com.uiforge.utils.CompactImage
import com.uiforge.utils.ImageCacheManager
import com.uiforge.utils.compressToCompactImage
import com.uiforge.utils.readLocalFileBytes
import org.jetbrains.skia.*
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * 画布快照模式
 */
enum class CanvasSnapshotMode(val labelZh: String) {
    OFFSCREEN_COMPOSITE("纯净整页合成"),
    VIEWPORT_CLIP("当前视口截图")
}

/**
 * 画布快照核心服务：负责将 UI Studio 画布渲染为多模态附件图片
 */
class CanvasScreenshotService {

    private data class RenderEntry(
        val block: UIStudioBlock,
        val bounds: SerialRect,
        val alpha: Float,
        val clipRect: SerialRect?
    )

    private fun intersectRect(a: SerialRect?, b: SerialRect): SerialRect {
        if (a == null) return b
        val left = maxOf(a.left, b.left)
        val top = maxOf(a.top, b.top)
        val right = minOf(a.right, b.right).coerceAtLeast(left)
        val bottom = minOf(a.bottom, b.bottom).coerceAtLeast(top)
        return SerialRect(left, top, right, bottom)
    }

    /**
     * 捕获画布快照并生成标准 CommonChatAttachment 附件对象
     */
    suspend fun captureSnapshot(
        projectName: String,
        currentPage: UIStudioPage?,
        windowBounds: SerialRect?,
        mode: CanvasSnapshotMode = CanvasSnapshotMode.OFFSCREEN_COMPOSITE,
        assetPathResolver: (String?) -> String? = { null }
    ): CommonChatAttachment? = withContext(Dispatchers.Default) {
        if (currentPage == null) return@withContext null

        val compactImage: CompactImage = when (mode) {
            CanvasSnapshotMode.OFFSCREEN_COMPOSITE -> {
                renderPageToImage(currentPage, emptyList(), assetPathResolver) ?: return@withContext null
            }
            CanvasSnapshotMode.VIEWPORT_CLIP -> {
                captureViewportPhysicalClip(windowBounds) ?: return@withContext null
            }
        }

        val filePrefix = "canvas_snap_${currentPage.id}_${mode.name.lowercase()}"
        val cachedPath = ImageCacheManager.saveCache(
            prefix = filePrefix,
            image = compactImage,
            projectName = projectName
        )

        val w = currentPage.width.toInt()
        val h = currentPage.height.toInt()
        val displayName = "🎨 画布快照: ${currentPage.id} (${w}×${h})"

        CommonChatAttachment(
            name = displayName,
            mimeType = compactImage.mimeType,
            bytes = compactImage.bytes,
            localUri = cachedPath,
            preferCloudUpload = true
        )
    }

    /**
     * 公用函数：纯本地 Skia 离屏图元 1:1 拼装渲染（支持递归解析 targetPageId 引用的子页面，不受缩放和视口裁剪影响）
     * 供聊天框「截取画布」与外部工具 ComposePageScreenshotTool 共同调用。
     */
    suspend fun renderPageToImage(
        page: UIStudioPage,
        availablePages: List<UIStudioPage> = emptyList(),
        assetPathResolver: (String?) -> String?
    ): CompactImage? {
        val width = page.width.toInt().coerceAtLeast(100)
        val height = page.height.toInt().coerceAtLeast(100)

        val surface = Surface.makeRasterN32Premul(width, height)
        val canvas = surface.canvas

        // 1. 绘制深色背景底色
        val bgPaint = Paint().apply { color = 0xFF0F172A.toInt() }
        canvas.drawRect(Rect.makeWH(width.toFloat(), height.toFloat()), bgPaint)

        // 2. 收集所有可见图元及其绝对坐标（递归支持 targetPageId 子页面动态投影）
        val allBlocksWithBounds = mutableListOf<RenderEntry>()
        fun collect(
            blocks: List<UIStudioBlock>,
            offsetX: Float,
            offsetY: Float,
            visitedPages: Set<String>,
            inheritedOpacity: Float = 1.0f,
            parentClipRect: SerialRect? = null
        ) {
            for (b in blocks) {
                if (!b.isVisible) continue
                val absLeft = offsetX + b.bounds.left
                val absTop = offsetY + b.bounds.top
                val absRect = SerialRect(absLeft, absTop, absLeft + b.bounds.width, absTop + b.bounds.height)
                val effectiveAlpha = (b.effectiveOpacity * inheritedOpacity).coerceIn(0.0f, 1.0f)
                allBlocksWithBounds.add(RenderEntry(b, absRect, effectiveAlpha, parentClipRect))

                val targetId = b.targetPageId
                val listProps = b.properties as? BlockProperties.ListProperties
                if (b.type == UIBlockType.LIST) {
                    val shouldClip = listProps != null && (listProps.overflow == 1 || listProps.overflow == 2 || listProps.scrollType >= 0)
                    val childClip = if (shouldClip) intersectRect(parentClipRect, absRect) else parentClipRect
                    if (listProps != null && listProps.listItems.isNotEmpty()) {
                        val placements = ListPreviewExpander.computePlacements(
                            listBlock = b,
                            listProps = listProps,
                            availablePages = availablePages,
                            visitedPageIds = visitedPages
                        )
                        for (placement in placements) {
                            val previewBlocks = ListPreviewExpander.applyItemDataToBlocks(
                                blocks = placement.page.blocks,
                                page = placement.page,
                                targetWidth = placement.targetWidth,
                                targetHeight = placement.targetHeight,
                                itemData = placement.itemData
                            )
                            collect(
                                previewBlocks,
                                absLeft + placement.relLeft,
                                absTop + placement.relTop,
                                visitedPages + placement.page.id,
                                effectiveAlpha,
                                childClip
                            )
                        }
                    }
                } else if (!targetId.isNullOrBlank()) {
                    val refPage = availablePages.find { it.id == targetId }
                    if (refPage != null && targetId !in visitedPages) {
                        collect(refPage.blocks, absLeft, absTop, visitedPages + targetId, effectiveAlpha, parentClipRect)
                    } else if (b.children.isNotEmpty()) {
                        collect(b.children, absLeft, absTop, visitedPages, effectiveAlpha, parentClipRect)
                    }
                } else if (b.children.isNotEmpty()) {
                    collect(b.children, absLeft, absTop, visitedPages, effectiveAlpha, parentClipRect)
                }
            }
        }
        collect(page.blocks, 0f, 0f, setOf(page.id))

        // 3. 按绝对坐标渲染图元贴图
        val imageCache = mutableMapOf<String, Image>()
        val placeholderPaint = Paint().apply {
            color = 0x22FFFFFF
            mode = PaintMode.STROKE
            strokeWidth = 2f
        }

        for (entry in allBlocksWithBounds) {
            val block = entry.block
            val bounds = entry.bounds
            val effectiveAlpha = entry.alpha
            val clip = entry.clipRect
            val saved = if (clip != null) {
                val s = canvas.save()
                canvas.clipRect(Rect.makeLTRB(clip.left, clip.top, clip.right, clip.bottom))
                s
            } else null
            try {
                val imgPath = assetPathResolver(block.assetHash)?.let { rel ->
                    TemplateFile(rel).getAbsolutePath()
                }

                if (!imgPath.isNullOrBlank()) {
                    val skiaImg = imageCache[imgPath] ?: run {
                        try {
                            val bytes = readLocalFileBytes(imgPath)
                            if (bytes != null) {
                                val img = Image.makeFromEncoded(bytes)
                                imageCache[imgPath] = img
                                img
                            } else null
                        } catch (_: Throwable) { null }
                    }

                    if (skiaImg != null) {
                        val imgProps = block.properties as? BlockProperties.ImageProperties
                        val scaleMode = imgProps?.scaleMode ?: ImageScaleMode.NONE
                        val dst = Rect.makeXYWH(bounds.left, bounds.top, bounds.width, bounds.height)
                        val paint = Paint().apply {
                            isAntiAlias = true
                            blendMode = StudioBlendMode.toSkia(block.properties?.common?.blendMode)
                            alpha = (effectiveAlpha * 255f).roundToInt().coerceIn(0, 255)
                        }
                        when (scaleMode) {
                            ImageScaleMode.NONE -> {
                                canvas.drawImageRect(skiaImg, dst, paint)
                            }
                            ImageScaleMode.NINE_PATCH -> {
                                val srcW = skiaImg.width.toFloat()
                                val srcH = skiaImg.height.toFloat()
                                val dstW = bounds.width
                                val dstH = bounds.height
                                if (srcW > 0f && srcH > 0f && dstW > 0f && dstH > 0f) {
                                    val patch = imgProps?.ninePatchConfig
                                    val sl = (patch?.left ?: 0).toFloat().coerceIn(0f, srcW)
                                    val sr = (patch?.right ?: 0).toFloat().coerceIn(0f, (srcW - sl).coerceAtLeast(0f))
                                    val st = (patch?.top ?: 0).toFloat().coerceIn(0f, srcH)
                                    val sb = (patch?.bottom ?: 0).toFloat().coerceIn(0f, (srcH - st).coerceAtLeast(0f))
                                    val dl = sl.coerceIn(0f, dstW)
                                    val dr = sr.coerceIn(0f, (dstW - dl).coerceAtLeast(0f))
                                    val dt = st.coerceIn(0f, dstH)
                                    val db = sb.coerceIn(0f, (dstH - dt).coerceAtLeast(0f))
                                    val scw = (srcW - sl - sr).coerceAtLeast(0f)
                                    val sch = (srcH - st - sb).coerceAtLeast(0f)
                                    val dcw = (dstW - dl - dr).coerceAtLeast(0f)
                                    val dch = (dstH - dt - db).coerceAtLeast(0f)

                                    val srcXs = floatArrayOf(0f, sl, sl + scw, srcW)
                                    val srcYs = floatArrayOf(0f, st, st + sch, srcH)
                                    val dstXs = floatArrayOf(bounds.left, bounds.left + dl, bounds.left + dl + dcw, bounds.left + dstW)
                                    val dstYs = floatArrayOf(bounds.top, bounds.top + dt, bounds.top + dt + dch, bounds.top + dstH)
                                    val filter = FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)
                                    for (row in 0..2) {
                                        for (col in 0..2) {
                                            val sw = srcXs[col + 1] - srcXs[col]
                                            val sh = srcYs[row + 1] - srcYs[row]
                                            val dw = dstXs[col + 1] - dstXs[col]
                                            val dh = dstYs[row + 1] - dstYs[row]
                                            if (sw > 0f && sh > 0f && dw > 0f && dh > 0f) {
                                                canvas.drawImageRect(
                                                    skiaImg,
                                                    Rect.makeXYWH(srcXs[col], srcYs[row], sw, sh),
                                                    Rect.makeXYWH(dstXs[col], dstYs[row], dw, dh),
                                                    filter,
                                                    paint,
                                                    true
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            ImageScaleMode.TILED -> {
                                val tileW = skiaImg.width.toFloat().coerceAtLeast(1f)
                                val tileH = skiaImg.height.toFloat().coerceAtLeast(1f)
                                val dstW = bounds.width
                                val dstH = bounds.height
                                if (dstW > 0f && dstH > 0f) {
                                    val cols = ceil(dstW / tileW).toInt().coerceAtLeast(1)
                                    val rows = ceil(dstH / tileH).toInt().coerceAtLeast(1)
                                    canvas.save()
                                    try {
                                        canvas.clipRect(dst)
                                        for (r in 0 until rows) {
                                            val y = bounds.top + r * tileH
                                            for (c in 0 until cols) {
                                                val x = bounds.left + c * tileW
                                                canvas.drawImageRect(
                                                    skiaImg,
                                                    Rect.makeXYWH(x, y, tileW, tileH),
                                                    paint
                                                )
                                            }
                                        }
                                    } finally {
                                        canvas.restore()
                                    }
                                }
                            }
                        }
                        continue
                    }
                }

                // 占位线框（仅针对非空容器的业务图元）
                val isContainerOnly = block.targetPageId != null || (block.assetHash == null && (block.type == com.uiforge.model.ui.UIBlockType.COMPONENT || block.type == com.uiforge.model.ui.UIBlockType.LIST || block.children.isNotEmpty()))
                if (!isContainerOnly) {
                    val dst = Rect.makeXYWH(bounds.left, bounds.top, bounds.width, bounds.height)
                    canvas.drawRect(dst, placeholderPaint)
                }
            } finally {
                if (saved != null) {
                    canvas.restoreToCount(saved)
                }
            }
        }

        val snapshot = surface.makeImageSnapshot()
        return compressToCompactImage(snapshot, quality = 85)
    }

    /**
     * 模式 B：通过 JVM SkiaLayer 截取视口真实屏幕画面
     */
    private suspend fun captureViewportPhysicalClip(windowBounds: SerialRect?): CompactImage? {
        val region = if (windowBounds != null) {
            IntRect(
                left = windowBounds.left.roundToInt(),
                top = windowBounds.top.roundToInt(),
                right = windowBounds.right.roundToInt(),
                bottom = windowBounds.bottom.roundToInt()
            )
        } else null

        val bytes = AppWindowHolder.captureWindowBytes(region) ?: return null
        return compressToCompactImage(bytes, quality = 85)
    }
}
