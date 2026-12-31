package com.uiforge

import androidx.compose.ui.input.pointer.PointerIcon
import org.jetbrains.skiko.hostOs
import java.awt.Cursor
import java.awt.Desktop
import java.io.File
import java.lang.management.ManagementFactory
import java.net.URI
import kotlin.system.exitProcess
import com.uiforge.service.FrameDropStackSampler
import com.uiforge.utils.AppLogger
import com.uiforge.utils.CommandLogger

class JVMPlatform : Platform {
    override val name: String = "Java ${System.getProperty("java.version")}"
    
    /**
     * 在外部浏览器中打开指定的 URL 链接
     * @param url 待打开的 Web 链接地址
     * @return 是否成功唤起外部浏览器打开链接
     */
    override fun openInBrowser(url: String): Boolean {
        if (url.isBlank()) {
            AppLogger.e("JVMPlatform", "打开外部浏览器失败：URL 为空")
            return false
        }
        val uri = try {
            URI(url)
        } catch (e: Exception) {
            AppLogger.e("JVMPlatform", "打开外部浏览器失败：URL 格式非法: $url", e)
            return false
        }

        // 优先策略：检测系统桌面环境与 BROWSE 动作支持
        if (Desktop.isDesktopSupported()) {
            try {
                val desktop = Desktop.getDesktop()
                if (desktop.isSupported(Desktop.Action.BROWSE)) {
                    desktop.browse(uri)
                    AppLogger.d("JVMPlatform", "已通过 Desktop.browse 唤起外部浏览器: $url")
                    return true
                } else {
                    AppLogger.d("JVMPlatform", "Desktop 不支持 BROWSE 动作，将尝试系统命令行兜底: $url")
                }
            } catch (e: Exception) {
                AppLogger.w("JVMPlatform", "Desktop.browse 启动失败，将尝试系统命令行兜底: $url", e)
            }
        } else {
            AppLogger.d("JVMPlatform", "当前环境不支持 Desktop，将尝试系统命令行兜底: $url")
        }

        // 兜底策略：使用系统命令行直接拉起外部浏览器
        fun tryRunCommand(cmd: List<String>): Boolean {
            return try {
                ProcessBuilder(cmd).start()
                CommandLogger.logLaunch("JVMPlatform", cmd)
                AppLogger.d("JVMPlatform", "已通过系统命令唤起外部浏览器: ${cmd.joinToString(" ")}")
                true
            } catch (e: Exception) {
                CommandLogger.logLaunch("JVMPlatform", cmd, error = e)
                false
            }
        }

        val launched = when {
            // Windows：首选 rundll32 FileProtocolHandler，避免 cmd 截断 '&'、'%' 等查询参数；次选 cmd /c start
            hostOs.isWindows -> {
                val primaryCmd = listOf("rundll32", "url.dll,FileProtocolHandler", url)
                if (tryRunCommand(primaryCmd)) {
                    true
                } else {
                    val fallbackCmd = listOf("cmd", "/c", "start", "", url)
                    tryRunCommand(fallbackCmd)
                }
            }
            // macOS：使用 open 命令
            hostOs.isMacOS -> {
                val cmd = listOf("open", url)
                tryRunCommand(cmd)
            }
            // 其他 (Linux)：使用 xdg-open 命令
            else -> {
                val cmd = listOf("xdg-open", url)
                tryRunCommand(cmd)
            }
        }

        if (!launched) {
            AppLogger.e("JVMPlatform", "打开外部浏览器全部策略均失败: $url")
        }
        return launched
    }

