package com.uiforge.ui.uistudio.utils

import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIPageExtensionType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioNestingContract
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.service.game.GameUiLayoutSerializer
import com.uiforge.service.game.GameUiLayoutValidator
import com.uiforge.state.ui.ProjectState
import com.uiforge.ui.uistudio.model.UIAssetItem
import com.uiforge.ui.uistudio.model.UIAssetLibrary
import com.uiforge.ui.uistudio.model.UIStudioDataError
import com.uiforge.ui.uistudio.model.UIStudioDataErrorType

/**
 * UI Studio 工程数据健康与完整性诊断分析器。
 * 纯内存无损检测，用于在界面常驻提示任何异常数据状态。
 */
object StudioDataDiagnostics {

    /**
     * 素材在工程视图中的单次几何引用上下文记录。
     */
    data class AssetRefBounds(val pageId: String, val blockId: String, val width: Float, val height: Float)

    private val VARIANT_SUFFIX_REGEX = Regex("(_t|_v\\d+|_\\d{4,})$", RegexOption.IGNORE_CASE)

    private val UIAssetItem.id: String get() = hash

    /**
     * 在 LIST 模板页中递归解析槽位图元。
     * 若 templatePage == null 返回 null；
     * 递归先找 id.equals("icon", ignoreCase = true) 且 bounds.width > 0f && bounds.height > 0f 的图元，
     * 否则找首个 type == UIBlockType.LOADER || type == UIBlockType.IMAGE 且 bounds.width > 0f && bounds.height > 0f 的图元。
     */
    private fun findListItemIconSlot(templatePage: UIStudioPage?): UIStudioBlock? {
        if (templatePage == null) return null
        fun findInBlocks(blocks: List<UIStudioBlock>, predicate: (UIStudioBlock) -> Boolean): UIStudioBlock? {
            for (block in blocks) {
                if (predicate(block)) return block
                val found = findInBlocks(block.children, predicate)
                if (found != null) return found
            }
            return null
        }
        return findInBlocks(templatePage.blocks) { block ->
            block.id.equals("icon", ignoreCase = true) && block.bounds.width > 0f && block.bounds.height > 0f
        } ?: findInBlocks(templatePage.blocks) { block ->
            (block.type == UIBlockType.LOADER || block.type == UIBlockType.IMAGE) && block.bounds.width > 0f && block.bounds.height > 0f
        }
    }

    /**
     * 收集工程中所有视图与 LIST 列表数据对素材的引用及尺寸约束。
     */
    fun collectAssetReferences(project: ProjectState): Map<String, List<AssetRefBounds>> {
        val pages = project.studioPages
        val pagesById = pages.associateBy { it.id }
        val result = mutableMapOf<String, MutableList<AssetRefBounds>>()

        fun scan(block: UIStudioBlock, page: UIStudioPage) {
            if (block.type != UIBlockType.LIST && !block.url.isNullOrBlank()) {
                result.getOrPut(block.url) { mutableListOf() }.add(
                    AssetRefBounds(page.id, block.id, block.bounds.width, block.bounds.height)
                )
            } else if (block.type == UIBlockType.LIST && block.properties is BlockProperties.ListProperties) {
                val listProps = block.properties
                for (item in listProps.listItems) {
                    val templatePageId = item.url.takeIf { it.isNotBlank() } ?: listProps.defaultItem
                    val templatePage = pagesById[templatePageId]
                    val slotBlock = findListItemIconSlot(templatePage)
                    val slotW = slotBlock?.bounds?.width ?: 0f
                    val slotH = slotBlock?.bounds?.height ?: 0f
                    if (item.icon.isNotBlank()) {
                        result.getOrPut(item.icon) { mutableListOf() }.add(
                            AssetRefBounds(page.id, block.id, slotW, slotH)
                        )
                    }
                    if (item.selectedIcon.isNotBlank()) {
                        result.getOrPut(item.selectedIcon) { mutableListOf() }.add(
                            AssetRefBounds(page.id, block.id, slotW, slotH)
                        )
                    }
                }
            }

            for (child in block.children) {
                scan(child, page)
            }
        }

        for (page in pages) {
            for (block in page.blocks) {
                scan(block, page)
            }
        }
        return result
    }

