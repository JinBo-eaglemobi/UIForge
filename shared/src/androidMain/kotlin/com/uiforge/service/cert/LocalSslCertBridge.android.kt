package com.uiforge.service.cert

import com.uiforge.model.cert.CertTrustProbeResult
import com.uiforge.model.cert.CertTrustTarget
import com.uiforge.model.cert.LocalSslCertStatus

private object AndroidLocalSslCertBridge : LocalSslCertBridge {
    override suspend fun probeStatus(): LocalSslCertStatus =
        LocalSslCertStatus(isSupported = false, errorMessage = "当前平台暂不支持本地 SSL 证书发布")

    override suspend fun ensureEnvironment(onLog: (String) -> Unit): Result<LocalSslCertStatus> =
        Result.failure(UnsupportedOperationException("当前平台暂不支持自动安装本地 SSL 环境"))

    override suspend fun ensureCertificates(
        sanEntries: List<String>,
        rotateRootCa: Boolean
    ): Result<LocalSslCertStatus> =
        Result.failure(UnsupportedOperationException("当前平台暂不支持本地 SSL 证书发布"))

    override suspend fun publishTrust(targets: Set<CertTrustTarget>): Result<List<CertTrustProbeResult>> =
        Result.failure(UnsupportedOperationException("当前平台暂不支持本地 SSL 证书发布"))

    override suspend fun revokeTrust(targets: Set<CertTrustTarget>): Result<List<CertTrustProbeResult>> =
        Result.failure(UnsupportedOperationException("当前平台暂不支持本地 SSL 证书发布"))

    override fun openCertDirectory(): Result<String> =
        Result.failure(UnsupportedOperationException("当前平台暂不支持本地 SSL 证书发布"))

    override fun getCertDirectoryPath(): String = ""

    override fun getRootCaPemPath(): String = ""

    override fun getLocalIpv4Addresses(): List<String> = emptyList()
}

actual fun createLocalSslCertBridge(): LocalSslCertBridge = AndroidLocalSslCertBridge
