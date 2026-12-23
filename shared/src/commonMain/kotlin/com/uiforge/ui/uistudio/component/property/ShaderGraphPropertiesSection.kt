package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uiforge.model.ui.BlockProperties
import com.uiforge.ui.component.*
import com.uiforge.ui.theme.LocalAppSpacing

/**
 * Shader 特效图元 (SHADER_GRAPH) 专属属性配置面板。
 * 全行统一接入 [InspectorPropRow] 实现 0 误差左对齐。
 */
@Composable
fun ShaderGraphPropertiesSection(
    properties: BlockProperties.ShaderGraphProperties,
    onPropertiesChanged: (BlockProperties.ShaderGraphProperties) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val dynamicBodyStyle = if (spacing.isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium

    // 局部交互草稿态
    var newShaderInput by remember { mutableStateOf("") }
    var newVectorKey by remember { mutableStateOf("") }
    var newVectorVal by remember { mutableStateOf("") }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
    ) {
        // 1. 渲染顺序 (renderOrder)
        InspectorPropRow(label = "渲染顺序", tooltip = "Shader Graph 渲染管线执行层级 (renderOrder)") {
            NumberOutlinedTextField(
                value = properties.renderOrder.toString(),
                onValueChange = {
                    val order = it.toIntOrNull() ?: 0
                    onPropertiesChanged(properties.copy(renderOrder = order))
                },
                prefixTag = "顺序",
                isFloat = false,
                modifier = Modifier.fillMaxWidth().tip("Shader 渲染执行层级顺序")
            )
        }

        // 2. 着色器列表 (shaders)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
        ) {
            Text(
                text = "着色器管线 (Shaders)",
                style = dynamicBodyStyle.copy(
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )

            // 添加新 Shader 输入行
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectAllOutlinedTextField(
                    value = newShaderInput,
                    onValueChange = { newShaderInput = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "着色器名称或路径...",
                            maxLines = 1,
                            softWrap = false,
                            style = dynamicBodyStyle.copy(color = MaterialTheme.colorScheme.outline)
                        )
                    },
                    modifier = Modifier.weight(1f)
                )

                AppIconButton(
                    imageVector = Icons.Default.Add,
                    onClick = {
                        val trimmed = newShaderInput.trim()
                        if (trimmed.isNotEmpty() && !properties.shaders.contains(trimmed)) {
                            onPropertiesChanged(properties.copy(shaders = properties.shaders + trimmed))
                            newShaderInput = ""
                        }
                    },
                    tier = AppIconButtonTier.STANDARD,
                    variant = AppIconButtonVariant.FILLED_TONAL,
                    tooltip = "添加着色器"
                )
            }

            // 已有着色器列表
            if (properties.shaders.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(spacing.inspectorFieldCornerRadius)
                        )
                        .padding(spacing.extraSmall),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    properties.shaders.forEachIndexed { index, shaderName ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(4.dp)
                                )
                                .padding(horizontal = spacing.small, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${index + 1}. $shaderName",
                                style = dynamicBodyStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            AppIconButton(
                                imageVector = Icons.Default.Close,
                                onClick = {
                                    val updated = properties.shaders.toMutableList().also { it.removeAt(index) }
                                    onPropertiesChanged(properties.copy(shaders = updated))
                                },
                                tier = AppIconButtonTier.MICRO,
                                variant = AppIconButtonVariant.GHOST,
                                tooltip = "移除着色器"
                            )
                        }
                    }
                }
            }
        }

        // 3. 向量与数值参数 (vectors)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
        ) {
            Text(
                text = "着色器参数 (Uniform Vectors)",
                style = dynamicBodyStyle.copy(
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )

            // 添加新参数行
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectAllOutlinedTextField(
                    value = newVectorKey,
                    onValueChange = { newVectorKey = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "参数名...",
                            maxLines = 1,
                            softWrap = false,
                            style = dynamicBodyStyle.copy(color = MaterialTheme.colorScheme.outline)
                        )
                    },
                    modifier = Modifier.weight(1f)
                )

                SelectAllOutlinedTextField(
                    value = newVectorVal,
                    onValueChange = { newVectorVal = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "值...",
                            maxLines = 1,
                            softWrap = false,
                            style = dynamicBodyStyle.copy(color = MaterialTheme.colorScheme.outline)
                        )
                    },
                    modifier = Modifier.weight(1f)
                )

                AppIconButton(
                    imageVector = Icons.Default.Add,
                    onClick = {
                        val k = newVectorKey.trim()
                        val v = newVectorVal.trim()
                        if (k.isNotEmpty()) {
                            onPropertiesChanged(properties.copy(vectors = properties.vectors + (k to v)))
                            newVectorKey = ""
                            newVectorVal = ""
                        }
                    },
                    tier = AppIconButtonTier.STANDARD,
                    variant = AppIconButtonVariant.FILLED_TONAL,
                    tooltip = "添加参数"
                )
            }

            // 已有参数列表
            if (properties.vectors.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(spacing.inspectorFieldCornerRadius)
                        )
                        .padding(spacing.extraSmall),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    properties.vectors.forEach { (key, value) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(4.dp)
                                )
                                .padding(horizontal = spacing.small, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "$key: $value",
                                style = dynamicBodyStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            AppIconButton(
                                imageVector = Icons.Default.Delete,
                                onClick = {
                                    val updated = properties.vectors - key
                                    onPropertiesChanged(properties.copy(vectors = updated))
                                },
                                tier = AppIconButtonTier.MICRO,
                                variant = AppIconButtonVariant.GHOST,
                                tooltip = "删除参数"
                            )
                        }
                    }
                }
            }
        }
    }
}
