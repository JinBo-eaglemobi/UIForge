package com.uiforge.service.studio

import kotlinx.serialization.json.*
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.model.ui.*
import com.uiforge.model.ui.ImageScaleMode
import com.uiforge.service.game.GameUiLayoutSerializer
import com.uiforge.service.game.GameUiLayoutValidator
import com.uiforge.ui.uistudio.model.UIAssetItem
import com.uiforge.ui.uistudio.model.UIAssetLibrary
import com.uiforge.utils.AppLogger
import com.uiforge.utils.asset.AssetManifestHelper
import com.uiforge.utils.asset.AssetManifestHelper.AssetSemanticCategory
import com.uiforge.utils.bindParents

/**
 * UI Studio 界面全自动装配与排版落地核心服务。
 *
 * 核心职能：
 * 1. 响应大模型发起的 [apply_view_layout] 本地工具调用；
 * 2. 贯彻局部相对坐标系与纯容器铁律；
 * 3. 自动根据切片文件名 (assetFileName) 匹配工程素材库物理资源并绑定哈希引用；
 * 4. 递归装配 UIStudioBlock 树并构建完整 UIStudioPage 视图对象。
 */
object UiStudioLayoutService {
    private const val TAG = "UiStudioLayoutService"

    /**
     * 工具执行返回结果
     */
    data class ApplyLayoutResult(
        val isSuccess: Boolean,
        val viewName: String,
        val blockCount: Int,
        val matchedAssetCount: Int = 0,
        val createdPage: UIStudioPage? = null,
        val summary: String = "",
        val errorMessage: String? = null
    )

    /**
     * 万能排版工具 [edit_view_layout] 执行结果
     */
    data class EditLayoutResult(
        val isSuccess: Boolean,
        val summary: String = "",
        val errorMessage: String? = null,
        val updatedPages: List<UIStudioPage> = emptyList(),
        val affectedViewIds: List<String> = emptyList(),
        val isPageReplacedOrCreated: Boolean = false,
        val activeViewId: String? = null
    )

