import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import java.io.File

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// 动态解析版本号
val appVersion = (project.findProperty("versionName")?.toString()?.trim()
    ?: System.getenv("GITHUB_REF_NAME")?.let { tag ->
        if (tag.startsWith("v")) tag.removePrefix("v").substringBefore("-") else null
    }
    ?: try {
        providers.exec {
            commandLine("git", "describe", "--tags", "--abbrev=0")
        }.standardOutput.asText.get().trim()
            .let { tag -> if (tag.startsWith("v")) tag.removePrefix("v").substringBefore("-") else null }
    } catch (e: Exception) {
        null
    }
    ?: "1.0.0").let { version ->
    val cleanVersion = version.filter { it.isDigit() || it == '.' }
    val segments = cleanVersion.split(".")
    val finalVer = if (segments.size > 3) {
        segments.take(3).joinToString(".")
    } else cleanVersion
    val regex = Regex("""^\d+(\.\d+){1,2}$""")
    val major = finalVer.substringBefore('.').toIntOrNull() ?: 0
    if (regex.matches(finalVer) && major >= 1) finalVer else "1.0.0"
}

dependencies {
    implementation(project(":shared"))

    implementation(compose.desktop.currentOs)
    implementation(libs.compose.material3)
    implementation(libs.material.icons.extended)
    implementation(libs.kotlinx.coroutinesSwing)
    implementation(libs.compose.components.resources)
    implementation(libs.compose.uiToolingPreview)
    implementation(libs.jna)
    testImplementation(libs.kotlin.testJunit)
}

// 统一解析并合并全生命周期 JVM 启动参数（单一真实数据源，构建、运行、打包、热重载处处生效）
fun resolveUnifiedJvmArgs(): List<String> {
    val unifiedArgs = mutableListOf(
        "--enable-native-access=ALL-UNNAMED"
    )
    val userHome = System.getProperty("user.home")
    val vmOptionsFile = File(userHome, ".uiforge/app.vmoptions")
    if (vmOptionsFile.exists()) {
        val customArgs = vmOptionsFile.readLines().map { it.trim() }.filter { it.startsWith("-") }
        unifiedArgs.addAll(customArgs)
    } else {
        unifiedArgs.add("-Xmx1G")
        unifiedArgs.add("-Xms512M")
    }
    return unifiedArgs.distinct()
}

compose.desktop {
    application {
        mainClass = "com.uiforge.MainKt"
        jvmArgs(*resolveUnifiedJvmArgs().toTypedArray())
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Pkg, TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb)
            packageName = "UIForge"
            packageVersion = appVersion
            description = "UI Forge"
            copyright = "Copyright 2026 UIForge Team"
            modules("java.net.http", "jdk.httpserver", "jdk.management", "jdk.management.agent", "jdk.attach", "jdk.jcmd", "jdk.internal.jvmstat")
            windows {
                shortcut = true
                menu = true
                upgradeUuid = "8F6A4C2E-3B7D-4E91-A5C0-7D2E9B1F4A88"
                iconFile.set(project.file("src/main/resources/app_icon.ico"))
            }
            macOS {
                iconFile.set(project.file("src/main/resources/app_icon.icns"))
            }
            linux {
                iconFile.set(rootProject.file("shared/src/commonMain/composeResources/drawable/app_icon.png"))
            }
        }
    }
}

tasks.withType<JavaExec>().configureEach {
    jvmArgs(resolveUnifiedJvmArgs())

    systemProperties(
        "stdout.encoding" to "utf-8",
        "stderr.encoding" to "utf-8",
        "sun.stdout.encoding" to "utf-8",
        "sun.stderr.encoding" to "utf-8"
    )
}

// 自动为打包产物注入管理员 Manifest 清单（Windows 原生 UAC 小蓝黄盾牌）
val injectAdminManifest = tasks.register<Exec>("injectAdminManifest") {
    group = "distribution"
    description = "将 requireAdministrator Manifest 注入到生成的 Windows EXE 中，以呈现管理员小盾牌图标"
    onlyIf {
        System.getProperty("os.name").lowercase().contains("windows")
    }
    workingDir = rootDir
    commandLine(
        "powershell",
        "-NoProfile",
        "-ExecutionPolicy",
        "Bypass",
        "-Command",
        """
        [Console]::OutputEncoding = [System.Text.Encoding]::UTF8;
        ${'$'}OutputEncoding = [System.Text.Encoding]::UTF8;
        ${'$'}script = (Resolve-Path 'scripts/inject-admin-manifest.ps1').Path;
        ${'$'}dir = Split-Path -Parent ${'$'}script;
        ${'$'}bytes = [System.IO.File]::ReadAllBytes(${'$'}script);
        ${'$'}code = [System.Text.Encoding]::UTF8.GetString(${'$'}bytes);
        & ([ScriptBlock]::Create(${'$'}code)) -exePath "${'$'}dir/../desktopApp/build/compose/binaries/main/app/UIForge/UIForge.exe" -manifestPath "${'$'}dir/../desktopApp/src/main/resources/app.manifest"
        """.trimIndent().replace("\r\n", " ").replace("\n", " ")
    )
}

val packageInnoSetup = tasks.register("packageInnoSetup") {
    group = "distribution"
    description = "使用 Inno Setup 将绿色版产物打包为可定制的 Windows 安装包"
    dependsOn("createDistributable", "injectAdminManifest")
    onlyIf {
        System.getProperty("os.name").lowercase().contains("windows")
    }
    doLast {
        val candidates = mutableListOf<File>()
        val pathEnv = System.getenv("PATH") ?: ""
        for (dir in pathEnv.split(File.pathSeparator)) {
            val trimmed = dir.trim()
            if (trimmed.isNotEmpty()) {
                candidates.add(File(trimmed, "ISCC.exe"))
                candidates.add(File(trimmed, "iscc.exe"))
            }
        }
        candidates.add(File("C:\\Program Files (x86)\\Inno Setup 6\\ISCC.exe"))
        candidates.add(File("C:\\Program Files\\Inno Setup 6\\ISCC.exe"))
        System.getenv("LOCALAPPDATA")?.let { localAppData ->
            candidates.add(File("$localAppData\\Programs\\Inno Setup 6\\ISCC.exe"))
        }

        val isccExe = candidates.firstOrNull { it.isFile }
            ?: throw GradleException("未检测到 Inno Setup (ISCC.exe)。若仅需云端自动发版可忽略；本地打包请先安装 Inno Setup 6。")

        val process = ProcessBuilder(
            isccExe.absolutePath,
            "/DAppVersion=$appVersion",
            "scripts/installer/uiforge.iss"
        ).directory(rootDir)
            .inheritIO()
            .start()

        val exitCode = process.waitFor()
        if (exitCode != 0) {
            throw GradleException("Inno Setup 打包失败，退出码: $exitCode")
        }
    }
}

tasks.matching {
    it.name in listOf(
        "createDistributable",
        "createReleaseDistributable"
    )
}.configureEach {
    finalizedBy(injectAdminManifest)
}

tasks.withType<AbstractJPackageTask>().configureEach {
    notCompatibleWithConfigurationCache("Compose Desktop JPackage task is not compatible with Gradle configuration cache")
}

tasks.matching {
    it.name in listOf(
        "createDistributable",
        "createReleaseDistributable",
        "packageDistributionForCurrentOS",
        "packageUberJarForCurrentOS",
        "packageReleaseUberJarForCurrentOS",
        "injectAdminManifest",
        "packageInnoSetup"
    )
}.configureEach {
    notCompatibleWithConfigurationCache("Desktop distribution/packaging tasks are not compatible with Gradle configuration cache")
}

