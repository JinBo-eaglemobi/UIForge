package com.uiforge.service.cert

import com.uiforge.utils.AppLogger
import com.uiforge.utils.PythonEnvResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skiko.hostOs
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 本地开发 SSL 证书依赖环境（OpenSSL 等）探测与全自动自愈安装器。
 * 遵循 local-ssl-cert-spec 规范与单实体单文件原则，负责全平台 OpenSSL 可执行文件探测、
 * 缺失时的系统包管理器静默安装以及结构化失败错误/手动安装指引构建。
 */
object LocalSslCertEnvInstaller {

    private const val TAG = "LocalSslCertEnvInstaller"

    /**
     * 探测当前系统下真实可用的 OpenSSL 可执行文件路径或命令。
     * 对候选路径均执行快速命令确认其真实可用（非假别名或不可执行路径）。
     */
    fun probeOpenssl(): String? {
        val candidates = mutableListOf<String>()

        if (hostOs.isWindows) {
            // 1. 系统 PATH
            candidates.add("openssl.exe")
            candidates.add("openssl")

            // 2. ShiningLight 传统安装目录（64位 / 32位，标准路径与根目录）
            candidates.add("C:\\Program Files\\OpenSSL-Win64\\bin\\openssl.exe")
            candidates.add("C:\\Program Files\\OpenSSL-Win32\\bin\\openssl.exe")
            candidates.add("C:\\OpenSSL-Win64\\bin\\openssl.exe")
            candidates.add("C:\\OpenSSL-Win32\\bin\\openssl.exe")

            // 3. Git for Windows 常见自带路径
            candidates.add("C:\\Program Files\\Git\\usr\\bin\\openssl.exe")
            candidates.add("C:\\Program Files\\Git\\mingw64\\bin\\openssl.exe")
            candidates.add("C:\\Program Files (x86)\\Git\\bin\\openssl.exe")
            candidates.add("C:\\Program Files (x86)\\Git\\usr\\bin\\openssl.exe")

            val localAppData = System.getenv("LOCALAPPDATA")
            if (!localAppData.isNullOrBlank()) {
                candidates.add("$localAppData\\Programs\\Git\\usr\\bin\\openssl.exe")
                candidates.add("$localAppData\\Programs\\Git\\mingw64\\bin\\openssl.exe")
            }

            // 4. 包管理器常见路径 (Scoop / Chocolatey / 自定义 tools)
            val userProfile = System.getenv("USERPROFILE") ?: System.getProperty("user.home")
            if (!userProfile.isNullOrBlank()) {
                candidates.add("$userProfile\\scoop\\shims\\openssl.exe")
            }
            candidates.add("C:\\ProgramData\\chocolatey\\bin\\openssl.exe")
            candidates.add("C:\\tools\\openssl\\bin\\openssl.exe")

            // 5. 动态探测 where.exe git 关联安装目录
            candidates.addAll(resolveGitOpensslPaths())
        } else if (hostOs.isMacOS) {
            candidates.add("openssl")
            candidates.add("/usr/bin/openssl")
            candidates.add("/usr/local/bin/openssl")
            candidates.add("/opt/homebrew/bin/openssl")
            candidates.add("/opt/homebrew/opt/openssl/bin/openssl")
        } else {
            // Linux
            candidates.add("openssl")
            candidates.add("/usr/bin/openssl")
            candidates.add("/usr/local/bin/openssl")
        }

        for (candidate in candidates) {
            if (isValidOpenssl(candidate)) {
                return candidate
            }
        }

        return null
    }

    /**
     * 自动安装/就绪 OpenSSL 环境（挂起函数，调度至 Dispatchers.IO）。
     * 若已存在则直接返回路径；若缺失则依据当前操作系统调用系统包管理器进行安装。
     */
    suspend fun ensureOpenssl(onLog: (String) -> Unit = {}): Result<String> = withContext(Dispatchers.IO) {
        ensureOpensslSync(onLog)
    }

    /**
     * 同步版本的 OpenSSL 自动安装与自愈执行逻辑。
     */
    fun ensureOpensslSync(onLog: (String) -> Unit = {}): Result<String> {
        val existing = probeOpenssl()
        if (existing != null) {
            onLog("OpenSSL 已就绪: $existing")
            return Result.success(existing)
        }

        AppLogger.i(TAG, "未检测到 OpenSSL，准备开始自动安装流程...")
        onLog("正在准备安装 OpenSSL 运行环境...")

        return when {
            hostOs.isWindows -> installOnWindows(onLog)
            hostOs.isMacOS -> installOnMacOS(onLog)
            hostOs.isLinux -> installOnLinux(onLog)
            else -> {
                val msg = buildMissingComponentMessage(
                    missingComponents = listOf("openssl"),
                    reason = "当前操作系统暂不支持自动安装",
                    manualHint = manualInstallHint()
                )
                Result.failure(IllegalStateException(msg))
            }
        }
    }

