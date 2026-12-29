package com.uiforge.service.game

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.floor
import kotlin.math.min

/**
 * UIFactory 布局 JSON 校验器（对齐 `uifactory-layout.schema.json` 与 `layout-validator.js`）。
 *
 * 专职在导出落盘前对序列化后的页面 [JsonObject] 执行结构、字段、拓扑语义与像素整型检查，
 * 支持未知字段 Levenshtein 距离拼写纠错建议与分级问题报告。
 */
object GameUiLayoutValidator {

    enum class Severity {
        ERROR,
        WARNING
    }

    data class ValidationIssue(
        val severity: Severity,
        val rule: String,
        val path: String,
        val message: String
    ) {
        fun format(): String = "[${severity.name}][$rule] $path: $message"
    }

    data class ValidationReport(
        val pageId: String,
        val issues: List<ValidationIssue>
    ) {
        val errors: List<ValidationIssue> get() = issues.filter { it.severity == Severity.ERROR }
        val warnings: List<ValidationIssue> get() = issues.filter { it.severity == Severity.WARNING }
        val isValid: Boolean get() = errors.isEmpty()
    }

    private val BASE_FIELDS = setOf(
        "alpha", "asAnchor", "blendMode", "colorFilter", "data", "draggable",
        "gearAnimation", "gearColor", "gearDisplay", "gearDisplay2", "gearFont", "gearFontSize",
        "gearIcon", "gearLook", "gearSize", "gearText", "gearXY", "graphics",
        "grayed", "group", "height", "id", "layout", "name", "pivotX", "pivotY",
        "position", "relations", "rotation", "scale", "scaleX", "scaleY", "src",
        "tooltips", "touchable", "visible", "width", "x", "y", "type"
    )

    private val VIEW_FIELDS = setOf(
        "background", "bouncebackEffect", "clipDisabled", "controllers",
        "displayInDemand", "dontClipMargin", "elements", "hzScrollBar",
        "inertiaDisabled", "mask", "maskInverted", "opaque", "overflow",
        "padding", "pageController", "pageMode", "scrollBarDisplay",
        "scrollBarDisplayOnLeft", "scrollBarFloating", "scrollBarMargin",
        "scrollType", "snapToItem", "touchEffect", "transitions", "vtScrollBar"
    )

