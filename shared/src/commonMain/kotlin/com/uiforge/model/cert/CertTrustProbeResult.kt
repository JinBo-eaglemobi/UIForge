package com.uiforge.model.cert

data class CertTrustProbeResult(
    val target: CertTrustTarget,
    val displayName: String,
    val path: String,
    val status: CertTrustStatus,
    val detail: String? = null,
    val backupPath: String? = null,
    val rollbackCmd: String? = null
)
