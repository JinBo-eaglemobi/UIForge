package com.uiforge.service.sandbox

import com.uiforge.model.controller.ControllerBinding
import com.uiforge.model.controller.ControllerDef
import com.uiforge.model.sandbox.SandboxAssetResolution
import com.uiforge.model.sandbox.SandboxJsonKind
import com.uiforge.model.sandbox.SandboxJsonNode
import com.uiforge.model.sandbox.SandboxLayoutFormat
import com.uiforge.model.sandbox.SandboxLayoutNode
import com.uiforge.model.sandbox.SandboxLayoutPage
import com.uiforge.model.sandbox.SandboxTransitionDef
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.SerialRect
import com.uiforge.service.controller.ControllerLogicEngine
import com.uiforge.utils.getLocalFileSize
import com.uiforge.utils.looseJson
import com.uiforge.utils.readLocalFileBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import org.jetbrains.compose.resources.getString
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.sandbox_json_depth_error
import uiforge.composeapp.generated.resources.sandbox_tree_truncated_warning
import uiforge.composeapp.generated.resources.sandbox_unknown_error
import kotlin.math.abs

/**
 * 外部 JSON 只读安全解析器与程序导出布局识别转换引擎（v4 升级版）。
 *
 * 在 v1 基础上新增：
 * 1. 页面级 `controllers`（状态页定义）与 `transitions`（动效条目引用）提取；
 * 2. 节点级 `parentId`、`sizeGrid`、`externalSrc`、`targetPageId`、`relatedController`、`controllerPageId`、
 *    `relations`、`controllerBindings`（`gears` 与按钮触发绑定）及结构化 `rawProps` 提取；
 * 3. `resolveExternalSrcFile` 安全解析 `src` 引用目标（同时兼容 `.json` 与 `UIFB` `.bin` 导出文件），支持双击直接打开新页签。
 */
object SandboxJsonLayoutParser {

    private val EXPORTED_COMPONENT_ROOT_TYPES = setOf(
        "panel", "component", "button", "progressbar",
        "slider", "combobox", "scrollbar", "list", "label"
    )

    /**
     * 安全解析外部 JSON 文本：构造 JSON 结构树，并在命中程序导出/工程格式时转换为沙盒可渲染界面列表。
     */
    suspend fun parse(
        rawText: String,
        fileName: String,
        baseDir: String,
        assetResolver: SandboxAssetResolver
    ): SandboxParseOutcome {
        val rootElement = try {
            looseJson.parseToJsonElement(rawText)
        } catch (e: Exception) {
            return SandboxParseOutcome(
                formattedJson = "",
                jsonTree = null,
                layoutFormat = SandboxLayoutFormat.UNKNOWN,
                layoutPages = emptyList(),
                errorMessage = e.message ?: getString(Res.string.sandbox_unknown_error)
            )
        }

        val depthExceeded = exceedsMaxDepth(rootElement, 0)
        if (depthExceeded) {
            return SandboxParseOutcome(
                formattedJson = "",
                jsonTree = null,
                layoutFormat = SandboxLayoutFormat.UNKNOWN,
                layoutPages = emptyList(),
                errorMessage = getString(Res.string.sandbox_json_depth_error, SandboxSecurityConfig.MAX_JSON_DEPTH)
            )
        }

        val formattedJson = try {
            looseJson.encodeToString(JsonElement.serializer(), rootElement)
        } catch (_: Exception) {
            rawText
        }

        val nodeCounter = intArrayOf(0)
        val jsonTree = buildJsonTree(
            element = rootElement,
            key = fileName,
            path = "$",
            depth = 0,
            counter = nodeCounter
        )

        val warning = if (nodeCounter[0] >= SandboxSecurityConfig.MAX_JSON_NODES) {
            getString(Res.string.sandbox_tree_truncated_warning, SandboxSecurityConfig.MAX_JSON_NODES)
        } else {
            null
        }

        val (format, pages) = detectAndConvertLayouts(
            root = rootElement,
            fileName = fileName,
            baseDir = baseDir,
            assetResolver = assetResolver
        )

        return SandboxParseOutcome(
            formattedJson = formattedJson,
            jsonTree = jsonTree,
            layoutFormat = format,
            layoutPages = pages,
            warningMessage = warning
        )
    }

