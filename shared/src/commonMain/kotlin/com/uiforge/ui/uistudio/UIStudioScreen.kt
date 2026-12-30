package com.uiforge.ui.uistudio

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlin.math.hypot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.getPlatform
import com.uiforge.manager.ConfigManager
import com.uiforge.model.app.AppScreen
import com.uiforge.model.app.ShortcutAction
import com.uiforge.model.export.EmbeddedPreviewPresentation
import com.uiforge.ui.component.AppTopBar
import com.uiforge.ui.component.HorizontalSplitter
import com.uiforge.ui.component.LocalAppFocusCoordinator
import com.uiforge.ui.component.VerticalSplitter
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.component.*
import com.uiforge.ui.uistudio.component.UIStudioControllerBar
import com.uiforge.ui.uistudio.component.UIStudioTimelinePanel
import com.uiforge.ui.uistudio.model.UIStudioFocusArea
import com.uiforge.utils.AppLogger
import com.uiforge.viewmodel.AppViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.screen_ui_studio

/**
 * 全新独立的 UI Studio 主工作台容器界面。
 *
 * 遵循一文件一 Composable 规范，聚合三栏双向自由拖拽工作台布局：
 * - 顶部 TopBar 控制条
 * - 左侧复合面板 LeftSidebar（上：视图界面列表 Views | 中：水平手柄 | 下：素材库 Assets）
 * - 左侧纵向拖拽分割线 VerticalSplitter（支持自由拖拽左侧宽度）
 * - 中部核心交互画布 CanvasArea（自适应占据剩余空间，默认自适应居中，悬浮 AI Chat 按钮）
 * - 右侧纵向拖拽分割线 VerticalSplitter（支持自由拖拽右侧宽度）
 * - 右侧图元属性 Inspector 面板 PropertyPanel
 */
