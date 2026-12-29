package com.uiforge.service.controller

import com.uiforge.model.controller.ControllerBinding
import com.uiforge.model.controller.ControllerBindingRole
import com.uiforge.model.controller.ControllerDef
import com.uiforge.model.controller.ControllerPageDef
import com.uiforge.model.controller.ResolvedControllerState
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull

/**
 * 布局控制器核心解析、提取与运行时状态演算引擎。
 *
 * 统一处理 FairyGUI/UIFactory 控制器体系（Controller、Gear），涵盖控制器解析、
 * 绑定关系提取（JSON / UIStudioBlock）以及实时受控状态演算（显隐、坐标、尺寸、透明度、颜色等）。
 */
object ControllerLogicEngine {

    /**
     * 解析控制器配置 JSON 数组为统一的控制器定义列表 [ControllerDef]。
     *
     * 支持 `pages` 元素为 `"0,标签"` 字符串、[JsonPrimitive] 或 `{"id": "0", "name": "标签"}` 等 [JsonObject]；
     * 并对 `selectedIndex` 执行安全的越界钳位保护。
     */
    fun parseControllers(controllers: List<JsonObject>): List<ControllerDef> {
        return controllers.mapIndexedNotNull { idx, obj ->
            val name = obj.str("name") ?: "c$idx"
            val selectedIndex = obj.intVal("selectedIndex") ?: 0
            val rawPages = (obj["pages"] as? JsonArray).orEmpty()
            val pages = rawPages.mapIndexed { pIdx, pElem ->
                when (pElem) {
                    is JsonPrimitive -> {
                        val raw = pElem.contentOrNull ?: pIdx.toString()
                        val commaIdx = raw.indexOf(',')
                        if (commaIdx > 0) {
                            val parsedIndex = raw.substring(0, commaIdx).trim().toIntOrNull() ?: pIdx
                            val parsedName = raw.substring(commaIdx + 1).trim().ifBlank { parsedIndex.toString() }
                            ControllerPageDef(index = parsedIndex, name = parsedName, rawEntry = raw)
                        } else {
                            ControllerPageDef(index = pIdx, name = raw, rawEntry = raw)
                        }
                    }
                    is JsonObject -> {
                        val pId = pElem.str("id") ?: pElem.str("index")
                        val parsedIndex = pId?.toIntOrNull() ?: pIdx
                        val parsedName = pElem.str("name") ?: pId ?: pIdx.toString()
                        val raw = pElem.str("raw") ?: "$parsedIndex,$parsedName"
                        ControllerPageDef(index = parsedIndex, name = parsedName, rawEntry = raw)
                    }
                    else -> ControllerPageDef(index = pIdx, name = pIdx.toString(), rawEntry = pIdx.toString())
                }
            }
            ControllerDef(
                name = name,
                pages = pages,
                selectedIndex = selectedIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
            )
        }
    }

    /**
     * 从根 JSON 对象中提取 `controllers` 数组并解析为 [ControllerDef] 列表。
     */
    fun parseControllersFromRoot(rootObj: JsonObject): List<ControllerDef> {
        val arr = rootObj["controllers"] as? JsonArray ?: return emptyList()
        val controllers = arr.mapNotNull { it as? JsonObject }
        return parseControllers(controllers)
    }

    /**
     * 根据当前控制器定义列表生成控制器激活页映射：`控制器名 -> 激活页索引`。
     */
    fun parseActivePages(controllers: List<ControllerDef>): Map<String, Int> {
        return controllers.associate { it.name to it.selectedIndex }
    }