    override fun openInFileExplorer(path: String) {
        try {
            val file = File(path)
            if (!file.exists()) return

            val isDirectory = file.isDirectory
            val success = try {
                when {
                    // Windows: 如果是文件，尝试打开并高亮选中；如果是目录，直接打开。
                    hostOs.isWindows -> {
                        val cmd = if (isDirectory) {
                            listOf("explorer.exe", file.absolutePath)
                        } else {
                            listOf("explorer.exe", "/select,", file.absolutePath)
                        }
                        try {
                            ProcessBuilder(cmd).start()
                            com.uiforge.utils.CommandLogger.logLaunch("JVMPlatform", cmd)
                            true
                        } catch (e: Exception) {
                            com.uiforge.utils.CommandLogger.logLaunch("JVMPlatform", cmd, error = e)
                            throw e
                        }
                    }
                    // macOS: 尝试打开并高亮选中文件
                    hostOs.isMacOS -> {
                        val cmd = listOf("open", "-R", file.absolutePath)
                        try {
                            ProcessBuilder(cmd).start()
                            com.uiforge.utils.CommandLogger.logLaunch("JVMPlatform", cmd)
                            true
                        } catch (e: Exception) {
                            com.uiforge.utils.CommandLogger.logLaunch("JVMPlatform", cmd, error = e)
                            throw e
                        }
                    }
                    else -> false
                }
            } catch (e: Exception) {
                // 如果命令行调用失败（例如权限问题或路径特殊字符问题），抛出异常让后备方案接管
                false
            }

            // 如果特定平台的命令行执行失败，或者不是 Win/Mac，使用 Java 原生的 Desktop API 作为后备方案
            if (!success) {
                if (Desktop.isDesktopSupported()) {
                    val desktop = Desktop.getDesktop()
                    // 尝试高亮选中 (Java 9+)
                    if (desktop.isSupported(Desktop.Action.BROWSE_FILE_DIR)) {
                        desktop.browseFileDirectory(file)
                    } else {
                        // 降级：仅打开所在的文件夹
                        desktop.open(if (isDirectory) file else file.parentFile)
                    }
                }
            }
        } catch (e: Exception) {
            AppLogger.w("JVMPlatform", "在文件管理器中定位文件失败: $path", e)
        }
    }

    override fun openFileWithSystemApp(path: String) {
        try {
            val file = File(path)
            if (!file.exists()) return
            val opened = try {
                if (Desktop.isDesktopSupported()) {
                    val desktop = Desktop.getDesktop()
                    if (desktop.isSupported(Desktop.Action.OPEN)) {
                        desktop.open(file)
                        true
                    } else {
                        false
                    }
                } else {
                    false
                }
            } catch (e: Exception) {
                AppLogger.w("JVMPlatform", "Desktop.open 打开文件失败，回退至系统命令/文件管理器: $path", e)
                false
            }
            if (!opened) {
                openInFileExplorer(path)
            }
        } catch (e: Exception) {
            AppLogger.w("JVMPlatform", "使用系统软件打开文件失败: $path", e)
        }
    }

    override fun openCredentialStore() {
        var cmd: List<String>? = null
        try {
            cmd = when {
                // Windows：唤起控制面板的凭据管理器页
                hostOs.isWindows -> listOf("control.exe", "/name", "Microsoft.CredentialManager")
                // macOS：打开钥匙串访问应用
                hostOs.isMacOS -> listOf("open", "-a", "Keychain Access")
                else -> null
            }
            if (cmd != null) {
                ProcessBuilder(cmd).start()
                com.uiforge.utils.CommandLogger.logLaunch("JVMPlatform", cmd)
            }
        } catch (e: Exception) {
            if (cmd != null) {
                com.uiforge.utils.CommandLogger.logLaunch("JVMPlatform", cmd, error = e)
            }
            AppLogger.w("JVMPlatform", "唤起系统凭据管理器失败: ${e.message}", e)
        }
    }

