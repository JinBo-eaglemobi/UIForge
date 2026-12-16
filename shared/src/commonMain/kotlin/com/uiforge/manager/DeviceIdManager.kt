package com.uiforge.manager

import com.uiforge.getCurrentTimeMillis
import com.uiforge.model.app.DeviceIdentity
import com.uiforge.utils.AppLogger
import com.uiforge.utils.collectPlatformDeviceIdentity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 跨平台设备唯一标识管理器
 */
object DeviceIdManager {
    private const val TAG = "DeviceIdManager"

    private val mutex = Mutex()
    private val _identity = MutableStateFlow<DeviceIdentity?>(null)
    val identity: StateFlow<DeviceIdentity?> = _identity.asStateFlow()

    fun currentOrNull(): DeviceIdentity? = _identity.value

    suspend fun ensureInitialized(): DeviceIdentity {
        _identity.value?.let { return it }
        return mutex.withLock {
            _identity.value?.let { return@withLock it }
            val startMs = getCurrentTimeMillis()
            val resolved = collectPlatformDeviceIdentity()
            val costMs = getCurrentTimeMillis() - startMs
            _identity.value = resolved
            AppLogger.i(
                TAG,
                "设备标识初始化完成: prefix=${resolved.deviceId.take(8)}, factors=${resolved.factorHashes.size}, isFallback=${resolved.isFallback}, cost=${costMs}ms"
            )
            resolved
        }
    }
}
