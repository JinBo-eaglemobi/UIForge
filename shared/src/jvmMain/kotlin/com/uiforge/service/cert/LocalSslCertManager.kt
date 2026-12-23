package com.uiforge.service.cert

import com.uiforge.model.cert.CertTrustProbeResult
import com.uiforge.model.cert.CertTrustStatus
import com.uiforge.model.cert.CertTrustTarget
import com.uiforge.model.cert.LocalSslCertStatus
import com.uiforge.service.game.LocalPreviewServer
import com.uiforge.utils.AppLogger
import java.awt.Desktop
import java.io.File
import java.io.IOException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.security.KeyStore
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/**
 * JVM 本地 SSL 证书管理核心服务单例。
 * 遵循 local-ssl-cert-spec 规范，使用纯 JDK ProcessBuilder 调用本机 openssl、keytool、certutil，
 * 实现本地开发 Root CA 签发、多环境信任发布、服务叶子证书签发与 PKCS#12 导出。
 */
object LocalSslCertManager {

    private const val TAG = "LocalSslCertManager"

    const val CA_ALIAS = "uiforge-local-dev-root-ca"
    const val CA_CN = "UIForge Local Dev Root CA"
    const val SERVER_ALIAS = "uiforge-local-preview"

    val certDir: File = File(System.getProperty("user.home"), ".uiforge/certs")
    val backupDir: File get() = File(certDir, "backups")

    private val isWindows: Boolean
        get() = System.getProperty("os.name", "").lowercase(Locale.ROOT).contains("win")

    private val IPV4_REGEX = Regex("^(?:(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)$")

    // -------------------------------------------------------------------------
    // 工具探测与环境安装
    // -------------------------------------------------------------------------

    fun probeOpenssl(): String? = LocalSslCertEnvInstaller.probeOpenssl()

    suspend fun ensureEnvironment(onLog: (String) -> Unit = {}): Result<LocalSslCertStatus> {
        val installRes = LocalSslCertEnvInstaller.ensureOpenssl(onLog)
        if (installRes.isFailure) {
            return Result.failure(
                installRes.exceptionOrNull() ?: IllegalStateException("安装本地 SSL 环境失败")
            )
        }
        return Result.success(probeStatus())
    }

    fun probeKeytool(): String? {
        val jvmHome = System.getProperty("java.home")
        val envJavaHome = System.getenv("JAVA_HOME")
        val exeSuffix = if (isWindows) ".exe" else ""

        val candidates = mutableListOf<String>()
        if (!jvmHome.isNullOrBlank()) {
            candidates.add(File(jvmHome, "bin/keytool$exeSuffix").absolutePath)
        }
        if (!envJavaHome.isNullOrBlank()) {
            candidates.add(File(envJavaHome, "bin/keytool$exeSuffix").absolutePath)
        }
        candidates.add("keytool$exeSuffix")
        candidates.add("keytool")

        for (candidate in candidates) {
            val file = File(candidate)
            if (file.isAbsolute && file.canExecute()) {
                return file.absolutePath
            }
            val res = executeProcess(listOf(candidate, "-help"), timeoutSeconds = 5)
            if (res.exitCode == 0 || res.stdout.contains("keytool") || res.stderr.contains("keytool")) {
                return candidate
            }
        }
        return null
    }

    fun probeCertutil(): String? {
        if (!isWindows) return null
        val sysRoot = System.getenv("SystemRoot") ?: "C:\\Windows"
        val sys32Certutil = File(sysRoot, "System32\\certutil.exe")
        if (sys32Certutil.exists() && sys32Certutil.canExecute()) {
            return sys32Certutil.absolutePath
        }
        val res = executeProcess(listOf("certutil.exe", "-?"), timeoutSeconds = 5)
        if (res.exitCode == 0 || res.stdout.contains("CertUtil") || res.stderr.contains("CertUtil")) {
            return "certutil.exe"
        }
        return null
    }

    private fun findCacertsFile(): File? {
        val jvmHome = System.getProperty("java.home") ?: return null
        val javaDir = File(jvmHome)
        val j9Cacerts = File(javaDir, "lib/security/cacerts")
        if (j9Cacerts.exists()) return j9Cacerts
        val j8Cacerts = File(javaDir, "jre/lib/security/cacerts")
        if (j8Cacerts.exists()) return j8Cacerts
        return null
    }

    // -------------------------------------------------------------------------
    // 证书生成与轮换
    // -------------------------------------------------------------------------

