package com.uiforge.ui.uistudio.dialog

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppDropdownSelect
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.dialog.asset.ImageEditorDialog
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.model.AssetAtlasExportMode
import com.uiforge.ui.uistudio.model.UIStudioImageEditTarget
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.editor_texture_set_default
import uiforge.composeapp.generated.resources.editor_texture_set_group_default
import uiforge.composeapp.generated.resources.editor_texture_set_label
import uiforge.composeapp.generated.resources.editor_texture_set_standalone
import uiforge.composeapp.generated.resources.editor_texture_set_standalone_npot
import uiforge.composeapp.generated.resources.uistudio_image_editor_back_edit
import uiforge.composeapp.generated.resources.uistudio_image_editor_overwrite
import uiforge.composeapp.generated.resources.uistudio_image_editor_save_as_new
import uiforge.composeapp.generated.resources.uistudio_image_editor_save_desc
import uiforge.composeapp.generated.resources.uistudio_image_editor_save_prompt
import uiforge.composeapp.generated.resources.uistudio_image_editor_save_title

/**
 * UI Studio 图片编辑适配器弹窗。
 * 复用底层 ImageEditorDialog 裁剪、物理烘焙与九宫格切分引擎，
 * 在确认应用时提供「覆盖原素材」与「另存为新素材」双轨持久化分流。
 */
@Composable
fun UIStudioImageEditorDialog(
    target: UIStudioImageEditTarget,
    atlasExportMode: AssetAtlasExportMode = AssetAtlasExportMode.DEFAULT,
    atlasGroup: String = "",
    existingAtlasGroups: List<String> = emptyList(),
    onTextureSetChange: ((AssetAtlasExportMode, String) -> Unit)? = null,
    onDismiss: () -> Unit,
    onApplyResult: (
        editedBytes: ByteArray,
        overwriteOriginal: Boolean
    ) -> Unit
) {
    var pendingSavePayload by remember {
        mutableStateOf<ByteArray?>(null)
    }

    val textureSetSection: (@Composable () -> Unit)? = if (target.assetHash != null && onTextureSetChange != null) {
        {
            val spacing = LocalAppSpacing.current
            var currentSelection by remember(target.assetHash, atlasExportMode, atlasGroup) {
                mutableStateOf(atlasExportMode to atlasGroup)
            }
            val defaultLabel = stringResource(Res.string.editor_texture_set_default)
            val standaloneLabel = stringResource(Res.string.editor_texture_set_standalone)
            val standaloneNpotLabel = stringResource(Res.string.editor_texture_set_standalone_npot)
            val groupDefaultLabel = stringResource(Res.string.editor_texture_set_group_default)

            val options = remember(existingAtlasGroups, defaultLabel, standaloneLabel, standaloneNpotLabel, groupDefaultLabel) {
                buildList {
                    add(TextureSetOption(AssetAtlasExportMode.DEFAULT, "", defaultLabel))
                    add(TextureSetOption(AssetAtlasExportMode.STANDALONE, "", standaloneLabel))
                    add(TextureSetOption(AssetAtlasExportMode.STANDALONE_NPOT, "", standaloneNpotLabel))
                    add(TextureSetOption(AssetAtlasExportMode.ASSIGNED, "0", groupDefaultLabel))
                    for (groupName in existingAtlasGroups) {
                        if (groupName != "0") {
                            add(TextureSetOption(AssetAtlasExportMode.ASSIGNED, groupName, groupName))
                        }
                    }
                }
            }

            val selectedOption = remember(options, currentSelection) {
                val (curMode, curGroup) = currentSelection
                options.firstOrNull { opt ->
                    if (curMode == AssetAtlasExportMode.ASSIGNED) {
                        opt.mode == AssetAtlasExportMode.ASSIGNED && opt.group == curGroup
                    } else {
                        opt.mode == curMode
                    }
                } ?: options.firstOrNull()
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Text(
                    text = stringResource(Res.string.editor_texture_set_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(min = 56.dp)
                )
                AppDropdownSelect(
                    items = options,
                    selectedItem = selectedOption,
                    onItemSelected = { selected ->
                        currentSelection = selected.mode to selected.group
                        onTextureSetChange(selected.mode, selected.group)
                    },
                    itemLabel = { it.label },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    } else {
        null
    }

    ImageEditorDialog(
        initialImageUri = target.imagePath,
        targetWidth = target.targetWidth,
        targetHeight = target.targetHeight,
        textureSetSection = textureSetSection,
        onDismiss = onDismiss,
        onConfirm = { bytes, _ ->
            if (target.assetHash != null) {
                pendingSavePayload = bytes
            } else {
                onApplyResult(bytes, false)
            }
        }
    )

    val payload = pendingSavePayload
    if (payload != null) {
        val spacing = LocalAppSpacing.current
        AppDraggableAlertDialog(
            onDismissRequest = { pendingSavePayload = null },
            title = {
                Text(
                    text = stringResource(Res.string.uistudio_image_editor_save_title),
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)) {
                    Text(
                        text = stringResource(Res.string.uistudio_image_editor_save_prompt, target.displayName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(Res.string.uistudio_image_editor_save_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)) {
                    AppButton(
                        text = stringResource(Res.string.uistudio_image_editor_save_as_new),
                        onClick = {
                            pendingSavePayload = null
                            onApplyResult(payload, false)
                        },
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.OUTLINED
                    )
                    AppButton(
                        text = stringResource(Res.string.uistudio_image_editor_overwrite),
                        onClick = {
                            pendingSavePayload = null
                            onApplyResult(payload, true)
                        },
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.PRIMARY
                    )
                }
            },
            dismissButton = {
                AppButton(
                    text = stringResource(Res.string.uistudio_image_editor_back_edit),
                    onClick = { pendingSavePayload = null },
                    tier = AppButtonTier.COMPACT,
                    variant = AppButtonVariant.GHOST
                )
            }
        )
    }
}

private data class TextureSetOption(
    val mode: AssetAtlasExportMode,
    val group: String,
    val label: String
)
