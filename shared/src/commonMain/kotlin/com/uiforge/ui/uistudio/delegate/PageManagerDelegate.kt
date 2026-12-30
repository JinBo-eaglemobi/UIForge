package com.uiforge.ui.uistudio.delegate

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.uiforge.data.TemplateFile
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.getCurrentTimeMillis
import com.uiforge.getPlatform
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIPageExtensionType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.model.ui.UIViewFolder
import com.uiforge.service.studio.NameConflictPolicy
import com.uiforge.service.studio.StudioAssetManagerService
import com.uiforge.ui.uistudio.model.BuiltInTemplateResourceLoader
import com.uiforge.ui.uistudio.model.BuiltInViewPackageType
import com.uiforge.ui.uistudio.model.BuiltInViewTemplates
import com.uiforge.utils.findBlockById
import com.uiforge.utils.bindParents
import com.uiforge.state.ui.ProjectState
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.uistudio.UIStudioLeftBottomTab
import com.uiforge.ui.uistudio.UIStudioState
import com.uiforge.ui.uistudio.UIStudioToolWindow
import com.uiforge.ui.uistudio.model.UIStudioFocusArea
import com.uiforge.ui.uistudio.model.NestingRepairPlan
import com.uiforge.ui.uistudio.model.UIStudioDataErrorType
import com.uiforge.ui.uistudio.model.UIStudioRightTab
import com.uiforge.ui.uistudio.utils.StudioDataDiagnostics
import com.uiforge.ui.uistudio.utils.StudioNestingRepairService
import com.uiforge.utils.AppLogger
import com.uiforge.utils.Toast

/**
 * UI Studio 视图页面域委托 (PageManagerDelegate)。
 *
 * 专职承载视图界面 (Page) 的全生命周期管理：视图标签页的打开/切换/关闭、
 * 视图的新建/克隆/删除、画布尺寸调整、选中状态清空，以及 AI 聊天大弹窗的
 * 打开/停靠侧栏/关闭等交互编排。
 *
 * 跨域协作说明：
 * - 视口缓存与恢复 (cacheCurrentViewport / restoreViewportOrDefault 等) 通过构造
 *   注入 [viewport] (ViewportDelegate) 复用视口域能力；
 * - AI 聊天弹窗开启时需要联动加载 Agent 配置、会话列表与技能体系，这些能力属于
 *   尚未迁移的宿主域 (chatSession / aiConfig)，故以函数引用回调注入，保持逐域
 *   拆分的独立性与可组合性。
 */
