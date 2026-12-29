package com.uiforge.service.cert

import com.uiforge.model.cert.CertTrustProbeResult
import com.uiforge.model.cert.CertTrustTarget
import com.uiforge.model.cert.LocalSslCertStatus

interface LocalSslCertBridge {
    suspend fun probeStatus(): LocalSslCertStatus
    suspend fun ensureEnvironment(onLog: (String) -> Unit = {}): Result<LocalSslCertStatus>
    suspend fun ensureCertificates(
        sanEntries: List<String> = DEFAULT_SAN_ENTRIES,
        rotateRootCa: Boolean = false
    ): Result<LocalSslCertStatus>
    suspend fun publishTrust(targets: Set<CertTrustTarget>): Result<List<CertTrustProbeResult>>
    suspend fun revokeTrust(targets: Set<CertTrustTarget>): Result<List<CertTrustProbeResult>>
    fun openCertDirectory(): Result<String>
    fun getCertDirectoryPath(): String
    fun getRootCaPemPath(): String
    fun getLocalIpv4Addresses(): List<String>

    companion object {
        val DEFAULT_SAN_ENTRIES: List<String> = listOf("DNS:localhost", "IP:127.0.0.1", "IP:::1")
    }
}

expect fun createLocalSslCertBridge(): LocalSslCertBridge