    /**
     * 构建标准缺失组件指引文本。
     * 格式：缺少组件：<组件列表>。自动安装失败（<原因>），请手动安装：<指引>
     */
    fun buildMissingComponentMessage(
        missingComponents: List<String>,
        reason: String,
        manualHint: String
    ): String {
        val compListStr = missingComponents.joinToString("、")
        return "缺少组件：$compListStr。自动安装失败（$reason），请手动安装：$manualHint"
    }

    /**
     * 返回当前操作系统对应的 OpenSSL 手动安装指引文本。
     */
    fun manualInstallHint(): String {
        return when {
            hostOs.isWindows -> "请前往 https://slproweb.com/products/Win32OpenSSL.html 下载安装 OpenSSL，或安装 Git for Windows (包含 OpenSSL)"
            hostOs.isMacOS -> "请在终端执行 'brew install openssl' 安装 OpenSSL（若未安装 Homebrew 请先访问 https://brew.sh）"
            else -> "请在终端使用系统包管理器安装 OpenSSL，例如：'sudo apt-get install -y openssl' (Debian/Ubuntu) 或 'sudo dnf install -y openssl' (Fedora/RHEL)"
        }
    }

    // -------------------------------------------------------------------------
    // 操作系统专属安装实现
    // -------------------------------------------------------------------------

    private fun installOnWindows(onLog: (String) -> Unit): Result<String> {
        val winget = PythonEnvResolver.resolveWingetExecutable()
        if (winget == null) {
            val msg = buildMissingComponentMessage(
                missingComponents = listOf("openssl", "winget"),
                reason = "未检测到 Windows 包管理器 winget",
                manualHint = manualInstallHint()
            )
            AppLogger.w(TAG, msg)
            return Result.failure(IllegalStateException(msg))
        }

        onLog("正在通过 winget 安装 OpenSSL (ShiningLight.OpenSSL.Light)...")
        val installCommand = listOf(
            winget, "install",
            "--id", "ShiningLight.OpenSSL.Light",
            "--exact",
            "--silent",
            "--accept-source-agreements",
            "--accept-package-agreements"
        )

        val (exitCode, output) = runStreamedCommand(installCommand, timeoutMinutes = 5, onLog = onLog)

        // 复测探测
        val verifiedPath = probeOpenssl()
        if (verifiedPath != null) {
            onLog("OpenSSL 安装完成并校验成功: $verifiedPath")
            return Result.success(verifiedPath)
        }

        val reason = if (exitCode != 0) {
            "winget 进程退出码: $exitCode${if (output.isNotBlank()) "，输出: ${output.takeLast(200)}" else ""}"
        } else {
            "安装完成但在标准路径未检测到 openssl.exe"
        }

        val errMsg = buildMissingComponentMessage(
            missingComponents = listOf("openssl"),
            reason = reason,
            manualHint = manualInstallHint()
        )
        AppLogger.e(TAG, errMsg)
        return Result.failure(IllegalStateException(errMsg))
    }

    private fun installOnMacOS(onLog: (String) -> Unit): Result<String> {
        val brew = PythonEnvResolver.resolveBrewExecutable()
        if (brew == null) {
            val msg = buildMissingComponentMessage(
                missingComponents = listOf("openssl", "Homebrew"),
                reason = "未检测到 macOS 包管理器 Homebrew",
                manualHint = manualInstallHint()
            )
            AppLogger.w(TAG, msg)
            return Result.failure(IllegalStateException(msg))
        }

        onLog("正在通过 Homebrew 安装 OpenSSL...")
        val installCommand = listOf(brew, "install", "openssl")
        val (exitCode, output) = runStreamedCommand(installCommand, timeoutMinutes = 5, onLog = onLog)

        val verifiedPath = probeOpenssl()
        if (verifiedPath != null) {
            onLog("OpenSSL 安装完成并校验成功: $verifiedPath")
            return Result.success(verifiedPath)
        }

        val reason = if (exitCode != 0) {
            "brew 退出码: $exitCode${if (output.isNotBlank()) "，输出: ${output.takeLast(200)}" else ""}"
        } else {
            "安装后未能在标准路径检测到 openssl"
        }

        val errMsg = buildMissingComponentMessage(
            missingComponents = listOf("openssl"),
            reason = reason,
            manualHint = manualInstallHint()
        )
        AppLogger.e(TAG, errMsg)
        return Result.failure(IllegalStateException(errMsg))
    }