    /**
     * 根据当前页面的 `src` 引用文本，在当前基础目录安全白名单内解析实际存在的可打开文件（兼容 `.json` 与 `.bin`）。
     */
    suspend fun resolveExternalSrcFile(
        srcRef: String?,
        baseDir: String,
        preferBinary: Boolean = false
    ): String? {
        if (srcRef.isNullOrBlank() || baseDir.isBlank()) return null
        val candidates = SandboxSecurityConfig.buildExternalSrcCandidates(
            baseDir = baseDir,
            rawSrcOrPageId = srcRef,
            preferBinary = preferBinary
        )
        return withContext(Dispatchers.Default) {
            for (cand in candidates) {
                val size = getLocalFileSize(cand)
                if (size in 1L..SandboxSecurityConfig.MAX_FILE_SIZE_BYTES) {
                    return@withContext cand
                }
            }
            null
        }
    }

    private fun exceedsMaxDepth(element: JsonElement, depth: Int): Boolean {
        if (depth > SandboxSecurityConfig.MAX_JSON_DEPTH) return true
        return when (element) {
            is JsonObject -> element.values.any { exceedsMaxDepth(it, depth + 1) }
            is JsonArray -> element.any { exceedsMaxDepth(it, depth + 1) }
            else -> false
        }
    }

    private fun buildJsonTree(
        element: JsonElement,
        key: String,
        path: String,
        depth: Int,
        counter: IntArray
    ): SandboxJsonNode {
        counter[0]++
        val canExpandChildren = counter[0] < SandboxSecurityConfig.MAX_JSON_NODES &&
            depth < SandboxSecurityConfig.MAX_JSON_DEPTH

        return when (element) {
            is JsonObject -> {
                val children = if (canExpandChildren) {
                    element.entries.mapNotNull { (k, v) ->
                        if (counter[0] >= SandboxSecurityConfig.MAX_JSON_NODES) null
                        else buildJsonTree(v, k, "$path.$k", depth + 1, counter)
                    }
                } else emptyList()

                SandboxJsonNode(
                    id = path,
                    key = key,
                    valueKind = SandboxJsonKind.OBJECT,
                    previewValue = "{${element.size}}",
                    rawCopyValue = looseJson.encodeToString(JsonElement.serializer(), element),
                    depth = depth,
                    children = children
                )
            }

            is JsonArray -> {
                val children = if (canExpandChildren) {
                    element.mapIndexedNotNull { idx, item ->
                        if (counter[0] >= SandboxSecurityConfig.MAX_JSON_NODES) null
                        else buildJsonTree(item, "[$idx]", "$path[$idx]", depth + 1, counter)
                    }
                } else emptyList()

                SandboxJsonNode(
                    id = path,
                    key = key,
                    valueKind = SandboxJsonKind.ARRAY,
                    previewValue = "[${element.size}]",
                    rawCopyValue = looseJson.encodeToString(JsonElement.serializer(), element),
                    depth = depth,
                    children = children
                )
            }

            is JsonNull -> SandboxJsonNode(
                id = path,
                key = key,
                valueKind = SandboxJsonKind.NULL,
                previewValue = "null",
                rawCopyValue = "null",
                depth = depth
            )

            is JsonPrimitive -> {
                val kind = when {
                    element.isString -> SandboxJsonKind.STRING
                    element.booleanOrNull != null -> SandboxJsonKind.BOOLEAN
                    else -> SandboxJsonKind.NUMBER
                }
                val rawContent = element.content
                val preview = if (element.isString) {
                    val trimmed = if (rawContent.length > 80) rawContent.take(80) + "…" else rawContent
                    "\"$trimmed\""
                } else {
                    rawContent
                }
                SandboxJsonNode(
                    id = path,
                    key = key,
                    valueKind = kind,
                    previewValue = preview,
                    rawCopyValue = rawContent,
                    depth = depth
                )
            }
        }
    }

    // ==================== 程序导出布局格式识别与转换 ====================

