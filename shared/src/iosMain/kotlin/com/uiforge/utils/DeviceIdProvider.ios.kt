package com.uiforge.utils

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUUID
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile
import platform.UIKit.UIDevice

@OptIn(ExperimentalForeignApi::class)
private fun getOrCreateFallbackId(): String {
    val path = NSHomeDirectory() + "/.uiforge_device_id"
    val existing = (NSString.stringWithContentsOfFile(
        path,
        encoding = NSUTF8StringEncoding,
        error = null
    ) as String?)?.trim()
    if (!existing.isNullOrBlank()) {
        return existing
    }

    val generated = NSUUID().UUIDString()
    (generated as NSString).writeToFile(
        path,
        atomically = true,
        encoding = NSUTF8StringEncoding,
        error = null
    )
    return generated
}

internal actual suspend fun collectRawDeviceFactors(): RawDeviceFactors {
    val factors = buildMap {
        val idfv = UIDevice.currentDevice.identifierForVendor?.UUIDString?.trim()
        if (!idfv.isNullOrBlank()) {
            put("idfv", idfv)
        }
    }

    return RawDeviceFactors(
        factors = factors,
        fallbackId = getOrCreateFallbackId(),
        platform = "ios"
    )
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun sha256Hex(input: String): String {
    val bytes = input.encodeToByteArray()
    val digest = UByteArray(CC_SHA256_DIGEST_LENGTH)

    digest.usePinned { digestPinned ->
        if (bytes.isEmpty()) {
            CC_SHA256(null, 0u, digestPinned.addressOf(0))
        } else {
            bytes.usePinned { bytesPinned ->
                CC_SHA256(bytesPinned.addressOf(0), bytes.size.toUInt(), digestPinned.addressOf(0))
            }
        }
    }

    return buildString(CC_SHA256_DIGEST_LENGTH * 2) {
        for (byte in digest) {
            val v = byte.toInt() and 0xff
            if (v < 0x10) append('0')
            append(v.toString(16))
        }
    }
}
