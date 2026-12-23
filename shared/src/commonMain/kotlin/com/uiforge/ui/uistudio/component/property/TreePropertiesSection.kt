package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AlignHorizontalLeft
import androidx.compose.material.icons.automirrored.filled.AlignHorizontalRight
import androidx.compose.material.icons.filled.AlignHorizontalCenter
import androidx.compose.material.icons.filled.AlignVerticalBottom
import androidx.compose.material.icons.filled.AlignVerticalCenter
import androidx.compose.material.icons.filled.AlignVerticalTop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.uiforge.model.ui.BlockProperties
import com.uiforge.ui.component.*
import com.uiforge.ui.theme.LocalAppSpacing

/**
 * 树形视图组件 (TREE) 专属属性配置面板。
 * 全行统一接入 [InspectorPropRow] 实现 0 误差左对齐。
 */
@Composable
fun TreePropertiesSection(
    properties: BlockProperties.TreeProperties,
    onPropertiesChanged: (BlockProperties.TreeProperties) -> Unit,
    availablePages: List<String> = emptyList(),
    availableControllers: List<String> = emptyList(),
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val dynamicBodyStyle = if (spacing.isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium

    val expandOptions = listOf(
        0 to "单击节点展开 (SingleClick)",
        1 to "双击节点展开 (DoubleClick)",
        2 to "仅点击箭头展开 (ArrowOnly)"
    )

    val layoutOptions = listOf(
        "SingleColumn" to "单列竖排 (SingleColumn)",
        "SingleRow" to "单行横排 (SingleRow)",
        "FlowHorizontal" to "横向流动 (FlowHorizontal)",
        "FlowVertical" to "纵向流动 (FlowVertical)"
    )

    val selectionOptions = listOf(
        "Single" to "单选模式 (Single)",
        "Multiple" to "多选模式 (Multiple)",
        "Multiple_SingleClick" to "单击多选 (Multiple_SingleClick)",
        "None" to "不可选中 (None)"
    )

    val alignOptions = listOf(
        InspectorSegmentedIconOption("left", Icons.AutoMirrored.Filled.AlignHorizontalLeft, "水平靠左 (left)"),
        InspectorSegmentedIconOption("center", Icons.Default.AlignHorizontalCenter, "水平居中 (center)"),
        InspectorSegmentedIconOption("right", Icons.AutoMirrored.Filled.AlignHorizontalRight, "水平靠右 (right)")
    )

    val valignOptions = listOf(
        InspectorSegmentedIconOption("top", Icons.Default.AlignVerticalTop, "垂直靠顶 (top)"),
        InspectorSegmentedIconOption("middle", Icons.Default.AlignVerticalCenter, "垂直居中 (middle)"),
        InspectorSegmentedIconOption("bottom", Icons.Default.AlignVerticalBottom, "垂直靠底 (bottom)")
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
    ) {
        // 1. 默认节点模板组件 (defaultItem)
        InspectorPropRow(label = "默认节点", tooltip = "用于渲染树节点的默认组件或子页面") {
            if (availablePages.isNotEmpty()) {
                DropdownInputField(
                    value = properties.defaultItem,
                    onValueChange = { onPropertiesChanged(properties.copy(defaultItem = it)) },
                    items = availablePages,
                    onItemSelected = { onPropertiesChanged(properties.copy(defaultItem = it)) },
                    itemLabel = { it },
                    placeholder = "选择或输入树节点组件...",
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                SelectAllOutlinedTextField(
                    value = properties.defaultItem,
                    onValueChange = { onPropertiesChanged(properties.copy(defaultItem = it)) },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "组件或页面名称...",
                            maxLines = 1,
                            softWrap = false,
                            style = dynamicBodyStyle.copy(color = MaterialTheme.colorScheme.outline)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 2. 展开模式 (clickToExpand)
        InspectorPropRow(label = "展开触发", tooltip = "树节点折叠/展开的交互触发方式") {
            val currentExpandLabel = expandOptions.find { it.first == properties.clickToExpand }?.second
                ?: "单击节点展开 (SingleClick)"
            DropdownInputField(
                value = currentExpandLabel,
                onValueChange = {},
                items = expandOptions,
                onItemSelected = { (key, _) -> onPropertiesChanged(properties.copy(clickToExpand = key)) },
                itemLabel = { it.second },
                isSelected = { it.first == properties.clickToExpand },
                readOnly = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 3. 层级缩进 (indent)
        InspectorPropRow(label = "层级缩进", tooltip = "子节点相比父节点的横向缩进像素") {
            NumberOutlinedTextField(
                value = properties.indent.toString(),
                onValueChange = {
                    val ind = (it.toIntOrNull() ?: 20).coerceAtLeast(0)
                    onPropertiesChanged(properties.copy(indent = ind))
                },
                prefixTag = "缩进",
                isFloat = false,
                modifier = Modifier.fillMaxWidth().tip("树层级缩进距离 (px)")
            )
        }

        // 4. 列表排布模式 (listLayout)
        InspectorPropRow(label = "排布模式", tooltip = "树节点容器的物理排布方向") {
            val currentLayoutLabel = layoutOptions.find { it.first == properties.listLayout }?.second
                ?: properties.listLayout
            DropdownInputField(
                value = currentLayoutLabel,
                onValueChange = {},
                items = layoutOptions,
                onItemSelected = { (key, _) -> onPropertiesChanged(properties.copy(listLayout = key)) },
                itemLabel = { it.second },
                isSelected = { it.first == properties.listLayout },
                readOnly = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 5. 节点间距 (lineGap + columnGap)
        InspectorPropRow(label = "节点间距", tooltip = "节点之间的行距与列距 (px)") {
            NumberOutlinedTextField(
                value = properties.lineGap.toString(),
                onValueChange = {
                    val gap = (it.toIntOrNull() ?: 0).coerceAtLeast(0)
                    onPropertiesChanged(properties.copy(lineGap = gap))
                },
                prefixTag = "行距",
                isFloat = false,
                modifier = Modifier.weight(1f).tip("节点行间距 (px)")
            )
            NumberOutlinedTextField(
                value = properties.columnGap.toString(),
                onValueChange = {
                    val gap = (it.toIntOrNull() ?: 0).coerceAtLeast(0)
                    onPropertiesChanged(properties.copy(columnGap = gap))
                },
                prefixTag = "列距",
                isFloat = false,
                modifier = Modifier.weight(1f).tip("节点列间距 (px)")
            )
        }

        // 6. 选择模式 (selectionMode)
        InspectorPropRow(label = "选择模式", tooltip = "树节点交互选中模式") {
            val currentSelectionLabel = selectionOptions.find { it.first == properties.selectionMode }?.second
                ?: properties.selectionMode
            DropdownInputField(
                value = currentSelectionLabel,
                onValueChange = {},
                items = selectionOptions,
                onItemSelected = { (key, _) -> onPropertiesChanged(properties.copy(selectionMode = key)) },
                itemLabel = { it.second },
                isSelected = { it.first == properties.selectionMode },
                readOnly = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 7. 联动控制器 (selectionController)
        InspectorPropRow(label = "联动控制器", tooltip = "树选中项绑定的页面或状态控制器") {
            if (availableControllers.isNotEmpty()) {
                DropdownInputField(
                    value = properties.selectionController,
                    onValueChange = { onPropertiesChanged(properties.copy(selectionController = it)) },
                    items = availableControllers,
                    onItemSelected = { onPropertiesChanged(properties.copy(selectionController = it)) },
                    itemLabel = { it },
                    placeholder = "选择或输入控制器名称...",
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                SelectAllOutlinedTextField(
                    value = properties.selectionController,
                    onValueChange = { onPropertiesChanged(properties.copy(selectionController = it)) },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "控制器名称...",
                            maxLines = 1,
                            softWrap = false,
                            style = dynamicBodyStyle.copy(color = MaterialTheme.colorScheme.outline)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 8. 对齐方式 (align + verticalAlign)
        InspectorPropRow(label = "对齐方式", tooltip = "节点在容器内的水平与垂直对齐方式") {
            InspectorSegmentedIconGroup(
                options = alignOptions,
                selectedKey = properties.align,
                onSelected = { onPropertiesChanged(properties.copy(align = it)) },
                modifier = Modifier.weight(1f)
            )
            InspectorSegmentedIconGroup(
                options = valignOptions,
                selectedKey = properties.verticalAlign,
                onSelected = { onPropertiesChanged(properties.copy(verticalAlign = it)) },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(spacing.extraSmall))

        // 9. 自动适配项尺寸 (autoResizeItem)
        InspectorCheckboxRow(
            label = "自动适配节点尺寸 (autoResizeItem)",
            checked = properties.autoResizeItem,
            onCheckedChange = { onPropertiesChanged(properties.copy(autoResizeItem = it)) },
            tooltip = "开启后根据节点内容动态撑大或适配节点组件尺寸"
        )
    }
}