@Composable
fun UIStudioScreen(
    appViewModel: AppViewModel,
    templateRepository: TemplateRepository = remember { TemplateRepository() },
    onMcpClicked: () -> Unit = {},
    onHelpClicked: () -> Unit = {},
    onSettingsClicked: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val projectState = appViewModel.state.value.project
    val viewModel: UIStudioViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
        key = "uistudio_${projectState.projectId}"
    ) {
        UIStudioViewModel()
    }
    val state = viewModel.state

    var destroyBrowserOnTabSwitch by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            val config = ConfigManager()
            val saved = config.loadKey("BROWSER_DESTROY_ON_TAB_SWITCH")
            destroyBrowserOnTabSwitch = saved?.toBooleanStrictOrNull() ?: false
        } catch (e: Exception) {
            AppLogger.w("UIStudioScreen", "读取 BROWSER_DESTROY_ON_TAB_SWITCH 失败: ${e.message}")
            destroyBrowserOnTabSwitch = false
        }
    }
    var containerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var rootOffsetInWindow by remember { mutableStateOf(Offset.Zero) }
    var toolDragState by remember { mutableStateOf<ToolWindowDragState?>(null) }
    val dropTargetRegistry = remember {
        mutableStateMapOf<Pair<ToolWindowSide, ToolWindowSlot>, List<ToolWindowDropTarget>>()
    }

    val density = LocalDensity.current
    val dropSnapMaxDx = with(density) { 80.dp.toPx() }
    val dropSnapMaxDy = with(density) { 64.dp.toPx() }

    fun findBestDropTarget(pointerInRoot: Offset): ToolWindowDropTarget? {
        var best: ToolWindowDropTarget? = null
        var bestDistance = Float.MAX_VALUE
        for (targets in dropTargetRegistry.values) {
            for (target in targets) {
                val rect = target.boundsInRoot
                if (rect.isEmpty) continue
                val dx = when {
                    pointerInRoot.x < rect.left -> rect.left - pointerInRoot.x
                    pointerInRoot.x > rect.right -> pointerInRoot.x - rect.right
                    else -> 0f
                }
                val dy = when {
                    pointerInRoot.y < rect.top -> rect.top - pointerInRoot.y
                    pointerInRoot.y > rect.bottom -> pointerInRoot.y - rect.bottom
                    else -> 0f
                }
                val dist = hypot(dx, dy)
                if (dx <= dropSnapMaxDx && dy <= dropSnapMaxDy && dist < bestDistance) {
                    bestDistance = dist
                    best = target
                }
            }
        }
        return best
    }
    val focusRequester = remember { FocusRequester() }
    // 空格抓手平移状态（按住临时激活）与 H 键抓手工具切换状态（免按住键盘持续生效）
    var isSpacePressed by remember { mutableStateOf(false) }
    var isHandToolActive by remember { mutableStateOf(false) }
    var isHKeyHeld by remember { mutableStateOf(false) }
    val focusCoordinator = LocalAppFocusCoordinator.current
    val windowInfo = LocalWindowInfo.current
    val isRenamingOrModal = state.renamingBlockId != null ||
        state.renamingView != null ||
        state.renamingViewFolder != null ||
        state.deletingView != null ||
        state.deletingViewIds.isNotEmpty() ||
        state.deletingViewFolder != null ||
        state.isAiChatDialogVisible

    // 窗口失焦、进入重命名/模态弹窗或文本框持焦输入时主动归零空格按住状态，避免切窗/输入导致卡键
    LaunchedEffect(windowInfo.isWindowFocused, isRenamingOrModal, focusCoordinator?.isTextInputActive) {
        if (!windowInfo.isWindowFocused || isRenamingOrModal || (focusCoordinator?.isTextInputActive == true)) {
            isSpacePressed = false
            isHKeyHeld = false
        }
    }

    LaunchedEffect(state.hasUnsavedChanges) {
        com.uiforge.service.mcp.UiRoadmapRegistry.setUnsavedWorkspaceChanges(state.hasUnsavedChanges)
    }
    // 时间轴实时播放推进（24FPS ~41ms 步长，到达动效总时长后循环归零）
    LaunchedEffect(state.isTimelinePlaying, state.editingTransitionName) {
        if (!state.isTimelinePlaying || state.editingTransitionName == null) return@LaunchedEffect
        val transition = state.currentView?.transitions?.find {
            it["name"]?.jsonPrimitive?.contentOrNull == state.editingTransitionName
        } ?: return@LaunchedEffect

        val itemsArray = transition["items"] as? JsonArray ?: JsonArray(emptyList())
        var maxDuration = 1.0f
        itemsArray.forEach { el ->
            val itObj = el as? JsonObject ?: return@forEach
            val start = itObj["time"]?.jsonPrimitive?.floatOrNull
                ?: itObj["delay"]?.jsonPrimitive?.floatOrNull ?: 0f
            val dur = itObj["duration"]?.jsonPrimitive?.floatOrNull ?: 0f
            val end = start + dur
            if (end > maxDuration) {
                maxDuration = end
            }
        }
        val durationSec = maxOf(maxDuration, 0.1f)
        val frameIntervalMs = 41L

        while (true) {
            delay(frameIntervalMs)
            val currentPlayhead = viewModel.state.timelinePlayheadSec
            val nextPlayhead = currentPlayhead + (frameIntervalMs / 1000f)
            if (nextPlayhead >= durationSec) {
                viewModel.motionController.setTimelinePlayhead(0f)
            } else {
                viewModel.motionController.setTimelinePlayhead(nextPlayhead)
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            CoroutineScope(Dispatchers.Default).launch {
                com.uiforge.service.mcp.UiRoadmapRegistry.setUnsavedWorkspaceChanges(false)
            }
        }
    }

    // 抓手快捷键状态回调：支持按住 Spacebar 临时平移、单按 H 切换抓手模式、Esc/V 退出抓手模式
    val handleSpacebarKey: (KeyEvent) -> Boolean = remember(viewModel, focusCoordinator) {
        handler@{ keyEvent ->
            val s = viewModel.state
            val blockPan = s.renamingBlockId != null ||
                s.renamingView != null ||
                s.renamingViewFolder != null ||
                s.deletingView != null ||
                s.deletingViewIds.isNotEmpty() ||
                s.deletingViewFolder != null ||
                s.isAiChatDialogVisible
            val isSafeContext = !blockPan && (focusCoordinator?.isSafeForSpacebarPan ?: true)
            val hasModifiers = keyEvent.isCtrlPressed || keyEvent.isMetaPressed || keyEvent.isAltPressed || keyEvent.isShiftPressed

            when (keyEvent.key) {
                Key.Spacebar -> {
                    if (blockPan) {
                        if (isSpacePressed) isSpacePressed = false
                        return@handler false
                    }
                    when (keyEvent.type) {
                        KeyEventType.KeyDown -> {
                            if (!isSafeContext) return@handler false
                            if (!isSpacePressed) {
                                AppLogger.d("SpacePan", "[UIStudioScreen] Spacebar 激活临时抓手")
                            }
                            isSpacePressed = true
                            true
                        }
                        KeyEventType.KeyUp -> {
                            val shouldConsume = isSpacePressed || isSafeContext
                            if (isSpacePressed) {
                                AppLogger.d("SpacePan", "[UIStudioScreen] Spacebar 释放临时抓手")
                            }
                            isSpacePressed = false
                            shouldConsume
                        }
                        else -> false
                    }
                }
                Key.H -> {
                    if (!isSafeContext || hasModifiers) return@handler false
                    when (keyEvent.type) {
                        KeyEventType.KeyDown -> {
                            if (!isHKeyHeld) {
                                isHKeyHeld = true
                                isHandToolActive = !isHandToolActive
                                AppLogger.d("SpacePan", "[UIStudioScreen] H 键切换抓手模式: isHandToolActive=$isHandToolActive")
                            }
                            true
                        }
                        KeyEventType.KeyUp -> {
                            isHKeyHeld = false
                            true
                        }
                        else -> false
                    }
                }
                Key.Escape, Key.V -> {
                    if (!isSafeContext || hasModifiers || !isHandToolActive) return@handler false
                    if (keyEvent.type == KeyEventType.KeyDown) {
                        isHandToolActive = false
                        AppLogger.d("SpacePan", "[UIStudioScreen] ${keyEvent.key} 退出抓手模式")
                        true
                    } else false
                }
                else -> false
            }
        }
    }

    // Esc 统一取消选择兜底处理器（同时服务全局焦点协同器与工作台根容器兜底分发）
    val currentEscapeSelectionFallback by rememberUpdatedState<(KeyEvent) -> Boolean> { keyEvent ->
        val s = viewModel.state
        val hasModifier = keyEvent.isCtrlPressed || keyEvent.isMetaPressed || keyEvent.isShiftPressed || keyEvent.isAltPressed
        val isSafe = keyEvent.type == KeyEventType.KeyDown &&
            !hasModifier &&
            !isHandToolActive &&
            focusCoordinator?.isTextInputActive != true &&
            s.renamingBlockId == null &&
            s.renamingView == null &&
            s.renamingViewFolder == null &&
            s.deletingView == null &&
            s.deletingViewIds.isEmpty() &&
            s.deletingViewFolder == null &&
            !s.isAiChatDialogVisible
        if (!isSafe) return@rememberUpdatedState false

        when {
            s.selectedBlockId != null || s.isTransformMode -> {
                viewModel.pageManager.clearSelection()
                true
            }
            s.activeFocusArea == UIStudioFocusArea.ASSET_PANEL && s.selectedAssetHashes.isNotEmpty() -> {
                viewModel.assetLibrary.clearAssetSelection()
                true
            }
            s.activeFocusArea == UIStudioFocusArea.VIEWS_PANEL && s.selectedViewIds.isNotEmpty() -> {
                viewModel.pageManager.clearViewSelection()
                true
            }
            s.selectedAssetHashes.size > 1 -> {
                viewModel.assetLibrary.clearAssetSelection()
                true
            }
            s.selectedViewIds.size > 1 -> {
                viewModel.pageManager.clearViewSelection()
                true
            }
            s.selectedAssetHashes.isNotEmpty() -> {
                viewModel.assetLibrary.clearAssetSelection()
                true
            }
            else -> false
        }
    }
    val handleEscapeSelectionFallback = remember(focusCoordinator) {
        { keyEvent: KeyEvent -> currentEscapeSelectionFallback(keyEvent) }
    }

    // 向全局焦点协同器挂载/卸载 UI Studio 空格转发处理器与 Esc 取消选择兜底处理器
    DisposableEffect(focusCoordinator, handleSpacebarKey, handleEscapeSelectionFallback) {
        focusCoordinator?.spacebarHandler = handleSpacebarKey
        focusCoordinator?.escapeFallbackHandler = handleEscapeSelectionFallback
        onDispose {
            if (focusCoordinator?.spacebarHandler === handleSpacebarKey) {
                focusCoordinator.spacebarHandler = null
            }
            if (focusCoordinator?.escapeFallbackHandler === handleEscapeSelectionFallback) {
                focusCoordinator.escapeFallbackHandler = null
            }
        }
    }

    DisposableEffect(viewModel) {
        com.uiforge.service.mcp.McpUiActionPipeline.registerActiveUiStudioViewModel(viewModel)
        onDispose {
            com.uiforge.service.mcp.McpUiActionPipeline.unregisterActiveUiStudioViewModel(viewModel)
            viewModel.state.project?.let { currentProj ->
                if (currentProj !== appViewModel.state.value.project) {
                    viewModel.markExternalProjectSynced(currentProj)
                    appViewModel.updateProject(currentProj)
                }
            }
        }
    }

    LaunchedEffect(projectState) {
        if (viewModel.shouldReloadFromExternal(projectState)) {
            viewModel.loadProject(projectState)
            viewModel.checkDraft()
        }
        viewModel.canvasEditor.updateMaxHistorySteps(appViewModel.state.value.globalState.maxHistorySteps)
        try {
            focusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    val appGlobalState = appViewModel.state.collectAsState().value.globalState
    val globalMaxHistorySteps = appGlobalState.maxHistorySteps
    LaunchedEffect(globalMaxHistorySteps) {
        viewModel.canvasEditor.updateMaxHistorySteps(globalMaxHistorySteps)
    }

    // 收集全局快捷键中枢分发的事件
    LaunchedEffect(Unit) {
        appViewModel.shortcutEvent.collect { action ->
            when (action) {
                ShortcutAction.UNDO -> viewModel.canvasEditor.undo()
                ShortcutAction.REDO -> viewModel.canvasEditor.redo()
                ShortcutAction.SAVE -> viewModel.saveProject(templateRepository)
                ShortcutAction.COPY -> viewModel.canvasEditor.copySelectedBlock()
                ShortcutAction.PASTE -> viewModel.canvasEditor.pasteBlock(templateRepository)
                ShortcutAction.CUT -> viewModel.canvasEditor.cutSelectedBlock(templateRepository)
                ShortcutAction.DUPLICATE -> {
                    if (viewModel.state.selectedBlockId != null) {
                        viewModel.canvasEditor.duplicateSelectedBlock(templateRepository)
                    }
                }
                ShortcutAction.DELETE -> {
                    val s = viewModel.state
                    val isSafe = s.renamingBlockId == null && s.renamingView == null && s.renamingViewFolder == null &&
                        s.deletingView == null && s.deletingViewIds.isEmpty() && s.deletingViewFolder == null &&
                        s.deletingViewFolderIds.isEmpty() && !s.isAiChatDialogVisible
                    if (isSafe) {
                        when (s.activeFocusArea) {
                            UIStudioFocusArea.VIEWS_PANEL -> {
                                val totalSelected = s.selectedViewIds.size + s.selectedViewFolderIds.size
                                if (totalSelected > 0) {
                                    viewModel.pageManager.requestDeleteViewSelection(s.selectedViewIds, s.selectedViewFolderIds)
                                } else {
                                    val targetId = s.currentViewId
                                    s.project?.studioPages?.find { it.id == targetId }?.let {
                                        viewModel.pageManager.requestDeleteView(it)
                                    }
                                }
                            }
                            UIStudioFocusArea.CANVAS_OR_HIERARCHY -> {
                                s.selectedBlockId?.let { viewModel.canvasEditor.deleteSelectedBlock(it, templateRepository) }
                            }
                            UIStudioFocusArea.ASSET_PANEL -> {
                                // 素材面板由其自身 Key.Delete 监听或批量删除逻辑处理
                            }
                        }
                    }
                }
                ShortcutAction.RENAME -> {
                    val s = viewModel.state
                    val isSafe = s.renamingBlockId == null && s.renamingView == null && s.renamingViewFolder == null &&
                        s.deletingView == null && s.deletingViewIds.isEmpty() && s.deletingViewFolder == null &&
                        s.deletingViewFolderIds.isEmpty() && !s.isAiChatDialogVisible
                    if (isSafe) {
                        when (s.activeFocusArea) {
                            UIStudioFocusArea.VIEWS_PANEL -> {
                                val totalSelected = s.selectedViewIds.size + s.selectedViewFolderIds.size
                                if (totalSelected == 1 && s.selectedViewFolderIds.size == 1) {
                                    val targetFolderId = s.selectedViewFolderIds.single()
                                    val folder = s.project?.studioViewFolders?.find { it.id == targetFolderId }
                                    if (folder != null) {
                                        viewModel.pageManager.startRenameViewFolder(folder)
                                    }
                                } else {
                                    val targetId = s.selectedViewIds.singleOrNull() ?: s.currentViewId
                                    val page = s.project?.studioPages?.find { it.id == targetId }
                                    if (page != null) {
                                        viewModel.canvasEditor.startRenameView(page)
                                    }
                                }
                            }
                            UIStudioFocusArea.CANVAS_OR_HIERARCHY -> {
                                s.selectedBlockId?.let { viewModel.canvasEditor.startRenameBlock(it) }
                            }
                            UIStudioFocusArea.ASSET_PANEL -> {
                                // 素材面板暂不通过全局快捷键触发重命名
                            }
                        }
                    }
                }
                ShortcutAction.SELECT_ALL -> {
                    // 视图树全选（Ctrl+A）由 UIStudioViewsPanel 依据内部动态 visibleViewTreeKeys 局部消费
                }
                ShortcutAction.TOGGLE_TRANSFORM -> {
                    if (!isRenamingOrModal && viewModel.state.selectedBlockId != null) {
                        viewModel.canvasEditor.toggleTransformMode()
                    }
                }
                ShortcutAction.MOVE_UP -> {
                    if (viewModel.state.selectedBlockId != null) {
                        viewModel.canvasEditor.nudgeSelectedBlock(0f, -1f)
                    }
                }
                ShortcutAction.MOVE_UP_FAST -> {
                    if (viewModel.state.selectedBlockId != null) {
                        viewModel.canvasEditor.nudgeSelectedBlock(0f, -10f)
                    }
                }
                ShortcutAction.MOVE_DOWN -> {
                    if (viewModel.state.selectedBlockId != null) {
                        viewModel.canvasEditor.nudgeSelectedBlock(0f, 1f)
                    }
                }
                ShortcutAction.MOVE_DOWN_FAST -> {
                    if (viewModel.state.selectedBlockId != null) {
                        viewModel.canvasEditor.nudgeSelectedBlock(0f, 10f)
                    }
                }
                ShortcutAction.MOVE_LEFT -> {
                    if (viewModel.state.selectedBlockId != null) {
                        viewModel.canvasEditor.nudgeSelectedBlock(-1f, 0f)
                    }
                }
                ShortcutAction.MOVE_LEFT_FAST -> {
                    if (viewModel.state.selectedBlockId != null) {
                        viewModel.canvasEditor.nudgeSelectedBlock(-10f, 0f)
                    }
                }
                ShortcutAction.MOVE_RIGHT -> {
                    if (viewModel.state.selectedBlockId != null) {
                        viewModel.canvasEditor.nudgeSelectedBlock(1f, 0f)
                    }
                }
                ShortcutAction.MOVE_RIGHT_FAST -> {
                    if (viewModel.state.selectedBlockId != null) {
                        viewModel.canvasEditor.nudgeSelectedBlock(10f, 0f)
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            AppTopBar(
                modeBadge = stringResource(Res.string.screen_ui_studio),
                showBackButton = true,
                onNavigateBack = {
                    viewModel.requestExit(onDirectExit = {
                        appViewModel.navigateTo(AppScreen.HOME)
                    })
                },
                showBreadcrumbSlash = true,
                leftTrailingContent = {
                    UIStudioTopBarBreadcrumb(state = state)
                },
                leadingRightItems = uiStudioTopBarItems(
                    viewModel = viewModel,
                    templateRepo = templateRepository
                ),
                onMcpClicked = onMcpClicked,
                onHelpClicked = onHelpClicked,
                onSettingsClicked = onSettingsClicked
            )
        },
        modifier = modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            // 在 Preview 阶段优先拦截非文本焦点下的空格键，防止聚焦的按钮/标签页吞掉空格抓手事件
            .onPreviewKeyEvent { event ->
                handleSpacebarKey(event)
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val hasModifier = event.isCtrlPressed || event.isMetaPressed || event.isAltPressed || event.isShiftPressed
                if (!hasModifier && event.key == Key.Escape) {
                    handleEscapeSelectionFallback(event)
                } else {
                    false
                }
            }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val density = LocalDensity.current
            val totalContainerWidth = maxWidth
            val toolLayout = state.toolWindowLayout

            LaunchedEffect(totalContainerWidth) {
                viewModel.viewport.updateContainerWidth(totalContainerWidth)
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { rootOffsetInWindow = it.positionInRoot() }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { containerCoords = it }
                ) {
                    // 1. 最左侧常驻 IDEA 风格工具图标条（左侧一体化三段式工具组：支持独立开关，禁用跨栏拖拽）
                    UIStudioToolStripeBar(
                        side = ToolWindowSide.LEFT,
                        topIcons = toolLayout.leftTopIcons,
                        bottomIcons = toolLayout.leftBottomIcons,
                        activeTop = toolLayout.activeLeftTop,
                        activeBottom = toolLayout.activeLeftBottom,
                        activeTools = toolLayout.activeLeftPanels().toSet(),
                        dragEnabled = false,
                        dragState = toolDragState,
                        onToggleTool = { tool -> viewModel.viewport.toggleToolWindow(tool) },
                        onStartDrag = { tool, pointerInRoot ->
                            toolDragState = ToolWindowDragState(
                                draggingTool = tool,
                                pointerInRoot = pointerInRoot,
                                activeDropTarget = findBestDropTarget(pointerInRoot)
                            )
                        },
                        onDragMove = { pointerInRoot ->
                            toolDragState = toolDragState?.copy(
                                pointerInRoot = pointerInRoot,
                                activeDropTarget = findBestDropTarget(pointerInRoot)
                            )
                        },
                        onEndDrag = {
                            val currentDrag = toolDragState
                            val target = currentDrag?.activeDropTarget
                            if (currentDrag != null && target != null) {
                                viewModel.viewport.moveToolWindow(
                                    tool = currentDrag.draggingTool,
                                    targetSide = target.side,
                                    targetSlot = target.slot,
                                    insertIndex = target.insertIndex
                                )
                            }
                            toolDragState = null
                        },
                        onCancelDrag = {
                            toolDragState = null
                        },
                        onRegisterDropTargets = { side, slot, targets ->
                            dropTargetRegistry[side to slot] = targets
                        }
                    )

                    // 2. 左侧动态内容面板（支持 TOP / BOTTOM 单区全高或双区上下分屏）
                    if (toolLayout.isSideExpanded(ToolWindowSide.LEFT)) {
                        UIStudioSidePanelContainer(
                            side = ToolWindowSide.LEFT,
                            layout = toolLayout,
                            viewModel = viewModel,
                            appViewModel = appViewModel,
                            templateRepo = templateRepository,
                            modifier = Modifier
                                .width(state.leftPanelWidth)
                                .fillMaxHeight()
                        )

                        VerticalSplitter(
                            onDrag = { deltaPx ->
                                val deltaDp = with(density) { deltaPx.toDp() }
                                viewModel.viewport.updateLeftPanelWidth(
                                    viewModel.state.leftPanelWidth + deltaDp,
                                    totalContainerWidth = totalContainerWidth
                                )
                            },
                            onDragEnd = {
                                viewModel.viewport.saveWorkspaceLayout()
                            }
                        )
                    }

                    // 3. 中部核心交互画布、控制器栏、底部时间轴与顶部多标签页
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        val totalCenterHeight = maxHeight
                        val totalCenterHeightPx = with(density) { totalCenterHeight.toPx() }
                        var timelineRatio by remember {
                            mutableStateOf(viewModel.motionController.layoutConfig.clampedTimelineHeightRatio)
                        }

                        Column(
                            modifier = Modifier.fillMaxSize()
                        ) {
                            UIStudioPageTabBar(
                                viewModel = viewModel,
                                modifier = Modifier.fillMaxWidth()
                            )

                            val embeddedPreviewUrl = state.embeddedPreviewUrl
                            val isEmbeddedPreviewPageOpen = embeddedPreviewUrl != null &&
                                state.embeddedPreviewPresentation == EmbeddedPreviewPresentation.PAGE

                            // 标签页保活：默认(!destroyBrowserOnTabSwitch)保持RenderPreviewHost始终挂载，非激活时通过size(0.dp)+isVisible=false隐藏；
                            // 开启切Tab销毁(destroyBrowserOnTabSwitch)时切离即卸载释放资源
                            val mountEmbeddedPreview = isEmbeddedPreviewPageOpen && (
                                if (destroyBrowserOnTabSwitch) state.isEmbeddedPreviewTabActive else true
                            )

                            if (mountEmbeddedPreview) {
                                val isTabActive = state.isEmbeddedPreviewTabActive
                                Box(
                                    modifier = if (isTabActive) {
                                        Modifier.fillMaxWidth().weight(1f)
                                    } else {
                                        Modifier.size(0.dp)
                                    }
                                ) {
                                    viewModel.gameExport.embeddedPreviewBridge.RenderPreviewHost(
                                        url = embeddedPreviewUrl!!,
                                        presentation = EmbeddedPreviewPresentation.PAGE,
                                        title = state.embeddedPreviewTitle.ifBlank { "UIForge" },
                                        isVisible = isTabActive,
                                        onDismiss = { viewModel.gameExport.dismissEmbeddedPreview() },
                                        onOpenExternal = { getPlatform().openInBrowser(embeddedPreviewUrl) }
                                    )
                                }
                            }

                            val showStandardWorkspace = !isEmbeddedPreviewPageOpen || !state.isEmbeddedPreviewTabActive
                            if (showStandardWorkspace) {
                                val controllers = state.currentView?.controllers.orEmpty()
                                UIStudioControllerBar(
                                    controllers = controllers,
                                    onSelectPage = viewModel.motionController::selectControllerPage,
                                    onAddController = viewModel.motionController::addController,
                                    onDeleteController = viewModel.motionController::deleteController,
                                    onEditController = viewModel.motionController::openControllerEditor
                                )

                                UIStudioCanvasArea(
                                    viewModel = viewModel,
                                    templateRepo = templateRepository,
                                    bringSelectedBlockToFront = appGlobalState.bringSelectedBlockToFrontInCanvas,
                                    disabledDiagnosticTypes = appGlobalState.disabledDiagnosticTypes,
                                    isSpacePressed = isSpacePressed,
                                    isHandToolActive = isHandToolActive,
                                    onToggleHandTool = {
                                        isHandToolActive = !isHandToolActive
                                        AppLogger.d("SpacePan", "[UIStudioScreen] 工具栏切换抓手模式: isHandToolActive=$isHandToolActive")
                                    },
                                    onSpacePressedChange = { pressed ->
                                        isSpacePressed = pressed && !isRenamingOrModal
                                    },
                                    assetPathResolver = { hash -> viewModel.assetLibrary.findAssetByHash(hash)?.relativePath },
                                    assetUpdatedAtResolver = { hash -> viewModel.assetLibrary.findAssetByHash(hash)?.updatedAt },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                )

                                if (state.editingTransitionName != null) {
                                    val editingTransition = remember(state.currentView?.transitions, state.editingTransitionName) {
                                        state.currentView?.transitions?.find {
                                            it["name"]?.jsonPrimitive?.contentOrNull == state.editingTransitionName
                                        }
                                    }
                                    if (editingTransition != null) {
                                        val timelineHeight = totalCenterHeight * timelineRatio

                                        HorizontalSplitter(
                                            onDrag = { deltaPx ->
                                                if (totalCenterHeightPx > 0f) {
                                                    val deltaRatio = -deltaPx / totalCenterHeightPx
                                                    val newRatio = (timelineRatio + deltaRatio).coerceIn(0.16f, 0.50f)
                                                    timelineRatio = newRatio
                                                    viewModel.motionController.updateTimelineHeightRatio(newRatio)
                                                }
                                            },
                                            onDragEnd = {
                                                viewModel.viewport.saveWorkspaceLayout()
                                            }
                                        )

                                        UIStudioTimelinePanel(
                                            transition = editingTransition,
                                            playheadSec = state.timelinePlayheadSec,
                                            scale = state.timelineScale,
                                            isPlaying = state.isTimelinePlaying,
                                            onPlayheadChange = viewModel.motionController::setTimelinePlayhead,
                                            onScaleChange = viewModel.motionController::setTimelineScale,
                                            onTogglePlay = viewModel.motionController::toggleTimelinePlaying,
                                            onClose = viewModel.motionController::closeTimeline,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(timelineHeight)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 4. 右侧动态内容面板（支持 TOP / BOTTOM 单区全高或双区上下分屏）
                    if (toolLayout.isSideExpanded(ToolWindowSide.RIGHT)) {
                        VerticalSplitter(
                            onDrag = { deltaPx ->
                                val deltaDp = with(density) { deltaPx.toDp() }
                                viewModel.viewport.updateRightPanelWidth(
                                    viewModel.state.rightPanelWidth - deltaDp,
                                    totalContainerWidth = totalContainerWidth
                                )
                            },
                            onDragEnd = {
                                viewModel.viewport.saveWorkspaceLayout()
                            }
                        )

                        UIStudioSidePanelContainer(
                            side = ToolWindowSide.RIGHT,
                            layout = toolLayout,
                            viewModel = viewModel,
                            appViewModel = appViewModel,
                            templateRepo = templateRepository,
                            modifier = Modifier
                                .width(state.rightPanelWidth)
                                .fillMaxHeight()
                        )
                    }

                    // 5. 最右侧常驻 IDEA 风格工具图标条
                    UIStudioToolStripeBar(
                        side = ToolWindowSide.RIGHT,
                        topIcons = toolLayout.rightTopIcons,
                        bottomIcons = toolLayout.rightBottomIcons,
                        activeTop = toolLayout.activeRightTop,
                        activeBottom = toolLayout.activeRightBottom,
                        dragState = toolDragState,
                        onToggleTool = { tool -> viewModel.viewport.toggleToolWindow(tool) },
                        onStartDrag = { tool, pointerInRoot ->
                            toolDragState = ToolWindowDragState(
                                draggingTool = tool,
                                pointerInRoot = pointerInRoot,
                                activeDropTarget = findBestDropTarget(pointerInRoot)
                            )
                        },
                        onDragMove = { pointerInRoot ->
                            toolDragState = toolDragState?.copy(
                                pointerInRoot = pointerInRoot,
                                activeDropTarget = findBestDropTarget(pointerInRoot)
                            )
                        },
                        onEndDrag = {
                            val currentDrag = toolDragState
                            val target = currentDrag?.activeDropTarget
                            if (currentDrag != null && target != null) {
                                viewModel.viewport.moveToolWindow(
                                    tool = currentDrag.draggingTool,
                                    targetSide = target.side,
                                    targetSlot = target.slot,
                                    insertIndex = target.insertIndex
                                )
                            }
                            toolDragState = null
                        },
                        onCancelDrag = {
                            toolDragState = null
                        },
                        onRegisterDropTargets = { side, slot, targets ->
                            dropTargetRegistry[side to slot] = targets
                        }
                    )
                }

                // 跨栏拖拽跟随胶囊浮层
                UIStudioToolDragOverlay(
                    dragState = toolDragState,
                    rootOffsetInWindow = rootOffsetInWindow
                )
            }
        }

        UIStudioDialogHost(
            viewModel = viewModel,
            appViewModel = appViewModel,
            templateRepository = templateRepository
        )
    }
}