    /**
     * 从节点 JSON 对象中提取全部控制器绑定关系。
     *
     * 包含以下 3 段提炼逻辑：
     * 1. 触发式切换（如 `relatedController` + `pageId`）；
     * 2. `gears` 数组声明的显式齿轮；
     * 3. 直接挂在节点上的属性简写（如 `gearDisplay`、`gearXY`、`gearSize` 等）。
     */
    fun extractBindingsFromJson(
        obj: JsonObject,
        controllers: List<ControllerDef>
    ): List<ControllerBinding> {
        val bindings = mutableListOf<ControllerBinding>()
        val propsObj = obj["properties"] as? JsonObject

        // 1. 触发式绑定（例如 Button 的 relatedController + pageId）
        val relCtrl = obj.str("relatedController") ?: propsObj?.str("relatedController")
        val targetPage = obj.str("pageId") ?: propsObj?.str("pageId")
        if (!relCtrl.isNullOrBlank()) {
            val controllerDef = controllers.find { it.name == relCtrl }
            val pageValues = linkedMapOf<Int, String>()
            if (controllerDef != null) {
                controllerDef.pages.forEach { p ->
                    val marker = if (p.index.toString() == targetPage || p.name == targetPage) {
                        "-> [${p.index}] ${p.name}"
                    } else {
                        p.name
                    }
                    pageValues[p.index] = marker
                }
            } else if (!targetPage.isNullOrBlank()) {
                val idx = targetPage.toIntOrNull() ?: 0
                pageValues[idx] = "-> [$targetPage]"
            }
            bindings += ControllerBinding(
                role = ControllerBindingRole.TRIGGER_SWITCH,
                controllerName = relCtrl,
                propertyLabel = "controller.switch",
                triggerPageId = targetPage,
                pageValues = pageValues
            )
        }

        // 2. 解析直接挂在节点属性上的平铺 gearDisplay / gearXY / gearSize 等标准字段（支持单对象或数组）
        val gearKeys = listOf(
            "gearDisplay" to "gearDisplay",
            "gearXY" to "gearXY",
            "gearSize" to "gearSize",
            "gearLook" to "gearLook",
            "gearColor" to "gearColor",
            "gearText" to "gearText",
            "gearIcon" to "gearIcon"
        )
        gearKeys.forEach { (key, propLabel) ->
            val rawElem = obj[key] ?: propsObj?.get(key) ?: return@forEach
            val gObjects = when (rawElem) {
                is JsonObject -> listOf(rawElem)
                is JsonArray -> rawElem.filterIsInstance<JsonObject>()
                else -> emptyList()
            }
            gObjects.forEach { gObj ->
                val binding = parseGearObject(
                    gearObj = gObj,
                    controllers = controllers,
                    fallbackCtrlName = relCtrl,
                    fallbackGearType = propLabel
                )
                if (binding != null) {
                    bindings += binding
                }
            }
        }

        return bindings
    }

    /**
     * 从 UI Studio 图元模型 [UIStudioBlock] 提取控制器绑定关系。
     *
     * 兼容解析 [UIStudioBlock.gears] 规则列表与各组件专属属性中的控制器引用：
     * - [BlockProperties.ButtonProperties.relatedController]
     * - [BlockProperties.ListProperties.selectionController] / [BlockProperties.ListProperties.pageController]
     * - [BlockProperties.TreeProperties.selectionController]
     */
    fun extractBindingsFromBlock(
        block: UIStudioBlock,
        controllers: List<ControllerDef>
    ): List<ControllerBinding> {
        val bindings = mutableListOf<ControllerBinding>()

        // 1. 解析 block.gears 数组项
        for (gearObj in block.gears) {
            val binding = parseGearObject(gearObj, controllers)
            if (binding != null) {
                bindings += binding
            }
        }

        // 2. 解析图元属性中附带的控制器绑定
        when (val props = block.properties) {
            is BlockProperties.ButtonProperties -> {
                if (props.relatedController.isNotBlank()) {
                    val ctrlName = props.relatedController
                    val targetPage = props.pageId.ifBlank { null }
                    val controllerDef = controllers.find { it.name == ctrlName }
                    val pageValues = linkedMapOf<Int, String>()
                    if (controllerDef != null) {
                        controllerDef.pages.forEach { p ->
                            val marker = if (p.index.toString() == targetPage || p.name == targetPage) {
                                "-> [${p.index}] ${p.name}"
                            } else {
                                p.name
                            }
                            pageValues[p.index] = marker
                        }
                    } else if (!targetPage.isNullOrBlank()) {
                        val idx = targetPage.toIntOrNull() ?: 0
                        pageValues[idx] = "-> [$targetPage]"
                    }
                    bindings += ControllerBinding(
                        role = ControllerBindingRole.TRIGGER_SWITCH,
                        controllerName = ctrlName,
                        propertyLabel = "controller.switch",
                        triggerPageId = targetPage,
                        pageValues = pageValues
                    )
                }
            }
            is BlockProperties.ListProperties -> {
                if (props.selectionController.isNotBlank()) {
                    bindings += ControllerBinding(
                        role = ControllerBindingRole.TRIGGER_SWITCH,
                        controllerName = props.selectionController,
                        propertyLabel = "list.selectionController"
                    )
                }
                if (props.pageController.isNotBlank()) {
                    bindings += ControllerBinding(
                        role = ControllerBindingRole.TRIGGER_SWITCH,
                        controllerName = props.pageController,
                        propertyLabel = "list.pageController"
                    )
                }
            }
            is BlockProperties.TreeProperties -> {
                if (props.selectionController.isNotBlank()) {
                    bindings += ControllerBinding(
                        role = ControllerBindingRole.TRIGGER_SWITCH,
                        controllerName = props.selectionController,
                        propertyLabel = "tree.selectionController"
                    )
                }
            }
            else -> Unit
        }

        return bindings
    }

