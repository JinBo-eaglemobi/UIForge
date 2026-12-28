package com.uiforge.manager

import kotlinx.browser.window
import kotlinx.coroutines.await
import com.uiforge.userHomePath
import com.uiforge.utils.AppLogger

actual open class ConfigManager {

    /**
     * OPFS 的基础路径处理。
     */
    private suspend fun getTargetDirectoryHandle(path: String, createIfNotExists: Boolean = true): dynamic {
        try {
            val navigatorStorage = window.navigator.asDynamic().storage ?: return null
            var currentHandle = navigatorStorage.getDirectory().unsafeCast<kotlin.js.Promise<dynamic>>().await()
            
            val cleanPath = path.removePrefix(userHomePath).removePrefix("/")
            val parts = cleanPath.split("/").filter { it.isNotEmpty() }
            for (part in parts) {
                val options = if (createIfNotExists) js("{ create: true }") else js("{ create: false }")
                currentHandle = currentHandle.getDirectoryHandle(part, options).unsafeCast<kotlin.js.Promise<dynamic>>().await()
            }
            return currentHandle
        } catch (e: Throwable) {
            return null
        }
    }

    private val configDirPath = "$userHomePath.uiforge"

    /**
     * JS 平台下利用 OPFS (Origin Private File System) 进行文件写入。
     */
    private suspend fun writeToOpfs(keyName: String, keyValue: String) {
        try {
            val dirHandle = getTargetDirectoryHandle(configDirPath, createIfNotExists = true)
            if (dirHandle != null) {
                val fileHandle = dirHandle.getFileHandle(keyName + ".txt", js("{ create: true }")).unsafeCast<kotlin.js.Promise<dynamic>>().await()
                val writable = fileHandle.createWritable().unsafeCast<kotlin.js.Promise<dynamic>>().await()
                writable.write(keyValue).unsafeCast<kotlin.js.Promise<dynamic>>().await()
                writable.close().unsafeCast<kotlin.js.Promise<dynamic>>().await()
            }
        } catch (e: Exception) {
            AppLogger.w("ConfigManager", "OPFS Write Error Exception: ${e.message}", e)
        }
    }

    /**
     * JS 平台下利用 OPFS 读取存储的文件内容。
     */
    private suspend fun readFromOpfs(keyName: String): String? {
        return try {
            val dirHandle = getTargetDirectoryHandle(configDirPath, createIfNotExists = false)
            if (dirHandle != null) {
                val fileHandle = dirHandle.getFileHandle(keyName + ".txt", js("{ create: false }")).unsafeCast<kotlin.js.Promise<dynamic>>().await()
                val file = fileHandle.getFile().unsafeCast<kotlin.js.Promise<dynamic>>().await()
                val text = file.text().unsafeCast<kotlin.js.Promise<String>>().await()
                text
            } else {
                null
            }
        } catch (e: Exception) {
            null // 如果文件不存在或无权限，返回 null
        }
    }

    actual suspend fun saveKey(keyName: String, keyValue: String) {
        writeToOpfs(keyName, keyValue)
    }

    actual suspend fun loadKey(keyName: String): String? {
        return readFromOpfs(keyName)
    }

    actual suspend fun loadGlobalGeminiKey(): String? {
        return null
    }

    actual suspend fun loadJvmXmx(): String {
        return ""
    }

    actual suspend fun saveJvmXmx(xmxValue: String) {
    }
}
