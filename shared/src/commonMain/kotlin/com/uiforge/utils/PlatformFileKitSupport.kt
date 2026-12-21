package com.uiforge.utils

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings

expect fun createPlatformFileFromPath(path: String?): PlatformFile?

expect fun createPlatformFileKitDialogSettings(title: String?): FileKitDialogSettings

expect fun runWithNormalizedNativeFilePicker(block: () -> Unit)

expect fun notifyFilePickerResult()
