package com.uiforge.ui.uistudio.utils

import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIPageExtensionType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioNestingContract
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.service.game.GameUiLayoutSerializer
import com.uiforge.service.game.GameUiLayoutValidator
import com.uiforge.state.ui.ProjectState
import com.uiforge.ui.uistudio.model.UIAssetLibrary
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
     * @param assetLibrary 素材库（可空，传入时支持图片超限检测）
     * @return 异常诊断列表（若数据完全健康则返回空列表）
     */
    fun diagnoseProject(project: ProjectState?, assetLibrary: UIAssetLibrary? = null): List<UIStudioDataError> {
        if (project == null) return emptyList()

        val pages = project.studioPages
        val pagesById = pages.associateBy { it.id }
        val assetsByHash = assetLibrary?.items?.associateBy { it.hash }.orEmpty()
        val errors = mutableListOf<UIStudioDataError>()

        fun scanBlock(block: UIStudioBlock, page: UIStudioPage, parentPath: String) {
            val currentPath = if (parentPath.isEmpty()) block.id else "$parentPath > ${block.id}"
            val targetId = block.targetPageId

            if (!targetId.isNullOrBlank()) {
                // 1. 检查引用的目标页面是否存在
                if (!pagesById.containsKey(targetId)) {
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
                } else {
                    val targetPage = pagesById.getValue(targetId)
                    val expectedExt: UIPageExtensionType? = when (block.type) {
                        UIBlockType.COMPONENT -> UIPageExtensionType.PANEL
                        UIBlockType.BUTTON -> UIPageExtensionType.BUTTON
                        UIBlockType.LABEL -> UIPageExtensionType.LABEL
                        UIBlockType.PROGRESS_BAR -> UIPageExtensionType.PROGRESS_BAR
                        UIBlockType.SCROLL_BAR -> UIPageExtensionType.SCROLL_BAR
                        UIBlockType.SLIDER -> UIPageExtensionType.SLIDER
                        UIBlockType.COMBO_BOX -> UIPageExtensionType.COMBO_BOX
                        else -> null
                    }
                    if (expectedExt != null && targetPage.extensionType != expectedExt) {
                        errors.add(
                            UIStudioDataError(
                                pageId = page.id,
                                pageName = page.id,
                                blockId = block.id,
                                targetPageId = targetId,
                                errorType = UIStudioDataErrorType.EXTENSION_TYPE_MISMATCH,
                                message = "视图「${page.id}」中的引用组件「$currentPath」类型为 ${block.type.name}，但目标页面「$targetId」的 extensionType 为 ${targetPage.extensionType.name}（预期 ${expectedExt.name}）"
                            )
                        )
                    }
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

            // 3. 图片原图真实尺寸超限检测（任一边超过组件自身尺寸的 1.5 倍 / +50%；不豁免九宫格/平铺）
            if (
                (block.type == UIBlockType.IMAGE || block.type == UIBlockType.LOADER) &&
                !block.url.isNullOrBlank() &&
                UIStudioDataErrorType.IMAGE_OVERSIZED_WARNING.name !in page.ignoredDiagnosticTypes
            ) {
                val asset = assetsByHash[block.url]
                val blockW = block.bounds.width
                val blockH = block.bounds.height
                if (asset != null && blockW > 0f && blockH > 0f) {
                    val maxAllowedW = blockW * 1.5f
                    val maxAllowedH = blockH * 1.5f
                    if (asset.width > maxAllowedW || asset.height > maxAllowedH) {
                        errors.add(
                            UIStudioDataError(
                                pageId = page.id,
                                pageName = page.id,
                                blockId = block.id,
                                blockName = block.id,
                                targetPageId = null,
                                errorType = UIStudioDataErrorType.IMAGE_OVERSIZED_WARNING,
                                message = "视图「${page.id}」中的图片「$currentPath」（${asset.name}）原始尺寸 (${asset.width}×${asset.height}) 超过组件自身尺寸 (${blockW.toInt()}×${blockH.toInt()}) 的 1.5 倍（阈值 ${maxAllowedW.toInt()}×${maxAllowedH.toInt()}）"
                            )
                        )
                    }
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
            // 单文件静态校验边界（对齐官方 layout-validator.js）：不内联展开 LIST 引用模板页
            val pageJson = GameUiLayoutSerializer.serializePageToJson(page = page)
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
