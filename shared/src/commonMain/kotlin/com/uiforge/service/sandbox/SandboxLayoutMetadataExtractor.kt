package com.uiforge.service.sandbox

import com.uiforge.model.sandbox.SandboxRelationCategory
import com.uiforge.model.sandbox.SandboxRelationItem
import com.uiforge.model.sandbox.SandboxTransitionDef
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * 沙盒布局动效、关联关系与结构化属性提炼器。
 *
 * 将导出 JSON 或 UI Studio 页面中的 `transitions`、`relations`、`src`、
 * 以及各类型图元业务字段转化为规范化的只读数据模型，供右侧结构化检查器呈现。
 */
object SandboxLayoutMetadataExtractor {

    fun extractTransitions(rootObj: JsonObject): List<SandboxTransitionDef> {
        val arr = rootObj["transitions"] as? JsonArray ?: return emptyList()
        return arr.mapIndexedNotNull { idx, elem ->
            val obj = elem as? JsonObject ?: return@mapIndexedNotNull null
            val name = obj.str("name") ?: "t$idx"
            val autoPlay = obj.boolVal("autoPlay") ?: false
            val items = (obj["items"] as? JsonArray).orEmpty()
            val targets = items.mapNotNull { item ->
                (item as? JsonObject)?.let { it.str("target") ?: it.str("targetId") }
            }.distinct()
            SandboxTransitionDef(
                name = name,
                autoPlay = autoPlay,
                targetNodeIds = targets,
                itemCount = items.size
            )
        }
    }

    fun extractTypedProperties(obj: JsonObject, nodeType: String): Map<String, String> {
        val out = linkedMapOf<String, String>()
        val propsObj = (obj["properties"] as? JsonObject)

        fun putIfPresent(label: String, value: String?) {
            if (!value.isNullOrBlank()) out[label] = value
        }

        // 通用字段与导出节点字段
        putIfPresent("sizeGrid", obj.str("sizeGrid") ?: propsObj?.str("sizeGrid"))
        putIfPresent("src", obj.str("src"))
        putIfPresent("targetPageId", obj.str("targetPageId"))
        putIfPresent("layoutType", obj.str("layoutType") ?: propsObj?.str("layoutType"))
        putIfPresent("scrollType", obj.str("scrollType") ?: propsObj?.str("scrollType"))
        putIfPresent("overflow", obj.str("overflow") ?: propsObj?.str("overflow"))

        when (nodeType.lowercase()) {
            "text", "input" -> {
                val src = propsObj ?: obj
                putIfPresent("text", src.str("text"))
                putIfPresent("fontSize", src.str("fontSize"))
                putIfPresent("color", src.str("color"))
                putIfPresent("align", src.str("align") ?: src.str("horizontalAlign"))
                putIfPresent("valign", src.str("valign") ?: src.str("verticalAlign"))
                putIfPresent("strokeColor", src.str("strokeColor"))
                putIfPresent("promptText", src.str("promptText"))
                src.boolVal("isInput")?.let { if (it) out["isInput"] = "true" }
                src.boolVal("bold")?.let { if (it) out["bold"] = "true" }
                src.boolVal("italic")?.let { if (it) out["italic"] = "true" }
            }

            "button" -> {
                val src = propsObj ?: obj
                putIfPresent("mode", src.str("mode"))
                putIfPresent("downEffect", src.str("downEffect"))
                putIfPresent("downEffectValue", src.str("downEffectValue"))
                putIfPresent("text", src.str("text"))
                putIfPresent("relatedController", src.str("relatedController"))
                putIfPresent("pageId", src.str("pageId"))
            }

            "list" -> {
                val src = propsObj ?: obj
                putIfPresent("listLayout", src.str("listLayout") ?: src.str("layout"))
                putIfPresent("lineGap", src.str("lineGap"))
                putIfPresent("columnGap", src.str("columnGap"))
                putIfPresent("selectionMode", src.str("selectionMode"))
                putIfPresent("defaultItem", src.str("defaultItem"))
                putIfPresent("childrenRenderOrder", src.str("childrenRenderOrder"))
                putIfPresent("margin", src.str("margin"))
            }

            "progressbar", "slider" -> {
                val src = propsObj ?: obj
                putIfPresent("min", src.str("min"))
                putIfPresent("max", src.str("max"))
                putIfPresent("value", src.str("value"))
                putIfPresent("titleType", src.str("titleType"))
                putIfPresent("step", src.str("step"))
            }

            "combobox" -> {
                val src = propsObj ?: obj
                putIfPresent("selectedIndex", src.str("selectedIndex"))
                putIfPresent("visibleItemCount", src.str("visibleItemCount"))
                (src["items"] as? JsonArray)?.let { out["itemsCount"] = it.size.toString() }
            }

            "spine" -> {
                val src = propsObj ?: obj
                putIfPresent("animationName", src.str("animationName"))
                putIfPresent("skinName", src.str("skinName"))
                putIfPresent("timeScale", src.str("timeScale"))
                src.boolVal("loop")?.let { out["loop"] = it.toString() }
            }

            "icon", "image" -> {
                val src = propsObj ?: obj
                putIfPresent("fill", src.str("fill"))
                putIfPresent("clip", src.str("clip"))
            }
        }
        return out
    }

    fun extractNodeRelations(
        obj: JsonObject,
        nodeId: String,
        parentId: String?,
        externalSrc: String?,
        targetPageId: String?,
        transitions: List<SandboxTransitionDef>
    ): List<SandboxRelationItem> {
        val out = mutableListOf<SandboxRelationItem>()
        if (!parentId.isNullOrBlank()) {
            out += SandboxRelationItem(
                category = SandboxRelationCategory.PARENT,
                targetId = parentId,
                targetName = parentId,
                summary = "",
                navigableNodeId = parentId
            )
        }
        if (!externalSrc.isNullOrBlank() || !targetPageId.isNullOrBlank()) {
            val targetRef = externalSrc ?: targetPageId.orEmpty()
            out += SandboxRelationItem(
                category = SandboxRelationCategory.CHILD_REF,
                targetId = targetRef,
                targetName = targetRef,
                summary = "",
                externalSrc = externalSrc
            )
        }
        transitions.forEach { trans ->
            if (nodeId in trans.targetNodeIds) {
                out += SandboxRelationItem(
                    category = SandboxRelationCategory.TRANSITION,
                    targetId = trans.name,
                    targetName = trans.name,
                    summary = "${trans.itemCount}"
                )
            }
        }
        val relArr = obj["relations"] as? JsonArray
        relArr?.forEach { relElem ->
            val relObj = relElem as? JsonObject ?: return@forEach
            val target = relObj.str("target") ?: "parent"
            val type = relObj.str("type") ?: relObj.str("relationType") ?: "relation"
            val usePercent = relObj.boolVal("usePercent")
            val suffix = if (usePercent == true) " (%)" else ""
            out += SandboxRelationItem(
                category = SandboxRelationCategory.ANCHOR_RELATION,
                targetId = target,
                targetName = target,
                summary = "$type$suffix",
                navigableNodeId = if (target != "parent") target else parentId
            )
        }
        return out
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.intVal(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.boolVal(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull
}
