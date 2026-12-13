package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.ToolWindowDragState
import com.uiforge.ui.uistudio.icon
import com.uiforge.ui.uistudio.titleRes
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * 工具窗口图标跨栏拖拽时跟随指针移动的高海拔浮层胶囊。
 */
@Composable
fun UIStudioToolDragOverlay(
    dragState: ToolWindowDragState?,
    rootOffsetInWindow: Offset,
    modifier: Modifier = Modifier
) {
    if (dragState == null) return

    val spacing = LocalAppSpacing.current
    val localPos = dragState.pointerInRoot - rootOffsetInWindow

    Box(modifier = modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier.offset {
                IntOffset(
                    localPos.x.roundToInt() + 12,
                    localPos.y.roundToInt() + 12
                )
            },
            shape = RoundedCornerShape(spacing.toolStripeButtonRadius),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
            )
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = spacing.small,
                    vertical = spacing.extraSmall
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
            ) {
                Icon(
                    imageVector = dragState.draggingTool.icon,
                    contentDescription = null,
                    modifier = Modifier.size(spacing.inspectorInlineIconSize),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(dragState.draggingTool.titleRes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