    private val TYPE_SPECIFIC_FIELDS: Map<String, Set<String>> = mapOf(
        "panel" to VIEW_FIELDS,
        "button" to (VIEW_FIELDS + setOf(
            "downEffect", "downEffectValue", "icon", "mode", "pageId",
            "relatedController", "selected", "selectedIcon", "selectedTitle",
            "skin", "sound", "soundVolumeScale", "title", "titleColor", "titleFontSize"
        )),
        "combobox" to (VIEW_FIELDS + setOf(
            "dropdown", "icons", "items", "popupDirection", "selectedIndex",
            "selectionController", "titleColor", "titleFontSize", "value", "values",
            "visibleItemCount"
        )),
        "flexbox" to (VIEW_FIELDS + setOf(
            "alignItems", "flexWrap", "gap", "justifyContent", "layoutType"
        )),
        "graph" to setOf(
            "cornerRadius", "distances", "fillColor", "lineColor", "lineSize",
            "points", "shape", "sides", "startAngle"
        ),
        "group" to setOf(
            "autoSizeDisabled", "columnGap", "excludeInvisibles", "groupLayout",
            "lineGap", "mainGridIndex", "mainGridMinSize"
        ),
        "icon" to setOf(
            "align", "autoSize", "clip", "color", "fill", "shrinkOnly",
            "sizeGrid", "url", "valign"
        ),
        "image" to setOf(
            "color", "fillAmount", "fillClockwise", "fillMethod", "fillOrigin",
            "flip", "scale9Grid", "scaleByTile", "tileGridIndice", "url"
        ),
        "input" to setOf(
            "align", "bold", "color", "font", "fontSize", "italic",
            "keyboardType", "leading", "letterSpacing", "maxLength", "password",
            "promptColor", "promptText", "restrict", "singleLine", "stroke",
            "strokeColor", "text", "underline", "valign"
        ),
        "label" to (VIEW_FIELDS + setOf(
            "color", "editable", "icon", "title", "titleColor", "titleFontSize"
        )),
        "list" to (VIEW_FIELDS + setOf(
            "align", "autoResizeItem", "columnCount", "columnGap", "defaultItem",
            "lineCount", "lineGap", "listLayout", "selectedIndex",
            "selectionController", "selectionMode", "verticalAlign"
        )),
        "movieclip" to setOf(
            "color", "frame", "frames", "interval", "playing", "repeatDelay",
            "swing", "timeScale", "url"
        ),
        "progressbar" to setOf("max", "min", "reverse", "titleType", "value") + VIEW_FIELDS,
        "scrollbar" to setOf("fixedGripSize", "target", "vertical") + VIEW_FIELDS,
        "shadergraph" to setOf("renderOrder", "shaders", "vectors"),
        "slider" to setOf(
            "changeOnClick", "max", "min", "reverse", "titleType", "value", "wholeNumbers"
        ) + VIEW_FIELDS,
        "spine" to (VIEW_FIELDS + setOf(
            "animationName", "autoSize", "end", "force", "freshSkin", "loop",
            "play", "playAudio", "playbackRate", "playing", "skinIndex",
            "skinName", "start", "url", "ver"
        )),
        "text" to setOf(
            "align", "bold", "color", "font", "fontSize", "isUbb", "italic",
            "leading", "letterSpacing", "singleLine", "stroke", "strokeColor",
            "text", "underline", "valign"
        ),
        "tree" to (VIEW_FIELDS + setOf(
            "align", "autoResizeItem", "clickToExpand", "columnCount", "columnGap",
            "defaultItem", "indent", "lineCount", "lineGap", "listLayout", "nodes",
            "selectedIndex", "selectionController", "selectionMode", "verticalAlign"
        ))
    )

    private val CONTAINER_TYPES = setOf(
        "panel", "button", "combobox", "flexbox", "label", "list",
        "progressbar", "scrollbar", "slider", "spine", "tree"
    )

    private val GEAR_FIELDS = setOf(
        "gearDisplay", "gearXY", "gearSize", "gearLook", "gearColor",
        "gearText", "gearIcon", "gearAnimation", "gearDisplay2", "gearFontSize", "gearFont"
    )

    private val INTEGER_PIXEL_FIELDS = setOf(
        "x", "y", "width", "height", "fontSize", "titleFontSize"
    )

    private val VALID_FLEXBOX_LAYOUT_TYPES = setOf("horizontal", "vertical")

