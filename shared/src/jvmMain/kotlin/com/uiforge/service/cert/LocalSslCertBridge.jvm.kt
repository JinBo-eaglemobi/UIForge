package com.uiforge.service.cert

import com.uiforge.model.cert.CertTrustProbeResult
import com.uiforge.model.cert.CertTrustTarget
import com.uiforge.model.cert.LocalSslCertStatus
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object JvmLocalSslCertBridge : LocalSslCertBridge {

    override suspend fun probeStatus(): LocalSslCertStatus = withContext(Dispatchers.IO) {
        LocalSslCertManager.probeStatus()
    }

    override suspend fun ensureEnvironment(onLog: (String) -> Unit): Result<LocalSslCertStatus> =
        withContext(Dispatchers.IO) {
            LocalSslCertManager.ensureEnvironment(onLog)
        }

    override suspend fun ensureCertificates(
        sanEntries: List<String>,
        rotateRootCa: Boolean
    ): Result<LocalSslCertStatus> = withContext(Dispatchers.IO) {
        LocalSslCertManager.ensureCertificates(sanEntries, rotateRootCa)
    }

    override suspend fun publishTrust(targets: Set<CertTrustTarget>): Result<List<CertTrustProbeResult>> =
        withContext(Dispatchers.IO) {
            LocalSslCertManager.publishTrust(targets)
        }

    override suspend fun revokeTrust(targets: Set<CertTrustTarget>): Result<List<CertTrustProbeResult>> =
        withContext(Dispatchers.IO) {
            LocalSslCertManager.revokeTrust(targets)
        }

    override fun openCertDirectory(): Result<String> =
        LocalSslCertManager.openCertDirectory()

    override fun getCertDirectoryPath(): String =
        LocalSslCertManager.certDir.absolutePath

    override fun getRootCaPemPath(): String =
        File(getCertDirectoryPath(), "root-ca.pem").absolutePath

    override fun getLocalIpv4Addresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces()?.asSequence()
            ?.filter { it.isUp && !it.isLoopback && !it.isVirtual }
            ?.flatMap { it.inetAddresses.asSequence() }
            ?.filterIsInstance<Inet4Address>()
            ?.filter { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            ?.map { it.hostAddress }
            ?.distinct()
            ?.sorted()
            ?.toList() ?: emptyList()
    }.getOrDefault(emptyList())
}

actual fun createLocalSslCertBridge(): LocalSslCertBridge = JvmLocalSslCertBridge