    /**
     * 响应大模型发起的 [edit_view_layout] 万能视图排版工具调用。
     * 遵循统一数据模型（mode + elements 统一 key），并原生支持单次调用内多 operations 数组流水线批量执行。
     */
    fun editViewLayout(
        projectId: String,
        assetLibrary: UIAssetLibrary,
        args: JsonObject,
        availablePages: List<UIStudioPage>,
        currentView: UIStudioPage?
    ): EditLayoutResult {
        return try {
            // 1. 规范化 operations 操作列表（支持数组与单操作自适应）
            val rawOperations = args["operations"]?.jsonArray
            val operations: List<JsonObject> = if (rawOperations != null && rawOperations.isNotEmpty()) {
                rawOperations.mapNotNull { it as? JsonObject }
            } else {
                // 若传入单操作扁平格式，自适应包装为包含 1 项的列表
                listOf(args)
            }

            if (operations.isEmpty()) {
                return EditLayoutResult(
                    isSuccess = false,
                    summary = "",
                    errorMessage = "未在入参中检测到有效的 operations 排版操作列表"
                )
            }

            // 建立素材库索引表 (忽略大小写：覆盖显示名、物理文件名及内容哈希)
            val assetMap = mutableMapOf<String, UIAssetItem>()
            assetLibrary.items.forEach { asset ->
                assetMap[asset.name.lowercase()] = asset
                val cleanName = asset.name.substringBeforeLast('.').lowercase()
                assetMap[cleanName] = asset

                val realFileName = asset.relativePath.substringAfterLast('/').substringAfterLast('\\').lowercase()
                if (realFileName.isNotBlank()) {
                    assetMap[realFileName] = asset
                    assetMap[realFileName.substringBeforeLast('.')] = asset
                }
                asset.hash.lowercase().takeIf { it.isNotBlank() }?.let { hash ->
                    assetMap[hash] = asset
                }
            }

            var workingPages = availablePages.toMutableList()
            val affectedIds = mutableSetOf<String>()
            var isAnyPageReplacedOrCreated = false
            var finalActiveViewId: String? = null
            val stepSummaries = mutableListOf<String>()

            // 2. 依次执行每个 operation 操作单元
            for ((index, op) in operations.withIndex()) {
                val mode = op["mode"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase() ?: "PATCH"
                val rawViewName = op["viewName"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: op["viewId"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: args["viewName"]?.jsonPrimitive?.contentOrNull?.trim()

                // 定位目标页面
                val targetPage: UIStudioPage? = if (!rawViewName.isNullOrBlank()) {
                    workingPages.find { it.id.equals(rawViewName, ignoreCase = true) }
                } else {
                    currentView ?: workingPages.firstOrNull()
                }

                // 提取统一图元数据
                val rawElements = op["elements"]?.jsonArray ?: JsonArray(emptyList())

                when (mode) {
                    "REPLACE_PAGE" -> {
                        val sanitizedName = rawViewName?.let { name ->
                            val hasChinese = name.any { it in '\u4e00'..'\u9fa5' }
                            if (hasChinese) {
                                val asciiOnly = name.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }
                                asciiOnly.ifBlank { "View_${com.uiforge.getCurrentTimeMillis() % 10000}" }
                            } else name
                        } ?: targetPage?.id ?: "AutoGeneratedView"

                        val width = op["canvasWidth"]?.jsonPrimitive?.intOrNull?.toFloat()
                            ?: op["width"]?.jsonPrimitive?.intOrNull?.toFloat()
                            ?: targetPage?.width
                            ?: 1280f
                        val height = op["canvasHeight"]?.jsonPrimitive?.intOrNull?.toFloat()
                            ?: op["height"]?.jsonPrimitive?.intOrNull?.toFloat()
                            ?: targetPage?.height
                            ?: 720f

                        // 数据审核（REPLACE_PAGE 允许空画布 elements: [] 清空页面图元）
                        val validationError = validateViewLayoutData(
                            rawElements,
                            workingPages,
                            assetLibrary,
                            allowEmpty = true
                        )
                        if (validationError != null) {
                            return EditLayoutResult(
                                isSuccess = false,
                                summary = "",
                                errorMessage = "第 ${index + 1} 项操作 (REPLACE_PAGE) 数据格式审核失败: $validationError"
                            )
                        }

                        // 解析图元树
                        val assembledBlocks = mutableListOf<UIStudioBlock>()
                        val slotRoleMap = mutableMapOf<String, String>()
                        for (element in rawElements) {
                            val blockObj = element as? JsonObject ?: continue
                            parseBlockRecursive(blockObj, assetMap, slotRoleMap, assembledBlocks)
                        }

                        val finalBlocks = if (assetLibrary.items.isNotEmpty()) {
                            autoFitAssetsToSlots(assembledBlocks, slotRoleMap, assetLibrary)
                        } else assembledBlocks

                        // 解析页面根级控制器与动效（Root-Only，JsonObject 原样保真）
                        val rootControllers = op["controllers"]?.jsonArray?.mapNotNull { it as? JsonObject } ?: emptyList()
                        val rootTransitions = op["transitions"]?.jsonArray?.mapNotNull { it as? JsonObject } ?: emptyList()

                        val newPageId = targetPage?.id ?: sanitizedName.replace(" ", "_")
                        val newPage = UIStudioPage(
                            id = newPageId,
                            width = width,
                            height = height,
                            blocks = finalBlocks,
                            controllers = rootControllers,
                            transitions = rootTransitions
                        )
                        newPage.blocks.bindParents()

                        // 页面根控制器/动效轻量校验（防悬空 target）
                        val rootViolations = UIStudioNestingContract.checkPageRootConfigs(newPage)
                        if (rootViolations.isNotEmpty()) {
                            return EditLayoutResult(
                                isSuccess = false,
                                summary = "",
                                errorMessage = "第 ${index + 1} 项操作 (REPLACE_PAGE) 页面根配置校验失败: ${rootViolations.first().message}"
                            )
                        }

                        // 更新工作集
                        if (targetPage != null) {
                            workingPages = workingPages.map { if (it.id == targetPage.id) newPage else it }.toMutableList()
                        } else {
                            workingPages.add(newPage)
                        }
                        affectedIds.add(newPage.id)
                        isAnyPageReplacedOrCreated = true
                        finalActiveViewId = newPage.id
                        stepSummaries.add("重构整页 [$newPageId] (${width.toInt()}x${height.toInt()}, ${finalBlocks.size} 个顶层图元)")
                    }

                    "REPLACE_CONTAINER" -> {
                        val targetContainerId = op["targetId"]?.jsonPrimitive?.contentOrNull?.trim()
                            ?: op["targetContainerId"]?.jsonPrimitive?.contentOrNull?.trim()
                        if (targetContainerId.isNullOrBlank()) {
                            return EditLayoutResult(
                                isSuccess = false,
                                summary = "",
                                errorMessage = "第 ${index + 1} 项操作 (REPLACE_CONTAINER) 缺少必填参数 'targetId' (目标容器ID)"
                            )
                        }
                        val page = targetPage ?: return EditLayoutResult(
                            isSuccess = false,
                            summary = "",
                            errorMessage = "第 ${index + 1} 项操作 (REPLACE_CONTAINER) 未找到目标视图页面: $rawViewName"
                        )

                        val existingContainer =
                            findBlockRecursively(page.blocks, targetContainerId) ?: return EditLayoutResult(
                                isSuccess = false,
                                summary = "",
                                errorMessage = "在视图 [${page.id}] 中未找到目标容器图元 '$targetContainerId'"
                            )
                        if (!existingContainer.targetPageId.isNullOrBlank()) {
                            return EditLayoutResult(
                                isSuccess = false,
                                summary = "",
                                errorMessage = "目标图元 '$targetContainerId' 是独立页面引用实例 (targetPageId='${existingContainer.targetPageId}')，架构红线严禁向引用图元注入 children！请直接针对目标视图页面 [${existingContainer.targetPageId}] 发起 REPLACE_PAGE 操作进行重构。"
                            )
                        }
                        if (!UIStudioNestingContract.allowsContractChildren(existingContainer.type)) {
                            return EditLayoutResult(
                                isSuccess = false,
                                summary = "",
                                errorMessage = "目标图元 '$targetContainerId' (类型 ${existingContainer.type}) 不在官方复合组件白名单内，架构红线禁止向其注入 children！界面级复合单元请拆分为独立页面。"
                            )
                        }

                        // 前置数据校验
                        val validationError = validateViewLayoutData(rawElements, workingPages, assetLibrary)
                        if (validationError != null) {
                            return EditLayoutResult(
                                isSuccess = false,
                                summary = "",
                                errorMessage = "第 ${index + 1} 项操作 (REPLACE_CONTAINER) 格式审核未通过: $validationError"
                            )
                        }
                        val assembledBlocks = mutableListOf<UIStudioBlock>()
                        val slotRoleMap = mutableMapOf<String, String>()
                        for (element in rawElements) {
                            val blockObj = element as? JsonObject ?: continue
                            parseBlockRecursive(blockObj, assetMap, slotRoleMap, assembledBlocks)
                        }

                        val finalChildren = if (assetLibrary.items.isNotEmpty()) {
                            autoFitAssetsToSlots(assembledBlocks, slotRoleMap, assetLibrary)
                        } else assembledBlocks

                        // 递归替换容器的直接 children，保持容器外壳与几何属性不变
                        val updatedBlocks = updateBlockRecursively(page.blocks, targetContainerId) { container ->
                            container.copy(children = finalChildren)
                        }
                        updatedBlocks.bindParents()

                        val updatedPage = page.copy(blocks = updatedBlocks)
                        workingPages = workingPages.map { if (it.id == updatedPage.id) updatedPage else it }.toMutableList()
                        affectedIds.add(updatedPage.id)
                        finalActiveViewId = updatedPage.id
                        stepSummaries.add("局部重构容器 [$targetContainerId] (${finalChildren.size} 个子组件)")
                    }

                    "PATCH" -> {
                        val page = targetPage ?: return EditLayoutResult(
                            isSuccess = false,
                            summary = "",
                            errorMessage = "第 ${index + 1} 项操作 (PATCH) 未找到目标视图页面: $rawViewName"
                        )

                        val patchList: List<JsonObject> = rawElements.mapNotNull { it as? JsonObject }

                        if (patchList.isEmpty()) {
                            return EditLayoutResult(
                                isSuccess = false,
                                summary = "",
                                errorMessage = "第 ${index + 1} 项操作 (PATCH) 未包含有效的图元微调列表"
                            )
                        }

                        val validationError = validatePatchList(patchList, page, workingPages, assetLibrary)
                        if (validationError != null) {
                            return EditLayoutResult(
                                isSuccess = false,
                                summary = "",
                                errorMessage = "第 ${index + 1} 项操作 (PATCH) 数据审核失败: $validationError"
                            )
                        }

                        // 执行微调
                        val patchResult = patchViewElementsCore(page, patchList, assetMap, workingPages)
                        if (!patchResult.isSuccess || patchResult.updatedPage == null) {
                            return EditLayoutResult(
                                isSuccess = false,
                                summary = "",
                                errorMessage = patchResult.errorMessage ?: "局部微调执行失败"
                            )
                        }

                        val updatedPage = patchResult.updatedPage
                        val routedMap = patchResult.routedPages.associateBy { it.id }
                        workingPages = workingPages.map { p ->
                            when {
                                p.id == updatedPage.id -> updatedPage
                                routedMap.containsKey(p.id) -> routedMap.getValue(p.id)
                                else -> p
                            }
                        }.toMutableList()
                        affectedIds.add(updatedPage.id)
                        patchResult.routedPages.forEach { affectedIds.add(it.id) }
                        finalActiveViewId = updatedPage.id
                        stepSummaries.add("局部微调页面 [${page.id}] (${patchList.size} 项补丁)")
                    }

                    "DELETE_PAGE" -> {
                        val deleteTarget = if (!rawViewName.isNullOrBlank()) {
                            workingPages.find { it.id.equals(rawViewName, ignoreCase = true) }
                        } else null
                        if (deleteTarget == null) {
                            return EditLayoutResult(
                                isSuccess = false,
                                summary = "",
                                errorMessage = "DELETE_PAGE failed: target view '$rawViewName' not found."
                            )
                        }
                        if (workingPages.size <= 1) {
                            return EditLayoutResult(
                                isSuccess = false,
                                summary = "",
                                errorMessage = "DELETE_PAGE failed: cannot delete the only remaining page '${deleteTarget.id}'."
                            )
                        }
                        workingPages = workingPages.filterNot { it.id == deleteTarget.id }.toMutableList()
                        affectedIds.add(deleteTarget.id)
                        if (finalActiveViewId.equals(deleteTarget.id, ignoreCase = true)) {
                            finalActiveViewId = workingPages.firstOrNull()?.id
                        }
                        isAnyPageReplacedOrCreated = true
                        stepSummaries.add("删除临时/冗余页面 [${deleteTarget.id}]")
                    }

                    else -> {
                        return EditLayoutResult(
                            isSuccess = false,
                            summary = "",
                            errorMessage = "不支持的排版操作模式: '$mode' (有效模式: REPLACE_PAGE, REPLACE_CONTAINER, PATCH, DELETE_PAGE)"
                        )
                    }
                }
            }

            // 注意：独立页面引用（targetPageId != null）的子组件仅在目标独立页面中维护，
            // 严禁在此处调用 syncReferencedPageRecursively 将子页面 blocks 反向塞回宿主引用节点的 children，
            // 同时对本次未显式修改的节点保持原样无损。
            val fullySyncedPages = workingPages.toList()

            val allPagesMap = fullySyncedPages.associateBy { it.id }
            val validationIssues = mutableListOf<String>()
            var errCount = 0
            var warnCount = 0

            for (pageId in affectedIds) {
                val page = allPagesMap[pageId] ?: continue
                // 单文件静态校验边界（对齐官方 layout-validator.js）：不内联展开 LIST 引用模板页
                val pageJson = GameUiLayoutSerializer.serializePageToJson(page = page)
                val report = GameUiLayoutValidator.validatePage(pageId = page.id, root = pageJson)
                for (issue in report.issues) {
                    if (issue.severity == GameUiLayoutValidator.Severity.ERROR) {
                        errCount++
                    } else {
                        warnCount++
                    }
                    validationIssues.add("[${page.id}] ${issue.format()}")
                }
            }

            if (validationIssues.isNotEmpty()) {
                val previewLimit = 20
                val preview = validationIssues.take(previewLimit).joinToString("\n")
                val extra = if (validationIssues.size > previewLimit) {
                    "\n...（另有 ${validationIssues.size - previewLimit} 条问题未展示）"
                } else {
                    ""
                }
                return EditLayoutResult(
                    isSuccess = false,
                    summary = "",
                    errorMessage = "布局校验未通过（共 $errCount 个错误，$warnCount 个警告），已拒绝应用。请修正以下问题后重试：\n$preview$extra"
                )
            }

            val finalSummary = "已成功执行 ${operations.size} 项视图排版操作: " + stepSummaries.joinToString("; ")
            AppLogger.i(TAG, finalSummary)

            EditLayoutResult(
                isSuccess = true,
                summary = finalSummary,
                updatedPages = fullySyncedPages,
                affectedViewIds = affectedIds.toList(),
                isPageReplacedOrCreated = isAnyPageReplacedOrCreated,
                activeViewId = finalActiveViewId
            )
        } catch (e: Exception) {
            AppLogger.e(TAG, "执行 edit_view_layout 异常", e)
            EditLayoutResult(
                isSuccess = false,
                summary = "",
                errorMessage = e.message ?: "未知排版解析异常"
            )
        }
    }

    /**
     * 将大模型输出的 JSON 参数解析并装配为真实的 UIStudioPage 页面实体
     */
    fun assembleViewPage(
        projectId: String,
        assetLibrary: UIAssetLibrary,
        args: JsonObject,
        availablePages: List<UIStudioPage> = emptyList()
    ): ApplyLayoutResult {
        return try {
            val rawName = args["viewName"]?.jsonPrimitive?.contentOrNull?.trim()
            // 约束 AI 创建页面名称必须为纯英文，若 AI 意外传入中文字符则自适应清洗过滤为合法英文标识
            val sanitizedName = rawName?.let { name ->
                val hasChinese = name.any { it in '\u4e00'..'\u9fa5' }
                if (hasChinese) {
                    val asciiOnly = name.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }
                    asciiOnly.ifBlank { "View_${com.uiforge.getCurrentTimeMillis() % 10000}" }
                } else {
                    name
                }
            }
            val viewName = if (sanitizedName.isNullOrBlank()) "AutoGeneratedView" else sanitizedName
            val width = args["width"]?.jsonPrimitive?.intOrNull?.toFloat() ?: 1280f
            val height = args["height"]?.jsonPrimitive?.intOrNull?.toFloat() ?: 720f

            val rawBlocks = args["blocks"]?.jsonArray ?: JsonArray(emptyList())

            // ★ 核心安全防呆拦截：防冲垮非空已有视图
            val overrideConfirmed = args["overrideConfirmed"]?.jsonPrimitive?.booleanOrNull ?: false
            val existingPage = availablePages.find {
                it.id.equals(viewName, ignoreCase = true)
            }
            if (existingPage != null && existingPage.blocks.isNotEmpty() && !overrideConfirmed) {
                val existingCount = countAllBlocks(existingPage.blocks)
                return ApplyLayoutResult(
                    isSuccess = false,
                    viewName = viewName,
                    blockCount = 0,
                    matchedAssetCount = 0,
                    errorMessage = "【安全拦截】：视图 [$viewName] 已经存在且包含 $existingCount 个已有图元组件！直接调用 apply_view_layout 将彻底冲垮并抹除该页面的全部已有设计。若确实需要全量重构整页，必须首先通过 'ask_user_question' 弹出确认卡片征得用户授权，并在调用时显式传入 'overrideConfirmed = true'；若仅是新增或微调个别组件，请改用 'patch_view_elements' 执行局部精准增删改。"
                )
            }

            // ★ 前置刚性数据格式审核：严格拦截非法结构、非法图元、引用违规与未入库资产
            val validationError = validateViewLayoutData(rawBlocks, availablePages, assetLibrary)
            if (validationError != null) {
                return ApplyLayoutResult(
                    isSuccess = false,
                    viewName = viewName,
                    blockCount = 0,
                    matchedAssetCount = 0,
                    errorMessage = "AI 数据格式审核失败: $validationError"
                )
            }

            // 建立素材库文件名快速索引 (忽略大小写：覆盖显示名、物理文件名及内容哈希)
            val assetMap = mutableMapOf<String, UIAssetItem>()
            assetLibrary.items.forEach { asset ->
                assetMap[asset.name.lowercase()] = asset
                val cleanName = asset.name.substringBeforeLast('.').lowercase()
                assetMap[cleanName] = asset

                val realFileName = asset.relativePath.substringAfterLast('/').substringAfterLast('\\').lowercase()
                if (realFileName.isNotBlank()) {
                    assetMap[realFileName] = asset
                    assetMap[realFileName.substringBeforeLast('.')] = asset
                }
                asset.hash.lowercase().takeIf { it.isNotBlank() }?.let { hash ->
                    assetMap[hash] = asset
                }
            }

            // 递归解析图元列表与插槽角色映射
            val assembledBlocks = mutableListOf<UIStudioBlock>()
            val slotRoleMap = mutableMapOf<String, String>()
            for (element in rawBlocks) {
                val blockObj = element as? JsonObject ?: continue
                parseBlockRecursive(blockObj, assetMap, slotRoleMap, assembledBlocks)
            }

            // 【阶段二：全自动素材智能装配流水线】
            // 若素材库非空，针对骨架中尚未绑定素材的插槽，按语义角色、网格顺序与纵横比智能填充切片
            val finalBlocks = if (assetLibrary.items.isNotEmpty()) {
                autoFitAssetsToSlots(assembledBlocks, slotRoleMap, assetLibrary)
            } else {
                assembledBlocks
            }

            // 构建 UIStudioPage 视图实体
            val initialPage = UIStudioPage(
                id = viewName.replace(" ", "_"),
                width = width,
                height = height,
                blocks = finalBlocks
            )

            // 绑定父级引用接线
            initialPage.blocks.bindParents()

            val totalBlocksCount = countAllBlocks(initialPage.blocks)
            val matchedAssetCount = countMatchedAssets(initialPage.blocks)
            AppLogger.i(TAG, "成功为工程 [$projectId] 装配视图 [$viewName]，包含 $totalBlocksCount 个图元 (匹配素材: $matchedAssetCount)")

            ApplyLayoutResult(
                isSuccess = true,
                viewName = viewName,
                blockCount = totalBlocksCount,
                matchedAssetCount = matchedAssetCount,
                createdPage = initialPage,
                summary = "成功装配视图 [$viewName] ($width x $height)，包含 $totalBlocksCount 个组件图元 (已精准拼装 $matchedAssetCount 个切片素材)"
            )
        } catch (e: Exception) {
            AppLogger.e(TAG, "执行 apply_view_layout 装配异常", e)
            ApplyLayoutResult(
                isSuccess = false,
                viewName = "ErrorView",
                blockCount = 0,
                matchedAssetCount = 0,
                errorMessage = e.message ?: "未知排版解析异常"
            )
        }
    }

    /**
     * 递归解析单个图元对象（哈希引用模型：命中素材即绑定其唯一 assetHash）
     */
    private fun parseBlockRecursive(
        obj: JsonObject,
        assetMap: Map<String, UIAssetItem>,
        slotRoleMap: MutableMap<String, String>,
        outList: MutableList<UIStudioBlock>
    ) {
        val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: "block_${outList.size + 1}"
        val typeStr = obj["type"]?.jsonPrimitive?.contentOrNull ?: "COMPONENT"
        val type = parseBlockType(typeStr)

        val x = obj["x"]?.jsonPrimitive?.floatOrNull ?: 0f
        val y = obj["y"]?.jsonPrimitive?.floatOrNull ?: 0f
        val w = obj["width"]?.jsonPrimitive?.floatOrNull ?: 100f
        val h = obj["height"]?.jsonPrimitive?.floatOrNull ?: 100f
        val isVisible = obj["isVisible"]?.jsonPrimitive?.booleanOrNull ?: true

        // 收集大模型可能显式指定的插槽语义角色
        obj["slotRole"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }?.let {
            slotRoleMap[id] = it
        }

        // 匹配素材库切片（命中即持有其唯一哈希引用，优先匹配 assetHash，次之 assetFileName）
        val assetHash = obj["assetHash"]?.jsonPrimitive?.contentOrNull?.trim()
        val assetFileName = obj["assetFileName"]?.jsonPrimitive?.contentOrNull?.trim()
        val targetPageId = obj["targetPageId"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
        var matchedAsset: UIAssetItem? = null
        if (!assetHash.isNullOrBlank()) {
            matchedAsset = assetMap[assetHash.lowercase()]
        }
        if (matchedAsset == null && !assetFileName.isNullOrBlank()) {
            matchedAsset = assetMap[assetFileName.lowercase()]
                ?: assetMap[assetFileName.substringBeforeLast('.').lowercase()]
        }

        // 若为页面引用组件，强制类型为 VIEW
        val finalType = if (targetPageId != null) UIBlockType.COMPONENT else type

        // 若绑定了切片素材，保证宽高严格守恒真实切片的纵横比（Aspect Ratio），并在目标槽位框 [x, y, w, h] 内等比内切居中（Contain Fit），彻底杜绝拉伸变形或撑破父容器底边
        val bounds = if (matchedAsset != null && matchedAsset.width > 0 && matchedAsset.height > 0) {
            val assetW = matchedAsset.width.toFloat()
            val assetH = matchedAsset.height.toFloat()
            val assetRatio = assetW / assetH
            if (w <= 0f || h <= 0f || (w == 100f && h == 100f)) {
                SerialRect(x, y, x + assetW, y + assetH)
            } else {
                val modelRatio = w / h
                if (kotlin.math.abs(modelRatio - assetRatio) > 0.05f) {
                    val scale = minOf(w / assetW, h / assetH)
                    val fitW = assetW * scale
                    val fitH = assetH * scale
                    val fitX = x + (w - fitW) / 2f
                    val fitY = y + (h - fitH) / 2f
                    SerialRect(fitX, fitY, fitX + fitW, fitY + fitH)
                } else {
                    SerialRect(x, y, x + w, y + h)
                }
            }
        } else {
            val finalW = if (w <= 0f) 100f else w
            val finalH = if (h <= 0f) 100f else h
            SerialRect(x, y, x + finalW, y + finalH)
        }

        // 解析嵌套子组件：若声明了 targetPageId 或为 LIST 类型，严禁内联 children
        val childBlocks = mutableListOf<UIStudioBlock>()
        if (targetPageId == null && finalType != UIBlockType.LIST) {
            val rawChildren = obj["children"]?.jsonArray
            if (rawChildren != null && rawChildren.isNotEmpty()) {
                for (childElement in rawChildren) {
                    val childObj = childElement as? JsonObject ?: continue
                    parseBlockRecursive(childObj, assetMap, slotRoleMap, childBlocks)
                }
            }
        }

        val propObj = obj["properties"] as? JsonObject
        val rawParsedProps = parseBlockProperties(finalType, propObj)
        val topLevelVisible = (obj["visible"] as? JsonPrimitive)?.booleanOrNull
        val hasExplicitPropVisible = (propObj?.get("visible") as? JsonPrimitive)?.booleanOrNull != null ||
            ((propObj?.get("common") as? JsonObject)?.get("visible") as? JsonPrimitive)?.booleanOrNull != null
        val parsedProps = if (topLevelVisible != null && !hasExplicitPropVisible) {
            withCommonProperties(rawParsedProps, finalType) { it.copy(visible = topLevelVisible) }
        } else {
            rawParsedProps
        }
        val finalBounds = if (finalType == UIBlockType.TEXT && parsedProps is BlockProperties.TextProperties && parsedProps.autoSize.equals("both", ignoreCase = true)) {
            val (mW, mH) = com.uiforge.utils.TextDimensionCalculator.calculateDimension(
                text = parsedProps.text,
                fontSize = parsedProps.textSize,
                letterSpacing = parsedProps.letterSpacing,
                leading = parsedProps.leading,
                isBold = parsedProps.isBold,
                isItalic = parsedProps.isItalic,
                strokeWidth = parsedProps.strokeWidth,
                singleLine = parsedProps.singleLine
            )
            SerialRect(bounds.left, bounds.top, bounds.left + mW, bounds.top + mH)
        } else {
            bounds
        }

        val parsedRelations = parseBlockRelations(obj["relations"] as? JsonArray)
        val parsedGears = parseBlockGears(obj)
        val block = UIStudioBlock(
            id = id,
            type = finalType,
            bounds = finalBounds,
            url = matchedAsset?.hash,
            properties = parsedProps,
            children = childBlocks,
            targetPageId = targetPageId,
            isVisible = isVisible,
            relations = parsedRelations,
            gears = parsedGears
        )
        outList.add(block)
    }

    /**
     * 解析图元控制器 Gear 绑定规则：
     * - 仅读取 UIFactory / GameUiLayoutValidator 标准的平铺字段（`gearDisplay`/`gearXY` 等，支持对象或数组）
     */
    private fun parseBlockGears(obj: JsonObject): List<JsonObject> {
        val result = mutableListOf<JsonObject>()
        val gearKeys = listOf(
            "gearDisplay", "gearXY", "gearSize", "gearLook", "gearColor",
            "gearText", "gearIcon", "gearAnimation", "gearDisplay2", "gearFontSize", "gearFont"
        )
        for (key in gearKeys) {
            val elem = obj[key] ?: continue
            when (elem) {
                is JsonObject -> result.add(buildJsonObject {
                    put("type", key)
                    for ((k, v) in elem) {
                        if (k != "type") put(k, v)
                    }
                })
                is JsonArray -> elem.filterIsInstance<JsonObject>().forEach { item ->
                    result.add(buildJsonObject {
                        put("type", key)
                        for ((k, v) in item) {
                            if (k != "type") put(k, v)
                        }
                    })
                }
                else -> Unit
            }
        }
        return result
    }

    /**
     * 解析图元关联规则列表：
     * - 兼容 uifactory-layout.schema.json 官方扁平格式：`[{ "target": "", "type": "Center_Center", "usePercent": false }]`
     * - 兼容 UIForge 内部嵌套分组格式：`[{ "targetId": "", "rules": [{ "type": "CENTER_H", "usePercent": false }] }]`
     */
    private fun parseBlockRelations(rawArray: JsonArray?): List<BlockRelation> {
        if (rawArray == null || rawArray.isEmpty()) return emptyList()
        val grouped = linkedMapOf<String, MutableList<BlockRelationRule>>()
        for (elem in rawArray) {
            val item = elem as? JsonObject ?: continue
            val rulesArr = item["rules"] as? JsonArray
            if (rulesArr != null) {
                val targetId = item["targetId"]?.jsonPrimitive?.contentOrNull
                    ?: item["target"]?.jsonPrimitive?.contentOrNull
                    ?: BlockRelation.CONTAINER_TARGET_ID
                val bucket = grouped.getOrPut(targetId) { mutableListOf() }
                for (rElem in rulesArr) {
                    val rObj = rElem as? JsonObject ?: continue
                    val rawType = rObj["type"]?.jsonPrimitive?.contentOrNull ?: continue
                    val usePercent = rObj["usePercent"]?.jsonPrimitive?.booleanOrNull ?: false
                    for (rt in RelationType.fromSchemaName(rawType)) {
                        val rule = BlockRelationRule(type = rt, usePercent = usePercent)
                        if (rule !in bucket) bucket.add(rule)
                    }
                }
            } else {
                val rawType = item["type"]?.jsonPrimitive?.contentOrNull ?: continue
                val rawTarget = item["target"]?.jsonPrimitive?.contentOrNull
                    ?: item["targetId"]?.jsonPrimitive?.contentOrNull
                    ?: BlockRelation.CONTAINER_TARGET_ID
                val targetId = if (rawTarget.equals("parent", ignoreCase = true)) {
                    BlockRelation.CONTAINER_TARGET_ID
                } else {
                    rawTarget
                }
                val usePercent = item["usePercent"]?.jsonPrimitive?.booleanOrNull ?: false
                val bucket = grouped.getOrPut(targetId) { mutableListOf() }
                for (rt in RelationType.fromSchemaName(rawType)) {
                    val rule = BlockRelationRule(type = rt, usePercent = usePercent)
                    if (rule !in bucket) bucket.add(rule)
                }
            }
        }
        return grouped.map { (targetId, rules) -> BlockRelation(targetId = targetId, rules = rules) }
    }

    /**
     * 【阶段二核心引擎】：将素材库中的视觉切片全自动智能装配到线框插槽中。
     *
     * 匹配策略：
     * 1. 语义分类池：背景底图、Spin核心按键、滚轴图案(Symbols)、常规控制按键、HUD/底栏、标题Logo；
     * 2. 插槽角色路由：根据 slotRole、type、id 及父级上下文智能推断；
     * 3. 滚轴符号轮播：按顺序轮播丰富图案，避免千篇一律；
     * 4. 纵横比守恒与居中：严格遵循素材物理尺寸与比例，解除纯容器遮盖。
     */
    private fun autoFitAssetsToSlots(
        blocks: List<UIStudioBlock>,
        slotRoleMap: Map<String, String>,
        assetLibrary: UIAssetLibrary
    ): List<UIStudioBlock> {
        // 哈希→素材反查索引（用于识别已被显式绑定的素材，避免重复分配）
        val assetByHash = assetLibrary.items.associateBy { it.hash }

        // 收集已显式绑定的素材，避免重复分配
        val usedAssetNames = mutableSetOf<String>()
        fun collectBound(list: List<UIStudioBlock>) {
            for (b in list) {
                b.url?.let { hash ->
                    assetByHash[hash]?.let { asset ->
                        usedAssetNames.add(asset.name.lowercase())
                    }
                }
                collectBound(b.children)
            }
        }
        collectBound(blocks)

        // 语义分类池
        val classified = assetLibrary.items.groupBy { AssetManifestHelper.categorizeAsset(it.name) }
        val backgrounds = classified[AssetSemanticCategory.BACKGROUND].orEmpty().sortedByDescending { it.width * it.height }
        val spinButtons = classified[AssetSemanticCategory.SPIN_BUTTON].orEmpty()
        val reelSymbols = classified[AssetSemanticCategory.REEL_SYMBOL].orEmpty()
        val generalButtons = classified[AssetSemanticCategory.BUTTON].orEmpty()
        val hudFrames = classified[AssetSemanticCategory.HUD_FRAME].orEmpty()
        val titleLogos = classified[AssetSemanticCategory.TITLE_LOGO].orEmpty()

        var symbolCursor = 0
        val usedButtons = mutableSetOf<String>()

        fun fitRecursive(blockList: List<UIStudioBlock>, parentId: String = ""): List<UIStudioBlock> {
            return blockList.map { block ->
                // 如果当前节点为独立页面引用实例，绝对禁止为其自动绑定切片或篡改容器尺寸
                if (!block.targetPageId.isNullOrBlank()) {
                    return@map block
                }
                val explicitRole = slotRoleMap[block.id]
                // 如果当前节点已有切片绑定，或属于无顯式插槽角色的 VIEW / LIST / TEXT / SPINE 容器，仅递归处理子组件，严禁强绑切片贴图
                if (block.url != null || (explicitRole.isNullOrBlank() && (block.type == UIBlockType.COMPONENT || block.type == UIBlockType.LIST || block.type == UIBlockType.TEXT || block.type == UIBlockType.SPINE || block.children.isNotEmpty()))) {
                    return@map block.copy(children = fitRecursive(block.children, block.id))
                }

                val idLower = block.id.lowercase()
                val parentLower = parentId.lowercase()

                // 推断该插槽的最佳语义角色
                val targetCategory: AssetSemanticCategory? = when {
                    explicitRole.equals("BACKGROUND", true) || idLower.contains("bg") || idLower.contains("background") ->
                        AssetSemanticCategory.BACKGROUND
                    explicitRole.equals("SPIN_BUTTON", true) || idLower.contains("spin") ->
                        AssetSemanticCategory.SPIN_BUTTON
                    explicitRole.equals("REEL_SYMBOL", true) || idLower.contains("sym") || idLower.contains("icon") || idLower.contains("slot_") || parentLower.contains("col_") || parentLower.contains("reel_") ->
                        AssetSemanticCategory.REEL_SYMBOL
                    explicitRole.equals("BUTTON", true) || explicitRole.equals("BET_CONTROL", true) || block.type == UIBlockType.BUTTON || idLower.contains("btn") ->
                        AssetSemanticCategory.BUTTON
                    explicitRole.equals("HUD_FRAME", true) || idLower.contains("hud") || idLower.contains("balance") || idLower.contains("bar") || idLower.contains("jackpot") ->
                        AssetSemanticCategory.HUD_FRAME
                    explicitRole.equals("TITLE_LOGO", true) || idLower.contains("logo") || idLower.contains("title") ->
                        AssetSemanticCategory.TITLE_LOGO
                    else -> null
                }

                // 从对应分类池挑选切片
                val candidateAsset: UIAssetItem? = when (targetCategory) {
                    AssetSemanticCategory.BACKGROUND -> {
                        backgrounds.firstOrNull { it.name.lowercase() !in usedAssetNames } ?: backgrounds.firstOrNull()
                    }
                    AssetSemanticCategory.SPIN_BUTTON -> {
                        spinButtons.firstOrNull { it.name.lowercase() !in usedAssetNames }
                            ?: generalButtons.firstOrNull { it.name.lowercase().contains("spin") }
                            ?: spinButtons.firstOrNull()
                    }
                    AssetSemanticCategory.REEL_SYMBOL -> {
                        if (reelSymbols.isNotEmpty()) {
                            val pick = reelSymbols[symbolCursor % reelSymbols.size]
                            symbolCursor++
                            pick
                        } else null
                    }
                    AssetSemanticCategory.BUTTON -> {
                        val matched = generalButtons.firstOrNull { btn ->
                            val bName = btn.name.lowercase()
                            bName !in usedButtons && when {
                                idLower.contains("line") -> bName.contains("line")
                                idLower.contains("bet") -> bName.contains("bet")
                                idLower.contains("plus") || idLower.contains("add") -> bName.contains("plus") || bName.contains("add")
                                idLower.contains("minus") || idLower.contains("sub") -> bName.contains("minus") || bName.contains("sub")
                                idLower.contains("max") -> bName.contains("max")
                                idLower.contains("auto") -> bName.contains("auto")
                                else -> false
                            }
                        } ?: generalButtons.firstOrNull { it.name.lowercase() !in usedButtons }
                        matched?.also { usedButtons.add(it.name.lowercase()) }
                    }
                    AssetSemanticCategory.HUD_FRAME -> {
                        hudFrames.firstOrNull { it.name.lowercase() !in usedAssetNames } ?: hudFrames.firstOrNull()
                    }
                    AssetSemanticCategory.TITLE_LOGO -> {
                        titleLogos.firstOrNull { it.name.lowercase() !in usedAssetNames } ?: titleLogos.firstOrNull()
                    }
                    else -> null
                }

                // 执行物理装配（哈希引用绑定）
                if (candidateAsset != null) {
                    usedAssetNames.add(candidateAsset.name.lowercase())

                    // 保持素材原生纵横比，在目标槽位框内等比内切居中（Contain Fit），防止撑破父容器
                    val newBounds = if (candidateAsset.width > 0 && candidateAsset.height > 0) {
                        val assetW = candidateAsset.width.toFloat()
                        val assetH = candidateAsset.height.toFloat()
                        val assetRatio = assetW / assetH
                        val curX = block.bounds.left
                        val curY = block.bounds.top
                        val curW = block.bounds.width
                        val curH = block.bounds.height

                        if (curW <= 0f || curH <= 0f || (curW == 100f && curH == 100f)) {
                            SerialRect(curX, curY, curX + assetW, curY + assetH)
                        } else {
                            val curRatio = curW / curH
                            if (kotlin.math.abs(curRatio - assetRatio) > 0.05f) {
                                val scale = minOf(curW / assetW, curH / assetH)
                                val fitW = assetW * scale
                                val fitH = assetH * scale
                                val fitX = curX + (curW - fitW) / 2f
                                val fitY = curY + (curH - fitH) / 2f
                                SerialRect(fitX, fitY, fitX + fitW, fitY + fitH)
                            } else {
                                block.bounds
                            }
                        }
                    } else {
                        block.bounds
                    }

                    block.copy(
                        url = candidateAsset.hash,
                        bounds = newBounds,
                        children = fitRecursive(block.children, block.id)
                    )
                } else {
                    block.copy(children = fitRecursive(block.children, block.id))
                }
            }
        }

        return fitRecursive(blocks)
    }

    /**
     * 容错解析图元类型枚举
     */
    private fun parseBlockType(typeStr: String): UIBlockType {
        val upper = typeStr.uppercase().trim()
        return try {
            UIBlockType.valueOf(upper)
        } catch (_: Exception) {
            when {
                upper == "LIST" || upper == "GLIST" || upper == "ROLL_LIST" || upper == "REEL" -> UIBlockType.LIST
                upper == "SPINE" || upper == "SKELETON" -> UIBlockType.SPINE
                upper == "MOVIECLIP" || upper == "MOVIE_CLIP" || upper == "GMOVIECLIP" -> UIBlockType.MOVIE_CLIP
                upper == "LOADER" || upper == "GLOADER" -> UIBlockType.LOADER
                upper == "GRAPH" || upper == "GGRAPH" || upper == "SHAPE" -> UIBlockType.GRAPH
                upper == "GROUP" || upper == "GGROUP" -> UIBlockType.GROUP
                upper == "FLEXBOX" || upper == "FLEX_BOX" -> UIBlockType.FLEXBOX
                upper == "LABEL" || upper == "GLABEL" -> UIBlockType.LABEL
                upper == "TREE" || upper == "GTREE" -> UIBlockType.TREE
                upper == "SHADERGRAPH" || upper == "SHADER_GRAPH" -> UIBlockType.SHADER_GRAPH
                upper.contains("BG") || upper.contains("BACK") || upper == "ICON" || upper == "SYMBOL" -> UIBlockType.IMAGE
                upper.contains("BTN") || upper.contains("BUTTON") || upper.contains("SPIN") -> UIBlockType.BUTTON
                upper.contains("TEXT") -> UIBlockType.TEXT
                else -> UIBlockType.COMPONENT
            }
        }
    }

    /**
     * 安全更新图元 [BlockProperties] 中的通用导出属性 [CommonElementProperties]。
     * 若当前 [props] 为 null，则按 [type] 构建默认属性实例后再执行变换。
     */
    fun withCommonProperties(
        props: BlockProperties?,
        type: UIBlockType,
        transform: (CommonElementProperties) -> CommonElementProperties
    ): BlockProperties {
        val base = props ?: createDefaultPropertiesForType(type)
        val updatedCommon = transform(base.common)
        return when (base) {
            is BlockProperties.ImageProperties -> base.copy(common = updatedCommon)
            is BlockProperties.ButtonProperties -> base.copy(common = updatedCommon)
            is BlockProperties.ViewProperties -> base.copy(common = updatedCommon)
            is BlockProperties.TextProperties -> base.copy(common = updatedCommon)
            is BlockProperties.InputProperties -> base.copy(common = updatedCommon)
            is BlockProperties.ListProperties -> base.copy(common = updatedCommon)
            is BlockProperties.ProgressBarProperties -> base.copy(common = updatedCommon)
            is BlockProperties.SliderProperties -> base.copy(common = updatedCommon)
            is BlockProperties.ComboBoxProperties -> base.copy(common = updatedCommon)
            is BlockProperties.LoaderProperties -> base.copy(common = updatedCommon)
            is BlockProperties.SpineProperties -> base.copy(common = updatedCommon)
            is BlockProperties.ScrollBarProperties -> base.copy(common = updatedCommon)
            is BlockProperties.GraphProperties -> base.copy(common = updatedCommon)
            is BlockProperties.GroupProperties -> base.copy(common = updatedCommon)
            is BlockProperties.MovieClipProperties -> base.copy(common = updatedCommon)
            is BlockProperties.FlexboxProperties -> base.copy(common = updatedCommon)
            is BlockProperties.LabelProperties -> base.copy(common = updatedCommon)
            is BlockProperties.TreeProperties -> base.copy(common = updatedCommon)
            is BlockProperties.ShaderGraphProperties -> base.copy(common = updatedCommon)
        }
    }

    /**
     * 解析 UI 元件通用配置属性 (CommonElementProperties)
     */
    private fun parseCommonProperties(
        propObj: JsonObject,
        existingCommon: CommonElementProperties = CommonElementProperties()
    ): CommonElementProperties {
        val commonObj = propObj["common"] as? JsonObject
        val visible = (commonObj?.get("visible") ?: propObj["visible"])?.jsonPrimitive?.booleanOrNull
            ?: existingCommon.visible
        val blendMode = (commonObj?.get("blendMode") ?: propObj["blendMode"])?.jsonPrimitive?.contentOrNull
            ?: existingCommon.blendMode
        val customData = (commonObj?.get("customData") ?: propObj["customData"])?.jsonPrimitive?.contentOrNull
            ?: existingCommon.customData

        val filterObj = (commonObj?.get("colorFilter") ?: propObj["colorFilter"]) as? JsonObject
        val colorFilter = if (filterObj != null) {
            val baseFilter = existingCommon.colorFilter ?: ColorFilterConfig()
            ColorFilterConfig(
                brightness = filterObj["brightness"]?.jsonPrimitive?.floatOrNull ?: baseFilter.brightness,
                contrast = filterObj["contrast"]?.jsonPrimitive?.floatOrNull ?: baseFilter.contrast,
                saturation = filterObj["saturation"]?.jsonPrimitive?.floatOrNull ?: baseFilter.saturation,
                hue = filterObj["hue"]?.jsonPrimitive?.floatOrNull ?: baseFilter.hue
            )
        } else {
            existingCommon.colorFilter
        }

        return CommonElementProperties(
            visible = visible,
            blendMode = blendMode,
            colorFilter = colorFilter,
            customData = customData
        )
    }

    /**
     * 解析基础图元专属的高级配置属性 (BlockProperties)，覆盖全量 20 个基础组件类型
     */
    fun parseBlockProperties(
        type: UIBlockType,
        propObj: JsonObject?,
        existingProps: BlockProperties? = null
    ): BlockProperties? {
        if (propObj == null || propObj.isEmpty()) {
            return existingProps ?: createDefaultPropertiesForType(type)
        }

        val common = parseCommonProperties(propObj, existingProps?.common ?: CommonElementProperties())

        return when (type) {
            UIBlockType.LIST -> {
                val base = (existingProps as? BlockProperties.ListProperties) ?: BlockProperties.ListProperties()
                val parsedItems = (propObj["listItems"] as? JsonArray)?.mapNotNull { el ->
                    val itemObj = el as? JsonObject ?: return@mapNotNull null
                    BlockProperties.ListItemData(
                        url = itemObj["url"]?.jsonPrimitive?.contentOrNull ?: "",
                        title = itemObj["title"]?.jsonPrimitive?.contentOrNull ?: "",
                        icon = itemObj["icon"]?.jsonPrimitive?.contentOrNull ?: "",
                        name = itemObj["name"]?.jsonPrimitive?.contentOrNull ?: "",
                        selectedTitle = itemObj["selectedTitle"]?.jsonPrimitive?.contentOrNull ?: "",
                        selectedIcon = itemObj["selectedIcon"]?.jsonPrimitive?.contentOrNull ?: ""
                    )
                } ?: base.listItems
                base.copy(
                    listLayout = propObj["listLayout"]?.jsonPrimitive?.contentOrNull ?: base.listLayout,
                    lineGap = propObj["lineGap"]?.jsonPrimitive?.intOrNull ?: base.lineGap,
                    columnGap = propObj["columnGap"]?.jsonPrimitive?.intOrNull ?: base.columnGap,
                    align = propObj["align"]?.jsonPrimitive?.contentOrNull ?: base.align,
                    verticalAlign = propObj["verticalAlign"]?.jsonPrimitive?.contentOrNull ?: base.verticalAlign,
                    scrollType = propObj["scrollType"]?.jsonPrimitive?.intOrNull ?: base.scrollType,
                    overflow = propObj["overflow"]?.jsonPrimitive?.intOrNull ?: base.overflow,
                    lineCount = propObj["lineCount"]?.jsonPrimitive?.intOrNull ?: base.lineCount,
                    columnCount = propObj["columnCount"]?.jsonPrimitive?.intOrNull ?: base.columnCount,
                    autoResizeItem = propObj["autoResizeItem"]?.jsonPrimitive?.booleanOrNull ?: base.autoResizeItem,
                    defaultItem = propObj["defaultItem"]?.jsonPrimitive?.contentOrNull ?: base.defaultItem,
                    selectionMode = propObj["selectionMode"]?.jsonPrimitive?.contentOrNull ?: base.selectionMode,
                    foldHiddenItems = propObj["foldHiddenItems"]?.jsonPrimitive?.booleanOrNull ?: base.foldHiddenItems,
                    scrollItemToViewFully = propObj["scrollItemToViewFully"]?.jsonPrimitive?.booleanOrNull ?: base.scrollItemToViewFully,
                    childrenRenderOrder = propObj["childrenRenderOrder"]?.jsonPrimitive?.contentOrNull ?: base.childrenRenderOrder,
                    apexIndex = propObj["apexIndex"]?.jsonPrimitive?.intOrNull ?: base.apexIndex,
                    selectionController = propObj["selectionController"]?.jsonPrimitive?.contentOrNull ?: base.selectionController,
                    pageController = propObj["pageController"]?.jsonPrimitive?.contentOrNull ?: base.pageController,
                    margin = propObj["margin"]?.jsonPrimitive?.contentOrNull ?: base.margin,
                    treeView = propObj["treeView"]?.jsonPrimitive?.booleanOrNull ?: base.treeView,
                    clearDataOnExport = propObj["clearDataOnExport"]?.jsonPrimitive?.booleanOrNull ?: base.clearDataOnExport,
                    listItems = parsedItems,
                    common = common
                )
            }
            UIBlockType.BUTTON -> {
                val base = (existingProps as? BlockProperties.ButtonProperties) ?: BlockProperties.ButtonProperties()
                base.copy(
                    text = propObj["text"]?.jsonPrimitive?.contentOrNull ?: base.text,
                    isMultiState = propObj["isMultiState"]?.jsonPrimitive?.booleanOrNull ?: base.isMultiState,
                    downEffect = propObj["downEffect"]?.jsonPrimitive?.intOrNull ?: base.downEffect,
                    downEffectValue = propObj["downEffectValue"]?.jsonPrimitive?.floatOrNull ?: base.downEffectValue,
                    mode = propObj["mode"]?.jsonPrimitive?.contentOrNull ?: base.mode,
                    relatedController = propObj["relatedController"]?.jsonPrimitive?.contentOrNull ?: base.relatedController,
                    pageId = propObj["pageId"]?.jsonPrimitive?.contentOrNull ?: base.pageId,
                    sound = propObj["sound"]?.jsonPrimitive?.contentOrNull ?: base.sound,
                    common = common
                )
            }
            UIBlockType.COMPONENT -> {
                val base = (existingProps as? BlockProperties.ViewProperties) ?: BlockProperties.ViewProperties()
                base.copy(
                    backgroundColor = propObj["backgroundColor"]?.jsonPrimitive?.contentOrNull ?: base.backgroundColor,
                    clipOverflow = propObj["clipOverflow"]?.jsonPrimitive?.booleanOrNull ?: base.clipOverflow,
                    layoutType = propObj["layoutType"]?.jsonPrimitive?.contentOrNull ?: base.layoutType,
                    gap = propObj["gap"]?.jsonPrimitive?.intOrNull ?: base.gap,
                    flexWrap = propObj["flexWrap"]?.jsonPrimitive?.booleanOrNull ?: base.flexWrap,
                    alignItems = propObj["alignItems"]?.jsonPrimitive?.contentOrNull ?: base.alignItems,
                    justifyContent = propObj["justifyContent"]?.jsonPrimitive?.contentOrNull ?: base.justifyContent,
                    scrollType = propObj["scrollType"]?.jsonPrimitive?.intOrNull ?: base.scrollType,
                    overflow = propObj["overflow"]?.jsonPrimitive?.intOrNull ?: base.overflow,
                    paddingTop = propObj["paddingTop"]?.jsonPrimitive?.intOrNull ?: base.paddingTop,
                    paddingBottom = propObj["paddingBottom"]?.jsonPrimitive?.intOrNull ?: base.paddingBottom,
                    paddingLeft = propObj["paddingLeft"]?.jsonPrimitive?.intOrNull ?: base.paddingLeft,
                    paddingRight = propObj["paddingRight"]?.jsonPrimitive?.intOrNull ?: base.paddingRight,
                    common = common
                )
            }
            UIBlockType.PROGRESS_BAR -> {
                val base = (existingProps as? BlockProperties.ProgressBarProperties) ?: BlockProperties.ProgressBarProperties()
                base.copy(
                    max = propObj["max"]?.jsonPrimitive?.doubleOrNull ?: base.max,
                    value = propObj["value"]?.jsonPrimitive?.doubleOrNull ?: base.value,
                    titleType = propObj["titleType"]?.jsonPrimitive?.contentOrNull ?: base.titleType,
                    common = common
                )
            }
            UIBlockType.SLIDER -> {
                val base = (existingProps as? BlockProperties.SliderProperties) ?: BlockProperties.SliderProperties()
                base.copy(
                    min = propObj["min"]?.jsonPrimitive?.doubleOrNull ?: base.min,
                    max = propObj["max"]?.jsonPrimitive?.doubleOrNull ?: base.max,
                    value = propObj["value"]?.jsonPrimitive?.doubleOrNull ?: base.value,
                    step = propObj["step"]?.jsonPrimitive?.doubleOrNull ?: base.step,
                    wholeNumbers = propObj["wholeNumbers"]?.jsonPrimitive?.booleanOrNull ?: base.wholeNumbers,
                    common = common
                )
            }
            UIBlockType.COMBO_BOX, UIBlockType.POPUP_MENU -> {
                val base = (existingProps as? BlockProperties.ComboBoxProperties) ?: BlockProperties.ComboBoxProperties()
                val itemsList = propObj["items"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: base.items
                base.copy(
                    items = itemsList,
                    selectedIndex = propObj["selectedIndex"]?.jsonPrimitive?.intOrNull ?: base.selectedIndex,
                    visibleItemCount = propObj["visibleItemCount"]?.jsonPrimitive?.intOrNull ?: base.visibleItemCount,
                    common = common
                )
            }
            UIBlockType.LOADER -> {
                val base = (existingProps as? BlockProperties.LoaderProperties) ?: BlockProperties.LoaderProperties()
                base.copy(
                    url = propObj["url"]?.jsonPrimitive?.contentOrNull ?: base.url,
                    fill = propObj["fill"]?.jsonPrimitive?.contentOrNull ?: base.fill,
                    clip = propObj["clip"]?.jsonPrimitive?.booleanOrNull ?: base.clip,
                    align = propObj["align"]?.jsonPrimitive?.contentOrNull ?: base.align,
                    verticalAlign = propObj["verticalAlign"]?.jsonPrimitive?.contentOrNull ?: base.verticalAlign,
                    common = common
                )
            }
            UIBlockType.SPINE -> {
                val base = (existingProps as? BlockProperties.SpineProperties) ?: BlockProperties.SpineProperties()
                base.copy(
                    animationName = propObj["animationName"]?.jsonPrimitive?.contentOrNull ?: base.animationName,
                    skinName = propObj["skinName"]?.jsonPrimitive?.contentOrNull ?: base.skinName,
                    loop = propObj["loop"]?.jsonPrimitive?.booleanOrNull ?: base.loop,
                    timeScale = propObj["timeScale"]?.jsonPrimitive?.floatOrNull ?: base.timeScale,
                    common = common
                )
            }
            UIBlockType.TEXT -> {
                val base = (existingProps as? BlockProperties.TextProperties) ?: BlockProperties.TextProperties()
                val rawColor = propObj["textColor"]?.jsonPrimitive?.contentOrNull
                    ?: propObj["color"]?.jsonPrimitive?.contentOrNull
                    ?: base.textColor
                val rawSize = propObj["textSize"]?.jsonPrimitive?.intOrNull
                    ?: propObj["fontSize"]?.jsonPrimitive?.intOrNull
                    ?: base.textSize
                val rawBold = propObj["isBold"]?.jsonPrimitive?.booleanOrNull
                    ?: propObj["bold"]?.jsonPrimitive?.booleanOrNull
                    ?: base.isBold
                val rawItalic = propObj["isItalic"]?.jsonPrimitive?.booleanOrNull
                    ?: propObj["italic"]?.jsonPrimitive?.booleanOrNull
                    ?: base.isItalic
                val rawHAlign = propObj["horizontalAlign"]?.jsonPrimitive?.contentOrNull
                    ?: propObj["align"]?.jsonPrimitive?.contentOrNull
                    ?: base.horizontalAlign
                val rawVAlign = propObj["verticalAlign"]?.jsonPrimitive?.contentOrNull
                    ?: base.verticalAlign
                val rawUbb = propObj["isUbb"]?.jsonPrimitive?.booleanOrNull
                    ?: propObj["ubb"]?.jsonPrimitive?.booleanOrNull
                    ?: base.isUbb

                base.copy(
                    text = propObj["text"]?.jsonPrimitive?.contentOrNull ?: base.text,
                    textColor = rawColor,
                    textSize = rawSize,
                    isBold = rawBold,
                    isItalic = rawItalic,
                    horizontalAlign = rawHAlign,
                    verticalAlign = rawVAlign,
                    strokeColor = propObj["strokeColor"]?.jsonPrimitive?.contentOrNull ?: base.strokeColor,
                    strokeWidth = propObj["strokeWidth"]?.jsonPrimitive?.floatOrNull ?: base.strokeWidth,
                    isUbb = rawUbb,
                    leading = propObj["leading"]?.jsonPrimitive?.intOrNull ?: base.leading,
                    letterSpacing = propObj["letterSpacing"]?.jsonPrimitive?.intOrNull ?: base.letterSpacing,
                    autoSize = propObj["autoSize"]?.jsonPrimitive?.contentOrNull ?: base.autoSize,
                    underline = propObj["underline"]?.jsonPrimitive?.booleanOrNull ?: base.underline,
                    singleLine = propObj["singleLine"]?.jsonPrimitive?.booleanOrNull ?: base.singleLine,
                    common = common
                )
            }
            UIBlockType.IMAGE -> {
                val base = (existingProps as? BlockProperties.ImageProperties) ?: BlockProperties.ImageProperties()
                val scaleModeStr = propObj["scaleMode"]?.jsonPrimitive?.contentOrNull?.uppercase()
                val legacyResizeModeStr = propObj["resizeMode"]?.jsonPrimitive?.contentOrNull?.uppercase()
                val scaleMode = when {
                    scaleModeStr == "NONE" -> ImageScaleMode.NONE
                    scaleModeStr == "NINE_PATCH" || scaleModeStr == "9PATCH" -> ImageScaleMode.NINE_PATCH
                    scaleModeStr == "TILED" || scaleModeStr == "TILE" -> ImageScaleMode.TILED
                    scaleModeStr == null && (legacyResizeModeStr == "NINE_PATCH" || legacyResizeModeStr == "9PATCH") -> ImageScaleMode.NINE_PATCH
                    else -> base.scaleMode
                }
                val npObj = propObj["ninePatchConfig"] as? JsonObject
                val ninePatch = if (npObj != null) {
                    NinePatchConfig(
                        left = npObj["left"]?.jsonPrimitive?.intOrNull ?: base.ninePatchConfig.left,
                        top = npObj["top"]?.jsonPrimitive?.intOrNull ?: base.ninePatchConfig.top,
                        right = npObj["right"]?.jsonPrimitive?.intOrNull ?: base.ninePatchConfig.right,
                        bottom = npObj["bottom"]?.jsonPrimitive?.intOrNull ?: base.ninePatchConfig.bottom
                    )
                } else base.ninePatchConfig

                base.copy(
                    scaleMode = scaleMode,
                    ninePatchConfig = ninePatch,
                    color = propObj["color"]?.jsonPrimitive?.contentOrNull ?: base.color,
                    brightness = propObj["brightness"]?.jsonPrimitive?.intOrNull ?: base.brightness,
                    flip = propObj["flip"]?.jsonPrimitive?.intOrNull ?: base.flip,
                    fillMethod = propObj["fillMethod"]?.jsonPrimitive?.intOrNull ?: base.fillMethod,
                    fillOrigin = propObj["fillOrigin"]?.jsonPrimitive?.intOrNull ?: base.fillOrigin,
                    fillClockwise = propObj["fillClockwise"]?.jsonPrimitive?.booleanOrNull ?: base.fillClockwise,
                    fillAmount = propObj["fillAmount"]?.jsonPrimitive?.floatOrNull ?: base.fillAmount,
                    common = common
                )
            }
            UIBlockType.SCROLL_BAR -> {
                val base = (existingProps as? BlockProperties.ScrollBarProperties) ?: BlockProperties.ScrollBarProperties()
                base.copy(
                    fixedGripSize = propObj["fixedGripSize"]?.jsonPrimitive?.booleanOrNull ?: base.fixedGripSize,
                    arrowButton = propObj["arrowButton"]?.jsonPrimitive?.booleanOrNull ?: base.arrowButton,
                    common = common
                )
            }
            UIBlockType.INPUT -> {
                val base = (existingProps as? BlockProperties.InputProperties) ?: BlockProperties.InputProperties()
                val rawHint = propObj["hintText"]?.jsonPrimitive?.contentOrNull
                    ?: propObj["promptText"]?.jsonPrimitive?.contentOrNull
                    ?: propObj["text"]?.jsonPrimitive?.contentOrNull
                    ?: base.hintText
                val rawColor = propObj["textColor"]?.jsonPrimitive?.contentOrNull
                    ?: propObj["color"]?.jsonPrimitive?.contentOrNull
                    ?: base.textColor
                val rawSize = propObj["textSize"]?.jsonPrimitive?.intOrNull
                    ?: propObj["fontSize"]?.jsonPrimitive?.intOrNull
                    ?: base.textSize
                val rawBold = propObj["isBold"]?.jsonPrimitive?.booleanOrNull
                    ?: propObj["bold"]?.jsonPrimitive?.booleanOrNull
                    ?: base.isBold
                val rawItalic = propObj["isItalic"]?.jsonPrimitive?.booleanOrNull
                    ?: propObj["italic"]?.jsonPrimitive?.booleanOrNull
                    ?: base.isItalic
                val rawHAlign = propObj["horizontalAlign"]?.jsonPrimitive?.contentOrNull
                    ?: propObj["align"]?.jsonPrimitive?.contentOrNull
                    ?: base.horizontalAlign
                val rawVAlign = propObj["verticalAlign"]?.jsonPrimitive?.contentOrNull
                    ?: base.verticalAlign
                val rawPassword = propObj["isPassword"]?.jsonPrimitive?.booleanOrNull
                    ?: (propObj["keyboardType"]?.jsonPrimitive?.contentOrNull?.equals("Password", true) == true)

                base.copy(
                    hintText = rawHint,
                    textColor = rawColor,
                    textSize = rawSize,
                    maxLength = propObj["maxLength"]?.jsonPrimitive?.intOrNull ?: base.maxLength,
                    isBold = rawBold,
                    isItalic = rawItalic,
                    horizontalAlign = rawHAlign,
                    verticalAlign = rawVAlign,
                    strokeColor = propObj["strokeColor"]?.jsonPrimitive?.contentOrNull ?: base.strokeColor,
                    strokeWidth = propObj["strokeWidth"]?.jsonPrimitive?.floatOrNull ?: base.strokeWidth,
                    isPassword = rawPassword,
                    singleLine = propObj["singleLine"]?.jsonPrimitive?.booleanOrNull ?: base.singleLine,
                    common = common
                )
            }
            UIBlockType.GRAPH -> {
                val base = (existingProps as? BlockProperties.GraphProperties) ?: BlockProperties.GraphProperties()
                base.copy(
                    shape = propObj["shape"]?.jsonPrimitive?.contentOrNull ?: base.shape,
                    fillColor = propObj["fillColor"]?.jsonPrimitive?.contentOrNull ?: base.fillColor,
                    lineSize = propObj["lineSize"]?.jsonPrimitive?.intOrNull ?: base.lineSize,
                    lineColor = propObj["lineColor"]?.jsonPrimitive?.contentOrNull ?: base.lineColor,
                    cornerRadius = propObj["cornerRadius"]?.jsonPrimitive?.intOrNull ?: base.cornerRadius,
                    sides = propObj["sides"]?.jsonPrimitive?.intOrNull ?: base.sides,
                    startAngle = propObj["startAngle"]?.jsonPrimitive?.floatOrNull ?: base.startAngle,
                    common = common
                )
            }
            UIBlockType.GROUP -> {
                val base = (existingProps as? BlockProperties.GroupProperties) ?: BlockProperties.GroupProperties()
                base.copy(
                    groupLayout = propObj["groupLayout"]?.jsonPrimitive?.intOrNull ?: base.groupLayout,
                    columnGap = propObj["columnGap"]?.jsonPrimitive?.intOrNull ?: base.columnGap,
                    lineGap = propObj["lineGap"]?.jsonPrimitive?.intOrNull ?: base.lineGap,
                    autoSizeDisabled = propObj["autoSizeDisabled"]?.jsonPrimitive?.booleanOrNull ?: base.autoSizeDisabled,
                    excludeInvisibles = propObj["excludeInvisibles"]?.jsonPrimitive?.booleanOrNull ?: base.excludeInvisibles,
                    mainGridIndex = propObj["mainGridIndex"]?.jsonPrimitive?.intOrNull ?: base.mainGridIndex,
                    mainGridMinSize = propObj["mainGridMinSize"]?.jsonPrimitive?.intOrNull ?: base.mainGridMinSize,
                    common = common
                )
            }
            UIBlockType.MOVIE_CLIP -> {
                val base = (existingProps as? BlockProperties.MovieClipProperties) ?: BlockProperties.MovieClipProperties()
                base.copy(
                    url = propObj["url"]?.jsonPrimitive?.contentOrNull ?: base.url,
                    frame = propObj["frame"]?.jsonPrimitive?.intOrNull ?: base.frame,
                    interval = propObj["interval"]?.jsonPrimitive?.intOrNull ?: base.interval,
                    playing = propObj["playing"]?.jsonPrimitive?.booleanOrNull ?: base.playing,
                    repeatDelay = propObj["repeatDelay"]?.jsonPrimitive?.intOrNull ?: base.repeatDelay,
                    swing = propObj["swing"]?.jsonPrimitive?.booleanOrNull ?: base.swing,
                    timeScale = propObj["timeScale"]?.jsonPrimitive?.floatOrNull ?: base.timeScale,
                    color = propObj["color"]?.jsonPrimitive?.contentOrNull ?: base.color,
                    common = common
                )
            }
            UIBlockType.FLEXBOX -> {
                val base = (existingProps as? BlockProperties.FlexboxProperties) ?: BlockProperties.FlexboxProperties()
                base.copy(
                    layoutType = propObj["layoutType"]?.jsonPrimitive?.contentOrNull ?: base.layoutType,
                    gap = propObj["gap"]?.jsonPrimitive?.intOrNull ?: base.gap,
                    flexWrap = propObj["flexWrap"]?.jsonPrimitive?.booleanOrNull ?: base.flexWrap,
                    alignItems = propObj["alignItems"]?.jsonPrimitive?.contentOrNull ?: base.alignItems,
                    justifyContent = propObj["justifyContent"]?.jsonPrimitive?.contentOrNull ?: base.justifyContent,
                    backgroundColor = propObj["backgroundColor"]?.jsonPrimitive?.contentOrNull ?: base.backgroundColor,
                    clipOverflow = propObj["clipOverflow"]?.jsonPrimitive?.booleanOrNull ?: base.clipOverflow,
                    common = common
                )
            }
            UIBlockType.LABEL -> {
                val base = (existingProps as? BlockProperties.LabelProperties) ?: BlockProperties.LabelProperties()
                val rawTitle = propObj["title"]?.jsonPrimitive?.contentOrNull
                    ?: propObj["text"]?.jsonPrimitive?.contentOrNull
                    ?: base.title
                val rawTitleColor = propObj["titleColor"]?.jsonPrimitive?.contentOrNull
                    ?: propObj["color"]?.jsonPrimitive?.contentOrNull
                    ?: base.titleColor
                val rawTitleFontSize = propObj["titleFontSize"]?.jsonPrimitive?.intOrNull
                    ?: propObj["fontSize"]?.jsonPrimitive?.intOrNull
                    ?: base.titleFontSize
                base.copy(
                    title = rawTitle,
                    titleColor = rawTitleColor,
                    titleFontSize = rawTitleFontSize,
                    icon = propObj["icon"]?.jsonPrimitive?.contentOrNull ?: base.icon,
                    editable = propObj["editable"]?.jsonPrimitive?.booleanOrNull ?: base.editable,
                    color = propObj["color"]?.jsonPrimitive?.contentOrNull ?: base.color,
                    common = common
                )
            }
            UIBlockType.TREE -> {
                val base = (existingProps as? BlockProperties.TreeProperties) ?: BlockProperties.TreeProperties()
                base.copy(
                    indent = propObj["indent"]?.jsonPrimitive?.intOrNull ?: base.indent,
                    clickToExpand = propObj["clickToExpand"]?.jsonPrimitive?.intOrNull ?: base.clickToExpand,
                    listLayout = propObj["listLayout"]?.jsonPrimitive?.contentOrNull ?: base.listLayout,
                    lineGap = propObj["lineGap"]?.jsonPrimitive?.intOrNull ?: base.lineGap,
                    columnGap = propObj["columnGap"]?.jsonPrimitive?.intOrNull ?: base.columnGap,
                    defaultItem = propObj["defaultItem"]?.jsonPrimitive?.contentOrNull ?: base.defaultItem,
                    selectionMode = propObj["selectionMode"]?.jsonPrimitive?.contentOrNull ?: base.selectionMode,
                    selectionController = propObj["selectionController"]?.jsonPrimitive?.contentOrNull ?: base.selectionController,
                    autoResizeItem = propObj["autoResizeItem"]?.jsonPrimitive?.booleanOrNull ?: base.autoResizeItem,
                    align = propObj["align"]?.jsonPrimitive?.contentOrNull ?: base.align,
                    verticalAlign = propObj["verticalAlign"]?.jsonPrimitive?.contentOrNull ?: base.verticalAlign,
                    common = common
                )
            }
            UIBlockType.SHADER_GRAPH -> {
                val base = (existingProps as? BlockProperties.ShaderGraphProperties) ?: BlockProperties.ShaderGraphProperties()
                val parsedShaders = (propObj["shaders"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: base.shaders
                val parsedVectors = (propObj["vectors"] as? JsonObject)?.mapValues { it.value.jsonPrimitive.content } ?: base.vectors
                base.copy(
                    renderOrder = propObj["renderOrder"]?.jsonPrimitive?.intOrNull ?: base.renderOrder,
                    shaders = parsedShaders,
                    vectors = parsedVectors,
                    common = common
                )
            }
        }
    }

    /**
     * 局部补丁操作返回结果
     */
    data class PatchElementsResult(
        val isSuccess: Boolean,
        val updatedPage: UIStudioPage? = null,
        val patchedCount: Int = 0,
        val summary: String = "",
        val errorMessage: String? = null,
        val routedPages: List<UIStudioPage> = emptyList() // ★ 被自动路由修改的关联子页面列表（需原子刷盘）
    )

    /**
     * 前置刚性数据格式审核：验证 PATCH 模式 elements 操作列表
     */
    private fun validatePatchList(
        patchList: List<JsonObject>,
        targetPage: UIStudioPage,
        availablePages: List<UIStudioPage>,
        assetLibrary: UIAssetLibrary
    ): String? {
        val availablePageIds = availablePages.map { it.id }.toSet()
        val validAssetHashes = assetLibrary.items.map { it.hash.lowercase().trim() }.toSet()
        val existingBlockIds = mutableSetOf<String>()
        fun collectExistingIds(blocks: List<UIStudioBlock>) {
            for (b in blocks) {
                existingBlockIds.add(b.id)
                if (b.children.isNotEmpty()) collectExistingIds(b.children)
            }
        }
        collectExistingIds(targetPage.blocks)

        for ((index, patch) in patchList.withIndex()) {
            val step = "第 ${index + 1} 项补丁"
            val op = patch["op"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "UPDATE"
            if (op !in listOf("UPDATE", "ADD", "REMOVE", "DELETE")) {
                return "$step: 缺少或包含非法的操作动词 'op' (当前值: '${patch["op"]?.jsonPrimitive?.contentOrNull}')，仅支持 UPDATE, ADD, REMOVE"
            }

            val id = patch["id"]?.jsonPrimitive?.contentOrNull

            // ★ v3 支持 PATCH 更新页面根 controllers/transitions 保留字 "__page_root__"
            if (id == "__page_root__") {
                if (op != "UPDATE") {
                    return "$step: 保留标识符 '__page_root__' 仅支持 UPDATE 操作"
                }
                continue
            }

            when (op) {
                "UPDATE" -> {
                    if (id.isNullOrBlank()) {
                        return "$step: UPDATE 操作必须指定非空的 'id'"
                    }
                    if (id !in existingBlockIds) {
                        return "$step: UPDATE 目标图元 '$id' 在当前页面 [${targetPage.id}] 中不存在"
                    }
                    patch["width"]?.jsonPrimitive?.floatOrNull?.let { w ->
                        if (w <= 0f) return "$step: 图元 '$id' 修改后的 width 必须大于 0 (当前值: $w)"
                    }
                    patch["height"]?.jsonPrimitive?.floatOrNull?.let { h ->
                        if (h <= 0f) return "$step: 图元 '$id' 修改后的 height 必须大于 0 (当前值: $h)"
                    }
                    val targetPageId = patch["targetPageId"]?.jsonPrimitive?.contentOrNull?.trim()
                    if (!targetPageId.isNullOrBlank() && availablePageIds.isNotEmpty() && targetPageId !in availablePageIds) {
                        return "$step: 图元 '$id' 指定的引用目标页面 '$targetPageId' 不存在"
                    }
                    val children = patch["children"]?.jsonArray
                    val existingBlock = findBlockRecursively(targetPage.blocks, id)
                    val effectiveTargetPageId = targetPageId ?: existingBlock?.targetPageId
                    val effectiveType = patch["type"]?.jsonPrimitive?.contentOrNull?.let { parseBlockType(it) } ?: existingBlock?.type ?: UIBlockType.COMPONENT
                    if (!effectiveTargetPageId.isNullOrBlank()) {
                        if (children != null && children.isNotEmpty()) {
                            return "$step: 图元 '$id' 为页面引用实例 (targetPageId='$effectiveTargetPageId')，架构红线严禁在 children 中内联塞入子图元！其子组件必须在独立页面内维护"
                        }
                    }
                    // S1/S2 契约拦截：非白名单类型（含 LIST）携带 children 报错
                    if (children != null && children.isNotEmpty() && effectiveTargetPageId.isNullOrBlank()) {
                        if (effectiveType == UIBlockType.LIST) {
                            return "$step: 图元 '$id' (类型 LIST) 禁止携带静态 children！列表项请通过 properties.defaultItem 指定 Item 模板页，并通过 properties.listItems 填充列表数据。"
                        }
                        if (!com.uiforge.model.ui.UIStudioNestingContract.allowsContractChildren(effectiveType)) {
                            return "$step: 图元 '$id' (类型 $effectiveType) 不在官方复合组件白名单内，禁止携带 children！界面级复合单元请拆分为独立页面。"
                        }
                    }
                    val typeStr = patch["type"]?.jsonPrimitive?.contentOrNull?.uppercase()?.trim()
                    if (typeStr == "CONTAINER") {
                        return "$step: 类型 'CONTAINER' 已彻底废弃，请使用 'VIEW' 或 'LIST'"
                    }
                    val reqAssetHash = patch["assetHash"]?.jsonPrimitive?.contentOrNull?.trim()
                    if (!reqAssetHash.isNullOrBlank() && validAssetHashes.isNotEmpty() && reqAssetHash.lowercase() !in validAssetHashes) {
                        return "$step: 图元 '$id' 指定的 assetHash '$reqAssetHash' 在当前工程素材库中不存在！严禁伪造或预填不存在的 Hash。若为新生成的图片，必须先通过 'ask_user_question' 征得用户同意，并调用 'save_image_to_asset_library' 落盘入库获取真实 assetHash 后方可装配。"
                    }
                }
                "REMOVE", "DELETE" -> {
                    if (id.isNullOrBlank()) {
                        return "$step: REMOVE 操作必须指定非空的 'id'"
                    }
                    if (id !in existingBlockIds) {
                        return "$step: REMOVE 目标图元 '$id' 在当前页面 [${targetPage.id}] 中不存在"
                    }
                }
                "ADD" -> {
                    if (id.isNullOrBlank()) {
                        return "$step: ADD 新图元必须指定非空的 'id'"
                    }
                    patch["width"]?.jsonPrimitive?.floatOrNull?.let { w ->
                        if (w <= 0f) return "$step: 新图元 '$id' 的 width 必须大于 0 (当前值: $w)"
                    }
                    patch["height"]?.jsonPrimitive?.floatOrNull?.let { h ->
                        if (h <= 0f) return "$step: 新图元 '$id' 的 height 必须大于 0 (当前值: $h)"
                    }
                    val newType = patch["type"]?.jsonPrimitive?.contentOrNull?.uppercase()?.trim()
                    if (newType == "CONTAINER") {
                        return "$step: 类型 'CONTAINER' 已彻底废弃，请使用 'VIEW' 或 'LIST'"
                    }
                    val parentBlockId = patch["parentBlockId"]?.jsonPrimitive?.contentOrNull
                    if (!parentBlockId.isNullOrBlank()) {
                        if (parentBlockId !in existingBlockIds) {
                            return "$step: ADD 指定的父容器 parentBlockId '$parentBlockId' 在当前页面中不存在"
                        }
                        val parentBlock = findBlockRecursively(targetPage.blocks, parentBlockId)
                        if (parentBlock != null && parentBlock.targetPageId.isNullOrBlank()) {
                            if (parentBlock.type == UIBlockType.LIST) {
                                return "$step: ADD 指定的父容器 '$parentBlockId' (类型 LIST) 禁止向其注入静态 children！请改用 properties.defaultItem 指定 Item 模板页，并通过 properties.listItems 填充列表数据。"
                            }
                            if (!UIStudioNestingContract.allowsContractChildren(parentBlock.type)) {
                                return "$step: ADD 指定的父容器 '$parentBlockId' (类型 ${parentBlock.type}) 不在官方复合组件白名单内，禁止向其注入子组件！"
                            }
                        }
                    }
                    val newTargetPageId = patch["targetPageId"]?.jsonPrimitive?.contentOrNull?.trim()
                    val children = patch["children"]?.jsonArray
                    if (!newTargetPageId.isNullOrBlank() && children != null && children.isNotEmpty()) {
                        return "$step: 新图元 '$id' 为页面引用实例 (targetPageId='$newTargetPageId')，严禁在 children 中内联塞入子图元"
                    }
                    val newBlockType = parseBlockType(newType ?: "COMPONENT")
                    if (newBlockType == UIBlockType.LIST && children != null && children.isNotEmpty()) {
                        return "$step: 新图元 '$id' (类型 LIST) 禁止携带静态 children！请改用 properties.defaultItem 指定 Item 模板页，并通过 properties.listItems 填充列表数据。"
                    }
                    val newAssetHash = patch["assetHash"]?.jsonPrimitive?.contentOrNull?.trim()
                    if (!newAssetHash.isNullOrBlank() && validAssetHashes.isNotEmpty() && newAssetHash.lowercase() !in validAssetHashes) {
                        return "$step: 新图元 '$id' 指定的 assetHash '$newAssetHash' 在当前工程素材库中不存在！严禁伪造或预填不存在的 Hash。若为新生成的图片，必须先通过 'ask_user_question' 征得用户同意，并调用 'save_image_to_asset_library' 落盘入库获取真实 assetHash 后方可装配。"
                    }
                }
            }
        }
        return null
    }

    /**
     * 前置刚性数据格式审核：验证排版 elements 数据
     */
    private fun validateViewLayoutData(
        rawElements: JsonArray,
        availablePages: List<UIStudioPage>,
        assetLibrary: UIAssetLibrary,
        allowEmpty: Boolean = false
    ): String? {
        if (!allowEmpty && rawElements.isEmpty()) {
            return "全量排版数据中 elements 数组不能为空"
        }
        val availablePageIds = availablePages.map { it.id }.toSet()
        val visitedIds = mutableSetOf<String>()
        val validAssetHashes = assetLibrary.items.map { it.hash.lowercase() }.toSet()

        fun validateBlockNode(obj: JsonObject, path: String): String? {
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim()
            if (id.isNullOrBlank()) {
                return "$path: 图元缺少必填的 'id' 字段"
            }
            if (id in visitedIds) {
                return "$path: 图元 ID '$id' 重复，同一视图内图元 ID 必须唯一"
            }
            visitedIds.add(id)

            // ★ 规范 S3：控制器/动效 Root-Only 硬拦截（防 AI 按导出契约把 controllers 塞进图元）
            if (obj.containsKey("controllers") || obj.containsKey("transitions")) {
                return "$path (图元 '$id'): 架构红线！控制器(controllers)与动效(transitions)仅允许在页面根声明 (Root-Only)，" +
                    "严禁挂载在任何图元子节点。请在 op 级参数（REPLACE_PAGE 的 controllers/transitions）中声明页面根配置。"
            }

            val typeStr = obj["type"]?.jsonPrimitive?.contentOrNull?.uppercase()?.trim()
            if (typeStr == "CONTAINER") {
                return "$path (图元 '$id'): 类型 'CONTAINER' 已彻底废弃，请使用 'VIEW' 或 'LIST'"
            }
            val type = parseBlockType(typeStr ?: "COMPONENT")

            obj["width"]?.jsonPrimitive?.floatOrNull?.let { w ->
                if (w <= 0f) return "$path (图元 '$id'): width 必须大于 0 (当前值: $w)"
            }
            obj["height"]?.jsonPrimitive?.floatOrNull?.let { h ->
                if (h <= 0f) return "$path (图元 '$id'): height 必须大于 0 (当前值: $h)"
            }

            val targetPageId = obj["targetPageId"]?.jsonPrimitive?.contentOrNull?.trim()
            val children = obj["children"]?.jsonArray
            if (!targetPageId.isNullOrBlank()) {
                if (availablePageIds.isNotEmpty() && targetPageId !in availablePageIds) {
                    return "$path (图元 '$id'): 指定的引用页面 targetPageId '$targetPageId' 不存在"
                }
                if (children != null && children.isNotEmpty()) {
                    return "$path (图元 '$id'): 是页面引用实例 (targetPageId='$targetPageId')，严禁在 children 中内联塞入子图元！" +
                        "组件内容必须在其独立子页面中维护。"
                }
            }

            // ★ 规范 S1/S2 扁平化架构契约校验
            if (children != null && children.isNotEmpty()) {
                if (type == UIBlockType.LIST) {
                    return "$path (图元 '$id', 类型 LIST): 架构红线！LIST 禁止携带静态 children。" +
                        "请改用 properties.defaultItem 指定 Item 模板页，并通过 properties.listItems 填充列表数据。"
                }
                // S1 红线：无引用的 COMPONENT 禁止内联 children
                if (type == UIBlockType.COMPONENT && targetPageId.isNullOrBlank()) {
                    return "$path (图元 '$id'): 架构红线！无引用的 COMPONENT 禁止内联 children。" +
                        "界面级复合单元必须拆分为独立页面 (REPLACE_PAGE 新建 viewName) 并通过 targetPageId 外部引用，" +
                        "严禁在当前页面内内联子页面数据。"
                }
                if (!UIStudioNestingContract.allowsContractChildren(type)) {
                    return "$path (图元 '$id', 类型 ${typeStr}): 架构红线！该类型不允许内嵌子图元。" +
                        "仅官方复合组件与布局容器 (BUTTON/PROGRESS_BAR/SLIDER/SCROLL_BAR/GROUP/FLEXBOX/LABEL/TREE) 允许携带子节点"
                }
                // S2：受限组件子节点必须全为叶子（GROUP/FLEXBOX/TREE 容器除外）
                if (type !in setOf(UIBlockType.GROUP, UIBlockType.FLEXBOX, UIBlockType.TREE) &&
                    children.any { (it as? JsonObject)?.get("children")?.jsonArray?.isNotEmpty() == true }
                ) {
                    return "$path (图元 '$id'): 官方复合组件的契约子节点必须为叶子图元，检测到二次嵌套子树！"
                }
            }

            val reqAssetHash = obj["assetHash"]?.jsonPrimitive?.contentOrNull?.trim()
            if (!reqAssetHash.isNullOrBlank() && validAssetHashes.isNotEmpty() && reqAssetHash.lowercase() !in validAssetHashes) {
                return "$path (图元 '$id'): 指定的 assetHash '$reqAssetHash' 在当前工程素材库中不存在！严禁伪造或预填不存在的 Hash。若为新生成的图片，必须先通过 'ask_user_question' 征得用户同意，并调用 'save_image_to_asset_library' 落盘入库获取真实 assetHash 后方可装配。"
            }

            if (children != null) {
                for ((cIdx, child) in children.withIndex()) {
                    val childObj = child as? JsonObject
                        ?: return "$path (图元 '$id') -> children[$cIdx]: 格式错误，必须为 JSON 对象"
                    val childErr = validateBlockNode(childObj, "$path -> $id -> children[$cIdx]")
                    if (childErr != null) return childErr
                }
            }
            return null
        }

        for ((idx, item) in rawElements.withIndex()) {
            val blockObj = item as? JsonObject
                ?: return "elements[$idx]: 格式错误，必须为 JSON 对象"
            val err = validateBlockNode(blockObj, "elements[$idx]")
            if (err != null) return err
        }
        return null
    }

    private fun findBlockRecursively(blocks: List<UIStudioBlock>, targetId: String): UIStudioBlock? {
        for (b in blocks) {
            if (b.id == targetId) return b
            if (b.children.isNotEmpty()) {
                val found = findBlockRecursively(b.children, targetId)
                if (found != null) return found
            }
        }
        return null
    }

    private fun updateBlockRecursively(
        blocks: List<UIStudioBlock>,
        targetId: String,
        transform: (UIStudioBlock) -> UIStudioBlock
    ): List<UIStudioBlock> {
        return blocks.map { b ->
            if (b.id == targetId) {
                transform(b)
            } else if (b.children.isNotEmpty()) {
                b.copy(children = updateBlockRecursively(b.children, targetId, transform))
            } else {
                b
            }
        }
    }

    private fun removeBlockRecursively(
        blocks: List<UIStudioBlock>,
        targetId: String
    ): List<UIStudioBlock> {
        return blocks.filter { it.id != targetId }.map { b ->
            if (b.children.isNotEmpty()) {
                b.copy(children = removeBlockRecursively(b.children, targetId))
            } else {
                b
            }
        }
    }

    /**
     * 跨页面多重引用递归同步
     */
    fun syncReferencedPageRecursively(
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
                updatedBlock.copy(children = syncReferencedPageRecursively(updatedBlock.children, targetPageId, syncedChildren))
            } else {
                updatedBlock
            }
        }.bindParents()
    }

    /**
     * 局部图元微调核心执行器
     */
    private fun patchViewElementsCore(
        targetPage: UIStudioPage,
        patchList: List<JsonObject>,
        assetMap: Map<String, UIAssetItem>,
        availablePages: List<UIStudioPage>
    ): PatchElementsResult {
        var currentBlocks = targetPage.blocks
        var currentControllers = targetPage.controllers
        var currentTransitions = targetPage.transitions
        var appliedCount = 0
        val routedPagesMap = mutableMapOf<String, UIStudioPage>()

        for (patch in patchList) {
            val op = patch["op"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "UPDATE"
            val id = patch["id"]?.jsonPrimitive?.contentOrNull

            // ★ v3 支持通过保留标识符 "__page_root__" 增量更新页面根级控制器与动效
            if (id == "__page_root__") {
                if (patch.containsKey("controllers")) {
                    currentControllers = patch["controllers"]?.jsonArray?.filterIsInstance<JsonObject>() ?: emptyList()
                }
                if (patch.containsKey("transitions")) {
                    currentTransitions = patch["transitions"]?.jsonArray?.filterIsInstance<JsonObject>() ?: emptyList()
                }
                appliedCount++
                continue
            }

            when (op) {
                "UPDATE" -> {
                    if (id.isNullOrBlank()) continue
                    currentBlocks = updateBlockRecursively(currentBlocks, id) { existing ->
                        var b = existing.bounds
                        var x = b.left
                        var y = b.top
                        var w = b.width
                        var h = b.height

                        patch["x"]?.jsonPrimitive?.floatOrNull?.let { x = it }
                        patch["y"]?.jsonPrimitive?.floatOrNull?.let { y = it }
                        patch["width"]?.jsonPrimitive?.floatOrNull?.let { w = it }
                        patch["height"]?.jsonPrimitive?.floatOrNull?.let { h = it }

                        var assetHash = existing.url
                        val fileName = patch["assetFileName"]?.jsonPrimitive?.contentOrNull
                        if (!fileName.isNullOrBlank()) {
                            val matched = assetMap[fileName.lowercase()]
                            if (matched?.hash != null) {
                                assetHash = matched.hash
                                if (patch["width"] == null && matched.width > 0) w = matched.width.toFloat()
                                if (patch["height"] == null && matched.height > 0) h = matched.height.toFloat()
                            }
                        }
                        patch["assetHash"]?.jsonPrimitive?.contentOrNull?.let { assetHash = it }

                        var type = existing.type
                        patch["type"]?.jsonPrimitive?.contentOrNull?.let {
                            type = parseBlockType(it)
                        }

                        var targetPageId = existing.targetPageId
                        if (patch.containsKey("targetPageId")) {
                            targetPageId = patch["targetPageId"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
                        }

                        // 外部显式处理 children 规则：
                        // 1. 若未在 patch 中触碰 children 且未新设 targetPageId，则保持 existing.children 原样不变；
                        // 2. 若外部在 patch 中显式传入了 "children"（如 children: [] 清理冗余子图元）或显式设置了 "targetPageId"，或类型为 LIST，则彻底清空或更新 children，不再保留历史冗余子图元。
                        var updatedChildren = existing.children
                        if (patch.containsKey("children")) {
                            val rawChildArr = patch["children"]?.jsonArray
                            if (rawChildArr == null || rawChildArr.isEmpty() || targetPageId != null || type == UIBlockType.LIST) {
                                updatedChildren = emptyList()
                            } else {
                                val parsedChildren = mutableListOf<UIStudioBlock>()
                                for (childEl in rawChildArr) {
                                    val childObj = childEl as? JsonObject ?: continue
                                    parseBlockRecursive(childObj, assetMap, mutableMapOf(), parsedChildren)
                                }
                                updatedChildren = parsedChildren
                            }
                        } else if (patch.containsKey("targetPageId") && targetPageId != null) {
                            updatedChildren = emptyList()
                        }

                        if (targetPageId != null && type != UIBlockType.LIST) {
                            type = UIBlockType.COMPONENT
                            if (!patch.containsKey("assetHash") && fileName.isNullOrBlank()) {
                                assetHash = null
                            }
                        } else if (patch.containsKey("assetHash") && patch["assetHash"] is JsonNull) {
                            assetHash = null
                        }

                        val patchPropsObj = patch["properties"] as? JsonObject
                        var properties = existing.properties
                        if (patch.containsKey("properties")) {
                            properties = parseBlockProperties(type, patchPropsObj, existing.properties)
                        }
                        val hasExplicitPatchPropsVisible = (patchPropsObj?.get("visible") as? JsonPrimitive)?.booleanOrNull != null ||
                            ((patchPropsObj?.get("common") as? JsonObject)?.get("visible") as? JsonPrimitive)?.booleanOrNull != null
                        if (patch.containsKey("visible") && !hasExplicitPatchPropsVisible) {
                            (patch["visible"] as? JsonPrimitive)?.booleanOrNull?.let { vis ->
                                properties = withCommonProperties(properties, type) { it.copy(visible = vis) }
                            }
                        }

                        var isVisible = existing.isVisible
                        if (patch.containsKey("isVisible")) {
                            patch["isVisible"]?.jsonPrimitive?.booleanOrNull?.let { isVisible = it }
                        }

                        var patchBounds = SerialRect(x, y, x + w, y + h)
                        if (type == UIBlockType.TEXT && properties is BlockProperties.TextProperties && properties.autoSize.equals("both", ignoreCase = true)) {
                            // 若补丁未显式指定修改宽高数值，而是修改了文本内容、字号或字距，则自动重算贴合尺寸
                            if (patch["width"] == null && patch["height"] == null) {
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
                                patchBounds = SerialRect(x, y, x + measuredW, y + measuredH)
                            }
                        }

                        existing.copy(
                            type = type,
                            bounds = patchBounds,
                            url = assetHash,
                            properties = properties,
                            targetPageId = targetPageId,
                            children = updatedChildren,
                            isVisible = isVisible
                        )
                    }
                    appliedCount++
                }
                "REMOVE", "DELETE" -> {
                    if (id.isNullOrBlank()) continue
                    currentBlocks = removeBlockRecursively(currentBlocks, id)
                    appliedCount++
                }
                "ADD" -> {
                    val tempOut = mutableListOf<UIStudioBlock>()
                    parseBlockRecursive(patch, assetMap, mutableMapOf(), tempOut)
                    val created = tempOut.firstOrNull()
                    if (created != null) {
                        val parentBlockId = patch["parentBlockId"]?.jsonPrimitive?.contentOrNull
                        if (!parentBlockId.isNullOrBlank()) {
                            val parentBlock = findBlockRecursively(currentBlocks, parentBlockId)
                            if (parentBlock?.targetPageId != null) {
                                val targetSubPageId = parentBlock.targetPageId
                                val currentSubPage = routedPagesMap[targetSubPageId]
                                    ?: availablePages.find { it.id == targetSubPageId }
                                if (currentSubPage != null) {
                                    val updatedSubBlocks = (currentSubPage.blocks + created).bindParents()
                                    val updatedSubPage = currentSubPage.copy(blocks = updatedSubBlocks)
                                    routedPagesMap[targetSubPageId] = updatedSubPage
                                    // 仅路由至目标独立子页面，严禁同时往宿主引用节点 parent.children 塞入副本
                                    appliedCount++
                                } else {
                                    return PatchElementsResult(
                                        isSuccess = false,
                                        errorMessage = "智能路由失败：未在工程中找到引用组件 [${parentBlock.id}] 绑定的目标页面 [$targetSubPageId]"
                                    )
                                }
                            } else {
                                currentBlocks = updateBlockRecursively(currentBlocks, parentBlockId) { parent ->
                                    parent.copy(children = parent.children + created)
                                }
                                appliedCount++
                            }
                        } else {
                            currentBlocks = currentBlocks + created
                            appliedCount++
                        }
                    }
                }
            }
        }

        val updatedPage = targetPage.copy(
            blocks = currentBlocks.bindParents(),
            controllers = currentControllers,
            transitions = currentTransitions
        )
        val routedList = routedPagesMap.values.toList()
        return PatchElementsResult(
            isSuccess = true,
            updatedPage = updatedPage,
            patchedCount = appliedCount,
            summary = "成功在页面 [${targetPage.id}] 执行 $appliedCount 项局部属性补丁更新" +
                    if (routedList.isNotEmpty()) " (已自动路由并同步更新 ${routedList.size} 个关联组件页面)" else "",
            routedPages = routedList
        )
    }

    /**
     * 递归统计整棵树的图元总数
     */
    fun countAllBlocks(blocks: List<UIStudioBlock>): Int {
        var count = blocks.size
        for (b in blocks) {
            if (b.children.isNotEmpty()) {
                count += countAllBlocks(b.children)
            }
        }
        return count
    }

    /**
     * 递归统计已成功绑定切片素材的图元总数
     */
    fun countMatchedAssets(blocks: List<UIStudioBlock>): Int {
        var count = 0
        for (b in blocks) {
            if (b.url != null) {
                count++
            }
            if (b.children.isNotEmpty()) {
                count += countMatchedAssets(b.children)
            }
        }
        return count
    }

    // ==================== 公用图元树原子增删改移函数（多环境统一入口） ====================

    private suspend fun resolveTargetProject(
        projectName: String,
        repository: TemplateRepository
    ): Pair<String, com.uiforge.state.ui.ProjectState>? {
        val sanitized = repository.sanitizeName(projectName)
        val activeVm = com.uiforge.service.mcp.McpUiActionPipeline.getActiveUiStudioViewModel()
        val activeProj = activeVm?.state?.project
        if (activeProj != null && repository.sanitizeName(activeProj.projectId).equals(sanitized, ignoreCase = true)) {
            return sanitized to activeProj
        }
        return repository.findTemplatePair(projectName)
    }

    private suspend fun commitUpdatedPageAndSync(
        sanitizedName: String,
        project: com.uiforge.state.ui.ProjectState,
        pageIndex: Int,
        updatedPage: UIStudioPage,
        repository: TemplateRepository,
        recordUndoLabel: String?,
        syncActiveWorkspace: Boolean
    ): com.uiforge.state.ui.ProjectState {
        val activeVm = com.uiforge.service.mcp.McpUiActionPipeline.getActiveUiStudioViewModel()
        if (recordUndoLabel != null && activeVm != null && repository.sanitizeName(activeVm.state.project?.projectId ?: "").equals(sanitizedName, ignoreCase = true)) {
            activeVm.canvasEditor.saveSnapshot(recordUndoLabel)
        }

        val workingPages = project.studioPages.toMutableList().apply {
            set(pageIndex, updatedPage)
        }.toList()

        // 注意：独立子页面更新时，严禁通过 syncReferencedPageRecursively 将 blocks 反向塞入宿主页面引用节点的 children 中
        val updatedProject = project.copy(studioPages = workingPages)
        repository.saveTemplate(sanitizedName, updatedProject)

        if (syncActiveWorkspace && activeVm != null && repository.sanitizeName(activeVm.state.project?.projectId ?: "").equals(sanitizedName, ignoreCase = true)) {
            activeVm.reload(updatedProject)
        }
        return updatedProject
    }

    /**
     * 公用函数：向指定视图（或父容器）添加新图元，自动执行跨页面引用同步与持久化。
     */
    suspend fun addStudioBlock(
        projectName: String,
        viewName: String? = null,
        parentId: String? = null,
        block: UIStudioBlock,
        insertIndex: Int? = null,
        repository: TemplateRepository = TemplateRepository(),
        recordUndo: Boolean = true,
        syncActiveWorkspace: Boolean = true
    ): Result<Pair<String, UIStudioBlock>> {
        val match = resolveTargetProject(projectName, repository)
            ?: run {
                AppLogger.w(TAG, "[添加图元] 添加图元失败: projectName=$projectName, blockId=${block.id}, reason=未找到工程")
                return Result.failure(IllegalArgumentException("未找到工程 '$projectName'"))
            }
        val sanitizedName = match.first
        val state = match.second

        val targetPageIndex = if (!viewName.isNullOrBlank()) {
            state.studioPages.indexOfFirst { it.id.equals(viewName, ignoreCase = true) }
        } else 0
        if (targetPageIndex < 0 || targetPageIndex >= state.studioPages.size) {
            val reason = "在工程 '$projectName' 中未找到目标视图 '${viewName ?: "MainPage"}'"
            AppLogger.w(TAG, "[添加图元] 添加图元失败: projectName=$projectName, blockId=${block.id}, viewName=$viewName, reason=$reason")
            return Result.failure(IllegalArgumentException(reason))
        }
        val page = state.studioPages[targetPageIndex]

        if (findBlockRecursively(page.blocks, block.id) != null) {
            val reason = "图元 id '${block.id}' 在视图 '${page.id}' 中已存在，请指定不同的 id"
            AppLogger.w(TAG, "[添加图元] 添加图元失败: projectName=$projectName, pageId=${page.id}, blockId=${block.id}, reason=$reason")
            return Result.failure(IllegalArgumentException(reason))
        }

        if (!parentId.isNullOrBlank() && findBlockRecursively(page.blocks, parentId) == null) {
            val reason = "在视图 '${page.id}' 中未找到指定的父容器 id '$parentId'"
            AppLogger.w(TAG, "[添加图元] 添加图元失败: projectName=$projectName, pageId=${page.id}, blockId=${block.id}, parentId=$parentId, reason=$reason")
            return Result.failure(IllegalArgumentException(reason))
        }

        fun insertRecursively(blocks: List<UIStudioBlock>): List<UIStudioBlock> {
            if (parentId.isNullOrBlank()) {
                val list = blocks.toMutableList()
                val idx = (insertIndex ?: list.size).coerceIn(0, list.size)
                list.add(idx, block)
                return list
            }
            return blocks.map { b ->
                if (b.id == parentId) {
                    val list = b.children.toMutableList()
                    val idx = (insertIndex ?: list.size).coerceIn(0, list.size)
                    list.add(idx, block)
                    b.copy(children = list)
                } else if (b.children.isNotEmpty()) {
                    b.copy(children = insertRecursively(b.children))
                } else b
            }
        }

        val updatedPage = page.copy(blocks = insertRecursively(page.blocks).bindParents())
        commitUpdatedPageAndSync(
            sanitizedName = sanitizedName,
            project = state,
            pageIndex = targetPageIndex,
            updatedPage = updatedPage,
            repository = repository,
            recordUndoLabel = if (recordUndo) "添加图元: ${block.id}" else null,
            syncActiveWorkspace = syncActiveWorkspace
        )
        AppLogger.i(TAG, "[添加图元] 添加图元成功: projectName=$projectName, pageId=${page.id}, blockId=${block.id}, parentId=$parentId, insertIndex=$insertIndex")
        return Result.success(page.id to block)
    }

    /**
     * 公用函数：更新指定图元属性（支持同时变更父容器 parentId 并自动保持代数守恒局部坐标换算），自动跨页面引用同步与持久化。
     */
    suspend fun updateStudioBlock(
        projectName: String,
        viewName: String? = null,
        id: String,
        parentId: String? = null,
        hasExplicitBounds: Boolean = false,
        repository: TemplateRepository = TemplateRepository(),
        recordUndo: Boolean = true,
        syncActiveWorkspace: Boolean = true,
        updater: (UIStudioBlock) -> UIStudioBlock
    ): Result<Pair<String, UIStudioBlock>> {
        val match = resolveTargetProject(projectName, repository)
            ?: run {
                AppLogger.w(TAG, "[更新图元] 更新图元失败: projectName=$projectName, blockId=$id, reason=未找到工程")
                return Result.failure(IllegalArgumentException("未找到工程 '$projectName'"))
            }
        val sanitizedName = match.first
        val state = match.second

        val boundPages = state.studioPages.map { it.copy(blocks = it.blocks.bindParents()) }
        var foundBlock: UIStudioBlock? = null
        var targetPageIndex = -1

        for ((idx, page) in boundPages.withIndex()) {
            if (!viewName.isNullOrBlank() && !page.id.equals(viewName, ignoreCase = true)) continue
            val b = findBlockRecursively(page.blocks, id)
            if (b != null) {
                foundBlock = b
                targetPageIndex = idx
                break
            }
        }
        if (foundBlock == null) {
            for ((idx, page) in boundPages.withIndex()) {
                val b = findBlockRecursively(page.blocks, id)
                if (b != null) {
                    foundBlock = b
                    targetPageIndex = idx
                    break
                }
            }
        }
        val targetBlock = foundBlock
            ?: run {
                AppLogger.w(TAG, "[更新图元] 更新图元失败: projectName=$projectName, blockId=$id, viewName=$viewName, reason=未找到目标图元")
                return Result.failure(IllegalArgumentException("在工程 '$projectName' 中未找到 id 为 '$id' 的 UI Studio 图元"))
            }
        val originalPage = boundPages[targetPageIndex]
        val originalAbsBounds = targetBlock.absoluteBounds
        val updatedBlock = updater(targetBlock)

        val finalBlocks = if (parentId != null) {
            val isMovingToRoot = parentId.isBlank() || parentId.equals("null", ignoreCase = true)
            val stripped = removeBlockRecursively(originalPage.blocks, id).bindParents()
            if (isMovingToRoot) {
                val newBounds = if (hasExplicitBounds) updatedBlock.bounds else originalAbsBounds
                (stripped + updatedBlock.copy(bounds = newBounds, parent = null)).bindParents()
            } else {
                if (parentId == id) {
                    val reason = "不能将图元 '$id' 移动为其自身的子图元"
                    AppLogger.w(TAG, "[更新图元] 更新图元失败: projectName=$projectName, blockId=$id, parentId=$parentId, reason=$reason")
                    return Result.failure(IllegalArgumentException(reason))
                }
                val targetParent = findBlockRecursively(stripped, parentId)
                    ?: run {
                        val reason = "在页面中未找到目标父容器 id '$parentId'"
                        AppLogger.w(TAG, "[更新图元] 更新图元失败: projectName=$projectName, blockId=$id, parentId=$parentId, reason=$reason")
                        return Result.failure(IllegalArgumentException(reason))
                    }
                val newLocalBounds = if (hasExplicitBounds) updatedBlock.bounds else targetParent.toLocalBounds(originalAbsBounds)
                val blockInParent = updatedBlock.copy(bounds = newLocalBounds)
                updateBlockRecursively(stripped, parentId) { p -> p.copy(children = p.children + blockInParent) }.bindParents()
            }
        } else {
            updateBlockRecursively(originalPage.blocks, id) { updatedBlock }.bindParents()
        }

        val updatedPage = originalPage.copy(blocks = finalBlocks)
        commitUpdatedPageAndSync(
            sanitizedName = sanitizedName,
            project = state.copy(studioPages = boundPages),
            pageIndex = targetPageIndex,
            updatedPage = updatedPage,
            repository = repository,
            recordUndoLabel = if (recordUndo) "更新图元: $id" else null,
            syncActiveWorkspace = syncActiveWorkspace
        )
        AppLogger.i(TAG, "[更新图元] 更新图元成功: projectName=$projectName, pageId=${originalPage.id}, blockId=$id, parentId=$parentId")
        return Result.success(originalPage.id to updatedBlock)
    }

    /**
     * 公用函数：移动或重排序图元层级（内置父子局部坐标代数守恒换算，保持屏幕绝对位置不变）。
     */
    suspend fun moveStudioBlock(
        projectName: String,
        viewName: String? = null,
        id: String,
        newParentId: String? = null,
        insertIndex: Int? = null,
        preserveAbsolutePosition: Boolean = true,
        repository: TemplateRepository = TemplateRepository(),
        recordUndo: Boolean = true,
        syncActiveWorkspace: Boolean = true
    ): Result<String> {
        val match = resolveTargetProject(projectName, repository)
            ?: run {
                AppLogger.w(TAG, "[移动图元] 移动图元失败: projectName=$projectName, blockId=$id, reason=未找到工程")
                return Result.failure(IllegalArgumentException("未找到工程 '$projectName'"))
            }
        val sanitizedName = match.first
        val state = match.second

        val boundPages = state.studioPages.map { it.copy(blocks = it.blocks.bindParents()) }
        var foundBlock: UIStudioBlock? = null
        var targetPageIndex = -1

        for ((idx, p) in boundPages.withIndex()) {
            if (!viewName.isNullOrBlank() && !p.id.equals(viewName, ignoreCase = true)) continue
            val b = findBlockRecursively(p.blocks, id)
            if (b != null) {
                foundBlock = b
                targetPageIndex = idx
                break
            }
        }
        val extracted = foundBlock
            ?: run {
                AppLogger.w(TAG, "[移动图元] 移动图元失败: projectName=$projectName, blockId=$id, viewName=$viewName, reason=未找到图元")
                return Result.failure(IllegalArgumentException("在工程 '$projectName' 中未找到 id 为 '$id' 的图元"))
            }
        val page = boundPages[targetPageIndex]
        val originalAbsBounds = extracted.absoluteBounds

        val cleanParentId = newParentId?.trim()?.ifBlank { null }
            ?.takeIf { !it.equals("null", ignoreCase = true) && !it.equals("root", ignoreCase = true) }

        if (cleanParentId == id) {
            val reason = "不能将图元 '$id' 移动为其自身的子图元"
            AppLogger.w(TAG, "[移动图元] 移动图元失败: projectName=$projectName, blockId=$id, newParentId=$cleanParentId, reason=$reason")
            return Result.failure(IllegalArgumentException(reason))
        }

        val blocksWithoutTarget = removeBlockRecursively(page.blocks, id).bindParents()
        val relocatedBlock = if (cleanParentId == null) {
            val newBounds = if (preserveAbsolutePosition) originalAbsBounds else extracted.bounds
            extracted.copy(bounds = newBounds, parent = null)
        } else {
            val targetParent = findBlockRecursively(blocksWithoutTarget, cleanParentId)
                ?: run {
                    val reason = "在视图 '${page.id}' 中未找到目标父容器 id '$cleanParentId'"
                    AppLogger.w(TAG, "[移动图元] 移动图元失败: projectName=$projectName, blockId=$id, newParentId=$cleanParentId, reason=$reason")
                    return Result.failure(IllegalArgumentException(reason))
                }
            val newLocal = if (preserveAbsolutePosition) targetParent.toLocalBounds(originalAbsBounds) else extracted.bounds
            extracted.copy(bounds = newLocal)
        }

        fun insertIntoTree(blocks: List<UIStudioBlock>): List<UIStudioBlock> {
            if (cleanParentId == null) {
                val list = blocks.toMutableList()
                val idx = (insertIndex ?: list.size).coerceIn(0, list.size)
                list.add(idx, relocatedBlock)
                return list
            }
            return blocks.map { b ->
                if (b.id == cleanParentId) {
                    val list = b.children.toMutableList()
                    val idx = (insertIndex ?: list.size).coerceIn(0, list.size)
                    list.add(idx, relocatedBlock)
                    b.copy(children = list)
                } else if (b.children.isNotEmpty()) {
                    b.copy(children = insertIntoTree(b.children))
                } else b
            }
        }

        val updatedPage = page.copy(blocks = insertIntoTree(blocksWithoutTarget).bindParents())
        commitUpdatedPageAndSync(
            sanitizedName = sanitizedName,
            project = state.copy(studioPages = boundPages),
            pageIndex = targetPageIndex,
            updatedPage = updatedPage,
            repository = repository,
            recordUndoLabel = if (recordUndo) "移动图元: $id" else null,
            syncActiveWorkspace = syncActiveWorkspace
        )
        AppLogger.i(TAG, "[移动图元] 移动图元成功: projectName=$projectName, pageId=${page.id}, blockId=$id, newParentId=$cleanParentId, insertIndex=$insertIndex")
        return Result.success(page.id)
    }

    /**
     * 公用函数：从视图中删除指定图元及其子节点，自动跨页面引用同步与持久化。
     */
    suspend fun deleteStudioBlock(
        projectName: String,
        viewName: String? = null,
        id: String,
        repository: TemplateRepository = TemplateRepository(),
        recordUndo: Boolean = true,
        syncActiveWorkspace: Boolean = true
    ): Result<String> {
        val match = resolveTargetProject(projectName, repository)
            ?: run {
                AppLogger.w(TAG, "[删除图元] 删除图元失败: projectName=$projectName, blockId=$id, reason=未找到工程")
                return Result.failure(IllegalArgumentException("未找到工程 '$projectName'"))
            }
        val sanitizedName = match.first
        val state = match.second

        var targetPageIndex = -1
        for ((idx, page) in state.studioPages.withIndex()) {
            if (!viewName.isNullOrBlank() && !page.id.equals(viewName, ignoreCase = true)) continue
            if (findBlockRecursively(page.blocks, id) != null) {
                targetPageIndex = idx
                break
            }
        }
        if (targetPageIndex < 0) {
            val reason = "在工程 '$projectName' 中未找到 id 为 '$id' 的图元"
            AppLogger.w(TAG, "[删除图元] 删除图元失败: projectName=$projectName, blockId=$id, viewName=$viewName, reason=$reason")
            return Result.failure(IllegalArgumentException(reason))
        }

        val page = state.studioPages[targetPageIndex]
        val updatedBlocks = removeBlockRecursively(page.blocks, id).bindParents()
        val updatedPage = page.copy(blocks = updatedBlocks)

        commitUpdatedPageAndSync(
            sanitizedName = sanitizedName,
            project = state,
            pageIndex = targetPageIndex,
            updatedPage = updatedPage,
            repository = repository,
            recordUndoLabel = if (recordUndo) "删除图元: $id" else null,
            syncActiveWorkspace = syncActiveWorkspace
        )
        AppLogger.i(TAG, "[删除图元] 删除图元成功: projectName=$projectName, pageId=${page.id}, blockId=$id")
        return Result.success(page.id)
    }
}
