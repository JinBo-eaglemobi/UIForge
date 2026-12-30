package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uiforge.model.ui.BlockProperties
import com.uiforge.ui.uistudio.model.UIAssetItem
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.DropdownInputField
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.component.dialog.AppDialogHeader
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.list_data_clear_on_export
import uiforge.composeapp.generated.resources.list_data_clear_on_export_tip
import uiforge.composeapp.generated.resources.list_data_col_icon
import uiforge.composeapp.generated.resources.list_data_col_name
import uiforge.composeapp.generated.resources.list_data_col_selected_icon
import uiforge.composeapp.generated.resources.list_data_col_selected_title
import uiforge.composeapp.generated.resources.list_data_col_title
import uiforge.composeapp.generated.resources.list_data_col_url

/**
 * 列表数据编辑器 (ListDataEditorDialog) - 单表全功能编辑 + 自适应可拖拽弹窗
 *
 * 核心特性：
 * 1. 采用项目中成熟的 AppDraggableDialog，全屏 BoxWithConstraints 动态自适应屏幕宽高（默认占 88% 宽度与 82% 高度）；
 * 2. 彻底取消右侧重复列检查器，所有字段（资源、名称、标题、选中标题、图标、选中图标）全部在主数据列表中单表内联编辑；
 * 3. 单元格采用「可敲键盘手动输入 + 可下拉点选」复合输入框，并支持从左侧视图树/素材库拖拽切片或页面到对应单元格自动填入；
 * 4. 具备「保存」（提交并关闭）、「应用」（实时应用不关闭窗口）与「取消」（丢弃修改关闭）完整操作流水线。
 */