    /**
     * 查询指定素材在工程所有引用处的最大显示尺寸（含可选的 LIST 同目录同前缀候选素材关联槽位）。
     */
    fun findMaxReferencedSizeForAsset(
        project: ProjectState,
        assetHash: String,
        assetLibrary: UIAssetLibrary? = null
    ): Pair<Float, Float>? {
        val directRefs = collectAssetReferences(project)[assetHash].orEmpty()
        val siblingRefs = if (assetLibrary != null) {
            collectListSiblingReferences(project, assetLibrary)[assetHash].orEmpty()
        } else {
            emptyList()
        }
        val refs = (directRefs + siblingRefs).filter { it.width > 0f && it.height > 0f }
        if (refs.isEmpty()) return null
        return Pair(refs.maxOf { it.width }, refs.maxOf { it.height })
    }

    private fun extractAssetDirectory(relativePath: String): String {
        val normalized = relativePath.replace('\\', '/')
        val lastSlash = normalized.lastIndexOf('/')
        return if (lastSlash > 0) normalized.substring(0, lastSlash).lowercase() else ""
    }

    private fun extractNamingPrefix(name: String): String? {
        val base = name.substringBeforeLast('.').lowercase()
        val idx = base.indexOf('_')
        if (idx < 2) return null
        return base.substring(0, idx + 1)
    }

    /**
     * 收集工程中所有 LIST 组件引用素材所在目录与同命名前缀（如 sym_*）的候选兄弟素材槽位尺寸。
     * 仅用于超限诊断与一键缩放尺寸保护，不影响 UNUSED_ASSET_WARNING 的直接引用判定。
     */
    fun collectListSiblingReferences(
        project: ProjectState,
        assetLibrary: UIAssetLibrary
    ): Map<String, List<AssetRefBounds>> {
        if (assetLibrary.items.isEmpty()) return emptyMap()
        val pages = project.studioPages
        val pagesById = pages.associateBy { it.id }
        val assetsByHash = assetLibrary.items.associateBy { it.hash }
        val result = mutableMapOf<String, MutableList<AssetRefBounds>>()

        fun scan(block: UIStudioBlock, page: UIStudioPage) {
            if (block.type == UIBlockType.LIST && block.properties is BlockProperties.ListProperties) {
                val listProps = block.properties
                val patterns = mutableMapOf<Pair<String, String>, Triple<String, Float, Float>>()

                fun recordPattern(hash: String?, templatePageId: String, slotW: Float, slotH: Float) {
                    if (hash.isNullOrBlank() || slotW <= 0f || slotH <= 0f) return
                    val asset = assetsByHash[hash] ?: return
                    val dir = extractAssetDirectory(asset.relativePath)
                    val prefix = extractNamingPrefix(asset.name) ?: return
                    if (dir.isEmpty()) return
                    val key = dir to prefix
                    val existing = patterns[key]
                    if (existing == null || slotW > existing.second || slotH > existing.third) {
                        patterns[key] = Triple(
                            templatePageId,
                            maxOf(existing?.second ?: 0f, slotW),
                            maxOf(existing?.third ?: 0f, slotH)
                        )
                    }
                }

                val defaultTemplatePage = pagesById[listProps.defaultItem]
                val defaultSlot = findListItemIconSlot(defaultTemplatePage)
                if (defaultSlot != null) {
                    recordPattern(defaultSlot.url, listProps.defaultItem, defaultSlot.bounds.width, defaultSlot.bounds.height)
                }

                for (item in listProps.listItems) {
                    val templatePageId = item.url.takeIf { it.isNotBlank() } ?: listProps.defaultItem
                    val templatePage = pagesById[templatePageId]
                    val slotBlock = findListItemIconSlot(templatePage) ?: continue
                    val slotW = slotBlock.bounds.width
                    val slotH = slotBlock.bounds.height
                    recordPattern(slotBlock.url, templatePageId, slotW, slotH)
                    recordPattern(item.icon, templatePageId, slotW, slotH)
                    recordPattern(item.selectedIcon, templatePageId, slotW, slotH)
                }

                for ((key, info) in patterns) {
                    val (dir, prefix) = key
                    val (_, slotW, slotH) = info
                    for (candidate in assetLibrary.items) {
                        if (extractAssetDirectory(candidate.relativePath) == dir &&
                            candidate.name.lowercase().startsWith(prefix)
                        ) {
                            result.getOrPut(candidate.hash) { mutableListOf() }.add(
                                AssetRefBounds(page.id, block.id, slotW, slotH)
                            )
                        }
                    }
                }
            }

            for (child in block.children) {
                scan(child, page)
            }
        }

        for (page in pages) {
            for (block in page.blocks) {
                scan(block, page)
            }
        }
        return result
    }