    override fun applyUpdateAndRestart(tempFilePath: String) {
        try {
            // 1. 获取当前程序路径 destPath
            val destPath = when {
                hostOs.isWindows -> {
                    val jpackageAppPath = System.getProperty("jpackage.app-path")
                        ?.takeIf { it.isNotBlank() }
                        ?.let { File(it) }
                        ?.takeIf { it.exists() }
                    val processCmdPath = ProcessHandle.current().info().command()
                        .orElse(null)
                        ?.takeIf {
                            it.endsWith(".exe", ignoreCase = true) &&
                                !it.endsWith("java.exe", ignoreCase = true) &&
                                !it.endsWith("javaw.exe", ignoreCase = true)
                        }
                        ?.let { File(it) }
                        ?.takeIf { it.exists() }
                    val resDir = System.getProperty("compose.application.resources.dir")
                        ?.takeIf { it.isNotBlank() }
                        ?.let { File(it) }
                    val candidateFromRes = resDir?.parentFile?.parentFile?.let { File(it, "UIForge.exe") }
                        ?.takeIf { it.exists() }
                        ?: resDir?.parentFile?.let { File(it, "UIForge.exe") }
                            ?.takeIf { it.exists() }
                        ?: resDir?.parentFile?.parentFile?.let { File(it, "UIForge.exe") }
                    val candidate = jpackageAppPath
                        ?: processCmdPath
                        ?: candidateFromRes
                        ?: File(JVMPlatform::class.java.protectionDomain.codeSource.location.toURI().path)
                    candidate.absolutePath
                }
                hostOs.isMacOS -> {
                    val jpackageAppPath = System.getProperty("jpackage.app-path")
                    val appBundle = if (!jpackageAppPath.isNullOrBlank()) {
                        val file = File(jpackageAppPath)
                        if (file.absolutePath.contains(".app/Contents/MacOS")) {
                            file.parentFile?.parentFile?.parentFile ?: file
                        } else {
                            file
                        }
                    } else {
                        val resDir = System.getProperty("compose.application.resources.dir")
                        var candidate: File? = if (resDir != null) File(resDir) else null
                        while (candidate != null && !candidate.name.endsWith(".app")) {
                            candidate = candidate.parentFile
                        }
                        candidate ?: try {
                            File(JVMPlatform::class.java.protectionDomain.codeSource.location.toURI().path)
                        } catch (_: Throwable) {
                            File(".")
                        }
                    }
                    appBundle.absolutePath
                }
                else -> {
                    try {
                        File(JVMPlatform::class.java.protectionDomain.codeSource.location.toURI().path).absolutePath
                    } catch (_: Throwable) {
                        "."
                    }
                }
            }
            val currentFile = File(destPath)
            val appRootDir = if (hostOs.isWindows) {
                currentFile.parentFile?.absolutePath ?: "."
            } else {
                destPath
            }
            val pid = ManagementFactory.getRuntimeMXBean().name.split("@")[0]

            // 辅助构建分支 A（普通重启脚本）
            fun buildRestartCmd(): List<String> = if (hostOs.isWindows) {
                val batchFile = File.createTempFile("restart", ".bat")
                batchFile.writeText("""
                    @echo off
                    title UIForge Restart
                    :wait
                    tasklist /fi "pid eq $pid" | find ":" > nul
                    if errorlevel 1 (
                        timeout /t 1 /nobreak > nul
                        goto wait
                    )
                    start "" "$destPath"
                    (goto) 2>nul & del "%~f0"
                """.trimIndent().replace("\n", "\r\n"), charset("GBK"))
                listOf("cmd", "/c", "start", "", batchFile.absolutePath)
            } else {
                val shFile = File.createTempFile("restart", ".sh")
                shFile.setExecutable(true)
                val launchCmd = if (hostOs.isMacOS) "open \"$destPath\"" else "\"$destPath\" &"
                shFile.writeText("""
                    #!/bin/bash
                    while kill -0 $pid 2>/dev/null; do sleep 1; done
                    $launchCmd
                    rm -- "${'$'}0"
                """.trimIndent())
                listOf("bash", shFile.absolutePath)
            }

            val isNoUpdatePackage = tempFilePath.isBlank() || !File(tempFilePath).exists()
            val cmd = when {
                // 分支 A — 普通重启
                isNoUpdatePackage -> buildRestartCmd()

                // 分支 B1 — Windows .zip 免安装器直替更新
                hostOs.isWindows && tempFilePath.endsWith(".zip", ignoreCase = true) -> {
                    val batchFile = File.createTempFile("updater", ".bat")
                    batchFile.writeText("""
                        @echo off
                        title UIForge Updater
                        :wait
                        tasklist /fi "pid eq $pid" | find ":" > nul
                        if errorlevel 1 (
                            timeout /t 1 /nobreak > nul
                            goto wait
                        )
                        set "EXTRACT_DIR=%TEMP%\uiforge_update_%RANDOM%"
                        mkdir "%EXTRACT_DIR%" 2>nul
                        tar -xf "$tempFilePath" -C "%EXTRACT_DIR%"
                        if errorlevel 1 (
                            powershell -NoProfile -Command "Expand-Archive -LiteralPath '$tempFilePath' -DestinationPath '%EXTRACT_DIR%' -Force"
                        )
                        xcopy /E /Y /I "%EXTRACT_DIR%\*" "$appRootDir\" > nul
                        rd /s /q "%EXTRACT_DIR%" 2>nul
                        del /f /q "$tempFilePath" 2>nul
                        start "" "$destPath"
                        (goto) 2>nul & del "%~f0"
                    """.trimIndent().replace("\n", "\r\n"), charset("GBK"))
                    listOf("cmd", "/c", "start", "", batchFile.absolutePath)
                }

                // 分支 B2 — macOS .zip 免安装器直替更新
                hostOs.isMacOS && tempFilePath.endsWith(".zip", ignoreCase = true) -> {
                    val shFile = File.createTempFile("updater", ".sh")
                    shFile.setExecutable(true)
                    shFile.writeText("""
                        #!/bin/bash
                        while kill -0 $pid 2>/dev/null; do sleep 1; done
                        EXTRACT_DIR=${'$'}(mktemp -d)
                        unzip -oq "$tempFilePath" -d "${'$'}EXTRACT_DIR"
                        SRC_APP=${'$'}(find "${'$'}EXTRACT_DIR" -maxdepth 2 -name "*.app" -type d | head -n 1)
                        if [ -n "${'$'}SRC_APP" ] && [[ "$destPath" == *.app ]]; then
                            rm -rf "$destPath" && ditto "${'$'}SRC_APP" "$destPath"
                        fi
                        rm -rf "${'$'}EXTRACT_DIR"
                        rm -f "$tempFilePath"
                        open "$destPath"
                        rm -- "${'$'}0"
                    """.trimIndent())
                    listOf("bash", shFile.absolutePath)
                }

                // 分支 C — Windows 自更新安装包
                hostOs.isWindows && tempFilePath.endsWith(".exe", ignoreCase = true) -> {
                    val batchFile = File.createTempFile("updater", ".bat")
                    batchFile.writeText("""
                        @echo off
                        title UIForge Updater
                        :wait
                        tasklist /fi "pid eq $pid" | find ":" > nul
                        if errorlevel 1 (
                            timeout /t 1 /nobreak > nul
                            goto wait
                        )
                        start /wait "" "$tempFilePath" /VERYSILENT /SUPPRESSMSGBOXES /NORESTART /CLOSEAPPLICATIONS
                        del /f /q "$tempFilePath"
                        (goto) 2>nul & del "%~f0"
                    """.trimIndent().replace("\n", "\r\n"), charset("GBK"))
                    listOf("cmd", "/c", "start", "", batchFile.absolutePath)
                }

                // 分支 C — macOS .dmg 更新
                hostOs.isMacOS && tempFilePath.endsWith(".dmg", ignoreCase = true) -> {
                    val shFile = File.createTempFile("updater", ".sh")
                    shFile.setExecutable(true)
                    shFile.writeText("""
                        #!/bin/bash
                        while kill -0 $pid 2>/dev/null; do sleep 1; done
                        MOUNT_POINT=`mktemp -d`
                        hdiutil attach "$tempFilePath" -mountpoint "${'$'}MOUNT_POINT" -nobrowse -quiet
                        SRC_APP=`find "${'$'}MOUNT_POINT" -maxdepth 1 -name "*.app" | head -n 1`
                        if [ -n "${'$'}SRC_APP" ]; then
                            rm -rf "$destPath" && cp -R "${'$'}SRC_APP" "$destPath"
                        fi
                        hdiutil detach "${'$'}MOUNT_POINT" -quiet
                        rm -rf "${'$'}MOUNT_POINT"
                        rm -f "$tempFilePath"
                        open "$destPath"
                        rm -- "${'$'}0"
                    """.trimIndent())
                    listOf("bash", shFile.absolutePath)
                }

                else -> buildRestartCmd()
            }

            try {
                ProcessBuilder(cmd).start()
                com.uiforge.utils.CommandLogger.logLaunch("JVMPlatform", cmd)
            } catch (e: Exception) {
                com.uiforge.utils.CommandLogger.logLaunch("JVMPlatform", cmd, error = e)
                throw e
            }

            // 2. 立即退出，让影子脚本接管
            exitProcess(0)
        } catch (e: Exception) {
            AppLogger.e("JVMPlatform", "应用更新并重启失败: ${e.message}", e)
        }
    }

