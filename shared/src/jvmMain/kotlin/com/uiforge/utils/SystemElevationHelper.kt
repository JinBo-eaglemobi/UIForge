package com.uiforge.utils

import org.jetbrains.skiko.hostOs
import java.io.File

/**
 * 桌面端操作系统权限检测与自动提权调度助手
 *
 * 专职用于：
 * 1. 毫秒级探测当前运行环境是否具备操作系统最高管理员特权 (Administrator / Root)；
 * 2. 在普通受限权限下，通过操作系统原生接口（如 Windows UAC RunAs）拉起新进程完成代码级自提权 (Self-Elevation)；
 * 3. 防死循环提权保护 (UIFORGE_ELEVATED 状态标记)。
 */
object SystemElevationHelper {

    private const val ELEVATION_ENV_KEY = "UIFORGE_ELEVATED"
    const val RUN_AS_ADMIN_KEY = "RUN_AS_ADMIN"

    /**
     * 查询是否开启了“以管理员身份运行”全局开关
     *
     * 业务规范：
     * 1. 默认状态：出厂默认恒为 true（开箱即用享受最高特权）；
     * 2. 用户若显式关闭（export RUN_AS_ADMIN="false"），方返回 false。
     */
    fun isRunAsAdminEnabled(): Boolean {
        return try {
            val confFile = File(com.uiforge.userHomePath, ".uiforge/config.conf")
            if (!confFile.exists()) return true
            val line = confFile.readLines().firstOrNull {
                val trimmed = it.trim()
                trimmed.startsWith("$RUN_AS_ADMIN_KEY=") || trimmed.startsWith("export $RUN_AS_ADMIN_KEY=")
            }
            val value = line?.substringAfter("=")?.trim()?.removeSurrounding("\"")
            // 只有显式写了 false 才禁用，其余一律默认 true
            value?.lowercase() != "false"
        } catch (e: Exception) {
            true
        }
    }

