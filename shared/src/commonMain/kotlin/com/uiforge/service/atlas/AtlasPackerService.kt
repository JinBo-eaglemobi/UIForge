package com.uiforge.service.atlas

import com.uiforge.model.export.AtlasMetadataFormat
import com.uiforge.utils.AppLogger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.impl.use

/**
 * 跨平台 Skia 图集打包服务 (AtlasPackerService)。
 *
 * 复用项目内置的 `org.jetbrains.skia` 引擎完成图像解码、离屏透明大图合成与 PNG 编码，
 * 配合 [MaxRectsBinPacker] 实现零新增第三方依赖的全平台图集导出能力。
 */
object AtlasPackerService {

    private const val TAG = "AtlasPackerService"
    private val prettyJson = Json { prettyPrint = true; encodeDefaults = true }

    /**
     * 将多张切片图片打包合并为一张或多张图集 PNG 及配套描述文件（支持单配置多图 / 一图一配置双模式）。
     *
     * @param inputs 输入切片列表
     * @param maxSize 单张图集最大宽高限制（像素）
     * @param padding 切片间安全像素间距
     * @param powerOfTwo 是否强制 2 的幂次方尺寸（默认 false，使用紧凑 NPOT 尺寸）
     * @param autoPage 超出单张图集最大尺寸时是否自动分页（默认 true）
     * @param forceSquare 是否强制图集宽高相等为正方形（默认 false）
     * @param allowRotation 是否允许切片旋转 90 度以获得更高利用率（默认 false）
     * @param trimTransparent 是否裁切切片周边的纯透明像素空白（默认 true）
     * @param metadataFormat 图集描述文件格式（JSON 或 libGDX/Spine `.atlas`）
     * @param singleMetadata 是否所有图集图片共用单个坐标配置文件（默认 true）
     * @param baseName 输出图集文件名前缀（默认 `"atlas"`）
     * @param extrude 边缘像素复制宽度（默认 1，对齐 FairyGUI Extend.COPY 防止线性过滤黑边）
     * @param premultipliedAlpha 是否执行 Alpha 预乘处理（默认 false，使用 Straight / 非预乘 Alpha）
     * @param extractAlpha 是否分离 Alpha 通道并导出独立的 !a.png 灰度图（默认 false）
     * @return 完整打包结果（含图集图片页及可选共用坐标配置文件）
     */
    fun packBundle(
        inputs: List<AtlasSpriteInput>,
        maxSize: Int = 2048,
        padding: Int = 0,
        powerOfTwo: Boolean = false,
        autoPage: Boolean = true,
        forceSquare: Boolean = false,
        allowRotation: Boolean = false,
        trimTransparent: Boolean = true,
        metadataFormat: AtlasMetadataFormat = AtlasMetadataFormat.JSON,
        singleMetadata: Boolean = true,
        baseName: String = "atlas",
        extrude: Int = 1,
        premultipliedAlpha: Boolean = false,
        extractAlpha: Boolean = false
    ): AtlasPackResult {
        if (inputs.isEmpty()) {
            AppLogger.d(TAG, "[图集打包] 输入切片为空，返回空结果")
            return AtlasPackResult(emptyList())
        }
        val safeExtrude = extrude.coerceAtLeast(0)
        val alphaType = if (premultipliedAlpha) ColorAlphaType.PREMUL else ColorAlphaType.UNPREMUL
        AppLogger.i(TAG, "[图集打包] 开始图集打包: inputCount=${inputs.size}, maxSize=$maxSize, padding=$padding, extrude=$safeExtrude, premul=$premultipliedAlpha, extractAlpha=$extractAlpha, singleMetadata=$singleMetadata, format=${metadataFormat.name}")

        // 1. 使用 Skia 解码所有有效切片并记录尺寸（可选透明裁剪）
        val decodedMap = LinkedHashMap<String, Image>(inputs.size)
        val sizeItems = ArrayList<AtlasSizeItem>(inputs.size)

        try {
            for (input in inputs) {
                if (input.bytes.isEmpty() || decodedMap.containsKey(input.name)) continue
                val img = runCatching { Image.makeFromEncoded(input.bytes) }.getOrNull() ?: continue
                if (img.width <= 0 || img.height <= 0) {
                    img.close()
                    continue
                }
                decodedMap[input.name] = img

                if (trimTransparent) {
                    val trim = computeTrimBounds(img)
                    sizeItems.add(
                        AtlasSizeItem(
                            name = input.name,
                            width = trim.width,
                            height = trim.height,
                            trimmed = trim.trimmed,
                            offsetX = trim.x,
                            offsetY = trim.y,
                            origWidth = img.width,
                            origHeight = img.height
                        )
                    )
                } else {
                    sizeItems.add(
                        AtlasSizeItem(
                            name = input.name,
                            width = img.width,
                            height = img.height,
                            trimmed = false,
                            offsetX = 0,
                            offsetY = 0,
                            origWidth = img.width,
                            origHeight = img.height
                        )
                    )
                }
            }

            if (sizeItems.isEmpty()) {
                AppLogger.w(TAG, "[图集打包] 有效切片数量为 0，返回空结果: inputCount=${inputs.size}")
                return AtlasPackResult(emptyList())
            }

            // 2. 构建外扩装箱尺寸并执行 MaxRects 多页矩形装箱
            val sizeItemsMap = sizeItems.associateBy { it.name }
            val packedSizeItems = if (safeExtrude > 0) {
                sizeItems.map { item ->
                    item.copy(
                        width = item.width + safeExtrude * 2,
                        height = item.height + safeExtrude * 2
                    )
                }
            } else {
                sizeItems
            }

            val rawPageLayouts = MaxRectsBinPacker.pack(
                items = packedSizeItems,
                maxWidth = maxSize,
                maxHeight = maxSize,
                padding = padding,
                powerOfTwo = powerOfTwo,
                autoPage = autoPage,
                forceSquare = forceSquare,
                allowRotation = allowRotation
            )

            // 装箱后还原内部切片坐标（偏移 +safeExtrude，尺寸恢复原始 trimmed 宽高）
            val pageLayouts = rawPageLayouts.map { rawLayout ->
                val remappedFrames = rawLayout.frames.map { frame ->
                    val origItem = sizeItemsMap[frame.name]
                        ?: error("切片未找到对应尺寸条目: ${frame.name}")
                    frame.copy(
                        x = frame.x + safeExtrude,
                        y = frame.y + safeExtrude,
                        width = origItem.width,
                        height = origItem.height,
                        rotated = frame.rotated,
                        trimmed = origItem.trimmed,
                        offsetX = origItem.offsetX,
                        offsetY = origItem.offsetY,
                        origWidth = origItem.origWidth,
                        origHeight = origItem.origHeight
                    )
                }
                AtlasPageLayout(
                    width = rawLayout.width,
                    height = rawLayout.height,
                    frames = remappedFrames
                )
            }

            val metaExt = when (metadataFormat) {
                AtlasMetadataFormat.JSON -> "json"
                AtlasMetadataFormat.LIBGDX_ATLAS -> "atlas"
            }

            // 3. 逐页离屏合成并编码为 PNG（像素级搬运 + 边缘复制 + 可选 Alpha 分离）
            val packResult = if (singleMetadata) {
                val sharedMetaFileName = "$baseName.$metaExt"
                val pages = pageLayouts.mapIndexed { index, layout ->
                    val imageFileName = "${baseName}_${index + 1}.png"
                    val rendered = renderAtlasImages(layout, decodedMap, safeExtrude, alphaType, extractAlpha)
                    val alphaImageFileName = if (extractAlpha) "${baseName}_${index + 1}!a.png" else null
                    AtlasPageResult(
                        pageIndex = index,
                        imageFileName = imageFileName,
                        metaFileName = sharedMetaFileName,
                        width = layout.width,
                        height = layout.height,
                        pngBytes = rendered.mainPng,
                        metaContent = "",
                        frames = layout.frames,
                        alphaImageFileName = alphaImageFileName,
                        alphaPngBytes = rendered.alphaPng
                    )
                }
                val sharedMetaContent = when (metadataFormat) {
                    AtlasMetadataFormat.JSON -> buildMultiPageTexturePackerJson(pages)
                    AtlasMetadataFormat.LIBGDX_ATLAS -> pages.joinToString("\n\n") { page ->
                        buildLibGdxAtlasText(page.imageFileName, AtlasPageLayout(page.width, page.height, page.frames)).trimEnd()
                    } + "\n"
                }
                AtlasPackResult(
                    pages = pages,
                    sharedMetaFileName = sharedMetaFileName,
                    sharedMetaContent = sharedMetaContent
                )
            } else {
                val pages = pageLayouts.mapIndexed { index, layout ->
                    val imageFileName = "${baseName}_${index + 1}.png"
                    val metaFileName = "${baseName}_${index + 1}.$metaExt"
                    val rendered = renderAtlasImages(layout, decodedMap, safeExtrude, alphaType, extractAlpha)
                    val alphaImageFileName = if (extractAlpha) "${baseName}_${index + 1}!a.png" else null
                    val metaContent = when (metadataFormat) {
                        AtlasMetadataFormat.JSON -> buildTexturePackerJson(imageFileName, layout)
                        AtlasMetadataFormat.LIBGDX_ATLAS -> buildLibGdxAtlasText(imageFileName, layout)
                    }
                    AtlasPageResult(
                        pageIndex = index,
                        imageFileName = imageFileName,
                        metaFileName = metaFileName,
                        width = layout.width,
                        height = layout.height,
                        pngBytes = rendered.mainPng,
                        metaContent = metaContent,
                        frames = layout.frames,
                        alphaImageFileName = alphaImageFileName,
                        alphaPngBytes = rendered.alphaPng
                    )
                }
                AtlasPackResult(pages = pages)
            }
            AppLogger.i(TAG, "[图集打包] 图集打包完成: pageCount=${packResult.pages.size}, inputCount=${inputs.size}, baseName=$baseName")
            return packResult
        } finally {
            // 释放全部已解码的 Skia 原生图像资源
            decodedMap.values.forEach { runCatching { it.close() } }
        }
    }

