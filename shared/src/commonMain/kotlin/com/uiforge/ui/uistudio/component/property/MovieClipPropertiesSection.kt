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
 * 序列帧动画组件 (MOVIE_CLIP) 专属属性配置面板。
 * 全行统一接入 [InspectorPropRow] 实现 0 误差左对齐。
 */
@Composable
fun MovieClipPropertiesSection(
    properties: BlockProperties.MovieClipProperties,
    onPropertiesChanged: (BlockProperties.MovieClipProperties) -> Unit,
    availableAssetPaths: List<String> = emptyList(),
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val dynamicBodyStyle = if (spacing.isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
    ) {
        // 1. 动效资源路径 (url)
        InspectorPropRow(label = "动画资源", tooltip = "序列帧动效包或切片图集路径") {
            if (availableAssetPaths.isNotEmpty()) {
                DropdownInputField(
                    value = properties.url,
                    onValueChange = { onPropertiesChanged(properties.copy(url = it)) },
                    items = availableAssetPaths,
                    onItemSelected = { onPropertiesChanged(properties.copy(url = it)) },
                    itemLabel = { it },
                    placeholder = "选择或输入序列帧动效资源...",
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                SelectAllOutlinedTextField(
                    value = properties.url,
                    onValueChange = { onPropertiesChanged(properties.copy(url = it)) },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "输入动画资源路径...",
                            maxLines = 1,
                            softWrap = false,
                            style = dynamicBodyStyle.copy(color = MaterialTheme.colorScheme.outline)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 2. 当前帧索引与帧间隔时长 (frame + interval)
        InspectorPropRow(label = "帧与间隔", tooltip = "当前/起始播放帧与每帧时间间隔 (ms)") {
            NumberOutlinedTextField(
                value = properties.frame.toString(),
                onValueChange = {
                    val f = (it.toIntOrNull() ?: 0).coerceAtLeast(0)
                    onPropertiesChanged(properties.copy(frame = f))
                },
                prefixTag = "当前帧",
                isFloat = false,
                modifier = Modifier.weight(1f).tip("当前播放帧索引 (从 0 开始)")
            )
            NumberOutlinedTextField(
                value = properties.interval.toString(),
                onValueChange = {
                    val inv = (it.toIntOrNull() ?: 100).coerceAtLeast(1)
                    onPropertiesChanged(properties.copy(interval = inv))
                },
                prefixTag = "间隔",
                isFloat = false,
                modifier = Modifier.weight(1f).tip("每帧播放时长 (毫秒)")
            )
        }

        // 3. 播放倍速与循环延迟 (timeScale + repeatDelay)
        InspectorPropRow(label = "倍速延迟", tooltip = "动画播放倍速与单次循环结束延迟 (ms)") {
            NumberOutlinedTextField(
                value = properties.timeScale.toString(),
                onValueChange = {
                    val scale = it.toFloatOrNull() ?: 1.0f
                    onPropertiesChanged(properties.copy(timeScale = scale))
                },
                prefixTag = "倍速",
                isFloat = true,
                modifier = Modifier.weight(1f).tip("播放速率缩放倍率 (1.0 为原速)")
            )
            NumberOutlinedTextField(
                value = properties.repeatDelay.toString(),
                onValueChange = {
                    val delay = (it.toIntOrNull() ?: 0).coerceAtLeast(0)
                    onPropertiesChanged(properties.copy(repeatDelay = delay))
                },
                prefixTag = "延迟",
                isFloat = false,
                modifier = Modifier.weight(1f).tip("单次循环播放完后的等待时间 (毫秒)")
            )
        }

        // 4. 滤镜调色 (color)
        InspectorPropRow(label = "滤镜调色", tooltip = "序列帧叠加着色色值 (HEX)") {
            ColorPickerField(
                label = "色调",
                hexColor = properties.color,
                onColorChanged = { onPropertiesChanged(properties.copy(color = it)) },
                showFloatingLabel = false,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(spacing.extraSmall))

        // 5. 自动循环播放 (playing)
        InspectorCheckboxRow(
            label = "自动循环播放 (playing)",
            checked = properties.playing,
            onCheckedChange = { onPropertiesChanged(properties.copy(playing = it)) },
            tooltip = "初始化时是否立即自动播放动画"
        )

        // 6. 往返播放 (swing)
        InspectorCheckboxRow(
            label = "往返播放模式 (swing)",
            checked = properties.swing,
            onCheckedChange = { onPropertiesChanged(properties.copy(swing = it)) },
            tooltip = "开启后播放到最后一帧将倒序回放至首帧"
        )
    }
}