    /**
     * 依据当前激活控制器页面及图元绑定规则，计算该图元的最终呈现状态覆盖。
     *
     * @param baseVisible 图元本身的基础显隐状态（若为 false 则直接判定最终不可见）
     * @param bindings 该图元的全部控制器绑定关系
     * @param activeControllerPages 各控制器当前激活的页面索引映射 (`控制器名 -> 激活页索引`)
     */
    fun resolveNodeState(
        baseVisible: Boolean,
        bindings: List<ControllerBinding>,
        activeControllerPages: Map<String, Int>
    ): ResolvedControllerState {
        if (!baseVisible) return ResolvedControllerState(isVisible = false)
        if (activeControllerPages.isEmpty() || bindings.isEmpty()) {
            return ResolvedControllerState(isVisible = true)
        }

        var isVisible = true
        var x: Float? = null
        var y: Float? = null
        var width: Float? = null
        var height: Float? = null
        var alpha: Float? = null
        var colorHex: String? = null
        var text: String? = null
        var icon: String? = null
        var fontId: String? = null

        val controlledBindings = bindings.filter { it.role == ControllerBindingRole.CONTROLLED_BY }
        for (binding in controlledBindings) {
            val activePageIndex = activeControllerPages[binding.controllerName] ?: continue
            val rawVal = binding.pageValues[activePageIndex]
                ?: binding.defaultValue.ifBlank { null }
                ?: continue

            val pLabel = binding.propertyLabel.lowercase()
            if (pLabel == "geardisplay" || pLabel.contains("visible")) {
                if (rawVal == "HIDDEN" || rawVal.contains("Hidden", ignoreCase = true)) {
                    isVisible = false
                }
            } else if (pLabel == "gearxy" || pLabel.contains("xy")) {
                val (parsedX, parsedY) = parseXY(rawVal)
                if (parsedX != null) x = parsedX
                if (parsedY != null) y = parsedY
            } else if (pLabel == "gearsize" || pLabel.contains("size")) {
                val (parsedW, parsedH) = parseSize(rawVal)
                if (parsedW != null) width = parsedW
                if (parsedH != null) height = parsedH
            } else if (pLabel == "gearlook" || pLabel.contains("look") || pLabel.contains("alpha")) {
                val parsedAlpha = parseAlpha(rawVal)
                if (parsedAlpha != null) alpha = parsedAlpha
            } else if (pLabel == "gearcolor" || pLabel.contains("color")) {
                val c = parseColor(rawVal)
                if (c.isNotBlank()) colorHex = c
            } else if (pLabel == "geartext" || pLabel.contains("text")) {
                val t = parseText(rawVal)
                if (t.isNotBlank()) text = t
            } else if (pLabel == "gearicon" || pLabel.contains("icon")) {
                val i = parseIcon(rawVal)
                if (i.isNotBlank()) icon = i
            } else if (pLabel == "gearfont" || pLabel == "font") {
                val f = rawVal.trim()
                if (f.isNotBlank()) fontId = f
            }
        }

        return ResolvedControllerState(
            isVisible = isVisible,
            x = x,
            y = y,
            width = width,
            height = height,
            alpha = alpha,
            colorHex = colorHex,
            text = text,
            icon = icon,
            fontId = fontId
        )
    }