    fun ensureCertificates(
        sanEntries: List<String> = listOf("DNS:localhost", "IP:127.0.0.1", "IP:::1"),
        rotateRootCa: Boolean = false
    ): Result<LocalSslCertStatus> {
        var openssl = probeOpenssl()
        if (openssl == null) {
            AppLogger.i(TAG, "首次未检测到 OpenSSL 工具，尝试自动安装...")
            val installRes = LocalSslCertEnvInstaller.ensureOpensslSync { msg ->
                AppLogger.d(TAG, "[AutoInstallOpenSSL] $msg")
            }
            if (installRes.isFailure) {
                return Result.failure(
                    installRes.exceptionOrNull() ?: IllegalStateException("未检测到 OpenSSL 且自动安装失败")
                )
            }
            openssl = installRes.getOrNull() ?: probeOpenssl()
            if (openssl == null) {
                val missingMsg = LocalSslCertEnvInstaller.buildMissingComponentMessage(
                    missingComponents = listOf("openssl"),
                    reason = "自动安装后复测未找到 openssl 可执行文件",
                    manualHint = LocalSslCertEnvInstaller.manualInstallHint()
                )
                return Result.failure(IllegalStateException(missingMsg))
            }
        }

        certDir.mkdirs()
        backupDir.mkdirs()

        val rootKeyFile = File(certDir, "root-ca.key")
        val rootPemFile = File(certDir, "root-ca.pem")
        val rootCerFile = File(certDir, "root-ca.cer")
        val passFile = File(certDir, ".p12pass")

        // 1. 口令管理：首次随机生成 48 位 Hex 口令，存入 .p12pass，绝不打印
        if (!passFile.exists() || passFile.length() == 0L) {
            val randomBytes = ByteArray(24)
            SecureRandom().nextBytes(randomBytes)
            val passHex = randomBytes.joinToString("") { "%02x".format(it) }
            passFile.writeText(passHex, Charsets.UTF_8)
            secureFilePermissions(passFile)
        }

        // 2. 检查或生成 Root CA
        var needCreateRootCa = rotateRootCa || !rootKeyFile.exists() || !rootPemFile.exists()
        if (!needCreateRootCa) {
            val checkEndRes = executeProcess(
                listOf(openssl, "x509", "-checkend", "86400", "-noout", "-in", rootPemFile.absolutePath)
            )
            if (checkEndRes.exitCode != 0) {
                AppLogger.i(TAG, "本地 Root CA 证书已过期或即将过期，执行轮换签发")
                needCreateRootCa = true
            }
        }

        if (needCreateRootCa) {
            val rootCnfFile = File(certDir, "openssl-root.cnf")
            val rootCnfContent = """
                [ req ]
                distinguished_name = req_dn
                x509_extensions = v3_ca
                prompt = no

                [ req_dn ]
                CN = $CA_CN
                O = UIForge
                OU = Local Development

                [ v3_ca ]
                basicConstraints = critical,CA:TRUE
                keyUsage = critical,keyCertSign,cRLSign,digitalSignature
                subjectKeyIdentifier = hash
                authorityKeyIdentifier = keyid:always,issuer
            """.trimIndent()
            rootCnfFile.writeText(rootCnfContent, Charsets.UTF_8)

            val genCaRes = executeProcess(
                listOf(
                    openssl, "req", "-x509", "-new", "-newkey", "rsa:2048",
                    "-nodes", "-keyout", rootKeyFile.name,
                    "-sha256", "-days", "3650",
                    "-out", rootPemFile.name,
                    "-config", rootCnfFile.name
                )
            )
            if (genCaRes.exitCode != 0) {
                return Result.failure(IOException("生成本地 Root CA 失败: ${genCaRes.stderr}"))
            }

            // 导出 DER 格式 root-ca.cer 供 Windows certutil 导入
            val derRes = executeProcess(
                listOf(
                    openssl, "x509", "-outform", "der",
                    "-in", rootPemFile.name,
                    "-out", rootCerFile.name
                )
            )
            if (derRes.exitCode != 0) {
                return Result.failure(IOException("导出 Root CA DER 证书失败: ${derRes.stderr}"))
            }

            secureFilePermissions(rootKeyFile)
            secureFilePermissions(rootPemFile)
            secureFilePermissions(rootCerFile)
            AppLogger.i(TAG, "本地 Root CA 已成功生成/轮换")
        } else if (!rootCerFile.exists()) {
            // 补齐 .cer 文件
            executeProcess(
                listOf(
                    openssl, "x509", "-outform", "der",
                    "-in", rootPemFile.name,
                    "-out", rootCerFile.name
                )
            )
            secureFilePermissions(rootCerFile)
        }

        // 3. 规范化 SAN 列表并写入 san.txt
        val normalizedSan = normalizeSanEntries(sanEntries)
        File(certDir, "san.txt").writeText(normalizedSan.joinToString(","), Charsets.UTF_8)

        // 4. 签发叶子证书
        val serverKeyFile = File(certDir, "server.key")
        val serverCsrFile = File(certDir, "server.csr")
        val serverCrtFile = File(certDir, "server.crt")
        val leafCnfFile = File(certDir, "openssl-leaf.cnf")

        val leafCnfContent = """
            [ req ]
            distinguished_name = req_dn
            req_extensions = v3_req
            prompt = no

            [ req_dn ]
            CN = localhost
            O = UIForge
            OU = Local Development

            [ v3_req ]
            basicConstraints = critical,CA:FALSE
            keyUsage = critical,digitalSignature,keyEncipherment
            extendedKeyUsage = serverAuth
            subjectAltName = ${normalizedSan.joinToString(", ")}
        """.trimIndent()
        leafCnfFile.writeText(leafCnfContent, Charsets.UTF_8)

        val genCsrRes = executeProcess(
            listOf(
                openssl, "req", "-new", "-newkey", "rsa:2048",
                "-nodes", "-keyout", serverKeyFile.name,
                "-out", serverCsrFile.name,
                "-config", leafCnfFile.name
            )
        )
        if (genCsrRes.exitCode != 0) {
            return Result.failure(IOException("生成服务端 CSR 失败: ${genCsrRes.stderr}"))
        }

        val signRes = executeProcess(
            listOf(
                openssl, "x509", "-req",
                "-in", serverCsrFile.name,
                "-CA", rootPemFile.name,
                "-CAkey", rootKeyFile.name,
                "-CAcreateserial",
                "-out", serverCrtFile.name,
                "-days", "365",
                "-sha256",
                "-extfile", leafCnfFile.name,
                "-extensions", "v3_req"
            )
        )
        if (signRes.exitCode != 0) {
            return Result.failure(IOException("签发服务端叶子证书失败: ${signRes.stderr}"))
        }

        // 5. 生成 fullchain.pem
        val fullchainFile = File(certDir, "fullchain.pem")
        fullchainFile.writeText(
            serverCrtFile.readText(Charsets.UTF_8) + "\n" + rootPemFile.readText(Charsets.UTF_8),
            Charsets.UTF_8
        )

        // 6. 导出 PKCS#12 (server.p12)
        val p12File = File(certDir, "server.p12")
        val p12Res = executeProcess(
            listOf(
                openssl, "pkcs12", "-export",
                "-in", serverCrtFile.name,
                "-inkey", serverKeyFile.name,
                "-certfile", rootPemFile.name,
                "-out", p12File.name,
                "-name", SERVER_ALIAS,
                "-passout", "file:${passFile.name}"
            )
        )
        if (p12Res.exitCode != 0) {
            return Result.failure(IOException("导出 PKCS#12 密钥库失败: ${p12Res.stderr}"))
        }

        secureFilePermissions(serverKeyFile)
        secureFilePermissions(p12File)

        // 7. 通知 HTTPS 预览服务热重载新证书
        LocalPreviewServer.reloadHttpsServerIfRunning()

        AppLogger.i(TAG, "本地服务端证书签发成功，SAN 列表: $normalizedSan")
        return Result.success(probeStatus())
    }

