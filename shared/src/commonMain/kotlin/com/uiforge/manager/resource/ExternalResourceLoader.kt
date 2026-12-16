package com.uiforge.manager.resource

import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.sha256Hex
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import uiforge.composeapp.generated.resources.Res

/**
 * 通用外部资源加载与按需缓存管理器。
 *
 * 核心三级加载管道：
 * 1. 外部本地存储 (~/.uiforge/$subDir/$fileName) 具有最高覆盖优先级；
 * 2. 内置打包资源 ($subDir/$fileName) 作为出厂预设兜底；
 * 3. 内存按需缓存 (Cache)：仅在首次被调用时懒加载并写入内存，后续直接命中；
 * 4. 写入与重置时自动失效对应内存缓存。
 */
class ExternalResourceLoader(private val storage: LocalFileStorage) {
    private val TAG = "ExternalResourceLoader"
    private val memoryCache = mutableMapOf<String, String>()
    private val manifestMutex = Mutex()
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        isLenient = true
    }

    companion object {
        private const val SYNC_MANIFEST_FILE = ".builtin_sync_manifest.json"
    }

    /**
     * 按需获取文本内容（外部磁盘优先 -> 内置资源兜底 -> 内存缓存）
     *
     * @param subDir 资源子目录，例如 "prompts" 或 "skills"
     * @param fileName 文件名，包含扩展名，如 "spec_to_view.json" 或 "analyze_template.txt"
     * @param bypassCache 是否强制绕过内存缓存重新从磁盘/资源加载
     */
    suspend fun loadText(subDir: String, fileName: String, bypassCache: Boolean = false): String {
        val cacheKey = "$subDir/$fileName"
        if (!bypassCache) {
            memoryCache[cacheKey]?.let { return it }
        }

        val relativePath = "$subDir/$fileName"

        // 1. 尝试从外部本地文件读取（用户自定义覆盖）
        try {
            if (storage.exists(relativePath)) {
                val cached = storage.readFromFile(relativePath)
                if (!cached.isNullOrBlank()) {
                    memoryCache[cacheKey] = cached
                    return cached
                }
            }
        } catch (e: Exception) {
            AppLogger.e(TAG, "读取外部本地文件失败: $relativePath", e)
        }

        // 2. 外部无则读取内部内置打包资源出厂预设，并【强制释放拷贝到本地磁盘缓存】形成外部实体文件
        val defaultContent = loadDefaultResourceText(subDir, fileName)
        try {
            // 自动补齐自愈：将内置出厂备份物理落盘到外部缓存目录，形成有效文件夹与出厂文件
            storage.saveToFile(relativePath, defaultContent)
            AppLogger.i(TAG, "🌱 成功将出厂备份资源释放至外部缓存: $relativePath")
        } catch (e: Exception) {
            AppLogger.w(TAG, "释放出厂资源至外部缓存失败: $relativePath, ${e.message}")
        }

        memoryCache[cacheKey] = defaultContent
        return defaultContent
    }

    /**
     * 同步内置打包资源到外部本地存储（基于 SHA-256 指纹清单自动升级未定制文件，并保护用户手动定制版本）。
     *
     * @param subDir 资源子目录，例如 "prompts" 或 "skills"
     * @param fileName 文件名（可含相对子路径），例如 "ui_studio_agent_prompt.md" 或 "reference_ui_reconstruction/SKILL.md"
     */
    suspend fun syncBuiltinText(subDir: String, fileName: String): String {
        val relativePath = "$subDir/$fileName"
        val builtinContent = loadDefaultResourceText(subDir, fileName)
        val builtinHash = sha256Hex(builtinContent)

        return manifestMutex.withLock {
            val manifest = loadManifest()
            val lastSyncedHash = manifest[relativePath]

            val diskExists = try {
                storage.exists(relativePath)
            } catch (e: Exception) {
                AppLogger.e(TAG, "检查外部本地文件失败: $relativePath", e)
                false
            }
            val diskContent = if (diskExists) {
                try {
                    storage.readFromFile(relativePath)
                } catch (e: Exception) {
                    AppLogger.e(TAG, "读取外部本地文件失败: $relativePath", e)
                    null
                }
            } else {
                null
            }

            if (!diskExists || diskContent.isNullOrBlank()) {
                try {
                    storage.saveToFile(relativePath, builtinContent)
                    AppLogger.i(TAG, "🌱 成功将出厂内置资源释放至外部缓存: $relativePath")
                } catch (e: Exception) {
                    AppLogger.w(TAG, "释放出厂内置资源至外部缓存失败: $relativePath, ${e.message}")
                }
                memoryCache[relativePath] = builtinContent
                manifest[relativePath] = builtinHash
                saveManifest(manifest)
                return@withLock builtinContent
            }

            if (lastSyncedHash == builtinHash) {
                memoryCache[relativePath] = diskContent
                return@withLock diskContent
            }

            val diskHash = sha256Hex(diskContent)
            if (diskHash == builtinHash) {
                manifest[relativePath] = builtinHash
                saveManifest(manifest)
                memoryCache[relativePath] = diskContent
                return@withLock diskContent
            }

            if (lastSyncedHash == null || diskHash == lastSyncedHash) {
                try {
                    storage.saveToFile(relativePath, builtinContent)
                    AppLogger.i(TAG, "🔄 检测到内置资源更新，已自动同步至外部文件: $relativePath")
                } catch (e: Exception) {
                    AppLogger.w(TAG, "同步内置资源至外部文件失败: $relativePath, ${e.message}")
                }
                memoryCache[relativePath] = builtinContent
                manifest[relativePath] = builtinHash
                saveManifest(manifest)
                return@withLock builtinContent
            }

            AppLogger.i(TAG, "🛡️ 检测到用户手动定制版本，保留外部文件不覆盖: $relativePath")
            memoryCache[relativePath] = diskContent
            diskContent
        }
    }

    private suspend fun loadManifest(): MutableMap<String, String> {
        return try {
            if (!storage.exists(SYNC_MANIFEST_FILE)) {
                mutableMapOf()
            } else {
                val raw = storage.readFromFile(SYNC_MANIFEST_FILE)
                if (raw.isNullOrBlank()) {
                    mutableMapOf()
                } else {
                    json.decodeFromString<Map<String, String>>(raw).toMutableMap()
                }
            }
        } catch (e: Exception) {
            AppLogger.w(TAG, "读取内置资源同步清单失败，将重建清单: ${e.message}")
            mutableMapOf()
        }
    }

    private suspend fun saveManifest(manifest: Map<String, String>) {
        try {
            storage.saveToFile(SYNC_MANIFEST_FILE, json.encodeToString(manifest))
        } catch (e: Exception) {
            AppLogger.w(TAG, "保存内置资源同步清单失败: ${e.message}")
        }
    }

    /**
     * 仅读取应用内部打包的原始出厂资源
     */
    suspend fun loadDefaultResourceText(subDir: String, fileName: String): String {
        val resourcePath = "files/$subDir/$fileName"
        return try {
            val bytes = Res.readBytes(resourcePath)
            val content = bytes.decodeToString()
            if (content.isBlank()) {
                throw IllegalStateException("内置资源 [$resourcePath] 内容为空！")
            }
            content
        } catch (e: Exception) {
            AppLogger.e(TAG, "内置出厂资源 [$resourcePath] 读取失败", e)
            throw IllegalStateException("内置出厂资源 [$resourcePath] 读取失败: ${e.message}", e)
        }
    }

    /**
     * 将定制内容保存到外部本地文件并更新缓存
     */
    suspend fun saveExternalText(subDir: String, fileName: String, content: String): Boolean {
        val relativePath = "$subDir/$fileName"
        return try {
            storage.saveToFile(relativePath, content)
            memoryCache["$subDir/$fileName"] = content
            AppLogger.i(TAG, "已成功保存外部本地文件并更新缓存: $relativePath")
            true
        } catch (e: Exception) {
            AppLogger.e(TAG, "保存外部本地文件失败: $relativePath", e)
            false
        }
    }

    /**
     * 删除外部定制文件并淘汰内存缓存
     */
    suspend fun deleteExternalText(subDir: String, fileName: String): Boolean {
        val relativePath = "$subDir/$fileName"
        memoryCache.remove(relativePath)
        manifestMutex.withLock {
            val manifest = loadManifest()
            if (manifest.remove(relativePath) != null) {
                saveManifest(manifest)
            }
        }
        return try {
            storage.deleteFile(relativePath)
        } catch (e: Exception) {
            AppLogger.e(TAG, "删除外部本地文件失败: $relativePath", e)
            false
        }
    }

    /**
     * 判断外部本地文件是否存在
     */
    suspend fun hasExternalFile(subDir: String, fileName: String): Boolean {
        return try {
            storage.exists("$subDir/$fileName")
        } catch (e: Exception) {
            false
        }
    }

    /**
     * 淘汰指定缓存
     */
    fun invalidateCache(subDir: String, fileName: String) {
        memoryCache.remove("$subDir/$fileName")
    }

    /**
     * 清空所有内存缓存
     */
    fun clearCache() {
        memoryCache.clear()
    }
}