    private suspend fun detectAndConvertLayouts(
        root: JsonElement,
        fileName: String,
        baseDir: String,
        assetResolver: SandboxAssetResolver
    ): Pair<SandboxLayoutFormat, List<SandboxLayoutPage>> {
        val obj = root as? JsonObject ?: return SandboxLayoutFormat.UNKNOWN to emptyList()

        // 1. UI Studio 导出合包 Bundle: { package, layouts: { "<id>": { type: "panel", elements: [...] } } }
        val layoutsObj = obj["layouts"] as? JsonObject
        if (layoutsObj != null && layoutsObj.isNotEmpty()) {
            val pages = mutableListOf<SandboxLayoutPage>()
            layoutsObj.entries.forEach { (pageId, panelEl) ->
                val panelObj = panelEl as? JsonObject ?: return@forEach
                pages += parsePanelConfigPage(
                    pageId = pageId,
                    panelObj = panelObj,
                    bundleLayouts = layoutsObj,
                    baseDir = baseDir,
                    assetResolver = assetResolver
                )
            }
            if (pages.isNotEmpty()) {
                return SandboxLayoutFormat.UI_STUDIO_BUNDLE to pages
            }
        }

        // 2. UI Studio 导出单页或独立复合组件: { type: "panel"|"button"|"progressBar"|..., width, height, elements: [...] }
        val typeStr = obj.str("type")
        val isComponentRoot = obj["elements"] is JsonArray && (
            typeStr.lowercase() in EXPORTED_COMPONENT_ROOT_TYPES ||
                (obj["width"] != null && obj["height"] != null)
            )
        if (isComponentRoot) {
            val pageId = fileName.substringBeforeLast('.')
            val page = parsePanelConfigPage(
                pageId = pageId,
                panelObj = obj,
                bundleLayouts = null,
                baseDir = baseDir,
                assetResolver = assetResolver
            )
            return SandboxLayoutFormat.UI_STUDIO_PANEL to listOf(page)
        }

        // 3. 传统 CompilerService GameConfig.json 导出: { projectName, pages: [{ id, name, width, height, blocks }] }
        val pagesArray = obj["pages"] as? JsonArray
        if (pagesArray != null && obj["projectName"] != null) {
            val pages = parseCompilerExport(pagesArray, assetResolver)
            if (pages.isNotEmpty()) {
                return SandboxLayoutFormat.COMPILER_EXPORT to pages
            }
        }

        // 4. UI Studio 工程单页原生格式: { id, width, height, blocks: [...] }
        val blocksArray = obj["blocks"] as? JsonArray
        if (blocksArray != null && obj["width"] != null && obj["height"] != null) {
            val page = parseStudioPage(obj, assetResolver)
            return SandboxLayoutFormat.STUDIO_PAGE to listOf(page)
        }

        return SandboxLayoutFormat.UNKNOWN to emptyList()
    }

    private suspend fun parsePanelConfigPage(
        pageId: String,
        panelObj: JsonObject,
        bundleLayouts: JsonObject?,
        baseDir: String,
        assetResolver: SandboxAssetResolver
    ): SandboxLayoutPage {
        val pageName = panelObj.str("name").ifBlank { pageId }
        val width = panelObj.num("width", 1920f).coerceAtLeast(1f)
        val height = panelObj.num("height", 1080f).coerceAtLeast(1f)
        val bgColor = (panelObj["background"] as? JsonObject)?.str("fillColor")?.takeIf { it.isNotBlank() }

        val controllers = ControllerLogicEngine.parseControllersFromRoot(panelObj)
        val transitions = SandboxLayoutMetadataExtractor.extractTransitions(panelObj)

        val stats = SandboxPageParseStats()
        val elements = panelObj["elements"] as? JsonArray ?: JsonArray(emptyList())
        val visitedSrc = mutableSetOf<String>()
        val rootNodes = mutableListOf<SandboxLayoutNode>()

        elements.forEachIndexed { idx, el ->
            val elObj = el as? JsonObject ?: return@forEachIndexed
            rootNodes += parsePanelElement(
                obj = elObj,
                fallbackId = "${pageId}_el_$idx",
                parentId = null,
                parentAbsX = 0f,
                parentAbsY = 0f,
                srcDepth = 0,
                visitedSrc = visitedSrc,
                bundleLayouts = bundleLayouts,
                baseDir = baseDir,
                assetResolver = assetResolver,
                controllers = controllers,
                transitions = transitions,
                stats = stats
            )
        }

        return SandboxLayoutPage(
            pageId = pageId,
            pageName = pageName,
            width = width,
            height = height,
            backgroundColorHex = bgColor,
            controllers = controllers,
            transitions = transitions,
            rootNodes = rootNodes,
            totalNodeCount = stats.nodeCount,
            resolvedAssetCount = stats.resolvedAssets,
            totalAssetRefCount = stats.totalAssetRefs,
            missingAssetUrls = stats.missingUrls.distinct()
        )
    }

