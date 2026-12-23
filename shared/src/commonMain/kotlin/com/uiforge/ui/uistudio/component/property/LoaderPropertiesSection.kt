package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uiforge.model.ui.BlockProperties
import com.uiforge.ui.component.DropdownInputField
import com.uiforge.ui.component.InspectorCheckboxRow
import com.uiforge.ui.component.InspectorPropRow
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.theme.LocalAppSpacing

/**
 * 动态装载器组件 (LOADER) 专属属性配置面板。
 * 全行统一接入 [InspectorPropRow] 实现 0 误差左对齐。
 */
@Composable
fun LoaderPropertiesSection(
    properties: BlockProperties.LoaderProperties,
    onPropertiesChanged: (BlockProperties.LoaderProperties) -> Unit,
    blockUrl: String? = null,
    onBlockUrlChanged: ((String?) -> Unit)? = null,
    assetDisplayPath: String? = null,
    resolveAssetHash: ((String) -> String?)? = null,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val dynamicBodyStyle = if (spacing.isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium

    val displayValue = assetDisplayPath ?: (blockUrl ?: properties.url)
    var textValue by remember(blockUrl, assetDisplayPath, properties.url) {
        mutableStateOf(displayValue)
    }
    var boundNotification by remember(blockUrl, assetDisplayPath) {
        mutableStateOf<String?>(if (assetDisplayPath != null) "已绑定素材: $assetDisplayPath" else null)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
    ) {
        // 1. 默认资源地址 (url)
        InspectorPropRow(label = "资源路径", tooltip = "输入素材库路径或外部 URL，命中素材库将自动换算为素材 hash 保存") {
            Column(modifier = Modifier.fillMaxWidth()) {
                SelectAllOutlinedTextField(
                    value = textValue,
                    onValueChange = { input ->
                        textValue = input
                        val trimmed = input.trim()
                        if (trimmed.isEmpty()) {
                            boundNotification = null
                            onBlockUrlChanged?.invoke(null)
                            onPropertiesChanged(properties.copy(url = ""))
                        } else {
                            val matchedHash = resolveAssetHash?.invoke(trimmed)
                            if (matchedHash != null) {
                                boundNotification = "已自动绑定素材 hash"
                                onBlockUrlChanged?.invoke(matchedHash)
                                onPropertiesChanged(properties.copy(url = matchedHash))
                            } else {
                                boundNotification = null
                                onBlockUrlChanged?.invoke(trimmed)
                                onPropertiesChanged(properties.copy(url = trimmed))
                            }
                        }
                    },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "素材路径（如 assets/xxx.png）或 URL...",
                            maxLines = 1,
                            softWrap = false,
                            style = dynamicBodyStyle.copy(color = MaterialTheme.colorScheme.outline)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (!boundNotification.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = boundNotification.orEmpty(),
                        style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.primary),
                        maxLines = 1
                    )
                }
            }
        }

        // 2. 图像填充拉伸模式 (fill)
        val fillOptions = listOf(
            "none" to "原始尺寸 (none)",
            "scale" to "等比缩放留白 (scale)",
            "scalefree" to "自由拉伸填满 (scalefree)",
            "scalenoborder" to "等比裁剪铺满 (scalenoborder)",
            "scalematchheight" to "按高度等比缩放 (matchheight)",
            "scalematchwidth" to "按宽度等比缩放 (matchwidth)"
        )
        InspectorPropRow(label = "填充模式") {
            val currentLabel = fillOptions.find { it.first == properties.fill }?.second ?: properties.fill
            DropdownInputField(
                value = currentLabel,
                onValueChange = {},
                items = fillOptions,
                onItemSelected = { (key, _) -> onPropertiesChanged(properties.copy(fill = key)) },
                itemLabel = { it.second },
                isSelected = { it.first == properties.fill },
                readOnly = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(spacing.extraSmall))

        // 3. 视口边缘强裁剪 (clip)
        InspectorCheckboxRow(
            label = "视口边缘强裁剪 (超限纹理切除)",
            checked = properties.clip,
            onCheckedChange = { onPropertiesChanged(properties.copy(clip = it)) },
            tooltip = "开启后基于 bounds 宽高应用视口强裁剪，超限纹理自动切除"
        )
    }
}
