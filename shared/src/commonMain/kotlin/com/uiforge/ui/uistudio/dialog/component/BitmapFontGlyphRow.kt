package com.uiforge.ui.uistudio.dialog.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.uiforge.model.font.BitmapFontGlyph
import com.uiforge.ui.component.AppDropdownSelect
import com.uiforge.ui.component.AppDropdownSelectVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.NumberOutlinedTextField
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.model.UIAssetItem
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 位图字体单字形编辑行组件 (BitmapFontGlyphRow)。
 *
 * 展示并编辑单个字形的对应字符、Unicode 码点、关联素材切片、
 * 渲染偏移量 (xOffset, yOffset)、光标水平步进 (xAdvance) 及删除操作。
 */
@Composable
fun BitmapFontGlyphRow(
    glyph: BitmapFontGlyph,
    assetItems: List<UIAssetItem>,
    onGlyphChanged: (BitmapFontGlyph) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    resolveGlyphBitmap: ((String) -> ImageBitmap?)? = null
) {
    val spacing = LocalAppSpacing.current
    val deleteLabel = stringResource(Res.string.bitmap_font_glyph_delete)
    val selectedAsset = remember(glyph.assetHash, assetItems) {
        assetItems.firstOrNull { it.hash == glyph.assetHash }
    }
    val glyphBitmap = remember(glyph.assetHash, resolveGlyphBitmap) {
        if (glyph.assetHash.isNotBlank()) resolveGlyphBitmap?.invoke(glyph.assetHash) else null
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(spacing.extraSmall))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.small)
    ) {
        // 1. 字符与码点
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(60.dp)
        ) {
            SelectAllOutlinedTextField(
                value = glyph.char,
                onValueChange = { input ->
                    val firstChar = input.firstOrNull()
                    if (firstChar != null) {
                        onGlyphChanged(
                            glyph.copy(
                                char = firstChar.toString(),
                                charCode = firstChar.code
                            )
                        )
                    } else {
                        onGlyphChanged(glyph.copy(char = "", charCode = 0))
                    }
                },
                placeholder = { Text(stringResource(Res.string.bitmap_font_glyph_char)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "U+${glyph.charCode.toString(16).uppercase().padStart(4, '0')}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 2. 切片缩略图预览
        Box(
            modifier = Modifier
                .size(spacing.iconDisplaySize)
                .clip(RoundedCornerShape(spacing.extraSmall))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(spacing.extraSmall))
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) {
            if (glyphBitmap != null) {
                Image(
                    bitmap = glyphBitmap,
                    contentDescription = glyph.char,
                    modifier = Modifier.size(spacing.iconLargeSize),
                    contentScale = ContentScale.Fit
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Image,
                    contentDescription = null,
                    modifier = Modifier.size(spacing.iconInlineSize),
                    tint = MaterialTheme.colorScheme.outline
                )
            }
        }

        // 3. 关联素材选择下拉框
        AppDropdownSelect(
            items = assetItems,
            selectedItem = selectedAsset,
            onItemSelected = { item ->
                onGlyphChanged(glyph.copy(assetHash = item.hash, imageName = item.name))
            },
            itemLabel = { it.name },
            placeholder = stringResource(Res.string.bitmap_font_glyph_asset),
            variant = AppDropdownSelectVariant.OUTLINED,
            modifier = Modifier.weight(1f)
        )

        // 4. X 渲染偏移
        NumberOutlinedTextField(
            value = glyph.xOffset.toString(),
            onValueChange = { str ->
                val v = str.toIntOrNull() ?: 0
                onGlyphChanged(glyph.copy(xOffset = v))
            },
            prefixTag = stringResource(Res.string.bitmap_font_glyph_offset_x),
            isFloat = false,
            singleLine = true,
            modifier = Modifier.width(76.dp)
        )

        // 5. Y 渲染偏移
        NumberOutlinedTextField(
            value = glyph.yOffset.toString(),
            onValueChange = { str ->
                val v = str.toIntOrNull() ?: 0
                onGlyphChanged(glyph.copy(yOffset = v))
            },
            prefixTag = stringResource(Res.string.bitmap_font_glyph_offset_y),
            isFloat = false,
            singleLine = true,
            modifier = Modifier.width(76.dp)
        )

        // 6. 光标水平步进
        NumberOutlinedTextField(
            value = glyph.xAdvance.toString(),
            onValueChange = { str ->
                val v = str.toIntOrNull() ?: 0
                onGlyphChanged(glyph.copy(xAdvance = v))
            },
            prefixTag = stringResource(Res.string.bitmap_font_glyph_advance),
            isFloat = false,
            singleLine = true,
            modifier = Modifier.width(76.dp)
        )

        // 7. 删除字形按钮
        AppIconButton(
            onClick = onDelete,
            imageVector = Icons.Default.Delete,
            contentDescription = deleteLabel,
            tooltip = deleteLabel,
            tier = AppIconButtonTier.COMPACT,
            variant = AppIconButtonVariant.GHOST,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.tip(deleteLabel)
        )
    }
}
