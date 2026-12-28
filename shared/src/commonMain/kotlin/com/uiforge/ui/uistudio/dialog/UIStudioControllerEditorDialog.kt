package com.uiforge.ui.uistudio.dialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppDropdownSelect
import com.uiforge.ui.component.AppDropdownSelectVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.DropdownInputField
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.component.dialog.AppDialogHeader
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import com.uiforge.ui.component.tip
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

private data class ControllerPageItem(
    val id: String,
    val name: String,
    val note: String = "",
    val originalPrimitive: Boolean = true
)

private fun parsePages(rawPages: JsonArray): List<ControllerPageItem> {
    return rawPages.mapIndexed { idx, elem ->
        when (elem) {
            is JsonPrimitive -> {
                val raw = elem.contentOrNull ?: idx.toString()
                val commaIdx = raw.indexOf(',')
                if (commaIdx >= 0) {
                    val id = raw.substring(0, commaIdx)
                    val name = raw.substring(commaIdx + 1)
                    ControllerPageItem(id = id.ifBlank { idx.toString() }, name = name, note = "", originalPrimitive = true)
                } else {
                    ControllerPageItem(id = raw.ifBlank { idx.toString() }, name = raw, note = "", originalPrimitive = true)
                }
            }
            is JsonObject -> {
                val id = elem["id"]?.jsonPrimitive?.contentOrNull ?: idx.toString()
                val name = elem["name"]?.jsonPrimitive?.contentOrNull ?: id
                val note = elem["note"]?.jsonPrimitive?.contentOrNull ?: ""
                ControllerPageItem(id = id, name = name, note = note, originalPrimitive = false)
            }
            else -> ControllerPageItem(id = idx.toString(), name = idx.toString(), note = "", originalPrimitive = true)
        }
    }
}

/**
 * FairyGUI 规范控制器编辑弹窗。
 *
 * 遵循单文件单具名 Composable 原则，提供完整的控制器配置、页面与动作管理。
 */