    // -------------------------------------------------------------------------
    // SSLContext 加载
    // -------------------------------------------------------------------------

    fun loadServerSslContext(): SSLContext? {
        val p12File = File(certDir, "server.p12")
        val passFile = File(certDir, ".p12pass")
        if (!p12File.exists() || !passFile.exists()) {
            return null
        }
        return try {
            val password = passFile.readText(Charsets.UTF_8).trim().toCharArray()
            val keyStore = KeyStore.getInstance("PKCS12")
            p12File.inputStream().use { stream ->
                keyStore.load(stream, password)
            }
            val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            kmf.init(keyStore, password)
            val sslContext = SSLContext.getInstance("TLS")
            sslContext.init(kmf.keyManagers, null, null)
            sslContext
        } catch (e: Throwable) {
            AppLogger.w(TAG, "加载本地预览 SSLContext 失败: ${e.message}")
            null
        }
    }

    // -------------------------------------------------------------------------
    // 状态探测
    // -------------------------------------------------------------------------

    fun probeStatus(): LocalSslCertStatus {
        val openssl = probeOpenssl()
        val keytool = probeKeytool()
        val certutil = probeCertutil()

        val rootPemFile = File(certDir, "root-ca.pem")
        val serverCrtFile = File(certDir, "server.crt")
        val serverP12File = File(certDir, "server.p12")

        var hasRootCa = false
        var rootCaFingerprint: String? = null
        var rootCaExpiresAt: String? = null

        if (rootPemFile.exists() && openssl != null) {
            hasRootCa = true
            val fpRes = executeProcess(
                listOf(openssl, "x509", "-noout", "-fingerprint", "-sha256", "-in", rootPemFile.absolutePath)
            )
            if (fpRes.exitCode == 0) {
                rootCaFingerprint = fpRes.stdout.substringAfter("Fingerprint=").trim()
            }
            val expRes = executeProcess(
                listOf(openssl, "x509", "-noout", "-enddate", "-in", rootPemFile.absolutePath)
            )
            if (expRes.exitCode == 0) {
                rootCaExpiresAt = expRes.stdout.substringAfter("notAfter=").trim()
            }
        }

        var hasLeafCert = false
        var leafCertExpiresAt: String? = null
        var leafSanEntries = emptyList<String>()

        if (serverCrtFile.exists() && openssl != null) {
            hasLeafCert = true
            val expRes = executeProcess(
                listOf(openssl, "x509", "-noout", "-enddate", "-in", serverCrtFile.absolutePath)
            )
            if (expRes.exitCode == 0) {
                leafCertExpiresAt = expRes.stdout.substringAfter("notAfter=").trim()
            }
            val sanFile = File(certDir, "san.txt")
            if (sanFile.exists()) {
                leafSanEntries = sanFile.readText(Charsets.UTF_8).split(",").map { it.trim() }.filter { it.isNotEmpty() }
            }
        }

        val trustResults = probeAllTrustTargets(rootCaFingerprint)

        return LocalSslCertStatus(
            isSupported = true,
            certDir = certDir.absolutePath,
            opensslAvailable = openssl != null,
            keytoolAvailable = keytool != null,
            certutilAvailable = certutil != null,
            hasRootCa = hasRootCa,
            rootCaFingerprint = rootCaFingerprint,
            rootCaExpiresAt = rootCaExpiresAt,
            hasLeafCert = hasLeafCert,
            leafCertExpiresAt = leafCertExpiresAt,
            leafSanEntries = leafSanEntries,
            hasServerP12 = serverP12File.exists(),
            trustResults = trustResults
        )
    }

