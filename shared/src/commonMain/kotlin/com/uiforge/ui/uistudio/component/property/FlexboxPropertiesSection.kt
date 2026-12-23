package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.uiforge.model.ui.BlockProperties
import com.uiforge.ui.component.*
import com.uiforge.ui.theme.LocalAppSpacing

/**
 * 弹性流式布局容器 (FLEXBOX) 专属属性配置面板。
 * 全行统一接入 [InspectorPropRow] 实现 0 误差左对齐。
 */
@Composable
fun FlexboxPropertiesSection(
    properties: BlockProperties.FlexboxProperties,
    onPropertiesChanged: (BlockProperties.FlexboxProperties) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current

    val layoutOptions = listOf(
        "horizontal" to "横向排布 (horizontal)",
        "vertical" to "纵向排布 (vertical)"
    )

    val justifyOptions = listOf(
        "flex-start" to "起点对齐 (flex-start)",
        "center" to "居中对齐 (center)",
        "flex-end" to "末尾对齐 (flex-end)",
        "space-between" to "两端分散 (space-between)",
        "space-around" to "环绕分散 (space-around)",
        "space-evenly" to "等距分散 (space-evenly)"
    )

    val alignOptions = listOf(
        "flex-start" to "顶端/左侧 (flex-start)",
        "center" to "居中对齐 (center)",
        "flex-end" to "底端/右侧 (flex-end)",
        "stretch" to "弹性拉伸 (stretch)"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
    ) {
        // 1. 排列方向 (layoutType)
        InspectorPropRow(label = "排列方向", tooltip = "Flex 弹性布局主轴流动方向") {
            val currentLayoutLabel = layoutOptions.find { it.first == properties.layoutType }?.second
                ?: properties.layoutType
            DropdownInputField(
                value = currentLayoutLabel,
                onValueChange = {},
                items = layoutOptions,
                onItemSelected = { (key, _) -> onPropertiesChanged(properties.copy(layoutType = key)) },
                itemLabel = { it.second },
                isSelected = { it.first == properties.layoutType },
                readOnly = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 2. 子项间距 (gap)
        InspectorPropRow(label = "子项间距", tooltip = "Flex 子元件之间的排列间距 (px)") {
            NumberOutlinedTextField(
                value = properties.gap.toString(),
                onValueChange = {
                    val gap = (it.toIntOrNull() ?: 0).coerceAtLeast(0)
                    onPropertiesChanged(properties.copy(gap = gap))
                },
                prefixTag = "间距",
                isFloat = false,
                modifier = Modifier.fillMaxWidth().tip("Flex 子项物理间距 (px)")
            )
        }

        // 3. 主轴对齐方式 (justifyContent)
        InspectorPropRow(label = "主轴对齐", tooltip = "主轴方向上的元素对齐与空间分布") {
            val currentJustifyLabel = justifyOptions.find { it.first == properties.justifyContent }?.second
                ?: properties.justifyContent
            DropdownInputField(
                value = currentJustifyLabel,
                onValueChange = {},
                items = justifyOptions,
                onItemSelected = { (key, _) -> onPropertiesChanged(properties.copy(justifyContent = key)) },
                itemLabel = { it.second },
                isSelected = { it.first == properties.justifyContent },
                readOnly = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 4. 交叉轴对齐方式 (alignItems)
        InspectorPropRow(label = "交叉对齐", tooltip = "副轴/交叉轴方向上的元素对齐方式") {
            val currentAlignLabel = alignOptions.find { it.first == properties.alignItems }?.second
                ?: properties.alignItems
            DropdownInputField(
                value = currentAlignLabel,
                onValueChange = {},
                items = alignOptions,
                onItemSelected = { (key, _) -> onPropertiesChanged(properties.copy(alignItems = key)) },
                itemLabel = { it.second },
                isSelected = { it.first == properties.alignItems },
                readOnly = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 5. 容器背景色 (backgroundColor)
        InspectorPropRow(label = "容器背景", tooltip = "Flex 容器背景填充色 (HEX)，留空为透明") {
            ColorPickerField(
                label = "背景色",
                hexColor = properties.backgroundColor,
                onColorChanged = { onPropertiesChanged(properties.copy(backgroundColor = it)) },
                showFloatingLabel = false,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(spacing.extraSmall))

        // 6. 超出自动换行/列 (flexWrap)
        InspectorCheckboxRow(
            label = "超出自动折行/列 (flexWrap)",
            checked = properties.flexWrap,
            onCheckedChange = { onPropertiesChanged(properties.copy(flexWrap = it)) },
            tooltip = "超出主轴可用尺寸时是否自动折行/列"
        )

        // 7. 裁剪溢出内容 (clipOverflow)
        InspectorCheckboxRow(
            label = "裁剪溢出内容 (clipOverflow)",
            checked = properties.clipOverflow,
            onCheckedChange = { onPropertiesChanged(properties.copy(clipOverflow = it)) },
            tooltip = "子项超出容器范围时是否遮罩裁剪溢出部分"
        )
    }
}