@Composable
fun UIStudioControllerEditorDialog(
    controller: JsonObject,
    canPaste: Boolean,
    onCopy: (JsonObject) -> Unit,
    onPaste: () -> JsonObject?,
    onSave: (oldName: String, updated: JsonObject) -> Boolean,
    onDelete: (controllerName: String) -> Unit,
    onDismiss: () -> Unit
) {
    val spacing = LocalAppSpacing.current
    val initialName = remember(controller) { controller["name"]?.jsonPrimitive?.contentOrNull ?: "" }

    var nameInput by remember(controller) { mutableStateOf(initialName) }
    var aliasInput by remember(controller) {
        mutableStateOf(controller["alias"]?.jsonPrimitive?.contentOrNull ?: "")
    }
    var homePageType by remember(controller) {
        mutableStateOf(controller["homePageType"]?.jsonPrimitive?.contentOrNull ?: "0")
    }
    var homePage by remember(controller) {
        mutableStateOf(controller["homePage"]?.jsonPrimitive?.contentOrNull ?: "0")
    }
    var exported by remember(controller) {
        mutableStateOf(controller["exported"]?.jsonPrimitive?.booleanOrNull ?: false)
    }
    var autoRadioGroupDepth by remember(controller) {
        mutableStateOf(controller["autoRadioGroupDepth"]?.jsonPrimitive?.booleanOrNull ?: false)
    }

    var pages by remember(controller) {
        val rawPages = controller["pages"] as? JsonArray ?: (controller["pages"] as? List<*>)?.let { JsonArray(it.mapNotNull { item -> item as? kotlinx.serialization.json.JsonElement }) } ?: JsonArray(emptyList())
        mutableStateOf(parsePages(rawPages))
    }
    var selectedPageIndex by remember(controller) {
        mutableStateOf(-1)
    }

    var actions by remember(controller) {
        val rawActions = controller["actions"] as? JsonArray ?: (controller["actions"] as? List<*>)?.let { JsonArray(it.mapNotNull { item -> item as? kotlinx.serialization.json.JsonElement }) } ?: JsonArray(emptyList())
        mutableStateOf(rawActions.filterIsInstance<JsonObject>())
    }
    var selectedActionIndex by remember(controller) {
        mutableStateOf(-1)
    }

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var isNameError by remember { mutableStateOf(false) }

    fun buildCurrentSnapshot(): JsonObject {
        val updatedMap = controller.toMutableMap()
        updatedMap["name"] = JsonPrimitive(nameInput.trim())
        if (aliasInput.isNotBlank()) {
            updatedMap["alias"] = JsonPrimitive(aliasInput.trim())
        } else {
            updatedMap.remove("alias")
        }
        updatedMap["homePageType"] = JsonPrimitive(homePageType)
        if (homePageType == "1") {
            updatedMap["homePage"] = JsonPrimitive(homePage)
        } else {
            updatedMap.remove("homePage")
        }
        updatedMap["exported"] = JsonPrimitive(exported)
        updatedMap["autoRadioGroupDepth"] = JsonPrimitive(autoRadioGroupDepth)

        val pagesArray = buildJsonArray {
            pages.forEachIndexed { idx, p ->
                if (p.note.isNotBlank() || !p.originalPrimitive) {
                    add(buildJsonObject {
                        put("id", p.id.ifBlank { idx.toString() })
                        put("name", p.name)
                        if (p.note.isNotBlank()) {
                            put("note", p.note)
                        }
                    })
                } else {
                    val id = p.id.ifBlank { idx.toString() }
                    if (p.name == id) {
                        add(JsonPrimitive(id))
                    } else {
                        add(JsonPrimitive("$id,${p.name}"))
                    }
                }
            }
        }
        updatedMap["pages"] = pagesArray
        updatedMap["actions"] = JsonArray(actions)

        val origSelectedIndex = controller["selectedIndex"]?.jsonPrimitive?.intOrNull ?: 0
        val clampedSelectedIndex = if (pages.isEmpty()) 0 else origSelectedIndex.coerceIn(0, pages.size - 1)
        updatedMap["selectedIndex"] = JsonPrimitive(clampedSelectedIndex)

        return JsonObject(updatedMap)
    }

    val doSave = {
        val trimmed = nameInput.trim()
        if (trimmed.isEmpty()) {
            isNameError = true
        } else {
            val updated = buildCurrentSnapshot()
            if (onSave(initialName, updated)) {
                onDismiss()
            }
        }
    }

    val doPaste = {
        val pasted = onPaste()
        if (pasted != null) {
            aliasInput = pasted["alias"]?.jsonPrimitive?.contentOrNull ?: ""
            homePageType = pasted["homePageType"]?.jsonPrimitive?.contentOrNull ?: "0"
            homePage = pasted["homePage"]?.jsonPrimitive?.contentOrNull ?: "0"
            exported = pasted["exported"]?.jsonPrimitive?.booleanOrNull ?: false
            autoRadioGroupDepth = pasted["autoRadioGroupDepth"]?.jsonPrimitive?.booleanOrNull ?: false
            val pastedPages = pasted["pages"] as? JsonArray ?: (pasted["pages"] as? List<*>)?.let { JsonArray(it.mapNotNull { item -> item as? kotlinx.serialization.json.JsonElement }) } ?: JsonArray(emptyList())
            pages = parsePages(pastedPages)
            selectedPageIndex = 0.coerceAtMost((pages.size - 1).coerceAtLeast(0))
            val pastedActions = pasted["actions"] as? JsonArray ?: (pasted["actions"] as? List<*>)?.let { JsonArray(it.mapNotNull { item -> item as? kotlinx.serialization.json.JsonElement }) } ?: JsonArray(emptyList())
            actions = pastedActions.filterIsInstance<JsonObject>()
            selectedActionIndex = -1
        }
    }

    val dialogState = rememberDraggableDialogState(
        resizable = true,
        cacheKey = "controller_editor_dialog",
        minWidth = 600.dp,
        minHeight = 400.dp,
        initialWidth = spacing.dialogMediumWidth,
        initialHeight = 676.dp
    )

    AppDraggableDialog(
        onDismissRequest = onDismiss,
        state = dialogState
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 16.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // 1. 顶部标题栏
                AppDialogHeader(
                    title = stringResource(Res.string.uistudio_ctrl_editor_title),
                    state = dialogState,
                    onClose = onDismiss
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = spacing.medium)
                        .padding(bottom = spacing.medium),
                    verticalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    // 2. 配置第 1 行
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                    // 名称（使用项目统一 DropdownInputField：可自由输入 + 预设下拉，菜单贴边展开不遮挡输入框）
                    Text(
                        text = stringResource(Res.string.uistudio_ctrl_editor_name),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val presetNames = remember { listOf("button", "grayed", "checked", "expanded", "leaf") }
                    DropdownInputField(
                        value = nameInput,
                        onValueChange = {
                            nameInput = it
                            if (isNameError && it.isNotBlank()) isNameError = false
                        },
                        items = presetNames,
                        onItemSelected = { preset ->
                            nameInput = preset
                            isNameError = false
                        },
                        itemLabel = { it },
                        isSelected = { it == nameInput },
                        showClearButton = false,
                        compactCell = true,
                        matchAnchorWidth = true,
                        modifier = Modifier.width(124.dp),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                    )

                    Spacer(modifier = Modifier.width(spacing.extraSmall))

                    // 备注名
                    Text(
                        text = stringResource(Res.string.uistudio_ctrl_editor_alias),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    SelectAllOutlinedTextField(
                        value = aliasInput,
                        onValueChange = { aliasInput = it },
                        modifier = Modifier.width(104.dp).height(32.dp),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                    )

                    Spacer(modifier = Modifier.width(spacing.extraSmall))

                    // 首页（使用项目统一 AppDropdownSelect）
                    Text(
                        text = stringResource(Res.string.uistudio_ctrl_editor_home_page),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val homePageOptions = listOf(
                        "0" to stringResource(Res.string.uistudio_ctrl_editor_home_first),
                        "1" to stringResource(Res.string.uistudio_ctrl_editor_home_specific),
                        "2" to stringResource(Res.string.uistudio_ctrl_editor_home_branch),
                        "3" to stringResource(Res.string.uistudio_ctrl_editor_home_variable)
                    )
                    val selectedHomeOption = homePageOptions.find { it.first == homePageType } ?: homePageOptions.first()
                    AppDropdownSelect(
                        items = homePageOptions,
                        selectedItem = selectedHomeOption,
                        onItemSelected = { (typeKey, _) -> homePageType = typeKey },
                        itemLabel = { it.second },
                        variant = AppDropdownSelectVariant.COMPACT_CELL,
                        matchAnchorWidth = false,
                        modifier = Modifier.width(104.dp)
                    )

                    if (homePageType == "1") {
                        val pageOptions = pages.mapIndexed { pIdx, page -> pIdx to page }
                        val selectedPageOption = pageOptions.find { (pIdx, page) ->
                            homePage == pIdx.toString() || homePage == page.id
                        } ?: pageOptions.firstOrNull()
                        AppDropdownSelect(
                            items = pageOptions,
                            selectedItem = selectedPageOption,
                            onItemSelected = { (pIdx, _) -> homePage = pIdx.toString() },
                            itemLabel = { (pIdx, page) -> "$pIdx: ${page.name}" },
                            variant = AppDropdownSelectVariant.COMPACT_CELL,
                            matchAnchorWidth = false,
                            modifier = Modifier.width(110.dp)
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    // 复制与粘贴
                    AppButton(
                        onClick = { onCopy(buildCurrentSnapshot()) },
                        text = stringResource(Res.string.uistudio_ctrl_editor_copy),
                        variant = AppButtonVariant.OUTLINED,
                        tier = AppButtonTier.COMPACT
                    )
                    AppButton(
                        onClick = doPaste,
                        text = stringResource(Res.string.uistudio_ctrl_editor_paste),
                        variant = AppButtonVariant.OUTLINED,
                        tier = AppButtonTier.COMPACT,
                        enabled = canPaste
                    )
                }

                // 3. 配置第 2 行
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.medium)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .tip(stringResource(Res.string.uistudio_ctrl_editor_exported_tip))
                            .clip(AppShapes.extraSmall)
                            .clickable { exported = !exported }
                            .padding(end = spacing.small)
                    ) {
                        Checkbox(
                            checked = exported,
                            onCheckedChange = { exported = it }
                        )
                        Text(
                            text = stringResource(Res.string.uistudio_ctrl_editor_exported),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .tip(stringResource(Res.string.uistudio_ctrl_editor_auto_radio_tip))
                            .clip(AppShapes.extraSmall)
                            .clickable { autoRadioGroupDepth = !autoRadioGroupDepth }
                            .padding(end = spacing.small)
                    ) {
                        Checkbox(
                            checked = autoRadioGroupDepth,
                            onCheckedChange = { autoRadioGroupDepth = it }
                        )
                        Text(
                            text = stringResource(Res.string.uistudio_ctrl_editor_auto_radio),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    AppButton(
                        onClick = { showDeleteConfirm = true },
                        text = stringResource(Res.string.uistudio_ctrl_editor_delete),
                        variant = AppButtonVariant.DESTRUCTIVE_OUTLINED,
                        tier = AppButtonTier.COMPACT
                    )
                }

                // 4. 中部左右分栏
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    // 左栏（页面）
                    Column(
                        modifier = Modifier
                            .weight(0.46f)
                            .fillMaxHeight()
                            .clip(AppShapes.small)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, AppShapes.small)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    ) {
                        // 工具栏
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = spacing.small, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(Res.string.uistudio_ctrl_editor_pages),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.weight(1f))
                            AppIconButton(
                                onClick = {
                                    val newIdx = pages.size
                                    pages = pages + ControllerPageItem(id = "$newIdx", name = "p$newIdx")
                                    selectedPageIndex = pages.lastIndex
                                },
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(Res.string.uistudio_ctrl_editor_add_tip),
                                tooltip = stringResource(Res.string.uistudio_ctrl_editor_add_tip),
                                tier = AppIconButtonTier.MICRO,
                                variant = AppIconButtonVariant.GHOST
                            )
                            AppIconButton(
                                onClick = {
                                    if (pages.isNotEmpty() && selectedPageIndex in pages.indices) {
                                        val m = pages.toMutableList()
                                        m.removeAt(selectedPageIndex)
                                        pages = m
                                        selectedPageIndex = selectedPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                                    }
                                },
                                enabled = pages.isNotEmpty() && selectedPageIndex in pages.indices,
                                imageVector = Icons.Default.Remove,
                                contentDescription = stringResource(Res.string.uistudio_ctrl_editor_remove_tip),
                                tooltip = stringResource(Res.string.uistudio_ctrl_editor_remove_tip),
                                tier = AppIconButtonTier.MICRO,
                                variant = AppIconButtonVariant.GHOST
                            )
                            AppIconButton(
                                onClick = {
                                    if (selectedPageIndex > 0 && selectedPageIndex < pages.size) {
                                        val m = pages.toMutableList()
                                        val temp = m[selectedPageIndex]
                                        m[selectedPageIndex] = m[selectedPageIndex - 1]
                                        m[selectedPageIndex - 1] = temp
                                        pages = m
                                        selectedPageIndex--
                                    }
                                },
                                enabled = selectedPageIndex > 0 && selectedPageIndex < pages.size,
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = stringResource(Res.string.uistudio_ctrl_editor_move_up_tip),
                                tooltip = stringResource(Res.string.uistudio_ctrl_editor_move_up_tip),
                                tier = AppIconButtonTier.MICRO,
                                variant = AppIconButtonVariant.GHOST
                            )
                            AppIconButton(
                                onClick = {
                                    if (selectedPageIndex >= 0 && selectedPageIndex < pages.lastIndex) {
                                        val m = pages.toMutableList()
                                        val temp = m[selectedPageIndex]
                                        m[selectedPageIndex] = m[selectedPageIndex + 1]
                                        m[selectedPageIndex + 1] = temp
                                        pages = m
                                        selectedPageIndex++
                                    }
                                },
                                enabled = selectedPageIndex >= 0 && selectedPageIndex < pages.lastIndex,
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = stringResource(Res.string.uistudio_ctrl_editor_move_down_tip),
                                tooltip = stringResource(Res.string.uistudio_ctrl_editor_move_down_tip),
                                tier = AppIconButtonTier.MICRO,
                                variant = AppIconButtonVariant.GHOST
                            )
                        }

                        // 表头
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(horizontal = spacing.extraSmall, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(Res.string.uistudio_ctrl_editor_col_index),
                                modifier = Modifier.width(44.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(Res.string.uistudio_ctrl_editor_col_name),
                                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(Res.string.uistudio_ctrl_editor_col_note),
                                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        HorizontalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )

                        // 列表（点击空白区域取消选中）
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { selectedPageIndex = -1 },
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            itemsIndexed(pages) { index, page ->
                                val isSelected = index == selectedPageIndex
                                val rowBg = if (isSelected) {
                                    MaterialTheme.colorScheme.selectedBackground
                                } else {
                                    Color.Transparent
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(rowBg)
                                        .then(
                                            if (isSelected) {
                                                Modifier.border(1.dp, MaterialTheme.colorScheme.selectedBorder, AppShapes.extraSmall)
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .clickable { selectedPageIndex = index }
                                        .padding(vertical = 2.dp, horizontal = spacing.extraSmall),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "$index",
                                        modifier = Modifier.width(44.dp),
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal),
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    Box(modifier = Modifier.weight(1f).padding(horizontal = 2.dp)) {
                                        var isNameFocused by remember { mutableStateOf(false) }
                                        BasicTextField(
                                            value = page.name,
                                            onValueChange = { newName ->
                                                pages = pages.toMutableList().also {
                                                    it[index] = page.copy(name = newName)
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(26.dp)
                                                .onFocusChanged { isNameFocused = it.isFocused },
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            ),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                            decorationBox = { innerTextField ->
                                                Box(
                                                    modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                                                    contentAlignment = Alignment.CenterStart
                                                ) {
                                                    innerTextField()
                                                    if (isNameFocused) {
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .height(1.dp)
                                                                .align(Alignment.BottomCenter)
                                                                .background(MaterialTheme.colorScheme.primary)
                                                        )
                                                    }
                                                }
                                            }
                                        )
                                    }
                                    Box(modifier = Modifier.weight(1f).padding(horizontal = 2.dp)) {
                                        var isNoteFocused by remember { mutableStateOf(false) }
                                        BasicTextField(
                                            value = page.note,
                                            onValueChange = { newNote ->
                                                pages = pages.toMutableList().also {
                                                    it[index] = page.copy(note = newNote)
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(26.dp)
                                                .onFocusChanged { isNoteFocused = it.isFocused },
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            ),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                            decorationBox = { innerTextField ->
                                                Box(
                                                    modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                                                    contentAlignment = Alignment.CenterStart
                                                ) {
                                                    innerTextField()
                                                    if (isNoteFocused) {
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .height(1.dp)
                                                                .align(Alignment.BottomCenter)
                                                                .background(MaterialTheme.colorScheme.primary)
                                                        )
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 右栏（动作）
                    Column(
                        modifier = Modifier
                            .weight(0.54f)
                            .fillMaxHeight()
                            .clip(AppShapes.small)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, AppShapes.small)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    ) {
                        // 工具栏
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = spacing.small, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(Res.string.uistudio_ctrl_editor_actions),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.weight(1f))
                            AppIconButton(
                                onClick = {
                                    val newAction = buildJsonObject {
                                        put("type", "change_page")
                                    }
                                    actions = actions + newAction
                                    selectedActionIndex = actions.lastIndex
                                },
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(Res.string.uistudio_ctrl_editor_add_tip),
                                tooltip = stringResource(Res.string.uistudio_ctrl_editor_add_tip),
                                tier = AppIconButtonTier.MICRO,
                                variant = AppIconButtonVariant.GHOST
                            )
                            AppIconButton(
                                onClick = {
                                    if (actions.isNotEmpty() && selectedActionIndex in actions.indices) {
                                        val m = actions.toMutableList()
                                        m.removeAt(selectedActionIndex)
                                        actions = m
                                        selectedActionIndex = selectedActionIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                                        if (actions.isEmpty()) selectedActionIndex = -1
                                    }
                                },
                                enabled = actions.isNotEmpty() && selectedActionIndex in actions.indices,
                                imageVector = Icons.Default.Remove,
                                contentDescription = stringResource(Res.string.uistudio_ctrl_editor_remove_tip),
                                tooltip = stringResource(Res.string.uistudio_ctrl_editor_remove_tip),
                                tier = AppIconButtonTier.MICRO,
                                variant = AppIconButtonVariant.GHOST
                            )
                        }

                        HorizontalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )

                        if (actions.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                // 空动作留白简洁展示
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                itemsIndexed(actions) { index, action ->
                                    val isSelected = index == selectedActionIndex
                                    val rowBg = if (isSelected) {
                                        MaterialTheme.colorScheme.selectedBackground
                                    } else {
                                        Color.Transparent
                                    }
                                    val actionType = action["type"]?.jsonPrimitive?.contentOrNull ?: "action"
                                    val fromPage = action["fromPage"]?.jsonPrimitive?.contentOrNull
                                        ?: action["from"]?.jsonPrimitive?.contentOrNull
                                    val toPage = action["toPage"]?.jsonPrimitive?.contentOrNull
                                        ?: action["to"]?.jsonPrimitive?.contentOrNull
                                    val transition = action["transition"]?.jsonPrimitive?.contentOrNull
                                        ?: action["transitionName"]?.jsonPrimitive?.contentOrNull

                                    val summary = buildString {
                                        append("[$actionType]")
                                        if (fromPage != null || toPage != null) {
                                            append(" ")
                                            if (fromPage != null) append("$fromPage -> ")
                                            if (toPage != null) append(toPage)
                                        }
                                        if (transition != null) {
                                            append(" ($transition)")
                                        }
                                        if (fromPage == null && toPage == null && transition == null && action.size > 1) {
                                            val extra = action.filterKeys { it != "type" }.entries.joinToString { "${it.key}=${it.value}" }
                                            append(" $extra")
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(rowBg)
                                            .then(
                                                if (isSelected) {
                                                    Modifier.border(1.dp, MaterialTheme.colorScheme.selectedBorder, AppShapes.extraSmall)
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .clickable { selectedActionIndex = index }
                                            .padding(vertical = 6.dp, horizontal = spacing.small),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${index + 1}. $summary",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 5. 底部按钮栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = spacing.small),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppButton(
                        onClick = doSave,
                        text = stringResource(Res.string.uistudio_ctrl_editor_save),
                        variant = AppButtonVariant.PRIMARY,
                        tier = AppButtonTier.STANDARD
                    )
                    Spacer(modifier = Modifier.width(spacing.medium))
                    AppButton(
                        onClick = onDismiss,
                        text = stringResource(Res.string.uistudio_ctrl_editor_cancel),
                        variant = AppButtonVariant.OUTLINED,
                        tier = AppButtonTier.STANDARD
                    )
                }
            }
        }
    }
}

    if (showDeleteConfirm) {
        AppConfirmDialog(
            title = stringResource(Res.string.uistudio_ctrl_editor_delete),
            message = stringResource(Res.string.uistudio_ctrl_editor_delete_confirm, initialName),
            confirmText = stringResource(Res.string.uistudio_ctrl_editor_delete),
            isDestructive = true,
            onConfirm = {
                showDeleteConfirm = false
                onDelete(initialName)
                onDismiss()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}