    private fun probeAllTrustTargets(rootCaFingerprint: String?): List<CertTrustProbeResult> {
        val list = mutableListOf<CertTrustProbeResult>()
        list.add(probeWindowsCurrentUser(rootCaFingerprint))
        list.add(probeJvmCacerts(rootCaFingerprint))
        list.add(probeNodeExtraCa())
        return list
    }

    private fun probeWindowsCurrentUser(rootCaFingerprint: String?): CertTrustProbeResult {
        if (!isWindows) {
            return CertTrustProbeResult(
                target = CertTrustTarget.WINDOWS_CURRENT_USER,
                displayName = "Windows 当前用户根证书库",
                path = "Cert:\\CurrentUser\\Root",
                status = CertTrustStatus.UNSUPPORTED,
                detail = "仅支持 Windows 系统"
            )
        }

        val rootCerFile = File(certDir, "root-ca.cer")
        if (!rootCerFile.exists() && !File(certDir, "root-ca.pem").exists()) {
            return CertTrustProbeResult(
                target = CertTrustTarget.WINDOWS_CURRENT_USER,
                displayName = "Windows 当前用户根证书库",
                path = "Cert:\\CurrentUser\\Root",
                status = CertTrustStatus.MISSING,
                detail = "本地 Root CA 尚未生成"
            )
        }

        // 通过 PowerShell 检查 CurrentUser\Root 下是否存在匹配的 Thumbprint
        val sha1Fingerprint = getRootCaSha1Fingerprint()
        val psScript = if (!sha1Fingerprint.isNullOrBlank()) {
            "Get-ChildItem -Path Cert:\\CurrentUser\\Root | Where-Object { \$_.Thumbprint -eq '$sha1Fingerprint' } | Select-Object -ExpandProperty Thumbprint"
        } else {
            "Get-ChildItem -Path Cert:\\CurrentUser\\Root | Where-Object { \$_.Subject -like '*$CA_CN*' } | Select-Object -ExpandProperty Thumbprint"
        }

        val psRes = executeProcess(
            listOf("powershell", "-NoProfile", "-NonInteractive", "-Command", psScript),
            timeoutSeconds = 15
        )

        val isFound = psRes.exitCode == 0 && psRes.stdout.isNotBlank()
        val status = if (isFound) CertTrustStatus.TRUSTED else CertTrustStatus.MISSING
        return CertTrustProbeResult(
            target = CertTrustTarget.WINDOWS_CURRENT_USER,
            displayName = "Windows 当前用户根证书库",
            path = "Cert:\\CurrentUser\\Root",
            status = status,
            detail = if (isFound) "已信任（指纹匹配）" else "尚未导入当前用户受信任的根证书颁发机构",
            rollbackCmd = "certutil -user -delstore Root \"$CA_CN\""
        )
    }

