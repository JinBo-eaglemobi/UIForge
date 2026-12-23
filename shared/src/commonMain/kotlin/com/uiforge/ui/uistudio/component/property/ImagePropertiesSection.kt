package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.ImageScaleMode
import com.uiforge.ui.component.ColorPickerField
import com.uiforge.ui.component.DropdownInputField
import com.uiforge.ui.component.InspectorPropRow
import com.uiforge.ui.component.NumberOutlinedTextField
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 图片组件 (IMAGE) 专属属性配置面板。
 *
 * 依据 FairyGUI / UI Studio 规范实现：
 * 1. 缩放模式与九宫格切边拉伸配置；
 * 2. 颜色选择器与亮度联动控制 (0~255)；
 * 3. 翻转：水平与垂直位运算；
 * 4. 填充方法、填充原点、顺时针方向与填充比例 (0~100%)。
 */
@Composable
fun ImagePropertiesSection(
    properties: BlockProperties.ImageProperties,
    onPropertiesChanged: (BlockProperties.ImageProperties) -> Unit,
    blockUrl: String? = null,
    assetDisplayPath: String? = null,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val dynamicBodyStyle = if (spacing.isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium

    val displayPath = assetDisplayPath ?: blockUrl?.takeIf { it.isNotBlank() } ?: "未绑定资源"
    val isBound = assetDisplayPath != null || !blockUrl.isNullOrBlank()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
    ) {
        // 0. 绑定资源信息（只读展示）
        InspectorPropRow(label = "绑定资源", tooltip = "当前图片图元绑定的素材路径与 hash 标识") {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = displayPath,
                    style = dynamicBodyStyle,
                    color = if (isBound) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.tip(displayPath)
                )
                if (!blockUrl.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (assetDisplayPath != null) "hash: $blockUrl" else "未在素材库匹配到对应资源",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (assetDisplayPath != null) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.tip(blockUrl)
                    )
                }
            }
        }

        // 1. 缩放拉伸模式 (scaleMode)
        val scaleModeLabels = mapOf(
            ImageScaleMode.NONE to stringResource(Res.string.prop_image_scale_none),
            ImageScaleMode.NINE_PATCH to stringResource(Res.string.prop_image_scale_nine_patch),
            ImageScaleMode.TILED to stringResource(Res.string.prop_image_scale_tiled)
        )
        val modeOptions = ImageScaleMode.entries.map { mode ->
            mode to (scaleModeLabels[mode] ?: mode.name)
        }
        InspectorPropRow(label = "缩放模式") {
            val currentModeLabel = scaleModeLabels[properties.scaleMode] ?: properties.scaleMode.name
            DropdownInputField(
                value = currentModeLabel,
                onValueChange = {},
                items = modeOptions,
                onItemSelected = { (newMode, _) -> onPropertiesChanged(properties.copy(scaleMode = newMode)) },
                itemLabel = { it.second },
                isSelected = { it.first == properties.scaleMode },
                readOnly = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 2. 若选择九宫格模式，展示四周不拉伸边距
        if (properties.scaleMode == ImageScaleMode.NINE_PATCH) {
            InspectorPropRow(label = "横向九宫") {
                NumberOutlinedTextField(
                    value = properties.ninePatchConfig.left.toString(),
                    onValueChange = {
                        val v = it.toIntOrNull() ?: 0
                        onPropertiesChanged(properties.copy(ninePatchConfig = properties.ninePatchConfig.copy(left = v)))
                    },
                    prefixTag = "左",
                    isFloat = false,
                    modifier = Modifier.weight(1f).tip("左侧固定像素边距")
                )
                NumberOutlinedTextField(
                    value = properties.ninePatchConfig.right.toString(),
                    onValueChange = {
                        val v = it.toIntOrNull() ?: 0
                        onPropertiesChanged(properties.copy(ninePatchConfig = properties.ninePatchConfig.copy(right = v)))
                    },
                    prefixTag = "右",
                    isFloat = false,
                    modifier = Modifier.weight(1f).tip("右侧固定像素边距")
                )
            }

            InspectorPropRow(label = "纵向九宫") {
                NumberOutlinedTextField(
                    value = properties.ninePatchConfig.top.toString(),
                    onValueChange = {
                        val v = it.toIntOrNull() ?: 0
                        onPropertiesChanged(properties.copy(ninePatchConfig = properties.ninePatchConfig.copy(top = v)))
                    },
                    prefixTag = "顶",
                    isFloat = false,
                    modifier = Modifier.weight(1f).tip("顶部固定像素边距")
                )
                NumberOutlinedTextField(
                    value = properties.ninePatchConfig.bottom.toString(),
                    onValueChange = {
                        val v = it.toIntOrNull() ?: 0
                        onPropertiesChanged(properties.copy(ninePatchConfig = properties.ninePatchConfig.copy(bottom = v)))
                    },
                    prefixTag = "底",
                    isFloat = false,
                    modifier = Modifier.weight(1f).tip("底部固定像素边距")
                )
            }
        }

        // 3. 颜色与亮度 (0~255 双向联动)
        InspectorPropRow(label = stringResource(Res.string.color_prop)) {
            val hex = properties.color.ifBlank { "#FFFFFF" }
            ColorPickerField(
                label = "色值",
                hexColor = hex,
                onColorChanged = { newHex ->
                    val clean = newHex.removePrefix("#")
                    val rgb = clean.toIntOrNull(16) ?: 0xFFFFFF
                    val r = (rgb shr 16) and 0xFF
                    val g = (rgb shr 8) and 0xFF
                    val b = rgb and 0xFF
                    val newBrightness = maxOf(r, maxOf(g, b))
                    onPropertiesChanged(properties.copy(color = newHex, brightness = newBrightness))
                },
                showFloatingLabel = false,
                modifier = Modifier.weight(1f)
            )

            NumberOutlinedTextField(
                value = properties.brightness.coerceIn(0, 255).toString(),
                onValueChange = { input ->
                    val bVal = input.toIntOrNull()
                    if (bVal != null) {
                        val clamped = bVal.coerceIn(0, 255)
                        val updatedHex = applyBrightness(properties.color.ifBlank { "#FFFFFF" }, clamped)
                        onPropertiesChanged(properties.copy(color = updatedHex, brightness = clamped))
                    }
                },
                prefixTag = "亮",
                isFloat = false,
                minVal = 0f,
                maxVal = 255f,
                step = 1f,
                modifier = Modifier.weight(1f).tip("图片亮度调整 (0~255)")
            )
        }

        // 4. 翻转：左右 (Checkbox + Text)、上下 (Checkbox + Text)
        val isFlipH = (properties.flip and 1) != 0
        val isFlipV = (properties.flip and 2) != 0
        InspectorPropRow(label = stringResource(Res.string.flip)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.medium)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable {
                        val newFlip = if (isFlipH) properties.flip and 1.inv() else properties.flip or 1
                        onPropertiesChanged(properties.copy(flip = newFlip))
                    }
                ) {
                    Checkbox(
                        checked = isFlipH,
                        onCheckedChange = { checked ->
                            val newFlip = if (checked) properties.flip or 1 else properties.flip and 1.inv()
                            onPropertiesChanged(properties.copy(flip = newFlip))
                        }
                    )
                    Spacer(modifier = Modifier.width(spacing.extraSmall))
                    Text(
                        text = stringResource(Res.string.flip_horizontal),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable {
                        val newFlip = if (isFlipV) properties.flip and 2.inv() else properties.flip or 2
                        onPropertiesChanged(properties.copy(flip = newFlip))
                    }
                ) {
                    Checkbox(
                        checked = isFlipV,
                        onCheckedChange = { checked ->
                            val newFlip = if (checked) properties.flip or 2 else properties.flip and 2.inv()
                            onPropertiesChanged(properties.copy(flip = newFlip))
                        }
                    )
                    Spacer(modifier = Modifier.width(spacing.extraSmall))
                    Text(
                        text = stringResource(Res.string.flip_vertical),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        // 5. 填充方法 (0: 无, 1: 水平, 2: 垂直, 3: 90度扇形, 4: 180度扇形, 5: 360度扇形)
        val fillMethods = listOf(
            0 to stringResource(Res.string.fill_method_none),
            1 to stringResource(Res.string.fill_method_horizontal),
            2 to stringResource(Res.string.fill_method_vertical),
            3 to stringResource(Res.string.fill_method_radial90),
            4 to stringResource(Res.string.fill_method_radial180),
            5 to stringResource(Res.string.fill_method_radial360)
        )
        InspectorPropRow(label = stringResource(Res.string.fill_method)) {
            val currentMethodLabel = fillMethods.find { it.first == properties.fillMethod }?.second
                ?: fillMethods.first().second
            DropdownInputField(
                value = currentMethodLabel,
                onValueChange = {},
                items = fillMethods,
                onItemSelected = { (methodVal, _) ->
                    val maxOrigin = getOriginOptionsForMethod(methodVal).size - 1
                    val safeOrigin = if (properties.fillOrigin > maxOrigin) 0 else properties.fillOrigin
                    onPropertiesChanged(properties.copy(fillMethod = methodVal, fillOrigin = safeOrigin))
                },
                itemLabel = { it.second },
                isSelected = { it.first == properties.fillMethod },
                readOnly = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 6. 填充原点 (根据填充方法动态友好展示)
        if (properties.fillMethod != 0) {
            val originOptions = getOriginOptionsForMethod(properties.fillMethod)
            InspectorPropRow(label = stringResource(Res.string.fill_origin)) {
                val currentOriginLabel = originOptions.find { it.first == properties.fillOrigin }?.second
                    ?: originOptions.firstOrNull()?.second ?: "(无)"
                DropdownInputField(
                    value = currentOriginLabel,
                    onValueChange = {},
                    items = originOptions,
                    onItemSelected = { (originVal, _) ->
                        onPropertiesChanged(properties.copy(fillOrigin = originVal))
                    },
                    itemLabel = { it.second },
                    isSelected = { it.first == properties.fillOrigin },
                    readOnly = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 7. 顺时针方向 (扇形与通用填充)
            InspectorPropRow(label = stringResource(Res.string.fill_clockwise)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = properties.fillClockwise,
                        onCheckedChange = { checked ->
                            onPropertiesChanged(properties.copy(fillClockwise = checked))
                        }
                    )
                    Spacer(modifier = Modifier.width(spacing.extraSmall))
                    Text(
                        text = stringResource(Res.string.fill_clockwise),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.clickable {
                            onPropertiesChanged(properties.copy(fillClockwise = !properties.fillClockwise))
                        }
                    )
                }
            }

            // 8. 填充比例 (0 ~ 100%)
            val fillPercent = (properties.fillAmount * 100f).coerceIn(0f, 100f).toInt()
            InspectorPropRow(label = stringResource(Res.string.fill_amount)) {
                NumberOutlinedTextField(
                    value = fillPercent.toString(),
                    onValueChange = { str ->
                        val v = str.toFloatOrNull()
                        if (v != null) {
                            val ratio = (v.coerceIn(0f, 100f)) / 100f
                            onPropertiesChanged(properties.copy(fillAmount = ratio))
                        }
                    },
                    prefixTag = "%",
                    minVal = 0f,
                    maxVal = 100f,
                    isFloat = false,
                    step = 1f,
                    modifier = Modifier.fillMaxWidth().tip("填充比例百分比 (0~100%)")
                )
            }
        }
    }
}

/**
 * 根据填充方法动态获取友好命名的原点选项列表。
 */
private fun getOriginOptionsForMethod(method: Int): List<Pair<Int, String>> {
    return when (method) {
        1 -> listOf(
            0 to "左 (0)",
            1 to "右 (1)"
        )
        2 -> listOf(
            0 to "顶 (0)",
            1 to "底 (1)"
        )
        3 -> listOf(
            0 to "左上 (0)",
            1 to "右上 (1)",
            2 to "左下 (2)",
            3 to "右下 (3)"
        )
        4, 5 -> listOf(
            0 to "顶 (0)",
            1 to "底 (1)",
            2 to "左 (2)",
            3 to "右 (3)"
        )
        else -> listOf(
            0 to "(无)"
        )
    }
}

/**
 * 根据亮度值 (0~255) 对十六进制颜色字符串进行同比例缩放。
 */
private fun applyBrightness(hexColor: String, brightness: Int): String {
    val clean = hexColor.removePrefix("#")
    val rgb = clean.toIntOrNull(16) ?: 0xFFFFFF
    val r = (rgb shr 16) and 0xFF
    val g = (rgb shr 8) and 0xFF
    val b = rgb and 0xFF
    val maxC = maxOf(r, maxOf(g, b))
    val factor = if (maxC == 0) 1.0f else brightness.toFloat() / maxC.toFloat()
    val newR = (if (maxC == 0) brightness else (r * factor).toInt()).coerceIn(0, 255)
    val newG = (if (maxC == 0) brightness else (g * factor).toInt()).coerceIn(0, 255)
    val newB = (if (maxC == 0) brightness else (b * factor).toInt()).coerceIn(0, 255)
    return "#${toHex2(newR)}${toHex2(newG)}${toHex2(newB)}"
}

private fun toHex2(value: Int): String {
    val s = value.coerceIn(0, 255).toString(16).uppercase()
    return if (s.length < 2) "0$s" else s
}
