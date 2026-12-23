package com.uiforge.model.ui

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * UI Studio 页面扁平化架构契约注册表（单一事实源）。
 *
 * 规范 S1：界面级复合单元必须拆分为独立页面并通过 targetPageId 引用，
 *          无引用的 COMPONENT 禁止 children；
 * 规范 S2：仅官方复合组件（BUTTON/PROGRESS_BAR/SLIDER/SCROLL_BAR）允许携带子节点；
 *          BUTTON/PB/SLIDER/SB 的子节点必须为叶子图元（受限类型另有契约命名约束）；
 *          LIST 禁止携带静态 children（列表项请统一使用 defaultItem + properties.listItems）；
 * 规范 S3：控制器与动效仅允许页面根声明（Root-Only），图元层禁止；
 *          页面根 controllers/transitions 以 JsonObject 原样保真承载，轻量校验防悬空。
 *
 * AI 写入校验、人工编辑拦截、常驻诊断与一键修复全通道统一复用本注册表。
 */
object UIStudioNestingContract {

    /**
     * 契约违规分类枚举
     */
    enum class ViolationType {
        /** 无外连引用的内嵌组件携带子树（界面级复合单元被内联，最严重） */
        INLINE_PAGE_NESTED,
        /** 非白名单类型的图元携带 children（如 TEXT/IMAGE/LIST 内嵌子节点） */
        NESTED_CHILD_OUT_OF_CONTRACT,
        /** 契约子节点不是叶子图元（BUTTON/PB/SLIDER/SB 的子节点二次嵌套） */
        CONTRACT_CHILD_NOT_LEAF,
        /** 进度条/滑条/滚动条的子节点命名不在契约集合内 */
        CONTRACT_CHILD_ILLEGAL_NAME,
        /** 契约子节点数量超上限（BUTTON ≤ 8） */
        CONTRACT_CHILD_OVERFLOW,
        /** 页面根 controllers/transitions 配置非法（缺 name/pages/items 等必填字段） */
        ROOT_CONFIG_INVALID,
        /** transition 动作项的 target 未命中页面内任何图元（动效悬空） */
        TRANSITION_TARGET_MISSING
    }

    /**
     * 单项契约违规记录
     */
    data class Violation(
        val type: ViolationType,
        val pageId: String,
        val blockId: String,
        val blockPath: String,
        val childCount: Int,
        val message: String
    )

    /** BUTTON 契约子节点命名自由（装饰叶子），仅限数量上限 */
    const val FREE_FORM_CHILD_MAX = 8

    /** LIST 预置 item 数量上限（防数据膨胀，对齐导出契约规范） */
    const val LIST_ITEM_MAX = 30

    /** 契约命名受限类型的子节点契约集合（引擎按名装配 bar/grip/title 等） */
    val CONTRACT_CHILD_IDS: Map<UIBlockType, Set<String>> = mapOf(
        UIBlockType.PROGRESS_BAR to setOf("bar", "bar_v", "title"),
        UIBlockType.SLIDER to setOf("bar", "bar_v", "grip", "title"),
        UIBlockType.SCROLL_BAR to setOf("grip", "bar", "arrow1", "arrow2", "title")
    )

    /**
     * 判断图元类型是否属于"允许携带子节点的官方组件白名单"
     */
    fun allowsContractChildren(type: UIBlockType): Boolean = when (type) {
        UIBlockType.PROGRESS_BAR, UIBlockType.SLIDER,
        UIBlockType.SCROLL_BAR,
        UIBlockType.GROUP, UIBlockType.FLEXBOX,
        UIBlockType.LABEL, UIBlockType.TREE -> true
        else -> false
    }