    /**
     * 兼容旧版按页返回列表的打包入口（等价于一图一配置模式）。
     */
    fun pack(
        inputs: List<AtlasSpriteInput>,
        maxSize: Int = 2048,
        padding: Int = 0,
        powerOfTwo: Boolean = false,
        autoPage: Boolean = true,
        forceSquare: Boolean = false,
        allowRotation: Boolean = false,
        trimTransparent: Boolean = true,
        metadataFormat: AtlasMetadataFormat = AtlasMetadataFormat.JSON,
        baseName: String = "atlas",
        extrude: Int = 1,
        premultipliedAlpha: Boolean = false,
        extractAlpha: Boolean = false
    ): List<AtlasPageResult> {
        AppLogger.d(TAG, "[单页图集打包] 触发单页图集打包: inputCount=${inputs.size}, maxSize=$maxSize")
        val result = packBundle(
            inputs = inputs,
            maxSize = maxSize,
            padding = padding,
            powerOfTwo = powerOfTwo,
            autoPage = autoPage,
            forceSquare = forceSquare,
            allowRotation = allowRotation,
            trimTransparent = trimTransparent,
            metadataFormat = metadataFormat,
            singleMetadata = false,
            baseName = baseName,
            extrude = extrude,
            premultipliedAlpha = premultipliedAlpha,
            extractAlpha = extractAlpha
        ).pages
        AppLogger.d(TAG, "[单页图集打包] 单页图集打包完成: pageCount=${result.size}")
        return result
    }

