package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.uiforge.model.ui.ColorFilterConfig
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppDropdownMenu
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.AppMenuTier
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.Toast
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.brightness
import uiforge.composeapp.generated.resources.contrast
import uiforge.composeapp.generated.resources.filter_copied
import uiforge.composeapp.generated.resources.filter_copy_failed
import uiforge.composeapp.generated.resources.filter_copy_tip
import uiforge.composeapp.generated.resources.filter_dialog_title
import uiforge.composeapp.generated.resources.filter_paste_error
import uiforge.composeapp.generated.resources.filter_paste_tip
import uiforge.composeapp.generated.resources.filter_pasted
import uiforge.composeapp.generated.resources.filter_reset_done
import uiforge.composeapp.generated.resources.filter_reset_tip
import uiforge.composeapp.generated.resources.gp_step_complete
import uiforge.composeapp.generated.resources.hue
import uiforge.composeapp.generated.resources.saturation

/**
 * 颜色调整滤镜无遮罩弹出菜单。
 *
 * 基于 [AppDropdownMenu]（内部委托 [com.uiforge.ui.component.AppMenu]）实现非模态实时调色，
 * 支持亮度、对比度、饱和度、色相 (-100 ~ 100) 实时调节，以及 JSON 参数复制、粘贴与一键归零。
 */
@Composable
fun ColorFilterMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    config: ColorFilterConfig,
    onConfigChanged: (ColorFilterConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val clipboardManager = LocalClipboardManager.current
    val json = remember { Json { ignoreUnknownKeys = true; prettyPrint = false } }

    val copyTip = stringResource(Res.string.filter_copy_tip)
    val pasteTip = stringResource(Res.string.filter_paste_tip)
    val resetTip = stringResource(Res.string.filter_reset_tip)
    val copiedMsg = stringResource(Res.string.filter_copied)
    val pastedMsg = stringResource(Res.string.filter_pasted)
    val pasteErrorMsg = stringResource(Res.string.filter_paste_error)
    val resetDoneMsg = stringResource(Res.string.filter_reset_done)
    val copyFailedTemplate = stringResource(Res.string.filter_copy_failed, "__ERR__")

    AppDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        matchAnchorWidth = false,
        contentWidthDp = 340.dp,
        tier = AppMenuTier.WIDE,
        title = stringResource(Res.string.filter_dialog_title),
        footerContent = {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = spacing.extraSmall),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.extraSmall),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppButton(
                    text = stringResource(Res.string.gp_step_complete),
                    onClick = onDismissRequest,
                    tier = AppButtonTier.COMPACT,
                    variant = AppButtonVariant.PRIMARY
                )
            }
        },
        trigger = { _, _ -> },
        menuContent = {
            // 顶部右侧快捷操作栏：复制、粘贴、重置为 0
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.extraSmall),
                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIconButton(
                    onClick = {
                        runCatching {
                            val str = json.encodeToString(config)
                            clipboardManager.setText(AnnotatedString(str))
                            Toast.show(copiedMsg, ToastType.SUCCESS)
                        }.onFailure {
                            Toast.show(
                                copyFailedTemplate.replace("__ERR__", it.message ?: ""),
                                ToastType.ERROR
                            )
                        }
                    },
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = copyTip,
                    tooltip = copyTip,
                    tier = AppIconButtonTier.COMPACT,
                    variant = AppIconButtonVariant.GHOST
                )

                AppIconButton(
                    onClick = {
                        val text = clipboardManager.getText()?.text
                        if (!text.isNullOrBlank()) {
                            val parsed = runCatching {
                                json.decodeFromString<ColorFilterConfig>(text)
                            }.getOrNull() ?: parseLooseFilterConfig(text)

                            if (parsed != null) {
                                onConfigChanged(parsed)
                                Toast.show(pastedMsg, ToastType.SUCCESS)
                            } else {
                                Toast.show(pasteErrorMsg, ToastType.INFO)
                            }
                        } else {
                            Toast.show(pasteErrorMsg, ToastType.INFO)
                        }
                    },
                    imageVector = Icons.Default.ContentPaste,
                    contentDescription = pasteTip,
                    tooltip = pasteTip,
                    tier = AppIconButtonTier.COMPACT,
                    variant = AppIconButtonVariant.GHOST
                )

                AppIconButton(
                    onClick = {
                        onConfigChanged(ColorFilterConfig())
                        Toast.show(resetDoneMsg, ToastType.INFO)
                    },
                    imageVector = Icons.Default.RestartAlt,
                    contentDescription = resetTip,
                    tooltip = resetTip,
                    tier = AppIconButtonTier.COMPACT,
                    variant = AppIconButtonVariant.GHOST
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = spacing.extraSmall),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )

            // 四个颜色滤镜参数调节滑块
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.extraSmall, vertical = spacing.extraSmall),
                verticalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                ColorFilterSliderRow(
                    label = stringResource(Res.string.brightness),
                    value = config.brightness,
                    onValueChange = { onConfigChanged(config.copy(brightness = it)) }
                )

                ColorFilterSliderRow(
                    label = stringResource(Res.string.contrast),
                    value = config.contrast,
                    onValueChange = { onConfigChanged(config.copy(contrast = it)) }
                )

                ColorFilterSliderRow(
                    label = stringResource(Res.string.saturation),
                    value = config.saturation,
                    onValueChange = { onConfigChanged(config.copy(saturation = it)) }
                )

                ColorFilterSliderRow(
                    label = stringResource(Res.string.hue),
                    value = config.hue,
                    onValueChange = { onConfigChanged(config.copy(hue = it)) }
                )
            }
        }
    )
}

/**
 * 兼容宽松文本或手写键值对解析滤镜参数。
 */
private fun parseLooseFilterConfig(raw: String): ColorFilterConfig? {
    return runCatching {
        val brightness = Regex("""(?i)"?brightness"?\s*[:=]\s*(-?\d+(?:\.\d+)?)""").find(raw)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
        val contrast = Regex("""(?i)"?contrast"?\s*[:=]\s*(-?\d+(?:\.\d+)?)""").find(raw)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
        val saturation = Regex("""(?i)"?saturation"?\s*[:=]\s*(-?\d+(?:\.\d+)?)""").find(raw)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
        val hue = Regex("""(?i)"?hue"?\s*[:=]\s*(-?\d+(?:\.\d+)?)""").find(raw)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
        ColorFilterConfig(
            brightness = brightness.coerceIn(-100f, 100f),
            contrast = contrast.coerceIn(-100f, 100f),
            saturation = saturation.coerceIn(-100f, 100f),
            hue = hue.coerceIn(-100f, 100f)
        )
    }.getOrNull()
}
