package com.uiforge.ui.uistudio.delegate

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import com.uiforge.data.TemplateFile
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.model.ui.SerialRect
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.ui.uistudio.ToolWindowLayoutState
import com.uiforge.ui.uistudio.ToolWindowSide
import com.uiforge.ui.uistudio.ToolWindowSlot
import com.uiforge.ui.uistudio.UIStudioState
import com.uiforge.ui.uistudio.UIStudioToolWindow
import com.uiforge.ui.uistudio.ViewportState
import com.uiforge.ui.uistudio.UIStudioLayoutConfig
import com.uiforge.ui.uistudio.UIStudioLeftBottomTab
import com.uiforge.ui.uistudio.defaultToolWindowWidths
import com.uiforge.ui.uistudio.defaultToolWindowWidthRatios
import com.uiforge.ui.uistudio.model.UIStudioRightTab
import com.uiforge.utils.AppLogger
import com.uiforge.utils.bindParents
import com.uiforge.utils.findBlockById

/**
 * UI Studio 视口域委托。
 * 承载画布视口的缩放平移手势、视口历史记忆缓存（viewport_cache.json）、
 * 工作台布局持久化（workspace_layout.json）、边栏宽度与面板高度比例、
 * 图元几何属性（缩放因数 / 不透明度）与画布窗口包围盒等视口相关状态操作。
 *
 * 通过构造注入宿主的状态读写桥接、协程作用域、JSON 解析器
 * 以及图元树递归更新函数引用，保持与宿主 UIStudioState 的单一数据源。
 */
