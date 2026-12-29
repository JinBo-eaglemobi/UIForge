package com.uiforge.ui.uistudio.delegate

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import com.uiforge.model.ui.BlockRelation
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.uistudio.UIStudioLayoutConfig
import com.uiforge.ui.uistudio.UIStudioState
import com.uiforge.utils.AppLogger
import com.uiforge.utils.Toast
import com.uiforge.utils.bindParents
import com.uiforge.utils.findBlockById

/**
 * UI Studio 动效与控制器领域委托 (MotionControllerDelegate)。
 *
 * 专职承载：
 * 1. 页面级状态机控制器 (controllers) 的增删改查、状态页选择与扩充；
 * 2. 图元级关联规则 (relations) 的配置、跨图元复制/粘贴与目标管理；
 * 3. 页面级动效与时间轴 (transitions) 的管理、游标控制、播放调度与高度持久化。
 *
 * 变更契约：
 * - 所有涉及页面根或图元属性的结构性变更均需同步标记当前视图为脏 (dirtyPageIds)，
 *   并在变更前通过 [saveSnapshot] 记录历史撤销栈；
 * - 纯时间轴游标与播放瞬态状态仅变更 UIStudioState 瞬时字段，避免不必要的持久化标脏；
 * - 时间轴面板高度百分比变更时联动触发工作台布局持久化回调 [onSaveWorkspaceLayout]。
 */