    private fun installOnLinux(onLog: (String) -> Unit): Result<String> {
        val userName = System.getProperty("user.name", "")
        val isRoot = userName == "root" || runQuickCommand(listOf("id", "-u"))?.trim() == "0"
        if (!isRoot) {
            val msg = buildMissingComponentMessage(
                missingComponents = listOf("openssl"),
                reason = "当前用户非 root 管理员，无法自动调用包管理器",
                manualHint = manualInstallHint()
            )
            AppLogger.w(TAG, msg)
            return Result.failure(IllegalStateException(msg))
        }

        val pkgCommands = listOf(
            listOf("apt-get", "install", "-y", "openssl"),
            listOf("dnf", "install", "-y", "openssl"),
            listOf("yum", "install", "-y", "openssl"),
            listOf("pacman", "-S", "--noconfirm", "openssl")
        )

        var attempted = false
        var lastExit = -1
        var lastOutput = ""

        for (cmd in pkgCommands) {
            val tool = cmd.first()
            if (runQuickCommand(listOf("which", tool)) != null) {
                attempted = true
                onLog("正在通过系统包管理器 $tool 安装 openssl...")
                val (exitCode, output) = runStreamedCommand(cmd, timeoutMinutes = 5, onLog = onLog)
                lastExit = exitCode
                lastOutput = output
                if (exitCode == 0) break
            }
        }

        val verifiedPath = probeOpenssl()
        if (verifiedPath != null) {
            onLog("OpenSSL 安装完成并校验成功: $verifiedPath")
            return Result.success(verifiedPath)
        }

        val reason = if (!attempted) {
            "系统未找到支持的 Linux 包管理器 (apt-get/dnf/yum/pacman)"
        } else {
            "包管理器安装失败 (退出码: $lastExit, 输出: ${lastOutput.takeLast(200)})"
        }

        val errMsg = buildMissingComponentMessage(
            missingComponents = listOf("openssl"),
            reason = reason,
            manualHint = manualInstallHint()
        )
        AppLogger.e(TAG, errMsg)
        return Result.failure(IllegalStateException(errMsg))
    }

    // -------------------------------------------------------------------------
    // 私有辅助方法
    // -------------------------------------------------------------------------

    private fun resolveGitOpensslPaths(): List<String> {
        val results = mutableListOf<String>()
        val output = runQuickCommand(listOf("where.exe", "git"), timeoutSeconds = 5) ?: return results
        for (line in output.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val gitExe = File(trimmed)
            if (!gitExe.exists()) continue

            // 递归上溯最多 3 层寻找 usr\bin\openssl.exe 或 mingw64\bin\openssl.exe
            var parent: File? = gitExe.parentFile
            var depth = 0
            while (parent != null && depth < 3) {
                val usrBin = File(parent, "usr\\bin\\openssl.exe")
                if (usrBin.exists()) results.add(usrBin.absolutePath)
                val mingwBin = File(parent, "mingw64\\bin\\openssl.exe")
                if (mingwBin.exists()) results.add(mingwBin.absolutePath)
                parent = parent.parentFile
                depth++
            }
        }
        return results
    }

    private fun isValidOpenssl(cmd: String): Boolean {
        val file = File(cmd)
        if (file.isAbsolute) {
            if (!file.exists() || !file.isFile) {
                return false
            }
        }
        val output = runQuickCommand(listOf(cmd, "version"), timeoutSeconds = 5)
        return output != null && output.contains("OpenSSL", ignoreCase = true)
    }

    private fun runStreamedCommand(
        command: List<String>,
        timeoutMinutes: Long = 5,
        onLog: (String) -> Unit
    ): Pair<Int, String> {
        return try {
            val process = ProcessBuilder(command)
                .redirectErrorStream(true)
                .start()

            val outputBuffer = StringBuilder()
            val reader = BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8))
            val pool = Executors.newSingleThreadExecutor()
            val readFuture = pool.submit {
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val currentLine = line ?: break
                    outputBuffer.appendLine(currentLine)
                    onLog(currentLine)
                }
            }

            val completed = process.waitFor(timeoutMinutes, TimeUnit.MINUTES)
            if (!completed) {
                process.destroyForcibly()
                pool.shutdownNow()
                return Pair(-1, "命令执行超时 (${timeoutMinutes}m)")
            }

            try {
                readFuture.get(5, TimeUnit.SECONDS)
            } catch (_: Throwable) {
            } finally {
                pool.shutdown()
            }

            Pair(process.exitValue(), outputBuffer.toString().trim())
        } catch (e: Throwable) {
            Pair(-1, e.message ?: "启动进程异常")
        }
    }

    private fun runQuickCommand(command: List<String>, timeoutSeconds: Long = 5): String? {
        return try {
            val process = ProcessBuilder(command)
                .redirectErrorStream(true)
                .start()
            val completed = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!completed) {
                process.destroyForcibly()
                return null
            }
            if (process.exitValue() != 0) return null
            process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().trim() }
        } catch (_: Throwable) {
            null
        }
    }
}
