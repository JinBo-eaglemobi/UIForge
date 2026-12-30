package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.uiforge.ResizeHorizontalIcon
import com.uiforge.ResizeVerticalIcon
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.SerialRect
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.service.controller.ControllerLogicEngine
import com.uiforge.utils.UiGeometryHelper
import com.uiforge.utils.findBlockById
import com.uiforge.utils.findDirectScopeHitBlock
import com.uiforge.utils.readLocalFileBytes
import com.uiforge.utils.toImageBitmap
import com.uiforge.utils.geometry.RectTransformHelper
import com.uiforge.utils.geometry.TransformHandle
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppMenu
import com.uiforge.ui.component.AppMenuTier
import com.uiforge.ui.component.CursorMenuAnchor
import com.uiforge.ui.component.LocalAppFocusCoordinator
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.artboardBackground
import com.uiforge.ui.theme.artboardBorder
import com.uiforge.ui.theme.canvasBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.uistudio.model.UIStudioDataError
import com.uiforge.ui.uistudio.model.UIStudioRightTab
import com.uiforge.ui.uistudio.dialog.NestingRepairConfirmDialog
import com.uiforge.ui.uistudio.dialog.ReplaceBlockDialog
import com.uiforge.ui.uistudio.utils.StudioDataDiagnostics
import com.uiforge.ui.uistudio.model.UIStudioFocusArea
import com.uiforge.ui.uistudio.UIStudioViewModel
import com.uiforge.utils.AppLogger
import com.uiforge.service.PerformanceContextTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.uistudio_canvas_btn_new_view
import uiforge.composeapp.generated.resources.uistudio_canvas_deleted_close_tab
import uiforge.composeapp.generated.resources.uistudio_canvas_deleted_desc
import uiforge.composeapp.generated.resources.uistudio_canvas_deleted_title
import uiforge.composeapp.generated.resources.uistudio_canvas_empty_desc
import uiforge.composeapp.generated.resources.uistudio_canvas_empty_title

/**
 * UI Studio 中间核心交互画布组件。
 *
 * 功能特性：
 * 1. 默认自适应视口大小居中显示 (Fit to Viewport)，同时支持鼠标滚轮自由平滑缩放与拖拽平移；
 * 2. 选中视图时正式渲染该界面的真实像素线框尺寸与深色阴影；
 * 3. 处于活跃视图时，右下角悬浮「✨ AI Chat 智能排版」按钮。
 *
 * @param viewModel UI Studio 核心 ViewModel
 * @param assetPathResolver 哈希→素材相对路径解析器（素材库唯一账本）
 * @param modifier 外部修饰符
 */
