package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.uiforge.model.ui.BlockProperties
import com.uiforge.ui.component.*
import com.uiforge.ui.theme.LocalAppSpacing

/**
 * 标签组件 (LABEL) 专属属性配置面板。
 * 全行统一接入 [InspectorPropRow] 实现 0 误差左对齐。
 */
@Composable
fun LabelPropertiesSection(
    properties: BlockProperties.LabelProperties,
    onPropertiesChanged: (BlockProperties.LabelProperties) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val dynamicBodyStyle = if (spacing.isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
    ) {
        // 1. 标题文本 (title)
        InspectorPropRow(label = "标题文本", tooltip = "标签上展示的文本内容") {
            SelectAllOutlinedTextField(
                value = properties.title,
                onValueChange = { onPropertiesChanged(properties.copy(title = it)) },
                singleLine = true,
                placeholder = {
                    Text(
                        text = "输入标签文字内容...",
                        maxLines = 1,
                        softWrap = false,
                        style = dynamicBodyStyle.copy(color = MaterialTheme.colorScheme.outline)
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 2. 标题颜色与字号 (titleColor + titleFontSize)
        InspectorPropRow(label = "标题样式", tooltip = "标题文字颜色与字号大小 (px)") {
            ColorPickerField(
                label = "文本色",
                hexColor = properties.titleColor,
                onColorChanged = { onPropertiesChanged(properties.copy(titleColor = it)) },
                showFloatingLabel = false,
                modifier = Modifier.weight(1f)
            )
            NumberOutlinedTextField(
                value = properties.titleFontSize.toString(),
                onValueChange = {
                    val size = (it.toIntOrNull() ?: 16).coerceAtLeast(1)
                    onPropertiesChanged(properties.copy(titleFontSize = size))
                },
                prefixTag = "字号",
                isFloat = false,
                modifier = Modifier.weight(1f).tip("标题文字像素字号 (px)")
            )
        }

        // 3. 伴生图标 (icon)
        InspectorPropRow(label = "图标资源", tooltip = "标签伴生图标的切片名称或资源路径") {
            SelectAllOutlinedTextField(
                value = properties.icon,
                onValueChange = { onPropertiesChanged(properties.copy(icon = it)) },
                singleLine = true,
                placeholder = {
                    Text(
                        text = "图标资源路径...",
                        maxLines = 1,
                        softWrap = false,
                        style = dynamicBodyStyle.copy(color = MaterialTheme.colorScheme.outline)
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 4. 整体滤镜着色 (color)
        InspectorPropRow(label = "滤镜着色", tooltip = "图文标签整体叠加的滤镜色调") {
            ColorPickerField(
                label = "滤镜色",
                hexColor = properties.color,
                onColorChanged = { onPropertiesChanged(properties.copy(color = it)) },
                showFloatingLabel = false,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(spacing.extraSmall))

        // 5. 是否可编辑 (editable)
        InspectorCheckboxRow(
            label = "支持运行时即时编辑 (editable)",
            checked = properties.editable,
            onCheckedChange = { onPropertiesChanged(properties.copy(editable = it)) },
            tooltip = "开启后客户端运行态支持点击/双击直接修改文本内容"
        )
    }
}
