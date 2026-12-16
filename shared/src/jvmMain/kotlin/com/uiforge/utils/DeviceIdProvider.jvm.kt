package com.uiforge.utils

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skiko.hostOs
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val DEVICE_ID_TAG = "DeviceIdProvider"
private val HEX_CHARS = "0123456789abcdef".toCharArray()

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
    val fallbackId = readOrCreateJvmFallbackId()
    when {
        hostOs.isWindows -> RawDeviceFactors(
            platform = "windows",
            factors = collectWindowsFactors(),
            fallbackId = fallbackId
        )
        hostOs.isMacOS -> RawDeviceFactors(
            platform = "macos",
            factors = collectMacOsFactors(),
            fallbackId = fallbackId
        )
        else -> RawDeviceFactors(
            platform = "linux",
            factors = collectLinuxFactors(),
            fallbackId = fallbackId
        )
    }
}

private fun collectWindowsFactors(): Map<String, String> {
    val psScript = listOf(
        "\$mg=(Get-ItemProperty -Path 'HKLM:\\SOFTWARE\\Microsoft\\Cryptography' -Name MachineGuid -EA SilentlyContinue).MachineGuid",
        "\$bu=(Get-CimInstance -ClassName Win32_ComputerSystemProduct -EA SilentlyContinue | Select-Object -First 1).UUID",
        "\$bs=(Get-CimInstance -ClassName Win32_BaseBoard -EA SilentlyContinue | Select-Object -First 1).SerialNumber",
        "\$ds=(Get-CimInstance -ClassName Win32_DiskDrive -EA SilentlyContinue | Where-Object { \$_.MediaType -like '*Fixed*' -or \$_.Index -eq 0 } | Select-Object -First 1).SerialNumber",
        "\$ci=(Get-CimInstance -ClassName Win32_Processor -EA SilentlyContinue | Select-Object -First 1).ProcessorId",
        "\"MACHINE_GUID=\$mg\"; \"BOARD_UUID=\$bu\"; \"BASEBOARD_SN=\$bs\"; \"DISK_SN=\$ds\"; \"CPU_ID=\$ci\""
    ).joinToString("; ")

    val psCmd = listOf(
        "powershell.exe",
        "-NoProfile",
        "-NonInteractive",
        "-ExecutionPolicy",
        "Bypass",
        "-Command",
        psScript
    )

    val factors = linkedMapOf<String, String>()
    val psOutput = runCommandWithTimeout(psCmd, timeoutSeconds = 8)
    if (!psOutput.isNullOrBlank()) {
        psOutput.lineSequence().forEach { line ->
            val idx = line.indexOf('=')
            if (idx > 0) {
                val key = line.substring(0, idx).trim()
                val value = line.substring(idx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    factors[key] = value
                }
            }
        }
    }

    if (factors.isEmpty()) {
        val regCmd = listOf(
            "reg.exe",
            "query",
            "HKLM\\SOFTWARE\\Microsoft\\Cryptography",
            "/v",
            "MachineGuid"
        )
        val regOutput = runCommandWithTimeout(regCmd, timeoutSeconds = 2)
        if (!regOutput.isNullOrBlank()) {
            val match = Regex("""MachineGuid\s+REG_SZ\s+(\S+)""", RegexOption.IGNORE_CASE).find(regOutput)
            val machineGuid = match?.groupValues?.getOrNull(1)?.trim()
            if (!machineGuid.isNullOrEmpty()) {
                factors["MACHINE_GUID"] = machineGuid
            }
        }
    }

    return factors
}

private fun collectMacOsFactors(): Map<String, String> {
    val cmd = listOf("ioreg", "-rd1", "-c", "IOPlatformExpertDevice")
    val output = runCommandWithTimeout(cmd, timeoutSeconds = 3) ?: return emptyMap()

    val factors = linkedMapOf<String, String>()
    Regex(""""IOPlatformUUID"\s*=\s*"([^"]+)"""").find(output)?.groupValues?.getOrNull(1)?.trim()?.let { uuid ->
        if (uuid.isNotEmpty()) factors["IOPlatformUUID"] = uuid
    }
    Regex(""""IOPlatformSerialNumber"\s*=\s*"([^"]+)"""").find(output)?.groupValues?.getOrNull(1)?.trim()?.let { sn ->
        if (sn.isNotEmpty()) factors["IOPlatformSerialNumber"] = sn
    }
    return factors
}

private fun collectLinuxFactors(): Map<String, String> {
    val factors = linkedMapOf<String, String>()
    readTrimmedFile("/etc/machine-id")?.let { factors["machine_id"] = it }
    readTrimmedFile("/var/lib/dbus/machine-id")?.let { factors["dbus_machine_id"] = it }
    readTrimmedFile("/sys/class/dmi/id/product_uuid")?.let { factors["product_uuid"] = it }
    return factors
}

private fun readTrimmedFile(path: String): String? {
    return try {
        val file = File(path)
        if (file.isFile && file.canRead()) {
            file.readText(Charsets.UTF_8).trim().takeIf { it.isNotEmpty() }
        } else {
            null
        }
    } catch (_: Throwable) {
        null
    }
}

private fun runCommandWithTimeout(cmd: List<String>, timeoutSeconds: Long): String? {
    return try {
        val process = ProcessBuilder(cmd)
            .redirectErrorStream(true)
            .start()
        runCatching { process.outputStream.close() }
        CommandLogger.logLaunch(DEVICE_ID_TAG, cmd)
        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            return null
        }
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        if (process.exitValue() == 0) output else null
    } catch (e: Exception) {
        CommandLogger.logLaunch(DEVICE_ID_TAG, cmd, error = e)
        null
    }
}

private fun readOrCreateJvmFallbackId(): String {
    return try {
        val file = File(com.uiforge.userHomePath, ".uiforge/.device_id")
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
