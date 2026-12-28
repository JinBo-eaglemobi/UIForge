package com.uiforge.ui.dialog.asset

import androidx.compose.foundation.*
import com.uiforge.ui.component.SelectAllOutlinedTextField
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.component.dialog.draggableDialogHandle
import com.uiforge.ui.common.VerticalScrollbarAdapter
import kotlinx.coroutines.launch
import com.uiforge.model.ui.*
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.canvasBackground
import com.uiforge.ui.theme.canvasSelection
import com.uiforge.ui.theme.success
import com.uiforge.utils.*
import org.jetbrains.skia.EncodedImageFormat
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

private enum class DragTarget {
    NONE, PAN, LEFT, TOP, RIGHT, BOTTOM
}

private enum class EditorMode {
    VIEW, CROP, BAKE
}

/**
 * 统一图片编辑器弹窗。
 * 
 * 整合了“原图查看”、“适配裁剪区域”和“物理加工 (烘焙)”功能。
 * 默认以只读查看模式开启，支持链式处理：裁剪后的结果可直接进入加工模式，反之亦然。
 *
 * @param initialImageUri 初始加载的图片 URI。
 * @param targetWidth 目标的预期宽度。
 * @param targetHeight 目标的预期高度。
 * @param textureSetSection 纹理集/导出配置插槽（展示在查看模式右侧面板）。
 * @param onDismiss 点击取消时的回调。
 * @param onConfirm 确认应用编辑时的回调，返回处理后的图片字节流与可选的原始裁剪图字节流。
 */