    private fun probeJvmCacerts(rootCaFingerprint: String?): CertTrustProbeResult {
        val cacertsFile = findCacertsFile()
        val keytool = probeKeytool()
        if (cacertsFile == null || keytool == null) {
            val detailMsg = when {
                keytool == null && cacertsFile == null -> "缺少组件：keytool（且未找到 JVM cacerts 文件）"
                keytool == null -> "缺少组件：keytool（未配置 JAVA_HOME 或未安装完整 JDK）"
                else -> "未找到 JVM cacerts 文件"
            }
            return CertTrustProbeResult(
                target = CertTrustTarget.JVM_CACERTS,
                displayName = "JVM cacerts 信任库",
                path = cacertsFile?.absolutePath ?: "未知 cacerts 路径",
                status = CertTrustStatus.UNSUPPORTED,
                detail = detailMsg
            )
        }

        val listRes = executeProcess(
            listOf(
                keytool, "-list",
                "-alias", CA_ALIAS,
                "-keystore", cacertsFile.absolutePath,
                "-storepass", "changeit"
            ),
            timeoutSeconds = 10
        )

        val isTrusted = listRes.exitCode == 0
        val status = if (isTrusted) CertTrustStatus.TRUSTED else CertTrustStatus.MISSING
        return CertTrustProbeResult(
            target = CertTrustTarget.JVM_CACERTS,
            displayName = "JVM cacerts 信任库",
            path = cacertsFile.absolutePath,
            status = status,
            detail = if (isTrusted) "已信任（别名: $CA_ALIAS）" else "cacerts 中不存在该别名",
            rollbackCmd = "keytool -delete -alias $CA_ALIAS -keystore \"${cacertsFile.absolutePath}\" -storepass changeit"
        )
    }

    private fun probeNodeExtraCa(): CertTrustProbeResult {
        val rootPemFile = File(certDir, "root-ca.pem")
        val currentEnv = System.getenv("NODE_EXTRA_CA_CERTS")
        var userEnv: String? = null
        if (isWindows) {
            val psRes = executeProcess(
                listOf("powershell", "-NoProfile", "-NonInteractive", "-Command", "[Environment]::GetEnvironmentVariable('NODE_EXTRA_CA_CERTS', 'User')"),
                timeoutSeconds = 5
            )
            if (psRes.exitCode == 0) {
                userEnv = psRes.stdout.trim().takeIf { it.isNotBlank() }
            }
        }

        val effectiveValue = userEnv ?: currentEnv
        val canonicalExpected = if (rootPemFile.exists()) rootPemFile.canonicalPath else rootPemFile.absolutePath

        val status = when {
            effectiveValue.isNullOrBlank() -> CertTrustStatus.MISSING
            File(effectiveValue).canonicalPath.equals(canonicalExpected, ignoreCase = isWindows) -> CertTrustStatus.TRUSTED
            else -> CertTrustStatus.MISMATCH
        }

        return CertTrustProbeResult(
            target = CertTrustTarget.NODE_EXTRA_CA,
            displayName = "Node.js (NODE_EXTRA_CA_CERTS)",
            path = "NODE_EXTRA_CA_CERTS",
            status = status,
            detail = when (status) {
                CertTrustStatus.TRUSTED -> "已指向本地 Root CA: $effectiveValue"
                CertTrustStatus.MISMATCH -> "已配置但指向其它证书: $effectiveValue"
                else -> "未配置环境变量"
            },
            rollbackCmd = if (isWindows) {
                "[Environment]::SetEnvironmentVariable('NODE_EXTRA_CA_CERTS', \$null, 'User')"
            } else {
                "unset NODE_EXTRA_CA_CERTS"
            }
        )
    }