    override val isRunAsAdminSupported: Boolean
        get() = hostOs.isWindows

    override fun isRunAsAdminEnabled(): Boolean =
        com.uiforge.utils.SystemElevationHelper.isRunAsAdminEnabled()

    override fun setRunAsAdminEnabled(enabled: Boolean) {
        com.uiforge.utils.SystemElevationHelper.setRunAsAdminEnabled(enabled)
    }

    override fun isAdministrator(): Boolean =
        com.uiforge.utils.SystemElevationHelper.isAdministrator()

    override fun requestAdminElevationAndRestart(): Boolean =
        com.uiforge.utils.SystemElevationHelper.tryElevateSelfOnWindows(emptyArray())

    override val isDevMode: Boolean by lazy {
        // 1. 显式环境变量 / 系统属性最高优先级覆盖
        val explicitProp = System.getProperty("app.dev") ?: System.getProperty("gemini.dev") ?: System.getenv("APP_DEV")
        if (explicitProp != null) {
            return@lazy explicitProp.equals("true", ignoreCase = true) || explicitProp == "1"
        }

        // 2. 检测是否为打包发布的 Native 安装包 (jpackage 打包产物具备 jpackage.app-path)
        val jpackageAppPath = System.getProperty("jpackage.app-path")
        val composeResourcesDir = System.getProperty("compose.application.resources.dir")
        if (!jpackageAppPath.isNullOrBlank() || !composeResourcesDir.isNullOrBlank()) {
            return@lazy false
        }

        // 3. 检查代码类路径是否来源于构建/IDE输出目录 (build/classes, out) 而非发布 jar
        val codeSource = try {
            JVMPlatform::class.java.protectionDomain?.codeSource?.location?.toURI()?.path
        } catch (e: Exception) {
            null
        }
        val isRunningFromClasses = codeSource != null && !codeSource.endsWith(".jar", ignoreCase = true)

        // 4. 检查是否挂载热重载、IDEA 运行时探针或 Gradle 编译输出
        val classPath = System.getProperty("java.class.path") ?: ""
        val isHotReloadOrIdea = classPath.contains("idea_rt.jar") ||
            classPath.contains("hot-reload") ||
            classPath.contains("build\\classes") ||
            classPath.contains("build/classes")

        isRunningFromClasses || isHotReloadOrIdea || jpackageAppPath.isNullOrBlank()
    }