    private suspend fun parsePanelElement(
        obj: JsonObject,
        fallbackId: String,
        parentId: String?,
        parentAbsX: Float,
        parentAbsY: Float,
        srcDepth: Int,
        visitedSrc: MutableSet<String>,
        bundleLayouts: JsonObject?,
        baseDir: String,
        assetResolver: SandboxAssetResolver,
        controllers: List<ControllerDef>,
        transitions: List<SandboxTransitionDef>,
        stats: SandboxPageParseStats
    ): SandboxLayoutNode {
        stats.nodeCount++
        val nodeName = obj.str("name").ifBlank { fallbackId }
        val nodeId = obj.str("id").ifBlank { "${fallbackId}_$nodeName" }
        val nodeType = obj.str("type").ifBlank { "panel" }

        val x = obj.num("x", 0f)
        val y = obj.num("y", 0f)
        val w = obj.num("width", 100f).coerceAtLeast(1f)
        val h = obj.num("height", 100f).coerceAtLeast(1f)
        val alpha = obj.num("alpha", 1f).coerceIn(0f, 1f)
        val visible = obj.bool("visible", true)

        val absBounds = SerialRect(
            left = parentAbsX + x,
            top = parentAbsY + y,
            right = parentAbsX + x + w,
            bottom = parentAbsY + y + h
        )
        val localBounds = SerialRect(x, y, x + w, y + h)

        val bgColor = (obj["background"] as? JsonObject)?.str("fillColor")?.takeIf { it.isNotBlank() }
        val externalSrc = obj.str("src").takeIf { it.isNotBlank() }
        val targetPageId = obj.str("targetPageId").takeIf { it.isNotBlank() }
        val sizeGrid = obj.str("sizeGrid").takeIf { it.isNotBlank() }
        val relatedController = obj.str("relatedController").takeIf { it.isNotBlank() }
        val controllerPageId = obj.str("pageId").takeIf { it.isNotBlank() }

        // 资产解析逻辑（遵循程序渲染规则）
        val url = obj.str("url").takeIf { it.isNotBlank() }
        val expectsAsset = nodeType.equals("icon", ignoreCase = true) ||
            nodeType.equals("image", ignoreCase = true) ||
            url != null

        val resolution = if (expectsAsset && url != null) {
            stats.totalAssetRefs++
            val res = assetResolver.resolve(url)
            if (res.isFound) {
                stats.resolvedAssets++
            } else {
                stats.missingUrls += url
            }
            res
        } else if (expectsAsset) {
            stats.totalAssetRefs++
            stats.missingUrls += "(empty url)"
            SandboxAssetResolution(rawUrl = "(empty)", isFound = false)
        } else {
            null
        }

        // 文本样式提炼
        val textProps = extractPanelTextProps(obj, nodeType)

        // 解析内联子元素
        val children = mutableListOf<SandboxLayoutNode>()
        val childArray = obj["elements"] as? JsonArray
        childArray?.forEachIndexed { idx, childEl ->
            val childObj = childEl as? JsonObject ?: return@forEachIndexed
            children += parsePanelElement(
                obj = childObj,
                fallbackId = "${nodeId}_c$idx",
                parentId = nodeId,
                parentAbsX = absBounds.left,
                parentAbsY = absBounds.top,
                srcDepth = srcDepth,
                visitedSrc = visitedSrc,
                bundleLayouts = bundleLayouts,
                baseDir = baseDir,
                assetResolver = assetResolver,
                controllers = controllers,
                transitions = transitions,
                stats = stats
            )
        }

        // 外部组件 src 引用安全展开（支持同 Bundle 或同目录 .json / UIFB .bin 组件文件）
        if (externalSrc != null && children.isEmpty() && srcDepth < SandboxSecurityConfig.MAX_SRC_INCLUDE_DEPTH) {
            val subPanelObj = loadExternalSrcPanel(
                srcRef = externalSrc,
                bundleLayouts = bundleLayouts,
                baseDir = baseDir,
                visitedSrc = visitedSrc
            )
            if (subPanelObj != null) {
                val subW = subPanelObj.num("width", w).coerceAtLeast(1f)
                val subH = subPanelObj.num("height", h).coerceAtLeast(1f)
                val subElements = subPanelObj["elements"] as? JsonArray
                subElements?.forEachIndexed { idx, subEl ->
                    val subChildObj = subEl as? JsonObject ?: return@forEachIndexed
                    val childNode = parsePanelElement(
                        obj = subChildObj,
                        fallbackId = "${nodeId}_ext$idx",
                        parentId = nodeId,
                        parentAbsX = absBounds.left,
                        parentAbsY = absBounds.top,
                        srcDepth = srcDepth + 1,
                        visitedSrc = visitedSrc,
                        bundleLayouts = bundleLayouts,
                        baseDir = baseDir,
                        assetResolver = assetResolver,
                        controllers = controllers,
                        transitions = transitions,
                        stats = stats
                    )
                    if (abs(subW - w) > 1f || abs(subH - h) > 1f) {
                        val sx = w / subW
                        val sy = h / subH
                        children += rescaleSubtree(childNode, absBounds.left, absBounds.top, sx, sy)
                    } else {
                        children += childNode
                    }
                }
            }
        }

        val isPureContainer = when {
            nodeType.equals("panel", ignoreCase = true) -> bgColor == null && resolution == null
            nodeType.equals("container", ignoreCase = true) -> bgColor == null && resolution == null
            nodeType.equals("group", ignoreCase = true) -> bgColor == null && resolution == null
            else -> false
        }

        val badgeLabel = when {
            nodeType.equals("progressBar", ignoreCase = true) -> "${obj.num("value", 50f).toInt()}/${obj.num("max", 100f).toInt()}"
            nodeType.equals("slider", ignoreCase = true) -> "${obj.num("value", 0f).toInt()}"
            nodeType.equals("spine", ignoreCase = true) -> obj.str("animationName").ifBlank { nodeType }
            nodeType.equals("comboBox", ignoreCase = true) -> nodeType
            nodeType.equals("list", ignoreCase = true) -> obj.str("listLayout").ifBlank { nodeType }
            externalSrc != null -> externalSrc.substringAfterLast('/')
            else -> null
        }

        val typedProps = SandboxLayoutMetadataExtractor.extractTypedProperties(obj, nodeType)
        val bindings = ControllerLogicEngine.extractBindingsFromJson(obj, controllers)
        val relations = SandboxLayoutMetadataExtractor.extractNodeRelations(
            obj = obj,
            nodeId = nodeId,
            parentId = parentId,
            externalSrc = externalSrc,
            targetPageId = targetPageId,
            transitions = transitions
        )

        return SandboxLayoutNode(
            id = nodeId,
            name = nodeName,
            nodeType = nodeType,
            bounds = localBounds,
            absBounds = absBounds,
            alpha = alpha,
            isVisible = visible,
            isPureContainer = isPureContainer,
            expectsAsset = expectsAsset,
            assetUrl = url,
            assetResolution = resolution,
            backgroundColorHex = bgColor,
            textProperties = textProps,
            badgeLabel = badgeLabel,
            parentId = parentId,
            sizeGrid = sizeGrid,
            externalSrc = externalSrc,
            targetPageId = targetPageId,
            relatedController = relatedController,
            controllerPageId = controllerPageId,
            relations = relations,
            controllerBindings = bindings,
            children = children,
            rawProps = typedProps
        )
    }