    // -------------------------------------------------------------------------
    // 信任发布与撤销
    // -------------------------------------------------------------------------

    fun publishTrust(targets: Set<CertTrustTarget>): Result<List<CertTrustProbeResult>> {
        val rootPemFile = File(certDir, "root-ca.pem")
        val rootCerFile = File(certDir, "root-ca.cer")
        if (!rootPemFile.exists()) {
            val ensureRes = ensureCertificates()
            if (ensureRes.isFailure) {
                return Result.failure(ensureRes.exceptionOrNull() ?: IOException("初始化证书失败"))
            }
        }

        val results = mutableListOf<CertTrustProbeResult>()

        for (target in targets) {
            when (target) {
                CertTrustTarget.WINDOWS_CURRENT_USER -> {
                    if (!isWindows) {
                        results.add(probeWindowsCurrentUser(null).copy(status = CertTrustStatus.UNSUPPORTED))
                        continue
                    }
                    val certutil = probeCertutil()
                    if (certutil == null) {
                        results.add(
                            probeWindowsCurrentUser(null).copy(
                                status = CertTrustStatus.FAILED,
                                detail = "缺少组件：certutil。未找到 certutil.exe 工具，无法自动导入 Windows 当前用户证书库，请手动双击 root-ca.cer 导入至'受信任的根证书颁发机构'"
                            )
                        )
                        continue
                    }
                    val targetCer = if (rootCerFile.exists()) rootCerFile else rootPemFile
                    // certutil -user -addstore Root root-ca.cer 会弹出系统确认对话框，给 120 秒超时
                    val addRes = executeProcess(
                        listOf(certutil, "-user", "-addstore", "Root", targetCer.absolutePath),
                        timeoutSeconds = 120
                    )
                    val probe = probeWindowsCurrentUser(null)
                    if (addRes.exitCode == 0) {
                        results.add(probe.copy(status = CertTrustStatus.UPDATED, detail = "已成功导入 Windows 当前用户信任库"))
                    } else {
                        results.add(probe.copy(status = CertTrustStatus.FAILED, detail = "导入失败: ${addRes.stderr.ifBlank { addRes.stdout }}"))
                    }
                }
                CertTrustTarget.JVM_CACERTS -> {
                    val cacerts = findCacertsFile()
                    val keytool = probeKeytool()
                    if (keytool == null) {
                        results.add(
                            probeJvmCacerts(null).copy(
                                status = CertTrustStatus.FAILED,
                                detail = "缺少组件：keytool。未找到 JDK keytool 工具，请安装完整 JDK 并正确配置 JAVA_HOME 环境变量"
                            )
                        )
                        continue
                    }
                    if (cacerts == null) {
                        results.add(
                            probeJvmCacerts(null).copy(
                                status = CertTrustStatus.UNSUPPORTED,
                                detail = "未找到 JVM cacerts 文件，无法导入 JVM 信任库"
                            )
                        )
                        continue
                    }
                    // 先备份 cacerts
                    val backupFile = File(
                        backupDir,
                        "cacerts.bak-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
                    )
                    try {
                        cacerts.copyTo(backupFile, overwrite = true)
                        AppLogger.i(TAG, "已备份 JVM cacerts 至: ${backupFile.absolutePath}")
                    } catch (e: Throwable) {
                        results.add(
                            probeJvmCacerts(null).copy(
                                status = CertTrustStatus.FAILED,
                                detail = "备份 cacerts 失败: ${e.message}"
                            )
                        )
                        continue
                    }

                    // 若已存在先删除旧别名
                    executeProcess(
                        listOf(
                            keytool, "-delete",
                            "-alias", CA_ALIAS,
                            "-keystore", cacerts.absolutePath,
                            "-storepass", "changeit"
                        ),
                        timeoutSeconds = 15
                    )

                    // 导入新别名
                    val importRes = executeProcess(
                        listOf(
                            keytool, "-importcert", "-noprompt", "-trustcacerts",
                            "-alias", CA_ALIAS,
                            "-file", rootPemFile.absolutePath,
                            "-keystore", cacerts.absolutePath,
                            "-storepass", "changeit"
                        ),
                        timeoutSeconds = 30
                    )

                    val probe = probeJvmCacerts(null)
                    if (importRes.exitCode == 0) {
                        results.add(
                            probe.copy(
                                status = CertTrustStatus.UPDATED,
                                detail = "已成功导入 JVM cacerts",
                                backupPath = backupFile.absolutePath
                            )
                        )
                    } else {
                        results.add(
                            probe.copy(
                                status = CertTrustStatus.FAILED,
                                detail = "导入 JVM cacerts 失败: ${importRes.stderr.ifBlank { importRes.stdout }}",
                                backupPath = backupFile.absolutePath
                            )
                        )
                    }
                }
                CertTrustTarget.NODE_EXTRA_CA -> {
                    if (isWindows) {
                        val escapedPath = rootPemFile.absolutePath.replace("'", "''")
                        val psScript = "[Environment]::SetEnvironmentVariable('NODE_EXTRA_CA_CERTS', '$escapedPath', 'User')"
                        val psRes = executeProcess(
                            listOf("powershell", "-NoProfile", "-NonInteractive", "-Command", psScript),
                            timeoutSeconds = 15
                        )
                        val probe = probeNodeExtraCa()
                        if (psRes.exitCode == 0) {
                            results.add(probe.copy(status = CertTrustStatus.UPDATED, detail = "已更新用户环境变量 NODE_EXTRA_CA_CERTS"))
                        } else {
                            results.add(probe.copy(status = CertTrustStatus.FAILED, detail = "更新环境变量失败: ${psRes.stderr}"))
                        }
                    } else {
                        results.add(probeNodeExtraCa().copy(status = CertTrustStatus.UNSUPPORTED, detail = "非 Windows 环境需在 shell 配置中导出 NODE_EXTRA_CA_CERTS"))
                    }
                }
            }
        }
        return Result.success(results)
    }