    private fun normalizeAssetStem(name: String): String {
        var stem = name.substringBeforeLast('.').lowercase()
        while (true) {
            val next = stem.replace(VARIANT_SUFFIX_REGEX, "")
            if (next == stem) break
            stem = next
        }
        return stem
    }

    /**
     * 对工程全部页面的图元引用关系与结构做深度扫描诊断。
     *
     * @param project 待检测的工程状态
     * @param assetLibrary 素材库（可空，传入时支持图片超限检测）
     * @return 异常诊断列表（若数据完全健康则返回空列表）
     */
    fun diagnoseProject(
        project: ProjectState?,
        assetLibrary: UIAssetLibrary? = null,
        disabledTypes: Set<String> = UIStudioDataErrorType.DEFAULT_DISABLED_TYPES
    ): List<UIStudioDataError> {
        if (project == null) return emptyList()

        val pages = project.studioPages
        val pagesById = pages.associateBy { it.id }
        val assetsByHash = assetLibrary?.items?.associateBy { it.hash }.orEmpty()
        val allRefs = collectAssetReferences(project)
        val referencedHashes = allRefs.keys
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

            // 3. 非 LIST 图元原图真实尺寸超限检测（任一边超过组件自身尺寸的 1.5 倍 / +50%；不豁免九宫格/平铺）
            if (
                block.type != UIBlockType.LIST &&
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
                        val refs = allRefs[block.url].orEmpty()
                        val multiRefHint = if (refs.size > 1) {
                            val validRefs = refs.filter { it.width > 0f && it.height > 0f }
                            val maxW = validRefs.maxOfOrNull { it.width } ?: blockW
                            val maxH = validRefs.maxOfOrNull { it.height } ?: blockH
                            "（全工程共 ${refs.size} 处引用，一键缩放将按最大尺寸 ${maxW.toInt()}×${maxH.toInt()} 处理）"
                        } else ""
                        errors.add(
                            UIStudioDataError(
                                pageId = page.id,
                                pageName = page.id,
                                blockId = block.id,
                                blockName = block.id,
                                targetPageId = null,
                                errorType = UIStudioDataErrorType.IMAGE_OVERSIZED_WARNING,
                                message = "视图「${page.id}」中的图片「$currentPath」（${asset.name}）原始尺寸 (${asset.width}×${asset.height}) 超过组件自身尺寸 (${blockW.toInt()}×${blockH.toInt()}) 的 1.5 倍（阈值 ${maxAllowedW.toInt()}×${maxAllowedH.toInt()}）$multiRefHint",
                                assetHash = block.url
                            )
                        )
                    }
                }
            }

            // 4. LIST.listItems 超限检测（含同目录同命名前缀候选兄弟素材）
            if (
                block.type == UIBlockType.LIST &&
                block.properties is BlockProperties.ListProperties &&
                UIStudioDataErrorType.IMAGE_OVERSIZED_WARNING.name !in page.ignoredDiagnosticTypes
            ) {
                val listProps = block.properties
                val checkedHashesInList = mutableSetOf<String>()
                val listSiblingPatterns = mutableMapOf<Pair<String, String>, Triple<String, Float, Float>>()

                fun recordListPattern(hash: String?, templatePageId: String, slotW: Float, slotH: Float) {
                    if (hash.isNullOrBlank() || slotW <= 0f || slotH <= 0f) return
                    val refAsset = assetsByHash[hash] ?: return
                    val dir = extractAssetDirectory(refAsset.relativePath)
                    val prefix = extractNamingPrefix(refAsset.name) ?: return
                    if (dir.isEmpty()) return
                    val key = dir to prefix
                    val existing = listSiblingPatterns[key]
                    if (existing == null || slotW > existing.second || slotH > existing.third) {
                        listSiblingPatterns[key] = Triple(
                            templatePageId,
                            maxOf(existing?.second ?: 0f, slotW),
                            maxOf(existing?.third ?: 0f, slotH)
                        )
                    }
                }

                val defaultTemplatePage = pagesById[listProps.defaultItem]
                val defaultSlot = findListItemIconSlot(defaultTemplatePage)
                if (defaultSlot != null) {
                    recordListPattern(defaultSlot.url, listProps.defaultItem, defaultSlot.bounds.width, defaultSlot.bounds.height)
                }

                for (item in listProps.listItems) {
                    val templatePageId = item.url.takeIf { it.isNotBlank() } ?: listProps.defaultItem
                    val templatePage = pagesById[templatePageId]
                    val slotBlock = findListItemIconSlot(templatePage)
                    val slotW = slotBlock?.bounds?.width ?: 0f
                    val slotH = slotBlock?.bounds?.height ?: 0f
                    if (slotBlock != null) {
                        recordListPattern(slotBlock.url, templatePageId, slotW, slotH)
                    }

                    val icons = listOfNotNull(
                        item.icon.takeIf { it.isNotBlank() },
                        item.selectedIcon.takeIf { it.isNotBlank() }
                    )
                    for (hash in icons) {
                        recordListPattern(hash, templatePageId, slotW, slotH)
                        if (!checkedHashesInList.add(hash)) continue
                        val asset = assetsByHash[hash]
                        if (asset != null && slotW > 0f && slotH > 0f) {
                            val maxAllowedW = slotW * 1.5f
                            val maxAllowedH = slotH * 1.5f
                            if (asset.width > maxAllowedW || asset.height > maxAllowedH) {
                                val refs = allRefs[hash].orEmpty()
                                val multiRefHint = if (refs.size > 1) {
                                    val validRefs = refs.filter { it.width > 0f && it.height > 0f }
                                    val maxW = validRefs.maxOfOrNull { it.width } ?: slotW
                                    val maxH = validRefs.maxOfOrNull { it.height } ?: slotH
                                    "（全工程共 ${refs.size} 处引用，一键缩放将按最大尺寸 ${maxW.toInt()}×${maxH.toInt()} 处理）"
                                } else ""
                                errors.add(
                                    UIStudioDataError(
                                        pageId = page.id,
                                        pageName = page.id,
                                        blockId = block.id,
                                        blockName = block.id,
                                        targetPageId = null,
                                        errorType = UIStudioDataErrorType.IMAGE_OVERSIZED_WARNING,
                                        message = "视图「${page.id}」中的 LIST「$currentPath」的列表数据引用（${asset.name}）原始尺寸 (${asset.width}×${asset.height}) 超过模板「${templatePageId}」槽位尺寸 (${slotW.toInt()}×${slotH.toInt()}) 的 1.5 倍（阈值 ${maxAllowedW.toInt()}×${maxAllowedH.toInt()}）$multiRefHint",
                                        assetHash = hash
                                    )
                                )
                            }
                        }
                    }
                }

                // 4b. 检查与该 LIST 已引用素材同目录且同命名前缀（如 sym_*）的未直接引用候选素材
                if (assetLibrary != null && listSiblingPatterns.isNotEmpty()) {
                    for ((key, info) in listSiblingPatterns) {
                        val (dir, prefix) = key
                        val (templatePageId, slotW, slotH) = info
                        val maxAllowedW = slotW * 1.5f
                        val maxAllowedH = slotH * 1.5f
                        for (candidate in assetLibrary.items) {
                            if (candidate.hash in checkedHashesInList) continue
                            if (candidate.hash in referencedHashes) continue
                            if (extractAssetDirectory(candidate.relativePath) != dir) continue
                            if (!candidate.name.lowercase().startsWith(prefix)) continue
                            if (!checkedHashesInList.add(candidate.hash)) continue
                            if (candidate.width > maxAllowedW || candidate.height > maxAllowedH) {
                                errors.add(
                                    UIStudioDataError(
                                        pageId = page.id,
                                        pageName = page.id,
                                        blockId = block.id,
                                        blockName = block.id,
                                        targetPageId = null,
                                        errorType = UIStudioDataErrorType.IMAGE_OVERSIZED_WARNING,
                                        message = "视图「${page.id}」中的 LIST「$currentPath」同目录同前缀（${prefix}*）候选素材（${candidate.name}）原始尺寸 (${candidate.width}×${candidate.height}) 超过模板「${templatePageId}」槽位尺寸 (${slotW.toInt()}×${slotH.toInt()}) 的 1.5 倍（阈值 ${maxAllowedW.toInt()}×${maxAllowedH.toInt()}）",
                                        assetHash = candidate.hash
                                    )
                                )
                            }
                        }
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

        // 4. 工程级素材库审计
        if (assetLibrary != null && assetLibrary.items.isNotEmpty()) {
            val hostPageId = pages.firstOrNull()?.id.orEmpty()

            // 未引用素材 UNUSED_ASSET_WARNING
            if (UIStudioDataErrorType.UNUSED_ASSET_WARNING.name !in disabledTypes &&
                pages.none { UIStudioDataErrorType.UNUSED_ASSET_WARNING.name in it.ignoredDiagnosticTypes }
            ) {
                for (item in assetLibrary.items) {
                    if (item.hash !in referencedHashes) {
                        errors.add(
                            UIStudioDataError(
                                pageId = hostPageId,
                                pageName = "素材库审计",
                                blockId = item.id,
                                blockName = item.name,
                                targetPageId = null,
                                errorType = UIStudioDataErrorType.UNUSED_ASSET_WARNING,
                                assetHash = item.hash,
                                message = "未引用素材「${item.name}」（${item.width}×${item.height}，${item.relativePath}）未被任何视图图元或 LIST 列表数据引用"
                            )
                        )
                    }
                }
            }

            // 同名/同词干多版本冗余素材 DUPLICATE_ASSET_NAME_WARNING
            if (UIStudioDataErrorType.DUPLICATE_ASSET_NAME_WARNING.name !in disabledTypes &&
                pages.none { UIStudioDataErrorType.DUPLICATE_ASSET_NAME_WARNING.name in it.ignoredDiagnosticTypes }
            ) {
                val groups = assetLibrary.items
                    .groupBy { normalizeAssetStem(it.name) }
                    .filterKeys { it.isNotBlank() }

                for ((stem, group) in groups) {
                    if (group.size >= 2) {
                        val details = group.joinToString("；") { item ->
                            val refStatus = if (item.hash in referencedHashes) "已引用" else "未引用"
                            "「${item.name}」（${item.width}×${item.height}，${refStatus}，${item.relativePath}）"
                        }
                        errors.add(
                            UIStudioDataError(
                                pageId = hostPageId,
                                pageName = "素材库审计",
                                blockId = group.first().id,
                                blockName = stem,
                                targetPageId = null,
                                errorType = UIStudioDataErrorType.DUPLICATE_ASSET_NAME_WARNING,
                                assetHash = group.first().hash,
                                message = "素材库存在 ${group.size} 个同名/同词干「$stem」多版本素材：$details"
                            )
                        )
                    }
                }
            }
        }

        return if (disabledTypes.isEmpty()) errors else errors.filter { it.errorType.name !in disabledTypes }
    }
}