@Composable
fun ImageEditorDialog(
    initialImageUri: String? = null,
    targetWidth: Float? = null,
    targetHeight: Float? = null,
    textureSetSection: (@Composable () -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: (ByteArray, ByteArray?) -> Unit
) {
// ...

    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val spacing = LocalAppSpacing.current

    // 基础参数初始化
    val finalTargetW = targetWidth ?: 100f
    val finalTargetH = targetHeight ?: 100f
    val targetRatio = finalTargetW / finalTargetH

    // 核心状态：当前处理中的图片字节流
    var currentBytes by remember { mutableStateOf<ByteArray?>(null) }
    var originalCropBytes by remember { mutableStateOf<ByteArray?>(null) }
    var isInitializing by remember { mutableStateOf(true) }

    // 初始化加载
    LaunchedEffect(Unit) {
        val uri = initialImageUri
        if (uri != null) {
            currentBytes = readLocalFileBytes(uri)
        }
        isInitializing = false
    }

    // 基于当前字节流生成的预览位图
    val imageBitmap by produceState<ImageBitmap?>(null, currentBytes) {
        value = currentBytes?.toImageBitmap()
    }

    // 编辑器状态（默认只读查看模式）
    var selectedMode by remember { mutableStateOf(EditorMode.VIEW) }
    var isProcessing by remember { mutableStateOf(false) }
    var saveOriginalCrop by remember { mutableStateOf(false) }

    // --- 烘焙模式状态 ---
    var bakeMode by remember { mutableStateOf(ImageResizeMode.STRETCH) }
    var ninePatchConfig by remember(imageBitmap) {
        mutableStateOf(
            if (imageBitmap != null) {
                NinePatchConfig(
                    imageBitmap!!.width / 3,
                    imageBitmap!!.height / 3,
                    imageBitmap!!.width / 3,
                    imageBitmap!!.height / 3
                )
            } else {
                NinePatchConfig(0, 0, 0, 0)
            }
        )
    }
    var canvasWidth by remember { mutableStateOf(finalTargetW.toInt().coerceAtLeast(1)) }
    var canvasHeight by remember { mutableStateOf(finalTargetH.toInt().coerceAtLeast(1)) }
    var contentWidth by remember { mutableStateOf(finalTargetW.toInt().coerceAtLeast(1)) }
    var contentHeight by remember { mutableStateOf(finalTargetH.toInt().coerceAtLeast(1)) }

    // --- 裁剪模式状态 ---
    var containerSize by remember { mutableStateOf(Size.Zero) }
    var cropOffset by remember { mutableStateOf(Offset.Zero) }
    var cropSize by remember { mutableStateOf(Size.Zero) }
    var imageDisplayRect by remember { mutableStateOf(Rect.Zero) }

    // --- 未应用更改追踪状态 ---
    var hasUnappliedCrop by remember { mutableStateOf(false) }
    var hasUnappliedBake by remember { mutableStateOf(false) }
    var showUnappliedWarning by remember { mutableStateOf(false) }

    // 通用裁剪执行逻辑
    fun applyCropLogic(): Boolean {
        val bytes = currentBytes ?: return false
        val img = imageBitmap ?: return false
        val relX = (cropOffset.x - imageDisplayRect.left) / imageDisplayRect.width
        val relY = (cropOffset.y - imageDisplayRect.top) / imageDisplayRect.height
        val relW = cropSize.width / imageDisplayRect.width
        val relH = cropSize.height / imageDisplayRect.height

        val absX = relX * img.width
        val absY = relY * img.height
        val absW = relW * img.width
        val absH = relH * img.height

        // 1. 提取裁剪子图 (直接返回 Image 对象，避免不必要的编码)
        val croppedImage = extractImageSubsetToImage(
            bytes, SerialRect(absX, absY, absX + absW, absY + absH),
            img.width.toFloat(), img.height.toFloat()
        ) ?: return false

        // 如果用户勾选了保存原图，保留此原始尺寸的裁剪图
        if (saveOriginalCrop) {
            val format = EncodedImageFormat.PNG
            originalCropBytes = croppedImage.encodeToData(format, 100)?.bytes
        }

        // 2. 将裁剪子图缩放至目标尺寸
        val scaledBytes = scaleImage(
            croppedImage, finalTargetW.toInt(), finalTargetH.toInt(), true
        )

        if (scaledBytes != null) {
            currentBytes = scaledBytes
            canvasWidth = finalTargetW.toInt(); canvasHeight = finalTargetH.toInt()
            contentWidth = finalTargetW.toInt(); contentHeight = finalTargetH.toInt()
            hasUnappliedCrop = false
            return true
        }
        return false
    }

    // 通用烘焙执行逻辑
    suspend fun applyBakeLogic(): Boolean {
        val bytes = currentBytes ?: return false
        val result = bakeNinePatchImage(
            bytes, canvasWidth, canvasHeight, contentWidth, contentHeight, bakeMode, ninePatchConfig
        )
        if (result != null) {
            currentBytes = result
            hasUnappliedBake = false
            return true
        }
        return false
    }

    // 当容器尺寸或位图变化时，重新初始化裁剪框
    LaunchedEffect(containerSize, imageBitmap, selectedMode) {
        if (selectedMode != EditorMode.CROP) return@LaunchedEffect
        val img = imageBitmap ?: return@LaunchedEffect
        if (containerSize.width <= 0 || containerSize.height <= 0) return@LaunchedEffect

        val containerRatio = containerSize.width / containerSize.height
        val imgRatio = img.width.toFloat() / img.height

        val displayW: Float
        val displayH: Float
        if (imgRatio > containerRatio) {
            displayW = containerSize.width
            displayH = displayW / imgRatio
        } else {
            displayH = containerSize.height
            displayW = displayH * imgRatio
        }

        val left = (containerSize.width - displayW) / 2f
        val top = (containerSize.height - displayH) / 2f
        imageDisplayRect = Rect(left, top, left + displayW, top + displayH)

        val initialW: Float
        val initialH: Float
        if (displayW / displayH > targetRatio) {
            initialH = displayH * 0.9f
            initialW = initialH * targetRatio
        } else {
            initialW = displayW * 0.9f
            initialH = initialW / targetRatio
        }

        cropSize = Size(initialW, initialH)
        cropOffset = Offset(
            imageDisplayRect.left + (displayW - initialW) / 2f,
            imageDisplayRect.top + (displayH - initialH) / 2f
        )
    }

    AppDraggableDialog(
        onDismissRequest = onDismiss
    ) { draggableState ->
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(max = spacing.dialogLargeWidth)
                .fillMaxHeight(0.84f)
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            if (isInitializing) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                Row(Modifier.fillMaxSize()) {
                    // [左侧] 主预览与交互区
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.canvasBackground)
                            .clipToBounds()
                            .onGloballyPositioned { containerSize = it.size.toSize() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (imageBitmap != null) {
                            when (selectedMode) {
                                EditorMode.VIEW -> {
                                    ViewImageStage(imageBitmap = imageBitmap!!)
                                }

                                EditorMode.BAKE -> {
                                    EditorStage(
                                        imageBitmap = imageBitmap!!,
                                        mode = bakeMode,
                                        config = ninePatchConfig,
                                        canvasW = canvasWidth,
                                        canvasH = canvasHeight,
                                        contentW = contentWidth,
                                        contentH = contentHeight,
                                        onConfigChange = { ninePatchConfig = it }
                                    )
                                }

                                EditorMode.CROP -> {
                                    // 裁剪交互层
                                    Image(
                                        bitmap = imageBitmap!!,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Fit
                                    )

                                    if (imageDisplayRect != Rect.Zero && cropSize.width > 0) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .offset { IntOffset(cropOffset.x.roundToInt(), cropOffset.y.roundToInt()) }
                                                .size(
                                                    width = with(density) { cropSize.width.toDp() },
                                                    height = with(density) { cropSize.height.toDp() }
                                                )
                                                .border(2.dp, MaterialTheme.colorScheme.canvasSelection, RoundedCornerShape(2.dp))
                                                .background(MaterialTheme.colorScheme.canvasSelection.copy(alpha = 0.15f))
                                                .pointerInput(imageDisplayRect) {
                                                    detectDragGestures { change, dragAmount ->
                                                        change.consume()
                                                        val newX = (cropOffset.x + dragAmount.x).coerceIn(
                                                            imageDisplayRect.left,
                                                            imageDisplayRect.right - cropSize.width
                                                        )
                                                        val newY = (cropOffset.y + dragAmount.y).coerceIn(
                                                            imageDisplayRect.top,
                                                            imageDisplayRect.bottom - cropSize.height
                                                        )
                                                        cropOffset = Offset(newX, newY)
                                                        hasUnappliedCrop = true
                                                    }
                                                }
                                        ) {
                                            // 右下角缩放手柄
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .size(32.dp)
                                                    .background(MaterialTheme.colorScheme.canvasSelection, RoundedCornerShape(topStart = 8.dp))
                                                    .pointerInput(imageDisplayRect) {
                                                        awaitPointerEventScope {
                                                            while (true) {
                                                                val down = awaitFirstDown()
                                                                var pointerId = down.id
                                                                while (true) {
                                                                    val event = awaitPointerEvent()
                                                                    val change =
                                                                        event.changes.find { it.id == pointerId } ?: break
                                                                    if (change.changedToUp()) break
                                                                    val isAlt = event.keyboardModifiers.isAltPressed
                                                                    val dragAmount = change.positionChange()
                                                                    change.consume()

                                                                    val currentS = cropSize
                                                                    val currentO = cropOffset

                                                                    if (isAlt) {
                                                                        // 居中缩放
                                                                        val delta =
                                                                            if (abs(dragAmount.x) > abs(dragAmount.y)) dragAmount.x else dragAmount.y * targetRatio
                                                                        val maxDX = minOf(
                                                                            currentO.x - imageDisplayRect.left,
                                                                            imageDisplayRect.right - (currentO.x + currentS.width)
                                                                        )
                                                                        val maxDY = minOf(
                                                                            currentO.y - imageDisplayRect.top,
                                                                            imageDisplayRect.bottom - (currentO.y + currentS.height)
                                                                        )
                                                                        val safeD = delta.coerceIn(
                                                                            -(currentS.width / 2 - 20f),
                                                                            minOf(maxDX, maxDY * targetRatio)
                                                                        )
                                                                        cropSize = Size(
                                                                            currentS.width + 2 * safeD,
                                                                            (currentS.width + 2 * safeD) / targetRatio
                                                                        )
                                                                        cropOffset = Offset(
                                                                            currentO.x - safeD,
                                                                            currentO.y - safeD / targetRatio
                                                                        )
                                                                    } else {
                                                                        // 边缘缩放
                                                                        val maxW = imageDisplayRect.right - currentO.x
                                                                        val maxH = imageDisplayRect.bottom - currentO.y
                                                                        var dX = dragAmount.x
                                                                        var dY = dX / targetRatio
                                                                        if (currentS.width + dX > maxW) {
                                                                            dX = maxW - currentS.width; dY =
                                                                                dX / targetRatio
                                                                        }
                                                                        if (currentS.height + dY > maxH) {
                                                                            dY = maxH - currentS.height; dX =
                                                                                dY * targetRatio
                                                                        }
                                                                        val finalW =
                                                                            (currentS.width + dX).coerceAtLeast(40f)
                                                                        cropSize = Size(finalW, finalW / targetRatio)
                                                                    }
                                                                    hasUnappliedCrop = true
                                                                }
                                                            }
                                                        }
                                                    }
                                            ) {
                                                Icon(
                                                    Icons.Default.AspectRatio,
                                                    null,
                                                    Modifier.size(16.dp).align(Alignment.Center),
                                                    tint = MaterialTheme.colorScheme.scrim
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // 尺寸信息
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(16.dp)
                                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Column {
                                    val sizeText = stringResource(
                                        Res.string.editor_current_base_size,
                                        imageBitmap!!.width,
                                        imageBitmap!!.height
                                    )
                                    Text(sizeText, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelSmall)
                                    
                                    if (selectedMode == EditorMode.CROP && cropSize.width > 0 && cropSize.height > 0 && imageDisplayRect.width > 0) {
                                        val img = imageBitmap
                                        if (img != null) {
                                            val scaleX = img.width / imageDisplayRect.width
                                            val scaleY = img.height / imageDisplayRect.height
                                            val actW = (cropSize.width * scaleX).roundToInt()
                                            val actH = (cropSize.height * scaleY).roundToInt()
                                            Text("当前裁剪尺寸: $actW x $actH", color = MaterialTheme.colorScheme.success, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(stringResource(Res.string.editor_no_image), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        if (isProcessing) {
                            Box(
                                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }

                    // [右侧] 控制面板
                    Surface(
                        modifier = Modifier.width(360.dp).fillMaxHeight(),
                        tonalElevation = 2.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(Modifier.fillMaxSize()) {
                            // 顶栏拖拽抓手与标题
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .draggableDialogHandle(draggableState)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "图像高级编辑器",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                IconButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "关闭", modifier = Modifier.size(16.dp))
                                }
                            }

                            // 单页模式分段切换控制器 (查看 / 裁剪 / 烘焙)
                            SingleChoiceSegmentedButtonRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                EditorMode.entries.forEachIndexed { index, mode ->
                                    SegmentedButton(
                                        selected = selectedMode == mode,
                                        onClick = { selectedMode = mode },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = index,
                                            count = EditorMode.entries.size
                                        ),
                                        icon = {}
                                    ) {
                                        Text(
                                            text = when (mode) {
                                                EditorMode.VIEW -> stringResource(Res.string.editor_mode_view)
                                                EditorMode.CROP -> stringResource(Res.string.editor_mode_crop)
                                                EditorMode.BAKE -> stringResource(Res.string.editor_mode_bake)
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            HorizontalDivider()

                            val sidebarScrollState = rememberScrollState()
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(sidebarScrollState)
                                        .padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 24.dp)
                                ) {
                                when (selectedMode) {
                                    EditorMode.VIEW -> {
                                        Text(
                                            text = stringResource(Res.string.editor_mode_view),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        val bmp = imageBitmap
                                        if (bmp != null) {
                                            Text(
                                                text = stringResource(
                                                    Res.string.editor_current_base_size,
                                                    bmp.width,
                                                    bmp.height
                                                ),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        } else {
                                            Text(
                                                text = stringResource(Res.string.editor_no_image),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = stringResource(
                                                Res.string.editor_target_size_ref,
                                                finalTargetW.roundToInt(),
                                                finalTargetH.roundToInt()
                                            ),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(16.dp))
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                            shape = AppShapes.medium,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                        ) {
                                            Text(
                                                text = stringResource(Res.string.editor_view_hint),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(12.dp)
                                            )
                                        }
                                        if (textureSetSection != null) {
                                            Spacer(Modifier.height(16.dp))
                                            textureSetSection()
                                        }
                                    }

                                    EditorMode.CROP -> {
                                        Text(
                                            stringResource(Res.string.editor_crop_options),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(Modifier.height(16.dp))
                                        Text(
                                            stringResource(
                                                Res.string.editor_target_ratio,
                                                ((targetRatio * 100).toInt() / 100f).toString()
                                            ), style = MaterialTheme.typography.bodyMedium
                                        )
                                        Spacer(Modifier.height(24.dp))

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth().clickable { saveOriginalCrop = !saveOriginalCrop }
                                        ) {
                                            Checkbox(
                                                checked = saveOriginalCrop,
                                                onCheckedChange = { saveOriginalCrop = it }
                                            )
                                            Text(
                                                "保存裁剪图片",
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        }

                                        Spacer(Modifier.height(16.dp))

                                        Button(
                                            onClick = {
                                                coroutineScope.launch {
                                                    val bytes = currentBytes ?: return@launch
                                                    val bounds = getNonTransparentBounds(bytes)
                                                    val img = imageBitmap ?: return@launch
                                                    if (bounds != null && imageDisplayRect != Rect.Zero) {
                                                        val scaleX = imageDisplayRect.width / img.width.toFloat()
                                                        val scaleY = imageDisplayRect.height / img.height.toFloat()

                                                        // 内容在显示区域中的绝对位置
                                                        val subjL = imageDisplayRect.left + bounds.left * scaleX
                                                        val subjT = imageDisplayRect.top + bounds.top * scaleY
                                                        val subjW = bounds.width * scaleX
                                                        val subjH = bounds.height * scaleY

                                                        // 计算内容中心
                                                        val contentCenterX = subjL + subjW / 2f
                                                        val contentCenterY = subjT + subjH / 2f

                                                        // 初始选框尺寸 (覆盖内容并保持比例)
                                                        var nW =
                                                            if (subjW / subjH > targetRatio) subjW else subjH * targetRatio
                                                        var nH = nW / targetRatio

                                                        // 增加一点呼吸边距 (5%)
                                                        nW *= 1.05f
                                                        nH *= 1.05f

                                                        // 限制选框不超出图片显示边界
                                                        if (nW > imageDisplayRect.width) {
                                                            nW = imageDisplayRect.width
                                                            nH = nW / targetRatio
                                                        }
                                                        if (nH > imageDisplayRect.height) {
                                                            nH = imageDisplayRect.height
                                                            nW = nH * targetRatio
                                                        }

                                                        // 计算选框左上角坐标，使其中心对齐内容中心
                                                        var nX = contentCenterX - nW / 2f
                                                        var nY = contentCenterY - nH / 2f

                                                        // 最终边界修正，确保不移出图片
                                                        nX = nX.coerceIn(
                                                            imageDisplayRect.left,
                                                            imageDisplayRect.right - nW
                                                        )
                                                        nY = nY.coerceIn(
                                                            imageDisplayRect.top,
                                                            imageDisplayRect.bottom - nH
                                                        )

                                                        cropSize = Size(nW, nH)
                                                        cropOffset = Offset(nX, nY)
                                                        hasUnappliedCrop = true
                                                    }
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = AppShapes.medium,
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary)
                                        ) {
                                            Icon(Icons.Default.AutoFixHigh, null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource(Res.string.editor_action_auto_fit))
                                        }

                                        Spacer(Modifier.height(12.dp))

                                        OutlinedButton(
                                            onClick = {
                                                isProcessing = true
                                                coroutineScope.launch {
                                                    applyCropLogic()
                                                    isProcessing = false
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = AppShapes.medium
                                        ) {
                                            Icon(Icons.Default.ContentCut, null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource(Res.string.editor_action_apply_crop))
                                        }
                                    }

                                    EditorMode.BAKE -> {
                                        Text(
                                            stringResource(Res.string.editor_bake_mode_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "离线像素加工烘焙：直接修改导出图片像素尺寸与拉伸填充，与画布组件实时渲染缩放属性无关。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        ImageResizeMode.entries.forEach { mode ->
                                            Row(
                                                Modifier.fillMaxWidth().clickable { bakeMode = mode; hasUnappliedBake = true },
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                RadioButton(selected = bakeMode == mode, onClick = { bakeMode = mode; hasUnappliedBake = true })
                                                Text(
                                                    when (mode) {
                                                        ImageResizeMode.STRETCH -> stringResource(Res.string.editor_resize_stretch)
                                                        ImageResizeMode.FIT_WITH_PADDING -> stringResource(Res.string.editor_resize_fit)
                                                        ImageResizeMode.CROP_TO_FILL -> stringResource(Res.string.editor_resize_fill)
                                                        ImageResizeMode.NINE_PATCH -> stringResource(Res.string.editor_resize_nine_patch)
                                                    }, style = MaterialTheme.typography.bodyMedium
                                                )
                                            }
                                        }
                                        HorizontalDivider(Modifier.padding(vertical = 16.dp))
                                        Text(
                                            stringResource(Res.string.editor_canvas_size_label),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        SizeInputRow(
                                            canvasWidth,
                                            canvasHeight,
                                            { canvasWidth = it; hasUnappliedBake = true },
                                            { canvasHeight = it; hasUnappliedBake = true })
                                        Spacer(Modifier.height(16.dp))
                                        Text(
                                            stringResource(Res.string.editor_content_area_label),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        SizeInputRow(
                                            contentWidth,
                                            contentHeight,
                                            { contentWidth = it; hasUnappliedBake = true },
                                            { contentHeight = it; hasUnappliedBake = true })

                                        if (bakeMode == ImageResizeMode.NINE_PATCH) {
                                            HorizontalDivider(Modifier.padding(vertical = 16.dp))
                                            Text(
                                                stringResource(Res.string.editor_nine_patch_lines_label),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                            Spacer(Modifier.height(12.dp))
                                            NinePatchInputGrid(
                                                ninePatchConfig,
                                                imageBitmap?.width ?: 1,
                                                imageBitmap?.height ?: 1
                                            ) { ninePatchConfig = it; hasUnappliedBake = true }
                                        }

                                        Spacer(Modifier.height(24.dp))
                                        OutlinedButton(
                                            onClick = {
                                                isProcessing = true
                                                coroutineScope.launch {
                                                    applyBakeLogic()
                                                    isProcessing = false
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = AppShapes.medium
                                        ) {
                                            Icon(Icons.Default.Layers, null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource(Res.string.editor_action_apply_bake))
                                        }
                                    }
                                }
                            }
                            VerticalScrollbarAdapter(
                                scrollState = sidebarScrollState,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                            )
                        }

                            // 底部操作栏
                            Surface(Modifier.fillMaxWidth(), tonalElevation = 8.dp) {
                                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    OutlinedButton(
                                        onClick = onDismiss,
                                        Modifier.weight(1f)
                                    ) { Text(stringResource(Res.string.prop_cancel)) }
                                    Button(
                                        onClick = {
                                            if (hasUnappliedCrop || hasUnappliedBake) {
                                                showUnappliedWarning = true
                                            } else {
                                                val bytes = currentBytes ?: return@Button
                                                onConfirm(bytes, originalCropBytes)
                                            }
                                        },
                                        Modifier.weight(1f),
                                        enabled = currentBytes != null && !isProcessing
                                    ) {
                                        Icon(Icons.Default.Check, null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(Res.string.editor_action_save_final))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- 未应用更改警告弹窗 ---
        if (showUnappliedWarning) {
            AppDraggableAlertDialog(
                onDismissRequest = { showUnappliedWarning = false },
                title = { Text("未应用的更改") },
                text = { 
                    val msgs = mutableListOf<String>()
                    if (hasUnappliedCrop) msgs.add("裁剪区域")
                    if (hasUnappliedBake) msgs.add("加工配置")
                    Text("您修改了 [${msgs.joinTo(StringBuilder(), "、")}] 但尚未应用。\n要在保存前自动应用这些更改吗？")
                },
                confirmButton = {
                    TextButton(onClick = {
                        showUnappliedWarning = false
                        isProcessing = true
                        coroutineScope.launch {
                            // 按顺序应用：先裁剪，后加工
                            var success = true
                            if (hasUnappliedCrop) success = applyCropLogic()
                            if (success && hasUnappliedBake) success = applyBakeLogic()
                            
                            isProcessing = false
                            if (success) {
                                val bytes = currentBytes ?: return@launch
                                onConfirm(bytes, originalCropBytes)
                            }
                        }
                    }) {
                        Text("应用并保存", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showUnappliedWarning = false
                        val bytes = currentBytes ?: return@TextButton
                        onConfirm(bytes, originalCropBytes)
                    }) {
                        Text("忽略并保存")
                    }
                }
            )
        }
    }
}

@Composable
private fun ViewImageStage(imageBitmap: ImageBitmap) {
    var viewZoom by remember(imageBitmap) { mutableStateOf(1f) }
    var viewOffset by remember(imageBitmap) { mutableStateOf(Offset.Zero) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var isRightMouseDragging by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onGloballyPositioned { stageSize = it.size }
            .pointerInput(imageBitmap) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Scroll) {
                            val change = event.changes.firstOrNull() ?: continue
                            val delta = change.scrollDelta.y
                            val factor = if (delta > 0) 0.9f else 1.1f
                            val oldZoom = viewZoom
                            val newZoom = (oldZoom * factor).coerceIn(0.1f, 10f)
                            val center = Offset(stageSize.width / 2f, stageSize.height / 2f)
                            val relCursor = change.position - center
                            viewZoom = newZoom
                            viewOffset = relCursor - (relCursor - viewOffset) * (newZoom / oldZoom)
                            change.consume()
                        }
                    }
                }
            }
            .pointerInput(imageBitmap) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.buttons.isSecondaryPressed) {
                            isRightMouseDragging = true
                            if (event.type == PointerEventType.Move) {
                                val change = event.changes.firstOrNull()
                                if (change != null) {
                                    viewOffset += change.position - change.previousPosition
                                    change.consume()
                                }
                            }
                        } else if (isRightMouseDragging) {
                            isRightMouseDragging = false
                        }
                    }
                }
            }
            .pointerInput(imageBitmap) {
                detectDragGestures { change, dragAmount ->
                    if (isRightMouseDragging) return@detectDragGestures
                    change.consume()
                    viewOffset += dragAmount
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = imageBitmap,
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = viewZoom,
                    scaleY = viewZoom,
                    translationX = viewOffset.x,
                    translationY = viewOffset.y
                ),
            contentScale = ContentScale.Fit
        )
    }
}

@Composable
private fun EditorStage(
    imageBitmap: ImageBitmap, mode: ImageResizeMode, config: NinePatchConfig,
    canvasW: Int, canvasH: Int, contentW: Int, contentH: Int,
    onConfigChange: (NinePatchConfig) -> Unit
) {
    var viewZoom by remember { mutableStateOf(1f) }
    var viewOffset by remember { mutableStateOf(Offset.Zero) }
    var isInitialized by remember { mutableStateOf(false) }
    var activeLine by remember { mutableStateOf(DragTarget.NONE) }

    var dragL by remember(config.left) { mutableStateOf(config.left.toFloat()) }
    var dragR by remember(config.right) { mutableStateOf(config.right.toFloat()) }
    var dragT by remember(config.top) { mutableStateOf(config.top.toFloat()) }
    var dragB by remember(config.bottom) { mutableStateOf(config.bottom.toFloat()) }

    val currentViewZoom by rememberUpdatedState(viewZoom)
    val currentViewOffset by rememberUpdatedState(viewOffset)
    val currentCanvasW by rememberUpdatedState(canvasW)
    val currentCanvasH by rememberUpdatedState(canvasH)
    val currentContentW by rememberUpdatedState(contentW)
    val currentContentH by rememberUpdatedState(contentH)

    var isRightMouseDragging by remember { mutableStateOf(false) }
    val canvasSelectionColor = MaterialTheme.colorScheme.canvasSelection
    val successColor = MaterialTheme.colorScheme.success
    val scrimColor = MaterialTheme.colorScheme.scrim
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val outlineVariantColor = MaterialTheme.colorScheme.outlineVariant

    Canvas(
        modifier = Modifier.fillMaxSize().onGloballyPositioned {
            if (!isInitialized && it.size.width > 0) {
                val fitScale = minOf(it.size.width.toFloat() / canvasW, it.size.height.toFloat() / canvasH) * 0.9f
                viewZoom = if (fitScale < 1f) fitScale else 1f
                viewOffset =
                    Offset((it.size.width - canvasW * viewZoom) / 2f, (it.size.height - canvasH * viewZoom) / 2f)
                isInitialized = true
            }
        }.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.type == PointerEventType.Scroll) {
                        val delta = event.changes.first().scrollDelta.y
                        val factor = if (delta > 0) 0.9f else 1.1f
                        val centroid = event.changes.first().position
                        val oldZoom = viewZoom
                        viewZoom = (viewZoom * factor).coerceIn(0.05f, 100f)
                        viewOffset = centroid - (centroid - viewOffset) * (viewZoom / oldZoom)
                        event.changes.first().consume()
                    }
                }
            }
        }.pointerInput(Unit) {
            // ★ 专用鼠标右键自由平移切图画布
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.buttons.isSecondaryPressed) {
                        isRightMouseDragging = true
                        if (event.type == PointerEventType.Move) {
                            val change = event.changes.firstOrNull()
                            if (change != null) {
                                val delta = change.position - change.previousPosition
                                viewOffset += delta
                                change.consume()
                            }
                        }
                    } else {
                        if (isRightMouseDragging) {
                            isRightMouseDragging = false
                        }
                    }
                }
            }
        }.pointerInput(mode) {
            detectDragGestures(
                onDragStart = { start ->
                    if (isRightMouseDragging) return@detectDragGestures
                    if (mode == ImageResizeMode.NINE_PATCH) {
                        val cX = currentViewOffset.x + (currentCanvasW * currentViewZoom - currentContentW * currentViewZoom) / 2f
                        val cY = currentViewOffset.y + (currentCanvasH * currentViewZoom - currentContentH * currentViewZoom) / 2f
                        val tx = (start.x - cX) / currentViewZoom
                        val ty = (start.y - cY) / currentViewZoom
                        val slop = 20f / currentViewZoom
                        activeLine = when {
                            abs(tx - config.left) < slop -> DragTarget.LEFT
                            abs(tx - (currentContentW - config.right)) < slop -> DragTarget.RIGHT
                            abs(ty - config.top) < slop -> DragTarget.TOP
                            abs(ty - (currentContentH - config.bottom)) < slop -> DragTarget.BOTTOM
                            else -> DragTarget.PAN
                        }
                    } else activeLine = DragTarget.PAN
                },
                onDragEnd = { activeLine = DragTarget.NONE },
                onDrag = { change, amt ->
                    change.consume()
                    if (activeLine == DragTarget.PAN) {
                        viewOffset += amt
                    } else if (mode == ImageResizeMode.NINE_PATCH) {
                        val dx = amt.x / currentViewZoom
                        val dy = amt.y / currentViewZoom
                        when (activeLine) {
                            DragTarget.LEFT -> dragL = (dragL + dx).coerceIn(0f, contentW - dragR - 10f)
                            DragTarget.RIGHT -> dragR = (dragR - dx).coerceIn(0f, contentW - dragL - 10f)
                            DragTarget.TOP -> dragT = (dragT + dy).coerceIn(0f, contentH - dragB - 10f)
                            DragTarget.BOTTOM -> dragB = (dragB - dy).coerceIn(0f, contentH - dragT - 10f)
                            else -> {}
                        }
                        onConfigChange(NinePatchConfig(dragL.toInt(), dragT.toInt(), dragR.toInt(), dragB.toInt()))
                    }
                }
            )
        }
    ) {
        if (!isInitialized) return@Canvas
        val dCanW = canvasW * viewZoom
        val dCanH = canvasH * viewZoom
        drawRect(scrimColor.copy(alpha = 0.5f), viewOffset, Size(dCanW, dCanH))
        clipRect(viewOffset.x, viewOffset.y, viewOffset.x + dCanW, viewOffset.y + dCanH) {
            drawCheckerboard(Rect(viewOffset, Size(dCanW, dCanH)), outlineVariantColor)
            val dConW = contentW * viewZoom
            val dConH = contentH * viewZoom
            val cX = viewOffset.x + (dCanW - dConW) / 2f
            val cY = viewOffset.y + (dCanH - dConH) / 2f
            renderProcessed(imageBitmap, mode, config, cX, cY, dConW, dConH)
            if (mode == ImageResizeMode.NINE_PATCH) {
                val lL = cX + config.left * viewZoom
                val lR = cX + (contentW - config.right) * viewZoom
                val lT = cY + config.top * viewZoom
                val lB = cY + (contentH - config.bottom) * viewZoom
                fun dG(s: Offset, e: Offset, a: Boolean) =
                    drawLine(if (a) canvasSelectionColor else successColor, s, e, if (a) 3.dp.toPx() else 1.dp.toPx())
                dG(Offset(lL, cY), Offset(lL, cY + dConH), activeLine == DragTarget.LEFT)
                dG(Offset(lR, cY), Offset(lR, cY + dConH), activeLine == DragTarget.RIGHT)
                dG(Offset(cX, lT), Offset(cX + dConW, lT), activeLine == DragTarget.TOP)
                dG(Offset(cX, lB), Offset(cX + dConW, lB), activeLine == DragTarget.BOTTOM)
            }
        }
        drawRect(onSurfaceColor.copy(alpha = 0.3f), viewOffset, Size(dCanW, dCanH), style = Stroke(1.dp.toPx()))
    }
}

private fun DrawScope.renderProcessed(
    img: ImageBitmap,
    mode: ImageResizeMode,
    conf: NinePatchConfig,
    x: Float,
    y: Float,
    w: Float,
    h: Float
) {
    clipRect(x, y, x + w, y + h) {
        when (mode) {
            ImageResizeMode.STRETCH ->
                drawImage(img, dstOffset = IntOffset(x.toInt(), y.toInt()), dstSize = IntSize(w.toInt(), h.toInt()))

            ImageResizeMode.FIT_WITH_PADDING -> {
                val s = minOf(w / img.width, h / img.height)
                val dw = img.width * s
                val dh = img.height * s
                drawImage(
                    img,
                    dstOffset = IntOffset((x + (w - dw) / 2).toInt(), (y + (h - dh) / 2).toInt()),
                    dstSize = IntSize(dw.toInt(), dh.toInt())
                )
            }

            ImageResizeMode.CROP_TO_FILL -> {
                val s = maxOf(w / img.width, h / img.height)
                val dw = img.width * s
                val dh = img.height * s
                drawImage(
                    img,
                    dstOffset = IntOffset((x + (w - dw) / 2).toInt(), (y + (h - dh) / 2).toInt()),
                    dstSize = IntSize(dw.toInt(), dh.toInt())
                )
            }

            ImageResizeMode.NINE_PATCH ->
                drawNP(img, conf, x, y, w, h)
        }
    }
}

private fun DrawScope.drawNP(img: ImageBitmap, c: NinePatchConfig, dx: Float, dy: Float, dw: Float, dh: Float) {
    val sw = img.width
    val sh = img.height
    val l = c.left
    val t = c.top
    val r = c.right
    val b = c.bottom
    fun dP(sx: Int, sy: Int, sW: Int, sH: Int, pX: Float, pY: Float, pW: Float, pH: Float) {
        if (sW <= 0 || sH <= 0 || pW <= 0 || pH <= 0) return
        drawImage(
            img,
            IntOffset(sx, sy),
            IntSize(sW, sH),
            IntOffset((dx + pX).toInt(), (dy + pY).toInt()),
            IntSize(pW.toInt(), pH.toInt())
        )
    }
    dP(0, 0, l, t, 0f, 0f, l.toFloat(), t.toFloat())
    dP(l, 0, sw - l - r, t, l.toFloat(), 0f, dw - l - r, t.toFloat())
    dP(sw - r, 0, r, t, dw - r, 0f, r.toFloat(), t.toFloat())
    dP(0, t, l, sh - t - b, 0f, t.toFloat(), l.toFloat(), dh - t - b)
    dP(l, t, sw - l - r, sh - t - b, l.toFloat(), t.toFloat(), dw - l - r, dh - t - b)
    dP(sw - r, t, r, sh - t - b, dw - r, t.toFloat(), r.toFloat(), dh - t - b)
    dP(0, sh - b, l, b, 0f, dh - b, l.toFloat(), b.toFloat())
    dP(l, sh - b, sw - l - r, b, l.toFloat(), dh - b, dw - l - r, b.toFloat())
    dP(sw - r, sh - b, r, b, dw - r, dh - b, r.toFloat(), b.toFloat())
}

private fun DrawScope.drawCheckerboard(rect: Rect, checkerColor: Color) {
    clipRect(rect.left, rect.top, rect.right, rect.bottom) {
        val s = 12.dp.toPx()
        val cols = ceil(rect.width / s).toInt() + 1
        val rows = ceil(rect.height / s).toInt() + 1
        for (i in 0 until rows) {
            for (j in 0 until cols) {
                if ((i + j) % 2 == 0) drawRect(
                    checkerColor.copy(alpha = 0.3f),
                    Offset(rect.left + j * s, rect.top + i * s),
                    Size(s, s)
                )
            }
        }
    }
}

@Composable
private fun SizeInputRow(vW: Int, vH: Int, onW: (Int) -> Unit, onH: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        com.uiforge.ui.component.NumberOutlinedTextField(
            value = vW.toString(),
            onValueChange = { onW(it.toIntOrNull() ?: vW) },
            label = { Text(stringResource(Res.string.label_width_short)) },
            modifier = Modifier.weight(1f),
            isFloat = false
        )
        com.uiforge.ui.component.NumberOutlinedTextField(
            value = vH.toString(),
            onValueChange = { onH(it.toIntOrNull() ?: vH) },
            label = { Text(stringResource(Res.string.label_height_short)) },
            modifier = Modifier.weight(1f),
            isFloat = false
        )
    }
}

@Composable
private fun NinePatchInputGrid(c: NinePatchConfig, iW: Int, iH: Int, onC: (NinePatchConfig) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.uiforge.ui.component.NumberOutlinedTextField(
                value = c.left.toString(),
                onValueChange = { onC(c.copy(left = (it.toIntOrNull() ?: 0).coerceIn(0, iW / 2))) },
                label = { Text(stringResource(Res.string.label_left_short)) },
                modifier = Modifier.weight(1f),
                isFloat = false
            )
            com.uiforge.ui.component.NumberOutlinedTextField(
                value = c.right.toString(),
                onValueChange = { onC(c.copy(right = (it.toIntOrNull() ?: 0).coerceIn(0, iW / 2))) },
                label = { Text(stringResource(Res.string.label_right_short)) },
                modifier = Modifier.weight(1f),
                isFloat = false
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.uiforge.ui.component.NumberOutlinedTextField(
                value = c.top.toString(),
                onValueChange = { onC(c.copy(top = (it.toIntOrNull() ?: 0).coerceIn(0, iH / 2))) },
                label = { Text(stringResource(Res.string.label_top_short)) },
                modifier = Modifier.weight(1f),
                isFloat = false
            )
            com.uiforge.ui.component.NumberOutlinedTextField(
                value = c.bottom.toString(),
                onValueChange = { onC(c.copy(bottom = (it.toIntOrNull() ?: 0).coerceIn(0, iH / 2))) },
                label = { Text(stringResource(Res.string.label_bottom_short)) },
                modifier = Modifier.weight(1f),
                isFloat = false
            )
        }
    }
}