    fun revokeTrust(targets: Set<CertTrustTarget>): Result<List<CertTrustProbeResult>> {
        val results = mutableListOf<CertTrustProbeResult>()

        for (target in targets) {
            when (target) {
                CertTrustTarget.WINDOWS_CURRENT_USER -> {
                    if (!isWindows) {
                        results.add(probeWindowsCurrentUser(null).copy(status = CertTrustStatus.UNSUPPORTED))
                        continue
                    }
                    val certutil = probeCertutil()
                    if (certutil == null) {
                        results.add(
                            probeWindowsCurrentUser(null).copy(
                                status = CertTrustStatus.FAILED,
                                detail = "缺少组件：certutil。未找到 certutil.exe 工具，无法从 Windows 证书库移除"
                            )
                        )
                        continue
                    }
                    val delRes = executeProcess(
                        listOf(certutil, "-user", "-delstore", "Root", CA_CN),
                        timeoutSeconds = 30
                    )
                    val probe = probeWindowsCurrentUser(null)
                    if (delRes.exitCode == 0 || !delRes.stdout.contains("找不到")) {
                        results.add(probe.copy(status = CertTrustStatus.REVOKED, detail = "已从 Windows 当前用户信任库移除"))
                    } else {
                        results.add(probe.copy(status = CertTrustStatus.FAILED, detail = "移除失败: ${delRes.stderr.ifBlank { delRes.stdout }}"))
                    }
                }
                CertTrustTarget.JVM_CACERTS -> {
                    val cacerts = findCacertsFile()
                    val keytool = probeKeytool()
                    if (keytool == null) {
                        results.add(
                            probeJvmCacerts(null).copy(
                                status = CertTrustStatus.FAILED,
                                detail = "缺少组件：keytool。未找到 JDK keytool 工具，无法从 JVM 证书库移除"
                            )
                        )
                        continue
                    }
                    if (cacerts == null) {
                        results.add(probeJvmCacerts(null).copy(status = CertTrustStatus.UNSUPPORTED))
                        continue
                    }
                    val delRes = executeProcess(
                        listOf(
                            keytool, "-delete",
                            "-alias", CA_ALIAS,
                            "-keystore", cacerts.absolutePath,
                            "-storepass", "changeit"
                        ),
                        timeoutSeconds = 30
                    )
                    val probe = probeJvmCacerts(null)
                    if (delRes.exitCode == 0) {
                        results.add(probe.copy(status = CertTrustStatus.REVOKED, detail = "已从 JVM cacerts 移除别名 $CA_ALIAS"))
                    } else {
                        results.add(probe.copy(status = CertTrustStatus.FAILED, detail = "移除失败: ${delRes.stderr.ifBlank { delRes.stdout }}"))
                    }
                }
                CertTrustTarget.NODE_EXTRA_CA -> {
                    if (isWindows) {
                        val psScript = "[Environment]::SetEnvironmentVariable('NODE_EXTRA_CA_CERTS', \$null, 'User')"
                        val psRes = executeProcess(
                            listOf("powershell", "-NoProfile", "-NonInteractive", "-Command", psScript),
                            timeoutSeconds = 15
                        )
                        val probe = probeNodeExtraCa()
                        if (psRes.exitCode == 0) {
                            results.add(probe.copy(status = CertTrustStatus.REVOKED, detail = "已清理用户环境变量 NODE_EXTRA_CA_CERTS"))
                        } else {
                            results.add(probe.copy(status = CertTrustStatus.FAILED, detail = "清理失败: ${psRes.stderr}"))
                        }
                    } else {
                        results.add(probeNodeExtraCa().copy(status = CertTrustStatus.REVOKED, detail = "已请求清理（非 Windows 请在 profile 中移除）"))
                    }
                }
            }
        }
        return Result.success(results)
    }

