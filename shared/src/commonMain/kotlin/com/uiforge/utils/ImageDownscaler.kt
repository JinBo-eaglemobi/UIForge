package com.uiforge.utils

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * 模型视觉回传降采样器：把截图 / 切片压缩为长边受限的 WEBP Data URI，
 * 供工具结果以图片 part 回传模型（避免 base64 以文本形式进入 Token 结算）。
 */
object ImageDownscaler {
    const val MODEL_FEEDBACK_MAX_EDGE = 768

    private const val TAG = "ImageDownscaler"
    private const val DEFAULT_QUALITY = 80
    private const val DATA_URI_PREFIX = "data:"
    private const val BASE64_META = "base64"

    @OptIn(ExperimentalEncodingApi::class)
    suspend fun downscaleToDataUri(
        bytes: ByteArray,
        maxEdge: Int = MODEL_FEEDBACK_MAX_EDGE,
        quality: Int = DEFAULT_QUALITY
    ): String? = withContext(Dispatchers.Default) {
        if (bytes.isEmpty()) return@withContext null
        try {
            val source = Image.makeFromEncoded(bytes)
            val srcW = source.width
            val srcH = source.height
            if (srcW <= 0 || srcH <= 0) return@withContext null
            val longestEdge = maxOf(srcW, srcH)
            val scale = if (longestEdge > maxEdge) maxEdge.toFloat() / longestEdge else 1f
            val dstW = maxOf(1, (srcW * scale).toInt())
            val dstH = maxOf(1, (srcH * scale).toInt())
            val surface = Surface.makeRasterN32Premul(dstW, dstH)
            val filter = FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)
            val paint = Paint().apply { isAntiAlias = true }
            surface.canvas.drawImageRect(
                source,
                Rect.makeWH(srcW.toFloat(), srcH.toFloat()),
                Rect.makeWH(dstW.toFloat(), dstH.toFloat()),
                filter,
                paint,
                true
            )
            val compact = compressToCompactImage(surface.makeImageSnapshot(), quality.coerceIn(1, 100))
            if (compact.bytes.isEmpty()) return@withContext null
            "data:${compact.mimeType};$BASE64_META,${Base64.encode(compact.bytes)}"
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w(TAG, "模型回传图片降采样失败: ${e.message}")
            null
        }
    }

    fun decodeDataUri(uri: String): Pair<String, String>? {
        if (!uri.startsWith(DATA_URI_PREFIX)) return null
        val commaIndex = uri.indexOf(',')
        if (commaIndex <= DATA_URI_PREFIX.length) return null
        val meta = uri.substring(DATA_URI_PREFIX.length, commaIndex)
        val mime = meta.substringBefore(';')
        if (mime.isBlank() || !meta.substringAfter(';', "").equals(BASE64_META, ignoreCase = true)) return null
        return try {
            mime to uri.substring(commaIndex + 1)
        } catch (_: Exception) {
            null
        }
    }
}
