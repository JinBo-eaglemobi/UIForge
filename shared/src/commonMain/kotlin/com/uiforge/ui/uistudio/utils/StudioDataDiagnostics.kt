package com.uiforge.ui.uistudio.utils

import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioNestingContract
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.service.game.GameUiLayoutSerializer
import com.uiforge.service.game.GameUiLayoutValidator
import com.uiforge.state.ui.ProjectState
import com.uiforge.ui.uistudio.model.UIStudioDataError
import com.uiforge.ui.uistudio.model.UIStudioDataErrorType

/**
 * UI Studio 工程数据健康与完整性诊断分析器。
 * 纯内存无损检测，用于在界面常驻提示任何异常数据状态。
 */
object StudioDataDiagnostics {

    /**
     * 对工程全部页面的图元引用关系与结构做深度扫描诊断。
     *
     * @param project 待检测的工程状态
     * @return 异常诊断列表（若数据完全健康则返回空列表）
     */
    fun diagnoseProject(project: ProjectState?): List<UIStudioDataError> {
        if (project == null) return emptyList()

        val pages = project.studioPages
        val pageIds = pages.map { it.id }.toSet()
        val allPagesMap = pages.associateBy { it.id }
        val errors = mutableListOf<UIStudioDataError>()

        fun scanBlock(block: UIStudioBlock, page: UIStudioPage, parentPath: String) {
            val currentPath = if (parentPath.isEmpty()) block.id else "$parentPath > ${block.id}"
            val targetId = block.targetPageId

            if (!targetId.isNullOrBlank()) {
                // 1. 检查引用的目标页面是否存在
                if (!pageIds.contains(targetId)) {
                    errors.add(
                        UIStudioDataError(
                            pageId = page.id,
                            pageName = page.id,
                            blockId = block.id,
                            targetPageId = targetId,
                            errorType = UIStudioDataErrorType.TARGET_PAGE_NOT_FOUND,
                            message = "视图「${page.id}」中的组件「$currentPath」引用的目标页面「$targetId」在工程中不存在"
                        )
                    )
                }

                // 2. 检查引用图元是否包含了冗余历史 children（含 LIST 静态 children）
                if (block.children.isNotEmpty()) {
                    val message = if (block.type == UIBlockType.LIST) {
                        "视图「${page.id}」中的 LIST「$currentPath」已引用独立页面「$targetId」，但仍包含 ${block.children.size} 个静态 children 配置数据（渲染时已全部忽略，请改用 defaultItem + listItems 列表数据，不阻碍界面继续渲染）"
                    } else {
                        "视图「${page.id}」中的组件「$currentPath」数据异常：已引用独立页面「$targetId」，但自身仍包含 ${block.children.size} 个历史子图元数据 (渲染时已全部忽略，不阻碍界面继续渲染)"
                    }
                    errors.add(
                        UIStudioDataError(
                            pageId = page.id,
                            pageName = page.id,
                            blockId = block.id,
                            targetPageId = targetId,
                            errorType = UIStudioDataErrorType.REFERENCE_WITH_CHILDREN,
                            message = message
                        )
                    )
                }
            }

            // 递归扫描子图元
            for (child in block.children) {
                scanBlock(child, page, currentPath)
            }
        }

        for (page in pages) {
            // 1. 基础引用完备性扫描
            for (rootBlock in page.blocks) {
                scanBlock(rootBlock, page, "")
            }

            // 2. 规范 S1/S2 扁平化架构契约扫描
            val nestingViolations = UIStudioNestingContract.checkPage(page)
            for (v in nestingViolations) {
                val errorType = when (v.type) {
                    UIStudioNestingContract.ViolationType.INLINE_PAGE_NESTED ->
                        UIStudioDataErrorType.INLINE_PAGE_NESTED
                    else ->
                        UIStudioDataErrorType.CONTRACT_CHILD_INVALID
                }
                errors.add(
                    UIStudioDataError(
                        pageId = page.id,
                        pageName = page.id,
                        blockId = v.blockId,
                        blockName = v.blockId,
                        targetPageId = null,
                        errorType = errorType,
                        message = "视图「${page.id}」：${v.message}"
                    )
                )
            }

            // 3. 统一布局校验器（Schema、拓扑结构、根配置与字段合法性，替代并覆盖原 checkPageRootConfigs）
            val pageJson = GameUiLayoutSerializer.serializePageToJson(
                page = page,
                assetNameMap = emptyMap(),
                allPagesMap = allPagesMap
            )
            val report = GameUiLayoutValidator.validatePage(
                pageId = page.id,
                root = pageJson
            )
            for (issue in report.issues) {
                val errorType = if (issue.severity == GameUiLayoutValidator.Severity.ERROR) {
                    UIStudioDataErrorType.LAYOUT_SCHEMA_ERROR
                } else {
                    UIStudioDataErrorType.LAYOUT_SCHEMA_WARNING
                }
                errors.add(
                    UIStudioDataError(
                        pageId = page.id,
                        pageName = page.id,
                        blockId = issue.path,
                        blockName = issue.rule,
                        targetPageId = null,
                        errorType = errorType,
                        message = "视图「${page.id}」${issue.format()}"
                    )
                )
            }
        }

        return errors
    }
}