    private data class TrimBounds(
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
        val trimmed: Boolean
    )

    /**
     * 读取图像像素以分析非透明边界，计算裁剪区域。
     */
    private fun computeTrimBounds(image: Image): TrimBounds {
        val w = image.width
        val h = image.height
        if (w <= 0 || h <= 0) return TrimBounds(0, 0, 1, 1, trimmed = false)

        val info = ImageInfo(w, h, ColorType.RGBA_8888, ColorAlphaType.PREMUL)
        val bitmap = Bitmap().apply { allocPixels(info) }
        val bytes = try {
            val success = image.readPixels(bitmap, 0, 0)
            if (success) {
                bitmap.readPixels(info, w * 4, 0, 0)
            } else {
                null
            }
        } finally {
            bitmap.close()
        }

        if (bytes == null || bytes.isEmpty()) {
            return TrimBounds(0, 0, w, h, trimmed = false)
        }

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1

        for (y in 0 until h) {
            val rowOffset = y * w * 4
            for (x in 0 until w) {
                val alpha = bytes[rowOffset + x * 4 + 3].toInt() and 0xFF
                if (alpha > 0) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        // 若整张全透明，返回 TrimBounds(0, 0, 1, 1, trimmed = true)
        if (maxX < 0 || maxY < 0) {
            return TrimBounds(0, 0, 1, 1, trimmed = true)
        }

        // 若 minX == 0 && minY == 0 && maxX == w - 1 && maxY == h - 1，trimmed = false；否则 trimmed = true，cropW = maxX - minX + 1，cropH = maxY - minY + 1
        return if (minX == 0 && minY == 0 && maxX == w - 1 && maxY == h - 1) {
            TrimBounds(0, 0, w, h, trimmed = false)
        } else {
            TrimBounds(
                x = minX,
                y = minY,
                width = maxX - minX + 1,
                height = maxY - minY + 1,
                trimmed = true
            )
        }
    }

    private data class RenderedAtlasImages(
        val mainPng: ByteArray,
        val alphaPng: ByteArray?
    )

    private fun readImagePixels(image: Image, alphaType: ColorAlphaType): ByteArray? {
        val w = image.width
        val h = image.height
        if (w <= 0 || h <= 0) return null
        val info = ImageInfo(w, h, ColorType.RGBA_8888, alphaType)
        val bitmap = Bitmap().apply { allocPixels(info) }
        return try {
            val success = image.readPixels(bitmap, 0, 0)
            if (success) {
                bitmap.readPixels(info, w * 4, 0, 0)
            } else {
                null
            }
        } finally {
            bitmap.close()
        }
    }

    private fun encodePng(bytes: ByteArray, width: Int, height: Int, alphaType: ColorAlphaType): ByteArray {
        val info = ImageInfo(width, height, ColorType.RGBA_8888, alphaType)
        return Image.makeRaster(info, bytes, width * 4).use { img ->
            val data = img.encodeToData(EncodedImageFormat.PNG)
                ?: error("Skia 编码图集 PNG 失败")
            data.use { it.bytes }
        }
    }

    /**
     * 使用像素级合成方式将切片绘制到 RGBA_8888 缓冲区，支持 1px 边缘复制与 Alpha 通道分离。
     */
    private fun renderAtlasImages(
        layout: AtlasPageLayout,
        images: Map<String, Image>,
        safeExtrude: Int,
        alphaType: ColorAlphaType,
        extractAlpha: Boolean
    ): RenderedAtlasImages {
        val totalPixels = layout.width * layout.height
        val dstBytes = ByteArray(totalPixels * 4)

        for (frame in layout.frames) {
            val srcImage = images[frame.name] ?: continue
            val srcPixels = readImagePixels(srcImage, alphaType) ?: continue
            val srcW = srcImage.width
            val srcH = srcImage.height

            val dstW: Int
            val dstH: Int

            if (!frame.rotated) {
                dstW = frame.width
                dstH = frame.height
                for (sy in 0 until frame.height) {
                    val srcY = frame.offsetY + sy
                    if (srcY !in 0 until srcH) continue
                    val dstY = frame.y + sy
                    if (dstY !in 0 until layout.height) continue

                    val srcRowOffset = srcY * srcW * 4
                    val dstRowOffset = dstY * layout.width * 4

                    for (sx in 0 until frame.width) {
                        val srcX = frame.offsetX + sx
                        if (srcX !in 0 until srcW) continue
                        val dstX = frame.x + sx
                        if (dstX !in 0 until layout.width) continue

                        val sIdx = srcRowOffset + srcX * 4
                        val dIdx = dstRowOffset + dstX * 4
                        dstBytes[dIdx] = srcPixels[sIdx]
                        dstBytes[dIdx + 1] = srcPixels[sIdx + 1]
                        dstBytes[dIdx + 2] = srcPixels[sIdx + 2]
                        dstBytes[dIdx + 3] = srcPixels[sIdx + 3]
                    }
                }
            } else {
                // Rotated 90° clockwise: dstX = frame.x + (frame.height - 1 - sy), dstY = frame.y + sx
                dstW = frame.height
                dstH = frame.width
                for (sy in 0 until frame.height) {
                    val srcY = frame.offsetY + sy
                    if (srcY !in 0 until srcH) continue
                    val dstX = frame.x + (frame.height - 1 - sy)
                    if (dstX !in 0 until layout.width) continue

                    val srcRowOffset = srcY * srcW * 4

                    for (sx in 0 until frame.width) {
                        val srcX = frame.offsetX + sx
                        if (srcX !in 0 until srcW) continue
                        val dstY = frame.y + sx
                        if (dstY !in 0 until layout.height) continue

                        val sIdx = srcRowOffset + srcX * 4
                        val dIdx = (dstY * layout.width + dstX) * 4
                        dstBytes[dIdx] = srcPixels[sIdx]
                        dstBytes[dIdx + 1] = srcPixels[sIdx + 1]
                        dstBytes[dIdx + 2] = srcPixels[sIdx + 2]
                        dstBytes[dIdx + 3] = srcPixels[sIdx + 3]
                    }
                }
            }

            // FairyGUI 对齐的 Extend.COPY 边缘外扩
            if (safeExtrude > 0 && dstW > 0 && dstH > 0) {
                fun copyPixel(sX: Int, sY: Int, dX: Int, dY: Int) {
                    if (sX !in 0 until layout.width || sY !in 0 until layout.height) return
                    if (dX !in 0 until layout.width || dY !in 0 until layout.height) return
                    val sIdx = (sY * layout.width + sX) * 4
                    val dIdx = (dY * layout.width + dX) * 4
                    dstBytes[dIdx] = dstBytes[sIdx]
                    dstBytes[dIdx + 1] = dstBytes[sIdx + 1]
                    dstBytes[dIdx + 2] = dstBytes[sIdx + 2]
                    dstBytes[dIdx + 3] = dstBytes[sIdx + 3]
                }

                // 上下外扩边缘
                for (step in 1..safeExtrude) {
                    for (x in frame.x until frame.x + dstW) {
                        copyPixel(x, frame.y, x, frame.y - step)
                        copyPixel(x, frame.y + dstH - 1, x, frame.y + dstH - 1 + step)
                    }
                }

                // 左右外扩边缘
                for (step in 1..safeExtrude) {
                    for (y in frame.y until frame.y + dstH) {
                        copyPixel(frame.x, y, frame.x - step, y)
                        copyPixel(frame.x + dstW - 1, y, frame.x + dstW - 1 + step, y)
                    }
                }

                // 四个外扩角（safeExtrude × safeExtrude）
                for (dx in 1..safeExtrude) {
                    for (dy in 1..safeExtrude) {
                        copyPixel(frame.x, frame.y, frame.x - dx, frame.y - dy)
                        copyPixel(frame.x + dstW - 1, frame.y, frame.x + dstW - 1 + dx, frame.y - dy)
                        copyPixel(frame.x, frame.y + dstH - 1, frame.x - dx, frame.y + dstH - 1 + dy)
                        copyPixel(frame.x + dstW - 1, frame.y + dstH - 1, frame.x + dstW - 1 + dx, frame.y + dstH - 1 + dy)
                    }
                }
            }
        }

        return if (extractAlpha) {
            val alphaBytes = ByteArray(totalPixels * 4)
            val mainBytes = dstBytes.copyOf()
            for (i in 0 until totalPixels) {
                val idx = i * 4
                val a = dstBytes[idx + 3]
                alphaBytes[idx] = a
                alphaBytes[idx + 1] = a
                alphaBytes[idx + 2] = a
                alphaBytes[idx + 3] = 0xFF.toByte()
                mainBytes[idx + 3] = 0xFF.toByte()
            }
            val mainPng = encodePng(mainBytes, layout.width, layout.height, alphaType)
            val alphaPng = encodePng(alphaBytes, layout.width, layout.height, ColorAlphaType.UNPREMUL)
            RenderedAtlasImages(mainPng = mainPng, alphaPng = alphaPng)
        } else {
            val mainPng = encodePng(dstBytes, layout.width, layout.height, alphaType)
            RenderedAtlasImages(mainPng = mainPng, alphaPng = null)
        }
    }

    /**
     * 构建兼容 TexturePacker MultiAtlas / Phaser 3 的单配置文件多图集标准 JSON 描述文本。
     */
    private fun buildMultiPageTexturePackerJson(pages: List<AtlasPageResult>): String {
        val root = buildJsonObject {
            putJsonArray("textures") {
                for (page in pages) {
                    addJsonObject {
                        put("image", page.imageFileName)
                        put("format", "RGBA8888")
                        putJsonObject("size") {
                            put("w", page.width)
                            put("h", page.height)
                        }
                        put("scale", 1)
                        putJsonArray("frames") {
                            for (f in page.frames) {
                                addJsonObject {
                                    put("filename", f.name)
                                    putJsonObject("frame") {
                                        put("x", f.x)
                                        put("y", f.y)
                                        put("w", f.width)
                                        put("h", f.height)
                                    }
                                    put("rotated", f.rotated)
                                    put("trimmed", f.trimmed)
                                    putJsonObject("spriteSourceSize") {
                                        put("x", f.offsetX)
                                        put("y", f.offsetY)
                                        put("w", f.width)
                                        put("h", f.height)
                                    }
                                    putJsonObject("sourceSize") {
                                        put("w", f.origWidth)
                                        put("h", f.origHeight)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            putJsonObject("meta") {
                put("app", "UIForge")
                put("version", "1.0")
            }
        }
        return prettyJson.encodeToString(root)
    }

    /**
     * 构建兼容 TexturePacker / PixiJS / LayaAir 的标准 JSON Hash 图集描述文本。
     */
    private fun buildTexturePackerJson(imageFileName: String, layout: AtlasPageLayout): String {
        val root = buildJsonObject {
            putJsonObject("frames") {
                for (f in layout.frames) {
                    putJsonObject(f.name) {
                        putJsonObject("frame") {
                            put("x", f.x)
                            put("y", f.y)
                            put("w", f.width)
                            put("h", f.height)
                        }
                        put("rotated", f.rotated)
                        put("trimmed", f.trimmed)
                        putJsonObject("spriteSourceSize") {
                            put("x", f.offsetX)
                            put("y", f.offsetY)
                            put("w", f.width)
                            put("h", f.height)
                        }
                        putJsonObject("sourceSize") {
                            put("w", f.origWidth)
                            put("h", f.origHeight)
                        }
                    }
                }
            }
            putJsonObject("meta") {
                put("app", "UIForge")
                put("version", "1.0")
                put("image", imageFileName)
                put("format", "RGBA8888")
                putJsonObject("size") {
                    put("w", layout.width)
                    put("h", layout.height)
                }
                put("scale", "1")
            }
        }
        return prettyJson.encodeToString(root)
    }

    /**
     * 构建兼容 libGDX / Spine 的标准文本 `.atlas` 描述文件内容。
     */
    private fun buildLibGdxAtlasText(imageFileName: String, layout: AtlasPageLayout): String {
        val sb = StringBuilder()
        sb.appendLine(imageFileName)
        sb.appendLine("size: ${layout.width},${layout.height}")
        sb.appendLine("format: RGBA8888")
        sb.appendLine("filter: Linear,Linear")
        sb.appendLine("repeat: none")
        for (f in layout.frames) {
            val cleanName = f.name.substringBeforeLast('.')
            sb.appendLine(cleanName)
            sb.appendLine("  rotate: ${f.rotated}")
            sb.appendLine("  xy: ${f.x}, ${f.y}")
            sb.appendLine("  size: ${f.width}, ${f.height}")
            sb.appendLine("  orig: ${f.origWidth}, ${f.origHeight}")
            sb.appendLine("  offset: ${f.offsetX}, ${f.origHeight - f.offsetY - f.height}")
            sb.appendLine("  index: -1")
        }
        return sb.toString()
    }
}
