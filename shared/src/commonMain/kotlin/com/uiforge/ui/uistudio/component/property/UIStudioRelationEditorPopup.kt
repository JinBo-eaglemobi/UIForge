package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.uiforge.model.ui.BlockRelation
import com.uiforge.model.ui.BlockRelationRule
import com.uiforge.model.ui.RelationType
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppMenu
import com.uiforge.ui.component.AppMenuTier
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 8 行规则矩阵中每一行的配置模型。
 */
private data class RelationMatrixRowConfig(
    val label: String,
    val options: List<Pair<String, RelationType>?>,
    val allTypesInRow: List<RelationType>
)

/**
 * FairyGUI 关联规则浮层编辑器 (UIStudioRelationEditorPopup)。
 *
 * 1:1 对齐 FairyGUI 官方关联设置面板规范：
 * - 顶部右侧带「完成」关闭按钮；
 * - 前两行快速尺寸与居中关联设置（宽->宽、高->高、左右居中、上下居中）；
 * - 8 行规则矩阵（左/右/顶/底边缘吸附与延伸对齐，支持百分比模式切换）。
 *
 * @param expanded 是否展示浮层
 * @param onDismissRequest 关闭浮层请求回调
 * @param relation 当前正在编辑的目标关联对象
 * @param onRulesChanged 关联规则变更回调
 */
@Composable
fun UIStudioRelationEditorPopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    relation: BlockRelation,
    onRulesChanged: (List<BlockRelationRule>) -> Unit
) {
    val spacing = LocalAppSpacing.current

    val matrixRows = remember {
        listOf(
            RelationMatrixRowConfig(
                label = "左 ->",
                options = listOf(
                    "左" to RelationType.LEFT_LEFT,
                    "中" to RelationType.LEFT_CENTER,
                    "右" to RelationType.LEFT_RIGHT
                ),
                allTypesInRow = listOf(RelationType.LEFT_LEFT, RelationType.LEFT_CENTER, RelationType.LEFT_RIGHT)
            ),
            RelationMatrixRowConfig(
                label = "右 ->",
                options = listOf(
                    "左" to RelationType.RIGHT_LEFT,
                    "中" to RelationType.RIGHT_CENTER,
                    "右" to RelationType.RIGHT_RIGHT
                ),
                allTypesInRow = listOf(RelationType.RIGHT_LEFT, RelationType.RIGHT_CENTER, RelationType.RIGHT_RIGHT)
            ),
            RelationMatrixRowConfig(
                label = "顶 ->",
                options = listOf(
                    "顶" to RelationType.TOP_TOP,
                    "中" to RelationType.TOP_MIDDLE,
                    "底" to RelationType.TOP_BOTTOM
                ),
                allTypesInRow = listOf(RelationType.TOP_TOP, RelationType.TOP_MIDDLE, RelationType.TOP_BOTTOM)
            ),
            RelationMatrixRowConfig(
                label = "底 ->",
                options = listOf(
                    "顶" to RelationType.BOTTOM_TOP,
                    "中" to RelationType.BOTTOM_MIDDLE,
                    "底" to RelationType.BOTTOM_BOTTOM
                ),
                allTypesInRow = listOf(RelationType.BOTTOM_TOP, RelationType.BOTTOM_MIDDLE, RelationType.BOTTOM_BOTTOM)
            ),
            RelationMatrixRowConfig(
                label = "左延伸 ->",
                options = listOf(
                    "左" to RelationType.LEFT_EXT_LEFT,
                    null,
                    "右" to RelationType.LEFT_EXT_RIGHT
                ),
                allTypesInRow = listOf(RelationType.LEFT_EXT_LEFT, RelationType.LEFT_EXT_RIGHT)
            ),
            RelationMatrixRowConfig(
                label = "右延伸 ->",
                options = listOf(
                    "左" to RelationType.RIGHT_EXT_LEFT,
                    null,
                    "右" to RelationType.RIGHT_EXT_RIGHT
                ),
                allTypesInRow = listOf(RelationType.RIGHT_EXT_LEFT, RelationType.RIGHT_EXT_RIGHT)
            ),
            RelationMatrixRowConfig(
                label = "顶延伸 ->",
                options = listOf(
                    "顶" to RelationType.TOP_EXT_TOP,
                    null,
                    "底" to RelationType.TOP_EXT_BOTTOM
                ),
                allTypesInRow = listOf(RelationType.TOP_EXT_TOP, RelationType.TOP_EXT_BOTTOM)
            ),
            RelationMatrixRowConfig(
                label = "底延伸 ->",
                options = listOf(
                    "顶" to RelationType.BOTTOM_EXT_TOP,
                    null,
                    "底" to RelationType.BOTTOM_EXT_BOTTOM
                ),
                allTypesInRow = listOf(RelationType.BOTTOM_EXT_TOP, RelationType.BOTTOM_EXT_BOTTOM)
            )
        )
    }

    fun toggleRule(type: RelationType, relatedTypesInRow: List<RelationType>) {
        val existingRule = relation.rules.find { it.type == type }
        val newRules = if (existingRule != null) {
            relation.rules.filterNot { it.type == type }
        } else {
            val previousInRow = relation.rules.find { it.type in relatedTypesInRow }
            val usePercent = previousInRow?.usePercent ?: false
            relation.rules.filterNot { it.type in relatedTypesInRow } + BlockRelationRule(type = type, usePercent = usePercent)
        }
        onRulesChanged(newRules)
    }

    fun togglePercent(relatedTypesInRow: List<RelationType>) {
        val existing = relation.rules.find { it.type in relatedTypesInRow } ?: return
        val newRules = relation.rules.map { rule ->
            if (rule.type == existing.type) {
                rule.copy(usePercent = !rule.usePercent)
            } else {
                rule
            }
        }
        onRulesChanged(newRules)
    }

    AppMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        tier = AppMenuTier.WIDE,
        desiredContentWidth = 320.dp,
        headerContent = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.medium, vertical = spacing.small),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (relation.targetId == BlockRelation.CONTAINER_TARGET_ID) {
                        stringResource(Res.string.uistudio_relation_container)
                    } else {
                        relation.targetId
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                AppButton(
                    text = stringResource(Res.string.uistudio_relation_done),
                    tier = AppButtonTier.COMPACT,
                    variant = AppButtonVariant.PRIMARY,
                    onClick = onDismissRequest
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.small),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // ---------------- 前两行（每行两组快速设置） ----------------
            // 第 1 行：[宽 -> 宽] + [%] 与 [高 -> 高] + [%]
            val widthRule = relation.rules.find { it.type == RelationType.WIDTH }
            val heightRule = relation.rules.find { it.type == RelationType.HEIGHT }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.small),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EditorPairItem(
                    text = "宽 -> 宽",
                    isSelected = widthRule != null,
                    isPercentActive = widthRule?.usePercent == true,
                    onToggleRule = { toggleRule(RelationType.WIDTH, listOf(RelationType.WIDTH)) },
                    onTogglePercent = { togglePercent(listOf(RelationType.WIDTH)) },
                    modifier = Modifier.weight(1f)
                )
                EditorPairItem(
                    text = "高 -> 高",
                    isSelected = heightRule != null,
                    isPercentActive = heightRule?.usePercent == true,
                    onToggleRule = { toggleRule(RelationType.HEIGHT, listOf(RelationType.HEIGHT)) },
                    onTogglePercent = { togglePercent(listOf(RelationType.HEIGHT)) },
                    modifier = Modifier.weight(1f)
                )
            }

            // 第 2 行：[左右居中] + [%] 与 [上下居中] + [%]
            val centerHRule = relation.rules.find { it.type == RelationType.CENTER_H }
            val centerVRule = relation.rules.find { it.type == RelationType.CENTER_V }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.small),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EditorPairItem(
                    text = "左右居中",
                    isSelected = centerHRule != null,
                    isPercentActive = centerHRule?.usePercent == true,
                    onToggleRule = { toggleRule(RelationType.CENTER_H, listOf(RelationType.CENTER_H)) },
                    onTogglePercent = { togglePercent(listOf(RelationType.CENTER_H)) },
                    modifier = Modifier.weight(1f)
                )
                EditorPairItem(
                    text = "上下居中",
                    isSelected = centerVRule != null,
                    isPercentActive = centerVRule?.usePercent == true,
                    onToggleRule = { toggleRule(RelationType.CENTER_V, listOf(RelationType.CENTER_V)) },
                    onTogglePercent = { togglePercent(listOf(RelationType.CENTER_V)) },
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            )

            // ---------------- 8 行规则矩阵 ----------------
            matrixRows.forEach { rowConfig ->
                val activeRule = relation.rules.find { it.type in rowConfig.allTypesInRow }
                val isPercentActive = activeRule?.usePercent == true
                val hasActiveRule = activeRule != null

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = rowConfig.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(62.dp),
                        textAlign = TextAlign.Start
                    )

                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        rowConfig.options.forEach { opt ->
                            if (opt != null) {
                                val (optText, optType) = opt
                                val isSelected = activeRule?.type == optType
                                RuleButton(
                                    text = optText,
                                    isSelected = isSelected,
                                    onClick = { toggleRule(optType, rowConfig.allTypesInRow) },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(24.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    PercentButton(
                        isPercentActive = isPercentActive,
                        hasActiveRuleInRow = hasActiveRule,
                        onClick = { togglePercent(rowConfig.allTypesInRow) }
                    )
                }
            }
        }
    }
}

