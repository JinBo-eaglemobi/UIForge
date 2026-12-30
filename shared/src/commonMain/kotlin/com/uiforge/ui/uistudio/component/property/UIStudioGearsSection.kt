package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uiforge.model.controller.ControllerDef
import com.uiforge.model.font.BitmapFontIndexItem
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.ui.component.AppDropdownSelect
import com.uiforge.ui.component.AppDropdownSelectVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.DropdownInputField
import com.uiforge.ui.component.InspectorCheckboxRow
import com.uiforge.ui.component.InspectorPropRow
import com.uiforge.ui.component.InspectorSectionHeader
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

private val GEAR_TYPES = listOf(
    "gearDisplay",
    "gearXY",
    "gearSize",
    "gearLook",
    "gearColor",
    "gearText",
    "gearIcon",
    "gearFont"
)

private fun normalizeGearType(raw: String): String = when (raw.lowercase()) {
    "display", "geardisplay" -> "gearDisplay"
    "xy", "gearxy" -> "gearXY"
    "size", "gearsize" -> "gearSize"
    "look", "gearlook" -> "gearLook"
    "color", "gearcolor" -> "gearColor"
    "text", "geartext" -> "gearText"
    "icon", "gearicon" -> "gearIcon"
    "font", "gearfont" -> "gearFont"
    else -> raw
}

/**
 * UI Studio 属性面板「控制器联动 (Gears)」配置区块。
 *
 * 遵循 FairyGUI/UIFactory 控制器与图元属性联动交互范式：
 * 1. 默认展开，头部右侧支持添加联动规则；
 * 2. 每条联动规则支持绑定控制器与联动属性类型（8 种）；
 * 3. 显隐联动 (gearDisplay) 按状态页勾选；字体联动 (gearFont) 下拉选择字体；其他属性按状态页提供独立覆盖输入框。
 *
 * @param block 当前选中的图元数据对象
 * @param controllers 当前页面可用的控制器定义列表
 * @param onGearsChanged 联动规则变更回调
 * @param bitmapFonts 可用的位图字体索引列表
 * @param modifier 外部修饰符
 */