    /**
     * 校验单个页面布局 [JsonObject]。
     */
    fun validatePage(pageId: String, root: JsonObject): ValidationReport {
        val issues = mutableListOf<ValidationIssue>()
        val controllerPages = mutableMapOf<String, Set<String>>()
        val transitionNames = mutableSetOf<String>()
        val nodeTypesById = mutableMapOf<String, String>()
        val seenIdsInScope = mutableMapOf<String, MutableSet<String>>()

        // 预收集根级 controllers 与 transitions
        val rootControllers = root["controllers"] as? JsonArray
        if (rootControllers != null) {
            for (ctrl in rootControllers) {
                val obj = ctrl as? JsonObject ?: continue
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                val pages = buildSet {
                    (obj["pages"] as? JsonArray)?.forEachIndexed { idx, p ->
                        val raw = p.jsonPrimitive.contentOrNull ?: return@forEachIndexed
                        add(raw)
                        if (raw.contains(',')) {
                            val idxPart = raw.substringBefore(',').trim()
                            val namePart = raw.substringAfter(',').trim()
                            if (idxPart.isNotEmpty()) add(idxPart)
                            if (namePart.isNotEmpty()) add(namePart)
                        } else {
                            add(idx.toString())
                        }
                    }
                    (obj["pageIds"] as? JsonArray)?.forEach { p ->
                        p.jsonPrimitive.contentOrNull?.let(::add)
                    }
                    (obj["pageDefs"] as? JsonArray)?.forEach { p ->
                        val pObj = p as? JsonObject ?: return@forEach
                        pObj["id"]?.jsonPrimitive?.contentOrNull?.let(::add)
                        pObj["name"]?.jsonPrimitive?.contentOrNull?.let(::add)
                    }
                }
                controllerPages[name] = pages
            }
        }

        val rootTransitions = root["transitions"] as? JsonArray
        if (rootTransitions != null) {
            for (tr in rootTransitions) {
                val obj = tr as? JsonObject ?: continue
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                transitionNames.add(name)
            }
        }

        // 第一遍：递归执行 Schema 字段校验、id 唯一性、非根约束与像素整型检查
        fun visit(
            node: JsonObject,
            path: String,
            isRoot: Boolean,
            scopeKey: String,
            parentHasSrc: Boolean
        ) {
            val type = node["type"]?.jsonPrimitive?.contentOrNull
            if (type.isNullOrBlank()) {
                issues.add(ValidationIssue(Severity.ERROR, "missing-required", path, "缺少必填字段 'type'"))
            } else if (type !in TYPE_SPECIFIC_FIELDS) {
                val suggestion = suggestClosest(type, TYPE_SPECIFIC_FIELDS.keys)
                val hint = if (suggestion != null) "，是否想写 '$suggestion'？" else ""
                issues.add(ValidationIssue(Severity.ERROR, "invalid-type", path, "未知组件类型 '$type'$hint"))
            }

            val id = node["id"]?.jsonPrimitive?.contentOrNull
            if (id.isNullOrBlank()) {
                issues.add(ValidationIssue(Severity.ERROR, "missing-id", path, "缺少必填字段 'id'"))
            } else {
                val scopeIds = seenIdsInScope.getOrPut(scopeKey) { mutableSetOf() }
                if (!scopeIds.add(id)) {
                    issues.add(ValidationIssue(Severity.ERROR, "duplicate-id", path, "同一作用域内存在重复 id '$id'"))
                }
                if (!type.isNullOrBlank()) {
                    nodeTypesById["$scopeKey::$id"] = type
                }
            }

            // 未知字段检测 + Typo 纠错
            if (type != null && type in TYPE_SPECIFIC_FIELDS) {
                val allowed = BASE_FIELDS + TYPE_SPECIFIC_FIELDS.getValue(type)
                for (key in node.keys) {
                    if (key !in allowed) {
                        val suggestion = suggestClosest(key, allowed)
                        val hint = if (suggestion != null) "（是否想写 '$suggestion'？）" else ""
                        issues.add(
                            ValidationIssue(
                                Severity.ERROR,
                                "unknown-property",
                                "$path.$key",
                                "组件类型 '$type' 不允许字段 '$key'$hint"
                            )
                        )
                    }
                }
                if (type !in CONTAINER_TYPES && "elements" in node) {
                    issues.add(
                        ValidationIssue(
                            Severity.ERROR,
                            "unexpected-elements",
                            "$path.elements",
                            "非容器组件类型 '$type' 不允许包含子节点 'elements'"
                        )
                    )
                }
            }

            // 非根节点约束
            if (!isRoot) {
                if ("controllers" in node && !parentHasSrc) {
                    issues.add(
                        ValidationIssue(
                            Severity.WARNING,
                            "non-root-controllers",
                            "$path.controllers",
                            "非根节点不建议内联声明 controllers（请放在页面根节点或独立子组件中）"
                        )
                    )
                }
                if ("transitions" in node && !parentHasSrc) {
                    issues.add(
                        ValidationIssue(
                            Severity.WARNING,
                            "non-root-transitions",
                            "$path.transitions",
                            "非根节点不建议内联声明 transitions（请放在页面根节点或独立子组件中）"
                        )
                    )
                }
                val hasSrc = !node["src"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
                if (type == "panel" && hasSrc && (node["elements"] as? JsonArray)?.isNotEmpty() == true) {
                    issues.add(
                        ValidationIssue(
                            Severity.ERROR,
                            "non-root-panel-elements",
                            "$path.elements",
                            "引用外部 src 的 panel 节点不应再包含内联 elements"
                        )
                    )
                }
            }

            // flexbox 专属校验
            if (type == "flexbox") {
                val layoutType = node["layoutType"]?.jsonPrimitive?.contentOrNull
                if (layoutType !in VALID_FLEXBOX_LAYOUT_TYPES) {
                    issues.add(
                        ValidationIssue(
                            Severity.ERROR,
                            "flexbox-invalid-layout-type",
                            "$path.layoutType",
                            "flexbox 的 layoutType 必须为 'horizontal' 或 'vertical'，当前为 '${layoutType ?: "null"}'"
                        )
                    )
                }
            }

            // layout 与 x/y 冲突检测
            val layoutObj = node["layout"] as? JsonObject
            if (layoutObj != null) {
                if ("x" in node && ("alignX" in layoutObj || "leftPercent" in layoutObj || "rightPercent" in layoutObj)) {
                    issues.add(
                        ValidationIssue(
                            Severity.WARNING,
                            "layout-conflict",
                            path,
                            "同时指定了 'layout' 水平约束与绝对坐标 'x'，可能导致运行时位置覆盖"
                        )
                    )
                }
                if ("y" in node && ("alignY" in layoutObj || "topPercent" in layoutObj || "bottomPercent" in layoutObj)) {
                    issues.add(
                        ValidationIssue(
                            Severity.WARNING,
                            "layout-conflict",
                            path,
                            "同时指定了 'layout' 垂直约束与绝对坐标 'y'，可能导致运行时位置覆盖"
                        )
                    )
                }
                checkIntegerField(layoutObj["offsetX"], "$path.layout.offsetX", issues)
                checkIntegerField(layoutObj["offsetY"], "$path.layout.offsetY", issues)
            }

            // 整型像素字段校验
            for (field in INTEGER_PIXEL_FIELDS) {
                checkIntegerField(node[field], "$path.$field", issues)
            }

            // button 建议显式声明 opaque: true
            if (type == "button") {
                val opaqueEl = node["opaque"] as? JsonPrimitive
                if (opaqueEl?.contentOrNull != "true") {
                    issues.add(
                        ValidationIssue(
                            Severity.WARNING,
                            "button-missing-opaque",
                            "$path.opaque",
                            "button 节点建议显式声明 \"opaque\": true 以保证点击热区契约自明（若确需穿透请忽略）"
                        )
                    )
                }
            }

            // thin-line-size 校验（lineSize == 1.0）
            fun isThinLineSize(el: JsonElement?): Boolean =
                (el as? JsonPrimitive)?.doubleOrNull == 1.0

            if (type == "graph") {
                if (isThinLineSize(node["lineSize"])) {
                    issues.add(
                        ValidationIssue(
                            Severity.WARNING,
                            "thin-line-size",
                            "$path.lineSize",
                            "lineSize 禁止使用 1（非 Retina 或缩放下易亚像素断线），建议设为 0 或 >= 2"
                        )
                    )
                }
            } else if (type == "shadergraph") {
                val vectors = node["vectors"] as? JsonArray
                if (vectors != null) {
                    vectors.forEachIndexed { vIdx, vEl ->
                        val vObj = vEl as? JsonObject ?: return@forEachIndexed
                        val items = vObj["items"] as? JsonArray ?: return@forEachIndexed
                        items.forEachIndexed { iIdx, itEl ->
                            val itObj = itEl as? JsonObject ?: return@forEachIndexed
                            if (isThinLineSize(itObj["lineSize"])) {
                                issues.add(
                                    ValidationIssue(
                                        Severity.WARNING,
                                        "thin-line-size",
                                        "$path.vectors[$vIdx].items[$iIdx].lineSize",
                                        "lineSize 禁止使用 1（非 Retina 或缩放下易亚像素断线），建议设为 0 或 >= 2"
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // gear 控制器引用校验（仅根作用域校验）
            if (scopeKey == "root" && controllerPages.isNotEmpty()) {
                for (gearKey in GEAR_FIELDS) {
                    val gearObj = node[gearKey] as? JsonObject ?: continue
                    val ctrlName = gearObj["controller"]?.jsonPrimitive?.contentOrNull ?: continue
                    val pages = controllerPages[ctrlName]
                    if (pages == null) {
                        issues.add(
                            ValidationIssue(
                                Severity.ERROR,
                                "invalid-gear-controller",
                                "$path.$gearKey.controller",
                                "引用了不存在的控制器 '$ctrlName'"
                            )
                        )
                    } else if (pages.isNotEmpty()) {
                        val refPages = gearObj["pages"]
                        if (refPages is JsonObject) {
                            for (pKey in refPages.keys) {
                                if (pKey !in pages) {
                                    issues.add(
                                        ValidationIssue(
                                            Severity.ERROR,
                                            "invalid-gear-page",
                                            "$path.$gearKey.pages.$pKey",
                                            "控制器 '$ctrlName' 不包含页面 '$pKey'"
                                        )
                                    )
                                }
                            }
                        } else if (refPages is JsonArray) {
                            for (pEl in refPages) {
                                val pVal = pEl.jsonPrimitive.contentOrNull ?: continue
                                if (pVal !in pages) {
                                    issues.add(
                                        ValidationIssue(
                                            Severity.ERROR,
                                            "invalid-gear-page",
                                            "$path.$gearKey.pages",
                                            "控制器 '$ctrlName' 不包含页面 '$pVal'"
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 递归遍历子节点（list/button 的模板实例子项独立作用域）
            val elements = node["elements"] as? JsonArray
            if (elements != null) {
                val isListOrTemplate = type == "list" || type == "tree"
                val nodeHasSrc = !node["src"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
                val hasItemTemplate = isListOrTemplate && !node["defaultItem"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
                elements.forEachIndexed { idx, childEl ->
                    val childObj = childEl as? JsonObject ?: return@forEachIndexed
                    val childScope = if (isListOrTemplate) "$scopeKey::list_${id ?: idx}[$idx]" else scopeKey
                    visit(
                        node = childObj,
                        path = "$path.elements[$idx]",
                        isRoot = false,
                        scopeKey = childScope,
                        parentHasSrc = nodeHasSrc || hasItemTemplate
                    )
                }
            }
        }

        visit(node = root, path = "$", isRoot = true, scopeKey = "root", parentHasSrc = false)

        // 第二遍：校验根级 group 引用、transitions 目标与 controller actions 目标
        fun validateGroups(node: JsonObject, path: String, scopeKey: String) {
            val groupId = node["group"]?.jsonPrimitive?.contentOrNull
            if (!groupId.isNullOrBlank()) {
                val targetType = nodeTypesById["$scopeKey::$groupId"]
                if (targetType == null) {
                    issues.add(
                        ValidationIssue(
                            Severity.ERROR,
                            "invalid-group",
                            "$path.group",
                            "引用的分组节点 '$groupId' 不存在"
                        )
                    )
                } else if (targetType != "group") {
                    issues.add(
                        ValidationIssue(
                            Severity.ERROR,
                            "invalid-group",
                            "$path.group",
                            "引用的分组节点 '$groupId' 类型为 '$targetType'，必须为 'group'"
                        )
                    )
                }
            }
            val elements = node["elements"] as? JsonArray ?: return
            val nodeId = node["id"]?.jsonPrimitive?.contentOrNull
            val isList = node["type"]?.jsonPrimitive?.contentOrNull in setOf("list", "tree")
            elements.forEachIndexed { idx, el ->
                val obj = el as? JsonObject ?: return@forEachIndexed
                val childScope = if (isList) "$scopeKey::list_${nodeId ?: idx}[$idx]" else scopeKey
                validateGroups(obj, "$path.elements[$idx]", childScope)
            }
        }
        validateGroups(root, "$", "root")

        // 校验根级 transitions[].items[].targetId
        if (rootTransitions != null) {
            rootTransitions.forEachIndexed { tIdx, tr ->
                val trObj = tr as? JsonObject ?: return@forEachIndexed
                val items = trObj["items"] as? JsonArray ?: return@forEachIndexed
                items.forEachIndexed { iIdx, itEl ->
                    val itObj = itEl as? JsonObject ?: return@forEachIndexed
                    val targetId = itObj["targetId"]?.jsonPrimitive?.contentOrNull
                    if (!targetId.isNullOrBlank() && "root::$targetId" !in nodeTypesById) {
                        issues.add(
                            ValidationIssue(
                                Severity.WARNING,
                                "invalid-transition-target",
                                "$.transitions[$tIdx].items[$iIdx].targetId",
                                "动画目标节点 '$targetId' 在根作用域中不存在"
                            )
                        )
                    }
                }
            }
        }

        // 校验根级 controllers[].actions[]
        if (rootControllers != null) {
            rootControllers.forEachIndexed { cIdx, ctrl ->
                val ctrlObj = ctrl as? JsonObject ?: return@forEachIndexed
                val actions = ctrlObj["actions"] as? JsonArray ?: return@forEachIndexed
                actions.forEachIndexed { aIdx, actEl ->
                    val actObj = actEl as? JsonObject ?: return@forEachIndexed
                    val objectId = actObj["objectId"]?.jsonPrimitive?.contentOrNull
                    if (!objectId.isNullOrBlank() && "root::$objectId" !in nodeTypesById) {
                        issues.add(
                            ValidationIssue(
                                Severity.WARNING,
                                "invalid-action-target",
                                "$.controllers[$cIdx].actions[$aIdx].objectId",
                                "控制器动作目标节点 '$objectId' 在根作用域中不存在"
                            )
                        )
                    }
                    val trName = actObj["transitionName"]?.jsonPrimitive?.contentOrNull
                    if (!trName.isNullOrBlank() && trName !in transitionNames) {
                        issues.add(
                            ValidationIssue(
                                Severity.WARNING,
                                "invalid-action-transition",
                                "$.controllers[$cIdx].actions[$aIdx].transitionName",
                                "控制器动作引用的动画 '$trName' 不存在"
                            )
                        )
                    }
                }
            }
        }

        return ValidationReport(pageId = pageId, issues = issues)
    }

    private fun checkIntegerField(
        element: JsonElement?,
        path: String,
        issues: MutableList<ValidationIssue>
    ) {
        val primitive = element as? JsonPrimitive ?: return
        val num = primitive.doubleOrNull ?: return
        if (num != floor(num)) {
            issues.add(
                ValidationIssue(
                    Severity.WARNING,
                    "non-integer-pixel",
                    path,
                    "像素/字号属性建议使用整数，当前值为 $num"
                )
            )
        }
    }

    private fun suggestClosest(input: String, candidates: Set<String>): String? {
        var best: String? = null
        var bestDist = 3 // 最大允许编辑距离为 2
        val lower = input.lowercase()
        for (cand in candidates) {
            val dist = levenshtein(lower, cand.lowercase())
            if (dist < bestDist) {
                bestDist = dist
                best = cand
            }
        }
        return best
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = min(min(curr[j] + 1, prev[j + 1] + 1), prev[j] + cost)
            }
            for (j in 0..b.length) prev[j] = curr[j]
        }
        return prev[b.length]
    }
}
