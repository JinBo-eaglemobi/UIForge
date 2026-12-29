package com.uiforge.ui.uistudio.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.uiforge.model.font.BitmapFontDefinition
import com.uiforge.model.font.BitmapFontGlyph
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.InspectorPropRow
import com.uiforge.ui.component.NumberOutlinedTextField
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.component.dialog.AppDialogHeader
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.dialog.component.BitmapFontGlyphRow
import com.uiforge.ui.uistudio.dialog.component.BitmapFontPreviewRow
import com.uiforge.ui.uistudio.model.UIAssetItem
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * UI Studio 位图字体管理弹窗 (BitmapFontManagerDialog)。
 *
 * 提供位图字体清单管理、元数据编辑、字形添加与映射维护，以及所见即所得的实时预览。
 */
@Composable
fun BitmapFontManagerDialog(
    fonts: List<BitmapFontDefinition>,
    assetItems: List<UIAssetItem>,
    initialFontId: String? = null,
    resolveGlyphBitmap: ((String) -> ImageBitmap?)? = null,
    onDismiss: () -> Unit,
    onCreateFont: (id: String, name: String) -> Unit,
    onUpdateFontMeta: (BitmapFontDefinition) -> Unit,
    onUpsertGlyph: (fontId: String, glyph: BitmapFontGlyph) -> Unit,
    onRemoveGlyph: (fontId: String, charCode: Int) -> Unit,
    onDeleteFont: (fontId: String) -> Unit
) {
    val spacing = LocalAppSpacing.current
    val dialogState = rememberDraggableDialogState()

    var selectedFontId by remember(initialFontId, fonts) {
        mutableStateOf(initialFontId ?: fonts.firstOrNull()?.id)
    }
    val currentFont = remember(selectedFontId, fonts) {
        fonts.firstOrNull { it.id == selectedFontId } ?: fonts.firstOrNull()
    }

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showAddGlyphDialog by remember { mutableStateOf(false) }
    var newFontId by remember { mutableStateOf("") }
    var newFontName by remember { mutableStateOf("") }
    var newGlyphChar by remember { mutableStateOf("") }
    var previewText by remember { mutableStateOf("0123456789") }

    val fontsListState = rememberLazyListState()
    val glyphsListState = rememberLazyListState()

    AppDraggableDialog(
        onDismissRequest = onDismiss,
        state = dialogState,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .width(spacing.dialogLargeWidth)
                .heightIn(min = 520.dp, max = spacing.dialogContentMaxHeight)
                .clip(RoundedCornerShape(spacing.medium)),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 1. 标题栏
                AppDialogHeader(
                    title = stringResource(Res.string.bitmap_font_dialog_title),
                    state = dialogState,
                    onClose = onDismiss
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // 2. 左右双栏主体
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    // [左栏] 字体列表与新建按钮
                    Column(
                        modifier = Modifier
                            .weight(0.28f)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                            .padding(spacing.small)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = spacing.extraSmall),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(Res.string.bitmap_font_field_label),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            AppButton(
                                text = stringResource(Res.string.bitmap_font_create),
                                icon = Icons.Default.Add,
                                tier = AppButtonTier.COMPACT,
                                variant = AppButtonVariant.OUTLINED,
                                onClick = { showCreateDialog = true }
                            )
                        }

                        if (fonts.isEmpty()) {
                            Spacer(modifier = Modifier.weight(1f))
                        } else {
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                LazyColumn(
                                    state = fontsListState,
                                    modifier = Modifier.fillMaxSize().padding(end = spacing.extraSmall),
                                    verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                ) {
                                    items(items = fonts, key = { it.id }) { item ->
                                        val isSelected = item.id == currentFont?.id
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(spacing.extraSmall))
                                                .background(
                                                    if (isSelected) {
                                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                                    } else {
                                                        MaterialTheme.colorScheme.surface
                                                    }
                                                )
                                                .border(
                                                    width = 1.dp,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                    shape = RoundedCornerShape(spacing.extraSmall)
                                                )
                                                .clickable { selectedFontId = item.id }
                                                .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = item.id,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = "${item.glyphs.size}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                                VerticalScrollbarAdapter(
                                    scrollState = fontsListState,
                                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                                )
                            }
                        }
                    }

                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // [右栏] 字体属性、实时预览与字形编辑
                    if (currentFont == null) {
                        Box(
                            modifier = Modifier.weight(0.72f).fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(Res.string.bitmap_font_empty_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .weight(0.72f)
                                .fillMaxHeight()
                                .padding(spacing.medium),
                            verticalArrangement = Arrangement.spacedBy(spacing.small)
                        ) {
                            // 头部信息与删除操作
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = currentFont.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${stringResource(Res.string.bitmap_font_id)}: ${currentFont.id}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                AppButton(
                                    text = stringResource(Res.string.bitmap_font_delete),
                                    icon = Icons.Default.Delete,
                                    tier = AppButtonTier.COMPACT,
                                    variant = AppButtonVariant.DESTRUCTIVE_OUTLINED,
                                    onClick = { showDeleteConfirm = true }
                                )
                            }

                            // 基础元数据表单
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(spacing.extraSmall))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f))
                                    .padding(spacing.small),
                                verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        InspectorPropRow(label = stringResource(Res.string.bitmap_font_name)) {
                                            SelectAllOutlinedTextField(
                                                value = currentFont.name,
                                                onValueChange = { onUpdateFontMeta(currentFont.copy(name = it)) },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        InspectorPropRow(label = stringResource(Res.string.bitmap_font_base_size)) {
                                            NumberOutlinedTextField(
                                                value = currentFont.baseSize.toString(),
                                                onValueChange = { str ->
                                                    val v = str.toIntOrNull() ?: 32
                                                    onUpdateFontMeta(currentFont.copy(baseSize = v))
                                                },
                                                isFloat = false,
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        InspectorPropRow(label = stringResource(Res.string.bitmap_font_line_height)) {
                                            NumberOutlinedTextField(
                                                value = currentFont.lineHeight.toString(),
                                                onValueChange = { str ->
                                                    val v = str.toIntOrNull() ?: 0
                                                    onUpdateFontMeta(currentFont.copy(lineHeight = v))
                                                },
                                                isFloat = false,
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        InspectorPropRow(label = stringResource(Res.string.bitmap_font_base_line)) {
                                            NumberOutlinedTextField(
                                                value = currentFont.baseLine.toString(),
                                                onValueChange = { str ->
                                                    val v = str.toIntOrNull() ?: 0
                                                    onUpdateFontMeta(currentFont.copy(baseLine = v))
                                                },
                                                isFloat = false,
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        InspectorPropRow(label = stringResource(Res.string.bitmap_font_space_advance)) {
                                            NumberOutlinedTextField(
                                                value = currentFont.spaceAdvance.toString(),
                                                onValueChange = { str ->
                                                    val v = str.toIntOrNull() ?: 12
                                                    onUpdateFontMeta(currentFont.copy(spaceAdvance = v))
                                                },
                                                isFloat = false,
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        InspectorPropRow(label = stringResource(Res.string.bitmap_font_letter_spacing)) {
                                            NumberOutlinedTextField(
                                                value = currentFont.letterSpacing.toString(),
                                                onValueChange = { str ->
                                                    val v = str.toIntOrNull() ?: 0
                                                    onUpdateFontMeta(currentFont.copy(letterSpacing = v))
                                                },
                                                isFloat = false,
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        InspectorPropRow(label = stringResource(Res.string.bitmap_font_tintable)) {
                                            Switch(
                                                checked = currentFont.tintable,
                                                onCheckedChange = { onUpdateFontMeta(currentFont.copy(tintable = it)) }
                                            )
                                        }
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        InspectorPropRow(label = stringResource(Res.string.bitmap_font_auto_scale)) {
                                            Switch(
                                                checked = currentFont.autoScale,
                                                onCheckedChange = { onUpdateFontMeta(currentFont.copy(autoScale = it)) }
                                            )
                                        }
                                    }
                                }
                            }

                            // 实时预览区
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(spacing.extraSmall))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f))
                                    .padding(spacing.small),
                                verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(Res.string.bitmap_font_preview_label),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    SelectAllOutlinedTextField(
                                        value = previewText,
                                        onValueChange = { previewText = it },
                                        placeholder = { Text(stringResource(Res.string.bitmap_font_preview_placeholder)) },
                                        singleLine = true,
                                        modifier = Modifier.weight(0.45f)
                                    )
                                }
                                BitmapFontPreviewRow(
                                    font = currentFont,
                                    text = previewText,
                                    resolveGlyphBitmap = resolveGlyphBitmap
                                )
                            }

                            // 字形列表区
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                ) {
                                    Text(
                                        text = stringResource(Res.string.bitmap_font_glyphs_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "(${currentFont.glyphs.size})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                AppButton(
                                    text = stringResource(Res.string.bitmap_font_glyph_add),
                                    icon = Icons.Default.Add,
                                    tier = AppButtonTier.COMPACT,
                                    variant = AppButtonVariant.OUTLINED,
                                    onClick = { showAddGlyphDialog = true }
                                )
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                LazyColumn(
                                    state = glyphsListState,
                                    modifier = Modifier.fillMaxSize().padding(end = spacing.extraSmall),
                                    verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                ) {
                                    items(items = currentFont.glyphs, key = { it.charCode }) { glyph ->
                                        BitmapFontGlyphRow(
                                            glyph = glyph,
                                            assetItems = assetItems,
                                            onGlyphChanged = { onUpsertGlyph(currentFont.id, it) },
                                            onDelete = { onRemoveGlyph(currentFont.id, glyph.charCode) },
                                            resolveGlyphBitmap = resolveGlyphBitmap
                                        )
                                    }
                                }
                                VerticalScrollbarAdapter(
                                    scrollState = glyphsListState,
                                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 3. 删除字体破坏性确认弹窗
    if (showDeleteConfirm && currentFont != null) {
        AppConfirmDialog(
            title = stringResource(Res.string.bitmap_font_delete_confirm_title),
            message = stringResource(Res.string.bitmap_font_delete_confirm_message, currentFont.name),
            confirmText = stringResource(Res.string.bitmap_font_delete),
            isDestructive = true,
            onConfirm = {
                showDeleteConfirm = false
                onDeleteFont(currentFont.id)
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    // 4. 新建字体对话框
    if (showCreateDialog) {
        AppDraggableAlertDialog(
            onDismissRequest = { showCreateDialog = false },
            modifier = Modifier.width(spacing.dialogAlertWidth),
            title = {
                Text(
                    text = stringResource(Res.string.bitmap_font_create),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = spacing.small),
                    verticalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    InspectorPropRow(label = stringResource(Res.string.bitmap_font_id)) {
                        SelectAllOutlinedTextField(
                            value = newFontId,
                            onValueChange = { newFontId = it },
                            placeholder = { Text(stringResource(Res.string.bitmap_font_id_placeholder)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    InspectorPropRow(label = stringResource(Res.string.bitmap_font_name)) {
                        SelectAllOutlinedTextField(
                            value = newFontName,
                            onValueChange = { newFontName = it },
                            placeholder = { Text(stringResource(Res.string.bitmap_font_name_placeholder)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                AppButton(
                    text = stringResource(Res.string.bitmap_font_confirm),
                    enabled = newFontId.isNotBlank(),
                    onClick = {
                        val id = newFontId.trim()
                        val name = newFontName.trim().ifBlank { id }
                        onCreateFont(id, name)
                        showCreateDialog = false
                        newFontId = ""
                        newFontName = ""
                    }
                )
            },
            dismissButton = {
                AppButton(
                    text = stringResource(Res.string.bitmap_font_cancel),
                    variant = AppButtonVariant.OUTLINED,
                    onClick = { showCreateDialog = false }
                )
            }
        )
    }

    // 5. 添加字形轻量对话框
    if (showAddGlyphDialog && currentFont != null) {
        AppDraggableAlertDialog(
            onDismissRequest = { showAddGlyphDialog = false },
            modifier = Modifier.width(spacing.dialogAlertWidth),
            title = {
                Text(
                    text = stringResource(Res.string.bitmap_font_glyph_add),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = spacing.small),
                    verticalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    InspectorPropRow(label = stringResource(Res.string.bitmap_font_glyph_char)) {
                        SelectAllOutlinedTextField(
                            value = newGlyphChar,
                            onValueChange = { newGlyphChar = it },
                            placeholder = { Text(stringResource(Res.string.bitmap_font_glyph_char_placeholder)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                AppButton(
                    text = stringResource(Res.string.bitmap_font_confirm),
                    enabled = newGlyphChar.isNotBlank(),
                    onClick = {
                        val ch = newGlyphChar.first()
                        val glyph = BitmapFontGlyph(
                            charCode = ch.code,
                            char = ch.toString(),
                            assetHash = "",
                            imageName = ""
                        )
                        onUpsertGlyph(currentFont.id, glyph)
                        showAddGlyphDialog = false
                        newGlyphChar = ""
                    }
                )
            },
            dismissButton = {
                AppButton(
                    text = stringResource(Res.string.bitmap_font_cancel),
                    variant = AppButtonVariant.OUTLINED,
                    onClick = { showAddGlyphDialog = false }
                )
            }
        )
    }
}

