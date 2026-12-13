package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.model.export.ExportSrcEntry
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground

/**
 * 视图树中 `src` 源码目录节点行（支持子文件夹展开/折叠与源码文件点击预览）。
 */
@Composable
fun UIStudioSrcEntryRow(
    entry: ExportSrcEntry,
    depth: Int,
    isExpanded: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val isCodeFile = entry.name.endsWith(".ts", ignoreCase = true) ||
        entry.name.endsWith(".js", ignoreCase = true) ||
        entry.name.endsWith(".kt", ignoreCase = true) ||
        entry.name.endsWith(".json", ignoreCase = true)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = spacing.extraLarge * depth)
    ) {
        Surface(
            shape = RoundedCornerShape(spacing.small),
            color = if (isSelected) {
                MaterialTheme.colorScheme.selectedBackground
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (entry.isDirectory) 0.9f else 0.45f)
            },
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(spacing.small))
                .clickable(onClick = onClick)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
            ) {
                if (entry.isDirectory) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(spacing.iconCompactSize)
                    )
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.FolderOpen else Icons.Default.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(spacing.iconCompactSize)
                    )
                } else {
                    Spacer(modifier = Modifier.width(spacing.iconCompactSize))
                    Icon(
                        imageVector = if (isCodeFile) Icons.Default.Code else Icons.Default.Description,
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(spacing.iconCompactSize)
                    )
                }

                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (entry.isDirectory || isSelected) FontWeight.Medium else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