    /**
     * 判断某图元当前是否处于"可被一键修复器自动拆分"的违规嵌套状态。
     *
     * @param isListItemChild 兼容保留参数（已废弃，不再豁免 LIST item 位）
     */
    fun isAutoFixable(
        block: UIStudioBlock,
        @Suppress("UNUSED_PARAMETER") isListItemChild: Boolean = false
    ): Boolean =
        block.targetPageId.isNullOrBlank() &&
            (block.type == UIBlockType.COMPONENT || block.type == UIBlockType.BUTTON) &&
            block.children.isNotEmpty()

    /**
     * 整页递归契约扫描。
     *
     * 聚合策略：报最外层违规容器，其子树不再重复报嵌套违规，避免横幅条目爆炸；
     * 深层节点将由修复器迭代收敛拆分。
     */
    fun checkPage(page: UIStudioPage): List<Violation> {
        val violations = mutableListOf<Violation>()

        fun scan(block: UIStudioBlock, parentPath: String) {
            val currentPath = if (parentPath.isEmpty()) block.id else "$parentPath > ${block.id}"
            val type = block.type
            val hasChildren = block.children.isNotEmpty()

            if (hasChildren && block.targetPageId.isNullOrBlank()) {
                when {
                    // S1 核心红线：无引用 COMPONENT 内联子界面
                    type == UIBlockType.COMPONENT -> {
                        violations.add(
                            Violation(
                                ViolationType.INLINE_PAGE_NESTED, page.id, block.id, currentPath,
                                block.children.size,
                                "组件「$currentPath」为无外连引用的内嵌界面单元（含 ${block.children.size} 个子图元）。" +
                                    "架构红线：界面级复合单元必须拆分为独立页面并通过 targetPageId 引用，禁止在当前页面内内联子页面数据"
                            )
                        )
                        return // 聚合：不再向其子树递归报嵌套违规
                    }
                    type == UIBlockType.BUTTON -> {
                        violations.add(
                            Violation(
                                ViolationType.INLINE_PAGE_NESTED, page.id, block.id, currentPath,
                                block.children.size,
                                "BUTTON「$currentPath」不允许内嵌多图子节点（含 ${block.children.size} 个）。复合按钮请拆分为 extensionType = BUTTON 的独立自定义组件页面并通过 targetPageId 引用"
                            )
                        )
                        return
                    }
                    // S2：非白名单类型禁止 children（含 LIST 静态 children）
                    !allowsContractChildren(type) -> {
                        val msg = if (type == UIBlockType.LIST) {
                            "LIST「$currentPath」包含 ${block.children.size} 个静态 children 配置数据，已全部忽略（请改用 defaultItem + listItems 列表数据），不阻碍界面渲染"
                        } else {
                            "类型为 ${type.name} 的图元「$currentPath」不允许内嵌子图元（仅 PROGRESS_BAR/SLIDER/SCROLL_BAR/GROUP/FLEXBOX/LABEL/TREE 契约子节点或容器允许）"
                        }
                        violations.add(
                            Violation(
                                ViolationType.NESTED_CHILD_OUT_OF_CONTRACT, page.id, block.id, currentPath,
                                block.children.size,
                                msg
                            )
                        )
                        return
                    }
                    // S2：PB/SLIDER/SB 等受限官方复合组件的契约子节点必须全为叶子
                    type !in setOf(UIBlockType.GROUP, UIBlockType.FLEXBOX, UIBlockType.TREE) &&
                        block.children.any { it.children.isNotEmpty() } -> {
                        violations.add(
                            Violation(
                                ViolationType.CONTRACT_CHILD_NOT_LEAF, page.id, block.id, currentPath,
                                block.children.size,
                                "官方复合组件「$currentPath」的契约子节点必须为叶子图元，检测到二次嵌套子树"
                            )
                        )
                        return
                    }
                    // S2：契约命名约束（仅 PB/SLIDER/SB 受限类型）
                    CONTRACT_CHILD_IDS.containsKey(type) -> {
                        val legal = CONTRACT_CHILD_IDS.getValue(type)
                        val illegal = block.children.filter { it.id !in legal }
                        if (illegal.isNotEmpty()) {
                            violations.add(
                                Violation(
                                    ViolationType.CONTRACT_CHILD_ILLEGAL_NAME, page.id, block.id, currentPath,
                                    block.children.size,
                                    "复合组件「$currentPath」(${type.name}) 包含非契约子节点: ${illegal.map { it.id }} (合法契约集合: $legal)"
                                )
                            )
                            return
                        }
                    }
                }
                // S2：数量上限（受限组件 ≤ 8，容器类型除外）
                if (type !in setOf(UIBlockType.GROUP, UIBlockType.FLEXBOX, UIBlockType.TREE) &&
                    block.children.size > FREE_FORM_CHILD_MAX
                ) {
                    violations.add(
                        Violation(
                            ViolationType.CONTRACT_CHILD_OVERFLOW, page.id, block.id, currentPath,
                            block.children.size,
                            "组件「$currentPath」子节点数量 (${block.children.size}) 超过上限 $FREE_FORM_CHILD_MAX"
                        )
                    )
                    return
                }
            }
            // 合法容器或叶子：继续递归校验子节点
            block.children.forEach { scan(it, currentPath) }
        }

        page.blocks.forEach { scan(it, "") }
        return violations
    }

