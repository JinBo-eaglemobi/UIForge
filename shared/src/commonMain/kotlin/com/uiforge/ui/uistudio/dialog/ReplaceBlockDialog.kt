package com.uiforge.ui.uistudio.dialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.draggableDialogHandle
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import com.uiforge.data.TemplateFile
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppSearchField
import com.uiforge.ui.component.getDisplayNameRes
import com.uiforge.ui.component.getIcon
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.uistudio.model.ReplaceBlockTab
import com.uiforge.ui.uistudio.model.UIAssetItem
import com.uiforge.utils.readLocalFileBytes
import com.uiforge.utils.toImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 图层「替换」搜索选择弹窗。
 * 默认选中「全部」标签，支持跨工程页面、素材库切片与内置基础模块实时过滤，并一键替换目标图元。
 */
@Composable
fun ReplaceBlockDialog(
    block: UIStudioBlock,
    pages: List<UIStudioPage>,
    currentViewId: String?,
    assets: List<UIAssetItem>,
    onSelectPage: (UIStudioPage) -> Unit,
    onSelectAsset: (UIAssetItem) -> Unit,
    onSelectBuiltInType: (UIBlockType) -> Unit,
    onDismiss: () -> Unit
) {
    val spacing = LocalAppSpacing.current
    var searchQuery by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf(ReplaceBlockTab.ALL) }
    val listState = rememberLazyListState()

    val trimmedQuery = searchQuery.trim()

    val filteredPages = remember(pages, currentViewId, trimmedQuery) {
        pages.filter { page ->
            page.id != currentViewId &&
                (trimmedQuery.isEmpty() || page.id.contains(trimmedQuery, ignoreCase = true))
        }
    }

    val filteredAssets = remember(assets, trimmedQuery) {
        assets.filter { asset ->
            trimmedQuery.isEmpty() ||
                asset.name.contains(trimmedQuery, ignoreCase = true) ||
                asset.relativePath.contains(trimmedQuery, ignoreCase = true)
        }
    }

    val builtInDisplayNames = UIBlockType.entries.associateWith { type ->
        stringResource(type.getDisplayNameRes())
    }

    val filteredBuiltIns = remember(trimmedQuery, builtInDisplayNames) {
        UIBlockType.entries.filter { type ->
            if (trimmedQuery.isEmpty()) {
                true
            } else {
                val localizedName = builtInDisplayNames[type].orEmpty()
                localizedName.contains(trimmedQuery, ignoreCase = true) ||
                    type.name.contains(trimmedQuery, ignoreCase = true)
            }
        }
    }

    val showPagesSection = (activeTab == ReplaceBlockTab.ALL || activeTab == ReplaceBlockTab.PAGES) && filteredPages.isNotEmpty()
    val showAssetsSection = (activeTab == ReplaceBlockTab.ALL || activeTab == ReplaceBlockTab.ASSETS) && filteredAssets.isNotEmpty()
    val showBuiltInSection = (activeTab == ReplaceBlockTab.ALL || activeTab == ReplaceBlockTab.BUILTIN) && filteredBuiltIns.isNotEmpty()
    val isEmptyResult = !showPagesSection && !showAssetsSection && !showBuiltInSection

    val dialogState = rememberDraggableDialogState()

    AppDraggableDialog(
        onDismissRequest = onDismiss,
        state = dialogState,
        modifier = Modifier.width(520.dp).heightIn(min = 360.dp, max = 600.dp)
    ) { state ->
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 1. 弹窗顶部标题栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggableDialogHandle(state)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                        .padding(horizontal = spacing.medium, vertical = spacing.small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(spacing.small))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(Res.string.replace_dialog_title, block.id),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(Res.string.replace_dialog_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    AppIconButton(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(Res.string.uistudio_common_close),
                        onClick = onDismiss,
                        tier = AppIconButtonTier.COMPACT
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                // 2. 搜索框与分类标签栏
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.medium, vertical = spacing.small),
                    verticalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    AppSearchField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = stringResource(Res.string.replace_dialog_search_placeholder),
                        modifier = Modifier.fillMaxWidth()
                    )

                    val tabSpecs = listOf(
                        Triple(
                            ReplaceBlockTab.ALL,
                            stringResource(Res.string.replace_dialog_tab_all),
                            filteredPages.size + filteredAssets.size + filteredBuiltIns.size
                        ),
                        Triple(
                            ReplaceBlockTab.PAGES,
                            stringResource(Res.string.replace_dialog_tab_pages),
                            filteredPages.size
                        ),
                        Triple(
                            ReplaceBlockTab.ASSETS,
                            stringResource(Res.string.replace_dialog_tab_assets),
                            filteredAssets.size
                        ),
                        Triple(
                            ReplaceBlockTab.BUILTIN,
                            stringResource(Res.string.replace_dialog_tab_builtin),
                            filteredBuiltIns.size
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.small),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        tabSpecs.forEach { (tab, label, count) ->
                            val isSelected = activeTab == tab
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.selectedBackground else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.selectedBorder) else null,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { activeTab = tab }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = count.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

                // 3. 候选目标列表区域
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (isEmptyResult) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(spacing.large),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.SearchOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(Modifier.height(spacing.small))
                            Text(
                                text = stringResource(Res.string.replace_dialog_empty_search),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize().padding(horizontal = spacing.medium, vertical = spacing.small),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (showPagesSection) {
                                item(key = "header_pages") {
                                    Text(
                                        text = stringResource(Res.string.replace_dialog_section_pages),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                }
                                items(filteredPages, key = { "page_${it.id}" }) { page ->
                                    val isCurrentTarget = page.id == block.targetPageId
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isCurrentTarget) MaterialTheme.colorScheme.selectedBackground else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
                                        border = if (isCurrentTarget) BorderStroke(1.dp, MaterialTheme.colorScheme.selectedBorder) else null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onSelectPage(page) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = spacing.small, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = page.extensionType.getIcon(),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(spacing.small))
                                            Text(
                                                text = page.id,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (isCurrentTarget) {
                                                Surface(
                                                    shape = RoundedCornerShape(4.dp),
                                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                                    modifier = Modifier.padding(end = spacing.small)
                                                ) {
                                                    Text(
                                                        text = stringResource(Res.string.replace_dialog_current_tag),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = stringResource(Res.string.replace_dialog_size_fmt, page.width, page.height),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            if (showAssetsSection) {
                                item(key = "header_assets") {
                                    Text(
                                        text = stringResource(Res.string.replace_dialog_section_assets),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                                    )
                                }
                                items(filteredAssets, key = { "asset_${it.hash}_${it.relativePath}" }) { asset ->
                                    var thumbnail by remember(asset.relativePath, asset.updatedAt) {
                                        mutableStateOf<ImageBitmap?>(null)
                                    }
                                    LaunchedEffect(asset.relativePath, asset.updatedAt) {
                                        withContext(Dispatchers.Default) {
                                            val bytes = readLocalFileBytes(asset.relativePath)
                                                ?: try {
                                                    TemplateFile(asset.relativePath).readBytes()
                                                } catch (_: Exception) {
                                                    null
                                                }
                                            thumbnail = if (bytes != null && bytes.isNotEmpty()) {
                                                bytes.toImageBitmap()
                                            } else {
                                                null
                                            }
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onSelectAsset(asset) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = spacing.small, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(4.dp)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                val bmp = thumbnail
                                                if (bmp != null) {
                                                    Image(
                                                        bitmap = bmp,
                                                        contentDescription = asset.name,
                                                        contentScale = ContentScale.Fit,
                                                        modifier = Modifier.fillMaxSize().padding(2.dp)
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Default.Image,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(spacing.small))
                                            Text(
                                                text = asset.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = stringResource(Res.string.replace_dialog_size_fmt, asset.width, asset.height),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            if (showBuiltInSection) {
                                item(key = "header_builtin") {
                                    Text(
                                        text = stringResource(Res.string.replace_dialog_section_builtin),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                                    )
                                }
                                items(filteredBuiltIns, key = { "builtin_${it.name}" }) { type ->
                                    val displayName = builtInDisplayNames[type] ?: type.name
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onSelectBuiltInType(type) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = spacing.small, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = type.getIcon(),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(spacing.small))
                                            Text(
                                                text = displayName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = type.name,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        VerticalScrollbarAdapter(
                            scrollState = listState,
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 2.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

                // 4. 底部操作栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.medium, vertical = spacing.small),
                    horizontalArrangement = Arrangement.End
                ) {
                    AppButton(
                        text = stringResource(Res.string.uistudio_common_cancel),
                        onClick = onDismiss,
                        variant = AppButtonVariant.GHOST,
                        tier = AppButtonTier.COMPACT
                    )
                }
            }
        }
    }
}