    /**
     * 规范化 Gear 属性类型为标准的驼峰命名标签（如 `gearDisplay`、`gearXY` 等）。
     */
    fun resolveGearTypeLabel(gearType: String): String = when (gearType.lowercase()) {
        "display", "geardisplay" -> "gearDisplay"
        "xy", "gearxy" -> "gearXY"
        "size", "gearsize" -> "gearSize"
        "look", "gearlook" -> "gearLook"
        "color", "gearcolor" -> "gearColor"
        "text", "geartext" -> "gearText"
        "font", "gearfont" -> "gearFont"
        "icon", "gearicon" -> "gearIcon"
        "animation", "gearanimation" -> "gearAnimation"
        else -> gearType
    }

    /**
     * 解析单个齿轮（Gear）JSON 对象为 [ControllerBinding]。
     */
    private fun parseGearObject(
        gearObj: JsonObject,
        controllers: List<ControllerDef>,
        fallbackCtrlName: String? = null,
        fallbackGearType: String = "Display"
    ): ControllerBinding? {
        val ctrlName = gearObj.str("controller") ?: gearObj.str("controllerName") ?: fallbackCtrlName ?: "c0"
        val gearType = gearObj.str("type") ?: gearObj.str("property") ?: fallbackGearType
        val propLabel = resolveGearTypeLabel(gearType)
        val controllerDef = controllers.find { it.name == ctrlName }
        val pageValues = linkedMapOf<Int, String>()

        val pagesArr = gearObj["pages"] as? JsonArray
        val valuesObj = gearObj["values"] as? JsonObject
        val valuesArr = gearObj["values"] as? JsonArray
        val defaultVal = gearObj.str("default") ?: gearObj.str("defaultValue")

        if (pagesArr != null && gearType.contains("display", ignoreCase = true)) {
            val activePages = pagesArr.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
            if (controllerDef != null && controllerDef.pages.isNotEmpty()) {
                controllerDef.pages.forEach { p ->
                    pageValues[p.index] = if (p.index.toString() in activePages || p.name in activePages) "VISIBLE" else "HIDDEN"
                }
            } else {
                activePages.forEachIndexed { idx, p ->
                    pageValues[p.toIntOrNull() ?: idx] = "VISIBLE"
                }
            }
        } else if (valuesObj != null) {
            valuesObj.entries.forEach { (k, v) ->
                val pageIdx = controllerDef?.pages?.find { it.index.toString() == k || it.name == k }?.index
                    ?: k.toIntOrNull()
                    ?: return@forEach
                pageValues[pageIdx] = formatCompactJsonVal(v)
            }
        } else if (valuesArr != null) {
            valuesArr.forEachIndexed { i, v ->
                val pageIdx = controllerDef?.pages?.getOrNull(i)?.index ?: i
                pageValues[pageIdx] = formatCompactJsonVal(v)
            }
        } else if (pagesArr != null) {
            pagesArr.forEachIndexed { i, p ->
                val k = (p as? JsonPrimitive)?.contentOrNull ?: return@forEachIndexed
                val pageIdx = controllerDef?.pages?.find { it.index.toString() == k || it.name == k }?.index
                    ?: k.toIntOrNull()
                    ?: i
                pageValues[pageIdx] = gearObj.str("value") ?: "ACTIVE"
            }
        }

        if (pageValues.isEmpty()) return null
        return ControllerBinding(
            role = ControllerBindingRole.CONTROLLED_BY,
            controllerName = ctrlName,
            propertyLabel = propLabel,
            defaultValue = defaultVal ?: "",
            pageValues = pageValues
        )
    }

    private fun parseXY(raw: String): Pair<Float?, Float?> {
        val trimmed = raw.trim()
        if (trimmed.contains("x=", ignoreCase = true) || trimmed.contains("y=", ignoreCase = true)) {
            var px: Float? = null
            var py: Float? = null
            val parts = trimmed.split(',')
            for (part in parts) {
                val p = part.trim()
                val eqIdx = p.indexOf('=')
                if (eqIdx > 0) {
                    val k = p.substring(0, eqIdx).trim().lowercase()
                    val v = p.substring(eqIdx + 1).trim().toFloatOrNull()
                    if (k == "x") px = v
                    if (k == "y") py = v
                }
            }
            return px to py
        } else {
            val parts = trimmed.split(',').map { it.trim() }
            val px = parts.getOrNull(0)?.toFloatOrNull()
            val py = parts.getOrNull(1)?.toFloatOrNull()
            return px to py
        }
    }

