package com.uiforge.ui.dialog.archive.component

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.model.archive.ProjectArchiveFileCategory
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 导出树单行项视图。
 */
@Composable
fun ProjectExportTreeRow(
    row: FlattenedExportTreeRow,
    enabled: Boolean,
    onToggleExpand: (nodeId: String) -> Unit,
    onToggleCheck: (node: ProjectExportTreeNode) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val indent = (row.depth * 16).dp

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .padding(start = indent, end = spacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (row.node.isDirectory) {
            AppIconButton(
                onClick = { onToggleExpand(row.node.id) },
                imageVector = if (row.isExpanded) Icons.Default.ExpandMore else Icons.Default.ChevronRight,
                tier = AppIconButtonTier.MICRO,
                variant = AppIconButtonVariant.GHOST,
                tooltip = if (row.isExpanded) {
                    stringResource(Res.string.archive_export_collapse_all)
                } else {
                    stringResource(Res.string.archive_export_expand_all)
                },
                enabled = enabled
            )
        } else {
            Spacer(modifier = Modifier.size(20.dp))
        }

        Spacer(modifier = Modifier.width(2.dp))

        if (row.node.isDirectory) {
            TriStateCheckbox(
                state = row.toggleState,
                onClick = if (enabled) { { onToggleCheck(row.node) } } else null,
                enabled = enabled,
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.size(24.dp)
            )
        } else {
            Checkbox(
                checked = row.toggleState == ToggleableState.On,
                onCheckedChange = if (enabled) { { onToggleCheck(row.node) } } else null,
                enabled = enabled,
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.size(24.dp)
            )
        }

        Spacer(modifier = Modifier.width(spacing.extraSmall))

        val nodeIcon = when {
            row.node.isDirectory -> Icons.Default.Folder
            row.node.category == ProjectArchiveFileCategory.PAGE -> Icons.Default.Description
            row.node.category == ProjectArchiveFileCategory.ASSET -> Icons.Default.Image
            else -> Icons.Default.Description
        }
        val iconTint = if (row.node.isDirectory) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        }

        Icon(
            imageVector = nodeIcon,
            contentDescription = null,
            modifier = Modifier.size(spacing.iconInlineSize),
            tint = iconTint
        )

        Spacer(modifier = Modifier.width(spacing.extraSmall))

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = row.node.name,
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )

            if (row.node.isDirectory) {
                Spacer(modifier = Modifier.width(spacing.extraSmall))
                Text(
                    text = stringResource(Res.string.archive_export_node_count, row.node.fileCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        }

        Spacer(modifier = Modifier.width(spacing.small))

        Text(
            text = formatExportBytes(row.node.sizeBytes),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
        )
    }
}
