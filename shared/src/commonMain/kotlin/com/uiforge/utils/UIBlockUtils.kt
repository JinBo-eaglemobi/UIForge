package com.uiforge.utils

import androidx.compose.ui.geometry.Offset
import com.uiforge.model.ui.BaseBlock
import com.uiforge.model.ui.SerialRect

/**
 * 图元树通用算法工具集 (以 List<BaseBlock> 和 BaseBlock 的扩展方法形式提供)
 * 收拢项目中散落在多处的图元递归、命中、更新等纯算法逻辑，服务于 UI Studio 图元 ([UIStudioBlock])。
 */

/**
 * 双向父级引用自动递归接线 (Auto-Bind Parents)
 *
 * 遍历整棵模块树，将每个子节点的 parent 引用准确回填为其直接父级节点对象。
 * 用于从 JSON 反序列化加载后瞬间建立血缘树连接，赋能无参坐标转换。
 * 树重建基于 [BaseBlock.withParent] / [BaseBlock.withChildren] 协议，兼容任意具体子类。
 *
 * @param T 树内同质的具体图元类型（如 UIStudioBlock）
 * @param parent 当前层级模块的直接父级实例，根节点层级为 null
 * @return 完成父级双向引用的模块列表自身
 */
fun <T : BaseBlock> List<T>.bindParents(parent: T? = null): List<T> {
    @Suppress("UNCHECKED_CAST")
    return this.map { block ->
        // 树内类型同质，父级引用收敛转换安全
        val boundBlock = block.withParent(parent) as T
        @Suppress("UNCHECKED_CAST")
        val boundChildren = (boundBlock.children as List<T>).bindParents(boundBlock)
        boundBlock.withChildren(boundChildren) as T
    }
}

/**
 * 递归遍历模块树，通过 ID 检索对应的图元。
 *
 * @param id 目标模块的唯一标识符
 * @return 匹配的图元实例。若未找到则返回 null
 */
fun List<BaseBlock>.findBlockById(id: String): BaseBlock? {
    for (block in this) {
        if (block.id == id) return block
        val found = block.children.findBlockById(id)
        if (found != null) return found
    }
    return null
}

/**
 * 递归遍历模块树，查找目标模块的父模块 ID。
 *
 * @param targetId 目标模块的唯一标识符
 * @param currentParentId 当前级别的父模块 ID (递归累计使用)
 * @return 父模块的 ID 标识符。若未找到或其本身是顶层模块，则返回 null
 */
fun List<BaseBlock>.findParentBlockId(targetId: String, currentParentId: String? = null): String? {
    for (block in this) {
        if (block.id == targetId) return currentParentId
        val found = block.children.findParentBlockId(targetId, block.id)
        if (found != null) return found
    }
    return null
}

/**
 * 递归更新模块列表中的指定模块。
 * 树重建基于 [BaseBlock.withChildren] 协议，兼容任意具体子类。
 *
 * @param T 树内同质的具体图元类型（UIBlock 或 UIStudioBlock）
 * @param blockId 目标模块的唯一标识符
 * @param transform 对目标模块进行修改转换的 Lambda 函数
 * @return 更新后的模块列表（全新不可变列表副本）
 */
fun <T : BaseBlock> List<T>.updateBlockInList(blockId: String, transform: (T) -> T): List<T> {
    @Suppress("UNCHECKED_CAST")
    return this.map { block ->
        if (block.id == blockId) {
            transform(block)
        } else {
            val newChildren = (block.children as List<T>).updateBlockInList(blockId, transform)
            if (newChildren !== block.children) {
                block.withChildren(newChildren) as T
            } else {
                block
            }
        }
    }
}

/**
 * 递归计算指定模块在当前画布上的全局绝对逻辑位置。
 * 由于图元树中 bounds 存储的通常是相对于直接父容器的相对偏移量，因此需要向下累计父级的坐标以得出绝对坐标。
 *
 * @param id 目标模块唯一标识符
 * @param currentX 递归调用中累计传递的绝对 X 逻辑坐标
 * @param currentY 递归调用中累计传递的绝对 Y 逻辑坐标
 * @return 目标模块的绝对坐标 Offset。如果未找到该模块则返回 null
 */
fun List<BaseBlock>.calculateBlockAbsolutePosition(id: String, currentX: Float = 0f, currentY: Float = 0f): Offset? {
    for (block in this) {
        val absX = currentX + block.bounds.left
        val absY = currentY + block.bounds.top
        if (block.id == id) return Offset(absX, absY)
        val found = block.children.calculateBlockAbsolutePosition(id, absX, absY)
        if (found != null) return found
    }
    return null
}

/**
 * 递归计算指定模块在当前画布上的全局绝对逻辑矩形 (SerialRect)。
 *
 * @param id 目标模块唯一标识符
 * @return 目标模块的绝对矩形。如果未找到该模块则返回 null
 */
fun List<BaseBlock>.calculateBlockAbsoluteBounds(id: String): SerialRect? {
    val block = this.findBlockById(id) ?: return null
    val absPos = this.calculateBlockAbsolutePosition(id) ?: Offset.Zero
    val w = kotlin.math.abs(block.bounds.width)
    val h = kotlin.math.abs(block.bounds.height)
    return SerialRect(absPos.x, absPos.y, absPos.x + w, absPos.y + h)
}

/**
 * 递归计算指定模块的父级容器在当前画布上的全局绝对逻辑偏移量 (Offset)。
 * 若模块为顶层根模块，则返回 Offset.Zero。
 *
 * @param id 目标模块唯一标识符
 * @return 父级累计绝对逻辑偏移量 Offset
 */