    private fun parseSize(raw: String): Pair<Float?, Float?> {
        val trimmed = raw.trim()
        val lower = trimmed.lowercase()
        if (lower.contains("w=") || lower.contains("width=") || lower.contains("h=") || lower.contains("height=")) {
            var pw: Float? = null
            var ph: Float? = null
            val parts = trimmed.split(',')
            for (part in parts) {
                val p = part.trim()
                val eqIdx = p.indexOf('=')
                if (eqIdx > 0) {
                    val k = p.substring(0, eqIdx).trim().lowercase()
                    val v = p.substring(eqIdx + 1).trim().toFloatOrNull()
                    if (k == "w" || k == "width") pw = v
                    if (k == "h" || k == "height") ph = v
                }
            }
            return pw to ph
        } else {
            val parts = trimmed.split(',').map { it.trim() }
            val pw = parts.getOrNull(0)?.toFloatOrNull()
            val ph = parts.getOrNull(1)?.toFloatOrNull()
            return pw to ph
        }
    }

    private fun parseAlpha(raw: String): Float? {
        val trimmed = raw.trim()
        if (trimmed.contains("alpha=", ignoreCase = true)) {
            val parts = trimmed.split(',')
            for (part in parts) {
                val p = part.trim()
                val eqIdx = p.indexOf('=')
                if (eqIdx > 0) {
                    val k = p.substring(0, eqIdx).trim().lowercase()
                    if (k == "alpha") {
                        val v = p.substring(eqIdx + 1).trim().toFloatOrNull()
                        if (v != null) return v.coerceIn(0f, 1f)
                    }
                }
            }
        }
        val parts = trimmed.split(',').map { it.trim() }
        for (part in parts) {
            val v = part.toFloatOrNull()
            if (v != null && v in 0f..1f) {
                return v.coerceIn(0f, 1f)
            }
        }
        return trimmed.toFloatOrNull()?.coerceIn(0f, 1f)
    }

