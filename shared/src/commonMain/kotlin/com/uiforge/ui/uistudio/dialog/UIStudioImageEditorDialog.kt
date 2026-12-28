package com.uiforge.ui.uistudio.dialog

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uiforge.model.ui.ImageScaleMode
import com.uiforge.model.ui.NinePatchConfig
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppDropdownSelect
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.dialog.asset.ImageEditorDialog
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.model.AssetAtlasExportMode
import com.uiforge.ui.uistudio.model.UIAssetItem
import com.uiforge.ui.uistudio.model.UIStudioImageEditTarget
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

private data class PendingSaveData(
    val bytes: ByteArray,
    val scaleMode: ImageScaleMode,
    val ninePatchConfig: NinePatchConfig
)

/**
 * UI Studio 图片编辑适配器弹窗。
 * 复用底层 ImageEditorDialog 裁剪与缩放/九宫格引擎，
 * 支持纹理集配置与打开独立纹理集管理器，
 * 在确认应用时提供「覆盖原素材」与「另存为新素材」双轨持久化分流。
 */
@Composable
fun UIStudioImageEditorDialog(
    target: UIStudioImageEditTarget,
    atlasExportMode: AssetAtlasExportMode = AssetAtlasExportMode.DEFAULT,
    atlasGroup: String = "",
    existingAtlasGroups: List<String> = emptyList(),
    allAssets: List<UIAssetItem> = emptyList(),
    initialScaleMode: ImageScaleMode = ImageScaleMode.NONE,
    initialNinePatchConfig: NinePatchConfig = NinePatchConfig(),
    onTextureSetChange: ((AssetAtlasExportMode, String) -> Unit)? = null,
    onSaveCustomAtlasGroups: ((List<String>, Map<String, String>, Set<String>) -> Unit)? = null,
    onDismiss: () -> Unit,
    onApplyResult: (
        editedBytes: ByteArray?,
        overwriteOriginal: Boolean,
        scaleMode: ImageScaleMode,
        ninePatchConfig: NinePatchConfig
    ) -> Unit
) {
    var pendingSavePayload by remember {
        mutableStateOf<PendingSaveData?>(null)
    }

    var showTextureSetManager by remember {
        mutableStateOf(false)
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
                AppButton(
                    text = stringResource(Res.string.editor_texture_set_manage),
                    onClick = { showTextureSetManager = true },
                    tier = AppButtonTier.COMPACT,
                    variant = AppButtonVariant.OUTLINED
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
        isBlockTarget = target.blockId != null,
        initialScaleMode = initialScaleMode,
        initialNinePatchConfig = initialNinePatchConfig,
        textureSetSection = textureSetSection,
        onDismiss = onDismiss,
        onConfirm = { bytes, hasPixelChanged, _, scaleMode, ninePatchConfig ->
            if (!hasPixelChanged) {
                // 仅调整了缩放模式或九宫格边距，不改变图片像素文件
                onApplyResult(null, false, scaleMode, ninePatchConfig)
            } else if (target.assetHash != null) {
                pendingSavePayload = PendingSaveData(bytes, scaleMode, ninePatchConfig)
            } else {
                onApplyResult(bytes, false, scaleMode, ninePatchConfig)
            }
        }
    )

    // 纹理集管理独立弹窗
    if (showTextureSetManager) {
        TextureSetManagerDialog(
            allAssets = allAssets,
            customGroups = existingAtlasGroups,
            onSave = { newGroups, renamedMap, deletedGroups ->
                onSaveCustomAtlasGroups?.invoke(newGroups, renamedMap, deletedGroups)
            },
            onDismiss = { showTextureSetManager = false }
        )
    }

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
                            val data = payload
                            pendingSavePayload = null
                            onApplyResult(data.bytes, false, data.scaleMode, data.ninePatchConfig)
                        },
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.OUTLINED
                    )
                    AppButton(
                        text = stringResource(Res.string.uistudio_image_editor_overwrite),
                        onClick = {
                            val data = payload
                            pendingSavePayload = null
                            onApplyResult(data.bytes, true, data.scaleMode, data.ninePatchConfig)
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