    private suspend fun loadExternalSrcPanel(
        srcRef: String,
        bundleLayouts: JsonObject?,
        baseDir: String,
        visitedSrc: MutableSet<String>
    ): JsonObject? {
        val pageIdKey = srcRef.substringAfterLast('/').substringBeforeLast('.')
        if (!visitedSrc.add(pageIdKey)) return null

        // 优先从同 Bundle 内嵌 layouts 查找
        val fromBundle = bundleLayouts?.get(pageIdKey) as? JsonObject
        if (fromBundle != null) return fromBundle

        // 安全回退从文件所在基准目录及其允许相对路径加载（兼容 .json 与 UIFB .bin）
        val candidates = SandboxSecurityConfig.buildExternalSrcCandidates(
            baseDir = baseDir,
            rawSrcOrPageId = srcRef,
            preferBinary = false
        )
        for (cand in candidates) {
            val size = withContext(Dispatchers.Default) { getLocalFileSize(cand) }
            if (size in 1L..SandboxSecurityConfig.MAX_FILE_SIZE_BYTES) {
                val bytes = withContext(Dispatchers.Default) { readLocalFileBytes(cand) } ?: continue
                val jsonText = if (hasUifbMagicHeader(bytes) || cand.lowercase().endsWith(".bin")) {
                    val outcome = decodeUifbPayload(bytes)
                    if (outcome.isSuccess) outcome.jsonText else null
                } else {
                    bytes.decodeToString()
                } ?: continue
                val parsed = try {
                    looseJson.parseToJsonElement(jsonText) as? JsonObject
                } catch (_: Exception) {
                    null
                }
                if (parsed != null) return parsed
            }
        }
        return null
    }