    override val supportsMultiWindow: Boolean = true
}

actual fun getPlatform(): Platform = JVMPlatform()

actual val ResizeHorizontalIcon: PointerIcon = PointerIcon(Cursor(Cursor.E_RESIZE_CURSOR))
actual val ResizeVerticalIcon: PointerIcon = PointerIcon(Cursor(Cursor.N_RESIZE_CURSOR))

actual fun getProcessorCount(): Int = Runtime.getRuntime().availableProcessors()

actual val userHomePath: String = System.getProperty("user.home")

actual val runDir: String
    get() = System.getProperty("user.dir")

actual val appDir: String
    get() = try {
        val path = JVMPlatform::class.java.protectionDomain.codeSource.location.toURI().path
        val rawFile = java.io.File(path)

        // 1. 开发环境智能探测：若类文件处于构建输出目录（如 build/classes 或 out/production）
        // 则向上递归回溯定位当前代码直接所属的子模块工程根目录（如 shared/ 或 desktopApp/）
        val moduleRoot = findProjectRootInDev(rawFile)
        if (moduleRoot != null) {
            moduleRoot.absolutePath.replace("\\", "/").trimEnd('/')
        } else {
            // 2. 生产打包环境：应用已编译打包为真实二进制 EXE/MSI/JAR，返回该可执行包体所在的物理安装根目录
            val abs = if (rawFile.isFile) rawFile.parentFile.absolutePath else rawFile.absolutePath
            abs.replace("\\", "/").trimEnd('/')
        }
    } catch (_: Throwable) {
        System.getProperty("user.dir").replace("\\", "/").trimEnd('/') // 降级安全兜底
    }

/**
 * 在开发或测试运行环境下，从类文件物理加载路径一路向上回溯遍历父级目录，
 * 优先定位当前正在执行的直接所属模块根目录（以当前模块的 build.gradle.kts / build.gradle 为准）。
 */
