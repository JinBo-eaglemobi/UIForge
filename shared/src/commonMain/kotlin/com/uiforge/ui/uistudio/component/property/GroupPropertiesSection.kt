package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.uiforge.model.ui.BlockProperties
import com.uiforge.ui.component.DropdownInputField
import com.uiforge.ui.component.InspectorCheckboxRow
import com.uiforge.ui.component.InspectorPropRow
import com.uiforge.ui.component.NumberOutlinedTextField
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing

/**
 * 分组容器组件 (GROUP) 专属属性配置面板。
 * 全行统一接入 [InspectorPropRow] 实现 0 误差左对齐。
 */
@Composable
fun GroupPropertiesSection(
    properties: BlockProperties.GroupProperties,
    onPropertiesChanged: (BlockProperties.GroupProperties) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current

    val layoutOptions = listOf(
        0 to "无自动布局 (None)",
        1 to "水平自动排布 (Horizontal)",
        2 to "垂直自动排布 (Vertical)"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
    ) {
        // 1. 布局方式 (groupLayout)
        InspectorPropRow(label = "布局方式", tooltip = "分组子元件的自动排列方式") {
            val currentLayoutLabel = layoutOptions.find { it.first == properties.groupLayout }?.second
                ?: "无自动布局 (None)"
            DropdownInputField(
                value = currentLayoutLabel,
                onValueChange = {},
                items = layoutOptions,
                onItemSelected = { (key, _) -> onPropertiesChanged(properties.copy(groupLayout = key)) },
                itemLabel = { it.second },
                isSelected = { it.first == properties.groupLayout },
                readOnly = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 2. 列距与行距 (columnGap + lineGap)
        InspectorPropRow(label = "行列间距", tooltip = "子元件之间的列距与行距 (px)") {
            NumberOutlinedTextField(
                value = properties.columnGap.toString(),
                onValueChange = {
                    val gap = (it.toIntOrNull() ?: 0).coerceAtLeast(0)
                    onPropertiesChanged(properties.copy(columnGap = gap))
                },
                prefixTag = "列距",
                isFloat = false,
                modifier = Modifier.weight(1f).tip("水平列间距 (px)")
            )
            NumberOutlinedTextField(
                value = properties.lineGap.toString(),
                onValueChange = {
                    val gap = (it.toIntOrNull() ?: 0).coerceAtLeast(0)
                    onPropertiesChanged(properties.copy(lineGap = gap))
                },
                prefixTag = "行距",
                isFloat = false,
                modifier = Modifier.weight(1f).tip("垂直行间距 (px)")
            )
        }

        // 3. 主网格索引与主网格最小尺寸 (mainGridIndex + mainGridMinSize)
        InspectorPropRow(label = "主网格设置", tooltip = "主网格元件索引 (-1 为无) 及主网格最小尺寸 (px)") {
            NumberOutlinedTextField(
                value = properties.mainGridIndex.toString(),
                onValueChange = {
                    val idx = it.toIntOrNull() ?: -1
                    onPropertiesChanged(properties.copy(mainGridIndex = idx))
                },
                prefixTag = "索引",
                isFloat = false,
                modifier = Modifier.weight(1f).tip("主网格元件索引 (-1 表示不指定)")
            )
            NumberOutlinedTextField(
                value = properties.mainGridMinSize.toString(),
                onValueChange = {
                    val minSize = (it.toIntOrNull() ?: 50).coerceAtLeast(0)
                    onPropertiesChanged(properties.copy(mainGridMinSize = minSize))
                },
                prefixTag = "最小",
                isFloat = false,
                modifier = Modifier.weight(1f).tip("主网格最小限制尺寸 (px)")
            )
        }

        Spacer(modifier = Modifier.height(spacing.extraSmall))

        // 4. 禁用自动尺寸调整 (autoSizeDisabled)
        InspectorCheckboxRow(
            label = "禁用自动尺寸计算 (autoSizeDisabled)",
            checked = properties.autoSizeDisabled,
            onCheckedChange = { onPropertiesChanged(properties.copy(autoSizeDisabled = it)) },
            tooltip = "开启后分组边界尺寸不会随子元件移动或缩放自动重新计算"
        )

        // 5. 计算尺寸排除隐藏图元 (excludeInvisibles)
        InspectorCheckboxRow(
            label = "计算尺寸排除隐藏子图元 (excludeInvisibles)",
            checked = properties.excludeInvisibles,
            onCheckedChange = { onPropertiesChanged(properties.copy(excludeInvisibles = it)) },
            tooltip = "计算分组尺寸边界时忽略所有隐藏或不可见的子图元"
        )
    }
}
