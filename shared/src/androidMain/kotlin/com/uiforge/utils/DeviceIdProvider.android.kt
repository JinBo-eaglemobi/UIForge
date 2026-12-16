package com.uiforge.utils

import android.os.Build
import android.provider.Settings
import com.uiforge.androidContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID

private val HEX_CHARS = "0123456789abcdef".toCharArray()
private const val INVALID_ANDROID_ID = "9774d56d682e549c"

internal actual fun sha256Hex(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    val result = StringBuilder(digest.size * 2)
    for (byte in digest) {
        val v = byte.toInt() and 0xFF
        result.append(HEX_CHARS[v ushr 4])
        result.append(HEX_CHARS[v and 0x0F])
    }
    return result.toString()
}

internal actual suspend fun collectRawDeviceFactors(): RawDeviceFactors = withContext(Dispatchers.IO) {
    val factors = linkedMapOf<String, String>()
    val androidId = try {
        Settings.Secure.getString(
            androidContext.contentResolver,
            Settings.Secure.ANDROID_ID
        )?.trim().orEmpty()
    } catch (_: Throwable) {
        ""
    }

    if (androidId.isNotEmpty() && androidId != INVALID_ANDROID_ID) {
        factors["android_id"] = androidId
        factors["device_hw"] = "${Build.BRAND}|${Build.BOARD}|${Build.HARDWARE}|${Build.MODEL}"
    }

    RawDeviceFactors(
        platform = "android",
        factors = factors,
        fallbackId = readOrCreateAndroidFallbackId()
    )
}

private fun readOrCreateAndroidFallbackId(): String {
    return try {
        val file = File(androidContext.filesDir, ".uiforge_device_id")
        if (file.isFile) {
            val existing = file.readText(Charsets.UTF_8).trim()
            if (existing.isNotEmpty()) return existing
        }
        val generated = UUID.randomUUID().toString()
        file.parentFile?.let { parent ->
            if (!parent.exists()) parent.mkdirs()
        }
        file.writeText(generated, Charsets.UTF_8)
        generated
    } catch (_: Throwable) {
        UUID.randomUUID().toString()
    }
}
