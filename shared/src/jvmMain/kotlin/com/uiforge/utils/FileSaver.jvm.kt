package com.uiforge.utils

import androidx.compose.runtime.Composable
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher
import io.github.vinceglb.filekit.path

@Composable
actual fun rememberFileSaver(
    title: String,
    suggestedName: String,
    extension: String,
    initialPath: String?,
    onResult: (String?) -> Unit
): () -> Unit {
    val launcher = rememberFileSaverLauncher(
        dialogSettings = createPlatformFileKitDialogSettings(title),
        onResult = { file: PlatformFile? ->
            notifyFilePickerResult()
            onResult(file?.path)
        }
    )

    return {
        runWithNormalizedNativeFilePicker {
            launcher.launch(
                suggestedName = suggestedName,
                defaultExtension = extension.removePrefix("."),
                directory = createPlatformFileFromPath(initialPath)
            )
        }
    }
}
