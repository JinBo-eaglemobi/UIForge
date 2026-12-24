package com.uiforge.service.sandbox

import com.uiforge.model.sandbox.UifbDecodeOutcome
import com.uiforge.service.game.GameUiExportService
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

private const val MAX_UIFB_DECOMPRESSED_BYTES = 20 * 1024 * 1024

actual fun decodeUifbPayload(bytes: ByteArray): UifbDecodeOutcome {
    if (!hasUifbMagicHeader(bytes)) {
        if (bytes.isEmpty() || bytes.size % 16 != 0) {
            return UifbDecodeOutcome(isUifbMagic = false)
        }
        return try {
            val rawKey = GameUiExportService.DEFAULT_BUNDLE_KEY.toByteArray(Charsets.UTF_8)
            val keyBuf = ByteArray(32)
            for (i in 0 until 32) {
                keyBuf[i] = if (rawKey.isNotEmpty()) {
                    ((rawKey[i % rawKey.size].toInt() and 0xFF) xor ((i * 17) and 0xFF)).toByte()
                } else {
                    ((i * 17) and 0xFF).toByte()
                }
            }
            val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBuf, "AES"))
            val decrypted = cipher.doFinal(bytes)

            val rawBytes = inflateBoundedRawDeflate(decrypted, 0, decrypted.size, MAX_UIFB_DECOMPRESSED_BYTES)
            val actualCrc = CRC32().apply { update(rawBytes) }.value.toInt()
            val crcHex = "%08X".format(actualCrc)

            UifbDecodeOutcome(
                isUifbMagic = false,
                isSuccess = true,
                jsonText = rawBytes.decodeToString(),
                headerVersion = 0,
                flags = 0x01,
                rawLength = rawBytes.size,
                compressedLength = bytes.size,
                crc32Hex = crcHex
            )
        } catch (e: Exception) {
            UifbDecodeOutcome(
                isUifbMagic = false,
                isSuccess = false,
                errorMessage = e.message ?: "AES-256-ECB / Deflate decode failed"
            )
        }
    }
    if (bytes.size < 28) {
        return UifbDecodeOutcome(
            isUifbMagic = true,
            isSuccess = false,
            errorMessage = "UIFB header truncated (${bytes.size} < 28 bytes)"
        )
    }

    val buffer = ByteBuffer.wrap(bytes, 0, 28).order(ByteOrder.BIG_ENDIAN)
    buffer.position(4)
    val headerVer = buffer.short.toInt() and 0xFFFF
    val flags = buffer.get().toInt() and 0xFF
    val crypto = buffer.get().toInt() and 0xFF
    val rawLen = buffer.int
    val compLen = buffer.int
    val expectedCrc = buffer.int

    if (crypto != 0) {
        return UifbDecodeOutcome(
            isUifbMagic = true,
            isSuccess = false,
            headerVersion = headerVer,
            flags = flags,
            errorMessage = "Unsupported encrypted UIFB stream (crypto=$crypto)"
        )
    }
    if (rawLen <= 0 || rawLen > MAX_UIFB_DECOMPRESSED_BYTES) {
        return UifbDecodeOutcome(
            isUifbMagic = true,
            isSuccess = false,
            headerVersion = headerVer,
            flags = flags,
            errorMessage = "UIFB rawLength out of safe bounds: $rawLen"
        )
    }
    if (compLen <= 0 || 28L + compLen.toLong() > bytes.size.toLong()) {
        return UifbDecodeOutcome(
            isUifbMagic = true,
            isSuccess = false,
            headerVersion = headerVer,
            flags = flags,
            errorMessage = "UIFB payload truncated (expected $compLen bytes)"
        )
    }

    val crcHex = "%08X".format(expectedCrc)

    val rawBytes = try {
        if ((flags and 0x01) != 0) {
            inflateBoundedRawDeflate(bytes, 28, compLen, rawLen)
        } else {
            bytes.copyOfRange(28, 28 + compLen)
        }
    } catch (e: Exception) {
        return UifbDecodeOutcome(
            isUifbMagic = true,
            isSuccess = false,
            headerVersion = headerVer,
            flags = flags,
            rawLength = rawLen,
            compressedLength = compLen,
            crc32Hex = crcHex,
            errorMessage = e.message ?: "Deflate decompression failed"
        )
    }

    if (rawBytes.size != rawLen) {
        return UifbDecodeOutcome(
            isUifbMagic = true,
            isSuccess = false,
            headerVersion = headerVer,
            flags = flags,
            rawLength = rawLen,
            compressedLength = compLen,
            crc32Hex = crcHex,
            errorMessage = "UIFB rawLength mismatch (${rawBytes.size} != $rawLen)"
        )
    }

    val actualCrc = CRC32().apply { update(rawBytes) }.value.toInt()
    if (actualCrc != expectedCrc) {
        return UifbDecodeOutcome(
            isUifbMagic = true,
            isSuccess = false,
            headerVersion = headerVer,
            flags = flags,
            rawLength = rawLen,
            compressedLength = compLen,
            crc32Hex = crcHex,
            errorMessage = "UIFB CRC32 checksum mismatch"
        )
    }

    return UifbDecodeOutcome(
        isUifbMagic = true,
        isSuccess = true,
        jsonText = rawBytes.decodeToString(),
        headerVersion = headerVer,
        flags = flags,
        rawLength = rawLen,
        compressedLength = compLen,
        crc32Hex = crcHex
    )
}

private fun inflateBoundedRawDeflate(
    source: ByteArray,
    offset: Int,
    length: Int,
    expectedRawLength: Int
): ByteArray {
    val inflater = Inflater(true)
    val out = ByteArrayOutputStream(expectedRawLength.coerceAtMost(MAX_UIFB_DECOMPRESSED_BYTES))
    val chunk = ByteArray(8192)
    var total = 0
    return try {
        inflater.setInput(source, offset, length)
        while (!inflater.finished()) {
            val read = inflater.inflate(chunk)
            if (read == 0) {
                if (inflater.needsInput() || inflater.needsDictionary()) break
                continue
            }
            total += read
            if (total > MAX_UIFB_DECOMPRESSED_BYTES || total > expectedRawLength) {
                throw IllegalStateException("Decompressed payload exceeds declared rawLength ($expectedRawLength)")
            }
            out.write(chunk, 0, read)
        }
        out.toByteArray()
    } finally {
        inflater.end()
    }
}
