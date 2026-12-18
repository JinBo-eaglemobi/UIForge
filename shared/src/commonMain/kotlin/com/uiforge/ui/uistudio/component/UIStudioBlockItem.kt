package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.uistudio_asset_missing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.uiforge.model.ui.ImageScaleMode
import com.uiforge.model.ui.SerialRect
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.BlockProperties
import com.uiforge.ui.uistudio.model.StudioBlendMode
import com.uiforge.ui.component.RenderStyledText
import com.uiforge.ui.component.parseTextAlignment
import com.uiforge.utils.readLocalFileBytes
import com.uiforge.utils.toImageBitmap
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * UI Studio 独立图元项渲染组件
 *
 * 负责在画布逻辑坐标系下渲染单个已切片/已入库的图元实体，展示真实的切片图像与工程级边界药丸。
 * 支持鼠标左键点击选中与左键拖拽平移。
 * 图片寻址遵循哈希引用体系：图元仅持有 assetHash，实际路径由外部解析器从素材库「当前路径账本」实时换算，
 * 因此素材在库内移动/改名后图元渲染自动跟随，路径彻底解耦。
 * 若哈希对应的素材条目或物理文件已丢失，渲染专属「资源丢失」占位框。
 * 遵循一文件一 Composable 铁律。
 */