fun List<BaseBlock>.calculateBlockParentOffset(id: String): Offset {
    val parentId = this.findParentBlockId(id) ?: return Offset.Zero
    return this.calculateBlockAbsolutePosition(parentId) ?: Offset.Zero
}

/**
 * 精确查找手势点击位置（逻辑坐标）所命中的最上层图元。
 * 命中范围受编辑上下文严格限制：全局模式仅命中顶层根模块；组编辑模式仅命中该组的直接子模块。
 *
 * @param lx 点击位置的逻辑 X 坐标（已排除画布本身的缩放与绝对物理偏移）
 * @param ly 点击位置的逻辑 Y 坐标
 * @param editingGroupId 当前激活隔离编辑的组 ID。若为 null，则仅在顶层根模块中命中
 * @return 命中的图元实例。若没有任何图层命中则返回 null
 */
fun List<BaseBlock>.findHitBlock(lx: Float, ly: Float, editingGroupId: String?): BaseBlock? {
    if (editingGroupId == null) {
        // 全局模式：仅检索顶层根模块命中 (根模块父偏移恒为 0，直接用自身 bounds 判定)。
        // 深层子模块严禁穿透直接选中，必须先双击进入组编辑模式 (editingGroupId) 后方可逐层选中
        for (i in indices.reversed()) {
            val block = this[i]
            if (!block.isVisible || block.isLocked) continue
            if (lx in block.bounds.left..block.bounds.right && ly in block.bounds.top..block.bounds.bottom) return block
        }
        return null
    }
    // 隔离编辑模式下：仅在被编辑的隔离组 of 子元素列表中检索命中
    val targetGroup = this.findBlockById(editingGroupId) ?: return null
    val groupAbsPos = this.calculateBlockAbsolutePosition(editingGroupId) ?: Offset.Zero
    for (i in targetGroup.children.indices.reversed()) {
        val child = targetGroup.children[i]
        if (!child.isVisible || child.isLocked) continue
        val absL = groupAbsPos.x + child.bounds.left
        val absT = groupAbsPos.y + child.bounds.top
        val absR = groupAbsPos.x + child.bounds.right
        val absB = groupAbsPos.y + child.bounds.bottom
        if (lx >= absL && lx <= absR && ly >= absT && ly <= absB) return child
    }
    // 如果子元素都没命中，但点击点落在了未锁定且可见的组容器本身的 bounds 内，则返回组容器本身
    if (!targetGroup.isLocked && targetGroup.isVisible) {
        val gL = groupAbsPos.x
        val gT = groupAbsPos.y
        val gR = groupAbsPos.x + targetGroup.bounds.width
        val gB = groupAbsPos.y + targetGroup.bounds.height
        if (lx >= gL && lx <= gR && ly >= gT && ly <= gB) return targetGroup
    }
    return null
}

/**
 * 在当前编辑作用域的直接图元列表中执行命中检测（仅以各图元自身 [BaseBlock.bounds] 作为命中范围，不展开/透传嵌套子图元或引用页面）。
 *
 * @param logicalX 画布逻辑 X 坐标（.dp）
 * @param logicalY 画布逻辑 Y 坐标（.dp）
 * @param includeLockedFallback 当未命中任何未锁定图元时，是否允许回退命中已锁定且可见的图元（如右键上下文菜单场景）
 * @param prioritizedBlockId 若非空且对应图元可见，在各自优先级分组内优先命中该置顶图元（对应画布「选中置顶」视觉状态）
 * @return 命中的直接作用域图元；无命中时返回 null
 */
fun <T : BaseBlock> List<T>.findDirectScopeHitBlock(
    logicalX: Float,
    logicalY: Float,
    includeLockedFallback: Boolean = false,
    prioritizedBlockId: String? = null
): T? {
    fun T.containsPoint(): Boolean =
        logicalX >= bounds.left && logicalX <= bounds.right &&
            logicalY >= bounds.top && logicalY <= bounds.bottom

    if (!prioritizedBlockId.isNullOrBlank()) {
        val prioritized = firstOrNull { it.id == prioritizedBlockId && it.isVisible && !it.isLocked && it.containsPoint() }
        if (prioritized != null) return prioritized
    }

    val unlockedHit = findLast { it.isVisible && !it.isLocked && it.containsPoint() }
    if (unlockedHit != null || !includeLockedFallback) return unlockedHit

    if (!prioritizedBlockId.isNullOrBlank()) {
        val prioritizedLocked = firstOrNull { it.id == prioritizedBlockId && it.isVisible && it.containsPoint() }
        if (prioritizedLocked != null) return prioritizedLocked
    }

    return findLast { it.isVisible && it.containsPoint() }
}

/**
 * 递归判断指定的父图层是否包含（或其自身就是）目标子图层 ID。
 *
 * @param targetId 需匹配的后代子组件的 ID 标识符
 * @return true 表示存在该包含关系，false 表示不包含
 */
fun BaseBlock.containsBlock(targetId: String): Boolean {
    if (this.id == targetId) return true
    return this.children.any { it.containsBlock(targetId) }
}

/**
 * 判断特定模块在隔离编辑模式下是否应该呈现半透明虚化（Dim）状态。
 * 当隔离编辑某一组件组时，只有该组件本身以及它的所有后代子图层显示高亮，画布上的其他非相关组件都要进行灰暗置度处理。
 *
 * @param editingGroupId 当前处于隔离编辑的组 ID。若为 null，则处于全局普通编辑，所有图层正常显示
 * @return true 代表需要将图层变暗虚化，false 代表正常高亮渲染
 */
fun BaseBlock.shouldDim(editingGroupId: String?): Boolean {
    if (editingGroupId == null) return false
    if (this.id == editingGroupId) return false
    return !this.containsBlock(editingGroupId)
}
