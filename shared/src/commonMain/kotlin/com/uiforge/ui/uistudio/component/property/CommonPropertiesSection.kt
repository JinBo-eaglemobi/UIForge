package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.model.ui.ColorFilterConfig
import com.uiforge.model.ui.CommonElementProperties
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.DropdownInputField
import com.uiforge.ui.component.InspectorPropRow
import com.uiforge.ui.component.InspectorSectionHeader
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 通用组件属性段（包含「效果」与「其它」子面板）。
 *
 * 依据 FairyGUI / UI Studio 属性规范，管理所有 UI 图元共有的混合模式 (BlendMode)、
 * 颜色调整滤镜 (Color Filter) 与开发者自定义扩展数据 (Custom Data)。
 *
 * @param common 通用元素属性配置
 * @param onCommonChanged 属性发生变动时的外部状态更新回调
 * @param modifier 外部修饰符
 */
@Composable
fun CommonPropertiesSection(
    common: CommonElementProperties,
    onCommonChanged: (CommonElementProperties) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val dynamicBodyStyle = if (spacing.isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
    var isEffectExpanded by remember { mutableStateOf(true) }
    var isOtherExpanded by remember { mutableStateOf(true) }
    var showColorFilterMenu by remember { mutableStateOf(false) }

    val blendOptions = remember {
        listOf("Normal", "None", "Add", "Multiply", "Screen")
    }

    val filterNoneLabel = stringResource(Res.string.filter_none)
    val filterColorLabel = stringResource(Res.string.filter_change_color)
    val filterOptions = remember(filterNoneLabel, filterColorLabel) {
        listOf(
            false to filterNoneLabel,
            true to filterColorLabel
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
    ) {
        // ---------------- 1. 「效果」区域 ----------------
        InspectorSectionHeader(
            title = stringResource(Res.string.prop_effect),
            isExpanded = isEffectExpanded,
            onToggle = { isEffectExpanded = !isEffectExpanded }
        )

        if (isEffectExpanded) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
            ) {
                // (1) BlendMode 下拉列表
                val currentBlend = blendOptions.find { it.equals(common.blendMode, ignoreCase = true) } ?: "Normal"
                InspectorPropRow(
                    label = stringResource(Res.string.blend_mode),
                    tooltip = "图元渲染混合模式 (Blend Mode)"
                ) {
                    DropdownInputField(
                        value = currentBlend,
                        onValueChange = {},
                        items = blendOptions,
                        onItemSelected = { selected ->
                            onCommonChanged(common.copy(blendMode = selected))
                        },
                        itemLabel = { it },
                        isSelected = { it.equals(currentBlend, ignoreCase = true) },
                        readOnly = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // (2) 滤镜下拉列表 + 齿轮设置按钮（Box 锚定无遮罩颜色滤镜弹出菜单）
                val isFilterActive = common.colorFilter != null
                InspectorPropRow(
                    label = stringResource(Res.string.color_filter),
                    tooltip = "颜色调整滤镜 (Color Filter)"
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                        ) {
                            DropdownInputField(
                                value = if (isFilterActive) filterColorLabel else filterNoneLabel,
                                onValueChange = {},
                                items = filterOptions,
                                onItemSelected = { (enabled, _) ->
                                    if (enabled) {
                                        val newConfig = common.colorFilter ?: ColorFilterConfig()
                                        onCommonChanged(common.copy(colorFilter = newConfig))
                                        showColorFilterMenu = true
                                    } else {
                                        showColorFilterMenu = false
                                        onCommonChanged(common.copy(colorFilter = null))
                                    }
                                },
                                itemLabel = { it.second },
                                isSelected = { it.first == isFilterActive },
                                readOnly = true,
                                modifier = Modifier.weight(1f)
                            )

                            if (isFilterActive) {
                                AppIconButton(
                                    onClick = { showColorFilterMenu = true },
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = stringResource(Res.string.filter_dialog_title),
                                    tooltip = stringResource(Res.string.filter_dialog_title),
                                    tier = AppIconButtonTier.COMPACT,
                                    variant = AppIconButtonVariant.GHOST,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (common.colorFilter != null) {
                            ColorFilterMenu(
                                expanded = showColorFilterMenu,
                                onDismissRequest = { showColorFilterMenu = false },
                                config = common.colorFilter,
                                onConfigChanged = { updatedConfig ->
                                    onCommonChanged(common.copy(colorFilter = updatedConfig))
                                },
                                modifier = Modifier.matchParentSize()
                            )
                        }
                    }
                }
            }
        }

        // ---------------- 2. 「其它」区域 ----------------
        InspectorSectionHeader(
            title = stringResource(Res.string.prop_other),
            isExpanded = isOtherExpanded,
            onToggle = { isOtherExpanded = !isOtherExpanded }
        )

        if (isOtherExpanded) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
            ) {
                var customDataText by remember(common.customData) { mutableStateOf(common.customData) }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                ) {
                    Text(
                        text = stringResource(Res.string.custom_data),
                        style = dynamicBodyStyle.copy(
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.tip(stringResource(Res.string.custom_data_tip))
                    )
                    SelectAllOutlinedTextField(
                        value = customDataText,
                        onValueChange = {
                            customDataText = it
                            onCommonChanged(common.copy(customData = it))
                        },
                        onBlurConfirm = {
                            onCommonChanged(common.copy(customData = customDataText))
                        },
                        singleLine = false,
                        minLines = 3,
                        maxLines = 6,
                        placeholder = {
                            Text(
                                text = stringResource(Res.string.custom_data_placeholder),
                                style = dynamicBodyStyle.copy(color = MaterialTheme.colorScheme.outline)
                            )
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 140.dp)
                    )
                }
            }
        }
    }
}
