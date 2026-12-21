package com.uiforge.utils

import com.uiforge.AppWindowHolder
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogParent
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import java.io.File

actual fun createPlatformFileFromPath(path: String?): PlatformFile? {
    if (path.isNullOrBlank()) return null
    val targetFile = File(path)
    val dirToUse = when {
        targetFile.isDirectory -> targetFile
        targetFile.isFile -> targetFile.parentFile?.takeIf { it.exists() }
        else -> targetFile.parentFile?.takeIf { it.exists() }
    } ?: return null
    return PlatformFile(dirToUse)
}

actual fun createPlatformFileKitDialogSettings(title: String?): FileKitDialogSettings {
    val hostFrame = AppWindowHolder.getHostWindowOrNull()
    val dialogParent = hostFrame?.let { FileKitDialogParent.awt(it) }
    return FileKitDialogSettings(
        title = title,
        parent = dialogParent
    )
}

actual fun runWithNormalizedNativeFilePicker(block: () -> Unit) {
    WindowsFilePickerNormalizer.watchAndNormalize(kotlinx.coroutines.GlobalScope)
    try {
        block()
    } finally {
        WindowsFilePickerNormalizer.notifyResult()
    }
}

actual fun notifyFilePickerResult() {
    WindowsFilePickerNormalizer.notifyResult()
}

