package com.uiforge.ui.uistudio.component

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.ui.component.HorizontalSplitter
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.ToolWindowLayoutState
import com.uiforge.ui.uistudio.ToolWindowSide
import com.uiforge.ui.uistudio.ToolWindowSlot
import com.uiforge.ui.uistudio.UIStudioToolWindow
import com.uiforge.ui.uistudio.UIStudioViewModel
import com.uiforge.ui.uistudio.component.UIStudioTransitionsPanel

/**
 * UI Studio 侧边工具窗口内容容器。
 *
 * 根据指定侧（[ToolWindowSide]）的 TOP / BOTTOM 分区激活状态，自动切换：
 * - 单区展开：全高填充展示对应面板；
 * - 双区同时激活：上下分屏并通过 [HorizontalSplitter] 支持自由拖拽调整高度比例。
 */
@Composable
fun UIStudioSidePanelContainer(
    side: ToolWindowSide,
    layout: ToolWindowLayoutState,
    viewModel: UIStudioViewModel,
    appViewModel: com.uiforge.viewmodel.AppViewModel,
    templateRepo: TemplateRepository,
    modifier: Modifier = Modifier
) {
    if (side == ToolWindowSide.LEFT) {
        val activeLeftPanels = layout.activeLeftPanels()
        if (activeLeftPanels.isEmpty()) return

        @Suppress("UNUSED_VARIABLE")
        val spacing = LocalAppSpacing.current
        val density = LocalDensity.current
        val splitterHeightPx = with(density) { 5.dp.toPx() }
        val isAiChatDialogVisible = viewModel.state.isAiChatDialogVisible
        var containerHeightPx by remember { mutableStateOf(1f) }

        Column(
            modifier = modifier
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.surface)
                .onSizeChanged { containerHeightPx = it.height.coerceAtLeast(1).toFloat() }
        ) {
            val totalWeight = activeLeftPanels.sumOf { layout.weightForLeftTool(it).toDouble() }.toFloat().coerceAtLeast(0.1f)
            val splitterCount = (activeLeftPanels.size - 1).coerceAtLeast(0)
            val availableHeightPx = (containerHeightPx - splitterHeightPx * splitterCount).coerceAtLeast(1f)

            activeLeftPanels.forEachIndexed { index, tool ->
                val panelWeight = (layout.weightForLeftTool(tool) / totalWeight).coerceIn(0.08f, 0.92f)
                Column(
                    modifier = Modifier
                        .weight(panelWeight)
                        .fillMaxWidth()
                ) {
                    UIStudioToolPanelHeader(
                        tool = tool,
                        onCollapse = { viewModel.viewport.collapseLeftToolPanel(tool) },
                        onOpenFullDialog = { viewModel.pageManager.openAiChatDialog() },
                        isAiChatDialogVisible = isAiChatDialogVisible
                    )
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (tool) {
                            UIStudioToolWindow.VIEWS -> UIStudioViewsPanel(
                                viewModel = viewModel,
                                templateRepo = templateRepo,
                                modifier = Modifier.fillMaxSize()
                            )
                            UIStudioToolWindow.HIERARCHY -> UIStudioHierarchyPanel(
                                viewModel = viewModel,
                                templateRepo = templateRepo,
                                assetPathResolver = { hash ->
                                    viewModel.assetLibrary.findAssetByHash(hash)?.relativePath
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                            UIStudioToolWindow.PREVIEW -> UIStudioPreviewPanel(
                                viewModel = viewModel,
                                assetPathResolver = { hash ->
                                    viewModel.assetLibrary.findAssetByHash(hash)?.relativePath
                                },
                                assetUpdatedAtResolver = { hash ->
                                    viewModel.assetLibrary.findAssetByHash(hash)?.updatedAt
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                            else -> Unit
                        }
                    }
                }

                if (index < activeLeftPanels.lastIndex) {
                    val topTool = activeLeftPanels[index]
                    val bottomTool = activeLeftPanels[index + 1]
                    HorizontalSplitter(
                        onDrag = { deltaPx ->
                            val currentLayout = viewModel.state.toolWindowLayout
                            val currentActive = currentLayout.activeLeftPanels()
                            val activeSum = currentActive.sumOf { currentLayout.weightForLeftTool(it).toDouble() }
                                .toFloat()
                                .coerceAtLeast(0.1f)
                            val deltaWeight = (deltaPx / availableHeightPx) * activeSum

                            var wViews = currentLayout.leftViewsHeightWeight
                            var wHierarchy = currentLayout.leftHierarchyHeightWeight
                            var wPreview = currentLayout.leftPreviewHeightWeight

                            fun getW(t: UIStudioToolWindow): Float = when (t) {
                                UIStudioToolWindow.VIEWS -> wViews
                                UIStudioToolWindow.HIERARCHY -> wHierarchy
                                UIStudioToolWindow.PREVIEW -> wPreview
                                else -> 0.33f
                            }

                            fun setW(t: UIStudioToolWindow, v: Float) {
                                when (t) {
                                    UIStudioToolWindow.VIEWS -> wViews = v
                                    UIStudioToolWindow.HIERARCHY -> wHierarchy = v
                                    UIStudioToolWindow.PREVIEW -> wPreview = v
                                    else -> Unit
                                }
                            }

                            val pairTotal = getW(topTool) + getW(bottomTool)
                            val minW = 0.08f
                            val maxTop = (pairTotal - minW).coerceAtLeast(minW)
                            val nextTop = (getW(topTool) + deltaWeight).coerceIn(minW, maxTop)
                            val nextBottom = (pairTotal - nextTop).coerceAtLeast(minW)
                            setW(topTool, nextTop)
                            setW(bottomTool, nextBottom)
                            viewModel.viewport.updateLeftThreePanelWeights(wViews, wHierarchy, wPreview)
                        },
                        onDragEnd = {
                            viewModel.viewport.saveWorkspaceLayout()
                        }
                    )
                }
            }
        }
        return
    }

    val topTool = layout.activeFor(side, ToolWindowSlot.TOP)
    val bottomTool = layout.activeFor(side, ToolWindowSlot.BOTTOM)
    if (topTool == null && bottomTool == null) return

    @Suppress("UNUSED_VARIABLE")
    val spacing = LocalAppSpacing.current
    val density = LocalDensity.current
    val splitterHeightPx = with(density) { 5.dp.toPx() }
    val isAiChatDialogVisible = viewModel.state.isAiChatDialogVisible
    var containerHeightPx by remember { mutableStateOf(1f) }

    val renderToolBody: @Composable (UIStudioToolWindow) -> Unit = { tool ->
        Crossfade(
            targetState = tool,
            animationSpec = tween(200),
            label = "SidePanelToolCrossfade"
        ) { activeTool ->
            when (activeTool) {
                UIStudioToolWindow.VIEWS -> UIStudioViewsPanel(
                    viewModel = viewModel,
                    templateRepo = templateRepo,
                    modifier = Modifier.fillMaxSize()
                )

                UIStudioToolWindow.ASSETS -> UIStudioAssetPanel(
                    viewModel = viewModel,
                    templateRepo = templateRepo,
                    modifier = Modifier.fillMaxSize()
                )

                UIStudioToolWindow.HIERARCHY -> UIStudioHierarchyPanel(
                    viewModel = viewModel,
                    templateRepo = templateRepo,
                    assetPathResolver = { hash ->
                        viewModel.assetLibrary.findAssetByHash(hash)?.relativePath
                    },
                    modifier = Modifier.fillMaxSize()
                )

                UIStudioToolWindow.PREVIEW -> UIStudioPreviewPanel(
                    viewModel = viewModel,
                    assetPathResolver = { hash ->
                        viewModel.assetLibrary.findAssetByHash(hash)?.relativePath
                    },
                    assetUpdatedAtResolver = { hash ->
                        viewModel.assetLibrary.findAssetByHash(hash)?.updatedAt
                    },
                    modifier = Modifier.fillMaxSize()
                )

                UIStudioToolWindow.PROPERTY -> UIStudioPropertyPanel(
                    viewModel = viewModel,
                    templateRepo = templateRepo,
                    modifier = Modifier.fillMaxSize()
                )

                UIStudioToolWindow.AI_CHAT -> UIStudioEmbeddedChatPanel(
                    viewModel = viewModel,
                    appViewModel = appViewModel,
                    modifier = Modifier.fillMaxSize()
                )

                UIStudioToolWindow.NOTIFICATIONS -> UIStudioNotificationsPanel(
                    modifier = Modifier.fillMaxSize()
                )

                UIStudioToolWindow.TRANSITIONS -> {
                    val state = viewModel.state
                    val transitions = state.currentView?.transitions ?: emptyList()
                    UIStudioTransitionsPanel(
                        transitions = transitions,
                        editingTransitionName = state.editingTransitionName,
                        onSelectTransition = viewModel.motionController::openTimeline,
                        onAddTransition = viewModel.motionController::addTransition,
                        onDeleteTransition = viewModel.motionController::deleteTransition,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .onSizeChanged { containerHeightPx = it.height.coerceAtLeast(1).toFloat() }
    ) {
        when {
            topTool != null && bottomTool == null -> {
                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    UIStudioToolPanelHeader(
                        tool = topTool,
                        onCollapse = { viewModel.viewport.collapseToolWindowSlot(side, ToolWindowSlot.TOP) },
                        onOpenFullDialog = { viewModel.pageManager.openAiChatDialog() },
                        isAiChatDialogVisible = isAiChatDialogVisible,
                        onAddTransition = {
                            val nextIndex = (viewModel.state.currentView?.transitions?.size ?: 0) + 1
                            viewModel.motionController.addTransition("t$nextIndex")
                        }
                    )
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        renderToolBody(topTool)
                    }
                }
            }

            topTool == null && bottomTool != null -> {
                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    UIStudioToolPanelHeader(
                        tool = bottomTool,
                        onCollapse = { viewModel.viewport.collapseToolWindowSlot(side, ToolWindowSlot.BOTTOM) },
                        onOpenFullDialog = { viewModel.pageManager.openAiChatDialog() },
                        isAiChatDialogVisible = isAiChatDialogVisible,
                        onAddTransition = {
                            val nextIndex = (viewModel.state.currentView?.transitions?.size ?: 0) + 1
                            viewModel.motionController.addTransition("t$nextIndex")
                        }
                    )
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        renderToolBody(bottomTool)
                    }
                }
            }

            topTool != null && bottomTool != null -> {
                val topRatio = if (side == ToolWindowSide.LEFT) {
                    layout.leftTopHeightRatio
                } else {
                    layout.rightTopHeightRatio
                }

                Column(
                    modifier = Modifier
                        .weight(topRatio.coerceIn(0.1f, 0.9f))
                        .fillMaxWidth()
                ) {
                    UIStudioToolPanelHeader(
                        tool = topTool,
                        onCollapse = { viewModel.viewport.collapseToolWindowSlot(side, ToolWindowSlot.TOP) },
                        onOpenFullDialog = { viewModel.pageManager.openAiChatDialog() },
                        isAiChatDialogVisible = isAiChatDialogVisible,
                        onAddTransition = {
                            val nextIndex = (viewModel.state.currentView?.transitions?.size ?: 0) + 1
                            viewModel.motionController.addTransition("t$nextIndex")
                        }
                    )
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        renderToolBody(topTool)
                    }
                }

                HorizontalSplitter(
                    onDrag = { deltaPx ->
                        val availableHeightPx = (containerHeightPx - splitterHeightPx).coerceAtLeast(1f)
                        val currentLayout = viewModel.state.toolWindowLayout
                        val latestRatio = if (side == ToolWindowSide.LEFT) {
                            currentLayout.leftTopHeightRatio
                        } else {
                            currentLayout.rightTopHeightRatio
                        }
                        viewModel.viewport.updateToolWindowTopHeightRatio(
                            side = side,
                            ratio = latestRatio + deltaPx / availableHeightPx
                        )
                    },
                    onDragEnd = {
                        viewModel.viewport.saveWorkspaceLayout()
                    }
                )

                Column(
                    modifier = Modifier
                        .weight((1f - topRatio).coerceIn(0.1f, 0.9f))
                        .fillMaxWidth()
                ) {
                    UIStudioToolPanelHeader(
                        tool = bottomTool,
                        onCollapse = { viewModel.viewport.collapseToolWindowSlot(side, ToolWindowSlot.BOTTOM) },
                        onOpenFullDialog = { viewModel.pageManager.openAiChatDialog() },
                        isAiChatDialogVisible = isAiChatDialogVisible,
                        onAddTransition = {
                            val nextIndex = (viewModel.state.currentView?.transitions?.size ?: 0) + 1
                            viewModel.motionController.addTransition("t$nextIndex")
                        }
                    )
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        renderToolBody(bottomTool)
                    }
                }
            }
        }
    }
}
