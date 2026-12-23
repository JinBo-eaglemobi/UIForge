package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.uiforge.model.ui.BlockProperties
import com.uiforge.ui.component.ColorPickerField
import com.uiforge.ui.component.DropdownInputField
import com.uiforge.ui.component.InspectorPropRow
import com.uiforge.ui.component.NumberOutlinedTextField
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing

/**
 * 几何图形组件 (GRAPH) 专属属性配置面板。
 * 全行统一接入 [InspectorPropRow] 实现 0 误差左对齐。
 */
@Composable
fun GraphPropertiesSection(
    properties: BlockProperties.GraphProperties,
    onPropertiesChanged: (BlockProperties.GraphProperties) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current

    val shapeOptions = listOf(
        "rect" to "矩形 (rect)",
        "roundrect" to "圆角矩形 (roundrect)",
        "ellipse" to "椭圆/圆 (ellipse)",
        "polygon" to "正多边形 (polygon)"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
    ) {
        // 1. 图形形状 (shape)
        InspectorPropRow(label = "图形形状", tooltip = "图形基本几何形状类型") {
            val currentShapeLabel = shapeOptions.find { it.first == properties.shape }?.second ?: properties.shape
            DropdownInputField(
                value = currentShapeLabel,
                onValueChange = {},
                items = shapeOptions,
                onItemSelected = { (key, _) -> onPropertiesChanged(properties.copy(shape = key)) },
                itemLabel = { it.second },
                isSelected = { it.first == properties.shape },
                readOnly = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 2. 内部填充颜色 (fillColor)
        InspectorPropRow(label = "填充颜色", tooltip = "图形内部填充色，留空表示透明无填充") {
            ColorPickerField(
                label = "填充色",
                hexColor = properties.fillColor,
                onColorChanged = { onPropertiesChanged(properties.copy(fillColor = it)) },
                showFloatingLabel = false,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 3. 边框描边颜色与线宽 (lineColor + lineSize)
        InspectorPropRow(label = "描边样式", tooltip = "边框描边颜色与线宽 (px)") {
            ColorPickerField(
                label = "边线色",
                hexColor = properties.lineColor,
                onColorChanged = { onPropertiesChanged(properties.copy(lineColor = it)) },
                showFloatingLabel = false,
                modifier = Modifier.weight(1f)
            )
            NumberOutlinedTextField(
                value = properties.lineSize.toString(),
                onValueChange = {
                    val size = (it.toIntOrNull() ?: 0).coerceAtLeast(0)
                    onPropertiesChanged(properties.copy(lineSize = size))
                },
                prefixTag = "线宽",
                isFloat = false,
                modifier = Modifier.weight(1f).tip("边框描边线宽 (px)")
            )
        }

        // 4. 圆角半径 (cornerRadius)
        InspectorPropRow(label = "圆角半径", tooltip = "矩形或圆角矩形四角圆角大小 (px)") {
            NumberOutlinedTextField(
                value = properties.cornerRadius.toString(),
                onValueChange = {
                    val radius = (it.toIntOrNull() ?: 0).coerceAtLeast(0)
                    onPropertiesChanged(properties.copy(cornerRadius = radius))
                },
                prefixTag = "圆角",
                isFloat = false,
                modifier = Modifier.fillMaxWidth().tip("圆角半径大小 (px)")
            )
        }

        // 5. 正多边形参数 (sides + startAngle)
        InspectorPropRow(label = "多边形参数", tooltip = "正多边形边数 (≥3) 与起始旋转角度") {
            NumberOutlinedTextField(
                value = properties.sides.toString(),
                onValueChange = {
                    val sides = (it.toIntOrNull() ?: 3).coerceAtLeast(3)
                    onPropertiesChanged(properties.copy(sides = sides))
                },
                prefixTag = "边数",
                isFloat = false,
                modifier = Modifier.weight(1f).tip("正多边形边数 (≥3)")
            )
            NumberOutlinedTextField(
                value = properties.startAngle.toString(),
                onValueChange = {
                    val angle = it.toFloatOrNull() ?: 0f
                    onPropertiesChanged(properties.copy(startAngle = angle))
                },
                prefixTag = "角度",
                isFloat = true,
                modifier = Modifier.weight(1f).tip("起始旋转角度 (度)")
            )
        }
    }
}
