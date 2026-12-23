package com.uiforge.model.cert

enum class CertTrustTarget(val id: String) {
    WINDOWS_CURRENT_USER("windows_current_user"),
    JVM_CACERTS("jvm_cacerts"),
    NODE_EXTRA_CA("node_extra_ca")
}