@Composable
fun ListDataEditorDialog(
    initialItems: List<BlockProperties.ListItemData>,
    initialClearDataOnExport: Boolean = false,
    defaultItem: String,
    availablePages: List<String>,
    availableAssetPaths: List<String>,
    assetItems: List<UIAssetItem> = emptyList(),
    draggedPageId: String? = null,
    draggedAssetHash: String? = null,
    dragCursorPosition: Offset? = null,
    onConfirm: (List<BlockProperties.ListItemData>, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val spacing = LocalAppSpacing.current
    val items = remember { mutableStateListOf<BlockProperties.ListItemData>().apply { addAll(initialItems) } }
    var clearDataOnExport by remember { mutableStateOf(initialClearDataOnExport) }
    var selectedRowIndex by remember { mutableStateOf(if (initialItems.isNotEmpty()) 0 else -1) }
    val listState = rememberLazyListState()
    val draggableState = rememberDraggableDialogState()

    val horizontalScrollState = rememberScrollState()

    val hashToPath = remember(assetItems) {
        assetItems.filter { it.hash.isNotBlank() && it.relativePath.isNotBlank() }
            .associate { it.hash to it.relativePath }
    }
    val pathToHash = remember(assetItems) {
        buildMap<String, String> {
            assetItems.forEach { asset ->
                if (asset.hash.isNotBlank() && asset.relativePath.isNotBlank()) {
                    val normalized = normalizeAssetPath(asset.relativePath)
                    put(normalized, asset.hash)
                    val assetsMarker = "/assets/"
                    val idx = normalized.indexOf(assetsMarker)
                    if (idx >= 0) {
                        put(normalized.substring(idx + 1), asset.hash)
                    }
                }
            }
        }
    }
    val effectiveAssetPaths = remember(assetItems, availableAssetPaths) {
        if (assetItems.isNotEmpty()) {
            assetItems.mapNotNull { it.relativePath.takeIf { p -> p.isNotBlank() } }
        } else {
            availableAssetPaths
        }
    }

    fun resolveAssetRef(rawInput: String): Triple<String, String, Boolean> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return Triple("", "", false)

        val pathByHash = hashToPath[trimmed]
        if (pathByHash != null) {
            return Triple(trimmed, extractFileName(pathByHash), false)
        }

        val normalized = normalizeAssetPath(trimmed)
        val hashByPath = pathToHash[normalized]
        if (hashByPath != null) {
            val canonicalPath = hashToPath[hashByPath] ?: trimmed
            return Triple(hashByPath, extractFileName(canonicalPath), false)
        }

        return Triple(trimmed, trimmed, true)
    }

    fun resolveFullPath(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        hashToPath[trimmed]?.let { return it }
        val normalized = normalizeAssetPath(trimmed)
        val hashByPath = pathToHash[normalized] ?: return null
        return hashToPath[hashByPath]
    }

    fun normalizeItemsForSave(): List<BlockProperties.ListItemData> {
        return items.map { row ->
            val iconResolved = if (row.icon.isBlank()) "" else resolveAssetRef(row.icon).first
            val selectedIconResolved = if (row.selectedIcon.isBlank()) "" else resolveAssetRef(row.selectedIcon).first
            row.copy(icon = iconResolved, selectedIcon = selectedIconResolved)
        }
    }

    // 自动修正选中行边界
    LaunchedEffect(items.size) {
        if (items.isEmpty()) {
            selectedRowIndex = -1
        } else if (selectedRowIndex !in items.indices) {
            selectedRowIndex = items.lastIndex
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // 全局集中挂载在 UIStudioDialogHost 后，拥有整屏视口；
        // 按照 70% 视口宽度占比呈现，高度占 85%，兼顾视觉紧凑与工作区背景透视
        val targetWidth = (maxWidth * 0.70f).coerceAtLeast(860.dp)
        val targetHeight = (maxHeight * 0.85f).coerceIn(520.dp, 960.dp)

        AppDraggableDialog(
            onDismissRequest = onDismiss,
            state = draggableState,
            showScrim = false
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                modifier = Modifier.size(targetWidth, targetHeight)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // 1. 顶部标题栏 + 拖拽抓手 + 工具栏
                    AppDialogHeader(
                        title = "编辑列表数据",
                        state = draggableState,
                        onClose = onDismiss,
                        leftActions = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppIconButton(
                                    onClick = {
                                        val newItem = BlockProperties.ListItemData(
                                            url = defaultItem.ifBlank { availablePages.firstOrNull().orEmpty() },
                                            name = "item_${items.size + 1}"
                                        )
                                        items.add(newItem)
                                        selectedRowIndex = items.lastIndex
                                    },
                                    imageVector = Icons.Default.Add,
                                    tooltip = "添加项",
                                    tier = AppIconButtonTier.STANDARD,
                                    variant = AppIconButtonVariant.GHOST
                                )
                                AppIconButton(
                                    onClick = {
                                        val baseCount = items.size
                                        val fillUrl = defaultItem.ifBlank { availablePages.firstOrNull().orEmpty() }
                                        for (i in 1..5) {
                                            items.add(BlockProperties.ListItemData(url = fillUrl, name = "item_${baseCount + i}"))
                                        }
                                        selectedRowIndex = items.lastIndex
                                    },
                                    imageVector = Icons.Default.PlaylistAdd,
                                    tooltip = "添加多项",
                                    tier = AppIconButtonTier.STANDARD,
                                    variant = AppIconButtonVariant.GHOST
                                )
                                AppIconButton(
                                    onClick = {
                                        if (selectedRowIndex in items.indices) {
                                            val removedIdx = selectedRowIndex
                                            items.removeAt(removedIdx)
                                            selectedRowIndex = if (items.isEmpty()) -1 else (removedIdx - 1).coerceAtLeast(0)
                                        }
                                    },
                                    imageVector = Icons.Default.Delete,
                                    tooltip = "删除",
                                    enabled = selectedRowIndex in items.indices,
                                    tier = AppIconButtonTier.STANDARD,
                                    variant = AppIconButtonVariant.GHOST
                                )
                                AppIconButton(
                                    onClick = {
                                        val idx = selectedRowIndex
                                        if (idx > 0) {
                                            val item = items.removeAt(idx)
                                            items.add(idx - 1, item)
                                            selectedRowIndex = idx - 1
                                        }
                                    },
                                    imageVector = Icons.Default.KeyboardArrowUp,
                                    tooltip = "上移",
                                    enabled = selectedRowIndex > 0 && items.isNotEmpty(),
                                    tier = AppIconButtonTier.STANDARD,
                                    variant = AppIconButtonVariant.GHOST
                                )
                                AppIconButton(
                                    onClick = {
                                        val idx = selectedRowIndex
                                        if (idx >= 0 && idx < items.lastIndex) {
                                            val item = items.removeAt(idx)
                                            items.add(idx + 1, item)
                                            selectedRowIndex = idx + 1
                                        }
                                    },
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    tooltip = "下移",
                                    enabled = selectedRowIndex >= 0 && selectedRowIndex < items.lastIndex,
                                    tier = AppIconButtonTier.STANDARD,
                                    variant = AppIconButtonVariant.GHOST
                                )
                                AppIconButton(
                                    onClick = {
                                        items.clear()
                                        selectedRowIndex = -1
                                    },
                                    imageVector = Icons.Default.Clear,
                                    tooltip = "清空全部",
                                    enabled = items.isNotEmpty(),
                                    tier = AppIconButtonTier.STANDARD,
                                    variant = AppIconButtonVariant.GHOST
                                )
                            }
                        }
                    )

                    // 2. 表头与数据表格（自适应撑满父级宽度；当窗口过小时通过 horizontalScroll 安全横向滚动）
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = spacing.medium, vertical = spacing.small)
                    ) {
                        val minTableWidth = 1140.dp
                        val actualTableWidth = maxOf(minTableWidth, maxWidth)

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .horizontalScroll(horizontalScrollState)
                                .width(actualTableWidth)
                        ) {
                            // 表头
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small)
                                    .padding(vertical = spacing.small, horizontal = spacing.extraSmall),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "#",
                                    modifier = Modifier.width(44.dp),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = stringResource(Res.string.list_data_col_url),
                                    modifier = Modifier.weight(1.8f).padding(horizontal = 4.dp),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = stringResource(Res.string.list_data_col_name),
                                    modifier = Modifier.weight(1.2f).padding(horizontal = 4.dp),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = stringResource(Res.string.list_data_col_title),
                                    modifier = Modifier.weight(1.4f).padding(horizontal = 4.dp),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = stringResource(Res.string.list_data_col_selected_title),
                                    modifier = Modifier.weight(1.4f).padding(horizontal = 4.dp),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = stringResource(Res.string.list_data_col_icon),
                                    modifier = Modifier.weight(1.6f).padding(horizontal = 4.dp),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = stringResource(Res.string.list_data_col_selected_icon),
                                    modifier = Modifier.weight(1.6f).padding(horizontal = 4.dp),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }

                            Spacer(Modifier.height(spacing.extraSmall))

                            if (items.isEmpty()) {
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "列表数据为空，请点击上方工具栏「+」添加项目",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    )
                                }
                            } else {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    itemsIndexed(items) { index, item ->
                                        val isSelected = index == selectedRowIndex
                                        val rowBg = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                                        } else if (index % 2 == 1) {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f)
                                        } else {
                                            androidx.compose.ui.graphics.Color.Transparent
                                        }

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(rowBg, MaterialTheme.shapes.extraSmall)
                                                .border(
                                                    width = if (isSelected) 1.dp else 0.dp,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else androidx.compose.ui.graphics.Color.Transparent,
                                                    shape = MaterialTheme.shapes.extraSmall
                                                )
                                                .clickable { selectedRowIndex = index }
                                                .padding(vertical = 3.dp, horizontal = spacing.extraSmall),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // 序号
                                            Text(
                                                text = "${index + 1}",
                                                modifier = Modifier.width(44.dp),
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal),
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center
                                            )

                                            // 资源 (url) - 可键盘输入 + 可下拉选择 + 可从视图面板拖入页面
                                            val isUrlInvalid = item.url.isNotBlank() && item.url.trim() !in availablePages
                                            Box(
                                                modifier = Modifier
                                                    .weight(1.8f)
                                                    .padding(horizontal = 2.dp)
                                                    .then(
                                                        if (isUrlInvalid) {
                                                            Modifier.tip("未找到对应视图页面：${item.url}")
                                                        } else {
                                                            Modifier
                                                        }
                                                    )
                                            ) {
                                                DropdownInputField(
                                                    value = item.url,
                                                    onValueChange = { newUrl ->
                                                        items[index] = item.copy(url = newUrl)
                                                    },
                                                    items = availablePages,
                                                    onItemSelected = { selectedPage ->
                                                        items[index] = item.copy(url = selectedPage)
                                                    },
                                                    itemLabel = { it },
                                                    isSelected = { it == item.url },
                                                    compactCell = true,
                                                    isError = isUrlInvalid,
                                                    draggedValue = draggedPageId,
                                                    dragCursorPosition = dragCursorPosition,
                                                    onDropValue = { droppedUrl ->
                                                        items[index] = item.copy(url = droppedUrl)
                                                    },
                                                    showClearButton = false,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }

                                            // 名称 (name) - 纯文本输入
                                            Box(modifier = Modifier.weight(1.2f).padding(horizontal = 2.dp)) {
                                                SelectAllOutlinedTextField(
                                                    value = item.name,
                                                    onValueChange = { newName ->
                                                        items[index] = item.copy(name = newName)
                                                    },
                                                    modifier = Modifier.fillMaxWidth().height(32.dp),
                                                    singleLine = true,
                                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                                                )
                                            }

                                            // 标题 (title) - 纯文本输入
                                            Box(modifier = Modifier.weight(1.4f).padding(horizontal = 2.dp)) {
                                                SelectAllOutlinedTextField(
                                                    value = item.title,
                                                    onValueChange = { newTitle ->
                                                        items[index] = item.copy(title = newTitle)
                                                    },
                                                    modifier = Modifier.fillMaxWidth().height(32.dp),
                                                    singleLine = true,
                                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                                                )
                                            }

                                            // 选中时标题 (selectedTitle) - 纯文本输入
                                            Box(modifier = Modifier.weight(1.4f).padding(horizontal = 2.dp)) {
                                                SelectAllOutlinedTextField(
                                                    value = item.selectedTitle,
                                                    onValueChange = { newSelectedTitle ->
                                                        items[index] = item.copy(selectedTitle = newSelectedTitle)
                                                    },
                                                    modifier = Modifier.fillMaxWidth().height(32.dp),
                                                    singleLine = true,
                                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                                                )
                                            }

                                            // 图标 (icon) - 支持直接输入 hash 或路径，失焦仅显示文件名并存 hash，不存在标红
                                            Box(modifier = Modifier.weight(1.6f).padding(horizontal = 2.dp)) {
                                                AssetRefDropdownCell(
                                                    storedValue = item.icon,
                                                    availableAssetPaths = effectiveAssetPaths,
                                                    resolveAssetRef = ::resolveAssetRef,
                                                    resolveFullPath = ::resolveFullPath,
                                                    draggedAssetHash = draggedAssetHash,
                                                    dragCursorPosition = dragCursorPosition,
                                                    onValueChange = { nextStored ->
                                                        items[index] = items[index].copy(icon = nextStored)
                                                    },
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }

                                            // 选中时图标 (selectedIcon) - 支持直接输入 hash 或路径，失焦仅显示文件名并存 hash，不存在标红
                                            Box(modifier = Modifier.weight(1.6f).padding(horizontal = 2.dp)) {
                                                AssetRefDropdownCell(
                                                    storedValue = item.selectedIcon,
                                                    availableAssetPaths = effectiveAssetPaths,
                                                    resolveAssetRef = ::resolveAssetRef,
                                                    resolveFullPath = ::resolveFullPath,
                                                    draggedAssetHash = draggedAssetHash,
                                                    dragCursorPosition = dragCursorPosition,
                                                    onValueChange = { nextStored ->
                                                        items[index] = items[index].copy(selectedIcon = nextStored)
                                                    },
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. 底部操作按钮栏
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .padding(horizontal = spacing.medium, vertical = spacing.small),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .clickable { clearDataOnExport = !clearDataOnExport }
                                .tip(stringResource(Res.string.list_data_clear_on_export_tip))
                                .padding(end = spacing.small),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = clearDataOnExport,
                                onCheckedChange = { clearDataOnExport = it }
                            )
                            Text(
                                text = stringResource(Res.string.list_data_clear_on_export),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onDismiss) {
                                Text("取消")
                            }
                            Spacer(Modifier.width(spacing.small))
                            Button(
                                onClick = {
                                    val normalized = normalizeItemsForSave()
                                    items.clear()
                                    items.addAll(normalized)
                                    onConfirm(normalized, clearDataOnExport)
                                }
                            ) {
                                Text("应用")
                            }
                            Spacer(Modifier.width(spacing.small))
                            Button(
                                onClick = {
                                    val normalized = normalizeItemsForSave()
                                    onConfirm(normalized, clearDataOnExport)
                                    onDismiss()
                                }
                            ) {
                                Text("保存")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun normalizeAssetPath(path: String): String {
    return path.trim().replace('\\', '/').trimStart('/')
}

private fun extractFileName(path: String): String {
    val normalized = path.trim().replace('\\', '/').trimEnd('/')
    return normalized.substringAfterLast('/').ifBlank { normalized }
}

@Composable
private fun AssetRefDropdownCell(
    storedValue: String,
    availableAssetPaths: List<String>,
    resolveAssetRef: (String) -> Triple<String, String, Boolean>,
    resolveFullPath: (String) -> String?,
    draggedAssetHash: String?,
    dragCursorPosition: Offset?,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val initialResolved = remember { resolveAssetRef(storedValue) }
    var displayText by remember { mutableStateOf(initialResolved.second) }
    var isInvalid by remember { mutableStateOf(initialResolved.third) }
    var isFocused by remember { mutableStateOf(false) }
    var lastEmittedValue by remember { mutableStateOf(storedValue) }

    // 外部变更（初始化、上移/下移、删除、应用规范化、资产库更新）时同步刷新显示状态
    LaunchedEffect(storedValue, availableAssetPaths) {
        if (storedValue != lastEmittedValue) {
            val resolved = resolveAssetRef(storedValue)
            displayText = if (isFocused) storedValue else resolved.second
            isInvalid = resolved.third
            lastEmittedValue = storedValue
        } else if (!isFocused) {
            val resolved = resolveAssetRef(storedValue)
            displayText = resolved.second
            if (isInvalid != resolved.third) {
                isInvalid = resolved.third
            }
        }
    }

    fun commitText(rawText: String) {
        val (normalizedStored, resolvedDisplay, hasError) = resolveAssetRef(rawText)
        displayText = resolvedDisplay
        isInvalid = hasError
        lastEmittedValue = normalizedStored
        onValueChange(normalizedStored)
    }

    val fullPath = resolveFullPath(storedValue)
    val tooltipText = when {
        isInvalid && displayText.isNotBlank() -> "未找到对应素材：$displayText"
        !fullPath.isNullOrBlank() -> fullPath
        else -> null
    }

    Box(
        modifier = modifier.then(
            if (tooltipText != null) Modifier.tip(tooltipText) else Modifier
        )
    ) {
        DropdownInputField(
            value = displayText,
            onValueChange = { newText ->
                displayText = newText
                val trimmed = newText.trim()
                if (trimmed.isEmpty()) {
                    isInvalid = false
                }
                lastEmittedValue = newText
                onValueChange(newText)
            },
            items = availableAssetPaths,
            onItemSelected = { selectedPath ->
                commitText(selectedPath)
            },
            itemLabel = { extractFileName(it) },
            isSelected = { it == fullPath },
            compactCell = true,
            isError = isInvalid && !isFocused,
            onFocusChanged = { focused ->
                isFocused = focused
                if (focused) {
                    // 获得焦点时显示真实存储的数据（如 hash），便于直接查看、复制或编辑
                    displayText = lastEmittedValue
                }
            },
            onBlurConfirm = { commitText(displayText) },
            onEnterConfirm = { commitText(displayText) },
            draggedValue = draggedAssetHash,
            dragCursorPosition = dragCursorPosition,
            onDropValue = { droppedAsset ->
                commitText(droppedAsset)
            },
            showClearButton = false,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
