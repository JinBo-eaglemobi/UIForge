package com.uiforge.ui.sandbox.component

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.model.controller.ControllerBindingRole
import com.uiforge.model.sandbox.SandboxLayoutNode
import com.uiforge.model.sandbox.SandboxLayoutPage
import com.uiforge.model.sandbox.SandboxRelationCategory
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.cardBackground
import com.uiforge.ui.theme.sandboxControllerBadge
import com.uiforge.ui.theme.sandboxFrameColor
import com.uiforge.ui.theme.sandboxMissingAsset
import com.uiforge.ui.theme.sandboxRelationBadge
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.theme.success
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.sandbox_asset_source_atlas
import uiforge.composeapp.generated.resources.sandbox_asset_source_color
import uiforge.composeapp.generated.resources.sandbox_asset_source_file
import uiforge.composeapp.generated.resources.sandbox_asset_status_missing
import uiforge.composeapp.generated.resources.sandbox_card_asset
import uiforge.composeapp.generated.resources.sandbox_card_controllers
import uiforge.composeapp.generated.resources.sandbox_card_geometry
import uiforge.composeapp.generated.resources.sandbox_card_properties
import uiforge.composeapp.generated.resources.sandbox_card_relations
import uiforge.composeapp.generated.resources.sandbox_controller_driven_label
import uiforge.composeapp.generated.resources.sandbox_controller_no_bindings
import uiforge.composeapp.generated.resources.sandbox_controller_page_col
import uiforge.composeapp.generated.resources.sandbox_controller_prop_switch_target
import uiforge.composeapp.generated.resources.sandbox_controller_prop_visibility
import uiforge.composeapp.generated.resources.sandbox_controller_state_hidden
import uiforge.composeapp.generated.resources.sandbox_controller_state_visible
import uiforge.composeapp.generated.resources.sandbox_controller_trigger_label
import uiforge.composeapp.generated.resources.sandbox_controller_value_col
import uiforge.composeapp.generated.resources.sandbox_json_collapse_all
import uiforge.composeapp.generated.resources.sandbox_json_copied
import uiforge.composeapp.generated.resources.sandbox_json_expand_all
import uiforge.composeapp.generated.resources.sandbox_layout_asset_inline_color
import uiforge.composeapp.generated.resources.sandbox_layout_asset_located
import uiforge.composeapp.generated.resources.sandbox_layout_asset_missing_detail
import uiforge.composeapp.generated.resources.sandbox_layout_inspector_title
import uiforge.composeapp.generated.resources.sandbox_layout_select_tip
import uiforge.composeapp.generated.resources.sandbox_prop_alpha
import uiforge.composeapp.generated.resources.sandbox_prop_asset_url
import uiforge.composeapp.generated.resources.sandbox_prop_atlas_region
import uiforge.composeapp.generated.resources.sandbox_prop_container
import uiforge.composeapp.generated.resources.sandbox_prop_fill_color
import uiforge.composeapp.generated.resources.sandbox_prop_id
import uiforge.composeapp.generated.resources.sandbox_prop_no
import uiforge.composeapp.generated.resources.sandbox_prop_pos
import uiforge.composeapp.generated.resources.sandbox_prop_size
import uiforge.composeapp.generated.resources.sandbox_prop_size_grid
import uiforge.composeapp.generated.resources.sandbox_prop_type
import uiforge.composeapp.generated.resources.sandbox_prop_visible
import uiforge.composeapp.generated.resources.sandbox_prop_yes
import uiforge.composeapp.generated.resources.sandbox_relation_anchor
import uiforge.composeapp.generated.resources.sandbox_relation_none
import uiforge.composeapp.generated.resources.sandbox_relation_parent
import uiforge.composeapp.generated.resources.sandbox_relation_src_ref
import uiforge.composeapp.generated.resources.sandbox_relation_transition
import uiforge.composeapp.generated.resources.sandbox_relation_transition_summary
import uiforge.composeapp.generated.resources.sandbox_src_open_btn

