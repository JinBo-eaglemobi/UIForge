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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FilterCenterFocus
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.model.ui.BlockRelation
import com.uiforge.model.ui.BlockRelationRule
import com.uiforge.model.ui.RelationType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.AppMenu
import com.uiforge.ui.component.AppMenuItemRow
import com.uiforge.ui.component.AppMenuTier
import com.uiforge.ui.component.InspectorSectionHeader
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * UI Studio 属性栏「关联」系统配置区块。
 *
 * 遵循 FairyGUI 关联规则交互范式：
 * 1. 始终呈现或优先排布「容器」关联选项（支持一键居中、一键铺满与删除）；
 * 2. 支持对其他兄弟元件的关联规则添加、编辑与删除；
 * 3. 支持全局关联规则的快速复制与粘贴；
 * 4. 点击已选规则摘要框可展开 8 行关联规则矩阵浮层编辑器 [UIStudioRelationEditorPopup]。
 *
 * @param block 当前选中的图元数据对象
 * @param availableTargets 当前可选的关联目标列表 (Pair<targetId, targetName>)
 * @param hasCopiedRelations 剪贴板中是否存在已复制的关联规则
 * @param onRelationsChanged 关联配置发生修改时的外部回调
 * @param onCopyRelations 复制当前图元关联规则的回调
 * @param onPasteRelations 粘贴已复制关联规则到当前图元的回调
 * @param modifier 外部修饰符
 */
