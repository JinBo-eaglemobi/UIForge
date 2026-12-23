package com.uiforge.model.cert

data class LocalSslCertStatus(
    val isSupported: Boolean = false,
    val certDir: String = "",
    val opensslAvailable: Boolean = false,
    val keytoolAvailable: Boolean = false,
    val certutilAvailable: Boolean = false,
    val hasRootCa: Boolean = false,
    val rootCaFingerprint: String? = null,
    val rootCaExpiresAt: String? = null,
    val hasLeafCert: Boolean = false,
    val leafCertExpiresAt: String? = null,
    val leafSanEntries: List<String> = emptyList(),
    val hasServerP12: Boolean = false,
    val trustResults: List<CertTrustProbeResult> = emptyList(),
    val errorMessage: String? = null
)
