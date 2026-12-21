package com.uiforge.utils

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings

actual fun createPlatformFileFromPath(path: String?): PlatformFile? = null

actual fun createPlatformFileKitDialogSettings(title: String?): FileKitDialogSettings =
    FileKitDialogSettings(title = title)

actual fun runWithNormalizedNativeFilePicker(block: () -> Unit) {
    block()
}

actual fun notifyFilePickerResult() {}