@Composable
fun UIStudioCanvasArea(
    viewModel: UIStudioViewModel,
    templateRepo: TemplateRepository = remember { TemplateRepository() },
    bringSelectedBlockToFront: Boolean = false,
    disabledDiagnosticTypes: Set<String> = com.uiforge.ui.uistudio.model.UIStudioDataErrorType.DEFAULT_DISABLED_TYPES,
    isSpacePressed: Boolean = false,
    isHandToolActive: Boolean = false,
    onToggleHandTool: () -> Unit = {},
    onSpacePressedChange: (Boolean) -> Unit = {},
    assetPathResolver: (String?) -> String? = { null },
    assetUpdatedAtResolver: (String?) -> Long? = { hash -> viewModel.assetLibrary.findAssetByHash(hash)?.updatedAt },
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val state = viewModel.state
    val currentView = state.currentView
    val density = LocalDensity.current.density
    val safeDensity = density.coerceAtLeast(0.1f)

    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var isRightButtonDragging by remember { mutableStateOf(false) }
    var isSpaceDragging by remember { mutableStateOf(false) }
    var activeResizeHandle by remember { mutableStateOf<TransformHandle?>(null) }
    var resizingBlockId by remember { mutableStateOf<String?>(null) }
    var resizeInitialBounds by remember { mutableStateOf<SerialRect?>(null) }
    var currentCursorIcon by remember { mutableStateOf(PointerIcon.Default) }
    var showContextMenu by remember { mutableStateOf(false) }
    var contextMenuBlockId by remember { mutableStateOf<String?>(null) }
    var contextMenuAnchor by remember { mutableStateOf(Offset.Zero) }
    var replaceDialogBlock by remember { mutableStateOf<UIStudioBlock?>(null) }
    val focusRequester = remember { FocusRequester() }
    val focusCoordinator = LocalAppFocusCoordinator.current
    val focusOwnerToken = remember { Any() }

    val bitmapFontList by viewModel.bitmapFonts.fonts.collectAsState()
    val bitmapFontMap = remember(bitmapFontList) { bitmapFontList.associateBy { it.id } }

    val glyphBitmapCache = remember { mutableStateMapOf<String, ImageBitmap>() }
    LaunchedEffect(bitmapFontList, assetPathResolver) {
        withContext(Dispatchers.Default) {
            val hashes = bitmapFontList.flatMap { font -> font.glyphs.map { it.assetHash } }.toSet()
            for (hash in hashes) {
                if (hash.isBlank() || glyphBitmapCache.containsKey(hash)) continue
                val path = assetPathResolver(hash) ?: hash.takeIf { !it.startsWith("hash://") && (it.contains("/") || it.contains("\\")) }
                if (!path.isNullOrBlank()) {
                    val bytes = readLocalFileBytes(path)
                    val bmp = bytes?.toImageBitmap()
                    if (bmp != null) {
                        glyphBitmapCache[hash] = bmp
                    }
                }
            }
        }
    }
    val resolveGlyphBitmap: ((String) -> ImageBitmap?) = remember {
        { assetHash -> glyphBitmapCache[assetHash] }
    }

    LaunchedEffect(currentView?.id, state.activeContainerId) {
        showContextMenu = false
        contextMenuBlockId = null
    }

    DisposableEffect(focusCoordinator) {
        onDispose {
            if (focusCoordinator?.activeNonTextFocusOwner === focusOwnerToken) {
                focusCoordinator.activeNonTextFocusOwner = null
            }
        }
    }

    val activeContainer = state.activeContainerBlock
    val availablePages = state.project?.studioPages ?: emptyList()
    val assetSizeResolver: (String?) -> Pair<Float, Float>? = { hash ->
        viewModel.assetLibrary.findAssetByHash(hash)?.let { asset ->
            if (asset.width > 0 || asset.height > 0) asset.width.toFloat() to asset.height.toFloat() else null
        }
    }
    val renderableBlocks = remember(currentView, currentView?.blocks, activeContainer?.id, activeContainer?.opacity, availablePages, state.assetLibrary.items) {
        if (currentView == null) {
            emptyList()
        } else if (activeContainer != null) {
            // 容器独立编辑视口模式：仅渲染容器内部子组件（局部坐标，继承容器透明度）
            collectRenderableBlocks(
                blocks = activeContainer.children,
                availablePages = availablePages,
                parentOffsetX = 0f,
                parentOffsetY = 0f,
                parentLocked = activeContainer.isLocked,
                parentVisible = true,
                parentOpacity = activeContainer.effectiveOpacity,
                assetSizeResolver = assetSizeResolver
            )
        } else {
            // 全局主视图模式：全层级递归展平（纯动态解析页面引用）
            collectRenderableBlocks(
                blocks = currentView.blocks,
                availablePages = availablePages,
                assetSizeResolver = assetSizeResolver
            )
        }
    }
    val parsedControllers = remember(currentView?.controllers) {
        ControllerLogicEngine.parseControllers(currentView?.controllers.orEmpty())
    }
    val activeControllerPages = remember(parsedControllers) {
        ControllerLogicEngine.parseActivePages(parsedControllers)
    }
    val contextMenuBlock = remember(contextMenuBlockId, currentView, activeContainer) {
        val id = contextMenuBlockId ?: return@remember null
        if (activeContainer != null) {
            activeContainer.children.findBlockById(id) as? UIStudioBlock
        } else {
            currentView?.blocks?.findBlockById(id) as? UIStudioBlock
        }
    }
    val scopeOrigin = remember(activeContainer) {
        if (activeContainer != null) {
            val containerAbs = activeContainer.toAbsoluteBounds()
            containerAbs.left to containerAbs.top
        } else {
            0f to 0f
        }
    }
    val selectedBlockInScope = remember(currentView, activeContainer, state.selectedBlockId) {
        val selId = state.selectedBlockId ?: return@remember null
        if (activeContainer != null) {
            activeContainer.children.findBlockById(selId) as? UIStudioBlock
        } else {
            currentView?.blocks?.findBlockById(selId) as? UIStudioBlock
        }
    }
    val selectedAbsBoundsInScope = remember(selectedBlockInScope, renderableBlocks, scopeOrigin, availablePages) {
        val block = selectedBlockInScope ?: return@remember null
        // 优先复用 collectRenderableBlocks 推导出的真实渲染矩形（已含 targetPageId 引用尺寸与图片原图尺寸回退）
        val renderedRect = renderableBlocks
            .firstOrNull { !it.isFromReferencePage && it.block.id == block.id }
            ?.absBounds
        if (renderedRect != null && renderedRect.width > 0f && renderedRect.height > 0f) {
            renderedRect
        } else {
            val pageAbs = block.toAbsoluteBounds()
            val refPage = block.targetPageId?.takeIf { it.isNotBlank() }?.let { id ->
                availablePages.find { it.id == id }
            }
            val rawW = pageAbs.right - pageAbs.left
            val rawH = pageAbs.bottom - pageAbs.top
            val fallbackW = when {
                rawW > 0f -> rawW
                (refPage?.width ?: 0f) > 0f -> refPage!!.width
                else -> rawW
            }
            val fallbackH = when {
                rawH > 0f -> rawH
                (refPage?.height ?: 0f) > 0f -> refPage!!.height
                else -> rawH
            }
            SerialRect(
                pageAbs.left - scopeOrigin.first,
                pageAbs.top - scopeOrigin.second,
                pageAbs.left - scopeOrigin.first + fallbackW,
                pageAbs.top - scopeOrigin.second + fallbackH
            )
        }
    }
    val selectedBlockIsLocked = selectedBlockInScope?.isLocked == true

    val currentIsSpacePressed by rememberUpdatedState(isSpacePressed)
    val currentIsHandToolActive by rememberUpdatedState(isHandToolActive)
    val isPanMode = isSpacePressed || isHandToolActive
    val currentIsPanMode by rememberUpdatedState(isPanMode)
    val currentIsSpaceDragging by rememberUpdatedState(isSpaceDragging)
    val currentOnSpacePressedChange by rememberUpdatedState(onSpacePressedChange)
    val currentViewState by rememberUpdatedState(currentView)
    val currentActiveContainerId by rememberUpdatedState(state.activeContainerId)
    val currentActiveContainerBlock by rememberUpdatedState(state.activeContainerBlock)
    val currentPanOffset by rememberUpdatedState(state.panOffset)
    val currentScale by rememberUpdatedState(state.scale)
    val currentSafeDensity by rememberUpdatedState(safeDensity)
    val currentIsTransformMode by rememberUpdatedState(state.isTransformMode)
    val currentSelectedBlockId by rememberUpdatedState(state.selectedBlockId)
    val currentBringSelectedBlockToFront by rememberUpdatedState(bringSelectedBlockToFront)
    val currentSelectedBlock by rememberUpdatedState(selectedBlockInScope)
    val currentScopeOrigin by rememberUpdatedState(scopeOrigin)
    val currentSelectedAbsBounds by rememberUpdatedState(selectedAbsBoundsInScope)
    val currentSelectedLocked by rememberUpdatedState(selectedBlockIsLocked)

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(density) {
        viewModel.viewport.updateDensity(density)
    }

    // 自适应居中与初始视口联动（仅在用户显式触发居中、或首次打开未配置视口时执行一次，严禁随边栏拖动连续缩放！）
    LaunchedEffect(
        currentView?.id,
        state.activeContainerId,
        state.fitToViewportTrigger,
        state.isViewportInitialized
    ) {
        if (!state.isViewportInitialized) return@LaunchedEffect
        if (containerSize.width > 0 && containerSize.height > 0) {
            val activeKey = state.activeContainerId ?: state.currentViewId
            val hasCache = activeKey != null && state.viewViewportCache[activeKey] != null
            if (state.fitToViewportTrigger > 0L) {
                // 用户显式点击「自适应居中」按钮，基于当前视口执行一次居中
                viewModel.viewport.fitToViewport(
                    viewportWidth = containerSize.width.toFloat(),
                    viewportHeight = containerSize.height.toFloat(),
                    density = density
                )
            } else if (!hasCache && state.panOffset == Offset.Zero) {
                // 首次打开全新工程视图且无任何历史记录，执行一次初始 100% 居中
                viewModel.viewport.resetZoom(
                    viewportWidth = containerSize.width.toFloat(),
                    viewportHeight = containerSize.height.toFloat(),
                    density = density
                )
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.canvasBackground) // 深色工业底色
            .clipToBounds()
            .focusRequester(focusRequester)
            .focusable()
            .onFocusChanged { focusState ->
                if (focusState.isFocused) {
                    focusCoordinator?.activeNonTextFocusOwner = focusOwnerToken
                } else if (focusCoordinator?.activeNonTextFocusOwner === focusOwnerToken) {
                    focusCoordinator.activeNonTextFocusOwner = null
                }
            }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.key == Key.Spacebar) {
                    val isTextActive = focusCoordinator?.isTextInputActive ?: false
                    when (keyEvent.type) {
                        KeyEventType.KeyDown -> {
                            if (isTextActive) return@onPreviewKeyEvent false
                            if (!currentIsSpacePressed) {
                                AppLogger.d("SpacePan", "[UIStudioCanvas] Spacebar 激活临时抓手")
                            }
                            currentOnSpacePressedChange(true)
                            true
                        }
                        KeyEventType.KeyUp -> {
                            val shouldConsume = currentIsSpacePressed || !isTextActive
                            if (currentIsSpacePressed) {
                                AppLogger.d("SpacePan", "[UIStudioCanvas] Spacebar 释放临时抓手")
                            }
                            currentOnSpacePressedChange(false)
                            shouldConsume
                        }
                        else -> false
                    }
                } else false
            }
            .pointerHoverIcon(if (isPanMode || isSpaceDragging || isRightButtonDragging) PointerIcon.Hand else currentCursorIcon)
            .onSizeChanged { containerSize = it }
            .onGloballyPositioned { coords ->
                val b = coords.boundsInWindow()
                viewModel.viewport.updateCanvasWindowBounds(SerialRect(b.left, b.top, b.right, b.bottom))
                UiGeometryHelper.updateViewport(canvasBoundsInWindow = b)
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press) {
                            viewModel.pageManager.setFocusArea(UIStudioFocusArea.CANVAS_OR_HIERARCHY)
                            focusCoordinator?.activeNonTextFocusOwner = focusOwnerToken
                            runCatching { focusRequester.requestFocus() }
                        }
                    }
                }
            }
            .then(
                if (state.isCanvasDragHovered) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.selectedBorder, RoundedCornerShape(4.dp))
                } else {
                    Modifier
                }
            )
    ) {
        // 画布交互与手势层
        Box(
            modifier = Modifier
                .fillMaxSize()
                // 0. T 键 8 手柄变换模式：悬停光标感知与 PointerEventPass.Initial 手柄拖拽缩放
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val firstChange = event.changes.firstOrNull()
                            if (currentIsPanMode || isSpaceDragging || isRightButtonDragging || currentSelectedLocked) {
                                if (activeResizeHandle != null) {
                                    viewModel.canvasEditor.commitHistoryTransaction("缩放组件")
                                    activeResizeHandle = null
                                    resizingBlockId = null
                                    resizeInitialBounds = null
                                }
                                if (currentCursorIcon != PointerIcon.Default) {
                                    currentCursorIcon = PointerIcon.Default
                                }
                                continue
                            }

                            when (event.type) {
                                PointerEventType.Press -> {
                                    val selId = currentSelectedBlockId
                                    val selBounds = currentSelectedAbsBounds
                                    if (event.buttons.isPrimaryPressed && selId != null && selBounds != null && firstChange != null) {
                                        val lx = ((firstChange.position.x - currentPanOffset.x) / currentScale) / currentSafeDensity
                                        val ly = ((firstChange.position.y - currentPanOffset.y) / currentScale) / currentSafeDensity
                                        val slopLogical = (14f / currentScale) / currentSafeDensity
                                        val hit = RectTransformHelper.hitTestHandle(selBounds, lx, ly, slopLogical)
                                        if (hit != null) {
                                            activeResizeHandle = hit
                                            resizingBlockId = selId
                                            resizeInitialBounds = selBounds
                                            viewModel.canvasEditor.beginHistoryTransaction("缩放组件")
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                }
                                PointerEventType.Move -> {
                                    if (firstChange != null) {
                                        val lx = ((firstChange.position.x - currentPanOffset.x) / currentScale) / currentSafeDensity
                                        val ly = ((firstChange.position.y - currentPanOffset.y) / currentScale) / currentSafeDensity
                                        val activeHandle = activeResizeHandle
                                        val targetId = resizingBlockId
                                        val baseBounds = resizeInitialBounds
                                        if (activeHandle != null && targetId != null && baseBounds != null) {
                                            val newRect = RectTransformHelper.resizeRectDirectPin(
                                                current = baseBounds,
                                                handle = activeHandle,
                                                cursorPos = Offset(lx, ly),
                                                isAltCenterResize = event.keyboardModifiers.isAltPressed,
                                                lockAspectRatio = event.keyboardModifiers.isShiftPressed,
                                                minSize = 8f
                                            )
                                            val targetBlock = currentSelectedBlock
                                            val localRect = if (targetBlock != null) {
                                                val pageAbsRect = SerialRect(
                                                    newRect.left + currentScopeOrigin.first,
                                                    newRect.top + currentScopeOrigin.second,
                                                    newRect.right + currentScopeOrigin.first,
                                                    newRect.bottom + currentScopeOrigin.second
                                                )
                                                targetBlock.toLocalBounds(pageAbsRect)
                                            } else {
                                                newRect
                                            }
                                            viewModel.canvasEditor.updateBlockBounds(
                                                blockId = targetId,
                                                left = localRect.left,
                                                top = localRect.top,
                                                width = localRect.width,
                                                height = localRect.height,
                                                recordHistory = false
                                            )
                                            firstChange.consume()
                                        } else {
                                            val selBounds = currentSelectedAbsBounds
                                            currentCursorIcon = if (selBounds != null) {
                                                val slopLogical = (14f / currentScale) / currentSafeDensity
                                                when (RectTransformHelper.hitTestHandle(selBounds, lx, ly, slopLogical)) {
                                                    TransformHandle.TOP_CENTER, TransformHandle.BOTTOM_CENTER -> ResizeVerticalIcon
                                                    TransformHandle.CENTER_LEFT, TransformHandle.CENTER_RIGHT -> ResizeHorizontalIcon
                                                    TransformHandle.TOP_LEFT, TransformHandle.BOTTOM_RIGHT -> ResizeHorizontalIcon
                                                    TransformHandle.TOP_RIGHT, TransformHandle.BOTTOM_LEFT -> ResizeVerticalIcon
                                                    null -> PointerIcon.Default
                                                }
                                            } else {
                                                PointerIcon.Default
                                            }
                                        }
                                    }
                                }
                                PointerEventType.Release, PointerEventType.Exit -> {
                                    if (activeResizeHandle != null) {
                                        event.changes.forEach { it.consume() }
                                        viewModel.canvasEditor.commitHistoryTransaction("缩放组件")
                                        activeResizeHandle = null
                                        resizingBlockId = null
                                        resizeInitialBounds = null
                                        currentCursorIcon = PointerIcon.Default
                                    }
                                }
                                else -> {}
                            }
                        }
                    }
                }
                // 1. 鼠标滚轮缩放画布
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Scroll) {
                                val change = event.changes.firstOrNull() ?: continue
                                val delta = change.scrollDelta.y
                                if (delta != 0f) {
                                    val multiplier = if (delta > 0) 0.9f else 1.1f
                                    PerformanceContextTracker.recordAction("CanvasZoom")
                                    viewModel.viewport.onZoom(multiplier, change.position)
                                }
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
                // 2. 平移画布手势与右键菜单：支持「鼠标右键 / 中键拖拽」平移、纯右键点击弹出图元上下文菜单，以及「空格 / 抓手模式 + 鼠标左键 / 笔记本触控板双击拖动」
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        var secondaryPressStartPos: Offset? = null
                        var isSecondaryTracking = false
                        var hasSecondaryMovedBeyondSlop = false
                        var isMiddlePanning = false
                        val rightDragSlop = 4f

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val firstChange = event.changes.firstOrNull()
                            val hasPressedPointer = event.changes.any { it.pressed }
                            val isPrimaryOrTouchActive = event.buttons.isPrimaryPressed || hasPressedPointer
                            val isSpacePanStart = currentIsPanMode && isPrimaryOrTouchActive && !isSecondaryTracking && !isMiddlePanning
                            val isSpacePanActive = isSpaceDragging || isSpacePanStart

                            // A. 处理鼠标右键按下/移动拖拽/释放纯点击弹出上下文菜单
                            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed && !isMiddlePanning) {
                                isSecondaryTracking = true
                                hasSecondaryMovedBeyondSlop = false
                                secondaryPressStartPos = firstChange?.position
                                showContextMenu = false
                                event.changes.forEach { it.consume() }
                                continue
                            }

                            if (isSecondaryTracking) {
                                when (event.type) {
                                    PointerEventType.Move -> {
                                        if (event.buttons.isSecondaryPressed) {
                                            val change = event.changes.firstOrNull { it.pressed } ?: firstChange
                                            val startPos = secondaryPressStartPos
                                            if (!hasSecondaryMovedBeyondSlop) {
                                                val dist = if (change != null && startPos != null) {
                                                    (change.position - startPos).getDistance()
                                                } else 0f
                                                if (dist > rightDragSlop) {
                                                    hasSecondaryMovedBeyondSlop = true
                                                    isRightButtonDragging = true
                                                    PerformanceContextTracker.recordAction("CanvasPan")
                                                    if (change != null && startPos != null) {
                                                        val delta = change.position - startPos
                                                        if (delta.x != 0f || delta.y != 0f) {
                                                            viewModel.viewport.onPan(delta)
                                                        }
                                                        change.consume()
                                                    }
                                                }
                                            } else {
                                                isRightButtonDragging = true
                                                if (change != null) {
                                                    val delta = change.position - change.previousPosition
                                                    if (delta.x != 0f || delta.y != 0f) {
                                                        viewModel.viewport.onPan(delta)
                                                    }
                                                    change.consume()
                                                }
                                            }
                                            continue
                                        }
                                    }
                                    PointerEventType.Release -> {
                                        if (!event.buttons.isSecondaryPressed) {
                                            val wasDragging = hasSecondaryMovedBeyondSlop
                                            val releasePos = firstChange?.position ?: secondaryPressStartPos ?: Offset.Zero
                                            isSecondaryTracking = false
                                            hasSecondaryMovedBeyondSlop = false
                                            secondaryPressStartPos = null
                                            isRightButtonDragging = false
                                            event.changes.forEach { it.consume() }

                                            if (!wasDragging && !isSpaceDragging) {
                                                val currentV = currentViewState
                                                if (currentV != null) {
                                                    val logicalX = ((releasePos.x - currentPanOffset.x) / currentScale) / currentSafeDensity
                                                    val logicalY = ((releasePos.y - currentPanOffset.y) / currentScale) / currentSafeDensity
                                                    val activeCont = currentActiveContainerBlock
                                                    val scopeBlocks = activeCont?.children ?: currentV.blocks
                                                    val targetBlock = scopeBlocks.findDirectScopeHitBlock(
                                                        logicalX = logicalX,
                                                        logicalY = logicalY,
                                                        includeLockedFallback = true,
                                                        prioritizedBlockId = if (currentBringSelectedBlockToFront) currentSelectedBlockId else null
                                                    )

                                                    if (targetBlock != null) {
                                                        if (currentSelectedBlockId != targetBlock.id) {
                                                            viewModel.canvasEditor.selectBlock(targetBlock.id)
                                                        }
                                                        contextMenuBlockId = targetBlock.id
                                                        contextMenuAnchor = releasePos
                                                        showContextMenu = true
                                                    }
                                                }
                                            }
                                            continue
                                        }
                                    }
                                    PointerEventType.Exit -> {
                                        if (!event.buttons.isSecondaryPressed) {
                                            isSecondaryTracking = false
                                            hasSecondaryMovedBeyondSlop = false
                                            secondaryPressStartPos = null
                                            isRightButtonDragging = false
                                        }
                                    }
                                    else -> {}
                                }
                            }

                            // B. 处理鼠标中键拖拽 & 空格/抓手模式平移
                            val isMiddleActive = event.buttons.isTertiaryPressed || isMiddlePanning
                            if (isSpacePanActive || isMiddleActive) {
                                if (event.buttons.isTertiaryPressed) {
                                    if (!isMiddlePanning) {
                                        PerformanceContextTracker.recordAction("CanvasPan")
                                    }
                                    isMiddlePanning = true
                                    isRightButtonDragging = true
                                }
                                if (isSpacePanStart && (event.type == PointerEventType.Press || event.type == PointerEventType.Move)) {
                                    if (!isSpaceDragging) {
                                        PerformanceContextTracker.recordAction("CanvasPan")
                                        AppLogger.d("SpacePan", "[UIStudioCanvas] 抓手平移开始 (space=$currentIsSpacePressed, handTool=$currentIsHandToolActive)")
                                    }
                                    isSpaceDragging = true
                                }

                                when (event.type) {
                                    PointerEventType.Press -> {
                                        if (isSpacePanActive || isMiddleActive) {
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                    PointerEventType.Move -> {
                                        val change = event.changes.firstOrNull { it.pressed } ?: firstChange
                                        if (change != null) {
                                            val delta = change.position - change.previousPosition
                                            if (delta.x != 0f || delta.y != 0f) {
                                                viewModel.viewport.onPan(delta)
                                            }
                                            change.consume()
                                        }
                                    }
                                    PointerEventType.Release -> {
                                        if (isSpaceDragging || isSpacePanStart || isMiddlePanning) {
                                            event.changes.forEach { it.consume() }
                                        }
                                        if (!hasPressedPointer && !event.buttons.isPrimaryPressed) {
                                            isSpaceDragging = false
                                        }
                                        if (!event.buttons.isTertiaryPressed) {
                                            isMiddlePanning = false
                                            if (!isSecondaryTracking) {
                                                isRightButtonDragging = false
                                            }
                                        }
                                    }
                                    else -> {
                                        if (!isPrimaryOrTouchActive && isSpaceDragging) {
                                            isSpaceDragging = false
                                        }
                                        if (!event.buttons.isTertiaryPressed && isMiddlePanning) {
                                            isMiddlePanning = false
                                            if (!isSecondaryTracking) {
                                                isRightButtonDragging = false
                                            }
                                        }
                                    }
                                }
                            } else {
                                if (isSpaceDragging && !isPrimaryOrTouchActive) {
                                    isSpaceDragging = false
                                }
                                if (isRightButtonDragging && !isSecondaryTracking && !isMiddlePanning) {
                                    isRightButtonDragging = false
                                }
                            }
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { tapOffset ->
                            if (currentIsPanMode || currentIsSpaceDragging || isRightButtonDragging) return@detectTapGestures
                            val currentV = currentViewState
                            if (currentV == null) {
                                viewModel.pageManager.clearSelection()
                                return@detectTapGestures
                            }
                            // 将点击绝对坐标通过当前平移、缩放矩阵与物理密度逆映射至视图逻辑坐标 (.dp)
                            val logicalX = ((tapOffset.x - currentPanOffset.x) / currentScale) / currentSafeDensity
                            val logicalY = ((tapOffset.y - currentPanOffset.y) / currentScale) / currentSafeDensity

                            val activeContainer = currentActiveContainerBlock
                            val scopeBlocks = activeContainer?.children ?: currentV.blocks
                            val hitBlock = scopeBlocks.findDirectScopeHitBlock(
                                logicalX = logicalX,
                                logicalY = logicalY,
                                includeLockedFallback = false,
                                prioritizedBlockId = if (currentBringSelectedBlockToFront) currentSelectedBlockId else null
                            )
                            if (hitBlock != null) {
                                viewModel.canvasEditor.selectBlock(hitBlock.id)
                            } else {
                                viewModel.pageManager.clearSelection()
                            }
                        }
                    )
                }
        ) {
            if (currentView == null) {
                val deletedViewId = state.currentViewId
                val isCurrentViewDeleted = !deletedViewId.isNullOrBlank()
                // 未创建/未选择视图，或当前打开的视图已被删除时的引导状态
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                        shape = AppShapes.large,
                        tonalElevation = 4.dp,
                        border = if (isCurrentViewDeleted) {
                            androidx.compose.foundation.BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                            )
                        } else null,
                        modifier = Modifier.padding(spacing.large)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(spacing.large),
                            verticalArrangement = Arrangement.spacedBy(spacing.small)
                        ) {
                            Icon(
                                imageVector = if (isCurrentViewDeleted) Icons.Default.ErrorOutline else Icons.Default.Layers,
                                contentDescription = null,
                                tint = if (isCurrentViewDeleted) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                },
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = if (isCurrentViewDeleted) {
                                    stringResource(Res.string.uistudio_canvas_deleted_title, deletedViewId)
                                } else {
                                    stringResource(Res.string.uistudio_canvas_empty_title)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isCurrentViewDeleted) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                            Text(
                                text = if (isCurrentViewDeleted) {
                                    stringResource(Res.string.uistudio_canvas_deleted_desc)
                                } else {
                                    stringResource(Res.string.uistudio_canvas_empty_desc)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(spacing.extraSmall))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(spacing.small),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isCurrentViewDeleted) {
                                    AppButton(
                                        text = stringResource(Res.string.uistudio_canvas_deleted_close_tab),
                                        icon = Icons.Default.Close,
                                        tier = AppButtonTier.STANDARD,
                                        variant = AppButtonVariant.DESTRUCTIVE_OUTLINED,
                                        onClick = { viewModel.pageManager.closeViewTab(deletedViewId) }
                                    )
                                }
                                AppButton(
                                    text = stringResource(Res.string.uistudio_canvas_btn_new_view),
                                    icon = Icons.Default.Add,
                                    tier = AppButtonTier.STANDARD,
                                    variant = if (isCurrentViewDeleted) AppButtonVariant.TONAL else AppButtonVariant.PRIMARY,
                                    onClick = { viewModel.pageManager.openNewViewDialog() }
                                )
                            }
                        }
                    }
                }
            } else {
                val effectiveWidth = activeContainer?.bounds?.width ?: currentView.width
                val effectiveHeight = activeContainer?.bounds?.height ?: currentView.height

                SideEffect {
                    UiGeometryHelper.updateViewport(
                        pageWidth = effectiveWidth,
                        pageHeight = effectiveHeight,
                        baseScale = 1f,
                        offsetX = 0f,
                        offsetY = 0f,
                        zoom = state.scale,
                        pan = state.panOffset,
                        density = safeDensity
                    )
                }

                val defaultCanvasBg = MaterialTheme.colorScheme.artboardBackground
                val canvasBgColor = remember(currentView.canvasBackgroundColor, defaultCanvasBg) {
                    currentView.canvasBackgroundColor?.let { hex ->
                        try {
                            val cleanHex = hex.removePrefix("#")
                            val colorLong = cleanHex.toLong(16)
                            if (cleanHex.length == 6) Color(colorLong or 0xFF000000L) else Color(colorLong)
                        } catch (_: Exception) {
                            null
                        }
                    } ?: defaultCanvasBg
                }

                // 画布画板（Artboard）实体容器：
                // 使用 wrapContentSize(unbounded = true) + requiredSize，彻底打破父容器 Box 的 maxWidth/maxHeight 强行夹取限制！
                // 确保无论边栏如何拖动、视口如何改变，Page 画板物理尺寸恒定守恒，杜绝右侧内容被截断！
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                ) {
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                translationX = state.panOffset.x
                                translationY = state.panOffset.y
                                scaleX = state.scale
                                scaleY = state.scale
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                            }
                            .requiredSize(
                                width = effectiveWidth.dp,
                                height = effectiveHeight.dp
                            )
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = {
                                        if (!currentIsPanMode && !currentIsSpaceDragging && !isRightButtonDragging) {
                                            viewModel.pageManager.clearSelection()
                                        }
                                    }
                                )
                            }
                    ) {
                        // 1. 画板背景与阴影层（独立底层，不包裹图元，避免裁剪溢出画板的图元）
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .shadow(
                                    elevation = 20.dp,
                                    shape = RoundedCornerShape(2.dp),
                                    ambientColor = Color.Black.copy(alpha = 0.5f),
                                    spotColor = Color.Black.copy(alpha = 0.5f)
                                )
                                .background(canvasBgColor, RoundedCornerShape(2.dp))
                                .border(1.dp, MaterialTheme.colorScheme.artboardBorder, RoundedCornerShape(2.dp))
                        )

                        // 2. 图元与选框层（不带 Surface / clip / shadow）
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (renderableBlocks.isEmpty()) {
                                // 当前视图内图元为空的引导状态
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(spacing.large)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CropFree,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                            modifier = Modifier.size(64.dp)
                                        )
                                        Spacer(modifier = Modifier.height(spacing.small))
                                        Text(
                                            text = "「${currentView.id}」视图暂无图元",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.outline
                                        )
                                        Text(
                                            text = "从左下方素材库选择素材，或点击右下角「✨ AI Chat」智能排版",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                                        )
                                    }
                                }
                            } else {
                                // 渲染该视图中的所有可见图元实体（全层级递归展平绝对坐标）
                                renderableBlocks.forEachIndexed { index, info ->
                                    val ctrlState = remember(info.block, parsedControllers, activeControllerPages) {
                                        if (parsedControllers.isEmpty() || info.block.gears.isEmpty()) {
                                            null
                                        } else {
                                            val bindings = ControllerLogicEngine.extractBindingsFromBlock(info.block, parsedControllers)
                                            ControllerLogicEngine.resolveNodeState(
                                                baseVisible = info.block.isVisible,
                                                bindings = bindings,
                                                activeControllerPages = activeControllerPages
                                            )
                                        }
                                    }
                                    if (ctrlState != null && !ctrlState.isVisible) {
                                        return@forEachIndexed
                                    }

                                    // 按 currentView.id 隔离跨页面切屏时的 Compose 节点槽位复用，杜绝同 id 图元在跨页重组时的内部状态错乱
                                    key(currentView.id, info.rootBlockId, info.block.id, index) {
                                        val isDirectScopeBlock = !info.isFromReferencePage && info.block.id == info.rootBlockId
                                        val isBlockSelected = isDirectScopeBlock && info.block.id == state.selectedBlockId
                                        val clip = info.clipRect
                                        val clipModifier = if (clip != null) {
                                            Modifier.drawWithContent {
                                                clipRect(
                                                    left = clip.left.dp.toPx(),
                                                    top = clip.top.dp.toPx(),
                                                    right = clip.right.dp.toPx(),
                                                    bottom = clip.bottom.dp.toPx()
                                                ) {
                                                    this@drawWithContent.drawContent()
                                                }
                                            }
                                        } else Modifier
                                        UIStudioBlockItem(
                                            block = info.block,
                                            controllerOverride = ctrlState,
                                            absBounds = info.absBounds,
                                            inheritedOpacity = info.inheritedOpacity,
                                            isSelected = isBlockSelected,
                                            isBordersVisible = state.isBlockBordersVisible,
                                            isSpacePressed = currentIsPanMode,
                                            isInteractive = isDirectScopeBlock,
                                            scale = state.scale,
                                            assetPathResolver = assetPathResolver,
                                            assetUpdatedAtResolver = assetUpdatedAtResolver,
                                            bitmapFonts = bitmapFontMap,
                                            resolveGlyphBitmap = resolveGlyphBitmap,
                                            modifier = clipModifier.zIndex(if (bringSelectedBlockToFront && isBlockSelected) 1000f else (index + 1).toFloat()),
                                            onClick = {
                                                if (activeContainer == null) {
                                                    // 主视图模式层级门禁：严禁绕过父容器直接选中子组件，点击必须选中所属顶层根父容器
                                                    viewModel.canvasEditor.selectBlock(info.rootBlockId)
                                                } else {
                                                    // 容器专属独立编辑视口下：允许直接选中该容器内的子组件
                                                    viewModel.canvasEditor.selectBlock(info.block.id)
                                                }
                                            },
                                            onDoubleTap = {
                                                if (activeContainer == null) {
                                                    // 主视图模式下：优先检查所属根容器是否绑定了独立页面 (targetPageId) 或配置了有效子项单页 (defaultItem)
                                                    val rootBlock = currentView.blocks.find { it.id == info.rootBlockId } ?: info.block
                                                    val listDefaultItem = if (rootBlock.type == UIBlockType.LIST) {
                                                        (rootBlock.properties as? BlockProperties.ListProperties)?.defaultItem?.takeIf { it.isNotBlank() }
                                                    } else null
                                                    val refPageId = rootBlock.targetPageId?.takeIf { it.isNotBlank() } ?: listDefaultItem
                                                    if (refPageId != null && availablePages.any { it.id == refPageId }) {
                                                        viewModel.pageManager.openContainerTab(rootBlock.id)
                                                    } else {
                                                        handleUIBlockDoubleClick(info.block, viewModel, state)
                                                    }
                                                } else {
                                                    handleUIBlockDoubleClick(info.block, viewModel, state)
                                                }
                                            },
                                            onDragStart = {
                                                PerformanceContextTracker.recordAction("BlockDragStart:${info.block.id}")
                                                viewModel.canvasEditor.beginHistoryTransaction("移动组件")
                                            },
                                            onDragDelta = { dx, dy ->
                                                val targetDragId = if (activeContainer == null) info.rootBlockId else info.block.id
                                                viewModel.canvasEditor.moveBlockDelta(targetDragId, dx, dy, recordHistory = false)
                                            },
                                            onDragEnd = {
                                                PerformanceContextTracker.recordAction("BlockDragEnd:${info.block.id}")
                                                viewModel.canvasEditor.commitHistoryTransaction("移动组件")
                                            }
                                        )
                                    }
                                }
                                if (selectedAbsBoundsInScope != null && selectedBlockInScope?.isLocked == false) {
                                    UIStudioBlockSelectionOverlay(
                                        selectedAbsBounds = selectedAbsBoundsInScope,
                                        zoom = state.scale,
                                        pageWidth = effectiveWidth,
                                        pageHeight = effectiveHeight,
                                        modifier = Modifier.zIndex(2000f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 独立覆盖层：顶部中央常驻数据完整性警示横幅（后台异步防抖扫描，零阻塞首屏与重组）
        var dataErrors by remember { mutableStateOf<List<UIStudioDataError>>(emptyList()) }
        LaunchedEffect(state.project, state.assetLibrary, disabledDiagnosticTypes) {
            val projectSnapshot = state.project
            val assetLibrarySnapshot = state.assetLibrary
            if (projectSnapshot == null) {
                dataErrors = emptyList()
                return@LaunchedEffect
            }
            delay(150L)
            val scanned = withContext(Dispatchers.Default) {
                StudioDataDiagnostics.diagnoseProject(
                    project = projectSnapshot,
                    assetLibrary = assetLibrarySnapshot,
                    disabledTypes = disabledDiagnosticTypes
                )
            }
            dataErrors = scanned
        }
        if (dataErrors.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = spacing.small, start = spacing.medium, end = 260.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                UIStudioDataIntegrityBanner(
                    errors = dataErrors,
                    onNavigateToPage = { pageId ->
                        viewModel.pageManager.openViewTab(pageId)
                    },
                    onFixRequested = {
                        viewModel.pageManager.requestNestingRepair()
                    },
                    onIgnoreErrorType = { pageId, errorType ->
                        viewModel.pageManager.ignoreDiagnosticTypeForPage(pageId, errorType)
                    },
                    onResizeOversizedImage = { pageId, blockId, assetHash ->
                        viewModel.assetLibrary.resizeOversizedImageForBlock(pageId, blockId, assetHash)
                    },
                    onLocateAsset = { assetHash ->
                        viewModel.assetLibrary.locateAssetInLibraryByHash(assetHash)
                    }
                )
            }
        }

        // 独立覆盖层：右上角悬浮视口缩放与居中工具集（完全免疫底层画布平移缩放手势）
        if (currentView != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(spacing.medium),
                contentAlignment = Alignment.TopEnd
            ) {
                UIStudioCanvasToolbar(
                    viewModel = viewModel,
                    isHandToolActive = isHandToolActive,
                    onToggleHandTool = onToggleHandTool,
                    containerSize = containerSize
                )
            }
        }

        // 拖拽素材悬停高亮提示浮层
        if (state.isCanvasDragHovered) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.selectedBorder),
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CropFree,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (state.activeContainerId != null) {
                                "松开添加至父容器「${state.activeContainerId}」"
                            } else {
                                "松开添加至当前视图「${currentView?.id ?: ""}」"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // 内嵌子页面一键修复二次确认弹窗
        state.pendingNestingRepair?.let { plan ->
            NestingRepairConfirmDialog(
                plan = plan,
                onConfirm = { viewModel.pageManager.executeNestingRepair() },
                onDismiss = { viewModel.pageManager.cancelNestingRepair() }
            )
        }

        // 画布图元右键上下文菜单（与左侧图层树复用同一套菜单内容）
        if (contextMenuBlock != null) {
            CursorMenuAnchor(anchorOffset = contextMenuAnchor) {
                AppMenu(
                    expanded = showContextMenu,
                    onDismissRequest = { showContextMenu = false },
                    tier = AppMenuTier.COMPACT,
                    offset = DpOffset(0.dp, 0.dp)
                ) {
                    UIBlockContextMenuContent(
                        block = contextMenuBlock,
                        viewModel = viewModel,
                        templateRepo = templateRepo,
                        onOpenReplaceDialog = { replaceDialogBlock = contextMenuBlock },
                        onDismiss = { showContextMenu = false }
                    )
                }
            }
        }

        replaceDialogBlock?.let { targetBlock ->
            ReplaceBlockDialog(
                block = targetBlock,
                pages = state.project?.studioPages.orEmpty(),
                currentViewId = state.currentViewId,
                assets = state.assetLibrary.items,
                onSelectPage = { targetPage ->
                    viewModel.canvasEditor.replaceBlockWithPage(targetBlock.id, targetPage.id, templateRepo)
                    replaceDialogBlock = null
                },
                onSelectAsset = { asset ->
                    viewModel.canvasEditor.replaceBlockWithAsset(targetBlock.id, asset.hash, templateRepo)
                    replaceDialogBlock = null
                },
                onSelectBuiltInType = { targetType ->
                    viewModel.canvasEditor.replaceBlockWithBuiltInType(targetBlock.id, targetType, templateRepo)
                    replaceDialogBlock = null
                },
                onDismiss = { replaceDialogBlock = null }
            )
        }
    }
}

