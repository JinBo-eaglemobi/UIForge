package com.uiforge.ui.sandbox.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BorderAll
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.uiforge.model.sandbox.SandboxDocumentTab
import com.uiforge.model.sandbox.SandboxLayoutNode
import com.uiforge.model.sandbox.SandboxLayoutPage
import com.uiforge.service.controller.ControllerLogicEngine
import com.uiforge.service.sandbox.ExternalSandboxManager
import com.uiforge.ui.common.HorizontalScrollbarAdapter
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.VerticalSplitter
import com.uiforge.ui.component.parseHexColor
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.sandboxControllerBadge
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.sandbox_layout_zoom_fit
import uiforge.composeapp.generated.resources.sandbox_layout_no_pages
import uiforge.composeapp.generated.resources.sandbox_layout_toggle_bounds
import uiforge.composeapp.generated.resources.sandbox_layout_zoom_in
import uiforge.composeapp.generated.resources.sandbox_layout_zoom_out
import kotlin.math.roundToInt

/**
 * 递归前序扁平化展开图元树，供画布按画家顺序渲染与检查器统计（仅用于结构遍历）。
 * 注意：同时返回当前节点自身及祖先显隐合成结果 [isVisibleByTree]。
 */
private fun flattenLayoutTree(
    nodes: List<SandboxLayoutNode>,
    hiddenNodeIds: Set<String>,
    depth: Int = 0,
    ancestorHidden: Boolean = false,
    out: MutableList<Pair<FlattenedLayoutNode, Boolean>> = mutableListOf()
): List<Pair<FlattenedLayoutNode, Boolean>> {
    nodes.forEach { node ->
        val effectiveHidden = ancestorHidden || !node.isVisible || (node.id in hiddenNodeIds)
        out += FlattenedLayoutNode(node = node, depth = depth) to !effectiveHidden
        if (node.children.isNotEmpty()) {
            flattenLayoutTree(node.children, hiddenNodeIds, depth + 1, effectiveHidden, out)
        }
    }
    return out
}

/**
 * 沙盒导出的界面布局三栏可视化预览工作台。
 *
 * - 左栏：`SandboxLayoutNodeTreeSidebar`（常规图层工具栏 + 搜索 + 图层显隐眼睛 + 双击 `src` 开新页）；
 * - 中栏：自适应缩放平移画布 + 多页面/控制器切换条 + 图元实景渲染（支持双击 `src` 打开关联页面）；
 * - 右栏：`SandboxLayoutInspectorSidebar`（规范化结构卡片 + 关联关系 + 控制器操控变化矩阵）。
 */