/**
 * 沙盒右侧规范化结构化只读检查器面板。
 *
 * 将选中图元的几何数据、资产绑定、父子/引用/动效关联、控制器操控属性变化矩阵
 * 与控件专属业务属性拆分为多张可折叠结构化卡片呈现，消除纯文本整段堆砌。
 */
@Composable
fun SandboxLayoutInspectorSidebar(
    page: SandboxLayoutPage,
    selectedNode: SandboxLayoutNode?,
    activeControllerPages: Map<String, Int>,
    onSelectNode: (String?) -> Unit,
    onSelectControllerPage: (String, Int) -> Unit,
    onOpenExternalSrc: (SandboxLayoutNode) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val copy = rememberClipboardAction()
    val copiedToast = stringResource(Res.string.sandbox_json_copied)
    val scrollState = rememberScrollState()

    val missingColor = MaterialTheme.colorScheme.sandboxMissingAsset
    val controllerColor = MaterialTheme.colorScheme.sandboxControllerBadge
    val relationColor = MaterialTheme.colorScheme.sandboxRelationBadge

    var geometryExpanded by remember { mutableStateOf(true) }
    var assetExpanded by remember { mutableStateOf(true) }
    var relationsExpanded by remember { mutableStateOf(true) }
    var controllersExpanded by remember { mutableStateOf(true) }
    var propsExpanded by remember { mutableStateOf(true) }

    val areAllExpanded = geometryExpanded && assetExpanded && relationsExpanded && controllersExpanded && propsExpanded

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(spacing.small)) {
            // 顶部标题栏 + 全局一键折叠/展开所有卡片按钮
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(Res.string.sandbox_layout_inspector_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                AppIconButton(
                    onClick = {
                        val next = !areAllExpanded
                        geometryExpanded = next
                        assetExpanded = next
                        relationsExpanded = next
                        controllersExpanded = next
                        propsExpanded = next
                    },
                    imageVector = if (areAllExpanded) Icons.Default.UnfoldLess else Icons.Default.UnfoldMore,
                    tooltip = if (areAllExpanded) {
                        stringResource(Res.string.sandbox_json_collapse_all)
                    } else {
                        stringResource(Res.string.sandbox_json_expand_all)
                    },
                    tier = AppIconButtonTier.COMPACT
                )
            }

            Spacer(modifier = Modifier.height(spacing.extraSmall))

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(end = spacing.sandboxTreeScrollbarClearance)
                ) {
                    if (selectedNode == null) {
                        Surface(
                            color = MaterialTheme.colorScheme.cardBackground,
                            border = BorderStroke(
                                spacing.sandboxThinBorderWidth,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            ),
                            shape = AppShapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(Res.string.sandbox_layout_select_tip),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(spacing.small)
                            )
                        }

                        if (page.controllers.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(spacing.small))
                            SandboxInspectorCard(
                                title = stringResource(Res.string.sandbox_card_controllers),
                                badgeText = "${page.controllers.size}",
                                badgeColor = controllerColor,
                                expanded = controllersExpanded,
                                onToggleExpand = { controllersExpanded = !controllersExpanded }
                            ) {
                                page.controllers.forEach { ctrl ->
                                    val activeIdx = activeControllerPages[ctrl.name] ?: ctrl.selectedIndex
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(AppShapes.extraSmall)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f))
                                            .padding(spacing.extraSmall)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Tune,
                                                contentDescription = null,
                                                tint = controllerColor,
                                                modifier = Modifier.size(spacing.iconMicroSize)
                                            )
                                            Text(
                                                text = ctrl.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = controllerColor
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            ctrl.pages.forEach { p ->
                                                val isActive = p.index == activeIdx
                                                Surface(
                                                    color = if (isActive) {
                                                        controllerColor.copy(alpha = 0.2f)
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                                    },
                                                    border = BorderStroke(
                                                        spacing.sandboxThinBorderWidth,
                                                        if (isActive) controllerColor else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                                    ),
                                                    shape = AppShapes.extraSmall,
                                                    modifier = Modifier.clickable { onSelectControllerPage(ctrl.name, p.index) }
                                                ) {
                                                    Text(
                                                        text = "[${p.index}] ${p.name}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (isActive) controllerColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(
                                                            horizontal = spacing.sandboxBadgePaddingH,
                                                            vertical = spacing.sandboxBadgePaddingV
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // 选中节点头牌 + 外部 src 快捷打开按钮
                        Surface(
                            color = MaterialTheme.colorScheme.cardBackground,
                            border = BorderStroke(
                                spacing.sandboxThinBorderWidth,
                                MaterialTheme.colorScheme.selectedBorder.copy(alpha = 0.55f)
                            ),
                            shape = AppShapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                                modifier = Modifier.padding(spacing.small)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                ) {
                                    val typeTint = MaterialTheme.colorScheme.sandboxFrameColor(selectedNode.nodeType)
                                    Surface(
                                        color = typeTint.copy(alpha = 0.16f),
                                        shape = AppShapes.extraSmall
                                    ) {
                                        Text(
                                            text = selectedNode.nodeType.uppercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = typeTint,
                                            modifier = Modifier.padding(
                                                horizontal = spacing.sandboxBadgePaddingH,
                                                vertical = spacing.sandboxBadgePaddingV
                                            )
                                        )
                                    }
                                    Text(
                                        text = selectedNode.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                val hasExternalSrc = !selectedNode.externalSrc.isNullOrBlank() ||
                                    !selectedNode.targetPageId.isNullOrBlank()
                                if (hasExternalSrc) {
                                    AppButton(
                                        onClick = { onOpenExternalSrc(selectedNode) },
                                        text = stringResource(Res.string.sandbox_src_open_btn),
                                        icon = Icons.AutoMirrored.Filled.OpenInNew,
                                        tier = AppButtonTier.COMPACT,
                                        variant = AppButtonVariant.TONAL,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(spacing.small))

                        // 卡片 1：基础与几何参数
                        val abs = selectedNode.absBounds
                        SandboxInspectorCard(
                            title = stringResource(Res.string.sandbox_card_geometry),
                            expanded = geometryExpanded,
                            onToggleExpand = { geometryExpanded = !geometryExpanded }
                        ) {
                            SandboxInspectorPropRow(
                                label = stringResource(Res.string.sandbox_prop_id),
                                value = selectedNode.id,
                                monospace = true,
                                onCopy = { copy(selectedNode.id, copiedToast) }
                            )
                            SandboxInspectorPropRow(
                                label = stringResource(Res.string.sandbox_prop_type),
                                value = selectedNode.nodeType
                            )
                            SandboxInspectorPropRow(
                                label = stringResource(Res.string.sandbox_prop_pos),
                                value = "${abs.left.toInt()} , ${abs.top.toInt()}",
                                monospace = true
                            )
                            SandboxInspectorPropRow(
                                label = stringResource(Res.string.sandbox_prop_size),
                                value = "${abs.width.toInt()} × ${abs.height.toInt()}",
                                monospace = true
                            )
                            SandboxInspectorPropRow(
                                label = stringResource(Res.string.sandbox_prop_alpha),
                                value = selectedNode.alpha.toString(),
                                monospace = true
                            )
                            SandboxInspectorPropRow(
                                label = stringResource(Res.string.sandbox_prop_visible),
                                value = stringResource(if (selectedNode.isVisible) Res.string.sandbox_prop_yes else Res.string.sandbox_prop_no),
                                valueColor = if (selectedNode.isVisible) MaterialTheme.colorScheme.success else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (selectedNode.isPureContainer) {
                                SandboxInspectorPropRow(
                                    label = stringResource(Res.string.sandbox_prop_container),
                                    value = stringResource(Res.string.sandbox_prop_yes)
                                )
                            }
                        }

                        // 卡片 2：资产与切片绑定
                        val hasAssetCard = !selectedNode.assetUrl.isNullOrBlank() ||
                            !selectedNode.backgroundColorHex.isNullOrBlank() ||
                            !selectedNode.sizeGrid.isNullOrBlank() ||
                            selectedNode.expectsAsset
                        if (hasAssetCard) {
                            val resolution = selectedNode.assetResolution
                            val isFound = resolution != null && resolution.isFound
                            val badgeColor = when {
                                selectedNode.isAssetMissing -> missingColor
                                isFound -> MaterialTheme.colorScheme.success
                                else -> MaterialTheme.colorScheme.primary
                            }
                            val badgeLabel = when {
                                selectedNode.isAssetMissing -> stringResource(Res.string.sandbox_asset_status_missing)
                                isFound -> if (resolution.atlasRegion != null) {
                                    stringResource(Res.string.sandbox_asset_source_atlas)
                                } else {
                                    stringResource(Res.string.sandbox_asset_source_file)
                                }
                                else -> stringResource(Res.string.sandbox_asset_source_color)
                            }

                            SandboxInspectorCard(
                                title = stringResource(Res.string.sandbox_card_asset),
                                badgeText = badgeLabel,
                                badgeColor = badgeColor,
                                expanded = assetExpanded,
                                onToggleExpand = { assetExpanded = !assetExpanded }
                            ) {
                                selectedNode.assetUrl?.takeIf { it.isNotBlank() }?.let { reqUrl ->
                                    val statusDesc = if (isFound) {
                                        stringResource(Res.string.sandbox_layout_asset_located, resolution.resolvedPath
                                            ?: reqUrl)
                                    } else {
                                        stringResource(Res.string.sandbox_layout_asset_missing_detail, reqUrl)
                                    }
                                    SandboxInspectorPropRow(
                                        label = stringResource(Res.string.sandbox_prop_asset_url),
                                        value = reqUrl,
                                        valueColor = if (isFound) MaterialTheme.colorScheme.onSurface else missingColor,
                                        monospace = true,
                                        onCopy = { copy(reqUrl, copiedToast) }
                                    )
                                    Text(
                                        text = statusDesc,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isFound) MaterialTheme.colorScheme.success else missingColor
                                    )
                                }
                                resolution?.atlasRegion?.let { region ->
                                    SandboxInspectorPropRow(
                                        label = stringResource(Res.string.sandbox_prop_atlas_region),
                                        value = "(${region.left.toInt()}, ${region.top.toInt()}) ${region.width.toInt()}×${region.height.toInt()}",
                                        monospace = true
                                    )
                                }
                                selectedNode.sizeGrid?.takeIf { it.isNotBlank() }?.let { grid ->
                                    SandboxInspectorPropRow(
                                        label = stringResource(Res.string.sandbox_prop_size_grid),
                                        value = grid,
                                        monospace = true
                                    )
                                }
                                selectedNode.backgroundColorHex?.takeIf { it.isNotBlank() }?.let { hex ->
                                    SandboxInspectorPropRow(
                                        label = stringResource(Res.string.sandbox_prop_fill_color),
                                        value = stringResource(Res.string.sandbox_layout_asset_inline_color, hex),
                                        monospace = true
                                    )
                                }
                            }
                        }

                        // 卡片 3：关联与引用关系
                        SandboxInspectorCard(
                            title = stringResource(Res.string.sandbox_card_relations),
                            badgeText = if (selectedNode.relations.isNotEmpty()) "${selectedNode.relations.size}" else null,
                            badgeColor = relationColor,
                            expanded = relationsExpanded,
                            onToggleExpand = { relationsExpanded = !relationsExpanded }
                        ) {
                            if (selectedNode.relations.isEmpty()) {
                                Text(
                                    text = stringResource(Res.string.sandbox_relation_none),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                selectedNode.relations.forEach { rel ->
                                    val catLabel = when (rel.category) {
                                        SandboxRelationCategory.PARENT -> stringResource(Res.string.sandbox_relation_parent)
                                        SandboxRelationCategory.CHILD_REF -> stringResource(Res.string.sandbox_relation_src_ref)
                                        SandboxRelationCategory.TRANSITION -> stringResource(Res.string.sandbox_relation_transition)
                                        SandboxRelationCategory.ANCHOR_RELATION -> stringResource(Res.string.sandbox_relation_anchor)
                                    }
                                    val clickableNav = rel.navigableNodeId != null ||
                                        rel.category == SandboxRelationCategory.CHILD_REF

                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                                        border = BorderStroke(
                                            spacing.sandboxThinBorderWidth,
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                        ),
                                        shape = AppShapes.extraSmall,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .let { base ->
                                                if (clickableNav) {
                                                    base.clickable {
                                                        if (rel.navigableNodeId != null) {
                                                            onSelectNode(rel.navigableNodeId)
                                                        } else if (rel.category == SandboxRelationCategory.CHILD_REF) {
                                                            onOpenExternalSrc(selectedNode)
                                                        }
                                                    }
                                                } else base
                                            }
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(spacing.sandboxTreeRowSpacing),
                                            modifier = Modifier.padding(
                                                horizontal = spacing.sandboxBadgePaddingH,
                                                vertical = spacing.sandboxBadgePaddingV
                                            )
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                            ) {
                                                Surface(
                                                    color = relationColor.copy(alpha = 0.16f),
                                                    shape = AppShapes.extraSmall
                                                ) {
                                                    Text(
                                                        text = catLabel,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = relationColor,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(
                                                            horizontal = spacing.sandboxBadgePaddingH,
                                                            vertical = spacing.sandboxBadgePaddingV
                                                        )
                                                    )
                                                }
                                                Text(
                                                    text = rel.targetName,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = if (clickableNav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            if (rel.summary.isNotBlank()) {
                                                val displaySummary = if (rel.category == SandboxRelationCategory.TRANSITION) {
                                                    val itemCount = rel.summary.toIntOrNull()
                                                    if (itemCount != null) {
                                                        stringResource(Res.string.sandbox_relation_transition_summary, itemCount)
                                                    } else {
                                                        rel.summary
                                                    }
                                                } else {
                                                    rel.summary
                                                }
                                                Text(
                                                    text = displaySummary,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 卡片 4：控制器绑定与属性变化矩阵
                        SandboxInspectorCard(
                            title = stringResource(Res.string.sandbox_card_controllers),
                            badgeText = if (selectedNode.controllerBindings.isNotEmpty()) "${selectedNode.controllerBindings.size}" else null,
                            badgeColor = controllerColor,
                            expanded = controllersExpanded,
                            onToggleExpand = { controllersExpanded = !controllersExpanded }
                        ) {
                            if (selectedNode.controllerBindings.isEmpty()) {
                                Text(
                                    text = stringResource(Res.string.sandbox_controller_no_bindings),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                selectedNode.controllerBindings.forEach { binding ->
                                    val roleLabel = when (binding.role) {
                                        ControllerBindingRole.TRIGGER_SWITCH -> stringResource(Res.string.sandbox_controller_trigger_label)
                                        ControllerBindingRole.CONTROLLED_BY -> stringResource(Res.string.sandbox_controller_driven_label)
                                    }
                                    val ctrlDef = page.controllers.find { it.name == binding.controllerName }
                                    val activePageIdx = activeControllerPages[binding.controllerName] ?: ctrlDef?.selectedIndex
                                    val propDisplayLabel = when (binding.propertyLabel) {
                                        "gearDisplay" -> stringResource(Res.string.sandbox_controller_prop_visibility)
                                        "controller.switch" -> stringResource(Res.string.sandbox_controller_prop_switch_target)
                                        else -> binding.propertyLabel
                                    }

                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                                        border = BorderStroke(
                                            spacing.sandboxThinBorderWidth,
                                            controllerColor.copy(alpha = 0.35f)
                                        ),
                                        shape = AppShapes.extraSmall,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                                            modifier = Modifier.padding(spacing.extraSmall)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                            ) {
                                                Surface(
                                                    color = controllerColor.copy(alpha = 0.18f),
                                                    shape = AppShapes.extraSmall
                                                ) {
                                                    Text(
                                                        text = roleLabel,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = controllerColor,
                                                        modifier = Modifier.padding(
                                                            horizontal = spacing.sandboxBadgePaddingH,
                                                            vertical = spacing.sandboxBadgePaddingV
                                                        )
                                                    )
                                                }
                                                Text(
                                                    text = "${binding.controllerName} · $propDisplayLabel",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }

                                            // 控制器状态页属性变化表格头
                                            if (binding.pageValues.isNotEmpty()) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text(
                                                        text = stringResource(Res.string.sandbox_controller_page_col),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.weight(0.42f)
                                                    )
                                                    Text(
                                                        text = stringResource(Res.string.sandbox_controller_value_col),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.weight(0.58f)
                                                    )
                                                }
                                                binding.pageValues.forEach { (pageIdx, propVal) ->
                                                    val pageMeta = ctrlDef?.pages?.find { it.index == pageIdx }
                                                    val displayPageKey = if (pageMeta != null) "[${pageMeta.index}] ${pageMeta.name}" else "[$pageIdx]"
                                                    val isCurrent = activePageIdx != null && pageIdx == activePageIdx
                                                    val localizedVal = when (propVal) {
                                                        "VISIBLE" -> stringResource(Res.string.sandbox_controller_state_visible)
                                                        "HIDDEN" -> stringResource(Res.string.sandbox_controller_state_hidden)
                                                        "ACTIVE" -> stringResource(Res.string.sandbox_prop_yes)
                                                        else -> propVal
                                                    }

                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(AppShapes.extraSmall)
                                                            .background(
                                                                if (isCurrent) MaterialTheme.colorScheme.selectedBackground
                                                                else MaterialTheme.colorScheme.surfaceContainerLow
                                                            )
                                                            .let { rowMod ->
                                                                if (ctrlDef != null) {
                                                                    rowMod.clickable { onSelectControllerPage(ctrlDef.name, pageIdx) }
                                                                } else rowMod
                                                            }
                                                            .padding(
                                                                horizontal = spacing.sandboxBadgePaddingH,
                                                                vertical = spacing.sandboxBadgePaddingV
                                                            )
                                                    ) {
                                                        Text(
                                                            text = displayPageKey,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                                            color = if (isCurrent) controllerColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(0.42f)
                                                        )
                                                        Text(
                                                            text = localizedVal,
                                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(0.58f)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 卡片 5：控件专属业务属性（全结构化键值对）
                        if (selectedNode.rawProps.isNotEmpty()) {
                            SandboxInspectorCard(
                                title = stringResource(Res.string.sandbox_card_properties),
                                badgeText = "${selectedNode.rawProps.size}",
                                expanded = propsExpanded,
                                onToggleExpand = { propsExpanded = !propsExpanded }
                            ) {
                                selectedNode.rawProps.forEach { (k, v) ->
                                    SandboxInspectorPropRow(
                                        label = k,
                                        value = v,
                                        monospace = v.startsWith("#") || v.toDoubleOrNull() != null
                                    )
                                }
                            }
                        }
                    }
                }

                VerticalScrollbarAdapter(
                    scrollState = scrollState,
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                )
            }
        }
    }
}