@Composable
fun UIStudioBlockItem(
    block: UIStudioBlock,
    isSelected: Boolean,
    isBordersVisible: Boolean = false,
    isSpacePressed: Boolean = false,
    isInteractive: Boolean = true,
    absBounds: SerialRect = block.toAbsoluteBounds(),
    inheritedOpacity: Float = 1.0f,
    scale: Float = 1.0f,
    onClick: () -> Unit,
    onDoubleTap: () -> Unit = {},
    onDragStart: () -> Unit = {},
    onDragDelta: (dx: Float, dy: Float) -> Unit = { _, _ -> },
    onDragEnd: () -> Unit = {},
    assetPathResolver: (String?) -> String? = { null },
    assetUpdatedAtResolver: (String?) -> Long? = { null },
    modifier: Modifier = Modifier
) {
    // 通过哈希解析出的素材当前物理路径（素材库账本实时换算，路径变化自动跟随）
    val resolvedPath = assetPathResolver(block.assetHash)
    val assetUpdatedAt = assetUpdatedAtResolver(block.assetHash)
    var imageBitmap by remember(block.id, block.assetHash, resolvedPath, assetUpdatedAt) { mutableStateOf<ImageBitmap?>(null) }
    // 资源丢失判定：图元持有哈希但物理文件读取失败（素材条目被删或外部文件丢失）
    var isAssetMissing by remember(block.id, block.assetHash, resolvedPath, assetUpdatedAt) { mutableStateOf(false) }

    LaunchedEffect(block.id, block.assetHash, resolvedPath, assetUpdatedAt) {
        withContext(Dispatchers.Default) {
            isAssetMissing = false
            if (resolvedPath.isNullOrBlank()) {
                // 纯容器或未绑定素材的图元：无图可加载，不算丢失
                if (block.assetHash != null) isAssetMissing = true
                return@withContext
            }
            val bytes = readLocalFileBytes(resolvedPath)
            if (bytes != null && bytes.isNotEmpty()) {
                try {
                    imageBitmap = bytes.toImageBitmap()
                } catch (_: Exception) {
                    imageBitmap = null
                }
            } else {
                imageBitmap = null
                // 持有哈希但读取不到物理文件 → 资源丢失
                if (block.assetHash != null) isAssetMissing = true
            }
        }
    }

    val b = absBounds
    val width = (b.right - b.left).coerceAtLeast(1f)
    val height = (b.bottom - b.top).coerceAtLeast(1f)
    val displayName = block.id
    val isPureContainer = block.targetPageId != null || (block.assetHash == null && (block.type == UIBlockType.COMPONENT || block.type == UIBlockType.LIST || block.children.isNotEmpty()))

    val typeColor = when (block.type) {
        UIBlockType.BUTTON -> Color(0xFFF59E0B) // 琥珀金橙
        UIBlockType.TEXT -> Color(0xFF10B981) // 清爽薄荷绿
        UIBlockType.LIST -> Color(0xFF8B5CF6) // 紫罗兰列表
        UIBlockType.SPINE -> Color(0xFFEC4899) // 灵动品红骨骼动画
        else -> Color(0xFF06B6D4) // 科技青蓝
    }

    val missingColor = Color(0xFFEF4444) // 资源丢失警示红

    val borderColor = when {
        isSelected -> Color(0xFFFF9100) // 鲜明工程金橙色
        block.isLocked -> Color.Gray.copy(alpha = 0.45f)
        isPureContainer -> Color(0xFF8B5CF6).copy(alpha = 0.55f) // 柔和紫罗兰纯容器
        isAssetMissing -> missingColor.copy(alpha = 0.85f) // 资源丢失警示红边框
        imageBitmap != null -> typeColor.copy(alpha = 0.35f) // 已绑定素材时细微优雅边框，不遮挡素材
        else -> typeColor.copy(alpha = 0.65f)
    }

    val currentDensity = LocalDensity.current.density.coerceAtLeast(0.1f)
    val currentIsSpacePressed by rememberUpdatedState(isSpacePressed)
    val currentIsInteractive by rememberUpdatedState(isInteractive)
    val currentIsLocked by rememberUpdatedState(block.isLocked)
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnDoubleTap by rememberUpdatedState(onDoubleTap)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragDelta by rememberUpdatedState(onDragDelta)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentDensityState by rememberUpdatedState(currentDensity)
    // 边框显隐铁律：当全局一键隐藏边框开启时，仅隐藏常规边框；
    // 选中态（isSelected）以及资源缺失占位（isAssetMissing）的警示红边框绝对不能过滤，确保异常与焦点的强能见度！
    val shouldDrawBorder = isBordersVisible || isSelected || isAssetMissing

    // 读取 ImageProperties 镜像翻转属性（flip: 0 无, 1 水平翻转, 2 垂直翻转, 3 水平垂直翻转）
    val imgProps = block.properties as? BlockProperties.ImageProperties
    val flip = imgProps?.flip ?: 0
    val flipScaleX = if (flip == 1 || flip == 3) -1f else 1f
    val flipScaleY = if (flip == 2 || flip == 3) -1f else 1f
    val targetScaleX = block.effectiveScaleX * flipScaleX
    val targetScaleY = block.effectiveScaleY * flipScaleY
    // 按需挂载缩放图层：避免常规未缩放图元分配 Skiko RenderNode 离屏合成层与纹理缓存伪影
    val needsScaleLayer = targetScaleX != 1f || targetScaleY != 1f
    val resolvedBlendMode = StudioBlendMode.toCompose(block.properties?.common?.blendMode)
    val effectiveAlpha = (block.effectiveOpacity * inheritedOpacity).coerceIn(0.0f, 1.0f)

    Box(
        modifier = modifier
            .offset(x = b.left.dp, y = b.top.dp)
            .wrapContentSize(align = Alignment.TopStart, unbounded = true)
            .requiredSize(width = width.dp, height = height.dp)
            .then(
                if (needsScaleLayer) {
                    Modifier.graphicsLayer {
                        scaleX = targetScaleX
                        scaleY = targetScaleY
                    }
                } else Modifier
            )
            .then(
                if (shouldDrawBorder) {
                    Modifier.border(
                        width = if (isSelected) 2.5.dp else 1.dp,
                        color = borderColor,
                        shape = RoundedCornerShape(2.dp)
                    )
                } else Modifier
            )
            // 仅在当前渲染作用域直接层级且未锁定状态下挂载 pointerInput 修饰符，
            // 展开的引用页/子图元或锁定图元彻底穿透 Hit-Test 至下层未锁定图元；
            // 交互激活时使用长效 pointerInput(Unit) + rememberUpdatedState 实时感知交互、锁定与空格抓手状态，
            // 当非交互、锁定或空格激活时直接放行不消费事件，杜绝协程重建导致的触控板双击拖动中断
            .then(
                if (isInteractive && !block.isLocked) {
                    Modifier
                        .pointerInput(Unit) {
                            var lastTapTime = 0L
                            var lastTapPos = Offset.Zero
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = true)
                                if (!currentIsInteractive || currentIsLocked || currentIsSpacePressed) return@awaitEachGesture
                                val up = waitForUpOrCancellation()
                                if (up != null && currentIsInteractive && !currentIsLocked && !currentIsSpacePressed) {
                                    up.consume()
                                    val now = up.uptimeMillis
                                    val dt = now - lastTapTime
                                    val dist = (up.position - lastTapPos).getDistance()
                                    if (dt in viewConfiguration.doubleTapMinTimeMillis..viewConfiguration.doubleTapTimeoutMillis &&
                                        dist <= viewConfiguration.touchSlop * 2f
                                    ) {
                                        lastTapTime = 0L
                                        currentOnDoubleTap()
                                    } else {
                                        lastTapTime = now
                                        lastTapPos = up.position
                                        currentOnClick()
                                    }
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = true)
                                if (!currentIsInteractive || currentIsLocked || currentIsSpacePressed) {
                                    return@awaitEachGesture
                                }
                                var started = false
                                val dragStart = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                                    if (currentIsInteractive && !currentIsLocked && !currentIsSpacePressed) {
                                        change.consume()
                                        started = true
                                    }
                                }
                                if (dragStart != null && started) {
                                    currentOnClick()
                                    currentOnDragStart()
                                    try {
                                        drag(dragStart.id) { change ->
                                            if (!currentIsInteractive || currentIsLocked || currentIsSpacePressed) return@drag
                                            val dragAmount = change.positionChange()
                                            change.consume()
                                            if (dragAmount.x != 0f || dragAmount.y != 0f) {
                                                currentOnDragDelta(
                                                    dragAmount.x / currentDensityState,
                                                    dragAmount.y / currentDensityState
                                                )
                                            }
                                        }
                                    } finally {
                                        currentOnDragEnd()
                                    }
                                }
                            }
                        }
                } else {
                    Modifier
                }
            )
    ) {
        // 渲染组件内容：按组件类型差异化实时预览（切换类型时即时呈现目标组件效果）
        val bmp = imageBitmap
        val isImageVisualType = block.type == UIBlockType.IMAGE ||
            block.type == UIBlockType.LOADER ||
            block.type == UIBlockType.BUTTON ||
            block.type == UIBlockType.SPINE ||
            block.type == UIBlockType.COMBO_BOX ||
            block.type == UIBlockType.POPUP_MENU ||
            block.type == UIBlockType.SCROLL_BAR

        val isNormalContentBranch = !isPureContainer && (
            block.type == UIBlockType.TEXT ||
                block.type == UIBlockType.INPUT ||
                block.type == UIBlockType.PROGRESS_BAR ||
                block.type == UIBlockType.SLIDER ||
                (bmp != null && isImageVisualType) ||
                !isAssetMissing
            )

        if (isAssetMissing && !isPureContainer && !isNormalContentBranch) {
            // 「资源丢失」专属占位框：红调警示 + 破图图标 + 双行文案（保持清晰可见，不受混合模式/半透明影响）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(missingColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.BrokenImage,
                        contentDescription = stringResource(Res.string.uistudio_asset_missing),
                        tint = missingColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(Res.string.uistudio_asset_missing),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = missingColor,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.6f),
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        } else if (isNormalContentBranch) {
            // 按需挂载透明度与混合模式图层：避免无透明/常规混合图元无意义分配 RenderNode 离屏合成层
            val needsContentLayer = effectiveAlpha < 0.9999f || resolvedBlendMode != BlendMode.SrcOver
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (needsContentLayer) {
                            Modifier.graphicsLayer {
                                alpha = effectiveAlpha
                                blendMode = resolvedBlendMode
                            }
                        } else Modifier
                    )
            ) {
                if (block.type == UIBlockType.TEXT) {
                    val textProps = block.properties as? BlockProperties.TextProperties ?: BlockProperties.TextProperties()
                    if (textProps.text.isNotEmpty()) {
                        val alignMode = if (textProps.autoSize.equals("both", ignoreCase = true)) {
                            Alignment.TopStart
                        } else {
                            parseTextAlignment(
                                horizontal = textProps.horizontalAlign,
                                vertical = textProps.verticalAlign
                            )
                        }
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = alignMode
                        ) {
                            RenderStyledText(
                                textProperties = textProps,
                                baseScale = 1f
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(typeColor.copy(alpha = 0.08f))
                                .border(1.dp, typeColor.copy(alpha = 0.45f), RoundedCornerShape(2.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 1
                            )
                        }
                    }
                } else if (block.type == UIBlockType.INPUT) {
                    val inputProps = block.properties as? BlockProperties.InputProperties ?: BlockProperties.InputProperties()
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(typeColor.copy(alpha = 0.10f), RoundedCornerShape(4.dp))
                            .border(1.dp, typeColor.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp),
                        contentAlignment = parseTextAlignment(
                            horizontal = inputProps.horizontalAlign,
                            vertical = inputProps.verticalAlign
                        )
                    ) {
                        if (inputProps.hintText.isNotEmpty()) {
                            RenderStyledText(
                                textProperties = inputProps,
                                baseScale = 1f,
                                alpha = 0.7f
                            )
                        } else {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.6f),
                                maxLines = 1
                            )
                        }
                    }
                } else if (block.type == UIBlockType.PROGRESS_BAR || block.type == UIBlockType.SLIDER) {
                    val ratio = when (val props = block.properties) {
                        is BlockProperties.ProgressBarProperties -> (props.value / props.max.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
                        is BlockProperties.SliderProperties -> ((props.value - props.min) / (props.max - props.min).coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
                        else -> 0.5f
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(typeColor.copy(alpha = 0.10f), RoundedCornerShape(4.dp))
                            .border(1.dp, typeColor.copy(alpha = 0.45f), RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(ratio)
                                .background(typeColor.copy(alpha = 0.38f), RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = "$displayName (${(ratio * 100).toInt()}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.9f),
                            maxLines = 1,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                } else if (bmp != null && isImageVisualType) {
                    val loaderProps = if (block.type == UIBlockType.LOADER) {
                        block.properties as? BlockProperties.LoaderProperties
                    } else {
                        null
                    }
                    val contentScale = when (loaderProps?.fill?.lowercase()) {
                        "none" -> ContentScale.None
                        "scale" -> ContentScale.Fit
                        "scalefree" -> ContentScale.FillBounds
                        "scalenoborder" -> ContentScale.Crop
                        "scalematchwidth" -> ContentScale.FillWidth
                        "scalematchheight" -> ContentScale.FillHeight
                        null -> ContentScale.FillBounds
                        else -> ContentScale.Fit
                    }
                    val imageAlignment = if (loaderProps != null) {
                        parseTextAlignment(
                            horizontal = loaderProps.align,
                            vertical = loaderProps.verticalAlign
                        )
                    } else {
                        Alignment.Center
                    }
                    val imageModifier = if (loaderProps?.clip == true) {
                        Modifier.fillMaxSize().clipToBounds()
                    } else {
                        Modifier.fillMaxSize()
                    }
                    val activeColorFilter = remember(imgProps, block.properties?.common?.colorFilter) {
                        createBlockColorFilter(
                            imgProps = imgProps,
                            colorFilterConfig = block.properties?.common?.colorFilter
                        )
                    }
                    when (imgProps?.scaleMode ?: ImageScaleMode.NONE) {
                        ImageScaleMode.NONE -> {
                            Image(
                                bitmap = bmp,
                                contentDescription = displayName,
                                modifier = imageModifier,
                                alignment = imageAlignment,
                                contentScale = contentScale,
                                colorFilter = activeColorFilter
                            )
                        }
                        ImageScaleMode.NINE_PATCH -> {
                            Canvas(modifier = imageModifier) {
                                val srcW = bmp.width
                                val srcH = bmp.height
                                val dstW = size.width.roundToInt()
                                val dstH = size.height.roundToInt()
                                if (srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0) return@Canvas

                                val patch = imgProps?.ninePatchConfig
                                val srcLeft = (patch?.left ?: 0).coerceIn(0, srcW)
                                val srcRight = (patch?.right ?: 0).coerceIn(0, (srcW - srcLeft).coerceAtLeast(0))
                                val srcTop = (patch?.top ?: 0).coerceIn(0, srcH)
                                val srcBottom = (patch?.bottom ?: 0).coerceIn(0, (srcH - srcTop).coerceAtLeast(0))
                                val srcCenterW = (srcW - srcLeft - srcRight).coerceAtLeast(0)
                                val srcCenterH = (srcH - srcTop - srcBottom).coerceAtLeast(0)

                                val dstLeft = srcLeft.dp.toPx().roundToInt().coerceIn(0, dstW)
                                val dstRight = srcRight.dp.toPx().roundToInt().coerceIn(0, (dstW - dstLeft).coerceAtLeast(0))
                                val dstTop = srcTop.dp.toPx().roundToInt().coerceIn(0, dstH)
                                val dstBottom = srcBottom.dp.toPx().roundToInt().coerceIn(0, (dstH - dstTop).coerceAtLeast(0))
                                val dstCenterW = (dstW - dstLeft - dstRight).coerceAtLeast(0)
                                val dstCenterH = (dstH - dstTop - dstBottom).coerceAtLeast(0)

                                val srcXs = intArrayOf(0, srcLeft, srcLeft + srcCenterW, srcW)
                                val srcYs = intArrayOf(0, srcTop, srcTop + srcCenterH, srcH)
                                val dstXs = intArrayOf(0, dstLeft, dstLeft + dstCenterW, dstW)
                                val dstYs = intArrayOf(0, dstTop, dstTop + dstCenterH, dstH)

                                for (row in 0..2) {
                                    for (col in 0..2) {
                                        val sw = srcXs[col + 1] - srcXs[col]
                                        val sh = srcYs[row + 1] - srcYs[row]
                                        val dw = dstXs[col + 1] - dstXs[col]
                                        val dh = dstYs[row + 1] - dstYs[row]
                                        if (sw > 0 && sh > 0 && dw > 0 && dh > 0) {
                                            drawImage(
                                                image = bmp,
                                                srcOffset = IntOffset(srcXs[col], srcYs[row]),
                                                srcSize = IntSize(sw, sh),
                                                dstOffset = IntOffset(dstXs[col], dstYs[row]),
                                                dstSize = IntSize(dw, dh),
                                                colorFilter = activeColorFilter
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        ImageScaleMode.TILED -> {
                            Canvas(modifier = imageModifier) {
                                val canvasW = size.width
                                val canvasH = size.height
                                if (canvasW <= 0f || canvasH <= 0f) return@Canvas
                                val tileW = bmp.width.dp.toPx().roundToInt().coerceAtLeast(1)
                                val tileH = bmp.height.dp.toPx().roundToInt().coerceAtLeast(1)
                                val cols = ceil(canvasW / tileW.toFloat()).toInt().coerceAtLeast(1)
                                val rows = ceil(canvasH / tileH.toFloat()).toInt().coerceAtLeast(1)
                                clipRect {
                                    for (r in 0 until rows) {
                                        val y = r * tileH
                                        for (c in 0 until cols) {
                                            val x = c * tileW
                                            drawImage(
                                                image = bmp,
                                                dstOffset = IntOffset(x, y),
                                                dstSize = IntSize(tileW, tileH),
                                                colorFilter = activeColorFilter
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // 无图普通组件占位（遵循多维语义化配色）
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(typeColor.copy(alpha = 0.08f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * 根据 ImageProperties 与 ColorFilterConfig 综合计算图片实时渲染滤镜。
 */
private fun createBlockColorFilter(
    imgProps: BlockProperties.ImageProperties?,
    colorFilterConfig: com.uiforge.model.ui.ColorFilterConfig?
): ColorFilter? {
    val tintColor = imgProps?.color?.takeIf { it.isNotBlank() && !it.equals("#ffffff", ignoreCase = true) }?.let { hexStr ->
        runCatching {
            val cleanHex = hexStr.trim().removePrefix("#")
            when (cleanHex.length) {
                6 -> Color(cleanHex.toLong(16) or 0xFF000000L)
                8 -> Color(cleanHex.toLong(16))
                else -> null
            }
        }.getOrNull()
    }

    val hasFilterConfig = colorFilterConfig != null && (
        colorFilterConfig.brightness != 0f ||
        colorFilterConfig.contrast != 0f ||
        colorFilterConfig.saturation != 0f ||
        colorFilterConfig.hue != 0f
    )

    if (!hasFilterConfig) {
        return tintColor?.let { ColorFilter.tint(it, BlendMode.Modulate) }
    }

    val config = colorFilterConfig!!
    val cm = ColorMatrix()

    // 1. 饱和度 (saturation)
    val satNorm = if (kotlin.math.abs(config.saturation) > 1f) config.saturation / 100f else config.saturation
    val satFactor = (satNorm + 1f).coerceAtLeast(0f)
    if (satFactor != 1f) {
        cm.setToSaturation(satFactor)
    }

    // 2. 对比度 (contrast) 与 亮度 (brightness)
    val contrastNorm = if (kotlin.math.abs(config.contrast) > 1f) config.contrast / 100f else config.contrast
    val contrastScale = (contrastNorm + 1f).coerceAtLeast(0f)
    val brightnessNorm = if (kotlin.math.abs(config.brightness) > 1f) config.brightness / 100f else config.brightness
    val brightnessOffset = brightnessNorm * 255f

    if (contrastScale != 1f || brightnessOffset != 0f) {
        val offset = 128f * (1f - contrastScale) + brightnessOffset
        val values = cm.values
        for (row in 0..2) {
            val rowOffset = row * 5
            for (col in 0..3) {
                values[rowOffset + col] *= contrastScale
            }
            values[rowOffset + 4] += offset
        }
    }

    // 3. 色相 (hue)
    if (config.hue != 0f) {
        val hueDegrees = if (kotlin.math.abs(config.hue) <= 100f) config.hue * 1.8f else config.hue
        val angleRad = (hueDegrees * kotlin.math.PI / 180.0)
        val cosA = kotlin.math.cos(angleRad).toFloat()
        val sinA = kotlin.math.sin(angleRad).toFloat()

        val h00 = 0.213f + cosA * 0.787f - sinA * 0.213f
        val h01 = 0.715f - cosA * 0.715f - sinA * 0.715f
        val h02 = 0.072f - cosA * 0.072f + sinA * 0.928f

        val h10 = 0.213f - cosA * 0.213f + sinA * 0.143f
        val h11 = 0.715f + cosA * 0.285f + sinA * 0.140f
        val h12 = 0.072f - cosA * 0.072f - sinA * 0.283f

        val h20 = 0.213f - cosA * 0.213f - sinA * 0.787f
        val h21 = 0.715f - cosA * 0.715f + sinA * 0.715f
        val h22 = 0.072f + cosA * 0.928f + sinA * 0.072f

        val hueMatrix = ColorMatrix(
            floatArrayOf(
                h00, h01, h02, 0f, 0f,
                h10, h11, h12, 0f, 0f,
                h20, h21, h22, 0f, 0f,
                0f,  0f,  0f,  1f, 0f
            )
        )
        cm.timesAssign(hueMatrix)
    }

    // 4. 若同时存在乘性染色 (tintColor)，融入矩阵
    if (tintColor != null) {
        val values = cm.values
        val r = tintColor.red
        val g = tintColor.green
        val b = tintColor.blue
        val a = tintColor.alpha
        for (col in 0..4) {
            values[0 * 5 + col] *= r
            values[1 * 5 + col] *= g
            values[2 * 5 + col] *= b
            values[3 * 5 + col] *= a
        }
    }

    return ColorFilter.colorMatrix(cm)
}
