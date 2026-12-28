package com.uiforge.ui.dialog.asset

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.uiforge.model.ui.ImageScaleMode
import com.uiforge.model.ui.NinePatchConfig
import com.uiforge.model.ui.SerialRect
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppDropdownSelect
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.NumberOutlinedTextField
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.draggableDialogHandle
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.canvasBackground
import com.uiforge.ui.theme.canvasSelection
import com.uiforge.ui.theme.success
import com.uiforge.utils.extractImageSubsetToImage
import com.uiforge.utils.getNonTransparentBounds
import com.uiforge.utils.readLocalFileBytes
import com.uiforge.utils.scaleImage
import com.uiforge.utils.toImageBitmap
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.skia.EncodedImageFormat
import uiforge.composeapp.generated.resources.*
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private enum class NinePatchDragTarget {
    NONE, LEFT, TOP, RIGHT, BOTTOM
}

/**
 * 图像高级编辑器弹窗。
 *
 * 整合原图查看、裁剪、九宫格切割与缩放模式配置。
 * 顶部常驻通栏标题栏（带裁剪模式开关与关闭按钮）；
 * 左侧为交互画布区（支持棋盘格、裁剪框等比/居中缩放、九宫格分割线拖拽）；
 * 右侧为固定控制面板（显示透明底网格、缩放模式与九宫格输入、纹理集插槽与全宽保存按钮）。
 *
 * @param initialImageUri 初始加载的图片本地物理或相对路径
 * @param targetWidth 目标的预期宽度
 * @param targetHeight 目标的预期高度
 * @param isBlockTarget 是否来自画布图元（若为 true 则可编辑缩放模式与九宫格，若为 false 仅展示只读提示）
 * @param initialScaleMode 初始缩放模式
 * @param initialNinePatchConfig 初始九宫格边距配置
 * @param textureSetSection 纹理集/导出配置插槽
 * @param onDismiss 点击关闭弹窗回调
 * @param onConfirm 确认应用编辑回调（处理后的图片字节流、是否产生像素改动、原始裁剪字节流、缩放模式、九宫格配置）
 */