@Composable
fun UIStudioGearsSection(
    block: UIStudioBlock,
    controllers: List<ControllerDef>,
    onGearsChanged: (List<JsonObject>) -> Unit,
    bitmapFonts: List<BitmapFontIndexItem> = emptyList(),
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    var isExpanded by remember { mutableStateOf(true) }

    fun updateGear(index: Int, newObj: JsonObject) {
        val newGears = block.gears.toMutableList()
        if (index in newGears.indices) {
            newGears[index] = newObj
            onGearsChanged(newGears)
        }
    }

    fun removeGear(index: Int) {
        val newGears = block.gears.toMutableList()
        if (index in newGears.indices) {
            newGears.removeAt(index)
            onGearsChanged(newGears)
        }
    }

    val controllerNames = remember(controllers) {
        controllers.map { it.name }
    }

    val gearTypeDisplayLabel = stringResource(Res.string.gears_type_display)
    val gearTypeXyLabel = stringResource(Res.string.gears_type_xy)
    val gearTypeSizeLabel = stringResource(Res.string.gears_type_size)
    val gearTypeLookLabel = stringResource(Res.string.gears_type_look)
    val gearTypeColorLabel = stringResource(Res.string.gears_type_color)
    val gearTypeTextLabel = stringResource(Res.string.gears_type_text)
    val gearTypeIconLabel = stringResource(Res.string.gears_type_icon)
    val gearTypeFontLabel = stringResource(Res.string.gears_type_font)
    val gearTypeLabels = remember(
        gearTypeDisplayLabel,
        gearTypeXyLabel,
        gearTypeSizeLabel,
        gearTypeLookLabel,
        gearTypeColorLabel,
        gearTypeTextLabel,
        gearTypeIconLabel,
        gearTypeFontLabel
    ) {
        mapOf(
            "gearDisplay" to gearTypeDisplayLabel,
            "gearXY" to gearTypeXyLabel,
            "gearSize" to gearTypeSizeLabel,
            "gearLook" to gearTypeLookLabel,
            "gearColor" to gearTypeColorLabel,
            "gearText" to gearTypeTextLabel,
            "gearIcon" to gearTypeIconLabel,
            "gearFont" to gearTypeFontLabel
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.small)
    ) {
        // ---------------- 1. 区块折叠标题栏 ----------------
        InspectorSectionHeader(
            title = stringResource(Res.string.gears_section_title),
            isExpanded = isExpanded,
            onToggle = { isExpanded = !isExpanded },
            trailingContent = {
                val addTip = if (controllers.isEmpty()) {
                    stringResource(Res.string.gears_empty_no_controller)
                } else {
                    stringResource(Res.string.gears_add_tip)
                }
                AppIconButton(
                    imageVector = Icons.Default.Add,
                    contentDescription = addTip,
                    tooltip = addTip,
                    enabled = controllers.isNotEmpty(),
                    tier = AppIconButtonTier.MICRO,
                    variant = AppIconButtonVariant.GHOST,
                    modifier = Modifier.tip(addTip),
                    onClick = {
                        val firstCtrl = controllers.firstOrNull() ?: return@AppIconButton
                        val newGear = buildJsonObject {
                            put("type", "gearDisplay")
                            put("controller", firstCtrl.name)
                            put("pages", JsonArray(firstCtrl.pages.map { JsonPrimitive(it.index.toString()) }))
                        }
                        onGearsChanged(block.gears + newGear)
                    }
                )
            }
        )

        // ---------------- 2. 联动规则卡片列表 ----------------
        if (isExpanded) {
            if (controllers.isEmpty()) {
                Text(
                    text = stringResource(Res.string.gears_empty_no_controller),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (block.gears.isEmpty()) {
                Text(
                    text = stringResource(Res.string.gears_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                block.gears.forEachIndexed { index, gearObj ->
                    val rawCtrlName = gearObj["controller"]?.jsonPrimitive?.contentOrNull
                        ?: gearObj["controllerName"]?.jsonPrimitive?.contentOrNull
                        ?: controllerNames.firstOrNull().orEmpty()

                    val targetCtrl = controllers.find { it.name == rawCtrlName } ?: controllers.firstOrNull()
                    val ctrlName = targetCtrl?.name ?: rawCtrlName

                    val rawType = gearObj["type"]?.jsonPrimitive?.contentOrNull
                        ?: gearObj["property"]?.jsonPrimitive?.contentOrNull
                        ?: "gearDisplay"
                    val currentType = normalizeGearType(rawType)

                    val candidateControllers = remember(controllerNames, ctrlName) {
                        if (ctrlName.isNotEmpty() && ctrlName !in controllerNames) {
                            listOf(ctrlName) + controllerNames
                        } else {
                            controllerNames
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = AppShapes.small
                            )
                            .border(
                                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                                AppShapes.small
                            )
                            .padding(spacing.small),
                        verticalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                        val compactFieldTextStyle = if (spacing.isCompact) {
                            MaterialTheme.typography.bodySmall
                        } else {
                            MaterialTheme.typography.bodyMedium
                        }

                        // 第一行：控制器选择 + 删除按钮
                        InspectorPropRow(
                            label = stringResource(Res.string.gears_label_controller)
                        ) {
                            AppDropdownSelect(
                                items = candidateControllers,
                                selectedItem = ctrlName,
                                onItemSelected = { newCtrlName ->
                                    val newCtrl = controllers.find { it.name == newCtrlName }
                                    val updatedGear = buildJsonObject {
                                        gearObj.forEach { (k, v) ->
                                            if (k != "controller" && k != "controllerName") put(k, v)
                                        }
                                        put("controller", newCtrlName)
                                        if (currentType == "gearDisplay") {
                                            put(
                                                "pages",
                                                JsonArray(newCtrl?.pages?.map { JsonPrimitive(it.index.toString()) } ?: emptyList())
                                            )
                                        }
                                    }
                                    updateGear(index, updatedGear)
                                },
                                itemLabel = { it },
                                variant = AppDropdownSelectVariant.CAPSULE,
                                textStyle = compactFieldTextStyle,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(spacing.extraSmall))
                            val deleteTip = stringResource(Res.string.gears_delete_tip)
                            AppIconButton(
                                imageVector = Icons.Default.Close,
                                tooltip = deleteTip,
                                contentDescription = deleteTip,
                                tier = AppIconButtonTier.MICRO,
                                variant = AppIconButtonVariant.GHOST,
                                modifier = Modifier.tip(deleteTip),
                                onClick = { removeGear(index) }
                            )
                        }

                        // 第二行：联动属性类型选择
                        InspectorPropRow(
                            label = stringResource(Res.string.gears_label_type)
                        ) {
                            AppDropdownSelect(
                                items = GEAR_TYPES,
                                selectedItem = currentType,
                                onItemSelected = { newType ->
                                    val updatedGear = buildJsonObject {
                                        put("controller", ctrlName)
                                        put("type", newType)
                                        if (newType == "gearDisplay") {
                                            put(
                                                "pages",
                                                JsonArray(targetCtrl?.pages?.map { JsonPrimitive(it.index.toString()) } ?: emptyList())
                                            )
                                        } else if (newType == "gearFont") {
                                            put("pages", buildJsonObject {})
                                        } else {
                                            put("values", buildJsonObject {})
                                        }
                                    }
                                    updateGear(index, updatedGear)
                                },
                                itemLabel = { type -> gearTypeLabels[type] ?: type },
                                variant = AppDropdownSelectVariant.CAPSULE,
                                textStyle = compactFieldTextStyle,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        // 值配置区
                        if (targetCtrl != null && targetCtrl.pages.isNotEmpty()) {
                            if (currentType == "gearDisplay") {
                                val activePages = (gearObj["pages"] as? JsonArray)
                                    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                                    ?.toSet()
                                    ?: emptySet()

                                Text(
                                    text = stringResource(Res.string.gears_label_pages),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                targetCtrl.pages.forEach { p ->
                                    val isChecked = p.index.toString() in activePages || p.name in activePages
                                    InspectorCheckboxRow(
                                        label = "[${p.index}] ${p.name}",
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            val newPages = if (checked) {
                                                activePages + p.index.toString()
                                            } else {
                                                activePages.filterNot { it == p.index.toString() || it == p.name }.toSet()
                                            }
                                            val updatedGear = buildJsonObject {
                                                gearObj.forEach { (k, v) ->
                                                    if (k != "pages") put(k, v)
                                                }
                                                put("type", "gearDisplay")
                                                put("controller", ctrlName)
                                                put("pages", JsonArray(newPages.map { JsonPrimitive(it) }))
                                            }
                                            updateGear(index, updatedGear)
                                        }
                                    )
                                }
                            } else if (currentType == "gearFont") {
                                val defaultFontOptionLabel = stringResource(Res.string.bitmap_font_default_option)
                                val pagesObj = (gearObj["pages"] as? JsonObject) ?: (gearObj["values"] as? JsonObject)
                                val fontOptions = remember(bitmapFonts) {
                                    listOf("") + bitmapFonts.map { it.id }
                                }
                                targetCtrl.pages.forEach { p ->
                                    val curFontId = pagesObj?.get(p.index.toString())?.jsonPrimitive?.contentOrNull
                                        ?: pagesObj?.get(p.name)?.jsonPrimitive?.contentOrNull
                                        ?: ""
                                    val candidateFontOptions = remember(fontOptions, curFontId) {
                                        if (curFontId.isNotEmpty() && curFontId !in fontOptions) {
                                            fontOptions + curFontId
                                        } else {
                                            fontOptions
                                        }
                                    }
                                    val selectedFontLabel = if (curFontId.isEmpty()) {
                                        defaultFontOptionLabel
                                    } else {
                                        bitmapFonts.find { it.id == curFontId }?.name?.ifBlank { curFontId } ?: curFontId
                                    }
                                    InspectorPropRow(
                                        label = "[${p.index}] ${p.name}"
                                    ) {
                                        DropdownInputField(
                                            value = selectedFontLabel,
                                            onValueChange = {},
                                            items = candidateFontOptions,
                                            onItemSelected = { selectedFontId ->
                                                val newPagesMap = pagesObj?.toMutableMap() ?: mutableMapOf()
                                                if (selectedFontId.isEmpty()) {
                                                    newPagesMap.remove(p.index.toString())
                                                    newPagesMap.remove(p.name)
                                                } else {
                                                    newPagesMap[p.index.toString()] = JsonPrimitive(selectedFontId)
                                                }
                                                val updatedGear = buildJsonObject {
                                                    gearObj.forEach { (k, v) ->
                                                        if (k != "pages" && k != "values") put(k, v)
                                                    }
                                                    put("type", "gearFont")
                                                    put("controller", ctrlName)
                                                    put("pages", JsonObject(newPagesMap))
                                                }
                                                updateGear(index, updatedGear)
                                            },
                                            itemLabel = { id ->
                                                if (id.isEmpty()) {
                                                    defaultFontOptionLabel
                                                } else {
                                                    bitmapFonts.find { it.id == id }?.name?.ifBlank { id } ?: id
                                                }
                                            },
                                            isSelected = { it == curFontId },
                                            readOnly = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            } else {
                                val valuesObj = gearObj["values"] as? JsonObject
                                targetCtrl.pages.forEach { p ->
                                    val curVal = valuesObj?.get(p.index.toString())?.jsonPrimitive?.contentOrNull
                                        ?: valuesObj?.get(p.name)?.jsonPrimitive?.contentOrNull
                                        ?: ""
                                    InspectorPropRow(
                                        label = "[${p.index}] ${p.name}"
                                    ) {
                                        SelectAllOutlinedTextField(
                                            value = curVal,
                                            onValueChange = { newVal ->
                                                val trimmed = newVal.trim()
                                                val newValuesMap = valuesObj?.toMutableMap() ?: mutableMapOf()
                                                if (trimmed.isEmpty()) {
                                                    newValuesMap.remove(p.index.toString())
                                                    newValuesMap.remove(p.name)
                                                } else {
                                                    newValuesMap[p.index.toString()] = JsonPrimitive(trimmed)
                                                }
                                                val updatedGear = buildJsonObject {
                                                    gearObj.forEach { (k, v) ->
                                                        if (k != "values") put(k, v)
                                                    }
                                                    put("type", currentType)
                                                    put("controller", ctrlName)
                                                    put("values", JsonObject(newValuesMap))
                                                }
                                                updateGear(index, updatedGear)
                                            },
                                            placeholder = {
                                                Text(
                                                    text = stringResource(Res.string.gears_value_placeholder),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                )
                                            },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