    private fun rescaleSubtree(
        node: SandboxLayoutNode,
        originX: Float,
        originY: Float,
        sx: Float,
        sy: Float
    ): SandboxLayoutNode {
        val newAbs = SerialRect(
            left = originX + (node.absBounds.left - originX) * sx,
            top = originY + (node.absBounds.top - originY) * sy,
            right = originX + (node.absBounds.right - originX) * sx,
            bottom = originY + (node.absBounds.bottom - originY) * sy
        )
        return node.copy(
            absBounds = newAbs,
            children = node.children.map { rescaleSubtree(it, originX, originY, sx, sy) }
        )
    }

    // ==================== CompilerService GameConfig.json ====================

    private suspend fun parseCompilerExport(
        pagesArray: JsonArray,
        assetResolver: SandboxAssetResolver
    ): List<SandboxLayoutPage> {
        val pages = mutableListOf<SandboxLayoutPage>()
        pagesArray.forEachIndexed { idx, pEl ->
            val pObj = pEl as? JsonObject ?: return@forEachIndexed
            val pageId = pObj.str("id").ifBlank { "page_$idx" }
            val pageName = pObj.str("name").ifBlank { pageId }
            val w = pObj.num("width", 1920f).coerceAtLeast(1f)
            val h = pObj.num("height", 1080f).coerceAtLeast(1f)
            val controllers = ControllerLogicEngine.parseControllersFromRoot(pObj)
            val transitions = SandboxLayoutMetadataExtractor.extractTransitions(pObj)
            val stats = SandboxPageParseStats()
            val blocks = pObj["blocks"] as? JsonArray ?: JsonArray(emptyList())
            val rootNodes = blocks.mapIndexedNotNull { bIdx, bEl ->
                val bObj = bEl as? JsonObject ?: return@mapIndexedNotNull null
                parseExportedNode(bObj, "${pageId}_$bIdx", null, 0f, 0f, assetResolver, controllers, transitions, stats)
            }
            pages += SandboxLayoutPage(
                pageId = pageId,
                pageName = pageName,
                width = w,
                height = h,
                controllers = controllers,
                transitions = transitions,
                rootNodes = rootNodes,
                totalNodeCount = stats.nodeCount,
                resolvedAssetCount = stats.resolvedAssets,
                totalAssetRefCount = stats.totalAssetRefs,
                missingAssetUrls = stats.missingUrls.distinct()
            )
        }
        return pages
    }

    private suspend fun parseExportedNode(
        obj: JsonObject,
        fallbackId: String,
        parentId: String?,
        parentAbsX: Float,
        parentAbsY: Float,
        assetResolver: SandboxAssetResolver,
        controllers: List<ControllerDef>,
        transitions: List<SandboxTransitionDef>,
        stats: SandboxPageParseStats
    ): SandboxLayoutNode {
        stats.nodeCount++
        val id = obj.str("id").ifBlank { fallbackId }
        val name = obj.str("name").ifBlank { id }
        val type = obj.str("type").ifBlank { "panel" }
        val x = obj.num("x", 0f)
        val y = obj.num("y", 0f)
        val w = obj.num("width", 100f).coerceAtLeast(1f)
        val h = obj.num("height", 100f).coerceAtLeast(1f)
        val abs = SerialRect(parentAbsX + x, parentAbsY + y, parentAbsX + x + w, parentAbsY + y + h)
        val imgPath = obj.str("imagePath").takeIf { it.isNotBlank() }

        val expectsAsset = imgPath != null || type.equals("BACKGROUND", ignoreCase = true) || type.equals("ICON", ignoreCase = true)
        val resolution = if (imgPath != null) {
            stats.totalAssetRefs++
            val res = assetResolver.resolve(imgPath)
            if (res.isFound) stats.resolvedAssets++ else stats.missingUrls += imgPath
            res
        } else null

        val children = (obj["children"] as? JsonArray)?.mapIndexedNotNull { idx, cEl ->
            val cObj = cEl as? JsonObject ?: return@mapIndexedNotNull null
            parseExportedNode(cObj, "${id}_$idx", id, abs.left, abs.top, assetResolver, controllers, transitions, stats)
        } ?: emptyList()

        val typedProps = SandboxLayoutMetadataExtractor.extractTypedProperties(obj, type)
        val bindings = ControllerLogicEngine.extractBindingsFromJson(obj, controllers)
        val relations = SandboxLayoutMetadataExtractor.extractNodeRelations(
            obj = obj,
            nodeId = id,
            parentId = parentId,
            externalSrc = null,
            targetPageId = null,
            transitions = transitions
        )

        return SandboxLayoutNode(
            id = id,
            name = name,
            nodeType = type,
            bounds = SerialRect(x, y, x + w, y + h),
            absBounds = abs,
            isPureContainer = type.equals("CONTAINER", ignoreCase = true) && imgPath == null,
            expectsAsset = expectsAsset,
            assetUrl = imgPath,
            assetResolution = resolution,
            parentId = parentId,
            relations = relations,
            controllerBindings = bindings,
            children = children,
            rawProps = typedProps
        )
    }