    /**
     * S3 页面根 controllers/transitions 轻量校验。
     *
     * ① controller 必须含非空 name 与 pages 数组；
     * ② transition 必须含非空 name 与 items 数组，且每个动作项的 target 命中页面内图元 id（防动效悬空）。
     */
    fun checkPageRootConfigs(page: UIStudioPage): List<Violation> {
        val violations = mutableListOf<Violation>()
        val allBlockIds = mutableSetOf<String>()
        fun collectIds(blocks: List<UIStudioBlock>) {
            blocks.forEach {
                allBlockIds.add(it.id)
                collectIds(it.children)
            }
        }
        collectIds(page.blocks)

        for ((idx, ctrl) in page.controllers.withIndex()) {
            val name = ctrl["name"]?.jsonPrimitive?.contentOrNull
            val pagesArr = ctrl["pages"]?.jsonArray
            if (name.isNullOrBlank() || pagesArr.isNullOrEmpty()) {
                violations.add(
                    Violation(
                        ViolationType.ROOT_CONFIG_INVALID, page.id, "controllers[$idx]", "controllers[$idx]", 0,
                        "页面「${page.id}」根控制器 controllers[$idx] 缺少必填的 name 或 pages 字段（对齐 UIFactory 契约）"
                    )
                )
            }
        }

        for ((tIdx, trans) in page.transitions.withIndex()) {
            val transName = trans["name"]?.jsonPrimitive?.contentOrNull
            if (transName.isNullOrBlank()) {
                violations.add(
                    Violation(
                        ViolationType.ROOT_CONFIG_INVALID, page.id, "transitions[$tIdx]", "transitions[$tIdx]", 0,
                        "页面「${page.id}」根动效 transitions[$tIdx] 缺少必填的 name 字段"
                    )
                )
                continue
            }
            val items = trans["items"]?.jsonArray
            if (items.isNullOrEmpty()) {
                violations.add(
                    Violation(
                        ViolationType.ROOT_CONFIG_INVALID, page.id, "transitions[$tIdx]", transName, 0,
                        "页面「${page.id}」根动效「$transName」的 items 列表为空"
                    )
                )
                continue
            }
            for (itemEl in items) {
                val itemObj = itemEl as? JsonObject ?: continue
                val target = itemObj["target"]?.jsonPrimitive?.contentOrNull
                if (target.isNullOrBlank() || target !in allBlockIds) {
                    violations.add(
                        Violation(
                            ViolationType.TRANSITION_TARGET_MISSING, page.id, "transitions[$tIdx]", transName, 1,
                            "页面「${page.id}」动效「$transName」的动作项 target '$target' 未命中页面内任何图元（动效悬空）"
                        )
                    )
                }
            }
        }

        return violations
    }
}
