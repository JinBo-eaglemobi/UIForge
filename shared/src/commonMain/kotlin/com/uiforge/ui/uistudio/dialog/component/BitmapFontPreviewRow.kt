package com.uiforge.ui.uistudio.dialog.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.uiforge.model.font.BitmapFontDefinition
import com.uiforge.ui.theme.LocalAppSpacing

/**
 * 位图字体管理弹窗内的实时文本预览行。
 *
 * 单独拆分以遵循“每个 UI 文件仅声明 1 个具名 @Composable”规范。
 */
@Composable
fun BitmapFontPreviewRow(
    font: BitmapFontDefinition,
    text: String,
    resolveGlyphBitmap: ((String) -> ImageBitmap?)?,
    modifier: Modifier = Modifier
) {
    val glyphMap = remember(font.glyphs) {
        font.glyphs.associateBy { it.charCode }
    }
    val spacing = LocalAppSpacing.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(spacing.extraSmall))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(spacing.extraSmall))
            .padding(spacing.small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (text.isEmpty()) {
            Text(
                text = "-",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.outline
            )
        } else {
            text.forEach { ch ->
                val code = ch.code
                if (code == 32) {
                    Spacer(modifier = Modifier.width(font.spaceAdvance.coerceAtLeast(4).dp))
                } else {
                    val glyph = glyphMap[code]
                    if (glyph != null && glyph.assetHash.isNotBlank()) {
                        val bitmap = resolveGlyphBitmap?.invoke(glyph.assetHash)
                        if (bitmap != null) {
                            Box(
                                modifier = Modifier
                                    .offset(x = glyph.xOffset.dp, y = glyph.yOffset.dp)
                                    .padding(end = font.letterSpacing.coerceAtLeast(0).dp)
                            ) {
                                Image(
                                    bitmap = bitmap,
                                    contentDescription = glyph.char,
                                    modifier = Modifier.height(font.baseSize.coerceAtLeast(16).dp),
                                    contentScale = ContentScale.Fit
                                )
                            }
                        } else {
                            Text(
                                text = ch.toString(),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(end = font.letterSpacing.coerceAtLeast(0).dp)
                            )
                        }
                    } else {
                        Text(
                            text = ch.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = font.letterSpacing.coerceAtLeast(0).dp)
                        )
                    }
                }
            }
        }
    }
}
