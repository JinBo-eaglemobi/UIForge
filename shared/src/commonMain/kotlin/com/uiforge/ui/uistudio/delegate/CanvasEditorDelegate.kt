package com.uiforge.ui.uistudio.delegate

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.getCurrentTimeMillis
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.createDefaultPropertiesForType
import com.uiforge.model.ui.DropPosition
import com.uiforge.model.ui.ImageScaleMode
import com.uiforge.model.ui.NinePatchConfig
import com.uiforge.model.ui.SerialRect
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioNestingContract
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.state.ui.ProjectState
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.uistudio.DragRemoveLastChildContext
import com.uiforge.ui.uistudio.UIStudioHistoryEntry
import com.uiforge.ui.uistudio.UIStudioState
import com.uiforge.ui.uistudio.model.TypeSwitchCacheKey
import com.uiforge.ui.uistudio.model.TypeSwitchSnapshot
import com.uiforge.utils.AppLogger
import com.uiforge.utils.Toast
import com.uiforge.utils.bindParents
import com.uiforge.utils.calculateBlockAbsoluteBounds
import com.uiforge.utils.findBlockById
import com.uiforge.utils.findParentBlockId
import com.uiforge.utils.updateBlockInList
import kotlin.random.Random

/**
 * 画布编辑领域委托：承载图元树递归工具（internal 供视口域注入复用）、
 * 图元选择与层级门禁纠偏、锁定/可见性/成组、撤销重做历史快照栈、
 * 剪贴板（复制/剪切/粘贴/克隆/微调）、图元几何变换与层级重排（置顶置底/上下移层）、
 * 父容器嵌套移动（含末子组件移出确认与容器解散）与图元重命名等画布核心编辑操作。
 */
