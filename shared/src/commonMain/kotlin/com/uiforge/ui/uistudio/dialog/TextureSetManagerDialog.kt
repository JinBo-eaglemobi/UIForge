package com.uiforge.ui.uistudio.dialog

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.draggableDialogHandle
import com.uiforge.ui.component.tip
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.canvasBackground
import com.uiforge.ui.theme.canvasSelection
import com.uiforge.ui.uistudio.model.AssetAtlasExportMode
import com.uiforge.ui.uistudio.model.UIAssetItem
import com.uiforge.utils.readLocalFileBytes
import com.uiforge.utils.toImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*
import kotlin.math.ceil

private sealed interface TextureSetItem {
    val key: String
    val displayName: String

    data class Locked(
        val type: LockedType,
        override val displayName: String
    ) : TextureSetItem {
        override val key: String get() = "locked_${type.name}"
    }

    data class Custom(
        val id: String,
        val originalName: String,
        var currentName: String
    ) : TextureSetItem {
        override val key: String get() = "custom_$id"
        override val displayName: String get() = currentName
    }

    enum class LockedType {
        DEFAULT,
        STANDALONE,
        STANDALONE_NPOT,
        GROUP_DEFAULT
    }
}

/**
 * 宽屏左右双栏可拖拽纹理集管理弹窗。
 *
 * @param allAssets 素材库全部素材列表，用于筛选当前纹理集归属资源与删除引用安全校验
 * @param customGroups 当前工程配置的自定义纹理集列表
 * @param onSave 保存变更回调（新排序列表、重命名映射、已删除集合）
 * @param onDismiss 关闭弹窗回调
 */