    /**
     * 设置“以管理员身份运行”全局开关
     *
     * 同步持久化写入 ~/.uiforge/config.conf
     */
    fun setRunAsAdminEnabled(enabled: Boolean) {
        try {
            val confFile = File(com.uiforge.userHomePath, ".uiforge/config.conf")
            if (!confFile.parentFile.exists()) {
                confFile.parentFile.mkdirs()
            }
            val lines = if (confFile.exists()) confFile.readLines() else emptyList()
            val newLines = mutableListOf<String>()
            val targetEntry = "$RUN_AS_ADMIN_KEY=\"$enabled\""
            var found = false

            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.startsWith("$RUN_AS_ADMIN_KEY=") || trimmed.startsWith("export $RUN_AS_ADMIN_KEY=")) {
                    newLines.add(targetEntry)
                    found = true
                } else {
                    newLines.add(line)
                }
            }
            if (!found) newLines.add(targetEntry)
            confFile.writeText(newLines.joinToString("\n"))
            AppLogger.i("SystemElevation", "📝 管理员身份运行开关已更新为: $enabled")
        } catch (e: Exception) {
            AppLogger.e("SystemElevation", "保存管理员配置失败: ${e.message}", e)
        }
    }

    /**
     * 检测当前进程是否已具备管理员特权
     *
     * @return 若具备管理员特权或非 Windows 平台返回 true；受限权限返回 false
     */
    fun isAdministrator(): Boolean {
        if (!hostOs.isWindows) {
            // macOS / Linux 下通过 uid 判断 (root 为 0)
            val cmd = listOf("id", "-u")
            val startMs = System.currentTimeMillis()
            CommandLogger.logStart("SystemElevation", cmd)
            return try {
                val proc = ProcessBuilder(cmd).start()
                val uid = proc.inputStream.bufferedReader().readLine()?.trim()
                val exitCode = proc.waitFor()
                CommandLogger.logResult(
                    tag = "SystemElevation",
                    command = cmd,
                    exitCode = exitCode,
                    durationMs = System.currentTimeMillis() - startMs,
                    output = uid.orEmpty()
                )
                uid == "0"
            } catch (e: Exception) {
                CommandLogger.logResult(
                    tag = "SystemElevation",
                    command = cmd,
                    exitCode = -1,
                    durationMs = System.currentTimeMillis() - startMs,
                    error = e
                )
                true
            }
        }

        // Windows 平台：fltmc (筛选器管理器控制程序) 只有管理员身份方可正常执行，退出码为 0
        // 普通受限权限下退出码为 1 并抛出拒绝访问，耗时 < 30ms，纯 Windows 原生自带
        val fltmcCmd = listOf("fltmc")
        val fltmcStartMs = System.currentTimeMillis()
        CommandLogger.logStart("SystemElevation", fltmcCmd)
        return try {
            val proc = ProcessBuilder(fltmcCmd)
                .redirectErrorStream(true)
                .start()
            val output = proc.inputStream.bufferedReader().readText().trim()
            val exitCode = proc.waitFor()
            CommandLogger.logResult(
                tag = "SystemElevation",
                command = fltmcCmd,
                exitCode = exitCode,
                durationMs = System.currentTimeMillis() - fltmcStartMs,
                output = output
            )
            exitCode == 0
        } catch (e: Exception) {
            CommandLogger.logResult(
                tag = "SystemElevation",
                command = fltmcCmd,
                exitCode = -1,
                durationMs = System.currentTimeMillis() - fltmcStartMs,
                error = e
            )
            // 备用探测：net session 同样需要管理员权限
            val netCmd = listOf("net", "session")
            val netStartMs = System.currentTimeMillis()
            CommandLogger.logStart("SystemElevation", netCmd)
            try {
                val proc = ProcessBuilder(netCmd)
                    .redirectErrorStream(true)
                    .start()
                val output = proc.inputStream.bufferedReader().readText().trim()
                val exitCode = proc.waitFor()
                CommandLogger.logResult(
                    tag = "SystemElevation",
                    command = netCmd,
                    exitCode = exitCode,
                    durationMs = System.currentTimeMillis() - netStartMs,
                    output = output
                )
                exitCode == 0
            } catch (e2: Exception) {
                CommandLogger.logResult(
                    tag = "SystemElevation",
                    command = netCmd,
                    exitCode = -1,
                    durationMs = System.currentTimeMillis() - netStartMs,
                    error = e2
                )
                // 若系统严重受限无法调用上述命令，则保守放行避免死锁
                false
            }
        }
    }

    /**
     * 在 Windows 环境下通过 UAC (RunAs) 请求管理员权限重新拉起自身
     *
     * @param args 当前进程启动参数
     * @return 是否成功拉起提权进程（若拉起成功，调用方应立即安全退出当前旧进程）
     */
    fun tryElevateSelfOnWindows(args: Array<String>): Boolean {
        if (!hostOs.isWindows) return false

        // 防无限循环守护：若已经处于提权尝试状态，坚决不再重复提权
        if (System.getenv(ELEVATION_ENV_KEY) == "1" || System.getProperty("uiforge.elevated") == "1") {
            AppLogger.w("SystemElevation", "⚠️ 检测到提权防环标记已激活，跳过重复提权请求")
            return false
        }

        // 获取当前程序入口路径 (jpackage 打包的 .exe 或当前 JVM 启动环境)
        val appPath = System.getProperty("jpackage.app-path")
            ?: System.getProperty("java.class.path")

        if (appPath == null) {
            AppLogger.w("SystemElevation", "⚠️ 无法获取当前程序路径，跳过自动提权")
            return false
        }

        return try {
            val isNativeExe = appPath.endsWith(".exe", ignoreCase = true)
            val powershellScript: String

            if (isNativeExe) {
                val argListStr = if (args.isNotEmpty()) {
                    args.joinToString(",") { "'${it.replace("'", "''")}'" }
                } else {
                    ""
                }
                powershellScript = buildString {
                    append("\$p = Start-Process -FilePath '$appPath' ")
                    if (argListStr.isNotBlank()) {
                        append("-ArgumentList @($argListStr) ")
                    }
                    append("-Verb RunAs -PassThru -ErrorAction Stop")
                }
            } else {
                // 开发环境或 Jar 启动环境
                val javaHome = System.getProperty("java.home")
                val javaExe = File(javaHome, "bin/java.exe").absolutePath
                val jvmArgs = mutableListOf<String>()
                jvmArgs.add("-cp")
                jvmArgs.add(appPath)
                jvmArgs.add("-Duiforge.elevated=1")
                jvmArgs.add("com.uiforge.MainKt")
                jvmArgs.addAll(args)

                val argListStr = jvmArgs.joinToString(",") { "'${it.replace("'", "''")}'" }
                powershellScript = "Start-Process -FilePath '$javaExe' -ArgumentList @($argListStr) -Verb RunAs -PassThru -ErrorAction Stop"
            }

            AppLogger.i("SystemElevation", "🚀 正在调起 Windows UAC 请求全局管理员权限...")
            val cmd = listOf("powershell", "-NoProfile", "-NonInteractive", "-Command", powershellScript)
            val startMs = System.currentTimeMillis()
            CommandLogger.logStart("SystemElevation", cmd)
            val pb = ProcessBuilder(cmd)
            pb.environment()[ELEVATION_ENV_KEY] = "1"
            val proc = try {
                pb.start()
            } catch (e: Exception) {
                CommandLogger.logResult(
                    tag = "SystemElevation",
                    command = cmd,
                    exitCode = -1,
                    durationMs = System.currentTimeMillis() - startMs,
                    error = e
                )
                throw e
            }
            val errorMsg = proc.errorStream.bufferedReader().readText().trim()
            val exitCode = proc.waitFor()
            CommandLogger.logResult(
                tag = "SystemElevation",
                command = cmd,
                exitCode = exitCode,
                durationMs = System.currentTimeMillis() - startMs,
                output = errorMsg
            )

            if (exitCode == 0) {
                AppLogger.i("SystemElevation", "✅ 已成功通过 UAC 拉起具有管理员权限的新进程！")
                true
            } else {
                AppLogger.w("SystemElevation", "⚠️ 用户取消了 UAC 管理员提权或提权执行受限 (Code: $exitCode): $errorMsg")
                false
            }
        } catch (e: Exception) {
            AppLogger.e("SystemElevation", "❌ 尝试管理员自提权发生异常: ${e.message}", e)
            false
        }
    }
}