    // ==================== UIStudioPage 原生页面格式 ====================

    private suspend fun parseStudioPage(
        obj: JsonObject,
        assetResolver: SandboxAssetResolver
    ): SandboxLayoutPage {
        val pageId = obj.str("id").ifBlank { "studio_page" }
        val w = obj.num("width", 1920f).coerceAtLeast(1f)
        val h = obj.num("height", 1080f).coerceAtLeast(1f)
        val bg = obj.str("canvasBackgroundColor").takeIf { it.isNotBlank() }
        val controllers = ControllerLogicEngine.parseControllersFromRoot(obj)
        val transitions = SandboxLayoutMetadataExtractor.extractTransitions(obj)
        val stats = SandboxPageParseStats()
        val blocks = obj["blocks"] as? JsonArray ?: JsonArray(emptyList())
        val rootNodes = blocks.mapIndexedNotNull { idx, bEl ->
            val bObj = bEl as? JsonObject ?: return@mapIndexedNotNull null
            parseStudioBlock(bObj, "${pageId}_$idx", null, 0f, 0f, assetResolver, controllers, transitions, stats)
        }
        return SandboxLayoutPage(
            pageId = pageId,
            pageName = pageId,
            width = w,
            height = h,
            backgroundColorHex = bg,
            controllers = controllers,
            transitions = transitions,
            rootNodes = rootNodes,
            totalNodeCount = stats.nodeCount,
            resolvedAssetCount = stats.resolvedAssets,
            totalAssetRefCount = stats.totalAssetRefs,
            missingAssetUrls = stats.missingUrls.distinct()
        )
    }