    private fun parseColor(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("color=", ignoreCase = true)) {
            return trimmed.substring(6).trim()
        }
        return trimmed
    }

    private fun parseText(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("text=", ignoreCase = true)) {
            return trimmed.substring(5).trim()
        }
        return trimmed
    }

    private fun parseIcon(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("icon=", ignoreCase = true)) {
            return trimmed.substring(5).trim()
        }
        return trimmed
    }

    private fun formatCompactJsonVal(elem: JsonElement): String = when (elem) {
        is JsonPrimitive -> elem.contentOrNull ?: elem.toString()
        is JsonObject -> elem.entries.joinToString(", ") { (k, v) -> "$k=${(v as? JsonPrimitive)?.contentOrNull ?: v}" }
        is JsonArray -> elem.joinToString(", ") { (it as? JsonPrimitive)?.contentOrNull ?: it.toString() }
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.intVal(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.boolVal(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull

    val FLAT_GEAR_KEYS: List<String> = listOf(
        "gearDisplay", "gearXY", "gearSize", "gearLook", "gearColor",
        "gearText", "gearIcon", "gearAnimation", "gearDisplay2", "gearFontSize", "gearFont"
    )

    /**
     * 仅从标准平铺字段（`gearDisplay`/`gearXY` 等，支持单对象或数组）提取内存 Gear 规则列表；
     * 不兼容旧版 `"gears"` 数组。
     */
    fun extractFlatGearsFromJson(obj: JsonObject): List<JsonObject> {
        val result = mutableListOf<JsonObject>()
        for (key in FLAT_GEAR_KEYS) {
            val elem = obj[key] ?: continue
            when (elem) {
                is JsonObject -> result.add(buildJsonObject {
                    put("type", JsonPrimitive(key))
                    for ((k, v) in elem) {
                        if (k != "type") put(k, v)
                    }
                })
                is JsonArray -> elem.filterIsInstance<JsonObject>().forEach { item ->
                    result.add(buildJsonObject {
                        put("type", JsonPrimitive(key))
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
     * 将 [UIStudioPage] JSON 文本解码为对象，并将各图元节点上的标准平铺 `gear*` 字段还原到 `UIStudioBlock.gears`。
     * 不读取旧版 `"gears"` 数组。
     */
    fun decodeStudioPageWithFlatGears(jsonText: String, codec: Json): UIStudioPage {
        val rootElem = codec.parseToJsonElement(jsonText)
        val rootObj = rootElem as? JsonObject ?: return codec.decodeFromString(UIStudioPage.serializer(), jsonText)
        val decoded = codec.decodeFromJsonElement(UIStudioPage.serializer(), rootObj)
        val blocksArr = rootObj["blocks"] as? JsonArray ?: return decoded
        return decoded.copy(blocks = attachFlatGearsRecursive(decoded.blocks, blocksArr))
    }

    /**
     * 将 [UIStudioPage] 编码为 JSON 文本，移除内存态 `"gears"` 数组键，
     * 按 `type` 将绑定规则平铺输出为标准 `gearDisplay` / `gearXY` 等字段。
     */
    fun encodeStudioPageWithFlatGears(page: UIStudioPage, codec: Json): String {
        val rawElem = codec.encodeToJsonElement(UIStudioPage.serializer(), page)
        val rootObj = rawElem as? JsonObject ?: return codec.encodeToString(UIStudioPage.serializer(), page)
        val blocksArr = rootObj["blocks"] as? JsonArray
        val transformedRoot = if (blocksArr != null) {
            val newBlocks = flattenBlocksGearsRecursive(page.blocks, blocksArr)
            JsonObject(rootObj.toMutableMap().apply { put("blocks", newBlocks) })
        } else {
            rootObj
        }
        return codec.encodeToString(JsonObject.serializer(), transformedRoot)
    }

    private fun attachFlatGearsRecursive(blocks: List<UIStudioBlock>, rawArray: JsonArray): List<UIStudioBlock> {
        return blocks.mapIndexed { index, block ->
            val rawObj = rawArray.getOrNull(index) as? JsonObject
            val flatGears = if (rawObj != null) extractFlatGearsFromJson(rawObj) else emptyList()
            val rawChildren = rawObj?.get("children") as? JsonArray
            val nextChildren = if (block.children.isNotEmpty() && rawChildren != null) {
                attachFlatGearsRecursive(block.children, rawChildren)
            } else {
                block.children
            }
            if (flatGears == block.gears && nextChildren === block.children) {
                block
            } else {
                block.copy(gears = flatGears, children = nextChildren)
            }
        }
    }

    private fun flattenBlocksGearsRecursive(blocks: List<UIStudioBlock>, rawArray: JsonArray): JsonArray {
        val out = mutableListOf<JsonElement>()
        rawArray.forEachIndexed { index, elem ->
            val block = blocks.getOrNull(index)
            val rawObj = elem as? JsonObject
            if (block == null || rawObj == null) {
                out.add(elem)
                return@forEachIndexed
            }
            val map = rawObj.toMutableMap()
            // 确保绝不写出内部 "gears" 数组键
            map.remove("gears")
            if (block.gears.isNotEmpty()) {
                val grouped = linkedMapOf<String, MutableList<JsonObject>>()
                for (gear in block.gears) {
                    val gearType = gear.str("type")?.trim().orEmpty()
                    if (gearType.isBlank()) continue
                    val payload = JsonObject(gear.filterKeys { it != "type" })
                    grouped.getOrPut(gearType) { mutableListOf() }.add(payload)
                }
                for ((gearType, payloads) in grouped) {
                    map[gearType] = if (payloads.size == 1) payloads.first() else JsonArray(payloads)
                }
            }
            val rawChildren = rawObj["children"] as? JsonArray
            if (rawChildren != null && block.children.isNotEmpty()) {
                map["children"] = flattenBlocksGearsRecursive(block.children, rawChildren)
            }
            out.add(JsonObject(map))
        }
        return JsonArray(out)
    }
}