/**
 * 递归收集页面内所有可见的图元，并精准推导累加其绝对全局坐标矩形与继承锁定态及父级级联透明度。
 * 遵循页面引用架构规范：若图元引用了独立页面 (targetPageId != null)，
 * 渲染时【直接忽略自身 children】（即使其 children 含有历史数据也绝不渲染），
 * 纯动态递归渲染目标平级页面中的图元树，数据零拷贝、零篡改。
 */
private fun collectRenderableBlocks(
    blocks: List<UIStudioBlock>,
    availablePages: List<UIStudioPage> = emptyList(),
    parentOffsetX: Float = 0f,
    parentOffsetY: Float = 0f,
    parentLocked: Boolean = false,
    parentVisible: Boolean = true,
    parentOpacity: Float = 1.0f,
    currentRootBlockId: String? = null,
    visitedPageIds: Set<String> = emptySet(),
    isReferenceScope: Boolean = false,
    parentClipRect: SerialRect? = null,
    assetSizeResolver: (String?) -> Pair<Float, Float>? = { null }
): List<RenderableBlockInfo> {
    val result = mutableListOf<RenderableBlockInfo>()
    for (b in blocks) {
        val currentVisible = parentVisible && b.isVisible
        if (!currentVisible) continue

        val effectiveRootId = currentRootBlockId ?: b.id
        val currentLocked = parentLocked || b.isLocked
        val targetId = b.targetPageId
        val refPageForSize = targetId?.takeIf { it.isNotBlank() }?.let { id ->
            availablePages.find { it.id == id }
        }
        val rawW = b.bounds.right - b.bounds.left
        val rawH = b.bounds.bottom - b.bounds.top
        val assetSize = if (rawW <= 0f || rawH <= 0f) assetSizeResolver(b.url) else null
        val absLeft = parentOffsetX + b.bounds.left
        val absTop = parentOffsetY + b.bounds.top
        val absW = when {
            rawW > 0f -> rawW
            (refPageForSize?.width ?: 0f) > 0f -> refPageForSize!!.width
            (assetSize?.first ?: 0f) > 0f -> assetSize!!.first
            else -> rawW
        }
        val absH = when {
            rawH > 0f -> rawH
            (refPageForSize?.height ?: 0f) > 0f -> refPageForSize!!.height
            (assetSize?.second ?: 0f) > 0f -> assetSize!!.second
            else -> rawH
        }
        val absRect = SerialRect(absLeft, absTop, absLeft + absW, absTop + absH)

        val currentCumulativeOpacity = (parentOpacity * b.effectiveOpacity).coerceIn(0.0f, 1.0f)

        result.add(
            RenderableBlockInfo(
                block = b.copy(isLocked = currentLocked),
                absBounds = absRect,
                rootBlockId = effectiveRootId,
                inheritedOpacity = parentOpacity,
                isInheritedLocked = currentLocked,
                isFromReferencePage = isReferenceScope,
                clipRect = parentClipRect
            )
        )

        val listProps = b.properties as? BlockProperties.ListProperties
        if (b.type == UIBlockType.LIST) {
            val shouldClip = listProps != null && (listProps.overflow == 1 || listProps.overflow == 2 || listProps.scrollType >= 0)
            val childClip = if (shouldClip) intersectRect(parentClipRect, absRect) else parentClipRect
            if (listProps != null && listProps.listItems.isNotEmpty()) {
                val placements = com.uiforge.service.canvas.ListPreviewExpander.computePlacements(
                    listBlock = b,
                    listProps = listProps,
                    availablePages = availablePages,
                    visitedPageIds = visitedPageIds
                )
                for (placement in placements) {
                    val previewBlocks = com.uiforge.service.canvas.ListPreviewExpander.applyItemDataToBlocks(
                        blocks = placement.page.blocks,
                        page = placement.page,
                        targetWidth = placement.targetWidth,
                        targetHeight = placement.targetHeight,
                        itemData = placement.itemData
                    )
                    result.addAll(
                        collectRenderableBlocks(
                            blocks = previewBlocks,
                            availablePages = availablePages,
                            parentOffsetX = absLeft + placement.relLeft,
                            parentOffsetY = absTop + placement.relTop,
                            parentLocked = currentLocked,
                            parentVisible = currentVisible,
                            parentOpacity = currentCumulativeOpacity,
                            currentRootBlockId = effectiveRootId,
                            visitedPageIds = visitedPageIds + placement.page.id,
                            isReferenceScope = true,
                            parentClipRect = childClip,
                            assetSizeResolver = assetSizeResolver
                        )
                    )
                }
            }
        } else if (!targetId.isNullOrBlank()) {
            val refPage = availablePages.find { it.id == targetId }
            if (refPage != null && !visitedPageIds.contains(targetId)) {
                result.addAll(
                    collectRenderableBlocks(
                        blocks = refPage.blocks,
                        availablePages = availablePages,
                        parentOffsetX = absLeft,
                        parentOffsetY = absTop,
                        parentLocked = currentLocked,
                        parentVisible = currentVisible,
                        parentOpacity = currentCumulativeOpacity,
                        currentRootBlockId = effectiveRootId,
                        visitedPageIds = visitedPageIds + targetId,
                        isReferenceScope = true,
                        parentClipRect = parentClipRect,
                        assetSizeResolver = assetSizeResolver
                    )
                )
            }
        } else if (b.children.isNotEmpty()) {
            result.addAll(
                collectRenderableBlocks(
                    blocks = b.children,
                    availablePages = availablePages,
                    parentOffsetX = absLeft,
                    parentOffsetY = absTop,
                    parentLocked = currentLocked,
                    parentVisible = currentVisible,
                    parentOpacity = currentCumulativeOpacity,
                    currentRootBlockId = effectiveRootId,
                    visitedPageIds = visitedPageIds,
                    isReferenceScope = isReferenceScope,
                    parentClipRect = parentClipRect,
                    assetSizeResolver = assetSizeResolver
                )
            )
        }
    }
    return result
}

private fun intersectRect(a: SerialRect?, b: SerialRect): SerialRect {
    if (a == null) return b
    val left = maxOf(a.left, b.left)
    val top = maxOf(a.top, b.top)
    val right = minOf(a.right, b.right).coerceAtLeast(left)
    val bottom = minOf(a.bottom, b.bottom).coerceAtLeast(top)
    return SerialRect(left, top, right, bottom)
}