    private suspend fun parseStudioBlock(
        obj: JsonObject,
        fallbackId: String,
        parentId: String?,
        parentAbsX: Float,
        parentAbsY: Float,
        assetResolver: SandboxAssetResolver,
        controllers: List<ControllerDef>,
        transitions: List<SandboxTransitionDef>,
        stats: SandboxPageParseStats
    ): SandboxLayoutNode {
        stats.nodeCount++
        val id = obj.str("id").ifBlank { fallbackId }
        val type = obj.str("type").ifBlank { "COMPONENT" }
        val bObj = obj["bounds"] as? JsonObject
        val left = bObj?.num("left", 0f) ?: 0f
        val top = bObj?.num("top", 0f) ?: 0f
        val right = bObj?.num("right", left + 100f) ?: (left + 100f)
        val bottom = bObj?.num("bottom", top + 100f) ?: (top + 100f)
        val localBounds = SerialRect(left, top, right, bottom)
        val abs = SerialRect(
            parentAbsX + left,
            parentAbsY + top,
            parentAbsX + right,
            parentAbsY + bottom
        )
        val alpha = obj.num("opacity", 1f).coerceIn(0f, 1f)
        val visible = obj.bool("isVisible", true)
        val assetRef = obj.str("url").ifBlank { obj.str("assetHash") }.takeIf { it.isNotBlank() }
        val targetPageId = obj.str("targetPageId").takeIf { it.isNotBlank() }

        val propsObj = obj["properties"] as? JsonObject
        val relatedController = propsObj?.str("relatedController")?.takeIf { it.isNotBlank() }
        val controllerPageId = propsObj?.str("pageId")?.takeIf { it.isNotBlank() }

        val resolution = if (assetRef != null) {
            stats.totalAssetRefs++
            val res = assetResolver.resolve(assetRef)
            if (res.isFound) stats.resolvedAssets++ else stats.missingUrls += assetRef
            res
        } else null

        val children = (obj["children"] as? JsonArray)?.mapIndexedNotNull { idx, cEl ->
            val cObj = cEl as? JsonObject ?: return@mapIndexedNotNull null
            parseStudioBlock(cObj, "${id}_$idx", id, abs.left, abs.top, assetResolver, controllers, transitions, stats)
        } ?: emptyList()

        val textProps = extractStudioBlockTextProps(propsObj)
        val typedProps = SandboxLayoutMetadataExtractor.extractTypedProperties(propsObj ?: obj, type)
        val bindings = ControllerLogicEngine.extractBindingsFromJson(propsObj ?: obj, controllers)
        val relations = SandboxLayoutMetadataExtractor.extractNodeRelations(
            obj = obj,
            nodeId = id,
            parentId = parentId,
            externalSrc = null,
            targetPageId = targetPageId,
            transitions = transitions
        )

        return SandboxLayoutNode(
            id = id,
            name = id,
            nodeType = type.lowercase(),
            bounds = localBounds,
            absBounds = abs,
            alpha = alpha,
            isVisible = visible,
            isPureContainer = type.equals("COMPONENT", ignoreCase = true) && assetRef == null,
            expectsAsset = assetRef != null,
            assetUrl = assetRef,
            assetResolution = resolution,
            textProperties = textProps,
            parentId = parentId,
            targetPageId = targetPageId,
            relatedController = relatedController,
            controllerPageId = controllerPageId,
            relations = relations,
            controllerBindings = bindings,
            children = children,
            rawProps = typedProps
        )
    }

    private fun extractPanelTextProps(obj: JsonObject, nodeType: String): BlockProperties.TextProperties? {
        if (!nodeType.equals("text", ignoreCase = true) && !nodeType.equals("button", ignoreCase = true)) {
            return null
        }
        val text = obj.str("text").ifBlank { obj.str("promptText") }
        if (text.isBlank()) return null
        val fontSize = obj.num("fontSize", if (nodeType.equals("button", true)) 22f else 24f)
        val color = obj.str("color").ifBlank { "#FFFFFFFF" }
        val align = obj.str("align").ifBlank { if (nodeType.equals("button", true)) "center" else "left" }
        val valign = obj.str("valign").ifBlank { if (nodeType.equals("button", true)) "middle" else "top" }
        val bold = obj.bool("bold", false)
        val italic = obj.bool("italic", false)
        val underline = obj.bool("underline", false)
        val stroke = obj.num("stroke", 0f)
        val strokeColor = obj.str("strokeColor").ifBlank { "#FF000000" }
        return BlockProperties.TextProperties(
            text = text,
            textSize = fontSize.toInt(),
            textColor = color,
            horizontalAlign = align,
            verticalAlign = valign,
            isBold = bold,
            isItalic = italic,
            underline = underline,
            strokeWidth = stroke,
            strokeColor = strokeColor
        )
    }

    private fun extractStudioBlockTextProps(propsObj: JsonObject?): BlockProperties.TextProperties? {
        if (propsObj == null) return null
        val text = propsObj.str("text").ifBlank { propsObj.str("promptText") }
        if (text.isBlank()) return null
        return BlockProperties.TextProperties(
            text = text,
            textSize = propsObj.num("fontSize", 24f).toInt(),
            textColor = propsObj.str("color").ifBlank { "#FFFFFFFF" },
            horizontalAlign = propsObj.str("horizontalAlign").ifBlank { "left" },
            verticalAlign = propsObj.str("verticalAlign").ifBlank { "top" },
            isBold = propsObj.bool("isBold", false),
            isItalic = propsObj.bool("isItalic", false),
            underline = propsObj.bool("isUnderline", false),
            strokeWidth = propsObj.num("strokeWidth", 0f),
            strokeColor = propsObj.str("strokeColor").ifBlank { "#FF000000" }
        )
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.content ?: ""

    private fun JsonObject.num(key: String, defaultValue: Float): Float =
        (this[key] as? JsonPrimitive)?.floatOrNull ?: defaultValue

    private fun JsonObject.bool(key: String, defaultValue: Boolean): Boolean =
        (this[key] as? JsonPrimitive)?.booleanOrNull ?: defaultValue
}