class MotionControllerDelegate(
    private val getState: () -> UIStudioState,
    private val setState: (UIStudioState) -> Unit,
    private val scope: CoroutineScope,
    private val saveSnapshot: (String) -> Unit = {},
    private val onSaveWorkspaceLayout: () -> Unit = {}
) {
    /** 桥接属性：与宿主共享同一份 UIStudioState，实现方法体响应式状态驱动 */
    private var state: UIStudioState
        get() = getState()
        set(value) = setState(value)

    /** 本地布局配置缓存副本，用于记忆时间轴高度等局部工作区参数 */
    var layoutConfig: UIStudioLayoutConfig = UIStudioLayoutConfig()
        private set

    /** 当前时间轴面板高度归一化比例（在 0.16f..0.50f 之间安全钳位） */
    var timelineHeightRatio: Float = 0.28f
        private set

    var copiedController: JsonObject? by mutableStateOf(null)
        private set

    var editingController: JsonObject? by mutableStateOf(null)
        private set

    fun openControllerEditor(controller: JsonObject) {
        editingController = controller
    }

    fun closeControllerEditor() {
        editingController = null
    }

    // ==========================================
    // 1. 控制器 (controllers) 域
    // ==========================================

    /**
     * 切换指定控制器的当前激活页面索引 (selectedIndex)。
     */
    fun selectControllerPage(controllerName: String, pageIndex: Int) {
        updateCurrentPage(snapshotLabel = null, markDirty = false) { page ->
            val updatedControllers = page.controllers.map { ctrl ->
                val name = ctrl["name"]?.jsonPrimitive?.contentOrNull
                if (name == controllerName) {
                    buildJsonObject {
                        ctrl.forEach { (k, v) ->
                            if (k == "selectedIndex") {
                                put("selectedIndex", pageIndex)
                            } else {
                                put(k, v)
                            }
                        }
                        if (!ctrl.containsKey("selectedIndex")) {
                            put("selectedIndex", pageIndex)
                        }
                    }
                } else {
                    ctrl
                }
            }
            page.copy(controllers = updatedControllers)
        }
    }

    /**
     * 向当前活跃视图添加一个新的页面根控制器。
     */
    fun addController(name: String) {
        AppLogger.d("MotionController", "[添加控制器] 创建新控制器: name=$name")
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return
        val currentView = state.currentView ?: return
        val alreadyExists = currentView.controllers.any {
            it["name"]?.jsonPrimitive?.contentOrNull == trimmedName
        }
        if (alreadyExists) {
            Toast.show("控制器「$trimmedName」已存在", ToastType.WARNING)
            return
        }

        updateCurrentPage(snapshotLabel = "添加控制器") { page ->
            val newController = buildJsonObject {
                put("name", trimmedName)
                put("pages", buildJsonArray {
                    add(JsonPrimitive("0"))
                    add(JsonPrimitive("1"))
                })
                put("selectedIndex", 0)
            }
            page.copy(controllers = page.controllers + newController)
        }
    }

    /**
     * 从当前活跃视图中删除指定名称的控制器。
     */
    fun deleteController(controllerName: String) {
        AppLogger.d("MotionController", "[删除控制器] 删除控制器: name=$controllerName")
        val currentView = state.currentView ?: return
        val exists = currentView.controllers.any {
            it["name"]?.jsonPrimitive?.contentOrNull == controllerName
        }
        if (!exists) return

        updateCurrentPage(snapshotLabel = "删除控制器") { page ->
            val updatedControllers = page.controllers.filterNot {
                it["name"]?.jsonPrimitive?.contentOrNull == controllerName
            }
            page.copy(controllers = updatedControllers)
        }
    }

    fun copyController(controller: JsonObject) {
        copiedController = controller
        Toast.show("已复制控制器配置")
    }

    /**
     * 整体更新指定控制器的配置（用于「修改控制器」弹窗保存）。
     * 返回 true 表示保存成功；名称为空或与其他控制器重名时返回 false。
     */
    fun updateController(oldName: String, updated: JsonObject): Boolean {
        val newName = updated["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (newName.isEmpty()) {
            Toast.show("控制器名称不能为空", ToastType.WARNING)
            return false
        }
        val currentView = state.currentView ?: return false
        if (newName != oldName && currentView.controllers.any {
                it["name"]?.jsonPrimitive?.contentOrNull == newName
            }
        ) {
            Toast.show("控制器名称「$newName」已存在", ToastType.WARNING)
            return false
        }
        updateCurrentPage(snapshotLabel = "修改控制器") { page ->
            val updatedControllers = page.controllers.map { ctrl ->
                if (ctrl["name"]?.jsonPrimitive?.contentOrNull == oldName) {
                    updated
                } else {
                    ctrl
                }
            }
            page.copy(controllers = updatedControllers)
        }
        return true
    }

    /**
     * 重命名指定控制器，保持其页面与动作配置不变。
     */
    fun renameController(oldName: String, newName: String) {
        AppLogger.d("MotionController", "[重命名控制器] 重命名控制器: oldName=$oldName, newName=$newName")
        val trimmedNewName = newName.trim()
        if (trimmedNewName.isEmpty() || trimmedNewName == oldName) return
        val currentView = state.currentView ?: return
        val duplicate = currentView.controllers.any {
            it["name"]?.jsonPrimitive?.contentOrNull == trimmedNewName
        }
        if (duplicate) {
            Toast.show("控制器名称「$trimmedNewName」已存在", ToastType.WARNING)
            return
        }

        updateCurrentPage(snapshotLabel = "重命名控制器") { page ->
            val updatedControllers = page.controllers.map { ctrl ->
                if (ctrl["name"]?.jsonPrimitive?.contentOrNull == oldName) {
                    buildJsonObject {
                        ctrl.forEach { (k, v) ->
                            if (k == "name") {
                                put("name", trimmedNewName)
                            } else {
                                put(k, v)
                            }
                        }
                    }
                } else {
                    ctrl
                }
            }
            page.copy(controllers = updatedControllers)
        }
    }

    /**
     * 为指定控制器扩充一个新的状态页分支。
     */
    fun addControllerPage(controllerName: String, pageLabel: String) {
        AppLogger.d("MotionController", "[添加状态页] 扩充控制器状态页: controllerName=$controllerName, pageLabel=$pageLabel")
        val trimmedLabel = pageLabel.trim()
        if (trimmedLabel.isEmpty()) return

        updateCurrentPage(snapshotLabel = "添加控制器状态页") { page ->
            val updatedControllers = page.controllers.map { ctrl ->
                if (ctrl["name"]?.jsonPrimitive?.contentOrNull == controllerName) {
                    val existingPages = ctrl["pages"]?.jsonArray?.toList().orEmpty()
                    val newPages = existingPages + JsonPrimitive(trimmedLabel)
                    buildJsonObject {
                        ctrl.forEach { (k, v) ->
                            if (k == "pages") {
                                put("pages", JsonArray(newPages))
                            } else {
                                put(k, v)
                            }
                        }
                        if (!ctrl.containsKey("pages")) {
                            put("pages", JsonArray(newPages))
                        }
                    }
                } else {
                    ctrl
                }
            }
            page.copy(controllers = updatedControllers)
        }
    }

    /**
     * 整体覆写指定图元节点的控制器联动规则列表 (gears)。
     */
    fun updateBlockGears(blockId: String, gears: List<JsonObject>) {
        updateCurrentPage(snapshotLabel = "更新控制器联动") { page ->
            val updatedBlocks = updateBlockInTreeRecursively(page.blocks, blockId) { block ->
                block.copy(gears = gears)
            }.bindParents()
            page.copy(blocks = updatedBlocks)
        }
    }

    // ==========================================
    // 2. 关联 (relations) 域
    // ==========================================

    /**
     * 整体覆写指定图元节点的关联规则列表（递归支持嵌套容器子块）。
     */
    fun updateBlockRelations(blockId: String, relations: List<BlockRelation>) {
        updateCurrentPage(snapshotLabel = "更新关联规则") { page ->
            val updatedBlocks = updateBlockInTreeRecursively(page.blocks, blockId) { block ->
                block.copy(relations = relations)
            }.bindParents()
            page.copy(blocks = updatedBlocks)
        }
    }

    /**
     * 将指定图元节点的关联规则集合暂存至剪贴板快照 (state.copiedRelations)。
     */
    fun copyBlockRelations(blockId: String) {
        val currentView = state.currentView ?: return
        val block = currentView.blocks.findBlockById(blockId) as? UIStudioBlock ?: return
        state = state.copy(copiedRelations = block.relations)
        Toast.show("已复制关联规则")
    }

    /**
     * 将剪贴板中的关联规则快照应用覆写到目标图元节点。
     */
    fun pasteBlockRelations(blockId: String) {
        val copied = state.copiedRelations ?: return
        updateCurrentPage(snapshotLabel = "粘贴关联规则") { page ->
            val updatedBlocks = updateBlockInTreeRecursively(page.blocks, blockId) { block ->
                block.copy(relations = copied)
            }.bindParents()
            page.copy(blocks = updatedBlocks)
        }
        Toast.show("已粘贴关联规则")
    }

    /**
     * 为目标图元添加一个新的关联目标 (targetId)。若已存在则忽略。
     */
    fun addBlockRelationTarget(blockId: String, targetId: String) {
        updateCurrentPage(snapshotLabel = "添加关联目标") { page ->
            val updatedBlocks = updateBlockInTreeRecursively(page.blocks, blockId) { block ->
                if (block.relations.any { it.targetId == targetId }) {
                    block
                } else {
                    block.copy(relations = block.relations + BlockRelation(targetId = targetId))
                }
            }.bindParents()
            page.copy(blocks = updatedBlocks)
        }
    }

    /**
     * 移除目标图元上指向特定 targetId 的关联定义。
     */
    fun removeBlockRelationTarget(blockId: String, targetId: String) {
        updateCurrentPage(snapshotLabel = "移除关联目标") { page ->
            val updatedBlocks = updateBlockInTreeRecursively(page.blocks, blockId) { block ->
                block.copy(relations = block.relations.filterNot { it.targetId == targetId })
            }.bindParents()
            page.copy(blocks = updatedBlocks)
        }
    }

    // ==========================================
    // 3. 动画与时间轴 (transitions) 域
    // ==========================================

    /**
     * 向当前活跃视图声明一个全新的根动效 (transition)。
     */
    fun addTransition(name: String) {
        AppLogger.d("MotionController", "[添加动效] 创建新动效: name=$name")
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return
        val currentView = state.currentView ?: return
        val alreadyExists = currentView.transitions.any {
            it["name"]?.jsonPrimitive?.contentOrNull == trimmedName
        }
        if (alreadyExists) {
            Toast.show("动效「$trimmedName」已存在", ToastType.WARNING)
            return
        }

        updateCurrentPage(snapshotLabel = "添加动效") { page ->
            val newTransition = buildJsonObject {
                put("name", trimmedName)
                put("autoPlay", false)
                put("items", buildJsonArray {})
            }
            page.copy(transitions = page.transitions + newTransition)
        }
    }

    /**
     * 从当前活跃视图中删除指定动效；若当前时间轴正打开此动效则联动关闭时间轴。
     */
    fun deleteTransition(name: String) {
        AppLogger.d("MotionController", "[删除动效] 删除动效: name=$name")
        val currentView = state.currentView ?: return
        val exists = currentView.transitions.any {
            it["name"]?.jsonPrimitive?.contentOrNull == name
        }
        if (!exists) return

        if (state.editingTransitionName == name) {
            state = state.copy(editingTransitionName = null, isTimelinePlaying = false)
        }

        updateCurrentPage(snapshotLabel = "删除动效") { page ->
            val updatedTransitions = page.transitions.filterNot {
                it["name"]?.jsonPrimitive?.contentOrNull == name
            }
            page.copy(transitions = updatedTransitions)
        }
    }

    /**
     * 开启底部时间轴面板并载入指定的动效过渡。
     */
    fun openTimeline(transitionName: String) {
        state = state.copy(
            editingTransitionName = transitionName,
            timelinePlayheadSec = 0f,
            isTimelinePlaying = false
        )
    }

    /**
     * 关闭当前时间轴面板并停止动效预览播放。
     */
    fun closeTimeline() {
        state = state.copy(
            editingTransitionName = null,
            isTimelinePlaying = false
        )
    }

    /**
     * 设置时间轴播放指针游标秒数。
     */
    fun setTimelinePlayhead(sec: Float) {
        state = state.copy(timelinePlayheadSec = sec.coerceAtLeast(0f))
    }

    /**
     * 调整时间轴刻度横向缩放比例。
     */
    fun setTimelineScale(scale: Float) {
        state = state.copy(timelineScale = scale.coerceIn(0.1f, 10f))
    }

    /**
     * 切换时间轴实时播放/暂停状态。
     */
    fun toggleTimelinePlaying() {
        state = state.copy(isTimelinePlaying = !state.isTimelinePlaying)
    }

    /**
     * 显式设定时间轴播放状态。
     */
    fun setTimelinePlaying(playing: Boolean) {
        state = state.copy(isTimelinePlaying = playing)
    }

    /**
     * 调整时间轴面板高度占视口比例并触发持久化落盘。
     */
    fun updateTimelineHeightRatio(ratio: Float) {
        val clamped = ratio.coerceIn(0.16f, 0.50f)
        layoutConfig = layoutConfig.copy(timelineHeightRatio = clamped)
        timelineHeightRatio = clamped
        onSaveWorkspaceLayout()
    }

    // ==========================================
    // 内部通用助手
    // ==========================================

    /**
     * 核心更新 helper：对当前活跃视图执行纯函数变换，并将更新后的页面同步回工程与状态树，
     * 同时触发标脏；可选在变更前写入撤销快照。
     */
    private inline fun updateCurrentPage(
        snapshotLabel: String? = null,
        markDirty: Boolean = true,
        transform: (UIStudioPage) -> UIStudioPage
    ) {
        val currentView = state.currentView ?: return
        val proj = state.project ?: return

        if (snapshotLabel != null) {
            saveSnapshot(snapshotLabel)
        }

        val updatedPage = transform(currentView)
        val updatedPages = proj.studioPages.map { page ->
            if (page.id == currentView.id) updatedPage else page
        }

        state = state.copy(
            project = proj.copy(studioPages = updatedPages),
            dirtyPageIds = if (markDirty) state.dirtyPageIds + currentView.id else state.dirtyPageIds
        )
    }

    /**
     * 递归遍历图元树查找并更新目标图元。
     */
    private fun updateBlockInTreeRecursively(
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
}