private fun findProjectRootInDev(startFile: java.io.File): java.io.File? {
    var current: java.io.File? = if (startFile.isFile) startFile.parentFile else startFile
    while (current != null && current.exists()) {
        val hasBuildGradle = java.io.File(current, "build.gradle.kts").exists() ||
                java.io.File(current, "build.gradle").exists()
        val hasSettingsGradle = java.io.File(current, "settings.gradle.kts").exists() ||
                java.io.File(current, "settings.gradle").exists()

        // 优先命中第一个包含构建脚本的目录（即当前代码所属的直接子模块目录，如 shared/ 或 desktopApp/）
        if (hasBuildGradle || hasSettingsGradle) {
            return current
        }
        current = current.parentFile
    }
    return null
}

actual fun captureActiveScreenShot(): ByteArray? {
    // 优先截取应用自身窗口 (离屏重绘，最小化/被遮挡/后台运行均可获取完整应用画面)
    AppWindowHolder.captureWindowBytes(null)?.let { return it }
    // 兜底：窗口未就绪时降级为物理屏幕抓取 (Robot)
    return try {
        val ge = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
        val defaultScreen = ge.defaultScreenDevice
        val bounds = defaultScreen.defaultConfiguration.bounds
        val robot = java.awt.Robot()
        val screenCapture = robot.createScreenCapture(bounds)
        val baos = java.io.ByteArrayOutputStream()
        javax.imageio.ImageIO.write(screenCapture, "png", baos)
        baos.toByteArray()
    } catch (_: Throwable) {
        null
    }
}

actual fun exitApplicationProcess(exitCode: Int) {
    kotlin.system.exitProcess(exitCode)
}

actual fun installAwtEventDispatchProtection() {
    try {
        FrameDropStackSampler.installIfNeeded()
        java.awt.Toolkit.getDefaultToolkit().systemEventQueue.push(object : java.awt.EventQueue() {
            override fun dispatchEvent(event: java.awt.AWTEvent) {
                try {
                    FrameDropStackSampler.beginDispatchWindow(event.javaClass.simpleName)
                    try {
                        super.dispatchEvent(event)
                    } catch (throwable: Throwable) {
                        com.uiforge.utils.GlobalCrashState.capture(throwable, "AWT-EventQueue-0")
                    }
                } finally {
                    FrameDropStackSampler.endDispatchWindow()
                }
            }
        })
    } catch (_: Throwable) {}
}

actual fun resolveToastCallerLocation(): String {
    return try {
        val stackTrace = Throwable().stackTrace
        val caller = stackTrace.firstOrNull { element ->
            val cls = element.className
            !cls.startsWith("com.uiforge.Platform") &&
                !cls.startsWith("com.uiforge.utils.Toast") &&
                !cls.startsWith("com.uiforge.manager.NotificationManager") &&
                !cls.startsWith("java.lang.Thread") &&
                !cls.startsWith("java.lang.Throwable") &&
                !cls.startsWith("dalvik.") &&
                !cls.startsWith("kotlin.") &&
                !cls.startsWith("kotlinx.")
        } ?: return "未知位置"

        val simpleClass = caller.className
            .substringAfterLast('.')
            .substringBefore('$')
            .ifBlank { caller.className.substringAfterLast('.') }
        val cleanMethod = caller.methodName.substringBefore('$')
        val line = caller.lineNumber
        val fileName = caller.fileName

        val isGenericLambda = cleanMethod.isBlank() ||
            cleanMethod == "invoke" ||
            cleanMethod == "invokeSuspend" ||
            cleanMethod == "doResume" ||
            cleanMethod == "<init>" ||
            cleanMethod == "<clinit>" ||
            cleanMethod.startsWith("lambda")

        when {
            !isGenericLambda && line > 0 -> "$simpleClass.$cleanMethod:$line"
            !isGenericLambda -> "$simpleClass.$cleanMethod"
            !fileName.isNullOrBlank() && line > 0 -> "$fileName:$line"
            line > 0 -> "$simpleClass:$line"
            !fileName.isNullOrBlank() -> fileName
            else -> simpleClass.ifBlank { "未知位置" }
        }
    } catch (_: Throwable) {
        "未知位置"
    }
}