@Composable
fun SandboxLayoutPreviewPane(
    tab: SandboxDocumentTab,
    sandboxManager: ExternalSandboxManager,
    onSelectLayoutPage: (Int) -> Unit,
    onSelectNode: (String?) -> Unit,
    onToggleNodeVisibility: (String) -> Unit,
    onSetAllNodesVisibility: (Boolean) -> Unit,
    onSelectControllerPage: (String, Int) -> Unit,
    onOpenExternalSrc: (SandboxLayoutNode) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val density = LocalDensity.current
    val pages = tab.layoutPages
    val currentPage: SandboxLayoutPage? = pages.getOrNull(tab.activeLayoutPageIndex) ?: pages.firstOrNull()

    var leftTreeWidthDp by remember { mutableFloatStateOf(spacing.sandboxLeftTreeWidth.value) }
    var rightInspectorWidthDp by remember { mutableFloatStateOf(spacing.sandboxRightInspectorWidth.value) }
    var showBounds by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember(tab.tabId, currentPage?.pageId) { mutableFloatStateOf(1f) }
    var panOffset by remember(tab.tabId, currentPage?.pageId) { mutableStateOf(Offset.Zero) }
    var hasAutoFitted by remember(tab.tabId, currentPage?.pageId) { mutableStateOf(false) }

    val latestZoom by rememberUpdatedState(zoom)
    val latestPanOffset by rememberUpdatedState(panOffset)

    fun fitToViewport() {
        val page = currentPage ?: return
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return
        val cwPx = with(density) { page.width.dp.toPx() }.coerceAtLeast(1f)
        val chPx = with(density) { page.height.dp.toPx() }.coerceAtLeast(1f)
        val pad = with(density) { spacing.extraLarge.toPx() } * 2f
        val fitScale = minOf(
            (viewportSize.width - pad).coerceAtLeast(64f) / cwPx,
            (viewportSize.height - pad).coerceAtLeast(64f) / chPx
        ).coerceIn(0.08f, 2.0f)
        zoom = fitScale
        panOffset = Offset(
            (viewportSize.width - cwPx * fitScale) / 2f,
            (viewportSize.height - chPx * fitScale) / 2f
        )
    }

    LaunchedEffect(tab.tabId, currentPage?.pageId, viewportSize) {
        if (currentPage != null && !hasAutoFitted && viewportSize.width > 0 && viewportSize.height > 0) {
            fitToViewport()
            hasAutoFitted = true
        }
    }

    if (currentPage == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = tab.warningMessage ?: stringResource(Res.string.sandbox_layout_no_pages),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val flatWithVis = remember(currentPage, tab.hiddenNodeIds) {
        flattenLayoutTree(currentPage.rootNodes, tab.hiddenNodeIds)
    }
    val allFlatNodes = remember(flatWithVis) { flatWithVis.map { it.first } }
    val missingNodes = remember(allFlatNodes) {
        allFlatNodes.map { it.node }.filter { it.isAssetMissing }
    }
    val selectedNode = remember(allFlatNodes, tab.selectedLayoutNodeId) {
        allFlatNodes.find { it.node.id == tab.selectedLayoutNodeId }?.node
    }

    Row(modifier = modifier.fillMaxSize()) {
        // 1. 左侧：图层树面板（含常规图层工具栏、搜索、一键显隐、单行眼睛、双击 src 打开新页）
        SandboxLayoutNodeTreeSidebar(
            tabId = tab.tabId,
            page = currentPage,
            allFlatNodes = allFlatNodes,
            missingNodes = missingNodes,
            hiddenNodeIds = tab.hiddenNodeIds,
            selectedNodeId = tab.selectedLayoutNodeId,
            searchQuery = searchQuery,
            onSearchChange = { searchQuery = it },
            onSelectNode = onSelectNode,
            onToggleNodeVisibility = onToggleNodeVisibility,
            onSetAllNodesVisibility = onSetAllNodesVisibility,
            onOpenExternalSrc = onOpenExternalSrc,
            modifier = Modifier
                .width(leftTreeWidthDp.dp)
                .fillMaxHeight()
        )

        VerticalSplitter(
            onDrag = { deltaDp ->
                leftTreeWidthDp = (leftTreeWidthDp + deltaDp).coerceIn(
                    spacing.sandboxLeftTreeMinWidth.value,
                    spacing.sandboxLeftTreeMaxWidth.value
                )
            }
        )

        // 2. 中央：画布视口
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            // 多页面切换条
            if (pages.size > 1) {
                val pageTabScroll = rememberScrollState()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(pageTabScroll)
                            .padding(
                                start = spacing.small,
                                end = spacing.small,
                                top = spacing.extraSmall,
                                bottom = spacing.small
                            )
                    ) {
                        pages.forEachIndexed { idx, page ->
                            val active = idx == tab.activeLayoutPageIndex
                            Surface(
                                color = if (active) MaterialTheme.colorScheme.selectedBackground else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    spacing.sandboxThinBorderWidth,
                                    if (active) MaterialTheme.colorScheme.selectedBorder else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                ),
                                shape = AppShapes.small,
                                modifier = Modifier.clickable { onSelectLayoutPage(idx) }
                            ) {
                                Text(
                                    text = "${page.pageName} (${page.width.toInt()}×${page.height.toInt()})",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = spacing.small, vertical = spacing.extraSmall)
                                )
                            }
                        }
                    }
                    HorizontalScrollbarAdapter(
                        scrollState = pageTabScroll,
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }

            // 控制器快速状态切换条（当存在页面控制器时呈现）
            if (currentPage.controllers.isNotEmpty()) {
                val ctrlScroll = rememberScrollState()
                val controllerColor = MaterialTheme.colorScheme.sandboxControllerBadge
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.small),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(ctrlScroll)
                            .padding(
                                start = spacing.small,
                                end = spacing.small,
                                top = spacing.extraSmall,
                                bottom = spacing.small
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = controllerColor,
                            modifier = Modifier.size(spacing.iconMicroSize)
                        )
                        currentPage.controllers.forEach { ctrl ->
                            val activeIdx = tab.activeControllerPages[ctrl.name] ?: ctrl.selectedIndex
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.sandboxTreeRowSpacing)
                            ) {
                                Text(
                                    text = "${ctrl.name}:",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = controllerColor
                                )
                                ctrl.pages.forEach { pageItem ->
                                    val active = pageItem.index == activeIdx
                                    Surface(
                                        color = if (active) controllerColor.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(
                                            spacing.sandboxThinBorderWidth,
                                            if (active) controllerColor else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                        ),
                                        shape = AppShapes.extraSmall,
                                        modifier = Modifier.clickable { onSelectControllerPage(ctrl.name, pageItem.index) }
                                    ) {
                                        Text(
                                            text = "${pageItem.index}:${pageItem.name}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (active) controllerColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(
                                                horizontal = spacing.sandboxBadgePaddingH,
                                                vertical = spacing.sandboxBadgePaddingV
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalScrollbarAdapter(
                        scrollState = ctrlScroll,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }

            // 画布缩放与平移容器（长效 pointerInput(Unit) + rememberUpdatedState）
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .onSizeChanged { viewportSize = it }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.type == PointerEventType.Scroll) {
                                    val change = event.changes.firstOrNull() ?: continue
                                    val delta = change.scrollDelta.y
                                    if (delta != 0f) {
                                        val multiplier = if (delta > 0f) 0.9f else 1.1f
                                        val oldZoom = latestZoom
                                        val newZoom = (oldZoom * multiplier).coerceIn(0.08f, 6.0f)
                                        val cursor = change.position
                                        panOffset = cursor - (cursor - latestPanOffset) * (newZoom / oldZoom)
                                        zoom = newZoom
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val buttons = currentEvent.buttons
                            val isPanDrag = buttons.isTertiaryPressed || buttons.isSecondaryPressed ||
                                down.type == PointerType.Touch
                            if (isPanDrag) {
                                down.consume()
                                drag(down.id) { change ->
                                    val d = change.positionChange()
                                    change.consume()
                                    panOffset += d
                                }
                            }
                        }
                    }
            ) {
                val bgColor = currentPage.backgroundColorHex?.let {
                    parseHexColor(it, MaterialTheme.colorScheme.surfaceContainer)
                } ?: MaterialTheme.colorScheme.surfaceContainer

                Box(
                    modifier = Modifier
                        .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                        .requiredSize(currentPage.width.dp, currentPage.height.dp)
                        .graphicsLayer {
                            translationX = panOffset.x
                            translationY = panOffset.y
                            scaleX = zoom
                            scaleY = zoom
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                        .background(bgColor)
                        .border(spacing.sandboxThinBorderWidth, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    flatWithVis.forEach { (flat, treeVisible) ->
                        val node = flat.node
                        val ctrlVisible = ControllerLogicEngine.resolveNodeState(
                            baseVisible = node.isVisible,
                            bindings = node.controllerBindings,
                            activeControllerPages = tab.activeControllerPages
                        ).isVisible
                        if (treeVisible) {
                            SandboxLayoutBlockItem(
                                node = node,
                                isSelected = node.id == tab.selectedLayoutNodeId,
                                showBounds = showBounds,
                                isPreviewVisible = ctrlVisible,
                                sandboxManager = sandboxManager,
                                onSelect = { onSelectNode(node.id) },
                                onDoubleClick = {
                                    onSelectNode(node.id)
                                    if (!node.externalSrc.isNullOrBlank() || !node.targetPageId.isNullOrBlank()) {
                                        onOpenExternalSrc(node)
                                    }
                                }
                            )
                        }
                    }
                }

                // 顶部悬浮告警横幅
                tab.warningMessage?.let { warn ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                        border = BorderStroke(spacing.sandboxThinBorderWidth, MaterialTheme.colorScheme.outlineVariant),
                        shape = AppShapes.small,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(spacing.small)
                    ) {
                        Text(
                            text = warn,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = spacing.small, vertical = spacing.extraSmall)
                        )
                    }
                }

                // 底部悬浮画布控制栏
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                    border = BorderStroke(spacing.sandboxThinBorderWidth, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    shape = AppShapes.medium,
                    shadowElevation = spacing.extraSmall,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = spacing.medium)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                        modifier = Modifier.padding(horizontal = spacing.small, vertical = spacing.extraSmall)
                    ) {
                        AppIconButton(
                            onClick = { showBounds = !showBounds },
                            imageVector = Icons.Default.BorderAll,
                            tooltip = stringResource(Res.string.sandbox_layout_toggle_bounds),
                            tier = AppIconButtonTier.COMPACT,
                            tint = if (showBounds) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        AppIconButton(
                            onClick = {
                                val oldZoom = zoom
                                val newZoom = (oldZoom * 0.85f).coerceIn(0.08f, 6.0f)
                                val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                                panOffset = center - (center - panOffset) * (newZoom / oldZoom)
                                zoom = newZoom
                            },
                            imageVector = Icons.Default.ZoomOut,
                            tooltip = stringResource(Res.string.sandbox_layout_zoom_out),
                            tier = AppIconButtonTier.COMPACT
                        )
                        Text(
                            text = "${(zoom * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = spacing.extraSmall)
                        )
                        AppIconButton(
                            onClick = {
                                val oldZoom = zoom
                                val newZoom = (oldZoom * 1.15f).coerceIn(0.08f, 6.0f)
                                val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                                panOffset = center - (center - panOffset) * (newZoom / oldZoom)
                                zoom = newZoom
                            },
                            imageVector = Icons.Default.ZoomIn,
                            tooltip = stringResource(Res.string.sandbox_layout_zoom_in),
                            tier = AppIconButtonTier.COMPACT
                        )
                        AppIconButton(
                            onClick = { fitToViewport() },
                            imageVector = Icons.Default.CenterFocusStrong,
                            tooltip = stringResource(Res.string.sandbox_layout_zoom_fit),
                            tier = AppIconButtonTier.COMPACT
                        )
                    }
                }
            }
        }

        VerticalSplitter(
            onDrag = { deltaDp ->
                rightInspectorWidthDp = (rightInspectorWidthDp - deltaDp).coerceIn(
                    spacing.sandboxRightInspectorMinWidth.value,
                    spacing.sandboxRightInspectorMaxWidth.value
                )
            }
        )

        // 3. 右侧：规范化结构卡片检查器（几何、资产、关联关系、控制器操控变化矩阵、业务属性）
        SandboxLayoutInspectorSidebar(
            page = currentPage,
            selectedNode = selectedNode,
            activeControllerPages = tab.activeControllerPages,
            onSelectNode = onSelectNode,
            onSelectControllerPage = onSelectControllerPage,
            onOpenExternalSrc = onOpenExternalSrc,
            modifier = Modifier
                .width(rightInspectorWidthDp.dp)
                .fillMaxHeight()
        )
    }
}
