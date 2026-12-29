package com.uiforge.service.game

import kotlinx.serialization.json.*
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.ImageScaleMode
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIPageExtensionType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage

/**
 * UI Studio 静态布局 JSON 序列化协作者：
 * 专职将 [UIStudioPage] 与递归 [UIStudioBlock] 图元树转换为符合 `tsCore.UIFactory` 标准的配置 JSON。
 */
object GameUiLayoutSerializer {

    /**
     * 将单个 [UIStudioPage] 页面序列化为符合 UIFactory 标准的 JsonObject (IPanelConfig)
     */
    fun serializePageToJson(
        page: UIStudioPage,
        assetNameMap: Map<String, String> = emptyMap(),
        layoutDir: String = "res/layout",
        bundledPageIds: Set<String> = emptySet(),
        allPagesMap: Map<String, UIStudioPage> = emptyMap(),
        assetHashToFileName: Map<String, String> = emptyMap(),
        visitingPageIds: Set<String> = emptySet(),
        assetDimensionsMap: Map<String, Pair<Int, Int>> = emptyMap()
    ): JsonObject = buildJsonObject {
        put("type", page.extensionType.exportType)
        if (page.extensionType == UIPageExtensionType.BUTTON) {
            put("opaque", true)
        }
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
            val srcKey = if (targetId in bundledPageIds) targetId else "$layoutDir/$targetId"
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
                put("opaque", true)
                put("downEffect", props.downEffect)
                put("downEffectValue", props.downEffectValue)
                if (props.mode != "Common") put("mode", props.mode)
                if (props.relatedController.isNotBlank()) put("relatedController", props.relatedController)
                if (props.pageId.isNotBlank()) put("pageId", props.pageId)
                if (props.sound.isNotBlank()) put("sound", props.sound)
                if (props.text.isNotBlank()) put("title", props.text)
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
                put("opaque", true)
                put("downEffect", props.downEffect)
                put("downEffectValue", props.downEffectValue)
                if (props.mode != "Common") put("mode", props.mode)
                if (props.relatedController.isNotBlank()) put("relatedController", props.relatedController)
                if (props.pageId.isNotBlank()) put("pageId", props.pageId)
                if (props.sound.isNotBlank()) put("sound", props.sound)
                if (props.text.isNotBlank()) put("title", props.text)

                val btnElements = buildJsonArray {
                    val resolvedBtnIcon = resolveExportAssetUrl(
                        blockUrl = block.url,
                        propsUrl = null,
                        fallbackFileName = assetFileName,
                        assetHashToFileName = assetHashToFileName
                    )
                    if (resolvedBtnIcon.isNotBlank()) {
                        add(buildJsonObject {
                            put("type", "image")
                            put("id", "${block.id}_icon")
                            put("name", "${block.id}_icon")
                            put("url", resolvedBtnIcon)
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
                if (props.selectionController.isNotBlank()) put("selectionController", props.selectionController)
                if (props.pageController.isNotBlank()) put("pageController", props.pageController)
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
                                            put("src", if (effectiveUrl in bundledPageIds) effectiveUrl else "$layoutDir/$effectiveUrl")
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
                put("type", "progressbar")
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
                put("wholeNumbers", props.wholeNumbers)
            }

            UIBlockType.COMBO_BOX, UIBlockType.POPUP_MENU -> {
                val props = block.properties as? BlockProperties.ComboBoxProperties ?: BlockProperties.ComboBoxProperties()
                put("type", "combobox")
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
                val url = resolveExportAssetUrl(
                    blockUrl = block.url,
                    propsUrl = props.url,
                    fallbackFileName = assetFileName,
                    assetHashToFileName = assetHashToFileName
                )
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
                put("playbackRate", props.timeScale)
            }

            UIBlockType.SCROLL_BAR -> {
                val props = block.properties as? BlockProperties.ScrollBarProperties ?: BlockProperties.ScrollBarProperties()
                put("type", "scrollbar")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("fixedGripSize", props.fixedGripSize)
            }

            UIBlockType.COMPONENT -> {
                val props = block.properties as? BlockProperties.ViewProperties ?: BlockProperties.ViewProperties()
                val isFlexBox = props.layoutType != "none"
                put("type", if (isFlexBox) "flexbox" else "panel")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                if (isFlexBox) {
                    put("layoutType", props.layoutType)
                    put("gap", props.gap)
                    if (props.flexWrap) put("flexWrap", true)
                    if (props.alignItems != "flex-start") put("alignItems", props.alignItems)
                    if (props.justifyContent != "flex-start") put("justifyContent", props.justifyContent)
                }
                if (props.paddingTop != 0 || props.paddingBottom != 0 || props.paddingLeft != 0 || props.paddingRight != 0) {
                    put("padding", buildJsonObject {
                        put("top", props.paddingTop)
                        put("bottom", props.paddingBottom)
                        put("left", props.paddingLeft)
                        put("right", props.paddingRight)
                    })
                }
                if (props.scrollType >= 0) {
                    put("scrollType", props.scrollType)
                    put("overflow", props.overflow)
                } else if (props.clipOverflow || block.clipOverflow || props.overflow > 0) {
                    put("overflow", if (props.overflow > 0) props.overflow else 1)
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
                if (props.fontId.isNotBlank()) put("font", props.fontId)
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
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
            }

            UIBlockType.INPUT -> {
                val props = block.properties as? BlockProperties.InputProperties ?: BlockProperties.InputProperties()
                val hAlign = props.horizontalAlign.lowercase()
                val vAlign = if (props.verticalAlign.equals("CENTER", true)) "middle" else props.verticalAlign.lowercase()
                put("type", "input")
                put("id", block.id)
                put("name", block.id)
                if (props.hintText.isNotBlank()) put("promptText", props.hintText)
                if (props.fontId.isNotBlank()) put("font", props.fontId)
                put("fontSize", props.textSize)
                put("color", props.textColor)
                put("align", hAlign)
                put("valign", vAlign)
                if (props.isBold) put("bold", true)
                if (props.isItalic) put("italic", true)
                if (props.strokeWidth > 0 && props.strokeColor.isNotBlank()) {
                    put("stroke", props.strokeWidth)
                    put("strokeColor", props.strokeColor)
                }
                if (props.maxLength > 0) put("maxLength", props.maxLength)
                if (props.isPassword) put("password", true)
                put("singleLine", props.singleLine)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
            }

            UIBlockType.GRAPH -> {
                val props = block.properties as? BlockProperties.GraphProperties ?: BlockProperties.GraphProperties()
                put("type", "graph")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("shape", props.shape)
                if (props.fillColor.isNotBlank()) put("fillColor", props.fillColor)
                if (props.lineSize > 0) put("lineSize", props.lineSize)
                if (props.lineColor.isNotBlank()) put("lineColor", props.lineColor)
                if (props.cornerRadius > 0) put("cornerRadius", props.cornerRadius)
                if (props.sides > 0) put("sides", props.sides)
                if (props.startAngle != 0f) put("startAngle", props.startAngle)
            }

            UIBlockType.GROUP -> {
                val props = block.properties as? BlockProperties.GroupProperties ?: BlockProperties.GroupProperties()
                put("type", "group")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("groupLayout", props.groupLayout)
                if (props.columnGap != 0) put("columnGap", props.columnGap)
                if (props.lineGap != 0) put("lineGap", props.lineGap)
                if (props.autoSizeDisabled) put("autoSizeDisabled", true)
                if (props.excludeInvisibles) put("excludeInvisibles", true)
                if (props.mainGridIndex >= 0) put("mainGridIndex", props.mainGridIndex)
                if (props.mainGridMinSize != 50) put("mainGridMinSize", props.mainGridMinSize)
            }

            UIBlockType.MOVIE_CLIP -> {
                val props = block.properties as? BlockProperties.MovieClipProperties ?: BlockProperties.MovieClipProperties()
                val clipUrl = props.url.ifBlank { assetFileName ?: "" }
                put("type", "movieclip")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("url", clipUrl)
                put("frame", props.frame)
                put("interval", props.interval)
                put("playing", props.playing)
                if (props.repeatDelay != 0) put("repeatDelay", props.repeatDelay)
                if (props.swing) put("swing", true)
                if (props.timeScale != 1.0f) put("timeScale", props.timeScale)
                if (props.color.isNotBlank() && props.color != "#FFFFFF") put("color", props.color)
            }

            UIBlockType.FLEXBOX -> {
                val props = block.properties as? BlockProperties.FlexboxProperties ?: BlockProperties.FlexboxProperties()
                put("type", "flexbox")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("layoutType", props.layoutType)
                put("gap", props.gap)
                if (props.flexWrap) put("flexWrap", true)
                if (props.alignItems.isNotBlank()) put("alignItems", props.alignItems)
                if (props.justifyContent.isNotBlank()) put("justifyContent", props.justifyContent)
                if (props.backgroundColor.isNotBlank()) {
                    put("background", buildJsonObject {
                        put("type", "graph")
                        put("fillColor", props.backgroundColor)
                    })
                }
                if (props.clipOverflow || block.clipOverflow) {
                    put("overflow", 1)
                }
                val flexElements = buildJsonArray {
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
                put("elements", flexElements)
            }

            UIBlockType.LABEL -> {
                val props = block.properties as? BlockProperties.LabelProperties ?: BlockProperties.LabelProperties()
                val iconUrl = props.icon.ifBlank { assetFileName ?: "" }
                put("type", "label")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("title", props.title)
                put("titleColor", props.titleColor)
                put("titleFontSize", props.titleFontSize)
                if (iconUrl.isNotBlank()) put("icon", iconUrl)
                if (props.editable) put("editable", true)
                if (props.color.isNotBlank() && props.color != "#FFFFFF") put("color", props.color)
                val labelElements = buildJsonArray {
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
                put("elements", labelElements)
            }

            UIBlockType.TREE -> {
                val props = block.properties as? BlockProperties.TreeProperties ?: BlockProperties.TreeProperties()
                put("type", "tree")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("indent", props.indent)
                if (props.clickToExpand != 0) put("clickToExpand", props.clickToExpand)
                put("listLayout", props.listLayout)
                put("lineGap", props.lineGap)
                put("columnGap", props.columnGap)
                if (props.defaultItem.isNotBlank()) put("defaultItem", props.defaultItem)
                if (props.selectionMode != "None") put("selectionMode", props.selectionMode)
                if (props.selectionController.isNotBlank()) put("selectionController", props.selectionController)
                if (props.autoResizeItem) put("autoResizeItem", true)
                put("align", props.align)
                put("verticalAlign", props.verticalAlign)
                val treeElements = buildJsonArray {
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
                put("elements", treeElements)
            }

            UIBlockType.SHADER_GRAPH -> {
                val props = block.properties as? BlockProperties.ShaderGraphProperties ?: BlockProperties.ShaderGraphProperties()
                put("type", "shadergraph")
                put("id", block.id)
                put("name", block.id)
                put("x", x)
                put("y", y)
                put("width", w)
                put("height", h)
                if (alpha < 1.0f) put("alpha", alpha)
                injectCommonProperties(block)
                put("renderOrder", props.renderOrder)
                if (props.shaders.isNotEmpty()) {
                    put("shaders", JsonArray(props.shaders.map { JsonPrimitive(it) }))
                }
                if (props.vectors.isNotEmpty()) {
                    put("vectors", JsonObject(props.vectors.mapValues { JsonPrimitive(it.value) }))
                }
            }

            UIBlockType.IMAGE -> {
                val imgProps = block.properties as? BlockProperties.ImageProperties
                val resolvedUrl = resolveExportAssetUrl(
                    blockUrl = block.url,
                    propsUrl = null,
                    fallbackFileName = assetFileName,
                    assetHashToFileName = assetHashToFileName
                )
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
                        if (resolvedUrl.isNotBlank()) {
                            add(buildJsonObject {
                                put("type", "image")
                                put("id", "${block.id}_bg")
                                put("name", "${block.id}_bg")
                                put("url", resolvedUrl)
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
                    put("url", resolvedUrl)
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
                val resolvedUrl = resolveExportAssetUrl(
                    blockUrl = block.url,
                    propsUrl = null,
                    fallbackFileName = assetFileName,
                    assetHashToFileName = assetHashToFileName
                )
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
                        if (resolvedUrl.isNotBlank()) {
                            add(buildJsonObject {
                                put("type", "image")
                                put("id", "${block.id}_bg")
                                put("name", "${block.id}_bg")
                                put("url", resolvedUrl)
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
                } else if (resolvedUrl.isNotBlank()) {
                    put("type", "image")
                    put("id", block.id)
                    put("name", block.id)
                    put("url", resolvedUrl)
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
     * 基础元素通用属性原生注入 (FGObject 通用属性：visible, scaleX, scaleY, blendMode, colorFilter, relations, data)
     */
    private fun JsonObjectBuilder.injectCommonProperties(block: UIStudioBlock) {
        val commonProps = block.properties?.common
        val isVisible = block.isVisible && (commonProps?.visible ?: true)
        if (!isVisible) {
            put("visible", false)
        }
        if (block.scaleX != 1.0f) {
            put("scaleX", block.scaleX)
        }
        if (block.scaleY != 1.0f) {
            put("scaleY", block.scaleY)
        }
        if (block.relations.isNotEmpty()) {
            put("relations", buildJsonArray {
                for (relation in block.relations) {
                    for (rule in relation.rules) {
                        add(buildJsonObject {
                            put("target", relation.targetId)
                            put("type", rule.type.schemaName)
                            if (rule.usePercent) {
                                put("usePercent", true)
                            }
                        })
                    }
                }
            })
        }
        if (block.gears.isNotEmpty()) {
            val groupedGears = linkedMapOf<String, MutableList<JsonObject>>()
            for (gear in block.gears) {
                val gearType = gear["type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (gearType.isBlank()) continue
                val payload = buildJsonObject {
                    for ((k, v) in gear) {
                        if (k != "type") put(k, v)
                    }
                }
                groupedGears.getOrPut(gearType) { mutableListOf() }.add(payload)
            }
            for ((gearType, payloads) in groupedGears) {
                if (payloads.size == 1) {
                    put(gearType, payloads.first())
                } else {
                    put(gearType, JsonArray(payloads))
                }
            }
        }
        if (commonProps != null) {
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
                        put("title", item.title)
                    }
                    if (item.selectedTitle.isNotBlank() && nodeType.equals("button", ignoreCase = true)) {
                        put("selectedTitle", item.selectedTitle)
                    }
                    if (resolvedSelIcon.isNotBlank() && nodeType.equals("button", ignoreCase = true)) {
                        put("selectedIcon", resolvedSelIcon)
                    }
                } else {
                    if (isIconNode(nodeName, nodeType) && resolvedIcon.isNotBlank()) {
                        put("url", resolvedIcon)
                    }
                    if (isTitleNode(nodeName) && item.title.isNotBlank()) {
                        put("text", item.title)
                    }
                }
            }
        }

        return transformNode(templateJson, isRoot = true)
    }

    /**
     * 将图元中的 url / assetHash 统一换算为导出阶段的资源相对路径（相对于 `UIFactory.resBasePath`，不附加 `assets/` 前缀）：
     * 优先以 [blockUrl]（兼容旧 [propsUrl]）查 [assetHashToFileName] 转出 `<fileName>`；
     * 若未命中 hash 表但非空则剥离前导 `assets/` 后导出；若均为空则回退至 [fallbackFileName]。
     */
    private fun resolveExportAssetUrl(
        blockUrl: String?,
        propsUrl: String? = null,
        fallbackFileName: String? = null,
        assetHashToFileName: Map<String, String>
    ): String {
        val candidate = blockUrl?.trim()?.ifEmpty { null } ?: propsUrl?.trim()?.ifEmpty { null }
        if (candidate != null) {
            val mappedFileName = assetHashToFileName[candidate]
            return if (mappedFileName != null) {
                mappedFileName.removePrefix("assets/")
            } else {
                candidate.removePrefix("assets/")
            }
        }
        if (!fallbackFileName.isNullOrBlank()) {
            return fallbackFileName.removePrefix("assets/")
        }
        return ""
    }
}
