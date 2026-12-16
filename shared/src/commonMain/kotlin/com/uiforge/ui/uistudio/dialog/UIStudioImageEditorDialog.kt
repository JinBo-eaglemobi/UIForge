package com.uiforge.ui.uistudio.dialog

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.dialog.asset.ImageEditorDialog
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.model.UIStudioImageEditTarget
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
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
    onDismiss: () -> Unit,
    onApplyResult: (
        editedBytes: ByteArray,
        overwriteOriginal: Boolean
    ) -> Unit
) {
    var pendingSavePayload by remember {
        mutableStateOf<ByteArray?>(null)
    }

    ImageEditorDialog(
        initialImageUri = target.imagePath,
        targetWidth = target.targetWidth,
        targetHeight = target.targetHeight,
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
