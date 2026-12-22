package com.uiforge.ui.uistudio.model

import com.uiforge.utils.AppLogger
import java.io.File
import java.net.JarURLConnection

/**
 * JVM 平台内置 UI 模板资源加载器：
 * 直接扫描 classpath 下 `composeResources/uiforge.composeapp.generated.resources/files/templates/builtin_ui/{packageKey}/pages/` 与 `assets/`（兼容开发目录与打包 JAR）。
 */
actual object BuiltInTemplateResourceLoader {

    private const val TAG = "BuiltInTemplateResourceLoader"
    private const val BUILTIN_UI_PREFIX = "composeResources/uiforge.composeapp.generated.resources/files/templates/builtin_ui"

    actual fun loadPageJsons(packageKey: String): Map<String, String> {
        val dirPath = "$BUILTIN_UI_PREFIX/$packageKey/pages"
        val entries = scanResourceDirectory(dirPath, recursive = true) { name ->
            name.endsWith(".json", ignoreCase = true)
        }
        return entries.mapKeys { (relPath, _) ->
            relPath.removeSuffix(".json")
        }.mapValues { (_, bytes) ->
            bytes.toString(Charsets.UTF_8)
        }
    }

    actual fun loadAssetBytes(packageKey: String): Map<String, ByteArray> {
        val dirPath = "$BUILTIN_UI_PREFIX/$packageKey/assets"
        return scanResourceDirectory(dirPath, recursive = false) { name ->
            !name.startsWith(".")
        }
    }

    private fun scanResourceDirectory(
        dirPath: String,
        recursive: Boolean,
        filter: (String) -> Boolean
    ): Map<String, ByteArray> {
        val result = linkedMapOf<String, ByteArray>()
        val classLoader = BuiltInTemplateResourceLoader::class.java.classLoader ?: return result
        try {
            val urls = classLoader.getResources(dirPath)
            while (urls.hasMoreElements()) {
                val url = urls.nextElement()
                when (url.protocol) {
                    "file" -> {
                        val dir = File(url.toURI())
                        if (dir.isDirectory) {
                            val fileSeq = if (recursive) {
                                dir.walkTopDown().filter { it.isFile }
                            } else {
                                dir.listFiles()?.asSequence()?.filter { it.isFile } ?: emptySequence()
                            }
                            fileSeq
                                .map { file ->
                                    val rel = file.relativeTo(dir).path.replace('\\', '/')
                                    rel to file
                                }
                                .filter { (_, file) -> filter(file.name) }
                                .sortedBy { (rel, _) -> rel }
                                .forEach { (rel, file) ->
                                    result.putIfAbsent(rel, file.readBytes())
                                }
                        }
                    }
                    "jar" -> {
                        val conn = url.openConnection() as? JarURLConnection ?: continue
                        val jar = conn.jarFile
                        val prefix = if (dirPath.endsWith("/")) dirPath else "$dirPath/"
                        jar.entries().asSequence()
                            .filter { entry ->
                                if (entry.isDirectory || !entry.name.startsWith(prefix)) return@filter false
                                val rel = entry.name.removePrefix(prefix)
                                if (recursive) rel.isNotBlank() else !rel.contains("/")
                            }
                            .sortedBy { it.name }
                            .forEach { entry ->
                                val rel = entry.name.removePrefix(prefix)
                                val fileName = rel.substringAfterLast('/')
                                if (filter(fileName) && !result.containsKey(rel)) {
                                    jar.getInputStream(entry).use { input ->
                                        result[rel] = input.readBytes()
                                    }
                                }
                            }
                    }
                }
            }
        } catch (e: Exception) {
            AppLogger.e(TAG, "扫描内置模板资源目录失败: $dirPath", e)
        }
        return result
    }
}
