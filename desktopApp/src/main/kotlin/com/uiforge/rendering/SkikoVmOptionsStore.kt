package com.uiforge.rendering

import com.uiforge.userHomePath
import com.uiforge.utils.AppLogger
import java.io.File

object SkikoVmOptionsStore {

    val vmOptionsFile: File by lazy {
        File(userHomePath, ".uiforge/app.vmoptions")
    }

    val startupConfig: SkikoRenderingConfig by lazy {
        load()
    }

    fun load(): SkikoRenderingConfig {
        return try {
            val file = vmOptionsFile
            if (!file.exists() || !file.isFile) {
                SkikoRenderingConfig.DEFAULT
            } else {
                val lines = file.readLines()
                SkikoVmOptionsCodec.parse(lines)
            }
        } catch (e: Exception) {
            AppLogger.w("SkikoVmOptionsStore", "读取 app.vmoptions 配置文件失败，降级使用默认配置: ${e.message}", e)
            SkikoRenderingConfig.DEFAULT
        }
    }

    fun save(config: SkikoRenderingConfig): Boolean {
        return try {
            val file = vmOptionsFile
            val existingLines = if (file.exists() && file.isFile) {
                file.readLines()
            } else {
                emptyList()
            }

            val merged = SkikoVmOptionsCodec.mergeLines(existingLines, config)

            val parentDir = file.parentFile
            if (parentDir != null && !parentDir.exists()) {
                parentDir.mkdirs()
            }

            file.writeText(merged.joinToString(System.lineSeparator()) + if (merged.isNotEmpty()) System.lineSeparator() else "")
            true
        } catch (e: Exception) {
            AppLogger.w("SkikoVmOptionsStore", "保存 app.vmoptions 配置文件失败: ${e.message}", e)
            false
        }
    }

    fun resetToDefaults(): SkikoRenderingConfig {
        val default = SkikoRenderingConfig.DEFAULT
        save(default)
        return default
    }

    fun applySystemPropertiesBeforeStartup() {
        try {
            val file = vmOptionsFile
            if (!file.exists() || !file.isFile) return

            val lines = file.readLines()
            val properties = SkikoVmOptionsCodec.extractSystemProperties(lines)

            for ((key, value) in properties) {
                if (key.startsWith("skiko.")) {
                    System.setProperty(key, value)
                }
            }
        } catch (e: Exception) {
            AppLogger.w("SkikoVmOptionsStore", "应用启动前 Skiko 系统属性失败: ${e.message}", e)
        }
    }
}