class ViewportDelegate(
    private val getState: () -> UIStudioState,
    private val setState: (UIStudioState) -> Unit,
    private val scope: CoroutineScope,
    private val jsonHelper: Json,
    private val updateBlockInTree: (List<UIStudioBlock>, String, (UIStudioBlock) -> UIStudioBlock) -> List<UIStudioBlock>
) {

    /** 状态桥接属性：使迁移的方法体以 state = state.copy(...) 形式零改动平移。 */
    private var state: UIStudioState
        get() = getState()
        set(value) = setState(value)

    fun updateDragCursorPosition(pos: Offset?) {
        state = state.copy(dragCursorPosition = pos)
    }

    /**
     * 仅且只将缩放值还原为 100% (1.0f)，绝不修改或重置画布的 X/Y 坐标，杜绝坐标跳动。
     */
    fun resetZoomTo100() {
        state = state.copy(
            scale = 1.0f,
            isFitToViewport = false
        )
        // 视口缩放比例仅写入 viewport_cache.json，不标记页面内容脏状态
        cacheCurrentViewport()
    }

    /**
     * 暂存当前活跃视口（视图界面或父容器专属标签）的缩放比率与平移偏移量到内存缓存中，
     * 并同步持久化到本地磁盘 `templates/{projectId}/viewport_cache.json`。
     * 当切换标签页或关闭标签页时调用，以保证用户再次打开或切回时能够 100% 还原上次调整的视口布局。
     */
    fun cacheCurrentViewport() {
        val currentKey = state.activeContainerId ?: state.currentViewId ?: return
        val currentCache = state.viewViewportCache.toMutableMap()
        currentCache[currentKey] = ViewportState(
            scale = state.scale,
            panX = state.panOffset.x,
            panY = state.panOffset.y,
            isFitToViewport = state.isFitToViewport
        )
        state = state.copy(viewViewportCache = currentCache)
        state.project?.projectId?.let { saveViewportCache(it) }
    }

    /**
     * 还原指定视图界面或父容器标签页的视口布局。
     * - 若缓存中存在此前保存的视口记录，则精确恢复该记录的 scale、panOffset 以及是否自适应居中；
     * - 若该视图属于首次打开（无历史缓存），则严格以 100% (1.0f) 原始比例居中对齐呈现，绝不自动进行非 100% 的自适应缩放。
     *
     * @param targetKey 目标视图 ID 或容器 ID
     */
    internal fun restoreViewportOrDefault(targetKey: String) {
        val cached = state.viewViewportCache[targetKey]
        if (cached != null) {
            state = state.copy(
                scale = cached.scale,
                panOffset = Offset(cached.panX, cached.panY),
                isFitToViewport = cached.isFitToViewport
            )
            if (cached.isFitToViewport) {
                state = state.copy(fitToViewportTrigger = state.fitToViewportTrigger + 1)
            }
        } else {
            // 首次打开默认严格为 100% 原始比例，并在当前舞台居中对齐
            resetZoom()
        }
    }

    /**
     * 从本地磁盘异步加载当前项目的视口历史记忆缓存文件 `viewport_cache.json`。
     */
    fun loadViewportCache(projectId: String) {
        AppLogger.d("Viewport", "[加载视口缓存] 读取视口历史缓存: projectId=$projectId")
        scope.launch(Dispatchers.Default) {
            val sanitized = projectId.trim().replace(" ", "_")
            val path = "templates/$sanitized/viewport_cache.json"
            try {
                val tFile = TemplateFile(path)
                if (tFile.exists()) {
                    val bytes = tFile.readBytes()
                    if (bytes != null && bytes.isNotEmpty()) {
                        val map = jsonHelper.decodeFromString<Map<String, ViewportState>>(bytes.decodeToString())
                        state = state.copy(viewViewportCache = map)
                        val activeKey = state.activeContainerId ?: state.currentViewId
                        if (activeKey != null) {
                            withContext(Dispatchers.Main) {
                                restoreViewportOrDefault(activeKey)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                AppLogger.w("UIStudioViewModel", "读取视口缓存失败: ${e.message}")
            } finally {
                withContext(Dispatchers.Main) {
                    state = state.copy(isViewportInitialized = true)
                }
            }
        }
    }

    /**
     * 将当前内存中的视口记忆映射持久化写入本地磁盘 `templates/{projectId}/viewport_cache.json`。
     */
    fun saveViewportCache(projectId: String) {
        AppLogger.d("Viewport", "[保存视口缓存] 写入视口历史缓存: projectId=$projectId, cacheSize=${state.viewViewportCache.size}")
        scope.launch(Dispatchers.Default) {
            val sanitized = projectId.trim().replace(" ", "_")
            val path = "templates/$sanitized/viewport_cache.json"
            try {
                val tFile = TemplateFile(path)
                val jsonStr = jsonHelper.encodeToString(state.viewViewportCache)
                tFile.writeBytes(jsonStr.encodeToByteArray())
            } catch (e: Exception) {
                AppLogger.w("UIStudioViewModel", "保存视口缓存失败: ${e.message}")
            }
        }
    }

    /**
     * 从本地磁盘异步加载当前项目的工作台布局记忆配置 `workspace_layout.json`。
     */
    fun loadWorkspaceLayout(projectId: String) {
        AppLogger.d("Viewport", "[加载工作台布局] 读取工作台布局配置: projectId=$projectId")
        scope.launch(Dispatchers.Default) {
            val sanitized = projectId.trim().replace(" ", "_")
            val path = "templates/$sanitized/workspace_layout.json"
            try {
                val tFile = TemplateFile(path)
                if (tFile.exists()) {
                    val bytes = tFile.readBytes()
                    if (bytes != null && bytes.isNotEmpty()) {
                        val layout = jsonHelper.decodeFromString(UIStudioLayoutConfig.serializer(), bytes.decodeToString())
                        val restoredTab = runCatching { UIStudioRightTab.valueOf(layout.activeRightTabName) }.getOrDefault(UIStudioRightTab.PROPERTY)
                        val restoredLeftBottomTab = runCatching { UIStudioLeftBottomTab.valueOf(layout.activeLeftBottomTabName) }.getOrDefault(UIStudioLeftBottomTab.ASSETS)
                        val restoredToolWindowLayout = (layout.toolWindowLayout ?: ToolWindowLayoutState(
                            activeLeftBottom = when (restoredLeftBottomTab) {
                                UIStudioLeftBottomTab.ASSETS -> UIStudioToolWindow.ASSETS
                                UIStudioLeftBottomTab.HIERARCHY -> UIStudioToolWindow.HIERARCHY
                            },
                            activeRightTop = if (layout.isRightSidebarVisible) {
                                when (restoredTab) {
                                    UIStudioRightTab.PROPERTY -> UIStudioToolWindow.PROPERTY
                                    UIStudioRightTab.AI_CHAT -> UIStudioToolWindow.AI_CHAT
                                }
                            } else null,
                            leftTopHeightRatio = layout.viewsPanelHeightRatio.coerceIn(0.1f, 0.9f),
                            rightTopHeightRatio = layout.propertyPanelHeightRatio.coerceIn(0.1f, 0.9f)
                        )).normalized()

                        val defaultRatios = defaultToolWindowWidthRatios()
                        val isRatiosValid = layout.toolWindowWidthRatios.isNotEmpty() &&
                            layout.toolWindowWidthRatios.values.all { it.isFinite() && it in 0.05f..0.75f }
                        val restoredRatios = if (isRatiosValid) {
                            defaultRatios + layout.toolWindowWidthRatios
                        } else {
                            defaultRatios
                        }

                        val currentContainerWidth = state.containerWidthDp
                        val restoredWidths = restoredRatios.mapValues { (tool, ratio) ->
                            calculateClampedWidth(tool, ratio, currentContainerWidth)
                        }
                        val resolvedLeftWidth = resolveSideWidth(
                            side = ToolWindowSide.LEFT,
                            layout = restoredToolWindowLayout,
                            widths = restoredWidths,
                            fallback = calculateClampedWidth(UIStudioToolWindow.VIEWS, restoredRatios[UIStudioToolWindow.VIEWS] ?: 0.146f, currentContainerWidth)
                        )
                        val resolvedRightWidth = resolveSideWidth(
                            side = ToolWindowSide.RIGHT,
                            layout = restoredToolWindowLayout,
                            widths = restoredWidths,
                            fallback = calculateClampedWidth(UIStudioToolWindow.PROPERTY, restoredRatios[UIStudioToolWindow.PROPERTY] ?: 0.167f, currentContainerWidth)
                        )

                        // 仅当上次记录的页面在当前工程 studioPages 中仍然合法存在时，才进行恢复
                        val allStudioPages = state.project?.studioPages ?: emptyList()
                        val validOpenIds = layout.openViewIds.filter { openId ->
                            allStudioPages.any { it.id == openId }
                        }
                        val restoredCurrentViewId = if (validOpenIds.contains(layout.currentViewId)) {
                            layout.currentViewId
                        } else {
                            validOpenIds.lastOrNull()
                        }
                        val targetPage = allStudioPages.find { it.id == restoredCurrentViewId }

                        withContext(Dispatchers.Main) {
                            val validViewFolderIdSet = (state.project?.studioViewFolders ?: emptyList()).map { it.id }.toSet()
                            state = state.copy(
                                leftPanelWidth = resolvedLeftWidth,
                                rightPanelWidth = resolvedRightWidth,
                                propertySidebarWidth = restoredWidths[UIStudioToolWindow.PROPERTY] ?: 320.dp,
                                aiChatSidebarWidth = restoredWidths[UIStudioToolWindow.AI_CHAT] ?: 716.dp,
                                toolWindowWidthRatios = restoredRatios,
                                toolWindowWidths = restoredWidths,
                                activeRightTab = restoredTab,
                                leftBottomTab = restoredLeftBottomTab,
                                isAssetPanelVisible = restoredToolWindowLayout.isSideExpanded(ToolWindowSide.LEFT),
                                isRightSidebarVisible = restoredToolWindowLayout.isSideExpanded(ToolWindowSide.RIGHT),
                                viewsPanelHeightRatio = restoredToolWindowLayout.leftTopHeightRatio,
                                propertyPanelHeightRatio = restoredToolWindowLayout.rightTopHeightRatio,
                                toolWindowLayout = restoredToolWindowLayout,
                                openViewIds = validOpenIds,
                                currentViewId = restoredCurrentViewId,
                                expandedFolderIds = layout.expandedAssetFolderIds.toSet(),
                                expandedViewFolderIds = layout.expandedViewFolderIds.filter { it in validViewFolderIdSet }.toSet(),
                                canvasWidth = targetPage?.width ?: state.canvasWidth,
                                canvasHeight = targetPage?.height ?: state.canvasHeight
                            )
                            if (restoredCurrentViewId != null) {
                                restoreViewportOrDefault(restoredCurrentViewId)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                AppLogger.w("UIStudioViewModel", "读取工作区布局失败: ${e.message}")
            }
        }
    }

    /**
     * 将当前工作台边栏宽度与面板高度比例持久化写入本地磁盘 `templates/{projectId}/workspace_layout.json`。
     */
    fun saveWorkspaceLayout(projectId: String? = null) {
        val targetProjectId = projectId ?: state.project?.projectId ?: return
        AppLogger.d("Viewport", "[保存工作台布局] 写入工作台布局配置: projectId=$targetProjectId")
        scope.launch(Dispatchers.Default) {
            val sanitized = targetProjectId.trim().replace(" ", "_")
            val path = "templates/$sanitized/workspace_layout.json"
            try {
                val layout = UIStudioLayoutConfig(
                    leftPanelWidthDp = state.leftPanelWidth.value,
                    rightPanelWidthDp = state.rightPanelWidth.value,
                    viewsPanelHeightRatio = state.viewsPanelHeightRatio,
                    propertyPanelHeightRatio = state.propertyPanelHeightRatio,
                    propertySidebarWidthDp = state.propertySidebarWidth.value,
                    aiChatSidebarWidthDp = state.aiChatSidebarWidth.value,
                    activeRightTabName = state.activeRightTab.name,
                    isRightSidebarVisible = state.isRightSidebarVisible,
                    openViewIds = state.openViewIds,
                    currentViewId = state.currentViewId,
                    expandedAssetFolderIds = state.expandedFolderIds.toList(),
                    expandedViewFolderIds = state.expandedViewFolderIds.toList(),
                    activeLeftBottomTabName = state.leftBottomTab.name,
                    toolWindowLayout = state.toolWindowLayout,
                    toolWindowWidthsDp = state.toolWindowWidths.mapValues { (_, w) -> w.value },
                    toolWindowWidthRatios = state.toolWindowWidthRatios
                )
                val tFile = TemplateFile(path)
                tFile.createParentDirs()
                val jsonStr = jsonHelper.encodeToString(UIStudioLayoutConfig.serializer(), layout)
                tFile.writeBytes(jsonStr.encodeToByteArray())
            } catch (e: Exception) {
                AppLogger.w("UIStudioViewModel", "保存工作区布局失败: ${e.message}")
            }
        }
    }

    fun zoomIn() {
        state = state.copy(scale = (state.scale * 1.2f).coerceIn(0.1f, 5.0f), isFitToViewport = false)
        // 视口缩放比例仅写入 viewport_cache.json，不标记页面内容脏状态
        cacheCurrentViewport()
    }

    fun zoomOut() {
        state = state.copy(scale = (state.scale / 1.2f).coerceIn(0.1f, 5.0f), isFitToViewport = false)
        // 视口缩放比例仅写入 viewport_cache.json，不标记页面内容脏状态
        cacheCurrentViewport()
    }

    fun updateDensity(density: Float) {
        if (state.density != density && density > 0f) {
            state = state.copy(density = density)
        }
    }

    fun resetZoom(viewportWidth: Float = 0f, viewportHeight: Float = 0f, density: Float? = null) {
        val currentDensity = (density ?: state.density).coerceAtLeast(0.1f)
        val activeContainer = state.activeContainerBlock
        val currentView = state.currentView
        val effectiveWidth = (activeContainer?.bounds?.width ?: currentView?.width ?: state.canvasWidth)
        val effectiveHeight = (activeContainer?.bounds?.height ?: currentView?.height ?: state.canvasHeight)
        val canvasPhysicalW = effectiveWidth * currentDensity
        val canvasPhysicalH = effectiveHeight * currentDensity

        val vw = if (viewportWidth > 0f) viewportWidth else (state.canvasWindowBounds?.let { it.right - it.left } ?: canvasPhysicalW)
        val vh = if (viewportHeight > 0f) viewportHeight else (state.canvasWindowBounds?.let { it.bottom - it.top } ?: canvasPhysicalH)

        val panX = (vw - canvasPhysicalW) / 2f
        val panY = (vh - canvasPhysicalH) / 2f

        state = state.copy(
            scale = 1.0f,
            panOffset = Offset(panX, panY),
            isFitToViewport = false
        )
        cacheCurrentViewport()
    }

    /**
     * 独立调节选中图元的缩放因数 scaleX 与 scaleY（完全不影响 bounds.width 与 bounds.height 固有尺寸）。
     */
    fun updateSelectedBlockScale(
        scaleX: Float,
        scaleY: Float,
        repo: TemplateRepository,
        recordHistory: Boolean = true
    ) {
        val selectedId = state.selectedBlockId ?: return
        updateBlockScale(selectedId, scaleX, scaleY, repo, recordHistory)
    }

    /**
     * 独立调节指定图元的缩放因数 scaleX 与 scaleY（完全不影响 bounds.width 与 bounds.height 固有尺寸）。
     */
    fun updateBlockScale(
        blockId: String,
        scaleX: Float,
        scaleY: Float,
        repo: TemplateRepository,
        recordHistory: Boolean = true
    ) {
        val view = state.currentView ?: return
        val existingBlock = view.blocks.findBlockById(blockId) as? UIStudioBlock ?: return
        if (kotlin.math.abs(existingBlock.effectiveScaleX - scaleX) < 1e-4f &&
            kotlin.math.abs(existingBlock.effectiveScaleY - scaleY) < 1e-4f
        ) return
        val updatedBlocks = updateBlockInTree(view.blocks, blockId) {
            it.copy(scaleX = scaleX, scaleY = scaleY)
        }.bindParents()
        val updatedPages = state.project?.studioPages?.map {
            if (it.id == view.id) it.copy(blocks = updatedBlocks) else it
        } ?: return
        state = state.copy(
            project = state.project?.copy(studioPages = updatedPages),
            dirtyPageIds = if (recordHistory) state.dirtyPageIds + view.id else state.dirtyPageIds
        )
    }

    /**
     * 独立调节选中图元的不透明度 opacity（范围 0.0~1.0f）。
     */
    fun updateSelectedBlockOpacity(
        opacity: Float,
        repo: TemplateRepository = TemplateRepository(),
        recordHistory: Boolean = true
    ) {
        val selectedId = state.selectedBlockId ?: return
        updateBlockOpacity(selectedId, opacity, repo, recordHistory)
    }

    /**
     * 独立调节指定图元的不透明度 opacity（范围 0.0~1.0f）。
     */
    fun updateBlockOpacity(
        blockId: String,
        opacity: Float,
        repo: TemplateRepository = TemplateRepository(),
        recordHistory: Boolean = true
    ) {
        val view = state.currentView ?: return
        val clamped = opacity.coerceIn(0.0f, 1.0f)
        val existingBlock = view.blocks.findBlockById(blockId) as? UIStudioBlock ?: return
        if (kotlin.math.abs(existingBlock.effectiveOpacity - clamped) < 1e-4f) return
        val updatedBlocks = updateBlockInTree(view.blocks, blockId) {
            it.copy(opacity = clamped)
        }.bindParents()
        val updatedPages = state.project?.studioPages?.map {
            if (it.id == view.id) it.copy(blocks = updatedBlocks) else it
        } ?: return
        state = state.copy(
            project = state.project?.copy(studioPages = updatedPages),
            dirtyPageIds = if (recordHistory) state.dirtyPageIds + view.id else state.dirtyPageIds
        )
    }

    /**
     * 一键重置图元的变换属性（双轴缩放还原 1.0，透明度还原 1.0）。
     */
    fun resetBlockTransform(blockId: String, repo: TemplateRepository = TemplateRepository()) {
        AppLogger.d("Viewport", "[重置图元变换] 恢复图元缩放与透明度: blockId=$blockId")
        val view = state.currentView ?: return
        val updatedBlocks = updateBlockInTree(view.blocks, blockId) {
            it.copy(scaleX = 1.0f, scaleY = 1.0f, opacity = 1.0f)
        }.bindParents()
        val updatedPages = state.project?.studioPages?.map {
            if (it.id == view.id) it.copy(blocks = updatedBlocks) else it
        } ?: return
        state = state.copy(project = state.project?.copy(studioPages = updatedPages), dirtyPageIds = state.dirtyPageIds + view.id)
    }

    fun triggerFitToViewport() {
        state = state.copy(
            isFitToViewport = true,
            fitToViewportTrigger = state.fitToViewportTrigger + 1
        )
    }

    // ====== 边栏尺寸与自适应居中 ======

    /**
     * 当外层工作台容器宽度变动时响应式重算各侧栏 Dp 宽度。
     * 当 totalContainerWidth > 100.dp 且与当前记录的 containerWidthDp 差值 > 1.dp 时触发，
     * 按现有 toolWindowWidthRatios 重新计算各工具窗口与侧栏尺寸，不标记 isDirty。
     */
    fun updateContainerWidth(totalContainerWidth: Dp) {
        if (totalContainerWidth <= 100.dp) return
        val diff = kotlin.math.abs(totalContainerWidth.value - state.containerWidthDp.value)
        if (diff <= 1f) return

        val currentRatios = state.toolWindowWidthRatios
        val updatedWidths = currentRatios.mapValues { (tool, ratio) ->
            calculateClampedWidth(tool, ratio, totalContainerWidth)
        }
        val nextLeftWidth = resolveSideWidth(
            side = ToolWindowSide.LEFT,
            layout = state.toolWindowLayout,
            widths = updatedWidths,
            fallback = calculateClampedWidth(UIStudioToolWindow.VIEWS, currentRatios[UIStudioToolWindow.VIEWS] ?: 0.146f, totalContainerWidth)
        )
        val nextRightWidth = resolveSideWidth(
            side = ToolWindowSide.RIGHT,
            layout = state.toolWindowLayout,
            widths = updatedWidths,
            fallback = calculateClampedWidth(UIStudioToolWindow.PROPERTY, currentRatios[UIStudioToolWindow.PROPERTY] ?: 0.167f, totalContainerWidth)
        )

        state = state.copy(
            containerWidthDp = totalContainerWidth,
            leftPanelWidth = nextLeftWidth,
            rightPanelWidth = nextRightWidth,
            propertySidebarWidth = updatedWidths[UIStudioToolWindow.PROPERTY] ?: state.propertySidebarWidth,
            aiChatSidebarWidth = updatedWidths[UIStudioToolWindow.AI_CHAT] ?: state.aiChatSidebarWidth,
            toolWindowWidths = updatedWidths
        )
    }

    fun updateLeftPanelWidth(width: Dp, totalContainerWidth: Dp? = null) {
        val containerWidth = (totalContainerWidth ?: state.containerWidthDp).coerceAtLeast(100.dp)
        val minWidth = 180.dp
        val maxWidth = if (totalContainerWidth != null && totalContainerWidth > minWidth) {
            val intersectWidth = (totalContainerWidth - state.rightPanelWidth).coerceAtLeast(minWidth)
            (intersectWidth * 0.90f).coerceAtLeast(minWidth)
        } else {
            (containerWidth * 0.65f).coerceAtLeast(minWidth)
        }
        val clamped = width.coerceIn(minWidth, maxWidth)
        val ratio = (clamped.value / containerWidth.value).coerceIn(0.08f, 0.65f)
        val updatedWidths = state.toolWindowWidths.toMutableMap().apply {
            put(UIStudioToolWindow.VIEWS, clamped)
            put(UIStudioToolWindow.HIERARCHY, clamped)
            put(UIStudioToolWindow.PREVIEW, clamped)
            put(UIStudioToolWindow.ASSETS, clamped)
        }
        val updatedRatios = state.toolWindowWidthRatios.toMutableMap().apply {
            put(UIStudioToolWindow.VIEWS, ratio)
            put(UIStudioToolWindow.HIERARCHY, ratio)
            put(UIStudioToolWindow.PREVIEW, ratio)
            put(UIStudioToolWindow.ASSETS, ratio)
        }
        state = state.copy(
            leftPanelWidth = clamped,
            toolWindowWidths = updatedWidths,
            toolWindowWidthRatios = updatedRatios,
            propertySidebarWidth = updatedWidths[UIStudioToolWindow.PROPERTY] ?: state.propertySidebarWidth,
            aiChatSidebarWidth = updatedWidths[UIStudioToolWindow.AI_CHAT] ?: state.aiChatSidebarWidth
        )
    }

    fun updateRightPanelWidth(width: Dp, totalContainerWidth: Dp? = null) {
        val containerWidth = (totalContainerWidth ?: state.containerWidthDp).coerceAtLeast(100.dp)
        val layout = state.toolWindowLayout
        val activeRightTop = layout.activeRightTop
        val minWidth = when {
            activeRightTop == UIStudioToolWindow.AI_CHAT -> 320.dp
            activeRightTop == UIStudioToolWindow.NOTIFICATIONS -> 240.dp
            activeRightTop == UIStudioToolWindow.PROPERTY -> 220.dp
            state.activeRightTab == UIStudioRightTab.AI_CHAT -> 320.dp
            else -> 180.dp
        }
        val maxWidth = if (totalContainerWidth != null && totalContainerWidth > minWidth) {
            val leftW = if (state.isAssetPanelVisible) state.leftPanelWidth else 0.dp
            val intersectWidth = (totalContainerWidth - leftW).coerceAtLeast(minWidth)
            (intersectWidth * 0.90f).coerceAtLeast(minWidth)
        } else {
            (containerWidth * 0.65f).coerceAtLeast(minWidth)
        }
        val clamped = width.coerceIn(minWidth, maxWidth)
        val ratio = (clamped.value / containerWidth.value).coerceIn(0.08f, 0.65f)
        val targetTools = listOfNotNull(
            layout.activeRightTop,
            layout.activeRightBottom
        ).ifEmpty {
            listOf(when (state.activeRightTab) {
                UIStudioRightTab.PROPERTY -> UIStudioToolWindow.PROPERTY
                UIStudioRightTab.AI_CHAT -> UIStudioToolWindow.AI_CHAT
            })
        }
        val updatedWidths = state.toolWindowWidths.toMutableMap().apply {
            targetTools.forEach { put(it, clamped) }
        }
        val updatedRatios = state.toolWindowWidthRatios.toMutableMap().apply {
            targetTools.forEach { put(it, ratio) }
        }
        state = state.copy(
            rightPanelWidth = clamped,
            toolWindowWidths = updatedWidths,
            toolWindowWidthRatios = updatedRatios,
            propertySidebarWidth = updatedWidths[UIStudioToolWindow.PROPERTY] ?: state.propertySidebarWidth,
            aiChatSidebarWidth = updatedWidths[UIStudioToolWindow.AI_CHAT] ?: state.aiChatSidebarWidth
        )
    }

    /**
     * 切换右侧边栏分页 Tab（属性 / AI 助手），同步激活对应的工具窗口。
     */
    fun selectRightTab(tab: UIStudioRightTab) {
        val tool = when (tab) {
            UIStudioRightTab.PROPERTY -> UIStudioToolWindow.PROPERTY
            UIStudioRightTab.AI_CHAT -> UIStudioToolWindow.AI_CHAT
        }
        activateToolWindow(tool)
    }

    /**
     * 展开 / 折叠右侧边栏。
     */
    fun toggleRightSidebar() {
        toggleSidebar(ToolWindowSide.RIGHT)
    }

    /**
     * 显式设置右侧边栏可见性。
     */
    fun setRightSidebarVisible(visible: Boolean) {
        setSidebarVisible(ToolWindowSide.RIGHT, visible)
    }

    fun updateViewsPanelHeightRatio(ratio: Float) {
        val clamped = ratio.coerceIn(0.1f, 0.9f)
        state = state.copy(
            viewsPanelHeightRatio = clamped,
            toolWindowLayout = state.toolWindowLayout.copy(leftTopHeightRatio = clamped)
        )
    }

    /**
     * 更新指定侧边栏上下分区的高度比例（仅更新内存，拖拽结束时配合 saveWorkspaceLayout 落盘）。
     */
    fun updateToolWindowTopHeightRatio(side: ToolWindowSide, ratio: Float) {
        val clamped = ratio.coerceIn(0.1f, 0.9f)
        val layout = state.toolWindowLayout
        val updated = when (side) {
            ToolWindowSide.LEFT -> layout.copy(leftTopHeightRatio = clamped)
            ToolWindowSide.RIGHT -> layout.copy(rightTopHeightRatio = clamped)
        }
        state = state.copy(
            viewsPanelHeightRatio = updated.leftTopHeightRatio,
            propertyPanelHeightRatio = updated.rightTopHeightRatio,
            toolWindowLayout = updated
        )
    }

    /**
     * 更新左侧一体化三段式面板（视图 / 图层 / 预览）的高度权重分配。
     */
    fun updateLeftThreePanelWeights(
        viewsWeight: Float,
        hierarchyWeight: Float,
        previewWeight: Float
    ) {
        val v = viewsWeight.coerceIn(0.1f, 0.8f)
        val h = hierarchyWeight.coerceIn(0.1f, 0.8f)
        val p = previewWeight.coerceIn(0.1f, 0.8f)
        val sum = (v + h + p).coerceAtLeast(0.3f)
        state = state.copy(
            toolWindowLayout = state.toolWindowLayout.copy(
                leftViewsHeightWeight = v / sum,
                leftHierarchyHeightWeight = h / sum,
                leftPreviewHeightWeight = p / sum
            )
        )
    }

    /**
     * 点击工具条图标：
     * - 左侧一体化三段工具（视图 / 图层 / 预览）：独立切换各自展开/隐藏状态；
     * - 右侧工具（属性 / AI 助手）：在所属分区中激活或折叠。
     */
    fun toggleToolWindow(tool: UIStudioToolWindow) {
        val layout = state.toolWindowLayout
        if (tool == UIStudioToolWindow.VIEWS || tool == UIStudioToolWindow.HIERARCHY || tool == UIStudioToolWindow.PREVIEW) {
            val nextVisible = !layout.isLeftToolVisible(tool)
            commitToolWindowLayout(layout.withLeftToolVisible(tool, nextVisible))
            return
        }
        if (tool == UIStudioToolWindow.ASSETS) {
            commitToolWindowLayout(layout.withLeftToolVisible(UIStudioToolWindow.VIEWS, true))
            return
        }
        val loc = layout.locate(tool) ?: return
        val (side, slot) = loc
        val isCurrentlyActive = layout.activeFor(side, slot) == tool
        val nextActive = if (isCurrentlyActive) null else tool
        val updated = applyActiveToSlot(layout, side, slot, nextActive)
        commitToolWindowLayout(updated)
    }

    /**
     * 确保指定工具窗口处于展开激活状态（用于业务联动跳转，如打开页面激活图层树、点击视图项自动打开预览）。
     */
    fun activateToolWindow(tool: UIStudioToolWindow) {
        val layout = state.toolWindowLayout
        if (tool == UIStudioToolWindow.VIEWS || tool == UIStudioToolWindow.HIERARCHY || tool == UIStudioToolWindow.PREVIEW) {
            if (layout.isLeftToolVisible(tool)) return
            commitToolWindowLayout(layout.withLeftToolVisible(tool, true))
            return
        }
        if (tool == UIStudioToolWindow.ASSETS) {
            if (!layout.isLeftToolVisible(UIStudioToolWindow.VIEWS)) {
                commitToolWindowLayout(layout.withLeftToolVisible(UIStudioToolWindow.VIEWS, true))
            }
            return
        }
        val loc = layout.locate(tool) ?: return
        val (side, slot) = loc
        if (layout.activeFor(side, slot) == tool) return
        val updated = applyActiveToSlot(layout, side, slot, tool)
        commitToolWindowLayout(updated)
    }

    /**
     * 点击视图层条目时联动：若左侧预览面板当前处于关闭状态，则自动打开。
     */
    fun ensureLeftPreviewVisible() {
        val layout = state.toolWindowLayout
        if (layout.isLeftPreviewVisible) return
        commitToolWindowLayout(layout.copy(isLeftPreviewVisible = true))
    }

    /**
     * 收起左侧一体化工具组中的指定子面板（视图 / 图层 / 预览）。
     */
    fun collapseLeftToolPanel(tool: UIStudioToolWindow) {
        val layout = state.toolWindowLayout
        if (!layout.isLeftToolVisible(tool)) return
        commitToolWindowLayout(layout.withLeftToolVisible(tool, false))
    }

    /**
     * 收起指定侧边栏与分区的当前激活面板（标题栏折叠按钮调用）。
     */
    fun collapseToolWindowSlot(side: ToolWindowSide, slot: ToolWindowSlot) {
        val layout = state.toolWindowLayout
        if (layout.activeFor(side, slot) == null) return
        val updated = applyActiveToSlot(layout, side, slot, null)
        commitToolWindowLayout(updated)
    }

    /**
     * 跨栏 / 跨区 / 同区拖拽移动工具窗口图标，并保持其原有展开/关闭状态（关闭态仅移动图标位置，不自动激活）。
     */
    fun moveToolWindow(
        tool: UIStudioToolWindow,
        targetSide: ToolWindowSide,
        targetSlot: ToolWindowSlot,
        insertIndex: Int
    ) {
        val layout = state.toolWindowLayout
        val oldLoc = layout.locate(tool)
        val sameBucket = oldLoc != null && oldLoc.first == targetSide && oldLoc.second == targetSlot
        val wasActive = oldLoc != null && layout.activeFor(oldLoc.first, oldLoc.second) == tool

        val oldList = if (sameBucket) layout.iconsFor(targetSide, targetSlot) else emptyList()
        val oldIndex = if (sameBucket) oldList.indexOf(tool) else -1

        var lt = layout.leftTopIcons.filterNot { it == tool }
        var lb = layout.leftBottomIcons.filterNot { it == tool }
        var rt = layout.rightTopIcons.filterNot { it == tool }
        var rb = layout.rightBottomIcons.filterNot { it == tool }

        val adjustedIndex = if (sameBucket && oldIndex in 0 until insertIndex) {
            insertIndex - 1
        } else {
            insertIndex
        }

        fun insertInto(list: List<UIStudioToolWindow>): List<UIStudioToolWindow> {
            val idx = adjustedIndex.coerceIn(0, list.size)
            return list.toMutableList().apply { add(idx, tool) }
        }

        when (targetSide) {
            ToolWindowSide.LEFT -> if (targetSlot == ToolWindowSlot.TOP) lt = insertInto(lt) else lb = insertInto(lb)
            ToolWindowSide.RIGHT -> if (targetSlot == ToolWindowSlot.TOP) rt = insertInto(rt) else rb = insertInto(rb)
        }

        // 若从原分区移走且原本是原分区的激活项，则清除原分区的激活态
        var activeLT = if (layout.activeLeftTop == tool && !(targetSide == ToolWindowSide.LEFT && targetSlot == ToolWindowSlot.TOP)) null else layout.activeLeftTop
        var activeLB = if (layout.activeLeftBottom == tool && !(targetSide == ToolWindowSide.LEFT && targetSlot == ToolWindowSlot.BOTTOM)) null else layout.activeLeftBottom
        var activeRT = if (layout.activeRightTop == tool && !(targetSide == ToolWindowSide.RIGHT && targetSlot == ToolWindowSlot.TOP)) null else layout.activeRightTop
        var activeRB = if (layout.activeRightBottom == tool && !(targetSide == ToolWindowSide.RIGHT && targetSlot == ToolWindowSlot.BOTTOM)) null else layout.activeRightBottom

        // 仅当被拖动工具窗口原本处于激活状态时，才在新位置保持其激活打开；关闭态仅移动图标
        if (wasActive) {
            when (targetSide) {
                ToolWindowSide.LEFT -> if (targetSlot == ToolWindowSlot.TOP) activeLT = tool else activeLB = tool
                ToolWindowSide.RIGHT -> if (targetSlot == ToolWindowSlot.TOP) activeRT = tool else activeRB = tool
            }
        }

        val updated = layout.copy(
            leftTopIcons = lt,
            leftBottomIcons = lb,
            rightTopIcons = rt,
            rightBottomIcons = rb,
            activeLeftTop = activeLT,
            activeLeftBottom = activeLB,
            activeRightTop = activeRT,
            activeRightBottom = activeRB
        ).normalized()
        commitToolWindowLayout(updated)
    }

    /**
     * 切换指定侧（左/右）边栏的整体展开或收起状态（TopBar 快捷按钮调用）。
     */
    fun toggleSidebar(side: ToolWindowSide) {
        setSidebarVisible(side, !state.toolWindowLayout.isSideExpanded(side))
    }

    /**
     * 显式设置指定侧（左/右）边栏的整体展开或收起状态。
     */
    fun setSidebarVisible(side: ToolWindowSide, visible: Boolean) {
        val layout = state.toolWindowLayout
        val currentlyExpanded = layout.isSideExpanded(side)
        if (currentlyExpanded == visible) return

        val updated = when (side) {
            ToolWindowSide.LEFT -> if (!visible) {
                layout.copy(
                    lastLeftViewsVisible = layout.isLeftViewsVisible,
                    lastLeftHierarchyVisible = layout.isLeftHierarchyVisible,
                    lastLeftPreviewVisible = layout.isLeftPreviewVisible,
                    isLeftViewsVisible = false,
                    isLeftHierarchyVisible = false,
                    isLeftPreviewVisible = false
                )
            } else {
                val anyLast = layout.lastLeftViewsVisible || layout.lastLeftHierarchyVisible || layout.lastLeftPreviewVisible
                layout.copy(
                    isLeftViewsVisible = if (anyLast) layout.lastLeftViewsVisible else true,
                    isLeftHierarchyVisible = if (anyLast) layout.lastLeftHierarchyVisible else true,
                    isLeftPreviewVisible = if (anyLast) layout.lastLeftPreviewVisible else true
                )
            }
            ToolWindowSide.RIGHT -> if (!visible) {
                layout.copy(
                    lastActiveRightTop = layout.activeRightTop,
                    lastActiveRightBottom = layout.activeRightBottom,
                    activeRightTop = null,
                    activeRightBottom = null
                )
            } else {
                var nextRT = layout.lastActiveRightTop?.takeIf { it in layout.rightTopIcons }
                var nextRB = layout.lastActiveRightBottom?.takeIf { it in layout.rightBottomIcons }
                if (nextRT == null && nextRB == null) {
                    nextRT = layout.rightTopIcons.firstOrNull()
                    nextRB = layout.rightBottomIcons.firstOrNull()
                }
                layout.copy(activeRightTop = nextRT, activeRightBottom = nextRB)
            }
        }
        commitToolWindowLayout(updated)
    }

    private fun applyActiveToSlot(
        layout: ToolWindowLayoutState,
        side: ToolWindowSide,
        slot: ToolWindowSlot,
        active: UIStudioToolWindow?
    ): ToolWindowLayoutState = when (side) {
        ToolWindowSide.LEFT -> if (slot == ToolWindowSlot.TOP) {
            layout.copy(activeLeftTop = active)
        } else {
            layout.copy(activeLeftBottom = active)
        }
        ToolWindowSide.RIGHT -> if (slot == ToolWindowSlot.TOP) {
            layout.copy(activeRightTop = active)
        } else {
            layout.copy(activeRightBottom = active)
        }
    }

    private fun calculateClampedWidth(tool: UIStudioToolWindow, ratio: Float, containerWidth: Dp): Dp {
        val minWidth = when (tool) {
            UIStudioToolWindow.PROPERTY -> 220.dp
            UIStudioToolWindow.NOTIFICATIONS -> 240.dp
            UIStudioToolWindow.AI_CHAT -> 320.dp
            else -> 180.dp
        }
        val maxWidth = (containerWidth * 0.65f).coerceAtLeast(minWidth)
        return (containerWidth * ratio).coerceIn(minWidth, maxWidth)
    }

    private fun resolveSideWidth(
        side: ToolWindowSide,
        layout: ToolWindowLayoutState,
        widths: Map<UIStudioToolWindow, Dp>,
        fallback: Dp
    ): Dp {
        if (side == ToolWindowSide.LEFT) {
            val minWidth = 180.dp
            val viewsWidth = widths[UIStudioToolWindow.VIEWS] ?: fallback
            return viewsWidth.coerceAtLeast(minWidth)
        }
        val topTool = layout.activeFor(side, ToolWindowSlot.TOP)
        val bottomTool = layout.activeFor(side, ToolWindowSlot.BOTTOM)
        val minWidth = when {
            topTool == UIStudioToolWindow.AI_CHAT || bottomTool == UIStudioToolWindow.AI_CHAT -> 320.dp
            topTool == UIStudioToolWindow.NOTIFICATIONS || bottomTool == UIStudioToolWindow.NOTIFICATIONS -> 240.dp
            topTool == UIStudioToolWindow.PROPERTY || bottomTool == UIStudioToolWindow.PROPERTY -> 220.dp
            else -> 180.dp
        }
        val candidates = listOfNotNull(topTool, bottomTool).mapNotNull { widths[it] }
        return if (candidates.isEmpty()) {
            fallback.coerceAtLeast(minWidth)
        } else {
            candidates.maxOf { it }.coerceAtLeast(minWidth)
        }
    }

    private fun commitToolWindowLayout(updated: ToolWindowLayoutState) {
        val clean = updated.normalized()
        val activeLeftBottomCompat = when {
            clean.activeLeftBottom == UIStudioToolWindow.HIERARCHY || clean.activeLeftTop == UIStudioToolWindow.HIERARCHY -> UIStudioLeftBottomTab.HIERARCHY
            clean.activeLeftBottom == UIStudioToolWindow.ASSETS || clean.activeLeftTop == UIStudioToolWindow.ASSETS -> UIStudioLeftBottomTab.ASSETS
            else -> state.leftBottomTab
        }
        val activeRightCompat = when {
            clean.activeRightTop == UIStudioToolWindow.AI_CHAT || clean.activeRightBottom == UIStudioToolWindow.AI_CHAT -> UIStudioRightTab.AI_CHAT
            clean.activeRightTop == UIStudioToolWindow.PROPERTY || clean.activeRightBottom == UIStudioToolWindow.PROPERTY -> UIStudioRightTab.PROPERTY
            else -> state.activeRightTab
        }
        val nextLeftWidth = resolveSideWidth(ToolWindowSide.LEFT, clean, state.toolWindowWidths, state.leftPanelWidth)
        val nextRightWidth = resolveSideWidth(ToolWindowSide.RIGHT, clean, state.toolWindowWidths, state.rightPanelWidth)
        state = state.copy(
            toolWindowLayout = clean,
            leftPanelWidth = nextLeftWidth,
            rightPanelWidth = nextRightWidth,
            isAssetPanelVisible = clean.isSideExpanded(ToolWindowSide.LEFT),
            isRightSidebarVisible = clean.isSideExpanded(ToolWindowSide.RIGHT),
            leftBottomTab = activeLeftBottomCompat,
            activeRightTab = activeRightCompat
        )
        saveWorkspaceLayout()
    }

    /**
     * 自动将当前视图的画布居中并自适应填充满工作区视口 (Fit to Viewport)。
     * 支持传入自定义页面/容器宽高（若未传则优先使用当前激活容器的宽高，其次使用主视图页面宽高）。
     */
    fun fitToViewport(
        viewportWidth: Float,
        viewportHeight: Float,
        customWidth: Float? = null,
        customHeight: Float? = null,
        density: Float? = null
    ) {
        AppLogger.d("Viewport", "[自适应视口] 自动缩放居中填充满视口: viewportWidth=$viewportWidth, viewportHeight=$viewportHeight")
        val currentDensity = (density ?: state.density).coerceAtLeast(0.1f)
        val activeContainer = state.activeContainerBlock
        val currentView = state.currentView
        val effectiveWidth = (customWidth ?: activeContainer?.bounds?.width ?: currentView?.width ?: state.canvasWidth)
        val effectiveHeight = (customHeight ?: activeContainer?.bounds?.height ?: currentView?.height ?: state.canvasHeight)
        if (viewportWidth <= 0f || viewportHeight <= 0f || effectiveWidth <= 0f || effectiveHeight <= 0f) return

        val canvasPhysicalW = effectiveWidth * currentDensity
        val canvasPhysicalH = effectiveHeight * currentDensity

        val paddingPx = 64f * currentDensity
        val availW = (viewportWidth - paddingPx).coerceAtLeast(100f)
        val availH = (viewportHeight - paddingPx).coerceAtLeast(100f)

        val scaleX = availW / canvasPhysicalW
        val scaleY = availH / canvasPhysicalH
        val targetScale = minOf(scaleX, scaleY).coerceIn(0.1f, 3.0f)

        val panX = (viewportWidth - canvasPhysicalW * targetScale) / 2f
        val panY = (viewportHeight - canvasPhysicalH * targetScale) / 2f

        state = state.copy(
            scale = targetScale,
            panOffset = Offset(panX, panY),
            isFitToViewport = true
        )
        cacheCurrentViewport()
    }

    /**
     * 更新指定页面的画布参考底色（用于在编辑中直观区隔渲染区域与无限舞台背景）。
     * 该配置会立即异步持久化落盘，无需再标记页面未保存脏状态。
     */
    fun updatePageCanvasBackgroundColor(pageId: String, colorHex: String?, repo: TemplateRepository) {
        val proj = state.project ?: return
        val existingPage = proj.studioPages.find { it.id == pageId } ?: return
        if (existingPage.canvasBackgroundColor == colorHex) return
        val updatedPages = proj.studioPages.map { page ->
            if (page.id == pageId) page.copy(canvasBackgroundColor = colorHex) else page
        }
        val updatedProject = proj.copy(studioPages = updatedPages)
        state = state.copy(project = updatedProject)
        scope.launch(Dispatchers.Default) {
            try {
                repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
            } catch (e: Exception) {
                AppLogger.w("UIStudioViewModel", "保存页面参考背景色失败", e)
            }
        }
    }

    /**
     * 更新右侧属性面板与预览面板的高度比例。
     */
    fun updatePropertyPanelHeightRatio(ratio: Float) {
        state = state.copy(propertyPanelHeightRatio = ratio.coerceIn(0.05f, 0.95f))
    }

    /**
     * 设置素材拖拽悬停至画布的高亮状态。
     */
    fun setCanvasDragHovered(isHovered: Boolean) {
        if (state.isCanvasDragHovered != isHovered) {
            state = state.copy(isCanvasDragHovered = isHovered)
        }
    }

    /**
     * 更新画布在窗口中的绝对物理矩形包围盒。
     */
    fun updateCanvasWindowBounds(bounds: SerialRect?) {
        state = state.copy(canvasWindowBounds = bounds)
    }

    /**
     * 更新素材拖拽悬停时的最近光标绝对坐标。
     */
    fun updateLastDragHoverPos(pos: Offset?) {
        state = state.copy(lastDragHoverPos = pos)
    }

    /**
     * 处理画布视口滚轮/双指缩放手势。
     *
     * @param factor 缩放变化比率（大于 1 放大，小于 1 缩小）
     * @param pivot 缩放聚焦中心点屏幕绝对坐标
     */
    fun onZoom(factor: Float, pivot: Offset) {
        val oldScale = state.scale
        val newScale = (oldScale * factor).coerceIn(0.1f, 5.0f)
        if (oldScale == newScale) return

        // 以光标为锚点的无损缩放偏移补偿计算
        val scaleRatio = newScale / oldScale
        val newPanX = pivot.x - (pivot.x - state.panOffset.x) * scaleRatio
        val newPanY = pivot.y - (pivot.y - state.panOffset.y) * scaleRatio

        state = state.copy(
            scale = newScale,
            panOffset = Offset(newPanX, newPanY),
            isFitToViewport = false
        )
        // 视口缩放仅写入 viewport_cache.json，不标记页面内容脏状态
        cacheCurrentViewport()
    }

    /**
     * 处理画布视口平移拖拽手势。
     *
     * @param delta 平移位移增量向量
     */
    fun onPan(delta: Offset) {
        state = state.copy(
            panOffset = state.panOffset + delta,
            isFitToViewport = false
        )
        // 视口平移仅写入 viewport_cache.json，不标记页面内容脏状态
        cacheCurrentViewport()
    }

    /**
     * 重置画布视口至居中 100% (1.0f) 原寸视野。
     */
    fun resetViewport() {
        AppLogger.d("Viewport", "[重置视口] 视口复位原寸居中: scale=1.0")
        resetZoom()
    }

    /**
     * 切换左侧边栏的展开/折叠显隐状态。
     */
    fun toggleAssetPanel() {
        toggleSidebar(ToolWindowSide.LEFT)
    }
}
