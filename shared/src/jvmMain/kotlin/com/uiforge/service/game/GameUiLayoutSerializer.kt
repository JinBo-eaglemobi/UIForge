package com.uiforge.service.game

import kotlinx.serialization.json.*
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.ImageScaleMode
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage

/**
 * UI Studio 静态布局 JSON 序列化协作者：
 * 专职将 [UIStudioPage] 与递归 [UIStudioBlock] 图元树转换为符合 `tsCore.UIFactory` 标准的配置 JSON。
 */
internal object GameUiLayoutSerializer {

    /**
     * 将单个 [UIStudioPage] 页面序列化为符合 UIFactory 标准的 JsonObject (IPanelConfig)
     */
    fun serializePageToJson(
        page: UIStudioPage,
        assetNameMap: Map<String, String>,
        layoutDir: String = "res/layout",
        bundledPageIds: Set<String> = emptySet(),
        allPagesMap: Map<String, UIStudioPage> = emptyMap(),
        assetHashToFileName: Map<String, String> = emptyMap(),
        visitingPageIds: Set<String> = emptySet(),
        assetDimensionsMap: Map<String, Pair<Int, Int>> = emptyMap()
    ): JsonObject = buildJsonObject {
        put("type", page.extensionType.exportType)
        put("id", page.id.ifBlank { "MainView" })
        put("name", page.id.ifBlank { "MainView" })
        put("x", 0)
        put("y", 0)
        put("width", page.width.toInt())
        put("height", page.height.toInt())

        if (page.controllers.isNotEmpty()) {
            put("controllers", JsonArray(page.controllers))
        }

        if (page.transitions.isNotEmpty()) {
            put("transitions", JsonArray(page.transitions))
        }

        val nextVisiting = visitingPageIds + page.id
        val elementsArray = buildJsonArray {
            for (block in page.blocks) {
                add(
                    serializeBlockToJson(
                        block = block,
                        assetNameMap = assetNameMap,
                        layoutDir = layoutDir,
                        bundledPageIds = bundledPageIds,
                        allPagesMap = allPagesMap,
                        assetHashToFileName = assetHashToFileName,
                        visitingPageIds = nextVisiting,
                        assetDimensionsMap = assetDimensionsMap
                    )
                )
            }
        }
        put("elements", elementsArray)
    }

