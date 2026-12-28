package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*
import kotlin.math.roundToInt

/**
 * UI Studio 右侧边栏「动画」工具窗面板。
 *
 * 遵循 FairyGUI 规范与项目 Design Tokens 契约：
 * - 顶部工具头：标题、动效图标与新建按钮；
 * - 空态与列表长列表渲染：双击行触发编辑时间轴，悬停 Tooltip 提示，选中高亮；
 * - 右侧内嵌跨平台统一滚动条适配器 [VerticalScrollbarAdapter]。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UIStudioTransitionsPanel(
    transitions: List<JsonObject>,
    editingTransitionName: String?,
    onSelectTransition: (String) -> Unit,
    onAddTransition: (String) -> Unit,
    onDeleteTransition: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val listState = rememberLazyListState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // 顶部工具栏
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .height(spacing.toolPanelHeaderHeight)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = spacing.small)
            ) {
                Icon(
                    imageVector = Icons.Default.Animation,
                    contentDescription = null,
                    modifier = Modifier.size(spacing.inspectorInlineIconSize),
                    tint = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.width(spacing.extraSmall))

                Text(
                    text = stringResource(Res.string.uistudio_tool_transitions),
                    style = if (spacing.isCompact) {
                        MaterialTheme.typography.labelMedium
                    } else {
                        MaterialTheme.typography.labelLarge
                    },
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                AppIconButton(
                    imageVector = Icons.Default.Add,
                    onClick = { onAddTransition("t${transitions.size + 1}") },
                    tier = AppIconButtonTier.COMPACT,
                    contentDescription = stringResource(Res.string.uistudio_transition_add),
                    tooltip = stringResource(Res.string.uistudio_transition_add)
                )
            }
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            thickness = 1.dp
        )

        // 主体内容区（空态或长列表）
        if (transitions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(spacing.medium),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Animation,
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    )

                    Spacer(modifier = Modifier.height(spacing.small))

                    Text(
                        text = stringResource(Res.string.uistudio_transition_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        vertical = spacing.extraSmall,
                        horizontal = spacing.small
                    ),
                    verticalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(end = spacing.extraSmall)
                ) {
                    itemsIndexed(transitions) { index, transitionObj ->
                        val name = transitionObj["name"]?.jsonPrimitive?.contentOrNull
                            ?: "transition_$index"
                        val itemsArray = transitionObj["items"] as? JsonArray
                        val itemCount = itemsArray?.size ?: 0
                        val autoPlay = transitionObj["autoPlay"]?.jsonPrimitive?.booleanOrNull ?: false
                        val autoPlayRepeat = transitionObj["autoPlayRepeat"]?.jsonPrimitive?.intOrNull ?: 1

                        var maxEndSec = 0f
                        itemsArray?.forEach { el ->
                            val itemObj = el as? JsonObject ?: return@forEach
                            val time = itemObj["time"]?.jsonPrimitive?.floatOrNull
                                ?: itemObj["delay"]?.jsonPrimitive?.floatOrNull ?: 0f
                            val duration = itemObj["duration"]?.jsonPrimitive?.floatOrNull ?: 0f
                            val end = time + duration
                            if (end > maxEndSec) {
                                maxEndSec = end
                            }
                        }

                        val isSelected = editingTransitionName == name
                        val itemShape = RoundedCornerShape(6.dp)
                        val itemBackground = if (isSelected) {
                            MaterialTheme.colorScheme.selectedBackground
                        } else {
                            Color.Transparent
                        }
                        val itemBorderModifier = if (isSelected) {
                            Modifier.border(
                                BorderStroke(1.dp, MaterialTheme.colorScheme.selectedBorder),
                                itemShape
                            )
                        } else {
                            Modifier
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(itemShape)
                                .then(itemBorderModifier)
                                .background(itemBackground)
                                .tip(stringResource(Res.string.uistudio_transition_double_click_hint))
                                .combinedClickable(
                                    onClick = { onSelectTransition(name) },
                                    onDoubleClick = { onSelectTransition(name) }
                                )
                                .padding(
                                    horizontal = spacing.small,
                                    vertical = spacing.small
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayCircleFilled,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                }
                            )

                            Spacer(modifier = Modifier.width(spacing.small))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Spacer(modifier = Modifier.height(2.dp))

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "$itemCount 项 · ${formatDuration(maxEndSec)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )

                                    if (autoPlay) {
                                        Text(
                                            text = " · ${
                                                if (autoPlayRepeat == 0) "循环"
                                                else if (autoPlayRepeat > 1) "${autoPlayRepeat}次"
                                                else "自动"
                                            }",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            AppIconButton(
                                imageVector = Icons.Default.DeleteOutline,
                                onClick = { onDeleteTransition(name) },
                                tier = AppIconButtonTier.COMPACT,
                                contentDescription = stringResource(Res.string.uistudio_transition_delete_tip),
                                tooltip = stringResource(Res.string.uistudio_transition_delete_tip)
                            )
                        }
                    }
                }

                VerticalScrollbarAdapter(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight(),
                    scrollState = listState
                )
            }
        }
    }
}

/**
 * 纯 Kotlin 跨平台安全格式化秒数为带 2 位小数的文本（如 "0.30s"）。
 */
private fun formatDuration(sec: Float): String {
    val hundredths = (sec * 100).roundToInt()
    val s = hundredths / 100
    val rem = hundredths % 100
    val remStr = if (rem < 10) "0$rem" else "$rem"
    return "$s.${remStr}s"
}