@Composable
fun TextureSetManagerDialog(
    allAssets: List<UIAssetItem>,
    customGroups: List<String>,
    onSave: (
        newGroups: List<String>,
        renamedMap: Map<String, String>,
        deletedGroups: Set<String>
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val spacing = LocalAppSpacing.current

    // 前 4 项内置加锁默认项文案
    val lockedDefaultLabel = stringResource(Res.string.editor_texture_set_default)
    val lockedStandaloneLabel = stringResource(Res.string.editor_texture_set_standalone)
    val lockedStandaloneNpotLabel = stringResource(Res.string.editor_texture_set_standalone_npot)
    val lockedGroupDefaultLabel = stringResource(Res.string.editor_texture_set_group_default)

    val lockedItems = remember(lockedDefaultLabel, lockedStandaloneLabel, lockedStandaloneNpotLabel, lockedGroupDefaultLabel) {
        listOf(
            TextureSetItem.Locked(TextureSetItem.LockedType.DEFAULT, "$lockedDefaultLabel (DEFAULT)"),
            TextureSetItem.Locked(TextureSetItem.LockedType.STANDALONE, "$lockedStandaloneLabel (STANDALONE)"),
            TextureSetItem.Locked(TextureSetItem.LockedType.STANDALONE_NPOT, "$lockedStandaloneNpotLabel (STANDALONE_NPOT)"),
            TextureSetItem.Locked(TextureSetItem.LockedType.GROUP_DEFAULT, lockedGroupDefaultLabel)
        )
    }

    // 自定义项可变列表与自增 ID 发生器
    var nextCustomId by remember { mutableStateOf(1) }
    val customItemList = remember(customGroups) {
        val list = mutableStateListOf<TextureSetItem.Custom>()
        customGroups.forEach { group ->
            if (group.isNotBlank() && group != "0") {
                list.add(TextureSetItem.Custom(id = (nextCustomId++).toString(), originalName = group, currentName = group))
            }
        }
        list
    }

    val deletedGroupSet = remember { mutableStateSetOf<String>() }

    // 当前选中的项 key，默认选中第 1 项
    var selectedItemKey by remember {
        mutableStateOf(lockedItems.first().key)
    }

    // 获取当前选中的项（若被删除则回退到第 1 项）
    val currentSelectedItem: TextureSetItem = remember(selectedItemKey, customItemList.toList()) {
        lockedItems.firstOrNull { it.key == selectedItemKey }
            ?: customItemList.firstOrNull { it.key == selectedItemKey }
            ?: lockedItems.first().also { selectedItemKey = it.key }
    }

    // 筛选归属当前选中纹理集的素材列表
    val filteredAssets = remember(currentSelectedItem, allAssets) {
        when (val item = currentSelectedItem) {
            is TextureSetItem.Locked -> {
                when (item.type) {
                    TextureSetItem.LockedType.DEFAULT -> allAssets.filter { it.atlasExportMode == AssetAtlasExportMode.DEFAULT }
                    TextureSetItem.LockedType.STANDALONE -> allAssets.filter { it.atlasExportMode == AssetAtlasExportMode.STANDALONE }
                    TextureSetItem.LockedType.STANDALONE_NPOT -> allAssets.filter { it.atlasExportMode == AssetAtlasExportMode.STANDALONE_NPOT }
                    TextureSetItem.LockedType.GROUP_DEFAULT -> allAssets.filter {
                        it.atlasExportMode == AssetAtlasExportMode.DEFAULT ||
                            (it.atlasExportMode == AssetAtlasExportMode.ASSIGNED && (it.atlasGroup.isBlank() || it.atlasGroup == "0"))
                    }
                }
            }
            is TextureSetItem.Custom -> {
                allAssets.filter { it.atlasExportMode == AssetAtlasExportMode.ASSIGNED && it.atlasGroup == item.originalName }
            }
        }
    }

    // 非法字符集与校验状态
    val invalidCharSet = remember { setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|') }

    // 校验每个自定义项
    val customErrors = remember(customItemList.map { it.currentName }) {
        val errors = mutableMapOf<String, String>()
        val seenNames = mutableSetOf<String>()
        for (item in customItemList) {
            val trimmed = item.currentName.trim()
            when {
                trimmed.isEmpty() -> errors[item.id] = "EMPTY"
                trimmed == "0" -> errors[item.id] = "RESERVED"
                trimmed.any { it in invalidCharSet } -> errors[item.id] = "INVALID_CHARS"
                !seenNames.add(trimmed) -> errors[item.id] = "DUPLICATE"
            }
        }
        errors
    }
    val hasValidationError = customErrors.isNotEmpty()

    // 待删除确认的自定义项状态
    var pendingDeleteCustomItem by remember { mutableStateOf<TextureSetItem.Custom?>(null) }
    var pendingDeleteAssetCount by remember { mutableStateOf(0) }

    AppDraggableDialog(onDismissRequest = onDismiss) { draggableState ->
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .widthIn(max = spacing.dialogLargeWidth)
                .fillMaxHeight(0.82f)
                .heightIn(max = 680.dp),
            shape = AppShapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(Modifier.fillMaxSize()) {
                // 顶部通栏标题栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .draggableDialogHandle(draggableState)
                        .padding(horizontal = spacing.medium, vertical = spacing.small),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(Res.string.texture_set_manager_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    AppIconButton(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        onClick = onDismiss
                    )
                }

                HorizontalDivider()

                // 中部左右双栏
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    // [左栏] 纹理集列表与管理工具栏 (宽度 300.dp)
                    Column(
                        modifier = Modifier
                            .width(300.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                    ) {
                        // 工具栏：添加、删除、上移、下移
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                        ) {
                            AppButton(
                                text = stringResource(Res.string.texture_set_add),
                                icon = Icons.Default.Add,
                                onClick = {
                                    // 自动生成递增索引
                                    var newIdx = 1
                                    val currentSet = customItemList.map { it.currentName.trim() }.toSet()
                                    while (currentSet.contains(newIdx.toString())) {
                                        newIdx++
                                    }
                                    val newName = newIdx.toString()
                                    val newItem = TextureSetItem.Custom(
                                        id = (nextCustomId++).toString(),
                                        originalName = newName,
                                        currentName = newName
                                    )
                                    customItemList.add(newItem)
                                    selectedItemKey = newItem.key
                                },
                                tier = AppButtonTier.COMPACT,
                                variant = AppButtonVariant.OUTLINED,
                                modifier = Modifier.tip(stringResource(Res.string.texture_set_add))
                            )

                            Spacer(Modifier.weight(1f))

                            val isCustomSelected = currentSelectedItem is TextureSetItem.Custom
                            val customSelectedIdx = if (isCustomSelected) {
                                customItemList.indexOfFirst { it.key == currentSelectedItem.key }
                            } else -1

                            // 删除按钮
                            AppIconButton(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(Res.string.texture_set_delete),
                                onClick = {
                                    val item = currentSelectedItem as? TextureSetItem.Custom ?: return@AppIconButton
                                    val count = allAssets.count {
                                        it.atlasExportMode == AssetAtlasExportMode.ASSIGNED && it.atlasGroup == item.originalName
                                    }
                                    if (count > 0) {
                                        pendingDeleteCustomItem = item
                                        pendingDeleteAssetCount = count
                                    } else {
                                        deletedGroupSet.add(item.originalName)
                                        customItemList.remove(item)
                                        selectedItemKey = lockedItems.first().key
                                    }
                                },
                                enabled = isCustomSelected,
                                modifier = Modifier.tip(stringResource(Res.string.texture_set_delete))
                            )

                            // 上移按钮
                            AppIconButton(
                                imageVector = Icons.Default.ArrowUpward,
                                contentDescription = stringResource(Res.string.texture_set_move_up),
                                onClick = {
                                    if (customSelectedIdx > 0) {
                                        val item = customItemList.removeAt(customSelectedIdx)
                                        customItemList.add(customSelectedIdx - 1, item)
                                    }
                                },
                                enabled = isCustomSelected && customSelectedIdx > 0,
                                modifier = Modifier.tip(stringResource(Res.string.texture_set_move_up))
                            )

                            // 下移按钮
                            AppIconButton(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = stringResource(Res.string.texture_set_move_down),
                                onClick = {
                                    if (customSelectedIdx >= 0 && customSelectedIdx < customItemList.size - 1) {
                                        val item = customItemList.removeAt(customSelectedIdx)
                                        customItemList.add(customSelectedIdx + 1, item)
                                    }
                                },
                                enabled = isCustomSelected && customSelectedIdx < customItemList.size - 1,
                                modifier = Modifier.tip(stringResource(Res.string.texture_set_move_down))
                            )
                        }

                        HorizontalDivider(thickness = 0.5.dp)

                        // 单个 LazyColumn 连续排列：前 4 项锁定，后续为自定义项
                        val leftListState = rememberLazyListState()
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            LazyColumn(
                                state = leftListState,
                                modifier = Modifier.fillMaxSize().padding(horizontal = spacing.extraSmall, vertical = spacing.extraSmall),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                // 1. 加锁默认项 (固定 4 项)
                                itemsIndexed(lockedItems, key = { _, item -> item.key }) { _, item ->
                                    val isSelected = selectedItemKey == item.key
                                    val assetCount = remember(item, allAssets) {
                                        when (item.type) {
                                            TextureSetItem.LockedType.DEFAULT -> allAssets.count { it.atlasExportMode == AssetAtlasExportMode.DEFAULT }
                                            TextureSetItem.LockedType.STANDALONE -> allAssets.count { it.atlasExportMode == AssetAtlasExportMode.STANDALONE }
                                            TextureSetItem.LockedType.STANDALONE_NPOT -> allAssets.count { it.atlasExportMode == AssetAtlasExportMode.STANDALONE_NPOT }
                                            TextureSetItem.LockedType.GROUP_DEFAULT -> allAssets.count {
                                                it.atlasExportMode == AssetAtlasExportMode.DEFAULT ||
                                                    (it.atlasExportMode == AssetAtlasExportMode.ASSIGNED && (it.atlasGroup.isBlank() || it.atlasGroup == "0"))
                                            }
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isSelected) MaterialTheme.colorScheme.canvasSelection.copy(alpha = 0.18f) else Color.Transparent,
                                        border = if (isSelected) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.canvasSelection) else null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { selectedItemKey = item.key }
                                            .tip(stringResource(Res.string.texture_set_locked_tip))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = spacing.small, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(spacing.small)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Lock,
                                                contentDescription = stringResource(Res.string.texture_set_locked_tip),
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                            )
                                            Text(
                                                text = item.displayName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = assetCount.toString(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                // 2. 用户自定义项
                                itemsIndexed(customItemList, key = { _, item -> item.key }) { index, item ->
                                    val isSelected = selectedItemKey == item.key
                                    val errorKey = customErrors[item.id]
                                    val assetCount = remember(item.originalName, allAssets) {
                                        allAssets.count { it.atlasExportMode == AssetAtlasExportMode.ASSIGNED && it.atlasGroup == item.originalName }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isSelected) MaterialTheme.colorScheme.canvasSelection.copy(alpha = 0.18f) else Color.Transparent,
                                        border = if (isSelected) {
                                            androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.canvasSelection)
                                        } else if (errorKey != null) {
                                            androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                                        } else null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { selectedItemKey = item.key }
                                    ) {
                                        Column(modifier = Modifier.padding(horizontal = spacing.small, vertical = 4.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(spacing.small)
                                            ) {
                                                SelectAllOutlinedTextField(
                                                    value = item.currentName,
                                                    onValueChange = { newVal ->
                                                        item.currentName = newVal
                                                        // 触发重组
                                                        customItemList[index] = item.copy(currentName = newVal)
                                                    },
                                                    placeholder = {
                                                        Text(
                                                            stringResource(Res.string.texture_set_index_placeholder),
                                                            style = MaterialTheme.typography.labelSmall
                                                        )
                                                    },
                                                    isError = errorKey != null,
                                                    singleLine = true,
                                                    textStyle = MaterialTheme.typography.bodyMedium,
                                                    modifier = Modifier.weight(1f)
                                                )

                                                Text(
                                                    text = assetCount.toString(),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }

                                            if (errorKey != null) {
                                                val errorText = when (errorKey) {
                                                    "EMPTY" -> stringResource(Res.string.texture_set_err_empty)
                                                    "RESERVED" -> stringResource(Res.string.texture_set_err_reserved)
                                                    "DUPLICATE" -> stringResource(Res.string.texture_set_err_duplicate)
                                                    "INVALID_CHARS" -> stringResource(Res.string.texture_set_err_invalid_chars)
                                                    else -> errorKey
                                                }
                                                Text(
                                                    text = errorText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.padding(start = 2.dp, top = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            VerticalScrollbarAdapter(
                                scrollState = leftListState,
                                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                            )
                        }
                    }

                    VerticalDivider()

                    // [右栏] 归属素材展示与缩略图网格
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(spacing.medium)
                    ) {
                        // 顶部统计信息
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = spacing.small),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = currentSelectedItem.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(Res.string.texture_set_asset_count, filteredAssets.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        HorizontalDivider(thickness = 0.5.dp)

                        Spacer(Modifier.height(spacing.small))

                        // 缩略图网格与空态
                        if (filteredAssets.isEmpty()) {
                            Box(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(Res.string.texture_set_empty_assets),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            val listState = rememberLazyListState()
                            val chunkedAssets = remember(filteredAssets) { filteredAssets.chunked(5) }
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize().padding(end = spacing.medium),
                                    verticalArrangement = Arrangement.spacedBy(spacing.small)
                                ) {
                                    itemsIndexed(
                                        items = chunkedAssets,
                                        key = { rowIndex, row -> "row_${rowIndex}_${row.firstOrNull()?.hash.orEmpty()}" }
                                    ) { _, rowAssets ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(spacing.small)
                                        ) {
                                            rowAssets.forEach { asset ->
                                                Box(modifier = Modifier.weight(1f)) {
                                                    TextureSetAssetThumbnailCard(asset = asset)
                                                }
                                            }
                                            repeat(5 - rowAssets.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }

                                VerticalScrollbarAdapter(
                                    scrollState = listState,
                                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()

                // 底部操作栏：关闭 + 保存
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.medium, vertical = spacing.small),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppButton(
                        text = stringResource(Res.string.action_close),
                        onClick = onDismiss,
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.GHOST
                    )
                    Spacer(Modifier.width(spacing.small))
                    AppButton(
                        text = stringResource(Res.string.editor_action_save),
                        onClick = {
                            val newGroups = customItemList
                                .map { it.currentName.trim() }
                                .filter { it.isNotEmpty() && it != "0" }
                                .distinct()

                            val renamedMap = mutableMapOf<String, String>()
                            for (item in customItemList) {
                                val trimmed = item.currentName.trim()
                                if (trimmed.isNotEmpty() && trimmed != item.originalName && item.originalName !in deletedGroupSet) {
                                    renamedMap[item.originalName] = trimmed
                                }
                            }

                            onSave(newGroups, renamedMap, deletedGroupSet)
                            onDismiss()
                        },
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.PRIMARY,
                        enabled = !hasValidationError
                    )
                }
            }
        }
    }

    // 删除保护二次确认弹窗
    val pendingDelete = pendingDeleteCustomItem
    if (pendingDelete != null) {
        AppConfirmDialog(
            title = stringResource(Res.string.texture_set_delete_confirm_title),
            message = stringResource(Res.string.texture_set_delete_confirm_message, pendingDelete.currentName, pendingDeleteAssetCount),
            isDestructive = true,
            confirmText = stringResource(Res.string.texture_set_delete),
            onConfirm = {
                deletedGroupSet.add(pendingDelete.originalName)
                customItemList.remove(pendingDelete)
                selectedItemKey = lockedItems.first().key
                pendingDeleteCustomItem = null
            },
            onDismiss = { pendingDeleteCustomItem = null }
        )
    }
}

/**
 * 纹理集管理缩略图卡片。
 * 透明棋盘格底板，固定比例显示图片，下方单行省略号显示素材名，悬浮展示像素尺寸与全名。
 */
@Composable
private fun TextureSetAssetThumbnailCard(asset: UIAssetItem) {
    val spacing = LocalAppSpacing.current
    var bitmap by remember(asset.relativePath, asset.updatedAt) {
        mutableStateOf<ImageBitmap?>(null)
    }

    LaunchedEffect(asset.relativePath, asset.updatedAt) {
        withContext(Dispatchers.Default) {
            val bytes = readLocalFileBytes(asset.relativePath)
            bitmap = bytes?.toImageBitmap()
        }
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .tip("${asset.name} (${asset.width} x ${asset.height})")
    ) {
        Column(
            modifier = Modifier.padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.canvasBackground),
                contentAlignment = Alignment.Center
            ) {
                // 透明底网格
                val outlineColor = MaterialTheme.colorScheme.outlineVariant
                Canvas(Modifier.fillMaxSize()) {
                    drawDialogCheckerboard(Rect(Offset.Zero, size), outlineColor)
                }

                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = asset.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(2.dp)
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Text(
                text = asset.name,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun DrawScope.drawDialogCheckerboard(rect: Rect, checkerColor: Color) {
    clipRect(rect.left, rect.top, rect.right, rect.bottom) {
        val s = 8.dp.toPx()
        val cols = ceil(rect.width / s).toInt() + 1
        val rows = ceil(rect.height / s).toInt() + 1
        for (i in 0 until rows) {
            for (j in 0 until cols) {
                if ((i + j) % 2 == 0) {
                    drawRect(
                        checkerColor.copy(alpha = 0.25f),
                        Offset(rect.left + j * s, rect.top + i * s),
                        Size(s, s)
                    )
                }
            }
        }
    }
}
