package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.utils.readLocalFileBytes
import com.uiforge.utils.toImageBitmap

/**
 * 实时预览父容器中渲染各个子图元真实切片画面的微缩组件。
 *
 * 遵循一文件一 Composable 铁律，异步加载子图元切片图片并在微缩父容器画布中按局部坐标呈现真实视觉。
 *
 * @param assetPathResolver 哈希→素材相对路径解析器（素材库唯一账本）
 */
@Composable
fun UIStudioChildPreviewThumbnail(
    child: UIStudioBlock,
    scale: Float,
    inheritedOpacity: Float = 1.0f,
    assetPathResolver: (String?) -> String? = { null },
    assetUpdatedAtResolver: (String?) -> Long? = { null },
    modifier: Modifier = Modifier
) {
    // 哈希引用模型：图元仅持有 assetHash，路径由素材库动态解析
    val imagePath = assetPathResolver(child.assetHash)
    val assetUpdatedAt = assetUpdatedAtResolver(child.assetHash)

    var bitmap by remember(imagePath, child.id, assetUpdatedAt) {
        mutableStateOf<ImageBitmap?>(null)
    }

    LaunchedEffect(imagePath, child.id, assetUpdatedAt) {
        withContext(Dispatchers.Default) {
            val bytes = imagePath?.let { path ->
                readLocalFileBytes(path)
            }
            if (bytes != null) {
                bitmap = bytes.toImageBitmap()
            } else {
                bitmap = null
            }
        }
    }

    val childX = child.bounds.left * scale
    val childY = child.bounds.top * scale
    val childW = (child.bounds.right - child.bounds.left).coerceAtLeast(1f) * scale
    val childH = (child.bounds.bottom - child.bounds.top).coerceAtLeast(1f) * scale
    val childAlpha = (child.effectiveOpacity * inheritedOpacity).coerceIn(0.0f, 1.0f)
    val needsThumbnailLayer = child.effectiveScaleX != 1f || child.effectiveScaleY != 1f || childAlpha < 0.9999f

    Box(
        modifier = modifier
            .offset(x = childX.dp, y = childY.dp)
            .size(childW.dp, childH.dp)
            .then(
                if (needsThumbnailLayer) {
                    Modifier.graphicsLayer {
                        scaleX = child.effectiveScaleX
                        scaleY = child.effectiveScaleY
                        alpha = childAlpha
                    }
                } else Modifier
            )
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF38BDF8).copy(alpha = 0.25f))
                    .border(0.5.dp, Color(0xFF38BDF8), RoundedCornerShape(1.dp))
            )
        }
    }
}