    // -------------------------------------------------------------------------
    // 快捷判断与目录打开
    // -------------------------------------------------------------------------

    fun isSystemRootTrusted(): Boolean {
        return if (isWindows) {
            probeWindowsCurrentUser(null).status == CertTrustStatus.TRUSTED
        } else {
            true
        }
    }

    fun openCertDirectory(): Result<String> {
        certDir.mkdirs()
        return try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(certDir)
                Result.success(certDir.absolutePath)
            } else if (isWindows) {
                ProcessBuilder("explorer.exe", certDir.absolutePath).start()
                Result.success(certDir.absolutePath)
            } else {
                Result.failure(UnsupportedOperationException("当前环境不支持直接打开文件管理器"))
            }
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // 私有辅助方法
    // -------------------------------------------------------------------------

    private fun getRootCaSha1Fingerprint(): String? {
        val openssl = probeOpenssl() ?: return null
        val rootPemFile = File(certDir, "root-ca.pem")
        if (!rootPemFile.exists()) return null
        val fpRes = executeProcess(
            listOf(openssl, "x509", "-noout", "-fingerprint", "-sha1", "-in", rootPemFile.absolutePath)
        )
        if (fpRes.exitCode == 0) {
            return fpRes.stdout.substringAfter("Fingerprint=").replace(":", "").trim().uppercase(Locale.ROOT)
        }
        return null
    }

    private fun normalizeSanEntries(entries: List<String>): List<String> {
        val baseSet = linkedSetOf("DNS:localhost", "IP:127.0.0.1", "IP:::1")
        for (entry in entries) {
            val trimmed = entry.trim()
            if (trimmed.isEmpty()) continue
            val normalized = when {
                trimmed.startsWith("DNS:", ignoreCase = true) -> "DNS:" + trimmed.substring(4).trim()
                trimmed.startsWith("IP:", ignoreCase = true) -> "IP:" + trimmed.substring(3).trim()
                trimmed.contains(':') -> "IP:$trimmed"
                IPV4_REGEX.matches(trimmed) -> "IP:$trimmed"
                else -> "DNS:$trimmed"
            }
            baseSet.add(normalized)
        }
        return baseSet.toList()
    }

    private fun secureFilePermissions(file: File) {
        if (!file.exists()) return
        try {
            if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                Files.setPosixFilePermissions(
                    file.toPath(),
                    setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)
                )
            }
        } catch (_: Throwable) {
        }
    }

    data class CommandResult(val exitCode: Int, val stdout: String, val stderr: String)

    private fun executeProcess(
        command: List<String>,
        timeoutSeconds: Long = 30,
        workingDir: File? = certDir
    ): CommandResult {
        return try {
            val process = ProcessBuilder(command).apply {
                if (workingDir != null && workingDir.exists()) {
                    directory(workingDir)
                }
            }.start()

            val pool = Executors.newFixedThreadPool(2)
            val stdoutFuture = pool.submit<String> {
                process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
            val stderrFuture = pool.submit<String> {
                process.errorStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }

            val completed = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!completed) {
                process.destroyForcibly()
                pool.shutdownNow()
                return CommandResult(-1, "", "执行命令超时 (${timeoutSeconds}s): ${command.firstOrNull()}")
            }

            val stdout = try { stdoutFuture.get(2, TimeUnit.SECONDS) } catch (_: Throwable) { "" }
            val stderr = try { stderrFuture.get(2, TimeUnit.SECONDS) } catch (_: Throwable) { "" }
            pool.shutdown()

            CommandResult(process.exitValue(), stdout.trim(), stderr.trim())
        } catch (e: Throwable) {
            CommandResult(-1, "", e.message ?: "执行进程异常")
        }
    }
}
