package com.uiforge.model.cert

enum class CertTrustStatus {
    TRUSTED,
    MISSING,
    MISMATCH,
    UPDATED,
    REVOKED,
    SKIPPED,
    FAILED,
    UNSUPPORTED
}