class CanvasEditorDelegate(
    private val getState: () -> UIStudioState,
    private val setState: (UIStudioState) -> Unit,
    private val scope: CoroutineScope,
) {
    /** 状态桥接属性：使平移方法体内 `state = state.copy(...)` 零改动生效 */
    private var state: UIStudioState
        get() = getState()
        set(value) = setState(value)

    /**
     * 未保存前的组件类型切换快照缓存：
     * 只要未执行显式保存，在各类型之间来回切换时均无损保留原始类型与历史属性数据；
     * 仅在保存落盘或切换工程后清空。
     */
    private val unsavedTypeCache = mutableMapOf<TypeSwitchCacheKey, TypeSwitchSnapshot>()

    // ====== 历史事务基线状态（用于高频拖拽/滑块交互合并为单条历史记录） ======
    private var pendingTransactionPageId: String? = null
    private var pendingTransactionBasePage: UIStudioPage? = null
    private var pendingTransactionBaseProject: ProjectState? = null
    private var pendingTransactionDescription: String? = null

    /** 当前是否处于高频属性编辑事务中（拖动滑块或拖拽数值输入框期间为 true）。 */
    val isHistoryTransactionActive: Boolean get() = pendingTransactionBasePage != null

    /**
     * 开启一条历史编辑事务：捕获当前视图页面的深拷贝基线，期间禁止提前写入历史栈或标脏。
     * 若当前已有未提交事务则忽略重复开启，确保初始基线不被覆盖。
     */
    fun beginHistoryTransaction(description: String) {
        if (isHistoryTransactionActive) return
        val proj = state.project ?: return
        val view = state.currentView ?: return
        val snapshotProj = deepCopyProject(proj)
        val basePage = snapshotProj.studioPages.find { it.id == view.id } ?: return
        pendingTransactionPageId = view.id
        pendingTransactionBasePage = basePage
        pendingTransactionBaseProject = snapshotProj
        pendingTransactionDescription = description
    }

    /**
     * 提交当前历史编辑事务：对比事务前后目标页面是否真实发生变更，
     * 仅当产生有效变化时一次性推入撤销栈、清空重做栈并标记页面脏状态。
     */
    fun commitHistoryTransaction(descriptionOverride: String? = null) {
        val pageId = pendingTransactionPageId
        val basePage = pendingTransactionBasePage
        val baseProject = pendingTransactionBaseProject
        val desc = pendingTransactionDescription
        pendingTransactionPageId = null
        pendingTransactionBasePage = null
        pendingTransactionBaseProject = null
        pendingTransactionDescription = null

        if (pageId == null || basePage == null || baseProject == null) return
        val currentProject = state.project ?: return
        val currentPage = currentProject.studioPages.find { it.id == pageId } ?: return
        if (arePagesEqualIgnoringTransientParent(basePage, currentPage)) return

        val entry = UIStudioHistoryEntry(
            label = descriptionOverride ?: desc ?: "操作",
            project = baseProject
        )
        val maxSteps = state.maxHistorySteps.coerceIn(10, 2000)
        val newUndo = (state.undoStack + entry).let {
            if (it.size > maxSteps) it.drop(it.size - maxSteps) else it
        }
        state = state.copy(
            undoStack = newUndo,
            redoStack = emptyList(),
            dirtyPageIds = state.dirtyPageIds + pageId
        )
    }

    /**
     * 取消当前未提交的历史事务并清空基线字段。
     */
    fun cancelHistoryTransaction() {
        pendingTransactionPageId = null
        pendingTransactionBasePage = null
        pendingTransactionBaseProject = null
        pendingTransactionDescription = null
    }

    private fun arePagesEqualIgnoringTransientParent(a: UIStudioPage, b: UIStudioPage): Boolean {
        if (a.copy(blocks = emptyList()) != b.copy(blocks = emptyList())) return false
        return areBlocksEqualIgnoringTransientParent(a.blocks, b.blocks)
    }

    private fun areBlocksEqualIgnoringTransientParent(a: List<UIStudioBlock>, b: List<UIStudioBlock>): Boolean {
        if (a.size != b.size) return false
        for (i in a.indices) {
            val blockA = a[i]
            val blockB = b[i]
            if (blockA.copy(parent = null, children = emptyList()) != blockB.copy(parent = null, children = emptyList())) {
                return false
            }
            if (!areBlocksEqualIgnoringTransientParent(blockA.children, blockB.children)) {
                return false
            }
        }
        return true
    }

    /**
     * 清空未保存的类型切换缓存（仅在项目显式保存成功或加载新项目时调用）。
     */
    fun clearUnsavedTypeCache() {
        unsavedTypeCache.clear()
    }

    /**
     * 递归遍历并更新模块树中的目标图元。
     */
    internal fun updateBlockInTreeRecursively(
        blocks: List<UIStudioBlock>,
        targetId: String,
        transform: (UIStudioBlock) -> UIStudioBlock
    ): List<UIStudioBlock> {
        return blocks.map { b ->
            if (b.id == targetId) {
                transform(b)
            } else if (b.children.isNotEmpty()) {
                b.copy(children = updateBlockInTreeRecursively(b.children, targetId, transform))
            } else {
                b
            }
        }
    }

    /**
     * 递归遍历整棵模块树并统一变换所有图元。
     */
    internal fun mapAllBlocksRecursively(
        blocks: List<UIStudioBlock>,
        transform: (UIStudioBlock) -> UIStudioBlock
    ): List<UIStudioBlock> {
        return blocks.map { b ->
            val updated = transform(b)
            if (updated.children.isNotEmpty()) {
                updated.copy(children = mapAllBlocksRecursively(updated.children, transform))
            } else {
                updated
            }
        }
    }

    /**
     * 切换指定组件/图层的锁定状态（递归支持容器内的子图元）。
     */
    fun toggleBlockLock(blockId: String, repo: TemplateRepository) {
        val currentV = state.currentView ?: return
        val updatedBlocks = updateBlockInTreeRecursively(currentV.blocks, blockId) { b ->
            val newLock = !b.isLocked
            // 若为容器，级联锁定全部子项
            if (b.children.isNotEmpty()) {
                b.copy(isLocked = newLock, children = mapAllBlocksRecursively(b.children) { it.copy(isLocked = newLock) })
            } else {
                b.copy(isLocked = newLock)
            }
        }.bindParents()
        updateViewBlocksAndSave(currentV.id, updatedBlocks, repo)
        state.selectedBlockId?.let { selId ->
            if ((updatedBlocks.findBlockById(selId) as? UIStudioBlock)?.isLocked == true && state.isTransformMode) {
                state = state.copy(isTransformMode = false)
            }
        }
    }

    /**
     * 一键锁定/解锁当前视图的所有组件（全层级递归）：
     * 若存在任一未锁定的组件，则将全部组件锁定；
     * 若所有组件均已锁定，则全部解锁。
     */
    fun toggleAllBlocksLocked(repo: TemplateRepository) {
        val currentV = state.currentView ?: return
        if (currentV.blocks.isEmpty()) return
        fun hasAnyUnlocked(list: List<UIStudioBlock>): Boolean = list.any { !it.isLocked || hasAnyUnlocked(it.children) }
        val targetLock = hasAnyUnlocked(currentV.blocks)
        val updatedBlocks = mapAllBlocksRecursively(currentV.blocks) { it.copy(isLocked = targetLock) }.bindParents()
        updateViewBlocksAndSave(currentV.id, updatedBlocks, repo)
        if (targetLock && state.isTransformMode) {
            state = state.copy(isTransformMode = false)
        }
        val msg = if (targetLock) "已锁定当前视图全部组件" else "已解锁当前视图全部组件"
        Toast.show(msg, ToastType.INFO)
    }

    /**
     * 一键显示/隐藏当前视图的所有组件（全层级递归）：
     * 若存在任一隐藏的组件，则将全部组件设为显示；
     * 若所有组件均已显示，则全部隐藏。
     */
    fun toggleAllBlocksVisibility(repo: TemplateRepository) {
        val currentV = state.currentView ?: return
        if (currentV.blocks.isEmpty()) return
        fun hasAnyHidden(list: List<UIStudioBlock>): Boolean = list.any { !it.isVisible || hasAnyHidden(it.children) }
        val targetVisible = hasAnyHidden(currentV.blocks)
        val updatedBlocks = mapAllBlocksRecursively(currentV.blocks) { it.copy(isVisible = targetVisible) }.bindParents()
        updateViewBlocksAndSave(currentV.id, updatedBlocks, repo)
        val msg = if (targetVisible) "已显示当前视图全部组件" else "已隐藏当前视图全部组件"
        Toast.show(msg, ToastType.INFO)
    }

    /**
     * 快捷发起将两个组件合并至新建纯父容器的确认弹窗。
     */
    fun groupBlocksIntoContainer(draggedId: String, targetId: String) {
        state = state.copy(pendingCreateContainer = draggedId to targetId)
    }

    /**
     * 切换选中图元的 8 手柄变换模式（T 键）。
     */
    fun toggleTransformMode() {
        val selId = state.selectedBlockId
        if (selId == null) {
            if (state.isTransformMode) state = state.copy(isTransformMode = false)
            return
        }
        val view = state.currentView ?: return
        val block = view.blocks.findBlockById(selId) as? UIStudioBlock
        if (block?.isLocked == true) {
            Toast.show("当前组件已锁定，无法进入 8 手柄变换模式", ToastType.INFO)
            return
        }
        state = state.copy(isTransformMode = !state.isTransformMode)
    }

    /**
     * 退出 8 手柄变换模式（Esc 键或切换目标时调用）。
     */
    fun exitTransformMode() {
        if (state.isTransformMode) {
            state = state.copy(isTransformMode = false)
        }
    }

    /**
     * 选中或取消选中指定图元。
     * 若处于全局主视图模式且选中的是父容器内部子组件，根据层级门禁规则强制纠偏选中其根父组件。
     *
     * @param blockId 目标图元 ID，传入 null 表示点击空白处取消选中
     */
    fun selectBlock(blockId: String?) {
        if (blockId == null) {
            state = state.copy(
                selectedBlockId = null,
                isTransformMode = false,
                selectedAssetHash = state.selectedAssetHash
            )
            return
        }
        val currentV = state.currentView
        val effectiveId = if (state.activeContainerId == null && currentV != null) {
            val rootParent = currentV.blocks.find { root ->
                root.id == blockId || root.children.any { c -> c.id == blockId || c.children.any { cc -> cc.id == blockId } }
            }
            rootParent?.id ?: blockId
        } else {
            blockId
        }
        val targetBlock = if (state.activeContainerId != null) {
            state.activeContainerBlock?.children?.findBlockById(effectiveId) as? UIStudioBlock
        } else {
            currentV?.blocks?.findBlockById(effectiveId) as? UIStudioBlock
        }
        val isTargetLocked = targetBlock?.isLocked == true
        val selectionChanged = effectiveId != state.selectedBlockId
        state = state.copy(
            selectedBlockId = effectiveId,
            isTransformMode = if (selectionChanged) !isTargetLocked else state.isTransformMode,
            selectedAssetHash = null
        )
    }

    /** 执行深拷贝以避免快照与内存状态的引用污染 */
    private fun deepCopyProject(project: ProjectState): ProjectState {
        val copiedPages = project.studioPages.map { page ->
            page.copy(blocks = deepCopyBlocks(page.blocks))
        }
        return project.copy(studioPages = copiedPages)
    }

    private fun deepCopyBlocks(blocks: List<UIStudioBlock>): List<UIStudioBlock> {
        return blocks.map { block ->
            block.copy(
                bounds = block.bounds.copy(),
                cropRect = block.cropRect?.copy(),
                properties = block.properties,
                children = deepCopyBlocks(block.children)
            )
        }
    }

    /**
     * 更新画布最大历史撤销步数上限（若当前栈超出新上限则立即裁剪最旧记录）。
     */
    fun updateMaxHistorySteps(steps: Int) {
        val safeMax = steps.coerceIn(10, 2000)
        val trimmedUndo = if (state.undoStack.size > safeMax) {
            state.undoStack.drop(state.undoStack.size - safeMax)
        } else {
            state.undoStack
        }
        state = state.copy(maxHistorySteps = safeMax, undoStack = trimmedUndo)
    }

    fun openHistoryDialog() {
        state = state.copy(isHistoryDialogVisible = true)
    }

    fun closeHistoryDialog() {
        state = state.copy(isHistoryDialogVisible = false)
    }

    /**
     * 跳转回溯至指定的历史快照条目（支持撤销栈与重做栈双向跳转）。
     */
    fun jumpToHistory(entryId: String) {
        val currentProj = state.project ?: return
        val undoIdx = state.undoStack.indexOfFirst { it.id == entryId }
        if (undoIdx >= 0) {
            val targetEntry = state.undoStack[undoIdx]
            val movedToRedo = state.undoStack.drop(undoIdx + 1).reversed()
            val currentSnapshot = UIStudioHistoryEntry(label = "跳转前状态", project = deepCopyProject(currentProj))
            val newUndo = state.undoStack.take(undoIdx)
            val newRedo = state.redoStack + movedToRedo + currentSnapshot
            state = state.copy(
                project = deepCopyProject(targetEntry.project),
                undoStack = newUndo,
                redoStack = newRedo,
                dirtyPageIds = state.dirtyPageIds + listOfNotNull(state.currentViewId),
                isHistoryDialogVisible = false
            )
            Toast.show("已跳转回溯至: ${targetEntry.label}", ToastType.INFO)
            return
        }

        val redoIdx = state.redoStack.indexOfFirst { it.id == entryId }
        if (redoIdx >= 0) {
            val targetEntry = state.redoStack[redoIdx]
            val movedToUndo = state.redoStack.drop(redoIdx + 1).reversed()
            val currentSnapshot = UIStudioHistoryEntry(label = "跳转前状态", project = deepCopyProject(currentProj))
            val maxSteps = state.maxHistorySteps.coerceIn(10, 2000)
            val newUndo = (state.undoStack + currentSnapshot + movedToUndo).let {
                if (it.size > maxSteps) it.drop(it.size - maxSteps) else it
            }
            val newRedo = state.redoStack.take(redoIdx)
            state = state.copy(
                project = deepCopyProject(targetEntry.project),
                undoStack = newUndo,
                redoStack = newRedo,
                dirtyPageIds = state.dirtyPageIds + listOfNotNull(state.currentViewId),
                isHistoryDialogVisible = false
            )
            Toast.show("已前向跳转至: ${targetEntry.label}", ToastType.INFO)
        }
    }

    /**
     * 重置回滚至当前历史栈记录的最早初始快照状态。
     */
    fun resetToInitialHistory() {
        val firstEntry = state.undoStack.firstOrNull() ?: run {
            Toast.show("当前已是最早状态", ToastType.INFO)
            return
        }
        jumpToHistory(firstEntry.id)
    }

    /**
     * 更新指定 IMAGE 图元绑定的素材哈希，完整保留既有图片属性，并记录撤销快照。
     */
    fun updateBlockImageBinding(
        blockId: String,
        newAssetHash: String?
    ) {
        val viewId = state.currentViewId ?: return
        val view = state.currentView ?: return
        saveSnapshot("编辑图片属性")
        val updatedBlocks = view.blocks.updateBlockInList(blockId) { blk ->
            blk.copy(url = newAssetHash)
        }
        val proj = state.project ?: return
        val updatedPages = proj.studioPages.map { p -> if (p.id == viewId) p.copy(blocks = updatedBlocks) else p }
        state = state.copy(
            project = proj.copy(studioPages = updatedPages),
            dirtyPageIds = state.dirtyPageIds + viewId
        )
    }

    /**
     * 更新指定 IMAGE 图元的缩放模式与九宫格边距配置。
     * 若配置实际发生变化，推入撤销历史栈、更新图元属性并标脏当前页面。
     */
    fun updateBlockImageScaleConfig(
        blockId: String,
        scaleMode: ImageScaleMode,
        ninePatchConfig: NinePatchConfig
    ) {
        val view = state.currentView ?: return
        val existingBlock = view.blocks.findBlockById(blockId) as? UIStudioBlock ?: return
        if (existingBlock.type != UIBlockType.IMAGE) return
        val currentProps = (existingBlock.properties as? BlockProperties.ImageProperties)
            ?: BlockProperties.ImageProperties()
        if (currentProps.scaleMode == scaleMode && currentProps.ninePatchConfig == ninePatchConfig) return

        saveSnapshot("修改图片缩放配置")
        val newProps = currentProps.copy(scaleMode = scaleMode, ninePatchConfig = ninePatchConfig)
        val updatedBlocks = updateBlockInTreeRecursively(view.blocks, blockId) { b ->
            b.copy(properties = newProps)
        }.bindParents()

        updateViewBlocksAndSave(view.id, updatedBlocks)
    }

    /**
     * 保存当前项目状态至撤销快照栈 (按全局配置 maxHistorySteps 限制上限)。
     */
    fun saveSnapshot(label: String = "操作") {
        if (isHistoryTransactionActive) return
        val proj = state.project ?: return
        val snapshot = deepCopyProject(proj)
        val entry = UIStudioHistoryEntry(label = label, project = snapshot)
        val maxSteps = state.maxHistorySteps.coerceIn(10, 2000)
        val newUndo = (state.undoStack + entry).let { if (it.size > maxSteps) it.drop(it.size - maxSteps) else it }
        state = state.copy(undoStack = newUndo, redoStack = emptyList())
    }

    /**
     * 撤销上一步操作 (Ctrl+Z / Cmd+Z)。
     */
    fun undo() {
        AppLogger.d("CanvasEditor", "[撤销] 执行撤销操作: undoStackSize=${state.undoStack.size}")
        if (state.undoStack.isEmpty()) {
            Toast.show("暂无可撤销的历史记录", ToastType.INFO)
            return
        }
        val currentProj = state.project ?: return
        val currentSnapshot = deepCopyProject(currentProj)
        val lastEntry = state.undoStack.last()
        val newUndo = state.undoStack.dropLast(1)
        val newRedo = state.redoStack + UIStudioHistoryEntry(label = "撤销", project = currentSnapshot)
        state = state.copy(
            project = deepCopyProject(lastEntry.project),
            undoStack = newUndo,
            redoStack = newRedo,
            dirtyPageIds = state.dirtyPageIds + listOfNotNull(state.currentViewId)
        )
        Toast.show("已撤销: ${lastEntry.label}", ToastType.INFO)
    }

    /**
     * 重做下一步操作 (Ctrl+Y / Ctrl+Shift+Z / Cmd+Shift+Z)。
     */
    fun redo() {
        AppLogger.d("CanvasEditor", "[重做] 执行重做操作: redoStackSize=${state.redoStack.size}")
        if (state.redoStack.isEmpty()) {
            Toast.show("已是最新操作，无可重做记录", ToastType.INFO)
            return
        }
        val currentProj = state.project ?: return
        val currentSnapshot = deepCopyProject(currentProj)
        val nextEntry = state.redoStack.last()
        val newRedo = state.redoStack.dropLast(1)
        val newUndo = state.undoStack + UIStudioHistoryEntry(label = "重做", project = currentSnapshot)
        state = state.copy(
            project = deepCopyProject(nextEntry.project),
            undoStack = newUndo,
            redoStack = newRedo,
            dirtyPageIds = state.dirtyPageIds + listOfNotNull(state.currentViewId)
        )
        Toast.show("已重做: ${nextEntry.label}", ToastType.INFO)
    }

    fun copySelectedBlock() {
        AppLogger.d("CanvasEditor", "[复制组件] 复制选中组件: blockId=${state.selectedBlockId}")
        val blockId = state.selectedBlockId ?: run {
            Toast.show("请先选择要复制的组件", ToastType.INFO)
            return
        }
        val view = state.currentView ?: return
        val target = (view.blocks.findBlockById(blockId) as? UIStudioBlock) ?: return
        state = state.copy(clipboardBlock = target)
        Toast.show("已复制组件: ${target.id}", ToastType.SUCCESS)
    }

    fun cutSelectedBlock(repo: TemplateRepository = TemplateRepository()) {
        AppLogger.d("CanvasEditor", "[剪切组件] 剪切选中组件: blockId=${state.selectedBlockId}")
        val blockId = state.selectedBlockId ?: run {
            Toast.show("请先选择要剪切的组件", ToastType.INFO)
            return
        }
        val view = state.currentView ?: return
        val target = (view.blocks.findBlockById(blockId) as? UIStudioBlock) ?: return
        saveSnapshot("剪切组件")
        state = state.copy(clipboardBlock = target)
        deleteSelectedBlock(blockId, repo)
        Toast.show("已剪切组件: ${target.id}", ToastType.SUCCESS)
    }

    fun pasteBlock(repo: TemplateRepository = TemplateRepository()) {
        AppLogger.d("CanvasEditor", "[粘贴组件] 粘贴剪贴板组件: copiedId=${state.clipboardBlock?.id}")
        val copied = state.clipboardBlock ?: run {
            Toast.show("剪贴板中暂无组件", ToastType.INFO)
            return
        }
        val view = state.currentView ?: return

        // 规范 S1：粘贴目标为页面顶层，拦截无引用的内联 COMPONENT 子树
        if (copied.targetPageId.isNullOrBlank() && copied.children.isNotEmpty() && copied.type == UIBlockType.COMPONENT) {
            Toast.show("剪贴板组件包含内嵌子树，违背页面扁平化规范！请先将其拆分为独立页面引用后再行装配", ToastType.ERROR)
            return
        }

        saveSnapshot("粘贴组件")
        val timestamp = getCurrentTimeMillis()
        val newId = "block_${timestamp % 100000}_${(100..999).random()}"
        val offsetDistance = 20f
        val newBounds = SerialRect(
            copied.bounds.left + offsetDistance,
            copied.bounds.top + offsetDistance,
            copied.bounds.right + offsetDistance,
            copied.bounds.bottom + offsetDistance
        )
        val newBlock = copied.copy(
            id = newId,
            bounds = newBounds
        )
        val updatedBlocks = (view.blocks + newBlock).bindParents()
        updateViewBlocksAndSave(view.id, updatedBlocks, repo)
        state = state.copy(selectedBlockId = newBlock.id)
        Toast.show("已粘贴组件: ${newBlock.id}", ToastType.SUCCESS)
    }

    fun duplicateSelectedBlock(repo: TemplateRepository = TemplateRepository()) {
        AppLogger.d("CanvasEditor", "[克隆组件] 克隆选中组件: blockId=${state.selectedBlockId}")
        val blockId = state.selectedBlockId ?: run {
            Toast.show("请先选择要克隆的组件", ToastType.INFO)
            return
        }
        val view = state.currentView ?: return
        val target = (view.blocks.findBlockById(blockId) as? UIStudioBlock) ?: return
        saveSnapshot("克隆组件")
        val timestamp = getCurrentTimeMillis()
        val newId = "block_${timestamp % 100000}_${(100..999).random()}"
        val offsetDistance = 20f
        val newBounds = SerialRect(
            target.bounds.left + offsetDistance,
            target.bounds.top + offsetDistance,
            target.bounds.right + offsetDistance,
            target.bounds.bottom + offsetDistance
        )
        val newBlock = target.copy(
            id = newId,
            bounds = newBounds
        )
        val updatedBlocks = (view.blocks + newBlock).bindParents()
        updateViewBlocksAndSave(view.id, updatedBlocks, repo)
        state = state.copy(selectedBlockId = newBlock.id)
        Toast.show("已克隆组件: ${newBlock.id}", ToastType.SUCCESS)
    }

    fun nudgeSelectedBlock(dx: Float, dy: Float) {
        val blockId = state.selectedBlockId ?: return
        saveSnapshot("微调组件")
        moveBlockDelta(blockId, dx, dy)
    }

    fun startRenameView(view: UIStudioPage) { state = state.copy(renamingView = view) }
    fun cancelRenameView() { state = state.copy(renamingView = null) }
    fun commitRenameView(viewId: String, newName: String, repo: TemplateRepository = TemplateRepository()) {
        val rawInput = newName.trim().replace('\\', '/').trim('/')
        val parentDir = if (viewId.contains('/')) viewId.substringBeforeLast('/') else ""
        val newId = if (rawInput.isBlank()) "" else if (rawInput.contains('/') || parentDir.isEmpty()) {
            rawInput
        } else {
            "$parentDir/$rawInput"
        }
        if (newId.isBlank() || newId == viewId) {
            state = state.copy(renamingView = null)
            return
        }
        val proj = state.project ?: return
        if (proj.studioPages.any { it.id.equals(newId, ignoreCase = true) }) {
            Toast.show("视图名称 \"${newId.substringAfterLast('/')}\" 在当前目录已存在", ToastType.ERROR)
            return
        }
        fun updateTargetPageIdRecursively(blocks: List<UIStudioBlock>): List<UIStudioBlock> =
            blocks.map { b ->
                val updatedTarget = if (b.targetPageId == viewId) newId else b.targetPageId
                val updatedChildren = if (b.children.isNotEmpty()) updateTargetPageIdRecursively(b.children) else b.children
                b.copy(targetPageId = updatedTarget, children = updatedChildren)
            }
        val updatedPages = proj.studioPages.map { p ->
            val renamedId = if (p.id == viewId) newId else p.id
            p.copy(id = renamedId, blocks = updateTargetPageIdRecursively(p.blocks).bindParents())
        }
        val updatedProject = proj.copy(studioPages = updatedPages)
        val updatedOpenIds = state.openViewIds.map { if (it == viewId) newId else it }
        val updatedCurrentId = if (state.currentViewId == viewId) newId else state.currentViewId
        val updatedDirtyPageIds = state.dirtyPageIds.map { if (it == viewId) newId else it }.toSet()
        state = state.copy(
            project = updatedProject,
            openViewIds = updatedOpenIds,
            currentViewId = updatedCurrentId,
            renamingView = null,
            dirtyPageIds = updatedDirtyPageIds
        )
        scope.launch {
            repo.deleteStudioPage(updatedProject.projectId, viewId)
            repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
        }
        Toast.show("视图已重命名为: ${newId.substringAfterLast('/')}", ToastType.SUCCESS)
    }

    fun updateBlockBounds(
        blockId: String,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        repo: TemplateRepository = TemplateRepository(),
        recordHistory: Boolean = true
    ) {
        val view = state.currentView ?: return
        val existingBlock = view.blocks.findBlockById(blockId) as? UIStudioBlock ?: return
        val newBounds = SerialRect(left, top, left + width, top + height)
        val oldBounds = existingBlock.bounds
        val boundsUnchanged = kotlin.math.abs(oldBounds.left - newBounds.left) < 1e-4f &&
            kotlin.math.abs(oldBounds.top - newBounds.top) < 1e-4f &&
            kotlin.math.abs(oldBounds.right - newBounds.right) < 1e-4f &&
            kotlin.math.abs(oldBounds.bottom - newBounds.bottom) < 1e-4f
        if (boundsUnchanged) return
        val shouldRecordHistory = recordHistory && !isHistoryTransactionActive
        if (shouldRecordHistory) {
            saveSnapshot("调整组件尺寸/坐标")
        }
        val updatedBlocks = updateBlockInTreeRecursively(view.blocks, blockId) { b ->
            var updatedProps = b.properties
            // 联动规则：当文本组件处于 autoSize == "both"（宽度和高度自适应）时，
            // 一旦手动修改宽高，自动切换为 "(无)" ("none")
            if (b.type == UIBlockType.TEXT) {
                val textProps = b.properties as? BlockProperties.TextProperties
                if (textProps != null && textProps.autoSize.equals("both", ignoreCase = true)) {
                    updatedProps = textProps.copy(autoSize = "none")
                }
            }
            b.copy(
                bounds = SerialRect(left, top, left + width, top + height),
                properties = updatedProps
            )
        }.bindParents()

        val proj = state.project ?: return
        var updatedPages = proj.studioPages.map {
            if (it.id == view.id) it.copy(blocks = updatedBlocks) else it
        }

        // 若当前修改的 block 本身绑定了平级页面，同步更新该目标平级页面的画布宽高
        val targetBlock = view.blocks.findBlockById(blockId) as? UIStudioBlock
        val targetPageId = targetBlock?.targetPageId
        if (targetPageId != null) {
            updatedPages = updatedPages.map { p ->
                if (p.id == targetPageId) p.copy(width = width, height = height) else p
            }
        }

        state = state.copy(
            project = proj.copy(studioPages = updatedPages),
            dirtyPageIds = if (shouldRecordHistory) state.dirtyPageIds + view.id else state.dirtyPageIds
        )
    }

    /**
     * 将指定组件的宽高复位为其绑定图片的原本真实物理尺寸（或引用平级页面的原本尺寸）。
     * 保持左上角 (left, top) 坐标不变。
     * 返回复位后的 (width, height)；若无法解析出原始尺寸则返回 null。
     */
    fun resetBlockBoundsToOriginalSize(blockId: String, repo: TemplateRepository = TemplateRepository()): Pair<Int, Int>? {
        val view = state.currentView ?: return null
        val targetBlock = (view.blocks.findBlockById(blockId) as? UIStudioBlock) ?: return null

        // 1. 优先从素材库根据 url 解析图片真实物理尺寸
        val assetItem = targetBlock.url?.let { hash ->
            state.assetLibrary.items.find { it.hash == hash }
        }

        // 2. 其次若绑定了引用平级页面，读取该页面的尺寸
        val targetPage = targetBlock.targetPageId?.let { pageId ->
            state.project?.studioPages?.find { it.id == pageId }
        }

        val origW = when {
            assetItem != null && assetItem.width > 0 -> assetItem.width
            targetPage != null && targetPage.width > 0 -> targetPage.width.toInt()
            else -> null
        }

        val origH = when {
            assetItem != null && assetItem.height > 0 -> assetItem.height
            targetPage != null && targetPage.height > 0 -> targetPage.height.toInt()
            else -> null
        }

        if (origW == null || origH == null) {
            Toast.show("未找到该组件绑定的原图物理尺寸", ToastType.INFO)
            return null
        }

        val currentLeft = targetBlock.bounds.left
        val currentTop = targetBlock.bounds.top
        updateBlockBounds(
            blockId = blockId,
            left = currentLeft,
            top = currentTop,
            width = origW.toFloat(),
            height = origH.toFloat(),
            repo = repo
        )

        Toast.show("已将宽高复位为原图尺寸: $origW × $origH px", ToastType.SUCCESS)
        return Pair(origW, origH)
    }

    /**
     * 实时平移单个图元（高频拖拽中毫秒级更新内存坐标，递归支持子图元）。
     * 若处于全局主视图模式，子组件严禁独立位移，强制收拢至其根父容器整体平移。
     */
    fun moveBlockDelta(blockId: String, dx: Float, dy: Float, recordHistory: Boolean = true) {
        if (kotlin.math.abs(dx) < 1e-4f && kotlin.math.abs(dy) < 1e-4f) return
        val view = state.currentView ?: return
        val effectiveId = if (state.activeContainerId == null) {
            val rootParent = view.blocks.find { root ->
                root.id == blockId || root.children.any { c -> c.id == blockId || c.children.any { cc -> cc.id == blockId } }
            }
            rootParent?.id ?: blockId
        } else {
            blockId
        }
        val updatedBlocks = updateBlockInTreeRecursively(view.blocks, effectiveId) { block ->
            val b = block.bounds
            val w = b.right - b.left
            val h = b.bottom - b.top
            val newLeft = b.left + dx
            val newTop = b.top + dy
            block.copy(bounds = SerialRect(newLeft, newTop, newLeft + w, newTop + h))
        }.bindParents()
        val proj = state.project ?: return
        val updatedPages = proj.studioPages.map {
            if (it.id == view.id) it.copy(blocks = updatedBlocks) else it
        }
        val shouldRecordHistory = recordHistory && !isHistoryTransactionActive

        state = state.copy(
            project = proj.copy(studioPages = updatedPages),
            dirtyPageIds = if (shouldRecordHistory) state.dirtyPageIds + view.id else state.dirtyPageIds
        )
    }

    /**
     * 图元拖拽释放后标记未保存状态（仅更新内存，不写磁盘）。
     */
    fun commitBlockMove(repo: TemplateRepository = TemplateRepository()) {
        state = state.copy(dirtyPageIds = state.dirtyPageIds + listOfNotNull(state.currentViewId))
    }

    fun updateBlockType(blockId: String, newType: UIBlockType, repo: TemplateRepository = TemplateRepository()) {
        AppLogger.d("CanvasEditor", "[切换组件类型] 更新图元类型: blockId=$blockId, newType=$newType")
        val view = state.currentView ?: return
        val existingBlock = view.blocks.findBlockById(blockId) as? UIStudioBlock ?: return
        if (existingBlock.type == newType) return

        saveSnapshot("切换组件类型")

        // 1. 缓存当前类型的完整属性与引用快照，未保存前切回原类型时可无损恢复
        unsavedTypeCache[TypeSwitchCacheKey(view.id, blockId, existingBlock.type)] = TypeSwitchSnapshot(
            properties = existingBlock.properties,
            assetHash = existingBlock.url,
            targetPageId = existingBlock.targetPageId
        )

        // 2. 若目标类型在本次未保存会话中已有缓存，优先恢复；否则执行跨类型智能属性迁移
        val cachedTarget = unsavedTypeCache[TypeSwitchCacheKey(view.id, blockId, newType)]
        val assetItems = state.assetLibrary.items
        val updatedBlocks = updateBlockInTreeRecursively(view.blocks, blockId) { block ->
            if (cachedTarget != null) {
                block.copy(
                    type = newType,
                    properties = cachedTarget.properties,
                    url = cachedTarget.assetHash,
                    targetPageId = cachedTarget.targetPageId
                )
            } else {
                val migratedProps = BlockPropertyConverter.convert(block, newType, assetItems)
                val resolvedHash = BlockPropertyConverter.resolveAssetHash(block, newType, assetItems)
                block.copy(
                    type = newType,
                    properties = migratedProps,
                    url = resolvedHash
                )
            }
        }.bindParents()
        val updatedPages = state.project?.studioPages?.map {
            if (it.id == view.id) it.copy(blocks = updatedBlocks) else it
        } ?: return
        state = state.copy(project = state.project?.copy(studioPages = updatedPages), dirtyPageIds = state.dirtyPageIds + view.id)
    }

    /**
     * 使用工程中已有的指定页面替换当前图元：
     * 仅保留原图元位置坐标 (x, y)，其余属性（宽高按目标页面默认宽高、默认值、targetPageId 等）全部还原默认。
     */
    fun replaceBlockWithPage(
        blockId: String,
        targetPageId: String,
        repo: TemplateRepository = TemplateRepository()
    ) {
        val proj = state.project ?: return
        val view = state.currentView ?: return
        if (targetPageId == view.id) return
        val targetPage = proj.studioPages.find { it.id == targetPageId } ?: return
        val existingBlock = view.blocks.findBlockById(blockId) as? UIStudioBlock ?: return

        saveSnapshot("替换组件页面")

        val originX = existingBlock.bounds.left
        val originY = existingBlock.bounds.top
        val newW = targetPage.width.coerceAtLeast(1f)
        val newH = targetPage.height.coerceAtLeast(1f)
        val updatedBlocks = updateBlockInTreeRecursively(view.blocks, blockId) { block ->
            UIStudioBlock(
                id = block.id,
                type = UIBlockType.COMPONENT,
                bounds = SerialRect(originX, originY, originX + newW, originY + newH),
                properties = BlockProperties.ViewProperties(),
                children = emptyList(),
                targetPageId = targetPage.id,
                parent = block.parent,
                isVisible = block.isVisible,
                isLocked = block.isLocked
            )
        }.bindParents()

        updateViewBlocksAndSave(view.id, updatedBlocks, repo)
        Toast.show("已替换为页面组件: ${targetPage.id}", ToastType.SUCCESS)
    }

    /**
     * 使用素材库中的指定素材切片替换当前图元：
     * 仅保留原图元位置坐标 (x, y)，类型重置为 IMAGE，宽高按素材原始尺寸，其余属性还原默认。
     */
    fun replaceBlockWithAsset(
        blockId: String,
        assetHash: String,
        repo: TemplateRepository = TemplateRepository()
    ) {
        val view = state.currentView ?: return
        val asset = state.assetLibrary.items.find { it.hash == assetHash } ?: return
        saveSnapshot("替换为素材切片")

        val originX = (view.blocks.findBlockById(blockId) as? UIStudioBlock)?.bounds?.left ?: return
        val originY = (view.blocks.findBlockById(blockId) as? UIStudioBlock)?.bounds?.top ?: return
        val newW = asset.width.toFloat().coerceAtLeast(1f)
        val newH = asset.height.toFloat().coerceAtLeast(1f)

        val updatedBlocks = updateBlockInTreeRecursively(view.blocks, blockId) { block ->
            UIStudioBlock(
                id = block.id,
                type = UIBlockType.IMAGE,
                bounds = SerialRect(originX, originY, originX + newW, originY + newH),
                url = asset.hash,
                properties = createDefaultPropertiesForType(UIBlockType.IMAGE),
                children = emptyList(),
                targetPageId = null,
                parent = block.parent,
                isVisible = block.isVisible,
                isLocked = block.isLocked
            )
        }.bindParents()

        updateViewBlocksAndSave(view.id, updatedBlocks, repo)
        Toast.show("已替换为素材: ${asset.name}", ToastType.SUCCESS)
    }

    /**
     * 使用指定内置基础模块类型替换当前图元：
     * 仅保留原图元位置坐标 (x, y)，其余属性与默认宽高按该内置模块类型还原默认。
     */
    fun replaceBlockWithBuiltInType(
        blockId: String,
        targetType: UIBlockType,
        repo: TemplateRepository = TemplateRepository()
    ) {
        val view = state.currentView ?: return
        val existingBlock = view.blocks.findBlockById(blockId) as? UIStudioBlock ?: return
        saveSnapshot("替换为内置模块")

        val originX = existingBlock.bounds.left
        val originY = existingBlock.bounds.top
        val (newW, newH) = defaultDimensionsForBuiltInType(targetType)

        val updatedBlocks = updateBlockInTreeRecursively(view.blocks, blockId) { block ->
            UIStudioBlock(
                id = block.id,
                type = targetType,
                bounds = SerialRect(originX, originY, originX + newW, originY + newH),
                url = null,
                properties = createDefaultPropertiesForType(targetType),
                children = emptyList(),
                targetPageId = null,
                parent = block.parent,
                isVisible = block.isVisible,
                isLocked = block.isLocked
            )
        }.bindParents()

        updateViewBlocksAndSave(view.id, updatedBlocks, repo)
        Toast.show("已替换为内置模块: ${targetType.name}", ToastType.SUCCESS)
    }

    private fun defaultDimensionsForBuiltInType(type: UIBlockType): Pair<Float, Float> {
        return when (type) {
            UIBlockType.BUTTON -> 160f to 64f
            UIBlockType.COMPONENT -> 200f to 200f
            UIBlockType.TEXT -> 180f to 48f
            UIBlockType.IMAGE -> 160f to 160f
            UIBlockType.LIST -> 320f to 240f
            UIBlockType.SPINE -> 200f to 200f
            UIBlockType.COMBO_BOX -> 180f to 48f
            UIBlockType.PROGRESS_BAR -> 240f to 32f
            UIBlockType.POPUP_MENU -> 180f to 200f
            UIBlockType.LOADER -> 160f to 160f
            UIBlockType.SCROLL_BAR -> 24f to 200f
            UIBlockType.SLIDER -> 240f to 36f
            UIBlockType.INPUT -> 220f to 48f
            UIBlockType.GRAPH -> 120f to 120f
            UIBlockType.GROUP -> 240f to 160f
            UIBlockType.MOVIE_CLIP -> 120f to 120f
            UIBlockType.FLEXBOX -> 320f to 120f
            UIBlockType.LABEL -> 180f to 48f
            UIBlockType.TREE -> 260f to 240f
            UIBlockType.SHADER_GRAPH -> 180f to 180f
        }
    }

    /**
     * 将当前图元封装转换为一个新的默认 panel 类型独立子组件页面，
     * 内部原图元坐标归零 (0, 0)、新组件宽高等于原图元宽高，原位置替换为引用该新组件的 COMPONENT 实例。
     */
    fun convertBlockToComponent(
        blockId: String,
        repo: TemplateRepository = TemplateRepository()
    ) {
        val proj = state.project ?: return
        val view = state.currentView ?: return
        val existingBlock = view.blocks.findBlockById(blockId) as? UIStudioBlock ?: return

        saveSnapshot("转换成组件")

        val baseName = "${existingBlock.id.ifBlank { "Component" }}_Comp"
        var candidateId = baseName
        var suffix = 1
        while (proj.studioPages.any { it.id.equals(candidateId, ignoreCase = true) }) {
            candidateId = "${baseName}_$suffix"
            suffix++
        }

        val w = existingBlock.bounds.width.coerceAtLeast(1f)
        val h = existingBlock.bounds.height.coerceAtLeast(1f)
        val innerBlock = existingBlock.copy(
            bounds = SerialRect(0f, 0f, w, h),
            parent = null
        )
        val newPage = UIStudioPage(
            id = candidateId,
            width = w,
            height = h,
            blocks = listOf(innerBlock).bindParents(),
            folderId = view.folderId
        )

        val updatedBlocks = updateBlockInTreeRecursively(view.blocks, blockId) { block ->
            UIStudioBlock(
                id = block.id,
                type = UIBlockType.COMPONENT,
                bounds = block.bounds,
                properties = BlockProperties.ViewProperties(),
                children = emptyList(),
                targetPageId = candidateId,
                parent = block.parent,
                isVisible = block.isVisible,
                isLocked = block.isLocked
            )
        }.bindParents()

        val updatedPages = proj.studioPages.map {
            if (it.id == view.id) it.copy(blocks = updatedBlocks) else it
        } + newPage
        val updatedProject = proj.copy(studioPages = updatedPages)
        state = state.copy(
            project = updatedProject,
            dirtyPageIds = state.dirtyPageIds + view.id + candidateId
        )
        scope.launch {
            repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
        }
        Toast.show("已转换成组件: $candidateId", ToastType.SUCCESS)
    }

    /**
     * 更新指定图元的专属属性配置，即时同步至当前页面图元树并标脏。
     * 若文本组件处于 both 状态且文本/字号/字距发生变化，自动动态重算外包尺寸并更新图元 bounds。
     */
    fun updateBlockProperties(
        blockId: String,
        properties: BlockProperties,
        repo: TemplateRepository = TemplateRepository(),
        recordHistory: Boolean = true
    ) {
        val view = state.currentView ?: return
        val existingBlock = view.blocks.findBlockById(blockId) as? UIStudioBlock ?: return
        if (existingBlock.properties == properties) return
        val shouldRecordHistory = recordHistory && !isHistoryTransactionActive
        if (shouldRecordHistory) {
            saveSnapshot("修改组件属性")
        }
        val updatedBlocks = updateBlockInTreeRecursively(view.blocks, blockId) { b ->
            var finalBounds = b.bounds
            if (b.type == UIBlockType.TEXT && properties is BlockProperties.TextProperties) {
                if (properties.autoSize.equals("both", ignoreCase = true)) {
                    val (measuredW, measuredH) = com.uiforge.utils.TextDimensionCalculator.calculateDimension(
                        text = properties.text,
                        fontSize = properties.textSize,
                        letterSpacing = properties.letterSpacing,
                        leading = properties.leading,
                        isBold = properties.isBold,
                        isItalic = properties.isItalic,
                        strokeWidth = properties.strokeWidth,
                        singleLine = properties.singleLine
                    )
                    finalBounds = SerialRect(
                        left = b.bounds.left,
                        top = b.bounds.top,
                        right = b.bounds.left + measuredW,
                        bottom = b.bounds.top + measuredH
                    )
                }
            }
            b.copy(properties = properties, bounds = finalBounds)
        }.bindParents()
        if (shouldRecordHistory) {
            updateViewBlocksAndSave(view.id, updatedBlocks, repo)
        } else {
            val proj = state.project ?: return
            val updatedPages = proj.studioPages.map {
                if (it.id == view.id) it.copy(blocks = updatedBlocks) else it
            }
            state = state.copy(project = proj.copy(studioPages = updatedPages))
        }
    }

    fun openEditListDataDialog(blockId: String) {
        state = state.copy(editingListDataBlockId = blockId)
    }

    fun closeEditListDataDialog() {
        state = state.copy(editingListDataBlockId = null)
    }

    fun deleteSelectedBlock(blockId: String, repo: TemplateRepository) {
        AppLogger.d("CanvasEditor", "[删除组件] 删除指定组件: blockId=$blockId")
        val view = state.currentView ?: return
        saveSnapshot("删除组件")
        val updatedBlocks = removeBlockFromTree(view.blocks, blockId).bindParents()
        updateViewBlocksAndSave(view.id, updatedBlocks, repo)
        state = state.copy(selectedBlockId = null, isTransformMode = false)
        Toast.show("已删除组件", ToastType.INFO)
    }

    /**
     * 递归从模块树中安全移除指定 ID 的图元对象。
     */
    private fun removeBlockFromTree(list: List<UIStudioBlock>, id: String): List<UIStudioBlock> {
        return list.filterNot { it.id == id }.map { block ->
            if (block.children.any { it.id == id }) {
                block.copy(children = block.children.filterNot { it.id == id })
            } else {
                block.copy(children = removeBlockFromTree(block.children, id))
            }
        }
    }

    /**
     * 移动图层层级（支持 BEFORE / AFTER 同级排序及 INSIDE 父子容器嵌套约束）。
     */
    fun moveHierarchyBlock(
        draggedId: String,
        targetId: String?,
        position: DropPosition,
        repo: TemplateRepository
    ) {
        AppLogger.d("CanvasEditor", "[移动图层层级] 调整图元层级: draggedId=$draggedId, targetId=$targetId, position=$position")
        val view = state.currentView ?: return
        if (draggedId == targetId) return
        val draggedBlock = (view.blocks.findBlockById(draggedId) as? UIStudioBlock) ?: return

        val oldParentId = view.blocks.findParentBlockId(draggedId)
        val oldParent = oldParentId?.let { view.blocks.findBlockById(it) as? UIStudioBlock }
        val targetParentId = if (targetId != null) view.blocks.findParentBlockId(targetId) else null
        val isMovingOutOfParent = oldParentId != null && (
            (position == DropPosition.INSIDE && targetId != oldParentId) ||
                (position != DropPosition.INSIDE && targetParentId != oldParentId) ||
                targetId == null
            )

        // 移出最后一个子组件时强校验与弹窗拦截
        if (isMovingOutOfParent && oldParent != null && oldParent.children.size <= 1) {
            state = state.copy(
                pendingDragRemoveLastChild = DragRemoveLastChildContext(
                    draggedId = draggedId,
                    oldParentId = oldParent.id,
                    targetId = targetId,
                    position = position
                )
            )
            return
        }

        executeMoveHierarchyBlock(
            draggedId = draggedId,
            targetId = targetId,
            position = position,
            repo = repo,
            dissolveContainerId = null
        )
    }

    /**
     * 用户确认移除最后一个子组件操作：可选择保留或解散父容器。
     */
    fun confirmDragRemoveLastChild(keepContainer: Boolean, repo: TemplateRepository) {
        val ctx = state.pendingDragRemoveLastChild ?: return
        state = state.copy(pendingDragRemoveLastChild = null)
        executeMoveHierarchyBlock(
            draggedId = ctx.draggedId,
            targetId = ctx.targetId,
            position = ctx.position,
            repo = repo,
            dissolveContainerId = if (keepContainer) null else ctx.oldParentId
        )
    }

    /**
     * 取消最后一个子组件的移出操作，恢复原始层级状态。
     */
    fun cancelDragRemoveLastChild() {
        state = state.copy(pendingDragRemoveLastChild = null)
    }

    private fun executeMoveHierarchyBlock(
        draggedId: String,
        targetId: String?,
        position: DropPosition,
        repo: TemplateRepository,
        dissolveContainerId: String? = null
    ) {
        val view = state.currentView ?: return
        val draggedBlock = (view.blocks.findBlockById(draggedId) as? UIStudioBlock) ?: return

        // 目标为 null：移至列表末尾（容器视口下移至当前激活容器末尾，整页视口下移至根列表末尾）
        if (targetId == null) {
            val activeContainer = state.activeContainerBlock
            if (state.activeContainerId != null && activeContainer != null) {
                val draggedAbsBounds = view.blocks.calculateBlockAbsoluteBounds(draggedId) ?: draggedBlock.bounds
                val containerAbsBounds = view.blocks.calculateBlockAbsoluteBounds(activeContainer.id) ?: activeContainer.bounds
                val localBounds = SerialRect(
                    left = draggedAbsBounds.left - containerAbsBounds.left,
                    top = draggedAbsBounds.top - containerAbsBounds.top,
                    right = draggedAbsBounds.right - containerAbsBounds.left,
                    bottom = draggedAbsBounds.bottom - containerAbsBounds.top
                )
                val cleanedBlocks = removeBlockFromTree(view.blocks, draggedId)
                val updatedDragged = draggedBlock.copy(bounds = localBounds)
                val newBlocks = updateBlockInTreeRecursively(cleanedBlocks, activeContainer.id) { c ->
                    val newChildren = c.children.filterNot { it.id == draggedId } + updatedDragged
                    c.copy(children = newChildren)
                }.bindParents()
                val finalBlocks = if (dissolveContainerId != null) {
                    removeBlockFromTree(newBlocks, dissolveContainerId).bindParents()
                } else newBlocks
                updateViewBlocksAndSave(view.id, finalBlocks, repo)
                return
            }

            val draggedAbsBounds = view.blocks.calculateBlockAbsoluteBounds(draggedId) ?: draggedBlock.bounds
            val cleanedBlocks = removeBlockFromTree(view.blocks, draggedId)
            val updatedDragged = draggedBlock.copy(bounds = draggedAbsBounds)
            var newBlocks = (cleanedBlocks + updatedDragged).bindParents()
            if (dissolveContainerId != null) {
                newBlocks = removeBlockFromTree(newBlocks, dissolveContainerId).bindParents()
            }
            updateViewBlocksAndSave(view.id, newBlocks, repo)
            return
        }

        val targetBlock = (view.blocks.findBlockById(targetId) as? UIStudioBlock) ?: return
        val targetParentId = view.blocks.findParentBlockId(targetId)

        if (position == DropPosition.INSIDE) {
            // ★ 规范 S1/S2：架构契约校验（拦截向无引用普通 COMPONENT 内联嵌套）
            if (targetBlock.type == UIBlockType.COMPONENT && targetBlock.targetPageId.isNullOrBlank()) {
                Toast.show("架构红线：无外连引用的组件禁止内联嵌套子图元！界面级复合单元请创建独立页面后拖入页面引用", ToastType.ERROR)
                return
            }

            // 移入目标成组逻辑判定：
            // 1. 若目标本身就是容器类型或页面组件实例
            if (targetBlock.type == UIBlockType.COMPONENT || targetBlock.type == UIBlockType.LIST || targetBlock.children.isNotEmpty() || targetBlock.targetPageId != null) {
                val targetAbsBounds = view.blocks.calculateBlockAbsoluteBounds(targetId) ?: targetBlock.bounds
                val draggedAbsBounds = view.blocks.calculateBlockAbsoluteBounds(draggedId) ?: draggedBlock.bounds
                val localBounds = SerialRect(
                    left = draggedAbsBounds.left - targetAbsBounds.left,
                    top = draggedAbsBounds.top - targetAbsBounds.top,
                    right = draggedAbsBounds.right - targetAbsBounds.left,
                    bottom = draggedAbsBounds.bottom - targetAbsBounds.top
                )
                val cleanedBlocks = removeBlockFromTree(view.blocks, draggedId)
                val updatedTarget = targetBlock.copy(children = targetBlock.children + draggedBlock.copy(bounds = localBounds))
                var resultBlocks = cleanedBlocks.updateBlockInList(targetId) { updatedTarget }.bindParents()
                if (dissolveContainerId != null) {
                    resultBlocks = removeBlockFromTree(resultBlocks, dissolveContainerId).bindParents()
                }
                updateViewBlocksAndSave(view.id, resultBlocks, repo)
                Toast.show("已将组件移入容器: ${targetBlock.id}", ToastType.SUCCESS)
                return
            }

            // 2. 若目标所处已有父容器
            if (targetParentId != null) {
                val parentBlock = (view.blocks.findBlockById(targetParentId) as? UIStudioBlock) ?: return
                val parentAbsBounds = view.blocks.calculateBlockAbsoluteBounds(targetParentId) ?: parentBlock.bounds
                val draggedAbsBounds = view.blocks.calculateBlockAbsoluteBounds(draggedId) ?: draggedBlock.bounds
                val localBounds = SerialRect(
                    left = draggedAbsBounds.left - parentAbsBounds.left,
                    top = draggedAbsBounds.top - parentAbsBounds.top,
                    right = draggedAbsBounds.right - parentAbsBounds.left,
                    bottom = draggedAbsBounds.bottom - parentAbsBounds.top
                )
                val cleanedBlocks = removeBlockFromTree(view.blocks, draggedId)
                var resultBlocks = cleanedBlocks.updateBlockInList(targetParentId) { p ->
                    p.copy(children = p.children + draggedBlock.copy(bounds = localBounds))
                }.bindParents()
                if (dissolveContainerId != null) {
                    resultBlocks = removeBlockFromTree(resultBlocks, dissolveContainerId).bindParents()
                }
                updateViewBlocksAndSave(view.id, resultBlocks, repo)
                Toast.show("已将组件移入同级容器", ToastType.SUCCESS)
                return
            }

            // 3. 目标为独立根图层且无父容器：触发二次确认弹窗
            state = state.copy(pendingCreateContainer = draggedId to targetId)
            return
        }

        // BEFORE 或 AFTER：同级相邻排序
        val draggedAbsBounds = view.blocks.calculateBlockAbsoluteBounds(draggedId) ?: draggedBlock.bounds
        val cleanedBlocks = removeBlockFromTree(view.blocks, draggedId)

        if (targetParentId != null) {
            val parentBlock = (cleanedBlocks.findBlockById(targetParentId) as? UIStudioBlock) ?: return
            val parentAbsBounds = cleanedBlocks.calculateBlockAbsoluteBounds(targetParentId) ?: parentBlock.bounds
            val localBounds = SerialRect(
                left = draggedAbsBounds.left - parentAbsBounds.left,
                top = draggedAbsBounds.top - parentAbsBounds.top,
                right = draggedAbsBounds.right - parentAbsBounds.left,
                bottom = draggedAbsBounds.bottom - parentAbsBounds.top
            )
            val updatedDragged = draggedBlock.copy(bounds = localBounds)
            var resultBlocks = cleanedBlocks.updateBlockInList(targetParentId) { p ->
                val list = p.children.toMutableList()
                val targetIndex = list.indexOfFirst { it.id == targetId }
                val insertIndex = if (position == DropPosition.BEFORE) targetIndex else targetIndex + 1
                list.add(insertIndex.coerceIn(0, list.size), updatedDragged)
                p.copy(children = list)
            }.bindParents()
            if (dissolveContainerId != null) {
                resultBlocks = removeBlockFromTree(resultBlocks, dissolveContainerId).bindParents()
            }
            updateViewBlocksAndSave(view.id, resultBlocks, repo)
        } else {
            val updatedDragged = draggedBlock.copy(bounds = draggedAbsBounds)
            val list = cleanedBlocks.toMutableList()
            val targetIndex = list.indexOfFirst { it.id == targetId }
            val insertIndex = if (position == DropPosition.BEFORE) targetIndex else targetIndex + 1
            list.add(insertIndex.coerceIn(0, list.size), updatedDragged)
            var resultBlocks = list.bindParents()
            if (dissolveContainerId != null) {
                resultBlocks = removeBlockFromTree(resultBlocks, dissolveContainerId).bindParents()
            }
            updateViewBlocksAndSave(view.id, resultBlocks, repo)
        }
    }

    /**
     * 用户确认创建父容器约束。
     */
    fun confirmCreateContainer(draggedId: String, targetId: String, repo: TemplateRepository) {
        val view = state.currentView ?: return
        val blockA = (view.blocks.findBlockById(draggedId) as? UIStudioBlock) ?: return
        val blockB = (view.blocks.findBlockById(targetId) as? UIStudioBlock) ?: return

        val boundsA = view.blocks.calculateBlockAbsoluteBounds(draggedId) ?: blockA.bounds
        val boundsB = view.blocks.calculateBlockAbsoluteBounds(targetId) ?: blockB.bounds

        val unionLeft = kotlin.math.min(boundsA.left, boundsB.left)
        val unionTop = kotlin.math.min(boundsA.top, boundsB.top)
        val unionRight = kotlin.math.max(boundsA.right, boundsB.right)
        val unionBottom = kotlin.math.max(boundsA.bottom, boundsB.bottom)
        val unionRect = SerialRect(unionLeft, unionTop, unionRight, unionBottom)

        val localA = blockA.copy(bounds = SerialRect(boundsA.left - unionLeft, boundsA.top - unionTop, boundsA.right - unionLeft, boundsA.bottom - unionTop))
        val localB = blockB.copy(bounds = SerialRect(boundsB.left - unionLeft, boundsB.top - unionTop, boundsB.right - unionLeft, boundsB.bottom - unionTop))

        val containerId = "Container_${getCurrentTimeMillis() % 10000}"
        val newPage = UIStudioPage(
            id = containerId,
            width = unionRect.width.coerceAtLeast(100f),
            height = unionRect.height.coerceAtLeast(100f),
            blocks = listOf(localB, localA)
        )

        val container = UIStudioBlock(
            id = containerId,
            type = UIBlockType.COMPONENT,
            bounds = unionRect,
            children = emptyList(),
            targetPageId = containerId
        )

        val remaining = removeBlockFromTree(removeBlockFromTree(view.blocks, draggedId), targetId)
        val targetIdx = view.blocks.indexOfFirst { it.id == targetId }
        val mutable = remaining.toMutableList()
        val insertIdx = if (targetIdx >= 0) targetIdx.coerceAtMost(mutable.size) else mutable.size
        mutable.add(insertIdx, container)
        val resultBlocks = mutable.bindParents()

        val proj = state.project
        if (proj != null) {
            val updatedParent = view.copy(blocks = resultBlocks)
            val updatedPages = proj.studioPages.map { if (it.id == view.id) updatedParent else it } + newPage
            val updatedProject = proj.copy(studioPages = updatedPages)
            state = state.copy(
                project = updatedProject,
                pendingCreateContainer = null,
                selectedBlockId = containerId,
                dirtyPageIds = state.dirtyPageIds + view.id
            )
            scope.launch {
                repo.saveTemplate(updatedProject.projectId, updatedProject, unloadedPageIds = state.unloadedPageIds)
            }
        } else {
            updateViewBlocksAndSave(view.id, resultBlocks, repo)
            state = state.copy(pendingCreateContainer = null, selectedBlockId = containerId)
        }
        Toast.show("成功创建组件并绑定独立界面: $containerId", ToastType.SUCCESS)
    }

    fun cancelCreateContainer() {
        state = state.copy(pendingCreateContainer = null)
    }

    /**
     * 请求将组件移出父容器。若为容器内最后一个组件，触发确认提示。
     */
    fun requestRemoveBlockFromParent(blockId: String, repo: TemplateRepository) {
        val view = state.currentView ?: return
        val parentId = view.blocks.findParentBlockId(blockId) ?: return
        val parent = (view.blocks.findBlockById(parentId) as? UIStudioBlock) ?: return
        if (parent.children.size <= 1) {
            state = state.copy(pendingRemoveLastChildAction = Triple(parentId, blockId, false))
        } else {
            performRemoveBlockFromParent(parentId, blockId, false, repo)
        }
    }

    /**
     * 请求删除组件。若属于容器且为最后一个子组件，触发确认提示。
     */
    fun requestDeleteBlock(blockId: String, repo: TemplateRepository) {
        val view = state.currentView ?: return
        val parentId = view.blocks.findParentBlockId(blockId)
        if (parentId != null) {
            val parent = view.blocks.findBlockById(parentId) as? UIStudioBlock
            if (parent != null && parent.children.size <= 1) {
                state = state.copy(pendingRemoveLastChildAction = Triple(parentId, blockId, true))
                return
            }
        }
        deleteSelectedBlock(blockId, repo)
    }

    fun confirmRemoveLastChildAction(repo: TemplateRepository) {
        val action = state.pendingRemoveLastChildAction ?: return
        val (containerId, childId, isDelete) = action
        performRemoveBlockFromParent(containerId, childId, isDelete, repo)
        state = state.copy(pendingRemoveLastChildAction = null)
    }

    fun cancelRemoveLastChildAction() {
        state = state.copy(pendingRemoveLastChildAction = null)
    }

    private fun performRemoveBlockFromParent(
        containerId: String,
        childId: String,
        isDelete: Boolean,
        repo: TemplateRepository
    ) {
        val view = state.currentView ?: return
        val child = (view.blocks.findBlockById(childId) as? UIStudioBlock) ?: return
        val childAbsBounds = view.blocks.calculateBlockAbsoluteBounds(childId) ?: child.bounds
        val parent = (view.blocks.findBlockById(containerId) as? UIStudioBlock) ?: return

        val parentIndexInRoot = view.blocks.indexOfFirst { it.id == containerId }
        val remainingInContainer = parent.children.filterNot { it.id == childId }

        var newBlocks = removeBlockFromTree(view.blocks, childId)
        if (remainingInContainer.isEmpty()) {
            newBlocks = removeBlockFromTree(newBlocks, containerId)
        }

        if (!isDelete) {
            val mutable = newBlocks.toMutableList()
            val targetInsertIndex = if (parentIndexInRoot >= 0) {
                if (remainingInContainer.isNotEmpty()) {
                    val currentParentIdx = mutable.indexOfFirst { it.id == containerId }
                    if (currentParentIdx >= 0) currentParentIdx + 1 else mutable.size
                } else {
                    parentIndexInRoot.coerceIn(0, mutable.size)
                }
            } else {
                mutable.size
            }
            mutable.add(targetInsertIndex, child.copy(bounds = childAbsBounds))
            newBlocks = mutable
        }

        val resultBlocks = newBlocks.bindParents()
        updateViewBlocksAndSave(view.id, resultBlocks, repo)
        val actionText = if (isDelete) "组件已删除" else "组件已移出父容器"
        val containerText = if (remainingInContainer.isEmpty()) "，原父容器已自动解散清理" else ""
        Toast.show("$actionText$containerText", ToastType.SUCCESS)
    }

    /**
     * 解散父容器：将其内部所有子图层平移释放至根列表，并销毁该纯容器。
     */
    fun ungroupContainer(containerId: String, repo: TemplateRepository) {
        AppLogger.d("CanvasEditor", "[解散容器] 解散父容器: containerId=$containerId")
        val view = state.currentView ?: return
        val container = (view.blocks.findBlockById(containerId) as? UIStudioBlock) ?: return
        val containerAbsBounds = view.blocks.calculateBlockAbsoluteBounds(containerId) ?: container.bounds
        val releasedChildren = container.children.map { child ->
            val absLeft = containerAbsBounds.left + child.bounds.left
            val absTop = containerAbsBounds.top + child.bounds.top
            child.copy(bounds = SerialRect(absLeft, absTop, absLeft + child.bounds.width, absTop + child.bounds.height))
        }
        val withoutContainer = removeBlockFromTree(view.blocks, containerId)
        val resultBlocks = (withoutContainer + releasedChildren).bindParents()
        updateViewBlocksAndSave(view.id, resultBlocks, repo)
        Toast.show("已解散父容器: ${container.id}", ToastType.SUCCESS)
    }

    /**
     * 将指定平级页面作为组件实例插入到当前视图中（支持任意页面被多重随意引用）。
     */
    fun insertPageInstance(targetPageId: String, repo: TemplateRepository = TemplateRepository()) {
        AppLogger.d("CanvasEditor", "[插入页面实例] 插入页面组件: targetPageId=$targetPageId")
        val currentView = state.currentView ?: return
        val proj = state.project ?: return
        val targetPage = proj.studioPages.find { it.id == targetPageId } ?: return

        // 居中放置在当前视图中
        val posX = ((currentView.width - targetPage.width) / 2f).coerceAtLeast(20f)
        val posY = ((currentView.height - targetPage.height) / 2f).coerceAtLeast(20f)
        val instanceId = "${targetPage.id}_instance_${(getCurrentTimeMillis() % 10000)}"

        val instanceBlock = UIStudioBlock(
            id = instanceId,
            type = UIBlockType.COMPONENT,
            bounds = SerialRect(posX, posY, posX + targetPage.width, posY + targetPage.height),
            targetPageId = targetPage.id,
            children = emptyList()
        )

        val updatedBlocks = (currentView.blocks + instanceBlock).bindParents()
        updateViewBlocksAndSave(currentView.id, updatedBlocks, repo)
        state = state.copy(selectedBlockId = instanceId)
        Toast.show("已将页面 [${targetPage.id}] 作为组件实例插入当前视图", ToastType.SUCCESS)
    }

    /**
     * 为指定图元设置引用的目标页面（传入 null 则解除引用）。
     */
    fun setBlockTargetPage(blockId: String, targetPageId: String?, repo: TemplateRepository = TemplateRepository()) {
        val currentView = state.currentView ?: return
        val proj = state.project ?: return
        val targetPage = if (targetPageId != null) proj.studioPages.find { it.id == targetPageId } else null

        val updatedBlocks = updateBlockInTreeRecursively(currentView.blocks, blockId) { block ->
            if (targetPage != null) {
                block.copy(
                    type = UIBlockType.COMPONENT,
                    targetPageId = targetPage.id,
                    children = emptyList()
                )
            } else {
                block.copy(targetPageId = null)
            }
        }.bindParents()

        updateViewBlocksAndSave(currentView.id, updatedBlocks, repo)
        val msg = if (targetPage != null) "已绑定引用页面: ${targetPage.id}" else "已解除页面引用"
        Toast.show(msg, ToastType.INFO)
    }

    /**
     * 递归同步所有引用了 targetPageId 的图元内部的 children 列表。
     */
    private fun syncReferencedPageChildren(
        blocks: List<UIStudioBlock>,
        targetPageId: String,
        syncedChildren: List<UIStudioBlock>
    ): List<UIStudioBlock> {
        return blocks.map { block ->
            val updatedBlock = if (block.targetPageId == targetPageId) {
                block.copy(children = syncedChildren)
            } else {
                block
            }
            if (updatedBlock.children.isNotEmpty() && updatedBlock.targetPageId != targetPageId) {
                updatedBlock.copy(children = syncReferencedPageChildren(updatedBlock.children, targetPageId, syncedChildren))
            } else {
                updatedBlock
            }
        }.bindParents()
    }

    /** 将指定视图的图元树整体替换并标记脏状态（internal 供宿主素材挂载等跨域流程复用） */
    internal fun updateViewBlocksAndSave(viewId: String, newBlocks: List<UIStudioBlock>, repo: TemplateRepository = TemplateRepository()) {
        val proj = state.project ?: return
        val updatedPages = proj.studioPages.map {
            if (it.id == viewId) it.copy(blocks = newBlocks) else it
        }

        state = state.copy(
            project = proj.copy(studioPages = updatedPages),
            dirtyPageIds = state.dirtyPageIds + viewId
        )
    }

    /**
     * 切换指定组件的可见性状态 (显示/隐藏，递归支持容器内的子图元)。
     */
    fun toggleBlockVisibility(blockId: String, repo: TemplateRepository = TemplateRepository()) {
        val view = state.currentView ?: return
        saveSnapshot("切换可见性")
        val updatedBlocks = updateBlockInTreeRecursively(view.blocks, blockId) { b ->
            val newVisible = !b.isVisible
            if (b.children.isNotEmpty()) {
                b.copy(isVisible = newVisible, children = mapAllBlocksRecursively(b.children) { it.copy(isVisible = newVisible) })
            } else {
                b.copy(isVisible = newVisible)
            }
        }.bindParents()
        updateViewBlocksAndSave(view.id, updatedBlocks, repo)
    }

    /** 兄弟列表内重排动作枚举 */
    private enum class SiblingReorderAction { MOVE_UP, MOVE_DOWN, TO_FRONT, TO_BACK }

    /**
     * 在图元树中递归定位 blockId 所在的兄弟列表，并在该列表内执行重排。
     * 返回重建后的新树；返回 null 表示已在边界无需移动（或未找到）。
     * 纯平移语义：仅调整列表顺序，绝不改动任何图元 bounds 与宽高。
     */
    private fun rerouteWithinSiblings(
        blocks: List<UIStudioBlock>,
        blockId: String,
        action: SiblingReorderAction
    ): List<UIStudioBlock>? {
        val index = blocks.indexOfFirst { it.id == blockId }
        if (index >= 0) {
            val mutable = blocks.toMutableList()
            when (action) {
                SiblingReorderAction.MOVE_UP ->
                    if (index == mutable.lastIndex) return null else {
                        val item = mutable.removeAt(index)
                        mutable.add(index + 1, item)
                    }
                SiblingReorderAction.MOVE_DOWN ->
                    if (index == 0) return null else {
                        val item = mutable.removeAt(index)
                        mutable.add(index - 1, item)
                    }
                SiblingReorderAction.TO_FRONT -> {
                    if (index == mutable.lastIndex) return null
                    val item = mutable.removeAt(index)
                    mutable.add(item)
                }
                SiblingReorderAction.TO_BACK -> {
                    if (index == 0) return null
                    val item = mutable.removeAt(index)
                    mutable.add(0, item)
                }
            }
            return mutable
        }
        // 递归深入各容器的 children 子树
        for (i in blocks.indices) {
            val child = blocks[i]
            if (child.children.isEmpty()) continue
            val newChildren = rerouteWithinSiblings(child.children, blockId, action) ?: continue
            return blocks.toMutableList().also { it[i] = child.copy(children = newChildren) }
        }
        return null
    }

    /**
     * 将指定组件置于顶层（移至渲染列表尾部）。
     */
    fun bringBlockToFront(blockId: String, repo: TemplateRepository = TemplateRepository()) {
        val view = state.currentView ?: return
        val newBlocks = rerouteWithinSiblings(view.blocks, blockId, SiblingReorderAction.TO_FRONT) ?: return
        updateViewBlocksAndSave(view.id, newBlocks.bindParents(), repo)
        Toast.show("已将组件置于顶层", ToastType.SUCCESS)
    }

    /**
     * 将指定组件置于底层（移至渲染列表头部）。
     */
    fun sendBlockToBack(blockId: String, repo: TemplateRepository = TemplateRepository()) {
        val view = state.currentView ?: return
        val newBlocks = rerouteWithinSiblings(view.blocks, blockId, SiblingReorderAction.TO_BACK) ?: return
        updateViewBlocksAndSave(view.id, newBlocks.bindParents(), repo)
        Toast.show("已将组件置于底层", ToastType.SUCCESS)
    }

    /**
     * 将指定组件上移一层。
     */
    fun moveBlockUp(blockId: String, repo: TemplateRepository = TemplateRepository()) {
        val view = state.currentView ?: return
        val newBlocks = rerouteWithinSiblings(view.blocks, blockId, SiblingReorderAction.MOVE_UP) ?: return
        updateViewBlocksAndSave(view.id, newBlocks.bindParents(), repo)
    }

    /**
     * 将指定组件下移一层。
     */
    fun moveBlockDown(blockId: String, repo: TemplateRepository = TemplateRepository()) {
        val view = state.currentView ?: return
        val newBlocks = rerouteWithinSiblings(view.blocks, blockId, SiblingReorderAction.MOVE_DOWN) ?: return
        updateViewBlocksAndSave(view.id, newBlocks.bindParents(), repo)
    }

    /**
     * 重命名组件（递归支持子组件）。
     */
    fun renameBlock(blockId: String, newName: String, repo: TemplateRepository = TemplateRepository()) {
        AppLogger.d("CanvasEditor", "[重命名组件] 修改组件名称: blockId=$blockId, newName=$newName")
        val view = state.currentView ?: return
        val target = (view.blocks.findBlockById(blockId) as? UIStudioBlock) ?: return
        val trimmed = newName.trim().ifBlank { target.id }
        if (trimmed == blockId) {
            state = state.copy(renamingBlockId = null)
            return
        }
        val updatedBlocks = updateBlockInTreeRecursively(view.blocks, blockId) {
            it.copy(id = trimmed)
        }.bindParents()
        val updatedPages = state.project?.studioPages?.map {
            if (it.id == view.id) it.copy(blocks = updatedBlocks) else it
        } ?: return
        state = state.copy(
            project = state.project?.copy(studioPages = updatedPages),
            selectedBlockId = if (state.selectedBlockId == blockId) trimmed else state.selectedBlockId,
            renamingBlockId = null,
            dirtyPageIds = state.dirtyPageIds + view.id
        )
        Toast.show("组件已重命名为: $trimmed", ToastType.SUCCESS)
    }

    fun startRenameBlock(blockId: String) {
        state = state.copy(renamingBlockId = blockId)
    }

    fun cancelRenameBlock() {
        state = state.copy(renamingBlockId = null)
    }

    /**
     * 一键切换所有组件边框的显隐状态（纯净视觉预览模式）。
     */
    fun toggleBlockBordersVisibility() {
        val nextVisible = !state.isBlockBordersVisible
        state = state.copy(isBlockBordersVisible = nextVisible)
        val tip = if (nextVisible) "已恢复图元边框显示" else "已隐藏图元边框 (纯净预览模式)"
        Toast.show(tip, ToastType.INFO)
    }
}