@Composable
fun ImageEditorDialog(
    initialImageUri: String? = null,
    targetWidth: Float? = null,
    targetHeight: Float? = null,
    isBlockTarget: Boolean = false,
    initialScaleMode: ImageScaleMode = ImageScaleMode.NONE,
    initialNinePatchConfig: NinePatchConfig = NinePatchConfig(),
    textureSetSection: (@Composable () -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: (
        editedBytes: ByteArray,
        hasPixelChanged: Boolean,
        originalCropBytes: ByteArray?,
        scaleMode: ImageScaleMode,
        ninePatchConfig: NinePatchConfig
    ) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val spacing = LocalAppSpacing.current

    // 基础尺寸参数
    val finalTargetW = targetWidth ?: 100f
    val finalTargetH = targetHeight ?: 100f
    val targetRatio = finalTargetW / finalTargetH

    // 核心状态：当前图片字节流与位图
    var currentBytes by remember { mutableStateOf<ByteArray?>(null) }
    var originalCropBytes by remember { mutableStateOf<ByteArray?>(null) }
    var isInitializing by remember { mutableStateOf(true) }
    var isProcessing by remember { mutableStateOf(false) }

    LaunchedEffect(initialImageUri) {
        val uri = initialImageUri
        if (uri != null) {
            currentBytes = readLocalFileBytes(uri)
        }
        isInitializing = false
    }

    val imageBitmap by produceState<ImageBitmap?>(null, currentBytes) {
        value = currentBytes?.toImageBitmap()
    }

    // 缩放模式与九宫格配置状态
    var selectedScaleMode by remember(initialScaleMode) { mutableStateOf(initialScaleMode) }
    var selectedNinePatchConfig by remember(initialNinePatchConfig) { mutableStateOf(initialNinePatchConfig) }

    // 裁剪工具激活开关
    var isCropToolActive by remember { mutableStateOf(false) }

    // 透明棋盘格开关
    var showTransparencyGrid by remember { mutableStateOf(true) }

    // 画布与裁剪状态
    var containerSize by remember { mutableStateOf(Size.Zero) }
    var cropOffset by remember { mutableStateOf(Offset.Zero) }
    var cropSize by remember { mutableStateOf(Size.Zero) }
    var imageDisplayRect by remember { mutableStateOf(Rect.Zero) }

    // 状态脏标记与确认弹窗
    var hasUnappliedCrop by remember { mutableStateOf(false) }
    var hasPixelChanged by remember { mutableStateOf(false) }
    var showSaveConfirmDialog by remember { mutableStateOf(false) }

    // 裁剪执行逻辑
    fun applyCropLogic(): Boolean {
        val bytes = currentBytes ?: return false
        val img = imageBitmap ?: return false
        if (imageDisplayRect.width <= 0 || imageDisplayRect.height <= 0) return false

        val relX = (cropOffset.x - imageDisplayRect.left) / imageDisplayRect.width
        val relY = (cropOffset.y - imageDisplayRect.top) / imageDisplayRect.height
        val relW = cropSize.width / imageDisplayRect.width
        val relH = cropSize.height / imageDisplayRect.height

        val absX = relX * img.width
        val absY = relY * img.height
        val absW = relW * img.width
        val absH = relH * img.height

        val croppedImage = extractImageSubsetToImage(
            bytes, SerialRect(absX, absY, absX + absW, absY + absH),
            img.width.toFloat(), img.height.toFloat()
        ) ?: return false

        val format = EncodedImageFormat.PNG
        originalCropBytes = croppedImage.encodeToData(format, 100)?.bytes

        val scaledBytes = scaleImage(
            croppedImage, finalTargetW.toInt(), finalTargetH.toInt(), true
        )

        if (scaledBytes != null) {
            currentBytes = scaledBytes
            hasUnappliedCrop = false
            hasPixelChanged = true
            return true
        }
        return false
    }

    // 当容器尺寸、位图或裁剪模式激活状态变化时，初始化裁剪框
    LaunchedEffect(containerSize, imageBitmap, isCropToolActive) {
        if (!isCropToolActive) return@LaunchedEffect
        val img = imageBitmap ?: return@LaunchedEffect
        if (containerSize.width <= 0 || containerSize.height <= 0) return@LaunchedEffect

        val containerRatio = containerSize.width / containerSize.height
        val imgRatio = img.width.toFloat() / img.height

        val displayW: Float
        val displayH: Float
        if (imgRatio > containerRatio) {
            displayW = containerSize.width * 0.9f
            displayH = displayW / imgRatio
        } else {
            displayH = containerSize.height * 0.9f
            displayW = displayH * imgRatio
        }

        val left = (containerSize.width - displayW) / 2f
        val top = (containerSize.height - displayH) / 2f
        imageDisplayRect = Rect(left, top, left + displayW, top + displayH)

        val initialW: Float
        val initialH: Float
        if (displayW / displayH > targetRatio) {
            initialH = displayH * 0.85f
            initialW = initialH * targetRatio
        } else {
            initialW = displayW * 0.85f
            initialH = initialW / targetRatio
        }

        cropSize = Size(initialW, initialH)
        cropOffset = Offset(
            imageDisplayRect.left + (displayW - initialW) / 2f,
            imageDisplayRect.top + (displayH - initialH) / 2f
        )
    }

    AppDraggableDialog(onDismissRequest = onDismiss) { draggableState ->
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = spacing.dialogLargeWidth)
                .fillMaxHeight(0.86f)
                .heightIn(max = 720.dp),
            shape = AppShapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            if (isInitializing) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    // 顶部独立通栏标题栏 (min = 44.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .draggableDialogHandle(draggableState)
                            .padding(horizontal = spacing.medium, vertical = spacing.extraSmall),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 左侧图标 + 标题
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.small)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(Res.string.editor_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // 中部「裁剪」工具激活开关
                        AppButton(
                            text = if (isCropToolActive) {
                                stringResource(Res.string.editor_crop_tool_active)
                            } else {
                                stringResource(Res.string.editor_crop_tool)
                            },
                            icon = Icons.Default.Crop,
                            onClick = { isCropToolActive = !isCropToolActive },
                            tier = AppButtonTier.COMPACT,
                            variant = if (isCropToolActive) AppButtonVariant.PRIMARY else AppButtonVariant.OUTLINED,
                            customColor = if (isCropToolActive) MaterialTheme.colorScheme.primary else null,
                            modifier = Modifier.tip(stringResource(Res.string.editor_crop_tool))
                        )

                        // 右侧关闭按钮
                        AppIconButton(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            onClick = onDismiss
                        )
                    }

                    HorizontalDivider()

                    // 下方左右双栏工作区
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        // [左侧] 画布交互区
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.canvasBackground)
                                .clipToBounds()
                                .onGloballyPositioned { containerSize = it.size.toSize() },
                            contentAlignment = Alignment.Center
                        ) {
                            val img = imageBitmap
                            if (img != null) {
                                if (isCropToolActive) {
                                    // 裁剪模式画布：仅在图片实际显示矩形下方绘制高对比度棋盘格
                                    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                                    Canvas(Modifier.fillMaxSize()) {
                                        if (imageDisplayRect != Rect.Zero) {
                                            if (showTransparencyGrid) {
                                                drawCheckerboard(imageDisplayRect, isDarkTheme)
                                            }
                                            drawImage(
                                                image = img,
                                                dstOffset = IntOffset(imageDisplayRect.left.roundToInt(), imageDisplayRect.top.roundToInt()),
                                                dstSize = IntSize(imageDisplayRect.width.roundToInt(), imageDisplayRect.height.roundToInt())
                                            )
                                        }
                                    }

                                    // 裁剪选框交互层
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
                                            // 右下角等比缩放手柄 (支持 Alt 居中缩放)
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .size(28.dp)
                                                    .background(MaterialTheme.colorScheme.canvasSelection, RoundedCornerShape(topStart = 8.dp))
                                                    .pointerInput(imageDisplayRect) {
                                                        awaitPointerEventScope {
                                                            while (true) {
                                                                val down = awaitFirstDown()
                                                                val pointerId = down.id
                                                                while (true) {
                                                                    val event = awaitPointerEvent()
                                                                    val change = event.changes.find { it.id == pointerId } ?: break
                                                                    if (change.changedToUp()) break
                                                                    val isAlt = event.keyboardModifiers.isAltPressed
                                                                    val dragAmount = change.positionChange()
                                                                    change.consume()

                                                                    val currentS = cropSize
                                                                    val currentO = cropOffset

                                                                    if (isAlt) {
                                                                        val delta = if (abs(dragAmount.x) > abs(dragAmount.y)) dragAmount.x else dragAmount.y * targetRatio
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
                                                                        val maxW = imageDisplayRect.right - currentO.x
                                                                        val maxH = imageDisplayRect.bottom - currentO.y
                                                                        var dX = dragAmount.x
                                                                        var dY = dX / targetRatio
                                                                        if (currentS.width + dX > maxW) {
                                                                            dX = maxW - currentS.width
                                                                            dY = dX / targetRatio
                                                                        }
                                                                        if (currentS.height + dY > maxH) {
                                                                            dY = maxH - currentS.height
                                                                            dX = dY * targetRatio
                                                                        }
                                                                        val finalW = (currentS.width + dX).coerceAtLeast(30f)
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
                                                    tint = MaterialTheme.colorScheme.onPrimary
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    // 非裁剪模式画布 (支持缩放平移，九宫格切割线实时交互)
                                    ImageEditorStageCanvas(
                                        imageBitmap = img,
                                        scaleMode = selectedScaleMode,
                                        ninePatchConfig = selectedNinePatchConfig,
                                        showTransparencyGrid = showTransparencyGrid,
                                        onNinePatchConfigChange = { selectedNinePatchConfig = it }
                                    )
                                }

                                // 左上角尺寸徽标
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(spacing.medium)
                                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = stringResource(Res.string.editor_current_base_size, img.width, img.height),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        if (isCropToolActive && cropSize.width > 0 && cropSize.height > 0 && imageDisplayRect.width > 0) {
                                            val scaleX = img.width / imageDisplayRect.width
                                            val scaleY = img.height / imageDisplayRect.height
                                            val actW = (cropSize.width * scaleX).roundToInt()
                                            val actH = (cropSize.height * scaleY).roundToInt()
                                            Text(
                                                text = stringResource(Res.string.editor_crop_current_size, actW, actH),
                                                color = MaterialTheme.colorScheme.success,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = stringResource(Res.string.editor_no_image),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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

                        VerticalDivider()

                        // [右侧] 控制面板 (无论裁剪是否激活保持完全相同的固定布局，无 Tab 分页，宽度 350.dp)
                        Surface(
                            modifier = Modifier.width(350.dp).fillMaxHeight(),
                            tonalElevation = 2.dp
                        ) {
                            Column(Modifier.fillMaxSize()) {
                                val sidebarScrollState = rememberScrollState()
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(sidebarScrollState)
                                            .padding(spacing.medium),
                                        verticalArrangement = Arrangement.spacedBy(spacing.medium)
                                    ) {
                                        // ① 显示透明底网格 Checkbox (整行 clickable，默认选中)
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable { showTransparencyGrid = !showTransparencyGrid }
                                                .padding(vertical = 4.dp)
                                        ) {
                                            Checkbox(
                                                checked = showTransparencyGrid,
                                                onCheckedChange = { showTransparencyGrid = it }
                                            )
                                            Spacer(Modifier.width(spacing.extraSmall))
                                            Text(
                                                text = stringResource(Res.string.editor_show_transparency_grid),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        HorizontalDivider(thickness = 0.5.dp)

                                        // ② 缩放模式与九宫格配置（统一展示，不区分打开方式）
                                        Column(verticalArrangement = Arrangement.spacedBy(spacing.small)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(spacing.small)
                                            ) {
                                                Text(
                                                    text = stringResource(Res.string.editor_scale_mode_label),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.widthIn(min = 60.dp)
                                                )

                                                val labelNone = stringResource(Res.string.prop_image_scale_none)
                                                val labelNinePatch = stringResource(Res.string.prop_image_scale_nine_patch)
                                                val labelTiled = stringResource(Res.string.prop_image_scale_tiled)
                                                AppDropdownSelect(
                                                    items = ImageScaleMode.entries,
                                                    selectedItem = selectedScaleMode,
                                                    onItemSelected = { selectedScaleMode = it },
                                                    itemLabel = {
                                                        when (it) {
                                                            ImageScaleMode.NONE -> labelNone
                                                            ImageScaleMode.NINE_PATCH -> labelNinePatch
                                                            ImageScaleMode.TILED -> labelTiled
                                                        }
                                                    },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }

                                            if (selectedScaleMode == ImageScaleMode.NINE_PATCH) {
                                                Spacer(Modifier.height(spacing.extraSmall))
                                                Text(
                                                    text = stringResource(Res.string.editor_nine_patch_lines_label),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.secondary
                                                )
                                                NinePatchInputGrid(
                                                    c = selectedNinePatchConfig,
                                                    iW = imageBitmap?.width ?: 1,
                                                    iH = imageBitmap?.height ?: 1,
                                                    onC = { selectedNinePatchConfig = it }
                                                )
                                            }
                                        }

                                        // 裁剪模式下快速辅助按钮
                                        if (isCropToolActive) {
                                            HorizontalDivider(thickness = 0.5.dp)
                                            AppButton(
                                                text = stringResource(Res.string.editor_action_auto_fit),
                                                icon = Icons.Default.AutoFixHigh,
                                                onClick = {
                                                    coroutineScope.launch {
                                                        val bytes = currentBytes ?: return@launch
                                                        val bounds = getNonTransparentBounds(bytes)
                                                        val imgBitmap = imageBitmap ?: return@launch
                                                        if (bounds != null && imageDisplayRect != Rect.Zero) {
                                                            val scaleX = imageDisplayRect.width / imgBitmap.width.toFloat()
                                                            val scaleY = imageDisplayRect.height / imgBitmap.height.toFloat()

                                                            val subjL = imageDisplayRect.left + bounds.left * scaleX
                                                            val subjT = imageDisplayRect.top + bounds.top * scaleY
                                                            val subjW = bounds.width * scaleX
                                                            val subjH = bounds.height * scaleY

                                                            val contentCenterX = subjL + subjW / 2f
                                                            val contentCenterY = subjT + subjH / 2f

                                                            var nW = if (subjW / subjH > targetRatio) subjW else subjH * targetRatio
                                                            var nH = nW / targetRatio
                                                            nW *= 1.05f
                                                            nH *= 1.05f

                                                            if (nW > imageDisplayRect.width) {
                                                                nW = imageDisplayRect.width
                                                                nH = nW / targetRatio
                                                            }
                                                            if (nH > imageDisplayRect.height) {
                                                                nH = imageDisplayRect.height
                                                                nW = nH * targetRatio
                                                            }

                                                            var nX = contentCenterX - nW / 2f
                                                            var nY = contentCenterY - nH / 2f
                                                            nX = nX.coerceIn(imageDisplayRect.left, imageDisplayRect.right - nW)
                                                            nY = nY.coerceIn(imageDisplayRect.top, imageDisplayRect.bottom - nH)

                                                            cropSize = Size(nW, nH)
                                                            cropOffset = Offset(nX, nY)
                                                            hasUnappliedCrop = true
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                tier = AppButtonTier.COMPACT,
                                                variant = AppButtonVariant.OUTLINED
                                            )
                                        }

                                        // ③ 纹理集插槽
                                        if (textureSetSection != null) {
                                            HorizontalDivider(thickness = 0.5.dp)
                                            textureSetSection()
                                        }
                                    }

                                    VerticalScrollbarAdapter(
                                        scrollState = sidebarScrollState,
                                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                                    )
                                }

                                HorizontalDivider()

                                // ④ 底部操作栏：全宽单行主按钮「保存」
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    tonalElevation = 2.dp
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth().padding(spacing.medium)) {
                                        AppButton(
                                            text = stringResource(Res.string.editor_action_save),
                                            icon = Icons.Default.Check,
                                            onClick = {
                                                if (hasUnappliedCrop || hasPixelChanged) {
                                                    showSaveConfirmDialog = true
                                                } else {
                                                    val bytes = currentBytes ?: return@AppButton
                                                    onConfirm(bytes, false, null, selectedScaleMode, selectedNinePatchConfig)
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            tier = AppButtonTier.STANDARD,
                                            variant = AppButtonVariant.PRIMARY,
                                            customColor = MaterialTheme.colorScheme.primary,
                                            enabled = currentBytes != null && !isProcessing
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 保存二次确认弹窗
        if (showSaveConfirmDialog) {
            AppDraggableAlertDialog(
                onDismissRequest = { showSaveConfirmDialog = false },
                title = {
                    Text(
                        text = stringResource(Res.string.editor_save_confirm_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                text = {
                    Text(
                        text = stringResource(Res.string.editor_save_confirm_message),
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    AppButton(
                        text = stringResource(Res.string.action_confirm),
                        onClick = {
                            showSaveConfirmDialog = false
                            isProcessing = true
                            coroutineScope.launch {
                                var cropOk = true
                                if (hasUnappliedCrop) {
                                    cropOk = applyCropLogic()
                                }
                                isProcessing = false
                                if (cropOk) {
                                    val bytes = currentBytes ?: return@launch
                                    onConfirm(bytes, true, originalCropBytes, selectedScaleMode, selectedNinePatchConfig)
                                }
                            }
                        },
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.PRIMARY,
                        customColor = MaterialTheme.colorScheme.primary
                    )
                },
                dismissButton = {
                    AppButton(
                        text = stringResource(Res.string.prop_cancel),
                        onClick = { showSaveConfirmDialog = false },
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.GHOST
                    )
                }
            )
        }
    }
}

/**
 * 非裁剪模式画布：缩放与平移查看，九宫格切割线拖拽，精确在图片下方绘制透明底网格。
 */
@Composable
private fun ImageEditorStageCanvas(
    imageBitmap: ImageBitmap,
    scaleMode: ImageScaleMode,
    ninePatchConfig: NinePatchConfig,
    showTransparencyGrid: Boolean,
    onNinePatchConfigChange: (NinePatchConfig) -> Unit
) {
    var viewZoom by remember(imageBitmap) { mutableStateOf(1f) }
    var viewOffset by remember(imageBitmap) { mutableStateOf(Offset.Zero) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var activeLine by remember { mutableStateOf(NinePatchDragTarget.NONE) }
    var isRightMouseDragging by remember { mutableStateOf(false) }

    val canvasSelectionColor = MaterialTheme.colorScheme.canvasSelection
    val successColor = MaterialTheme.colorScheme.success
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    // 使用 rememberUpdatedState 防止拖拽时因状态变更取消重启 pointerInput 协程导致手势中断
    val currentScaleMode by rememberUpdatedState(scaleMode)
    val currentNinePatchConfig by rememberUpdatedState(ninePatchConfig)
    val currentOnNinePatchConfigChange by rememberUpdatedState(onNinePatchConfigChange)
    val currentViewZoom by rememberUpdatedState(viewZoom)
    val currentViewOffset by rememberUpdatedState(viewOffset)
    val currentStageSize by rememberUpdatedState(stageSize)
    val currentIsRightMouseDragging by rememberUpdatedState(isRightMouseDragging)

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onGloballyPositioned { stageSize = it.size }
            // 滚轮平滑缩放
            .pointerInput(imageBitmap) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Scroll) {
                            val change = event.changes.firstOrNull() ?: continue
                            val delta = change.scrollDelta.y
                            val factor = if (delta > 0) 0.9f else 1.1f
                            val oldZoom = currentViewZoom
                            val newZoom = (oldZoom * factor).coerceIn(0.1f, 15f)
                            val center = Offset(currentStageSize.width / 2f, currentStageSize.height / 2f)
                            val relCursor = change.position - center
                            viewZoom = newZoom
                            viewOffset = relCursor - (relCursor - currentViewOffset) * (newZoom / oldZoom)
                            change.consume()
                        }
                    }
                }
            }
            // 右键自由平移
            .pointerInput(imageBitmap) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.buttons.isSecondaryPressed) {
                            isRightMouseDragging = true
                            if (event.type == PointerEventType.Move) {
                                val change = event.changes.firstOrNull()
                                if (change != null) {
                                    viewOffset = currentViewOffset + (change.position - change.previousPosition)
                                    change.consume()
                                }
                            }
                        } else if (currentIsRightMouseDragging) {
                            isRightMouseDragging = false
                        }
                    }
                }
            }
            // 左键手势：九宫格切割线拖拽或平移（仅依赖 imageBitmap，拖拽过程永不中断）
            .pointerInput(imageBitmap) {
                detectDragGestures(
                    onDragStart = { start ->
                        if (currentIsRightMouseDragging) return@detectDragGestures
                        val sizeNow = currentStageSize
                        if (currentScaleMode == ImageScaleMode.NINE_PATCH && sizeNow.width > 0 && sizeNow.height > 0) {
                            val imgW = imageBitmap.width.toFloat()
                            val imgH = imageBitmap.height.toFloat()
                            val baseFitScale = minOf(sizeNow.width / imgW, sizeNow.height / imgH) * 0.85f
                            val dispW = imgW * baseFitScale * currentViewZoom
                            val dispH = imgH * baseFitScale * currentViewZoom
                            val dispX = (sizeNow.width - dispW) / 2f + currentViewOffset.x
                            val dispY = (sizeNow.height - dispH) / 2f + currentViewOffset.y
                            val cfg = currentNinePatchConfig

                            val ext = 18.dp.toPx()
                            val slop = 14.dp.toPx()

                            val inYRange = start.y in (dispY - ext)..(dispY + dispH + ext)
                            val inXRange = start.x in (dispX - ext)..(dispX + dispW + ext)

                            val candidates = buildList {
                                if (inYRange) {
                                    add(NinePatchDragTarget.LEFT to abs(start.x - (dispX + (cfg.left / imgW) * dispW)))
                                    add(NinePatchDragTarget.RIGHT to abs(start.x - (dispX + ((imgW - cfg.right) / imgW) * dispW)))
                                }
                                if (inXRange) {
                                    add(NinePatchDragTarget.TOP to abs(start.y - (dispY + (cfg.top / imgH) * dispH)))
                                    add(NinePatchDragTarget.BOTTOM to abs(start.y - (dispY + ((imgH - cfg.bottom) / imgH) * dispH)))
                                }
                            }
                            val best = candidates.filter { it.second <= slop }.minByOrNull { it.second }
                            activeLine = best?.first ?: NinePatchDragTarget.NONE
                        } else {
                            activeLine = NinePatchDragTarget.NONE
                        }
                    },
                    onDragEnd = { activeLine = NinePatchDragTarget.NONE },
                    onDragCancel = { activeLine = NinePatchDragTarget.NONE },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (activeLine == NinePatchDragTarget.NONE) {
                            viewOffset = currentViewOffset + dragAmount
                        } else {
                            val sizeNow = currentStageSize
                            if (sizeNow.width <= 0 || sizeNow.height <= 0) return@detectDragGestures
                            val imgW = imageBitmap.width.toFloat()
                            val imgH = imageBitmap.height.toFloat()
                            val baseFitScale = minOf(sizeNow.width / imgW, sizeNow.height / imgH) * 0.85f
                            val dispW = imgW * baseFitScale * currentViewZoom
                            val dispH = imgH * baseFitScale * currentViewZoom
                            val dispX = (sizeNow.width - dispW) / 2f + currentViewOffset.x
                            val dispY = (sizeNow.height - dispH) / 2f + currentViewOffset.y
                            val cfg = currentNinePatchConfig

                            val mouseX = change.position.x
                            val mouseY = change.position.y

                            when (activeLine) {
                                NinePatchDragTarget.LEFT -> {
                                    val newLeft = ((mouseX - dispX) / dispW * imgW).roundToInt()
                                        .coerceIn(0, (imgW.toInt() - cfg.right - 1).coerceAtLeast(0))
                                    currentOnNinePatchConfigChange(cfg.copy(left = newLeft))
                                }
                                NinePatchDragTarget.RIGHT -> {
                                    val newRight = ((dispX + dispW - mouseX) / dispW * imgW).roundToInt()
                                        .coerceIn(0, (imgW.toInt() - cfg.left - 1).coerceAtLeast(0))
                                    currentOnNinePatchConfigChange(cfg.copy(right = newRight))
                                }
                                NinePatchDragTarget.TOP -> {
                                    val newTop = ((mouseY - dispY) / dispH * imgH).roundToInt()
                                        .coerceIn(0, (imgH.toInt() - cfg.bottom - 1).coerceAtLeast(0))
                                    currentOnNinePatchConfigChange(cfg.copy(top = newTop))
                                }
                                NinePatchDragTarget.BOTTOM -> {
                                    val newBottom = ((dispY + dispH - mouseY) / dispH * imgH).roundToInt()
                                        .coerceIn(0, (imgH.toInt() - cfg.top - 1).coerceAtLeast(0))
                                    currentOnNinePatchConfigChange(cfg.copy(bottom = newBottom))
                                }
                                NinePatchDragTarget.NONE -> {}
                            }
                        }
                    }
                )
            }
    ) {
        if (stageSize.width <= 0 || stageSize.height <= 0) return@Canvas
        val imgW = imageBitmap.width.toFloat()
        val imgH = imageBitmap.height.toFloat()
        val baseFitScale = minOf(stageSize.width / imgW, stageSize.height / imgH) * 0.85f
        val dispW = imgW * baseFitScale * viewZoom
        val dispH = imgH * baseFitScale * viewZoom
        val dispX = (stageSize.width - dispW) / 2f + viewOffset.x
        val dispY = (stageSize.height - dispH) / 2f + viewOffset.y
        val imageRect = Rect(dispX, dispY, dispX + dispW, dispY + dispH)

        // ① 精确在图片所占据的实际显示矩形下方绘制高对比度透明棋盘格
        if (showTransparencyGrid) {
            drawCheckerboard(imageRect, isDarkTheme)
        }

        // ② 绘制图片
        drawImage(
            image = imageBitmap,
            dstOffset = IntOffset(dispX.roundToInt(), dispY.roundToInt()),
            dstSize = IntSize(dispW.roundToInt(), dispH.roundToInt())
        )

        // ③ 九宫格辅助线浮在图片上方并适度外延，双层高对比度描边+端头抓手圆点
        if (scaleMode == ImageScaleMode.NINE_PATCH) {
            val lineL = dispX + (ninePatchConfig.left / imgW) * dispW
            val lineR = dispX + ((imgW - ninePatchConfig.right) / imgW) * dispW
            val lineT = dispY + (ninePatchConfig.top / imgH) * dispH
            val lineB = dispY + ((imgH - ninePatchConfig.bottom) / imgH) * dispH
            val ext = 16.dp.toPx()

            fun drawFloatingGuideLine(start: Offset, end: Offset, isActive: Boolean) {
                val fgColor = if (isActive) canvasSelectionColor else successColor
                val bgStroke = if (isActive) 4.dp.toPx() else 3.dp.toPx()
                val fgStroke = if (isActive) 2.5.dp.toPx() else 1.5.dp.toPx()
                val handleRadius = if (isActive) 5.dp.toPx() else 3.5.dp.toPx()

                // 底层暗色对比描边（防止亮色图片吞掉辅助线）
                drawLine(
                    color = Color.Black.copy(alpha = 0.75f),
                    start = start,
                    end = end,
                    strokeWidth = bgStroke,
                    cap = StrokeCap.Round
                )
                // 上层亮色主线
                drawLine(
                    color = fgColor,
                    start = start,
                    end = end,
                    strokeWidth = fgStroke,
                    cap = StrokeCap.Round
                )
                // 两端外延抓手圆点
                drawCircle(color = Color.Black.copy(alpha = 0.75f), radius = handleRadius + 1.dp.toPx(), center = start)
                drawCircle(color = fgColor, radius = handleRadius, center = start)
                drawCircle(color = Color.Black.copy(alpha = 0.75f), radius = handleRadius + 1.dp.toPx(), center = end)
                drawCircle(color = fgColor, radius = handleRadius, center = end)
            }

            drawFloatingGuideLine(Offset(lineL, dispY - ext), Offset(lineL, dispY + dispH + ext), activeLine == NinePatchDragTarget.LEFT)
            drawFloatingGuideLine(Offset(lineR, dispY - ext), Offset(lineR, dispY + dispH + ext), activeLine == NinePatchDragTarget.RIGHT)
            drawFloatingGuideLine(Offset(dispX - ext, lineT), Offset(dispX + dispW + ext, lineT), activeLine == NinePatchDragTarget.TOP)
            drawFloatingGuideLine(Offset(dispX - ext, lineB), Offset(dispX + dispW + ext, lineB), activeLine == NinePatchDragTarget.BOTTOM)
        }
    }
}

private fun DrawScope.drawCheckerboard(rect: Rect, isDarkTheme: Boolean) {
    // 高对比度双色不透明透明底棋盘格，确保在暗色/亮色背景下均清晰可辨
    val colorA = if (isDarkTheme) Color(0xFF4B505B) else Color(0xFFE0E3E8)
    val colorB = if (isDarkTheme) Color(0xFF7B818E) else Color(0xFFFFFFFF)
    clipRect(rect.left, rect.top, rect.right, rect.bottom) {
        val s = 10.dp.toPx()
        val cols = ceil(rect.width / s).toInt() + 1
        val rows = ceil(rect.height / s).toInt() + 1
        for (i in 0 until rows) {
            for (j in 0 until cols) {
                drawRect(
                    color = if ((i + j) % 2 == 0) colorA else colorB,
                    topLeft = Offset(rect.left + j * s, rect.top + i * s),
                    size = Size(s, s)
                )
            }
        }
    }
}

@Composable
private fun NinePatchInputGrid(
    c: NinePatchConfig,
    iW: Int,
    iH: Int,
    onC: (NinePatchConfig) -> Unit
) {
    val spacing = LocalAppSpacing.current
    Column(verticalArrangement = Arrangement.spacedBy(spacing.small)) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
            NumberOutlinedTextField(
                value = c.left.toString(),
                onValueChange = { onC(c.copy(left = (it.toIntOrNull() ?: 0).coerceIn(0, (iW / 2).coerceAtLeast(0)))) },
                label = { Text(stringResource(Res.string.label_left_short)) },
                modifier = Modifier.weight(1f),
                isFloat = false
            )
            NumberOutlinedTextField(
                value = c.right.toString(),
                onValueChange = { onC(c.copy(right = (it.toIntOrNull() ?: 0).coerceIn(0, (iW / 2).coerceAtLeast(0)))) },
                label = { Text(stringResource(Res.string.label_right_short)) },
                modifier = Modifier.weight(1f),
                isFloat = false
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
            NumberOutlinedTextField(
                value = c.top.toString(),
                onValueChange = { onC(c.copy(top = (it.toIntOrNull() ?: 0).coerceIn(0, (iH / 2).coerceAtLeast(0)))) },
                label = { Text(stringResource(Res.string.label_top_short)) },
                modifier = Modifier.weight(1f),
                isFloat = false
            )
            NumberOutlinedTextField(
                value = c.bottom.toString(),
                onValueChange = { onC(c.copy(bottom = (it.toIntOrNull() ?: 0).coerceIn(0, (iH / 2).coerceAtLeast(0)))) },
                label = { Text(stringResource(Res.string.label_bottom_short)) },
                modifier = Modifier.weight(1f),
                isFloat = false
            )
        }
    }
}