    /**
     * 递归将单个 [UIStudioBlock] 序列化为符合 UIFactory 标准的 JsonObject
     */
    fun serializeBlockToJson(
        block: UIStudioBlock,
        assetNameMap: Map<String, String>,
        layoutDir: String = "res/layout",
        bundledPageIds: Set<String> = emptySet(),
        allPagesMap: Map<String, UIStudioPage> = emptyMap(),
        assetHashToFileName: Map<String, String> = emptyMap(),
        visitingPageIds: Set<String> = emptySet(),
        assetDimensionsMap: Map<String, Pair<Int, Int>> = emptyMap()
    ): JsonObject = buildJsonObject {
        val assetFileName = assetNameMap[block.id]
        val x = block.bounds.left.toInt()
        val y = block.bounds.top.toInt()
        val w = block.bounds.width.toInt()
        val h = block.bounds.height.toInt()
        val alpha = block.opacity

        // 外部组件引用解耦：合包内页面在 UIFactory 中以纯 pageId 注册，独立页面以路径键注册
        if (!block.targetPageId.isNullOrBlank()) {
            val targetId = block.targetPageId
            val srcKey = if (targetId in bundledPageIds) targetId else "$layoutDir/$targetId.json"
            put("type", if (block.type == UIBlockType.BUTTON) "button" else "panel")
            put("id", block.id)
            put("name", block.id)
            put("src", srcKey)
            put("x", x)
            put("y", y)
            put("width", w)
            put("height", h)
            if (alpha < 1.0f) put("alpha", alpha)
            injectCommonProperties(block)
            if (block.type == UIBlockType.BUTTON) {
                val props = block.properties as? BlockProperties.ButtonProperties ?: BlockProperties.ButtonProperties()
                put("downEffect", props.downEffect)
                put("downEffectValue", props.downEffectValue)
                if (props.mode != "Common") put("mode", props.mode)
                if (props.relatedController.isNotBlank()) put("relatedController", props.relatedController)
                if (props.pageId.isNotBlank()) put("pageId", props.pageId)
                if (props.text.isNotBlank()) put("text", props.text)
            }
            return@buildJsonObject
        }

        when (block.type) {
            UIBlockType.BUTTON -> {
                val props = block.properties as? BlockProperties.ButtonProperties ?: BlockProperties.ButtonProperties()
                put("type", "button")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("downEffect", props.downEffect)
                put("downEffectValue", props.downEffectValue)
                if (props.mode != "Common") put("mode", props.mode)
                if (props.relatedController.isNotBlank()) put("relatedController", props.relatedController)
                if (props.pageId.isNotBlank()) put("pageId", props.pageId)
                if (props.text.isNotBlank()) put("text", props.text)

                val btnElements = buildJsonArray {
                    if (!assetFileName.isNullOrBlank()) {
                        add(buildJsonObject {
                            put("type", "image")
                            put("id", "${block.id}_icon")
                            put("name", "${block.id}_icon")
                            put("url", assetFileName)
                            put("x", 0)
                            put("y", 0)
                            put("width", w)
                            put("height", h)
                        })
                    }
                    for (child in block.children) {
                        add(
                            serializeBlockToJson(
                                block = child,
                                assetNameMap = assetNameMap,
                                layoutDir = layoutDir,
                                bundledPageIds = bundledPageIds,
                                allPagesMap = allPagesMap,
                                assetHashToFileName = assetHashToFileName,
                                visitingPageIds = visitingPageIds,
                                assetDimensionsMap = assetDimensionsMap
                            )
                        )
                    }
                }
                put("elements", btnElements)
            }

            UIBlockType.LIST -> {
                val props = block.properties as? BlockProperties.ListProperties ?: BlockProperties.ListProperties()
                put("type", "list")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("listLayout", props.listLayout)
                put("lineGap", props.safeLineGap)
                put("columnGap", props.safeColumnGap)
                put("align", props.align)
                put("verticalAlign", props.verticalAlign)
                if (props.scrollType >= 0) {
                    put("scrollType", props.scrollType)
                }
                if (props.overflow > 0 || props.scrollType >= 0) {
                    put("overflow", props.overflow)
                }
                if (props.safeLineCount > 0) put("lineCount", props.safeLineCount)
                if (props.safeColumnCount > 0) put("columnCount", props.safeColumnCount)
                if (props.autoResizeItem) put("autoResizeItem", true)
                if (props.selectionMode != "None") put("selectionMode", props.selectionMode)
                if (props.defaultItem.isNotBlank()) {
                    put("defaultItem", props.defaultItem)
                }

                if (props.clearDataOnExport) {
                    put("elements", JsonArray(emptyList()))
                } else if (props.listItems.isNotEmpty()) {
                    val elementsArray = buildJsonArray {
                        props.listItems.forEachIndexed { index, item ->
                            val effectiveUrl = item.url.ifBlank { props.defaultItem }.trim()
                            if (effectiveUrl.isBlank()) {
                                add(
                                    buildJsonObject {
                                        put("type", "panel")
                                        put("id", item.name.ifBlank { "item_$index" })
                                        put("name", item.name.ifBlank { "item_$index" })
                                        put("x", 0)
                                        put("y", 0)
                                        put("width", 0)
                                        put("height", 0)
                                        put("elements", JsonArray(emptyList()))
                                    }
                                )
                            } else {
                                val templatePage = if (effectiveUrl !in visitingPageIds) allPagesMap[effectiveUrl] else null
                                if (templatePage != null) {
                                    val baseJson = serializePageToJson(
                                        page = templatePage,
                                        assetNameMap = assetNameMap,
                                        layoutDir = layoutDir,
                                        bundledPageIds = bundledPageIds,
                                        allPagesMap = allPagesMap,
                                        assetHashToFileName = assetHashToFileName,
                                        visitingPageIds = visitingPageIds + templatePage.id,
                                        assetDimensionsMap = assetDimensionsMap
                                    )
                                    add(applyListItemOverrides(baseJson, item, assetHashToFileName))
                                } else {
                                    add(
                                        buildJsonObject {
                                            put("type", "panel")
                                            put("id", item.name.ifBlank { effectiveUrl })
                                            put("name", item.name.ifBlank { effectiveUrl })
                                            put("src", if (effectiveUrl in bundledPageIds) effectiveUrl else "$layoutDir/$effectiveUrl.json")
                                            put("x", 0)
                                            put("y", 0)
                                            put("width", 0)
                                            put("height", 0)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    put("elements", elementsArray)
                }
            }

            UIBlockType.PROGRESS_BAR -> {
                val props = block.properties as? BlockProperties.ProgressBarProperties ?: BlockProperties.ProgressBarProperties()
                put("type", "progressBar")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("max", props.max)
                put("value", props.value)
                put("titleType", props.titleType)
            }

            UIBlockType.SLIDER -> {
                val props = block.properties as? BlockProperties.SliderProperties ?: BlockProperties.SliderProperties()
                put("type", "slider")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("min", props.min)
                put("max", props.max)
                put("value", props.value)
                put("step", props.step)
                put("wholeNumbers", props.wholeNumbers)
            }

            UIBlockType.COMBO_BOX, UIBlockType.POPUP_MENU -> {
                val props = block.properties as? BlockProperties.ComboBoxProperties ?: BlockProperties.ComboBoxProperties()
                put("type", "comboBox")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("items", JsonArray(props.items.map { JsonPrimitive(it) }))
                put("selectedIndex", props.selectedIndex)
                put("visibleItemCount", props.visibleItemCount)
            }

            UIBlockType.LOADER -> {
                val props = block.properties as? BlockProperties.LoaderProperties ?: BlockProperties.LoaderProperties()
                val url = props.url.ifBlank { assetFileName ?: "" }
                put("type", "icon")
                put("id", block.id)
                put("name", block.id)
                put("url", url)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("fill", props.fill)
                if (props.clip) put("clip", true)
                put("align", props.align)
                put("valign", props.verticalAlign)
            }

            UIBlockType.SPINE -> {
                val props = block.properties as? BlockProperties.SpineProperties ?: BlockProperties.SpineProperties()
                put("type", "spine")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("animationName", props.animationName)
                put("skinName", props.skinName)
                put("loop", props.loop)
                put("timeScale", props.timeScale)
            }

            UIBlockType.SCROLL_BAR -> {
                val props = block.properties as? BlockProperties.ScrollBarProperties ?: BlockProperties.ScrollBarProperties()
                put("type", "scrollBar")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("fixedGripSize", props.fixedGripSize)
                put("arrowButton", props.arrowButton)
            }

            UIBlockType.COMPONENT -> {
                val props = block.properties as? BlockProperties.ViewProperties ?: BlockProperties.ViewProperties()
                put("type", "panel")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                if (props.layoutType != "none") {
                    put("layoutType", props.layoutType)
                    put("gap", props.gap)
                    if (props.flexWrap) put("flexWrap", true)
                    if (props.alignItems != "flex-start") put("alignItems", props.alignItems)
                    if (props.justifyContent != "flex-start") put("justifyContent", props.justifyContent)
                }
                if (props.scrollType >= 0) {
                    put("scrollType", props.scrollType)
                    put("overflow", props.overflow)
                }
                if (props.backgroundColor.isNotBlank()) {
                    put("background", buildJsonObject {
                        put("type", "graph")
                        put("fillColor", props.backgroundColor)
                    })
                }
                val childElements = buildJsonArray {
                    for (child in block.children) {
                        add(
                            serializeBlockToJson(
                                block = child,
                                assetNameMap = assetNameMap,
                                layoutDir = layoutDir,
                                bundledPageIds = bundledPageIds,
                                allPagesMap = allPagesMap,
                                assetHashToFileName = assetHashToFileName,
                                visitingPageIds = visitingPageIds,
                                assetDimensionsMap = assetDimensionsMap
                            )
                        )
                    }
                }
                put("elements", childElements)
            }

            UIBlockType.TEXT -> {
                val props = block.properties as? BlockProperties.TextProperties ?: BlockProperties.TextProperties()
                val textVal = props.text
                val hAlign = props.horizontalAlign.lowercase()
                val vAlign = if (props.verticalAlign.equals("CENTER", true)) "middle" else props.verticalAlign.lowercase()
                put("type", "text")
                put("id", block.id)
                put("name", block.id)
                put("text", textVal)
                put("fontSize", props.textSize)
                put("color", props.textColor)
                put("align", hAlign)
                put("valign", vAlign)
                if (props.isUbb) put("isUbb", true)
                if (props.isBold) put("bold", true)
                if (props.isItalic) put("italic", true)
                if (props.underline) put("underline", true)
                if (props.singleLine) put("singleLine", true)
                if (props.strokeWidth > 0 && props.strokeColor.isNotBlank()) {
                    put("stroke", props.strokeWidth)
                    put("strokeColor", props.strokeColor)
                }
                if (props.leading != 4) put("leading", props.leading)
                if (props.letterSpacing != 0) put("letterSpacing", props.letterSpacing)
                if (props.autoSize != "both") put("autoSize", props.autoSize)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
            }

            UIBlockType.INPUT -> {
                val props = block.properties as? BlockProperties.InputProperties ?: BlockProperties.InputProperties()
                put("type", "text")
                put("isInput", true)
                put("id", block.id)
                put("name", block.id)
                if (props.hintText.isNotBlank()) put("promptText", props.hintText)
                put("fontSize", props.textSize)
                put("color", props.textColor)
                if (props.maxLength > 0) put("maxLength", props.maxLength)
                if (props.isPassword) put("isPassword", true)
                put("singleLine", props.singleLine)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
            }

            UIBlockType.IMAGE -> {
                val imgProps = block.properties as? BlockProperties.ImageProperties
                if (block.children.isNotEmpty()) {
                    put("type", "panel")
                    put("id", block.id)
                    put("name", block.id)
                    put("x", x)
                    put("y", y)
                    put("width", w)
                    put("height", h)
                    if (alpha < 1.0f) put("alpha", alpha)
                    injectCommonProperties(block)
                    val containerElements = buildJsonArray {
                        if (!assetFileName.isNullOrBlank()) {
                            add(buildJsonObject {
                                put("type", "image")
                                put("id", "${block.id}_bg")
                                put("name", "${block.id}_bg")
                                put("url", assetFileName)
                                injectImageProperties(imgProps, block.id, w, h, assetDimensionsMap)
                                put("x", 0)
                                put("y", 0)
                                put("width", w)
                                put("height", h)
                            })
                        }
                        for (child in block.children) {
                            add(
                                serializeBlockToJson(
                                    block = child,
                                    assetNameMap = assetNameMap,
                                    layoutDir = layoutDir,
                                    bundledPageIds = bundledPageIds,
                                    allPagesMap = allPagesMap,
                                    assetHashToFileName = assetHashToFileName,
                                    visitingPageIds = visitingPageIds,
                                    assetDimensionsMap = assetDimensionsMap
                                )
                            )
                        }
                    }
                    put("elements", containerElements)
                } else {
                    put("type", "image")
                    put("id", block.id)
                    put("name", block.id)
                    put("url", assetFileName ?: "")
                    injectImageProperties(imgProps, block.id, w, h, assetDimensionsMap)
                    put("x", x)
                    put("y", y)
                    put("width", w)
                    put("height", h)
                    if (alpha < 1.0f) put("alpha", alpha)
                    injectCommonProperties(block)
                }
            }

            else -> {
                val imgProps = block.properties as? BlockProperties.ImageProperties
                if (block.children.isNotEmpty()) {
                    put("type", "panel")
                    put("id", block.id)
                    put("name", block.id)
                    put("x", x)
                    put("y", y)
                    put("width", w)
                    put("height", h)
                    if (alpha < 1.0f) put("alpha", alpha)
                    injectCommonProperties(block)
                    val containerElements = buildJsonArray {
                        if (!assetFileName.isNullOrBlank()) {
                            add(buildJsonObject {
                                put("type", "image")
                                put("id", "${block.id}_bg")
                                put("name", "${block.id}_bg")
                                put("url", assetFileName)
                                injectImageProperties(imgProps, block.id, w, h, assetDimensionsMap)
                                put("x", 0)
                                put("y", 0)
                                put("width", w)
                                put("height", h)
                            })
                        }
                        for (child in block.children) {
                            add(
                                serializeBlockToJson(
                                    block = child,
                                    assetNameMap = assetNameMap,
                                    layoutDir = layoutDir,
                                    bundledPageIds = bundledPageIds,
                                    allPagesMap = allPagesMap,
                                    assetHashToFileName = assetHashToFileName,
                                    visitingPageIds = visitingPageIds,
                                    assetDimensionsMap = assetDimensionsMap
                                )
                            )
                        }
                    }
                    put("elements", containerElements)
                } else if (!assetFileName.isNullOrBlank()) {
                    put("type", "image")
                    put("id", block.id)
                    put("name", block.id)
                    put("url", assetFileName)
                    injectImageProperties(imgProps, block.id, w, h, assetDimensionsMap)
                    put("x", x)
                    put("y", y)
                    put("width", w)
                    put("height", h)
                    if (alpha < 1.0f) put("alpha", alpha)
                    injectCommonProperties(block)
                } else {
                    put("type", "panel")
                    put("id", block.id)
                    put("name", block.id)
                    put("x", x)
                    put("y", y)
                    put("width", w)
                    put("height", h)
                    if (alpha < 1.0f) put("alpha", alpha)
                    injectCommonProperties(block)
                }
            }
        }
    }

    /**
     * 基础元素通用属性原生注入 (FGObject 通用属性：visible, blendMode, colorFilter, data)
     */
    private fun JsonObjectBuilder.injectCommonProperties(block: UIStudioBlock) {
        val commonProps = block.properties?.common
        if (commonProps != null) {
            if (!commonProps.visible) {
                put("visible", false)
            }
            if (commonProps.blendMode.isNotBlank() && commonProps.blendMode.lowercase() != "normal") {
                put("blendMode", commonProps.blendMode)
            }
            val cf = commonProps.colorFilter
            if (cf != null && (cf.brightness != 0f || cf.contrast != 0f || cf.saturation != 0f || cf.hue != 0f)) {
                put("colorFilter", buildJsonObject {
                    put("brightness", cf.brightness / 100f)
                    put("contrast", cf.contrast / 100f)
                    put("saturation", cf.saturation / 100f)
                    put("hue", cf.hue / 100f)
                })
            }
            if (commonProps.customData.isNotBlank()) {
                val jsonElement = runCatching { Json.parseToJsonElement(commonProps.customData) }.getOrNull()
                if (jsonElement != null) {
                    put("data", jsonElement)
                } else {
                    put("data", commonProps.customData)
                }
            }
        }
    }

    /**
     * 图片图元特有属性注入 (fgui.GImage 特有属性：scale9Grid, scaleByTile, color, flip, fillMethod, fillOrigin, fillClockwise, fillAmount)
     */
    private fun JsonObjectBuilder.injectImageProperties(
        imgProps: BlockProperties.ImageProperties?,
        blockId: String,
        fallbackW: Int,
        fallbackH: Int,
        assetDimensionsMap: Map<String, Pair<Int, Int>>
    ) {
        if (imgProps == null) return
        when (imgProps.scaleMode) {
            ImageScaleMode.NINE_PATCH -> {
                val np = imgProps.ninePatchConfig
                val (srcW, srcH) = assetDimensionsMap[blockId]?.takeIf { it.first > 0 && it.second > 0 } ?: (fallbackW to fallbackH)
                val gridX = np.left.coerceAtLeast(0)
                val gridY = np.top.coerceAtLeast(0)
                val gridW = (srcW - np.left - np.right).coerceAtLeast(1)
                val gridH = (srcH - np.top - np.bottom).coerceAtLeast(1)
                put("scale9Grid", buildJsonArray { add(gridX); add(gridY); add(gridW); add(gridH) })
            }
            ImageScaleMode.TILED -> {
                put("scaleByTile", true)
            }
            ImageScaleMode.NONE -> Unit
        }
        if (imgProps.color.isNotBlank() && imgProps.color.uppercase() != "#FFFFFF") {
            put("color", imgProps.color)
        }
        if (imgProps.flip > 0) {
            put("flip", imgProps.flip)
        }
        if (imgProps.fillMethod > 0) {
            put("fillMethod", imgProps.fillMethod)
            put("fillOrigin", imgProps.fillOrigin)
            put("fillClockwise", imgProps.fillClockwise)
            put("fillAmount", imgProps.fillAmount)
        }
    }

    /**
     * 将 [BlockProperties.ListItemData] 的覆盖属性注入由模板页面序列化得到的 [JsonObject] 中。
     */
    private fun applyListItemOverrides(
        templateJson: JsonObject,
        item: BlockProperties.ListItemData,
        assetHashToFileName: Map<String, String>
    ): JsonObject {
        val resolvedIcon = if (item.icon.isNotBlank()) assetHashToFileName[item.icon] ?: item.icon else ""
        val resolvedSelIcon = if (item.selectedIcon.isNotBlank()) assetHashToFileName[item.selectedIcon] ?: item.selectedIcon else ""

        var hasIconChild = false
        var hasTitleChild = false

        fun isIconNode(nodeName: String, nodeType: String): Boolean {
            if (nodeName.equals("icon", ignoreCase = true)) return true
            return (nodeType.equals("image", ignoreCase = true) || nodeType.equals("icon", ignoreCase = true)) &&
                nodeName.contains("icon", ignoreCase = true)
        }

        fun isTitleNode(nodeName: String): Boolean = nodeName.equals("title", ignoreCase = true)

        fun transformNode(node: JsonObject, isRoot: Boolean): JsonObject {
            val nodeName = node["name"]?.jsonPrimitive?.contentOrNull ?: ""
            val nodeType = node["type"]?.jsonPrimitive?.contentOrNull ?: ""

            val transformedElements = (node["elements"] as? JsonArray)?.let { elements ->
                buildJsonArray {
                    for (el in elements) {
                        if (el is JsonObject) {
                            add(transformNode(el, isRoot = false))
                        } else {
                            add(el)
                        }
                    }
                }
            }

            return buildJsonObject {
                for ((k, v) in node) {
                    if (k == "elements" && transformedElements != null) {
                        put("elements", transformedElements)
                    } else {
                        put(k, v)
                    }
                }

                if (isRoot) {
                    if (item.name.isNotBlank()) {
                        put("id", item.name)
                        put("name", item.name)
                    }
                    if (item.title.isNotBlank() && nodeType.equals("button", ignoreCase = true)) {
                        put("text", item.title)
                    }
                    if (item.selectedTitle.isNotBlank() && (!hasTitleChild || nodeType.equals("button", ignoreCase = true))) {
                        put("selectedTitle", item.selectedTitle)
                    }
                    if (resolvedSelIcon.isNotBlank() && !hasIconChild) {
                        put("selectedIcon", resolvedSelIcon)
                    }
                } else {
                    if (isIconNode(nodeName, nodeType)) {
                        hasIconChild = true
                        if (resolvedIcon.isNotBlank()) {
                            put("url", resolvedIcon)
                        }
                        if (resolvedSelIcon.isNotBlank()) {
                            put("selectedIcon", resolvedSelIcon)
                        }
                    }
                    if (isTitleNode(nodeName)) {
                        hasTitleChild = true
                        if (item.title.isNotBlank()) {
                            put("text", item.title)
                        }
                        if (item.selectedTitle.isNotBlank()) {
                            put("selectedTitle", item.selectedTitle)
                        }
                    }
                }
            }
        }

        return transformNode(templateJson, isRoot = true)
    }
}