@Composable
fun UIStudioRelationsSection(
    block: UIStudioBlock,
    availableTargets: List<Pair<String, String>>,
    hasCopiedRelations: Boolean,
    onRelationsChanged: (List<BlockRelation>) -> Unit,
    onCopyRelations: () -> Unit,
    onPasteRelations: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    var isExpanded by remember { mutableStateOf(true) }
    var activeEditorTargetId by remember { mutableStateOf<String?>(null) }
    var showAddTargetMenu by remember { mutableStateOf(false) }

    // 总是确保能快捷操作「容器」：若 block.relations 为空或无容器项，则在首行放置一条空容器草稿
    val displayRelations = remember(block.relations) {
        if (block.relations.any { it.targetId == BlockRelation.CONTAINER_TARGET_ID }) {
            block.relations
        } else {
            listOf(BlockRelation(targetId = BlockRelation.CONTAINER_TARGET_ID, rules = emptyList())) + block.relations
        }
    }

    // 更新特定目标的关联规则列表
    fun updateRelationRules(targetId: String, newRules: List<BlockRelationRule>) {
        val exists = block.relations.any { it.targetId == targetId }
        val updated = if (exists) {
            block.relations.map { rel ->
                if (rel.targetId == targetId) rel.copy(rules = newRules) else rel
            }
        } else {
            if (newRules.isNotEmpty()) {
                listOf(BlockRelation(targetId, newRules)) + block.relations
            } else {
                block.relations
            }
        }
        onRelationsChanged(updated)
    }

    // 候选目标：排除自身以及已在 relations 中定义的目标
    val candidateTargets = remember(availableTargets, block.id, block.relations) {
        availableTargets.filter { (id, _) ->
            id != block.id && block.relations.none { it.targetId == id }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
    ) {
        // ---------------- 1. 区块折叠标题栏 ----------------
        InspectorSectionHeader(
            title = stringResource(Res.string.uistudio_relation_section_title),
            isExpanded = isExpanded,
            onToggle = { isExpanded = !isExpanded }
        )

        if (isExpanded) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                // ---------------- 2. 关联条目列表 ----------------
                displayRelations.forEach { relation ->
                    val isContainer = relation.targetId == BlockRelation.CONTAINER_TARGET_ID
                    val targetName = if (isContainer) {
                        stringResource(Res.string.uistudio_relation_container)
                    } else {
                        availableTargets.find { it.first == relation.targetId }?.second ?: relation.targetId
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(6.dp)
                            )
                            .border(
                                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                                RoundedCornerShape(6.dp)
                            )
                            .padding(spacing.small),
                        verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                    ) {
                        // 条目头部：图标 + 目标标识 + 快捷操作按钮
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Link,
                                contentDescription = null,
                                modifier = Modifier.size(spacing.iconInlineSize),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.width(spacing.extraSmall))

                            if (isContainer) {
                                Text(
                                    text = targetName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFF59E0B)
                                )
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                ) {
                                    Text(
                                        text = targetName,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.weight(1f))

                            // 若为容器目标，额外提供居中与铺满快捷按钮
                            if (isContainer) {
                                AppIconButton(
                                    imageVector = Icons.Default.FilterCenterFocus,
                                    tooltip = stringResource(Res.string.uistudio_relation_center_tip),
                                    tier = AppIconButtonTier.MICRO,
                                    variant = AppIconButtonVariant.GHOST,
                                    onClick = {
                                        val hasCenter = relation.rules.any { it.type == RelationType.CENTER_H } &&
                                                relation.rules.any { it.type == RelationType.CENTER_V }
                                        val newRules = if (hasCenter) {
                                            relation.rules.filterNot {
                                                it.type == RelationType.CENTER_H || it.type == RelationType.CENTER_V
                                            }
                                        } else {
                                            val filtered = relation.rules.filterNot {
                                                it.type == RelationType.CENTER_H || it.type == RelationType.CENTER_V
                                            }
                                            filtered + listOf(
                                                BlockRelationRule(RelationType.CENTER_H),
                                                BlockRelationRule(RelationType.CENTER_V)
                                            )
                                        }
                                        updateRelationRules(relation.targetId, newRules)
                                    }
                                )

                                Spacer(modifier = Modifier.width(2.dp))

                                AppIconButton(
                                    imageVector = Icons.Default.FitScreen,
                                    tooltip = stringResource(Res.string.uistudio_relation_fill_tip),
                                    tier = AppIconButtonTier.MICRO,
                                    variant = AppIconButtonVariant.GHOST,
                                    onClick = {
                                        val hasFill = relation.rules.any { it.type == RelationType.WIDTH } &&
                                                relation.rules.any { it.type == RelationType.HEIGHT }
                                        val newRules = if (hasFill) {
                                            relation.rules.filterNot {
                                                it.type == RelationType.WIDTH || it.type == RelationType.HEIGHT
                                            }
                                        } else {
                                            val filtered = relation.rules.filterNot {
                                                it.type == RelationType.WIDTH || it.type == RelationType.HEIGHT
                                            }
                                            filtered + listOf(
                                                BlockRelationRule(RelationType.WIDTH),
                                                BlockRelationRule(RelationType.HEIGHT)
                                            )
                                        }
                                        updateRelationRules(relation.targetId, newRules)
                                    }
                                )

                                Spacer(modifier = Modifier.width(2.dp))
                            }

                            // 删除按钮 (×)
                            AppIconButton(
                                imageVector = Icons.Default.Close,
                                tooltip = stringResource(Res.string.uistudio_relation_delete_tip),
                                tier = AppIconButtonTier.MICRO,
                                variant = AppIconButtonVariant.GHOST,
                                onClick = {
                                    val updated = block.relations.filterNot { it.targetId == relation.targetId }
                                    onRelationsChanged(updated)
                                    if (activeEditorTargetId == relation.targetId) {
                                        activeEditorTargetId = null
                                    }
                                }
                            )
                        }

                        // 下方全宽下拉规则摘要触发框
                        val summaryText = if (relation.rules.isEmpty()) {
                            stringResource(Res.string.uistudio_relation_undefined)
                        } else {
                            relation.rules.joinToString("，") { rule ->
                                val label = rule.type.label
                                if (rule.usePercent) "$label(%)" else label
                            }
                        }

                        Box(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f))
                                    .border(
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                        RoundedCornerShape(4.dp)
                                    )
                                    .clickable {
                                        activeEditorTargetId = if (activeEditorTargetId == relation.targetId) null else relation.targetId
                                    }
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = summaryText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (relation.rules.isEmpty()) {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(spacing.iconInlineSize),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // 关联规则 8 行矩阵浮层编辑器
                            UIStudioRelationEditorPopup(
                                expanded = activeEditorTargetId == relation.targetId,
                                onDismissRequest = { activeEditorTargetId = null },
                                relation = relation,
                                onRulesChanged = { newRules ->
                                    updateRelationRules(relation.targetId, newRules)
                                }
                            )
                        }
                    }
                }

                // ---------------- 3. 底部紧凑操作按钮行 ----------------
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // + 对其他元件
                    Box(modifier = Modifier.weight(1f)) {
                        AppButton(
                            text = stringResource(Res.string.uistudio_relation_add_other),
                            icon = Icons.Default.Add,
                            tier = AppButtonTier.COMPACT,
                            variant = AppButtonVariant.OUTLINED,
                            enabled = candidateTargets.isNotEmpty(),
                            onClick = { showAddTargetMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        )

                        AppMenu(
                            expanded = showAddTargetMenu,
                            onDismissRequest = { showAddTargetMenu = false },
                            tier = AppMenuTier.COMPACT
                        ) {
                            candidateTargets.forEach { (targetId, targetName) ->
                                AppMenuItemRow(
                                    title = targetName,
                                    onClick = {
                                        showAddTargetMenu = false
                                        onRelationsChanged(block.relations + BlockRelation(targetId, emptyList()))
                                        activeEditorTargetId = targetId
                                    }
                                )
                            }
                        }
                    }

                    // 复制
                    AppButton(
                        text = stringResource(Res.string.uistudio_relation_copy),
                        icon = Icons.Default.ContentCopy,
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.OUTLINED,
                        enabled = block.relations.isNotEmpty(),
                        onClick = onCopyRelations,
                        modifier = Modifier.weight(1f)
                    )

                    // 粘贴
                    AppButton(
                        text = stringResource(Res.string.uistudio_relation_paste),
                        icon = Icons.Default.ContentPaste,
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.OUTLINED,
                        enabled = hasCopiedRelations,
                        onClick = onPasteRelations,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