class PageManagerDelegate(
    private val getState: () -> UIStudioState,
    private val setState: (UIStudioState) -> Unit,
    private val scope: CoroutineScope,
    private val viewport: ViewportDelegate,
    private val loadProjectAgentConfig: () -> Unit,
    private val loadChatSessions: () -> Unit,
    private val refreshSkills: (Boolean) -> Unit,
    private val startSkillsDirectoryWatcher: () -> Unit,
    private val stopSkillsDirectoryWatcher: () -> Unit,
) {
    /** 桥接属性：与宿主共享同一份 UIStudioState，实现方法体零改动平移 */
    private var state: UIStudioState
        get() = getState()
        set(value) = setState(value)

    /**
     * 选中并激活指定视图界面，同时确保在顶部标签栏中处于打开状态。
     */
    fun selectView(viewId: String) {
        AppLogger.d("PageManager", "[选中视图] 选择视图页面: viewId=$viewId")
        openViewTab(viewId)
    }

    /**
     * 在本地文件资源管理器中定位并高亮指定视图对应的 JSON 页面文件；
     * 若单页文件尚未落盘，则退化为打开其所属页面目录。
     */
    fun revealPageInExplorer(pageId: String) {
        val proj = state.project ?: return
        val repo = TemplateRepository()
        val pageRelPath = repo.getStudioPageRelPath(proj.projectId, pageId)
        val dirRelPath = repo.getStudioPagesDirRelPath(proj.projectId)
        val pageFile = TemplateFile(pageRelPath)
        val dirFile = TemplateFile(dirRelPath)
        scope.launch {
            if (pageFile.exists()) {
                getPlatform().openInFileExplorer(pageFile.getAbsolutePath())
            } else if (dirFile.exists()) {
                getPlatform().openInFileExplorer(dirFile.getAbsolutePath())
            } else {
                Toast.show("页面文件尚未生成: $pageId.json", ToastType.INFO)
            }
        }
    }

    /**
     * 在中间顶部标签栏中打开并激活指定视图界面。
     * 若目标页尚未打开、无未保存脏标记或处于已卸载状态，则从磁盘异步重载最新内容。
     */
    fun openViewTab(viewId: String, repo: TemplateRepository = TemplateRepository()) {
        AppLogger.d("PageManager", "[打开视图标签] 打开页面标签页: viewId=$viewId")
        viewport.cacheCurrentViewport()
        val proj = state.project
        val page = proj?.studioPages?.find { it.id == viewId }
        // 若页面已不存在，仅当它仍处于已打开的失效标签列表中时允许切换查看「已被删除」提示态
        if (page == null && !state.openViewIds.contains(viewId)) return
        val shouldReloadFromDisk = page != null && (
            !state.openViewIds.contains(viewId) ||
                !state.dirtyPageIds.contains(viewId) ||
                state.unloadedPageIds.contains(viewId)
        )
        val currentOpen = state.openViewIds
        val updatedOpen = if (currentOpen.contains(viewId)) currentOpen else currentOpen + viewId
        state = state.copy(
            openViewIds = updatedOpen,
            currentViewId = viewId,
            selectedViewIds = setOf(viewId),
            lastSelectedViewId = viewId,
            canvasWidth = page?.width ?: state.canvasWidth,
            canvasHeight = page?.height ?: state.canvasHeight,
            activeContainerId = null,
            selectedBlockId = null,
            isTransformMode = false,
            selectedAssetHash = null,
            unloadedPageIds = state.unloadedPageIds - viewId,
            leftBottomTab = UIStudioLeftBottomTab.HIERARCHY,
            toolWindowLayout = state.toolWindowLayout.withActivated(UIStudioToolWindow.HIERARCHY)
        )
        if (page != null) {
            viewport.restoreViewportOrDefault(viewId)
        }
        viewport.saveWorkspaceLayout()

        if (shouldReloadFromDisk && proj != null) {
            scope.launch {
                val freshPage = repo.loadStudioPage(proj.projectId, viewId)
                if (freshPage != null) {
                    val latestProj = state.project ?: return@launch
                    val updatedPages = latestProj.studioPages.map {
                        if (it.id == viewId) freshPage.copy(folderId = it.folderId) else it
                    }
                    val isCurrent = state.currentViewId == viewId
                    state = state.copy(
                        project = latestProj.copy(studioPages = updatedPages),
                        unloadedPageIds = state.unloadedPageIds - viewId,
                        canvasWidth = if (isCurrent) freshPage.width else state.canvasWidth,
                        canvasHeight = if (isCurrent) freshPage.height else state.canvasHeight
                    )
                    if (isCurrent) {
                        viewport.restoreViewportOrDefault(viewId)
                    }
                }
            }
        }
    }

    /**
     * 选中并激活指定页面视图标签。
     */
    fun selectViewTab(viewId: String) {
        viewport.cacheCurrentViewport()
        selectView(viewId)
        state = state.copy(
            isEmbeddedPreviewTabActive = false,
            activeContainerId = null,
            selectedViewIds = setOf(viewId),
            lastSelectedViewId = viewId,
            leftBottomTab = UIStudioLeftBottomTab.HIERARCHY,
            toolWindowLayout = state.toolWindowLayout.withActivated(UIStudioToolWindow.HIERARCHY)
        )
        viewport.restoreViewportOrDefault(viewId)
        viewport.saveWorkspaceLayout()
    }

    /**
     * 架构原则：严禁程序自动隐式切割生成新页面。
     * 页面的生命周期完全由用户显式新建或由 AI 明确调用 REPLACE_PAGE 规划，底层保持数据原生态。
     */
    fun healStudioPagesAndComponents(proj: ProjectState): ProjectState {
        return proj
    }

    /**
     * 打开复合组件或列表组件引用的独立视图页面标签页。
     * 【架构铁律】：能用顶部 Tab 打开的只能是绑定了独立页面 (targetPageId 非空，或 LIST 组件配置了有效的 defaultItem 子项单页) 的组件！
     * 普通非独立页面的内联容器绝对禁止打开为 Tab。
     */
    fun openContainerTab(containerId: String) {
        val proj = state.project ?: return
        val currentView = state.currentView
        val targetBlock = currentView?.blocks?.findBlockById(containerId) as? UIStudioBlock
        val targetPageId = if (targetBlock != null) {
            targetBlock.targetPageId?.takeIf { it.isNotBlank() }
                ?: if (targetBlock.type == UIBlockType.LIST) {
                    (targetBlock.properties as? BlockProperties.ListProperties)?.defaultItem?.takeIf { it.isNotBlank() }
                } else null
        } else {
            containerId.takeIf { id -> proj.studioPages.any { it.id == id } }
        } ?: return

        val matchedPage = proj.studioPages.find { it.id == targetPageId } ?: return
        openViewTab(matchedPage.id)
        Toast.show("已打开独立页面视图: ${matchedPage.id}", ToastType.INFO)
    }

    /**
     * 关闭指定父容器的编辑标签页。
     */
    fun closeContainerTab(containerId: String) {
        val currentTabs = state.openContainerTabs
        if (!currentTabs.contains(containerId)) return
        val updatedTabs = currentTabs.filter { it != containerId }
        val newActiveId = if (state.activeContainerId == containerId) {
            updatedTabs.lastOrNull()
        } else {
            state.activeContainerId
        }
        state = state.copy(
            openContainerTabs = updatedTabs,
            activeContainerId = newActiveId
        )
        val targetKey = newActiveId ?: state.currentViewId
        if (targetKey != null) {
            viewport.restoreViewportOrDefault(targetKey)
        } else {
            viewport.resetZoom()
        }
    }

    /**
     * 切换选中指定父容器编辑标签页。
     */
    fun selectContainerTab(containerId: String) {
        viewport.cacheCurrentViewport()
        state = state.copy(
            activeContainerId = containerId,
            selectedBlockId = containerId,
            isTransformMode = false,
            leftBottomTab = UIStudioLeftBottomTab.HIERARCHY,
            toolWindowLayout = state.toolWindowLayout.withActivated(UIStudioToolWindow.HIERARCHY)
        )
        viewport.restoreViewportOrDefault(containerId)
    }

    /**
     * 释放目标视图标签占用的内存（清空图元、控制器与过渡列表），并将其从打开标签、脏标记与视口缓存中移除。
     */
    private fun releasePagesMemoryAndClose(targetIds: Set<String>) {
        if (targetIds.isEmpty()) {
            state = state.copy(pendingCloseViewIds = emptyList())
            return
        }
        val discardedDirtyIds = targetIds.filter { it in state.dirtyPageIds }.toSet()
        val proj = state.project
        val updatedProject = proj?.copy(
            studioPages = proj.studioPages.map { page ->
                if (page.id in discardedDirtyIds) {
                    page.copy(
                        blocks = emptyList(),
                        controllers = emptyList(),
                        transitions = emptyList()
                    )
                } else {
                    page
                }
            }
        )
        val currentOpen = state.openViewIds
        val updatedOpen = currentOpen.filterNot { it in targetIds }
        val isCurrentClosed = state.currentViewId != null && state.currentViewId in targetIds
        val nextViewId = if (isCurrentClosed) {
            if (updatedOpen.isNotEmpty()) {
                val idx = currentOpen.indexOf(state.currentViewId)
                val beforeCandidate = currentOpen.take(idx).lastOrNull { it !in targetIds }
                beforeCandidate ?: updatedOpen.firstOrNull()
            } else {
                null
            }
        } else {
            state.currentViewId
        }
        val nextPage = updatedProject?.studioPages?.find { it.id == nextViewId }
        val isAllClosed = updatedOpen.isEmpty()

        state = state.copy(
            project = updatedProject,
            unloadedPageIds = state.unloadedPageIds + discardedDirtyIds,
            dirtyPageIds = state.dirtyPageIds - targetIds,
            pendingCloseViewIds = emptyList(),
            openViewIds = updatedOpen,
            viewViewportCache = state.viewViewportCache - targetIds,
            currentViewId = nextViewId,
            canvasWidth = nextPage?.width ?: state.canvasWidth,
            canvasHeight = nextPage?.height ?: state.canvasHeight,
            openContainerTabs = if (isCurrentClosed || isAllClosed) emptyList() else state.openContainerTabs,
            activeContainerId = if (isCurrentClosed || isAllClosed) null else state.activeContainerId,
            selectedBlockId = if (isCurrentClosed || isAllClosed) null else state.selectedBlockId,
            selectedAssetHash = if (isAllClosed) null else state.selectedAssetHash,
            undoStack = if (isAllClosed) emptyList() else state.undoStack,
            redoStack = if (isAllClosed) emptyList() else state.redoStack,
            leftBottomTab = if (isCurrentClosed && nextViewId != null) UIStudioLeftBottomTab.HIERARCHY else state.leftBottomTab
        )
        viewport.saveWorkspaceLayout()
        if (nextViewId != null && isCurrentClosed) {
            viewport.restoreViewportOrDefault(nextViewId)
        }

        if (proj != null && discardedDirtyIds.isNotEmpty()) {
            val projectId = proj.projectId
            scope.launch {
                val repo = TemplateRepository()
                for (id in discardedDirtyIds) {
                    val cleanPage = repo.loadStudioPage(projectId, id) ?: continue
                    val currentProj = state.project ?: continue
                    if (currentProj.projectId == projectId &&
                        id in state.unloadedPageIds &&
                        id !in state.dirtyPageIds
                    ) {
                        state = state.copy(
                            project = currentProj.copy(
                                studioPages = currentProj.studioPages.map { page ->
                                    if (page.id == id) cleanPage.copy(folderId = page.folderId) else page
                                }
                            ),
                            unloadedPageIds = state.unloadedPageIds - id
                        )
                    }
                }
            }
        }
    }

    /**
     * 关闭指定视图的标签页；若该页面存在未保存修改则触发拦截弹窗。
     */
    fun closeViewTab(viewId: String) {
        AppLogger.d("PageManager", "[关闭视图标签] 关闭页面标签页: viewId=$viewId")
        if (!state.openViewIds.contains(viewId)) return
        if (viewId in state.dirtyPageIds) {
            state = state.copy(pendingCloseViewIds = listOf(viewId))
            return
        }
        releasePagesMemoryAndClose(setOf(viewId))
    }

    /**
     * 一键关闭中间顶部所有打开的视图标签页，若存在未保存脏页则先弹窗拦截。
     */
    fun closeAllViewTabs() {
        val targets = state.openViewIds
        if (targets.isEmpty()) return
        if (targets.any { it in state.dirtyPageIds }) {
            state = state.copy(pendingCloseViewIds = targets)
            return
        }
        releasePagesMemoryAndClose(targets.toSet())
        Toast.show("已关闭所有视图标签", ToastType.INFO)
    }

    /**
     * 关闭除指定视图之外的其他所有视图标签页，若存在未保存脏页则先弹窗拦截。
     */
    fun closeOtherViewTabs(viewId: String) {
        if (!state.openViewIds.contains(viewId)) return
        val targets = state.openViewIds.filter { it != viewId }
        if (targets.isEmpty()) return
        if (targets.any { it in state.dirtyPageIds }) {
            state = state.copy(pendingCloseViewIds = targets)
            return
        }
        releasePagesMemoryAndClose(targets.toSet())
        Toast.show("已关闭其他视图标签", ToastType.INFO)
    }

    /**
     * 确认保存待关闭标签中的脏页面，并在落盘完成后释放内存并关闭全部待关闭标签。
     */
    fun confirmSaveAndClosePendingPages(repo: TemplateRepository = TemplateRepository()) {
        val pendingIds = state.pendingCloseViewIds
        if (pendingIds.isEmpty()) return
        val proj = state.project
        val dirtyPages = if (proj != null) {
            pendingIds
                .filter { it in state.dirtyPageIds }
                .mapNotNull { id -> proj.studioPages.find { it.id == id } }
        } else {
            emptyList()
        }
        scope.launch {
            if (proj != null) {
                for (page in dirtyPages) {
                    repo.saveStudioPage(proj.projectId, page)
                }
            }
            releasePagesMemoryAndClose(pendingIds.toSet())
        }
    }

    /**
     * 确认放弃未保存修改，直接释放内存并关闭全部待关闭标签。
     */
    fun confirmDiscardAndClosePendingPages() {
        val pendingIds = state.pendingCloseViewIds
        if (pendingIds.isEmpty()) return
        releasePagesMemoryAndClose(pendingIds.toSet())
    }

    /**
     * 取消关闭待关闭标签弹窗。
     */
    fun cancelClosePendingPages() {
        state = state.copy(pendingCloseViewIds = emptyList())
    }

    /**
     * 切换左侧边栏下半部分的工作区 Tab (素材库 / 图层层级)。
     */
    fun switchLeftBottomTab(tab: UIStudioLeftBottomTab) {
        val tool = when (tab) {
            UIStudioLeftBottomTab.ASSETS -> UIStudioToolWindow.ASSETS
            UIStudioLeftBottomTab.HIERARCHY -> UIStudioToolWindow.HIERARCHY
        }
        state = state.copy(leftBottomTab = tab)
        viewport.activateToolWindow(tool)
    }

    /**
     * 动态修改指定视图界面的画布宽高尺寸并持久化。
     */
    fun updatePageDimensions(viewId: String, newWidth: Float, newHeight: Float, repo: TemplateRepository) {
        val proj = state.project ?: return
        val targetPage = proj.studioPages.find { it.id == viewId } ?: return
        val clampedW = newWidth.coerceIn(100f, 10000f)
        val clampedH = newHeight.coerceIn(100f, 10000f)
        if (kotlin.math.abs(targetPage.width - clampedW) < 1e-4f &&
            kotlin.math.abs(targetPage.height - clampedH) < 1e-4f
        ) return
        val updatedPage = targetPage.copy(width = clampedW, height = clampedH)
        val updatedPages = proj.studioPages.map { if (it.id == viewId) updatedPage else it }
        val updatedProject = proj.copy(studioPages = updatedPages)
        state = state.copy(
            project = updatedProject,
            canvasWidth = if (state.currentViewId == viewId) clampedW else state.canvasWidth,
            canvasHeight = if (state.currentViewId == viewId) clampedH else state.canvasHeight,
            dirtyPageIds = state.dirtyPageIds + viewId
        )
    }

    /**
     * 更新指定视图界面的扩展组件类型（默认 PANEL，即界面展示的「(无)」）并标脏。
     */
    fun updatePageExtensionType(viewId: String, extensionType: UIPageExtensionType) {
        val proj = state.project ?: return
        val targetPage = proj.studioPages.find { it.id == viewId } ?: return
        if (targetPage.extensionType == extensionType) return
        val updatedPage = targetPage.copy(extensionType = extensionType)
        val updatedPages = proj.studioPages.map { if (it.id == viewId) updatedPage else it }
        state = state.copy(
            project = proj.copy(studioPages = updatedPages),
            dirtyPageIds = state.dirtyPageIds + viewId
        )
    }

    /**
     * 将指定诊断警告类型加入目标页面的屏蔽列表并立即标记为待保存（持久化至 pages/{id}.json）。
     * 屏蔽后，针对该页面的该类型检查将被画布横幅与 diagnose_view_data 全部忽略。
     */
    fun ignoreDiagnosticTypeForPage(pageId: String, errorType: UIStudioDataErrorType) {
        val proj = state.project ?: return
        val targetPage = proj.studioPages.find { it.id == pageId } ?: return
        if (errorType.name in targetPage.ignoredDiagnosticTypes) return
        val updatedPage = targetPage.copy(
            ignoredDiagnosticTypes = targetPage.ignoredDiagnosticTypes + errorType.name
        )
        val updatedPages = proj.studioPages.map { if (it.id == pageId) updatedPage else it }
        state = state.copy(
            project = proj.copy(studioPages = updatedPages),
            dirtyPageIds = state.dirtyPageIds + pageId
        )
        Toast.show("已屏蔽视图「$pageId」的此类警告检查", ToastType.INFO)
    }

    /**
     * 清空当前所有选中状态（组件与素材均重置），联动恢复页面主视图属性面板。
     */
    fun clearSelection() {
        if (state.selectedBlockId != null || state.selectedAssetHash != null || state.isTransformMode) {
            state = state.copy(
                selectedBlockId = null,
                isTransformMode = false,
                selectedAssetHash = null
            )
        }
    }

    /**
     * 新建一个视图界面（Page）。
     */
    fun createView(name: String, width: Float, height: Float, repo: TemplateRepository) {
        AppLogger.d("PageManager", "[新建视图] 创建新视图页面: name=$name, width=$width, height=$height")
        val proj = state.project ?: return
        val normalizedId = name.trim().replace('\\', '/').trim('/')
        val viewId = normalizedId.ifBlank { "View_${proj.studioPages.size + 1}" }
        if (proj.studioPages.any { it.id.equals(viewId, ignoreCase = true) }) {
            Toast.show("视图名称 \"$viewId\" 已存在", ToastType.ERROR)
            return
        }
        val mergedFolders = proj.studioViewFolders.toMutableList()
        val relDir = if (viewId.contains('/')) viewId.substringBeforeLast('/') else ""
        val resolvedFolderId = if (relDir.isNotEmpty()) {
            var parentId: String? = null
            var pathSoFar = ""
            for (seg in relDir.split('/').filter { it.isNotBlank() }) {
                pathSoFar = if (pathSoFar.isEmpty()) seg else "$pathSoFar/$seg"
                val existing = mergedFolders.firstOrNull {
                    it.parentId == parentId && it.name.equals(seg, ignoreCase = true)
                }
                if (existing != null) {
                    parentId = existing.id
                } else {
                    val created = UIViewFolder(
                        id = "vf_disk_${pathSoFar.replace('/', '_')}",
                        name = seg,
                        parentId = parentId
                    )
                    mergedFolders.add(created)
                    parentId = created.id
                }
            }
            parentId
        } else null
        val newPage = UIStudioPage(
            id = viewId,
            width = width,
            height = height,
            folderId = resolvedFolderId,
            blocks = emptyList()
        )
        val updatedPages = proj.studioPages + newPage
        val updatedProject = proj.copy(
            studioViewFolders = mergedFolders,
            studioPages = updatedPages
        )
        val updatedOpen = state.openViewIds + newPage.id
        state = state.copy(
            project = updatedProject,
            currentViewId = newPage.id,
            openViewIds = updatedOpen,
            canvasWidth = width,
            canvasHeight = height,
            selectedBlockId = null,
            isNewViewDialogVisible = false,
            newViewDialogInitialName = "",
            leftBottomTab = UIStudioLeftBottomTab.HIERARCHY,
            toolWindowLayout = state.toolWindowLayout.withActivated(UIStudioToolWindow.HIERARCHY)
        )
        scope.launch {
            repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
        }
        viewport.saveWorkspaceLayout()
        Toast.show("成功创建视图: $viewId", ToastType.SUCCESS)
    }

    /**
     * 复制并克隆指定视图界面 (含全部图元深度复制)。
     */
    fun duplicateView(page: UIStudioPage, repo: TemplateRepository) {
        AppLogger.d("PageManager", "[克隆视图] 复制视图页面: sourcePageId=${page.id}")
        val proj = state.project ?: return
        val newViewId = "${page.id}_副本"
        val timestamp = getCurrentTimeMillis()
        val clonedBlocks = page.blocks.map { block ->
            block.copy(id = "block_${timestamp}_${block.id.takeLast(6)}")
        }
        val duplicatedPage = UIStudioPage(
            id = newViewId,
            width = page.width,
            height = page.height,
            blocks = clonedBlocks
        )
        val updatedPages = proj.studioPages + duplicatedPage
        val updatedProject = proj.copy(studioPages = updatedPages)
        val updatedOpen = state.openViewIds + duplicatedPage.id
        state = state.copy(
            project = updatedProject,
            currentViewId = duplicatedPage.id,
            openViewIds = updatedOpen,
            canvasWidth = duplicatedPage.width,
            canvasHeight = duplicatedPage.height,
            selectedBlockId = null,
            leftBottomTab = UIStudioLeftBottomTab.HIERARCHY,
            toolWindowLayout = state.toolWindowLayout.withActivated(UIStudioToolWindow.HIERARCHY)
        )
        scope.launch {
            repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
        }
        viewport.saveWorkspaceLayout()
        Toast.show("已克隆视图: $newViewId", ToastType.SUCCESS)
    }

    /**
     * 更新当前活跃交互焦点区域，用于精准分发 Delete 等快捷键。
     */
    fun setFocusArea(area: UIStudioFocusArea) {
        if (state.activeFocusArea != area) {
            state = state.copy(activeFocusArea = area)
        }
    }

    /**
     * 删除指定视图界面（支持删空全部视图，删空后画布显示空态引导）。
     */
    fun deleteView(viewId: String, repo: TemplateRepository) {
        val proj = state.project ?: return
        val currentOpen = state.openViewIds
        val updatedPages = proj.studioPages.filterNot { it.id == viewId }
        val updatedOpen = currentOpen.filterNot { it == viewId }
        // 若删除的是当前激活的视图，优先切换至相邻已打开标签页；若已无打开标签则清空 currentViewId
        val nextViewId = if (state.currentViewId == viewId) {
            if (updatedOpen.isNotEmpty()) {
                val idx = currentOpen.indexOf(viewId)
                val nextIdx = (idx - 1).coerceAtLeast(0)
                updatedOpen.getOrNull(nextIdx) ?: updatedOpen.firstOrNull()
            } else {
                null
            }
        } else {
            state.currentViewId
        }
        val nextPage = updatedPages.find { it.id == nextViewId }
        val updatedProject = proj.copy(studioPages = updatedPages)
        val remainingSelected = state.selectedViewIds - viewId
        state = state.copy(
            project = updatedProject,
            openViewIds = updatedOpen,
            currentViewId = nextViewId,
            selectedViewIds = remainingSelected,
            lastSelectedViewId = if (state.lastSelectedViewId == viewId) remainingSelected.lastOrNull() else state.lastSelectedViewId,
            openContainerTabs = emptyList(),
            activeContainerId = null,
            canvasWidth = nextPage?.width ?: state.canvasWidth,
            canvasHeight = nextPage?.height ?: state.canvasHeight,
            selectedBlockId = null,
            deletingView = null,
            leftBottomTab = if (nextViewId != null) UIStudioLeftBottomTab.HIERARCHY else state.leftBottomTab
        )
        if (nextViewId != null) {
            viewport.restoreViewportOrDefault(nextViewId)
        }
        scope.launch {
            repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
        }
        viewport.saveWorkspaceLayout()
        Toast.show("已删除视图", ToastType.INFO)
    }

    /**
     * 请求删除指定视图界面 (唤起二次确认弹窗)。
     */
    fun requestDeleteView(page: UIStudioPage) {
        state = state.copy(deletingView = page)
    }

    /**
     * 取消删除视图确认弹窗。
     */
    fun cancelDeleteView() {
        state = state.copy(deletingView = null)
    }

    /**
     * 确认执行删除当前待删除视图。
     */
    fun confirmDeleteView(repo: TemplateRepository) {
        AppLogger.d("PageManager", "[确认删除视图] 执行删除待删页面: pageId=${state.deletingView?.id}")
        val page = state.deletingView ?: return
        deleteView(page.id, repo)
    }

    /**
     * 辅助解析树形区间内的文件夹 ID 集合与视图 ID 集合。
     */
    private fun resolveTreeRangeKeys(
        targetKey: String,
        visibleTreeKeys: List<String>
    ): Pair<Set<String>, Set<String>> {
        val anchor = state.lastSelectedViewTreeKey
            ?: state.lastSelectedViewId?.let { "page:$it" }
            ?: state.currentViewId?.let { "page:$it" }
        val anchorIdx = if (anchor != null) visibleTreeKeys.indexOf(anchor) else -1
        val targetIdx = visibleTreeKeys.indexOf(targetKey)
        val rangeKeys = if (anchorIdx != -1 && targetIdx != -1) {
            val minIdx = minOf(anchorIdx, targetIdx)
            val maxIdx = maxOf(anchorIdx, targetIdx)
            visibleTreeKeys.subList(minIdx, maxIdx + 1)
        } else {
            listOf(targetKey)
        }
        val folderSet = rangeKeys.filter { it.startsWith("folder:") }.map { it.removePrefix("folder:") }.toSet()
        val pageSet = rangeKeys.filter { it.startsWith("page:") }.map { it.removePrefix("page:") }.toSet()
        return folderSet to pageSet
    }

    /**
     * 支持修饰键的视图多选交互（单击单选、Ctrl/Cmd 追加反选、Shift 区间连选）。
     */
    fun selectViewWithModifiers(
        viewId: String,
        isCtrlOrCmd: Boolean,
        isShift: Boolean,
        visibleTreeKeys: List<String>
    ) {
        val targetKey = "page:$viewId"
        if (!isCtrlOrCmd && !isShift) {
            state = state.copy(
                selectedViewIds = setOf(viewId),
                selectedViewFolderIds = emptySet(),
                lastSelectedViewId = viewId,
                lastSelectedViewTreeKey = targetKey
            )
            return
        }
        if (isCtrlOrCmd && !isShift) {
            val base = state.selectedViewIds
            val updated = if (viewId in base) base - viewId else base + viewId
            state = state.copy(
                selectedViewIds = updated,
                lastSelectedViewId = viewId,
                lastSelectedViewTreeKey = targetKey
            )
            return
        }
        val (rangeFolders, rangePages) = resolveTreeRangeKeys(targetKey, visibleTreeKeys)
        val finalFolders = if (isCtrlOrCmd) state.selectedViewFolderIds + rangeFolders else rangeFolders
        val finalPages = if (isCtrlOrCmd) state.selectedViewIds + rangePages else rangePages
        state = state.copy(
            selectedViewIds = finalPages,
            selectedViewFolderIds = finalFolders,
            lastSelectedViewId = viewId,
            lastSelectedViewTreeKey = targetKey
        )
    }

    /**
     * 支持修饰键的视图文件夹多选交互（单击单选、Ctrl/Cmd 追加反选、Shift 区间连选）。
     */
    fun selectViewFolderWithModifiers(
        folderId: String,
        isCtrlOrCmd: Boolean,
        isShift: Boolean,
        visibleTreeKeys: List<String>
    ) {
        val targetKey = "folder:$folderId"
        if (!isCtrlOrCmd && !isShift) {
            state = state.copy(
                selectedViewIds = emptySet(),
                selectedViewFolderIds = setOf(folderId),
                lastSelectedViewTreeKey = targetKey
            )
            return
        }
        if (isCtrlOrCmd && !isShift) {
            val base = state.selectedViewFolderIds
            val updated = if (folderId in base) base - folderId else base + folderId
            state = state.copy(
                selectedViewFolderIds = updated,
                lastSelectedViewTreeKey = targetKey
            )
            return
        }
        val (rangeFolders, rangePages) = resolveTreeRangeKeys(targetKey, visibleTreeKeys)
        val finalFolders = if (isCtrlOrCmd) state.selectedViewFolderIds + rangeFolders else rangeFolders
        val finalPages = if (isCtrlOrCmd) state.selectedViewIds + rangePages else rangePages
        state = state.copy(
            selectedViewIds = finalPages,
            selectedViewFolderIds = finalFolders,
            lastSelectedViewTreeKey = targetKey
        )
    }

    /**
     * 全选当前可见视图树中的所有项（包含视图与逻辑文件夹）。
     */
    fun selectAllViewTreeItems(visibleTreeKeys: List<String>) {
        val folderIds = visibleTreeKeys.filter { it.startsWith("folder:") }.map { it.removePrefix("folder:") }.toSet()
        val pageIds = visibleTreeKeys.filter { it.startsWith("page:") }.map { it.removePrefix("page:") }.toSet()
        val lastKey = visibleTreeKeys.lastOrNull()
        val lastPageId = if (lastKey?.startsWith("page:") == true) lastKey.removePrefix("page:") else state.lastSelectedViewId
        state = state.copy(
            selectedViewFolderIds = folderIds,
            selectedViewIds = pageIds,
            lastSelectedViewTreeKey = lastKey,
            lastSelectedViewId = lastPageId
        )
    }

    /**
     * 全选当前可见视图列表中的所有视图。
     */
    fun selectAllViews(visibleViewIds: List<String>) {
        state = state.copy(
            selectedViewIds = visibleViewIds.toSet(),
            lastSelectedViewId = visibleViewIds.lastOrNull(),
            lastSelectedViewTreeKey = visibleViewIds.lastOrNull()?.let { "page:$it" }
        )
    }

    /**
     * 清空视图与文件夹多选集合与锚点记录。
     */
    fun clearViewSelection() {
        state = state.copy(
            selectedViewIds = emptySet(),
            selectedViewFolderIds = emptySet(),
            lastSelectedViewId = null,
            lastSelectedViewTreeKey = null
        )
    }

    /**
     * 右键唤起上下文菜单前确保目标视图处于选中集合中（若已在多选集合内则保留原有批量选中）。
     */
    fun ensureViewSelectedForContextMenu(viewId: String) {
        if (viewId !in state.selectedViewIds) {
            state = state.copy(
                selectedViewIds = setOf(viewId),
                selectedViewFolderIds = emptySet(),
                lastSelectedViewId = viewId,
                lastSelectedViewTreeKey = "page:$viewId"
            )
        }
    }

    /**
     * 右键唤起上下文菜单前确保目标文件夹处于选中集合中（若已在多选集合内则保留原有批量选中）。
     */
    fun ensureViewFolderSelectedForContextMenu(folderId: String) {
        if (folderId !in state.selectedViewFolderIds) {
            state = state.copy(
                selectedViewIds = emptySet(),
                selectedViewFolderIds = setOf(folderId),
                lastSelectedViewTreeKey = "folder:$folderId"
            )
        }
    }

    /**
     * 批量在中间顶部标签栏中打开指定视图集合并激活首项。
     */
    fun openViewTabs(viewIds: Collection<String>) {
        val proj = state.project ?: return
        val existingIds = proj.studioPages.map { it.id }.toSet()
        val validIds = viewIds.distinct().filter { it in existingIds }
        if (validIds.isEmpty()) return

        val updatedOpen = state.openViewIds + validIds.filterNot { it in state.openViewIds }
        state = state.copy(openViewIds = updatedOpen)
        openViewTab(validIds.first())
    }

    /**
     * 批量请求删除选中的视图与文件夹（单选时走单项确认流，多选时走批量确认弹窗）。
     */
    fun requestDeleteViewSelection(viewIds: Set<String>, folderIds: Set<String>) {
        val proj = state.project ?: return
        val validViewIds = viewIds.filter { id -> proj.studioPages.any { it.id == id } }
        val validFolderIds = folderIds.filter { id -> proj.studioViewFolders.any { it.id == id } }
        if (validViewIds.isEmpty() && validFolderIds.isEmpty()) return
        if (validViewIds.size == 1 && validFolderIds.isEmpty()) {
            val page = proj.studioPages.find { it.id == validViewIds.first() } ?: return
            requestDeleteView(page)
        } else if (validViewIds.isEmpty() && validFolderIds.size == 1) {
            val folder = proj.studioViewFolders.find { it.id == validFolderIds.first() } ?: return
            requestDeleteViewFolder(folder)
        } else {
            state = state.copy(
                deletingViewIds = validViewIds,
                deletingViewFolderIds = validFolderIds
            )
        }
    }

    /**
     * 批量请求删除选中的视图（单选时走单视图确认流，多选时走批量确认弹窗）。
     */
    fun requestDeleteViews(viewIds: Set<String>) {
        requestDeleteViewSelection(viewIds, emptySet())
    }

    /**
     * 取消批量删除视图确认弹窗。
     */
    fun cancelDeleteViews() {
        state = state.copy(
            deletingViewIds = emptyList(),
            deletingViewFolderIds = emptyList()
        )
    }

    /**
     * 确认批量删除所有待删除视图与待删除文件夹，级联清理所有子文件夹与包含视图，并原子清理标签页与持久化工程数据。
     */
    fun confirmDeleteViewSelection(repo: TemplateRepository) {
        val proj = state.project ?: return
        val targetFolderIds = state.deletingViewFolderIds.toSet()
        val targetDirectViewIds = state.deletingViewIds.toSet()
        if (targetFolderIds.isEmpty() && targetDirectViewIds.isEmpty()) return

        val allFolderIdsToDelete = mutableSetOf<String>()
        for (fid in targetFolderIds) {
            allFolderIdsToDelete.addAll(collectDescendantFolderIds(fid, proj.studioViewFolders))
        }
        val validFolderIds = proj.studioViewFolders.map { it.id }.toSet()
        val deletedFolderPrefixes = allFolderIdsToDelete
            .map { fid -> repo.resolveFolderRelPath(fid, proj.studioViewFolders).replace('\\', '/').trim('/').lowercase() }
            .filter { it.isNotEmpty() }
            .map { "$it/" }
            .toSet()
        val viewsInDeletedFolders = proj.studioPages
            .filter { page ->
                val inDeletedFolder = page.folderId != null && page.folderId in allFolderIdsToDelete
                val isOrphanUnderDeletedPath = page.folderId != null &&
                    page.folderId !in validFolderIds &&
                    deletedFolderPrefixes.any { prefix -> page.id.replace('\\', '/').trim('/').lowercase().startsWith(prefix) }
                inDeletedFolder || isOrphanUnderDeletedPath
            }
            .map { it.id }
            .toSet()
        val allViewIdsToDelete = targetDirectViewIds + viewsInDeletedFolders

        val updatedFolders = proj.studioViewFolders.filterNot { it.id in allFolderIdsToDelete }
        val updatedPages = proj.studioPages.filterNot { it.id in allViewIdsToDelete }
        val currentOpen = state.openViewIds
        val updatedOpen = currentOpen.filterNot { it in allViewIdsToDelete }
        val isCurrentDeleted = state.currentViewId != null && state.currentViewId in allViewIdsToDelete
        val nextViewId = if (isCurrentDeleted) {
            if (updatedOpen.isNotEmpty()) {
                val idx = currentOpen.indexOf(state.currentViewId)
                val beforeCandidate = currentOpen.take(idx).lastOrNull { it !in allViewIdsToDelete }
                beforeCandidate ?: updatedOpen.firstOrNull()
            } else {
                null
            }
        } else {
            state.currentViewId
        }
        val nextPage = updatedPages.find { it.id == nextViewId }
        val updatedProject = proj.copy(
            studioViewFolders = updatedFolders,
            studioPages = updatedPages
        )
        val remainingSelectedViews = state.selectedViewIds - allViewIdsToDelete
        val remainingSelectedFolders = state.selectedViewFolderIds - allFolderIdsToDelete

        state = state.copy(
            project = updatedProject,
            openViewIds = updatedOpen,
            currentViewId = nextViewId,
            selectedViewIds = remainingSelectedViews,
            selectedViewFolderIds = remainingSelectedFolders,
            lastSelectedViewId = if (state.lastSelectedViewId in allViewIdsToDelete) remainingSelectedViews.lastOrNull() else state.lastSelectedViewId,
            lastSelectedViewTreeKey = if (
                state.lastSelectedViewTreeKey?.removePrefix("page:") in allViewIdsToDelete ||
                state.lastSelectedViewTreeKey?.removePrefix("folder:") in allFolderIdsToDelete
            ) null else state.lastSelectedViewTreeKey,
            dirtyPageIds = state.dirtyPageIds - allViewIdsToDelete,
            unloadedPageIds = state.unloadedPageIds - allViewIdsToDelete,
            openContainerTabs = if (isCurrentDeleted) emptyList() else state.openContainerTabs,
            activeContainerId = if (isCurrentDeleted) null else state.activeContainerId,
            canvasWidth = nextPage?.width ?: state.canvasWidth,
            canvasHeight = nextPage?.height ?: state.canvasHeight,
            selectedBlockId = null,
            deletingViewIds = emptyList(),
            deletingViewFolderIds = emptyList(),
            expandedViewFolderIds = state.expandedViewFolderIds - allFolderIdsToDelete,
            leftBottomTab = if (nextViewId != null) UIStudioLeftBottomTab.HIERARCHY else state.leftBottomTab
        )
        if (isCurrentDeleted && nextViewId != null) {
            viewport.restoreViewportOrDefault(nextViewId)
        }
        scope.launch {
            repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
        }
        viewport.saveWorkspaceLayout()
        val msg = buildString {
            append("已删除 ")
            if (allFolderIdsToDelete.isNotEmpty()) append("${allFolderIdsToDelete.size} 个文件夹")
            if (allFolderIdsToDelete.isNotEmpty() && allViewIdsToDelete.isNotEmpty()) append("、")
            if (allViewIdsToDelete.isNotEmpty()) append("${allViewIdsToDelete.size} 个视图")
        }
        Toast.show(msg, ToastType.INFO)
    }

    /**
     * 确认批量删除所有待删除视图并原子清理标签页、多选集与持久化工程数据。
     */
    fun confirmDeleteViews(repo: TemplateRepository) {
        confirmDeleteViewSelection(repo)
    }

    /**
     * 在本地文件资源管理器中打开指定视图文件夹对应的真实物理目录 `pages/{folderRelPath}`。
     */
    fun revealViewFolderInExplorer(folderId: String) {
        val proj = state.project ?: return
        val repo = TemplateRepository()
        val baseDirRelPath = repo.getStudioPagesDirRelPath(proj.projectId)
        val subRelPath = repo.resolveFolderRelPath(folderId.ifBlank { null }, proj.studioViewFolders)
        val targetRelPath = if (subRelPath.isNotEmpty()) "$baseDirRelPath/$subRelPath" else baseDirRelPath
        val targetDirFile = TemplateFile(targetRelPath)
        val baseDirFile = TemplateFile(baseDirRelPath)
        val projectDirFile = TemplateFile(baseDirRelPath.substringBeforeLast("/"))
        scope.launch {
            if (targetDirFile.exists()) {
                getPlatform().openInFileExplorer(targetDirFile.getAbsolutePath())
            } else if (baseDirFile.exists()) {
                getPlatform().openInFileExplorer(baseDirFile.getAbsolutePath())
            } else if (projectDirFile.exists()) {
                getPlatform().openInFileExplorer(projectDirFile.getAbsolutePath())
            } else {
                Toast.show("页面目录尚未生成", ToastType.INFO)
            }
        }
    }

    /**
     * 刷新视图列表：递归扫描磁盘 `pages/` 目录与真实子文件夹结构，双向对齐内存与磁盘。
     * - 自动收录磁盘中新增的 `.json` 页面与子目录；
     * - 自动剔除磁盘中已删除且无未保存脏标记的页面；
     * - 保留内存中尚未落盘的脏页面。
     */
    fun refreshViewsFromDisk(repo: TemplateRepository = TemplateRepository()) {
        AppLogger.d("PageManager", "[刷新磁盘视图] 从磁盘重新同步页面列表: projectId=${state.project?.projectId}")
        val proj = state.project ?: return
        scope.launch {
            val (diskFolders, diskPages) = repo.scanViewsFromDisk(proj.projectId)
            val diskPageMap = diskPages.associateBy { it.id }
            val existingIds = proj.studioPages.map { it.id }.toSet()
            val dirtyIds = state.dirtyPageIds

            val mergedPages = mutableListOf<UIStudioPage>()
            val visitedIds = mutableSetOf<String>()
            var removedCount = 0
            var addedCount = 0

            for (memPage in proj.studioPages) {
                val diskPage = diskPageMap[memPage.id]
                when {
                    memPage.id in dirtyIds -> {
                        mergedPages.add(memPage)
                        visitedIds.add(memPage.id)
                    }
                    diskPage != null -> {
                        mergedPages.add(diskPage)
                        visitedIds.add(memPage.id)
                    }
                    else -> {
                        removedCount++
                    }
                }
            }
            for (diskPage in diskPages) {
                if (visitedIds.add(diskPage.id)) {
                    mergedPages.add(diskPage)
                    if (diskPage.id !in existingIds) {
                        addedCount++
                    }
                }
            }

            val updatedProject = proj.copy(
                studioViewFolders = diskFolders,
                studioPages = mergedPages
            )
            val validIds = mergedPages.map { it.id }.toSet()
            val updatedOpen = state.openViewIds.filter { it in validIds }
            val nextCurrent = if (state.currentViewId != null && state.currentViewId in validIds) {
                state.currentViewId
            } else {
                updatedOpen.firstOrNull() ?: mergedPages.firstOrNull()?.id
            }
            state = state.copy(
                project = updatedProject,
                openViewIds = updatedOpen,
                currentViewId = nextCurrent,
                selectedViewIds = state.selectedViewIds.filter { it in validIds }.toSet()
            )
            Toast.show(
                "已同步视图目录（新增 $addedCount，移除 $removedCount，共 ${mergedPages.size} 个视图）",
                ToastType.SUCCESS
            )
        }
    }

    /**
     * 展开视图树中所有用户视图文件夹（保留当前已有的系统根展开项）。
     */
    fun expandAllViewFolders() {
        val folderIds = state.project?.studioViewFolders.orEmpty().map { it.id }
        state = state.copy(expandedViewFolderIds = state.expandedViewFolderIds + folderIds)
        viewport.saveWorkspaceLayout()
    }

    /**
     * 折叠视图树中所有用户视图文件夹（保留系统根展开态如 `__system_views_folder__`）。
     */
    fun collapseAllViewFolders() {
        val userFolderIds = state.project?.studioViewFolders.orEmpty().map { it.id }.toSet()
        state = state.copy(expandedViewFolderIds = state.expandedViewFolderIds - userFolderIds)
        viewport.saveWorkspaceLayout()
    }

    /**
     * 更新视图搜索框文本。
     */
    fun updateViewSearchQuery(query: String) {
        state = state.copy(viewSearchQuery = query)
    }

    /**
     * 打开新建视图弹窗，可指定预填视图名称或相对路径（如补齐缺失引用视图）。
     */
    fun openNewViewDialog(initialName: String = "") {
        state = state.copy(
            isNewViewDialogVisible = true,
            newViewDialogInitialName = initialName
        )
    }

    /**
     * 关闭新建视图弹窗。
     */
    fun closeNewViewDialog() {
        state = state.copy(
            isNewViewDialogVisible = false,
            newViewDialogInitialName = ""
        )
    }

    /**
     * 打开新建视图逻辑文件夹弹窗。
     */
    fun openNewViewFolderDialog(parentFolderId: String? = null) {
        state = state.copy(
            isNewViewFolderDialogVisible = true,
            targetParentViewFolderId = parentFolderId
        )
    }

    /**
     * 关闭新建视图逻辑文件夹弹窗。
     */
    fun closeNewViewFolderDialog() {
        state = state.copy(
            isNewViewFolderDialogVisible = false,
            targetParentViewFolderId = null
        )
    }

    /**
     * 创建视图逻辑文件夹（支持嵌套子文件夹）。
     */
    fun createViewFolder(name: String, repo: TemplateRepository) {
        AppLogger.d("PageManager", "[新建视图文件夹] 创建逻辑文件夹: name=$name, parentId=${state.targetParentViewFolderId}")
        val proj = state.project ?: return
        val trimmed = name.trim()
        if (trimmed.isBlank()) {
            Toast.show("文件夹名称不能为空", ToastType.ERROR)
            return
        }
        val parentId = state.targetParentViewFolderId
        if (proj.studioViewFolders.any { it.parentId == parentId && it.name.equals(trimmed, ignoreCase = true) }) {
            Toast.show("同级目录下已存在文件夹 \"$trimmed\"", ToastType.ERROR)
            return
        }
        val newFolder = UIViewFolder(
            id = "vf_${getCurrentTimeMillis()}_${proj.studioViewFolders.size + 1}",
            name = trimmed,
            parentId = parentId
        )
        val updatedFolders = proj.studioViewFolders + newFolder
        val updatedProject = proj.copy(studioViewFolders = updatedFolders)
        val updatedExpanded = buildSet {
            addAll(state.expandedViewFolderIds)
            add(newFolder.id)
            if (parentId != null) add(parentId)
        }
        state = state.copy(
            project = updatedProject,
            expandedViewFolderIds = updatedExpanded,
            isNewViewFolderDialogVisible = false,
            targetParentViewFolderId = null
        )
        scope.launch {
            repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
        }
        viewport.saveWorkspaceLayout()
        Toast.show("已创建视图文件夹: $trimmed", ToastType.SUCCESS)
    }

    fun startRenameViewFolder(folder: UIViewFolder) {
        state = state.copy(renamingViewFolder = folder)
    }

    fun cancelRenameViewFolder() {
        state = state.copy(renamingViewFolder = null)
    }

    fun commitRenameViewFolder(folderId: String, newName: String, repo: TemplateRepository) {
        AppLogger.d("PageManager", "[重命名视图文件夹] 提交重命名文件夹: folderId=$folderId, newName=$newName")
        val proj = state.project ?: return
        val trimmed = newName.trim().replace('\\', '/').trim('/')
        val target = proj.studioViewFolders.find { it.id == folderId } ?: return
        if (trimmed.isBlank() || trimmed == target.name) {
            state = state.copy(renamingViewFolder = null)
            return
        }
        if (proj.studioViewFolders.any { it.id != folderId && it.parentId == target.parentId && it.name.equals(trimmed, ignoreCase = true) }) {
            Toast.show("同级目录下已存在文件夹 \"$trimmed\"", ToastType.ERROR)
            return
        }
        val oldPrefix = repo.resolveFolderRelPath(folderId, proj.studioViewFolders)
        val updatedFolders = proj.studioViewFolders.map { if (it.id == folderId) it.copy(name = trimmed) else it }
        val newPrefix = repo.resolveFolderRelPath(folderId, updatedFolders)
        val affectedFolderIds = collectDescendantFolderIds(folderId, updatedFolders)

        val renameMap = mutableMapOf<String, String>()
        val pagesWithNewIds = proj.studioPages.map { page ->
            val inFolder = page.folderId != null && page.folderId in affectedFolderIds
            val newId = if (inFolder && oldPrefix.isNotEmpty() && newPrefix.isNotEmpty()) {
                when {
                    page.id.startsWith("$oldPrefix/") -> "$newPrefix/${page.id.removePrefix("$oldPrefix/")}"
                    !page.id.contains('/') -> "$newPrefix/${page.id}"
                    else -> page.id
                }
            } else {
                page.id
            }
            if (newId != page.id) {
                renameMap[page.id] = newId
            }
            page.copy(id = newId)
        }

        fun rewriteTargets(blocks: List<UIStudioBlock>): List<UIStudioBlock> =
            blocks.map { b ->
                val mappedTarget = b.targetPageId?.let { renameMap[it] ?: it }
                val mappedChildren = if (b.children.isNotEmpty()) rewriteTargets(b.children) else b.children
                b.copy(targetPageId = mappedTarget, children = mappedChildren)
            }

        val updatedPages = if (renameMap.isNotEmpty()) {
            pagesWithNewIds.map { p -> p.copy(blocks = rewriteTargets(p.blocks).bindParents()) }
        } else {
            pagesWithNewIds
        }
        val updatedProject = proj.copy(
            studioViewFolders = updatedFolders,
            studioPages = updatedPages
        )
        state = state.copy(
            project = updatedProject,
            openViewIds = state.openViewIds.map { renameMap[it] ?: it },
            currentViewId = state.currentViewId?.let { renameMap[it] ?: it },
            selectedViewIds = state.selectedViewIds.map { renameMap[it] ?: it }.toSet(),
            lastSelectedViewId = state.lastSelectedViewId?.let { renameMap[it] ?: it },
            dirtyPageIds = state.dirtyPageIds.map { renameMap[it] ?: it }.toSet(),
            unloadedPageIds = state.unloadedPageIds.map { renameMap[it] ?: it }.toSet(),
            renamingViewFolder = null
        )
        scope.launch {
            for ((oldId, newId) in renameMap) {
                val movedPage = updatedPages.find { it.id == newId } ?: continue
                if (newId !in state.unloadedPageIds) {
                    repo.moveStudioPageFile(updatedProject.projectId, oldId, newId, movedPage)
                }
            }
            repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
        }
        Toast.show("已重命名文件夹为: $trimmed", ToastType.SUCCESS)
    }

    fun requestDeleteViewFolder(folder: UIViewFolder) {
        state = state.copy(deletingViewFolder = folder)
    }

    fun cancelDeleteViewFolder() {
        state = state.copy(deletingViewFolder = null)
    }

    /**
     * 递归收集指定文件夹及其所有后代子文件夹的 ID 集合。
     */
    private fun collectDescendantFolderIds(rootFolderId: String, allFolders: List<UIViewFolder>): Set<String> {
        val result = mutableSetOf(rootFolderId)
        val queue = ArrayDeque<String>()
        queue.add(rootFolderId)
        while (queue.isNotEmpty()) {
            val currentId = queue.removeFirst()
            allFolders.filter { it.parentId == currentId }.forEach { child ->
                if (result.add(child.id)) {
                    queue.add(child.id)
                }
            }
        }
        return result
    }

    /**
     * 判断指定文件夹是否具有位于给定集合内的祖先文件夹。
     */
    private fun hasAncestorInSet(folderId: String?, set: Set<String>, allFolders: List<UIViewFolder>): Boolean {
        var cur = folderId
        while (cur != null) {
            if (cur in set) return true
            cur = allFolders.find { it.id == cur }?.parentId
        }
        return false
    }

    /**
     * 级联删除视图文件夹：一并删除该文件夹、所有子文件夹及内部包含的全部视图界面，并同步清理标签页与磁盘页面文件。
     */
    fun confirmDeleteViewFolder(repo: TemplateRepository) {
        AppLogger.d("PageManager", "[确认删除视图文件夹] 级联删除文件夹: folderId=${state.deletingViewFolder?.id}")
        val proj = state.project ?: return
        val target = state.deletingViewFolder ?: return

        val folderIdsToDelete = collectDescendantFolderIds(target.id, proj.studioViewFolders)
        val viewIdsToDelete = proj.studioPages
            .filter { it.folderId != null && folderIdsToDelete.contains(it.folderId) }
            .map { it.id }
            .toSet()

        val updatedFolders = proj.studioViewFolders.filterNot { folderIdsToDelete.contains(it.id) }
        val updatedPages = proj.studioPages.filterNot { viewIdsToDelete.contains(it.id) }
        val currentOpen = state.openViewIds
        val updatedOpen = currentOpen.filterNot { viewIdsToDelete.contains(it) }

        val nextViewId = if (state.currentViewId != null && viewIdsToDelete.contains(state.currentViewId)) {
            if (updatedOpen.isNotEmpty()) {
                val idx = currentOpen.indexOf(state.currentViewId)
                val nextIdx = (idx - 1).coerceAtLeast(0)
                updatedOpen.getOrNull(nextIdx) ?: updatedOpen.firstOrNull()
            } else {
                null
            }
        } else {
            state.currentViewId
        }
        val nextPage = updatedPages.find { it.id == nextViewId }

        val updatedProject = proj.copy(
            studioViewFolders = updatedFolders,
            studioPages = updatedPages
        )
        val isCurrentDeleted = state.currentViewId != null && viewIdsToDelete.contains(state.currentViewId)
        state = state.copy(
            project = updatedProject,
            openViewIds = updatedOpen,
            currentViewId = nextViewId,
            openContainerTabs = if (isCurrentDeleted) emptyList() else state.openContainerTabs,
            activeContainerId = if (isCurrentDeleted) null else state.activeContainerId,
            canvasWidth = nextPage?.width ?: state.canvasWidth,
            canvasHeight = nextPage?.height ?: state.canvasHeight,
            selectedBlockId = if (isCurrentDeleted) null else state.selectedBlockId,
            deletingViewFolder = null,
            expandedViewFolderIds = state.expandedViewFolderIds - folderIdsToDelete
        )
        if (isCurrentDeleted && nextViewId != null) {
            viewport.restoreViewportOrDefault(nextViewId)
        }
        scope.launch {
            repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
        }
        viewport.saveWorkspaceLayout()
        Toast.show("已删除文件夹「${target.name}」及内部 ${viewIdsToDelete.size} 个视图", ToastType.INFO)
    }

    fun toggleViewFolderExpand(folderId: String) {
        val current = state.expandedViewFolderIds
        val updated = if (current.contains(folderId)) current - folderId else current + folderId
        state = state.copy(expandedViewFolderIds = updated)
        viewport.saveWorkspaceLayout()
    }

    fun setHoveredViewFolderId(folderId: String?) {
        if (state.hoveredViewFolderId != folderId) {
            state = state.copy(hoveredViewFolderId = folderId)
        }
    }

    /**
     * 移动视图至指定物理文件夹（targetFolderId 为 null 表示移回根目录），同步更新 `page.id` 与磁盘路径。
     */
    fun moveViewToFolder(viewId: String, targetFolderId: String?, repo: TemplateRepository) {
        AppLogger.d("PageManager", "[移动视图至文件夹] 移动视图路径: viewId=$viewId, targetFolderId=$targetFolderId")
        moveViewsAndFoldersToFolder(setOf(viewId), emptySet(), targetFolderId, repo)
    }

    /**
     * 批量移动多个视图至指定物理文件夹（targetFolderId 为 null 表示移回根目录），同步更新 `page.id` 与磁盘路径。
     */
    fun moveViewsToFolder(viewIds: Set<String>, targetFolderId: String?, repo: TemplateRepository) {
        moveViewsAndFoldersToFolder(viewIds, emptySet(), targetFolderId, repo)
    }

    /**
     * 批量移动视图与文件夹至指定目标文件夹（targetFolderId 为 null 表示移回根目录），
     * 包含防循环嵌套、同级顶层去重、子树视图路径更新、同名冲突检测、图元 targetPageId 级联重写及磁盘文件重命名。
     */
    fun moveViewsAndFoldersToFolder(
        viewIds: Set<String>,
        folderIds: Set<String>,
        targetFolderId: String?,
        repo: TemplateRepository
    ) {
        val proj = state.project ?: return
        if (viewIds.isEmpty() && folderIds.isEmpty()) return

        // 1. 若 folderIds 非空，校验并排除 targetFolderId 自身或后代文件夹（防循环嵌套）
        val (invalidFolderIds, validFolderIds) = if (targetFolderId != null) {
            folderIds.partition { fid ->
                targetFolderId in collectDescendantFolderIds(fid, proj.studioViewFolders)
            }
        } else {
            emptyList<String>() to folderIds.toList()
        }

        val candidatePages = proj.studioPages.filter { it.id in viewIds }
        if (folderIds.isNotEmpty() && invalidFolderIds.isNotEmpty() && validFolderIds.isEmpty() && candidatePages.isEmpty()) {
            if (state.hoveredViewFolderId != null) {
                state = state.copy(hoveredViewFolderId = null)
            }
            Toast.show("不能将文件夹移动到自身或其子文件夹中", ToastType.ERROR)
            return
        }

        // 2. 顶层选中的且 parentId != targetFolderId，排除其父文件夹也在待移动集合中的子文件夹以免重复移动
        val validFolderIdSet = validFolderIds.toSet()
        val topLevelFolderIdsToMove = validFolderIds.filter { fid ->
            val folder = proj.studioViewFolders.find { it.id == fid }
            folder != null && folder.parentId != targetFolderId && !hasAncestorInSet(folder.parentId, validFolderIdSet, proj.studioViewFolders)
        }

        val oldFolderPrefixes = topLevelFolderIdsToMove.associateWith { fid ->
            repo.resolveFolderRelPath(fid, proj.studioViewFolders)
        }
        val updatedFolders = proj.studioViewFolders.map { f ->
            if (f.id in topLevelFolderIdsToMove) f.copy(parentId = targetFolderId) else f
        }
        val newFolderPrefixes = topLevelFolderIdsToMove.associateWith { fid ->
            repo.resolveFolderRelPath(fid, updatedFolders)
        }

        val allMovedDescendantFolderIds = topLevelFolderIdsToMove.flatMap { fid ->
            collectDescendantFolderIds(fid, updatedFolders)
        }.toSet()

        // 3. 计算这些移动文件夹内的所有视图 + 显式选中且不在这些移动文件夹内的 viewIds 的新 folderId 与新 page.id
        val pagesInMovedFolders = proj.studioPages.filter { it.folderId != null && it.folderId in allMovedDescendantFolderIds }
        val explicitPagesToMove = proj.studioPages.filter {
            it.id in viewIds &&
            it.folderId !in allMovedDescendantFolderIds &&
            it.folderId != targetFolderId
        }

        val targetRelDir = repo.resolveFolderRelPath(targetFolderId, updatedFolders)

        val moveCandidates = mutableListOf<Triple<UIStudioPage, String, String?>>()

        for (page in pagesInMovedFolders) {
            val topFid = topLevelFolderIdsToMove.firstOrNull { tfid ->
                page.folderId in collectDescendantFolderIds(tfid, updatedFolders)
            }
            val oldPrefix = topFid?.let { oldFolderPrefixes[it] }.orEmpty()
            val newPrefix = topFid?.let { newFolderPrefixes[it] }.orEmpty()
            val candidateId = if (oldPrefix.isNotEmpty() && newPrefix.isNotEmpty()) {
                when {
                    page.id.startsWith("$oldPrefix/") -> "$newPrefix/${page.id.removePrefix("$oldPrefix/")}"
                    !page.id.contains('/') -> "$newPrefix/${page.id}"
                    else -> page.id
                }
            } else if (newPrefix.isNotEmpty()) {
                when {
                    page.id.startsWith("$oldPrefix/") -> "$newPrefix/${page.id.removePrefix("$oldPrefix/")}"
                    else -> "$newPrefix/${page.displayName}"
                }
            } else {
                if (oldPrefix.isNotEmpty() && page.id.startsWith("$oldPrefix/")) {
                    page.id.removePrefix("$oldPrefix/")
                } else {
                    page.displayName
                }
            }
            moveCandidates.add(Triple(page, candidateId, page.folderId))
        }

        for (page in explicitPagesToMove) {
            val baseName = page.displayName
            val candidateId = if (targetRelDir.isNotEmpty()) "$targetRelDir/$baseName" else baseName
            moveCandidates.add(Triple(page, candidateId, targetFolderId))
        }

        val movingPageIds = moveCandidates.map { it.first.id }.toSet()
        val existingIdsLower = proj.studioPages
            .filterNot { it.id in movingPageIds }
            .map { it.id.lowercase() }
            .toMutableSet()

        val renameMap = mutableMapOf<String, String>()
        val newPageFolderMap = mutableMapOf<String, String?>()
        val skippedNames = mutableListOf<String>()

        for ((page, candidateId, targetFid) in moveCandidates) {
            if (candidateId != page.id && candidateId.lowercase() in existingIdsLower) {
                skippedNames.add(page.displayName)
            } else {
                if (candidateId != page.id) {
                    existingIdsLower.add(candidateId.lowercase())
                    renameMap[page.id] = candidateId
                }
                newPageFolderMap[page.id] = targetFid
            }
        }

        if (topLevelFolderIdsToMove.isEmpty() && renameMap.isEmpty() && explicitPagesToMove.isEmpty()) {
            if (state.hoveredViewFolderId != null) {
                state = state.copy(hoveredViewFolderId = null)
            }
            if (skippedNames.isNotEmpty()) {
                Toast.show("目标目录已存在同名视图: ${skippedNames.joinToString("、")}", ToastType.ERROR)
            } else if (invalidFolderIds.isNotEmpty()) {
                Toast.show("不能将文件夹移动到自身或其子文件夹中", ToastType.ERROR)
            }
            return
        }

        fun rewriteTargets(blocks: List<UIStudioBlock>): List<UIStudioBlock> =
            blocks.map { b ->
                val mappedTarget = b.targetPageId?.let { renameMap[it] ?: it }
                val mappedChildren = if (b.children.isNotEmpty()) rewriteTargets(b.children) else b.children
                b.copy(targetPageId = mappedTarget, children = mappedChildren)
            }

        val movedPairs = mutableListOf<Pair<String, UIStudioPage>>()
        val updatedPages = proj.studioPages.map { page ->
            val newId = renameMap[page.id]
            val newFid = newPageFolderMap[page.id] ?: page.folderId
            val rewrittenBlocks = if (renameMap.isNotEmpty()) rewriteTargets(page.blocks).bindParents() else page.blocks
            if (newId != null || newFid != page.folderId) {
                val finalId = newId ?: page.id
                page.copy(id = finalId, folderId = newFid, blocks = rewrittenBlocks).also {
                    if (newId != null && newId != page.id) {
                        movedPairs.add(page.id to it)
                    }
                }
            } else {
                page.copy(blocks = rewrittenBlocks)
            }
        }
        val updatedProject = proj.copy(studioViewFolders = updatedFolders, studioPages = updatedPages)
        val updatedExpanded = if (targetFolderId != null) {
            state.expandedViewFolderIds + targetFolderId
        } else {
            state.expandedViewFolderIds
        }
        val expandedChanged = updatedExpanded != state.expandedViewFolderIds

        state = state.copy(
            project = updatedProject,
            openViewIds = state.openViewIds.map { renameMap[it] ?: it },
            currentViewId = state.currentViewId?.let { renameMap[it] ?: it },
            selectedViewIds = state.selectedViewIds.map { renameMap[it] ?: it }.toSet(),
            selectedViewFolderIds = state.selectedViewFolderIds,
            lastSelectedViewId = state.lastSelectedViewId?.let { renameMap[it] ?: it },
            lastSelectedViewTreeKey = state.lastSelectedViewTreeKey?.let { key ->
                if (key.startsWith("page:")) {
                    val pid = key.removePrefix("page:")
                    "page:${renameMap[pid] ?: pid}"
                } else {
                    key
                }
            },
            dirtyPageIds = state.dirtyPageIds.map { renameMap[it] ?: it }.toSet(),
            unloadedPageIds = state.unloadedPageIds.map { renameMap[it] ?: it }.toSet(),
            expandedViewFolderIds = updatedExpanded,
            hoveredViewFolderId = null
        )
        if (expandedChanged) {
            viewport.saveWorkspaceLayout()
        }
        scope.launch {
            for ((oldId, movedPage) in movedPairs) {
                repo.moveStudioPageFile(updatedProject.projectId, oldId, movedPage.id, movedPage)
            }
            repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
        }
        val folderName = targetFolderId?.let { id ->
            updatedProject.studioViewFolders.find { it.id == id }?.name
        } ?: "根目录"
        val feedbackText = buildString {
            append("已移动 ")
            if (topLevelFolderIdsToMove.isNotEmpty()) append("${topLevelFolderIdsToMove.size} 个文件夹")
            if (topLevelFolderIdsToMove.isNotEmpty() && (movedPairs.isNotEmpty() || explicitPagesToMove.isNotEmpty())) append("、")
            val totalPageMoves = movedPairs.size + explicitPagesToMove.count { it.id in renameMap || it.folderId != targetFolderId }
            if (totalPageMoves > 0) append("${totalPageMoves} 个视图")
            append("至 $folderName")
            if (skippedNames.isNotEmpty()) {
                append("（同名跳过: ${skippedNames.joinToString("、")}）")
            }
        }
        Toast.show(feedbackText, ToastType.SUCCESS)
    }

    /**
     * 导入内置可编辑视图模板包（init / common / gameCommon）：
     * - 自动创建或复用对应顶级目录及全部子目录（与磁盘 `pages/{packageKey}/...` 1:1 映射）；
     * - 以完整逻辑路径 `page.id` 查重，跨包/跨子目录同名组件天然共存；
     * - 同步通过 StudioAssetManagerService 单一事实源导入模板引用的切片资源。
     */
    fun addBuiltInTemplatePackage(type: BuiltInViewPackageType, repo: TemplateRepository) {
        val proj = state.project ?: return
        val existingRootFolder = proj.studioViewFolders.find {
            it.parentId == null && it.name.equals(type.packageKey, ignoreCase = true)
        }
        val targetFolder = existingRootFolder ?: UIViewFolder(
            id = "vf_builtin_${type.packageKey}_${getCurrentTimeMillis()}",
            name = type.packageKey,
            parentId = null
        )
        val bundle = BuiltInViewTemplates.createBundle(type, targetFolder)
        val mergedFolders = proj.studioViewFolders.toMutableList()
        if (existingRootFolder == null) {
            mergedFolders.add(targetFolder)
        }
        val folderIdRemap = mutableMapOf<String, String>()
        for (subFolder in bundle.folders) {
            val mappedParentId = subFolder.parentId?.let { folderIdRemap[it] ?: it }
            val existingSub = mergedFolders.firstOrNull {
                it.parentId == mappedParentId && it.name.equals(subFolder.name, ignoreCase = true)
            }
            if (existingSub != null) {
                folderIdRemap[subFolder.id] = existingSub.id
            } else {
                val created = subFolder.copy(parentId = mappedParentId)
                mergedFolders.add(created)
                folderIdRemap[subFolder.id] = created.id
            }
        }
        val candidatePages = bundle.pages.map { page ->
            page.copy(folderId = page.folderId?.let { folderIdRemap[it] ?: it })
        }

        val mergedFolderIds = mergedFolders.map { it.id }.toSet()
        val existingByIdLower = proj.studioPages.associateBy { it.id.lowercase() }
        val replacedPagesByIdLower = mutableMapOf<String, UIStudioPage>()
        val addedPages = mutableListOf<UIStudioPage>()
        val skippedIds = mutableListOf<String>()

        for (page in candidatePages) {
            val key = page.id.lowercase()
            val existing = existingByIdLower[key]
            if (existing != null) {
                val isOrphaned = existing.folderId != null && existing.folderId !in mergedFolderIds
                if (isOrphaned) {
                    replacedPagesByIdLower[key] = page
                    addedPages.add(page)
                } else {
                    skippedIds.add(page.id)
                }
            } else {
                addedPages.add(page)
            }
        }

        if (addedPages.isEmpty()) {
            Toast.show("内置模板「${type.packageKey}」中的视图均已存在，未重复添加", ToastType.INFO)
            return
        }

        val updatedExistingPages = proj.studioPages.map { existing ->
            replacedPagesByIdLower[existing.id.lowercase()] ?: existing
        }
        val genuinelyNewPages = addedPages.filter { it.id.lowercase() !in replacedPagesByIdLower }
        val updatedPages = updatedExistingPages + genuinelyNewPages
        val updatedProject = proj.copy(
            studioPages = updatedPages,
            studioViewFolders = mergedFolders
        )
        val firstNew = addedPages.first()
        state = state.copy(
            project = updatedProject,
            expandedViewFolderIds = state.expandedViewFolderIds + targetFolder.id,
            openViewIds = if (state.openViewIds.contains(firstNew.id)) state.openViewIds else state.openViewIds + firstNew.id,
            currentViewId = firstNew.id,
            canvasWidth = firstNew.width,
            canvasHeight = firstNew.height,
            selectedBlockId = null,
            leftBottomTab = UIStudioLeftBottomTab.HIERARCHY,
            toolWindowLayout = state.toolWindowLayout.withActivated(UIStudioToolWindow.HIERARCHY)
        )
        scope.launch {
            BackgroundTaskManager.startTask(
                id = "page_add_template",
                title = "导入内置模板包",
                detail = "正在写入模板「${type.packageKey}」及素材资源...",
                category = BackgroundTaskCategory.SYSTEM,
                progress = 0.1f
            )
            try {
                repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
                val assetBytesMap = BuiltInTemplateResourceLoader.loadAssetBytes(type.packageKey)
                val totalAssets = assetBytesMap.size
                var index = 0
                for ((fileName, bytes) in assetBytesMap) {
                    index++
                    val progress = if (totalAssets > 0) 0.2f + 0.8f * (index.toFloat() / totalAssets.toFloat()) else 0.9f
                    BackgroundTaskManager.updateTask(
                        id = "page_add_template",
                        detail = "正在导入素材 ($index/$totalAssets): $fileName",
                        progress = progress
                    )
                    StudioAssetManagerService.saveImageToLibrary(
                        projectName = updatedProject.projectId,
                        imageBytes = bytes,
                        fileName = fileName,
                        folderPath = type.packageKey,
                        isTransparent = true,
                        autoRemoveBg = false,
                        conflictPolicy = NameConflictPolicy.OVERWRITE,
                        storage = repo.fileStorage,
                        syncActiveWorkspace = true,
                        showToast = false
                    )
                }
                BackgroundTaskManager.completeTask(
                    "page_add_template",
                    "已导入模板「${type.packageKey}」(${addedPages.size} 个视图)"
                )
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask("page_add_template", "已取消")
                throw e
            } catch (e: Exception) {
                BackgroundTaskManager.failTask("page_add_template", e.message ?: "导入内置模板包失败")
                throw e
            }
        }
        viewport.saveWorkspaceLayout()
        val skipTip = if (skippedIds.isNotEmpty()) "（跳过重名: ${skippedIds.joinToString()}）" else ""
        Toast.show("已添加内置模板「${type.packageKey}」共 ${addedPages.size} 个可编辑视图$skipTip", ToastType.SUCCESS)
    }

    /**
     * 获取尚未完全添加进当前项目的内置模板包数量
     */
    fun getRemainingBuiltInPackageCount(): Int {
        val proj = state.project ?: return 0
        val existingIdsLower = proj.studioPages.map { it.id.lowercase() }.toSet()
        val dummyRoot = UIViewFolder(id = "dummy", name = "dummy", parentId = null)
        return BuiltInViewPackageType.entries.count { type ->
            BuiltInViewTemplates.createBundle(type, dummyRoot).pages.any { it.id.lowercase() !in existingIdsLower }
        }
    }

    /**
     * 一键添加全部尚未导入的内置模板包及其全部切片素材
     */
    fun addAllRemainingBuiltInTemplatePackages(repo: TemplateRepository) {
        val proj = state.project ?: return
        val mergedFolders = proj.studioViewFolders.toMutableList()
        val existingIdsLower = proj.studioPages.map { it.id.lowercase() }.toMutableSet()
        val addedPages = mutableListOf<UIStudioPage>()
        val importedPackages = mutableListOf<Pair<BuiltInViewPackageType, Int>>()
        val expandedRootIds = mutableListOf<String>()

        for (type in BuiltInViewPackageType.entries) {
            val existingRootFolder = mergedFolders.find {
                it.parentId == null && it.name.equals(type.packageKey, ignoreCase = true)
            }
            val targetFolder = existingRootFolder ?: UIViewFolder(
                id = "vf_builtin_${type.packageKey}_${getCurrentTimeMillis()}",
                name = type.packageKey,
                parentId = null
            )
            if (existingRootFolder == null) {
                mergedFolders.add(targetFolder)
            }
            val bundle = BuiltInViewTemplates.createBundle(type, targetFolder)
            val folderIdRemap = mutableMapOf<String, String>()
            for (subFolder in bundle.folders) {
                val mappedParentId = subFolder.parentId?.let { folderIdRemap[it] ?: it }
                val existingSub = mergedFolders.firstOrNull {
                    it.parentId == mappedParentId && it.name.equals(subFolder.name, ignoreCase = true)
                }
                if (existingSub != null) {
                    folderIdRemap[subFolder.id] = existingSub.id
                } else {
                    val created = subFolder.copy(parentId = mappedParentId)
                    mergedFolders.add(created)
                    folderIdRemap[subFolder.id] = created.id
                }
            }
            val candidatePages = bundle.pages.map { page ->
                page.copy(folderId = page.folderId?.let { folderIdRemap[it] ?: it })
            }
            var pkgAddedCount = 0
            for (page in candidatePages) {
                val idLower = page.id.lowercase()
                if (!existingIdsLower.contains(idLower)) {
                    existingIdsLower.add(idLower)
                    addedPages.add(page)
                    pkgAddedCount++
                }
            }
            if (pkgAddedCount > 0) {
                importedPackages.add(type to pkgAddedCount)
                expandedRootIds.add(targetFolder.id)
            }
        }

        if (addedPages.isEmpty()) {
            Toast.show("内置模板已全部添加", ToastType.INFO)
            return
        }

        val updatedPages = proj.studioPages + addedPages
        val updatedProject = proj.copy(
            studioPages = updatedPages,
            studioViewFolders = mergedFolders
        )
        val firstNew = addedPages.first()
        state = state.copy(
            project = updatedProject,
            expandedViewFolderIds = state.expandedViewFolderIds + expandedRootIds,
            openViewIds = if (state.openViewIds.contains(firstNew.id)) state.openViewIds else state.openViewIds + firstNew.id,
            currentViewId = firstNew.id,
            canvasWidth = firstNew.width,
            canvasHeight = firstNew.height,
            selectedBlockId = null,
            leftBottomTab = UIStudioLeftBottomTab.HIERARCHY,
            toolWindowLayout = state.toolWindowLayout.withActivated(UIStudioToolWindow.HIERARCHY)
        )

        scope.launch {
            BackgroundTaskManager.startTask(
                id = "page_add_template",
                title = "导入内置模板包",
                detail = "正在写入 ${importedPackages.size} 个模板包及素材资源...",
                category = BackgroundTaskCategory.SYSTEM,
                progress = 0.05f
            )
            try {
                repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
                var processedPackages = 0
                for ((pkgType, _) in importedPackages) {
                    val assetBytesMap = BuiltInTemplateResourceLoader.loadAssetBytes(pkgType.packageKey)
                    val totalAssets = assetBytesMap.size
                    var assetIndex = 0
                    for ((fileName, bytes) in assetBytesMap) {
                        assetIndex++
                        val pkgBaseProgress = 0.1f + 0.9f * (processedPackages.toFloat() / importedPackages.size.toFloat())
                        val pkgProgress = if (totalAssets > 0) {
                            pkgBaseProgress + (0.9f / importedPackages.size.toFloat()) * (assetIndex.toFloat() / totalAssets.toFloat())
                        } else {
                            pkgBaseProgress
                        }
                        BackgroundTaskManager.updateTask(
                            id = "page_add_template",
                            detail = "正在导入「${pkgType.packageKey}」素材 ($assetIndex/$totalAssets): $fileName",
                            progress = pkgProgress.coerceIn(0f, 0.99f)
                        )
                        StudioAssetManagerService.saveImageToLibrary(
                            projectName = updatedProject.projectId,
                            imageBytes = bytes,
                            fileName = fileName,
                            folderPath = pkgType.packageKey,
                            isTransparent = true,
                            autoRemoveBg = false,
                            conflictPolicy = NameConflictPolicy.OVERWRITE,
                            storage = repo.fileStorage,
                            syncActiveWorkspace = true,
                            showToast = false
                        )
                    }
                    processedPackages++
                }
                BackgroundTaskManager.completeTask(
                    "page_add_template",
                    "已导入 ${importedPackages.size} 个模板包（共 ${addedPages.size} 个视图）"
                )
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask("page_add_template", "已取消")
                throw e
            } catch (e: Exception) {
                BackgroundTaskManager.failTask("page_add_template", e.message ?: "导入内置模板包失败")
                throw e
            }
        }
        viewport.saveWorkspaceLayout()
        Toast.show("已添加 ${importedPackages.size} 个模板包，共 ${addedPages.size} 个可编辑视图", ToastType.SUCCESS)
    }

    /**
     * 打开 AI 聊天全景大弹窗，并联动加载 Agent 配置、会话列表与技能体系。
     */
    fun openAiChatDialog() {
        state = state.copy(
            isAiChatDialogVisible = true,
            activeRightTab = UIStudioRightTab.PROPERTY,
            toolWindowLayout = state.toolWindowLayout.withActivated(UIStudioToolWindow.PROPERTY)
        )
        loadProjectAgentConfig()
        loadChatSessions()
        refreshSkills(false)
        startSkillsDirectoryWatcher()
    }

    /**
     * 将全景大弹窗收纳并无缝转换至右侧边栏 AI 助手模式 (单模态互斥切换)
     */
    fun dockAiChatToSidebar() {
        closeAiChatDialog()
        viewport.activateToolWindow(UIStudioToolWindow.AI_CHAT)
    }

    /**
     * 关闭 AI 聊天全景大弹窗，并停止技能目录监视。
     */
    fun closeAiChatDialog() {
        state = state.copy(
            isAiChatDialogVisible = false,
            isSystemInstructionDialogVisible = false,
            isClearingCurrentSession = false,
            pendingLayoutResult = null
        )
        stopSkillsDirectoryWatcher()
    }

    /**
     * 设置当前正在拖拽的视图页面 ID（用于拖放至 List 项目资源或容器）。
     */
    fun setDraggedPageId(id: String?) {
        state = state.copy(
            draggedPageId = id,
            draggedPageIds = if (id != null) setOf(id) else emptySet()
        )
    }

    /**
     * 设置当前正在拖拽的视图页面主 ID 及批量选中的全部视图 ID 集合。
     */
    fun setDraggedPages(primaryPageId: String?, allPageIds: Set<String> = emptySet()) {
        state = state.copy(
            draggedPageId = primaryPageId,
            draggedPageIds = if (primaryPageId == null) {
                emptySet()
            } else if (allPageIds.isNotEmpty()) {
                allPageIds
            } else {
                setOf(primaryPageId)
            }
        )
    }

    /**
     * 发起一键修复内嵌子页面请求：扫描当前工程中所有可自动修复的违规记录，生成预案并弹出确认弹窗。
     */
    fun requestNestingRepair() {
        val proj = state.project ?: return
        val fixableErrors = StudioDataDiagnostics.diagnoseProject(proj)
            .filter { it.errorType == UIStudioDataErrorType.INLINE_PAGE_NESTED }
        if (fixableErrors.isEmpty()) {
            Toast.show("当前工程中未检测到可自动拆分的内嵌子页面", ToastType.INFO)
            return
        }
        state = state.copy(pendingNestingRepair = NestingRepairPlan(errors = fixableErrors))
    }

    /**
     * 取消一键修复确认弹窗。
     */
    fun cancelNestingRepair() {
        state = state.copy(pendingNestingRepair = null)
    }

    /**
     * 确认执行一键修复内嵌子页面：
     * 1. 建立撤销快照（支持 Ctrl+Z 整体回滚）；
     * 2. 调用 StudioNestingRepairService 迭代收敛拆分；
     * 3. 内存状态与画布视口更新并标记 isDirty；
     * 4. 异步保存工程全量数据至本地磁盘（原子持久化）；
     * 5. 弹出成功 Toast 告知新建页面数。
     */
    fun executeNestingRepair(repo: TemplateRepository = TemplateRepository()) {
        if (state.isRepairingNesting) return
        val proj = state.project ?: return
        state = state.copy(isRepairingNesting = true, pendingNestingRepair = null)

        // 撤销快照保护：压入 undoStack
        val snapshot = proj.copy(studioPages = proj.studioPages.map { page ->
            page.copy(blocks = page.blocks.map { it.copy() })
        })
        val undoEntry = com.uiforge.ui.uistudio.UIStudioHistoryEntry(label = "一键修复内嵌子页面", project = snapshot)
        val maxSteps = state.maxHistorySteps.coerceIn(10, 2000)
        val newUndo = (state.undoStack + undoEntry).let { if (it.size > maxSteps) it.drop(it.size - maxSteps) else it }

        val repairResult = StudioNestingRepairService.repairAll(proj)
        val updatedProject = repairResult.repairedProject

        // 自动将新建的页面追加到 openViewIds（方便用户在标签页中直接查阅），保持当前视口不跳
        val newPageIds = repairResult.createdPageIds
        val updatedOpen = state.openViewIds + newPageIds.filterNot { state.openViewIds.contains(it) }

        state = state.copy(
            project = updatedProject,
            openViewIds = updatedOpen,
            undoStack = newUndo,
            redoStack = emptyList(),
            isRepairingNesting = false
        )

        scope.launch {
            BackgroundTaskManager.startTask(
                id = "page_repair_nesting",
                title = "修复嵌套子页面",
                detail = "正在持久化修复后的工程数据（新建 ${newPageIds.size} 个独立页面）...",
                category = BackgroundTaskCategory.SYSTEM,
                progress = 0.6f
            )
            try {
                repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
                Toast.show("修复完成：已自动新建 ${newPageIds.size} 个独立页面，双击组件即可编辑", ToastType.SUCCESS)
                BackgroundTaskManager.completeTask("page_repair_nesting", "修复完成：已新建 ${newPageIds.size} 个独立页面")
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask("page_repair_nesting", "已取消")
                throw e
            } catch (e: Exception) {
                BackgroundTaskManager.failTask("page_repair_nesting", e.message ?: "保存修复结果失败")
                throw e
            }
        }
    }
}
