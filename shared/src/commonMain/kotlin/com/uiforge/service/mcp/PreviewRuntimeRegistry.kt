package com.uiforge.service.mcp

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 单个已挂载游戏工程的本地预览地址内存快照（不落盘）。
 */
data class MountedPreviewEntry(
    val gameRootDirPath: String,
    val rootKey: String,
    val rawUrl: String,
    val fullPreviewUrl: String,
    val useHttps: Boolean
)

/**
 * 内置本地预览服务运行态纯内存快照。
 */
data class PreviewRuntimeSnapshot(
    val isRunning: Boolean = false,
    val httpPort: Int = 0,
    val httpsPort: Int = 0,
    val preferredHttpPort: Int = 0,
    val preferredHttpsPort: Int = 0,
    val httpPortFallback: Boolean = false,
    val httpsPortFallback: Boolean = false,
    val activePreviewUrl: String? = null,
    val mountedPreviews: Map<String, MountedPreviewEntry> = emptyMap(),
    val allowLan: Boolean = false,
    val bindHost: String = "127.0.0.1",
    val lanAddresses: List<String> = emptyList()
)

/**
 * 内置本地预览服务纯内存注册表（仅驻留进程内存，应用退出即清空）。
 *
 * 专职记录实际绑定端口（含端口被占用时回退的随机端口）及各工程的完整预览地址，
 * 供 `get_runtime_status` MCP 工具按需透出给外部 AI 或调试器。
 */
object PreviewRuntimeRegistry {

    private val _snapshot = MutableStateFlow(PreviewRuntimeSnapshot())
    val snapshot: StateFlow<PreviewRuntimeSnapshot> = _snapshot.asStateFlow()

    fun current(): PreviewRuntimeSnapshot = _snapshot.value

    fun updateServerState(
        httpPort: Int,
        httpsPort: Int,
        preferredHttpPort: Int,
        preferredHttpsPort: Int,
        httpPortFallback: Boolean,
        httpsPortFallback: Boolean,
        allowLan: Boolean = _snapshot.value.allowLan,
        bindHost: String = _snapshot.value.bindHost,
        lanAddresses: List<String> = _snapshot.value.lanAddresses
    ) {
        _snapshot.update { prev ->
            prev.copy(
                isRunning = httpPort > 0 || httpsPort > 0,
                httpPort = httpPort,
                httpsPort = httpsPort,
                preferredHttpPort = preferredHttpPort,
                preferredHttpsPort = preferredHttpsPort,
                httpPortFallback = httpPortFallback,
                httpsPortFallback = httpsPortFallback,
                allowLan = allowLan,
                bindHost = bindHost,
                lanAddresses = lanAddresses
            )
        }
    }

    fun recordMountedPreview(
        gameRootDirPath: String,
        rootKey: String,
        rawUrl: String,
        fullPreviewUrl: String,
        useHttps: Boolean
    ) {
        val normalizedKey = gameRootDirPath.replace('\\', '/').trimEnd('/')
        val entry = MountedPreviewEntry(
            gameRootDirPath = gameRootDirPath,
            rootKey = rootKey,
            rawUrl = rawUrl,
            fullPreviewUrl = fullPreviewUrl,
            useHttps = useHttps
        )
        _snapshot.update { prev ->
            prev.copy(
                activePreviewUrl = fullPreviewUrl,
                mountedPreviews = prev.mountedPreviews + (normalizedKey to entry)
            )
        }
    }

    fun clear() {
        _snapshot.value = PreviewRuntimeSnapshot()
    }
}