/**
 * 组内包含规则按钮与百分比切换按钮的水平排列单元。
 */
@Composable
private fun EditorPairItem(
    text: String,
    isSelected: Boolean,
    isPercentActive: Boolean,
    onToggleRule: () -> Unit,
    onTogglePercent: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        RuleButton(
            text = text,
            isSelected = isSelected,
            onClick = onToggleRule,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(4.dp))
        PercentButton(
            isPercentActive = isPercentActive,
            hasActiveRuleInRow = isSelected,
            onClick = onTogglePercent
        )
    }
}

/**
 * 单个规则切换按钮，高亮与未选中状态遵循 Design Tokens 工业规范。
 */
@Composable
private fun RuleButton(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(4.dp)
    val bgColor = if (isSelected) {
        MaterialTheme.colorScheme.selectedBackground
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
    }
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.selectedBorder
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
    }
    val contentColor = if (isSelected) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 0.8f else 0.35f)
    }

    Box(
        modifier = modifier
            .height(24.dp)
            .clip(shape)
            .background(bgColor)
            .border(BorderStroke(1.dp, borderColor), shape)
            .then(
                if (enabled) Modifier.clickable(onClick = onClick) else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
            color = contentColor,
            maxLines = 1
        )
    }
}

/**
 * 单行百分比开关按钮。
 */
@Composable
private fun PercentButton(
    isPercentActive: Boolean,
    hasActiveRuleInRow: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    RuleButton(
        text = "%",
        isSelected = isPercentActive,
        enabled = hasActiveRuleInRow,
        onClick = onClick,
        modifier = modifier.width(26.dp)
    )
}
