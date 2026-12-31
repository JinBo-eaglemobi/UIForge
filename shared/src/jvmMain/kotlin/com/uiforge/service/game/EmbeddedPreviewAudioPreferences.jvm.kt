package com.uiforge.service.game

import com.uiforge.manager.AppConfigStore
import com.uiforge.manager.ConfigManager
import com.uiforge.model.export.EmbeddedPreviewAudioState
import com.uiforge.utils.AppLogger
import com.uiforge.viewmodel.AppSettingsViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.milliseconds

/**
 * 嵌入式预览弹窗与独立预览窗口音频配置持久化单例管理器。
 *
 * 负责桌面端独立预览窗口音量百分比与静音偏好的同步预热加载、内存响应式状态暴露、
 * 防抖落盘及严格串行持久化：
 * 1. 同步预热：首次访问时通过同步读取磁盘配置完成状态初始化，杜绝冷启闪烁与首帧漏音；
 * 2. 防抖落盘：针对滑动条高频拖拽及滚轮步进操作提供 180ms 防抖，降低 IO 压力；
 * 3. 严格串行化：基于 Mutex 互斥锁确保高频配置持久化按序落盘，避免并发覆写；
 * 4. 窗口关闭保障：窗口销毁时支持立即 flush 尚未落盘的防抖任务，确保音量记忆不丢失。
 */
internal object EmbeddedPreviewAudioPreferences {

    private const val TAG = "EmbeddedPreviewAudioPreferences"
    private val DEBOUNCE_DELAY = 180.milliseconds

    private val configManager = ConfigManager()
    private val persistMutex = Mutex()
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val debounceLock = Any()
    private val hydrateLock = Any()
    private var debounceJob: Job? = null
    @Volatile
    private var hydrated: Boolean = false

    private val _state: MutableStateFlow<EmbeddedPreviewAudioState> = MutableStateFlow(EmbeddedPreviewAudioState())
    private val readonlyState: StateFlow<EmbeddedPreviewAudioState> = _state.asStateFlow()

    /**
     * 响应式暴露的当前嵌入式预览音频状态。
     *
     * 首次读取时在类初始化（`<clinit>`）完成之后执行一次性同步预热，
     * 既杜绝首帧闪烁与漏音，又彻底规避 JVM 类初始化锁与 `Dispatchers.IO` 协程相互等待死锁。
     */
    val state: StateFlow<EmbeddedPreviewAudioState>
        get() {
            ensureHydrated()
            return readonlyState
        }

    /**
     * 切换静音/恢复状态，并立即触发持久化落盘。
     */
    fun toggleMute() {
        ensureHydrated()
        _state.update { it.toggleMute() }
        persistImmediately()
    }

    /**
     * 设置音量百分比。
     *
     * @param percent 目标音量百分比
     * @param immediatePersist 是否跳过防抖立即落盘（如滑动释放或点击确定时）
     */
    fun setVolumePercent(percent: Int, immediatePersist: Boolean = false) {
        ensureHydrated()
        _state.update { it.withVolumePercent(percent) }
        if (immediatePersist) {
            persistImmediately()
        } else {
            scheduleDebouncedPersist()
        }
    }

    /**
     * 按相对步长增减音量百分比（如鼠标滚轮），默认防抖落盘。
     */
    fun adjustVolumeBy(deltaPercent: Int) {
        ensureHydrated()
        _state.update { it.adjustBy(deltaPercent) }
        scheduleDebouncedPersist()
    }

    /**
     * 检查并立即冲刷在途未落盘的防抖任务。
     *
     * 在关闭独立预览窗口时调用，确保最新的音量记忆绝不丢失。
     */
    fun flushPendingPersist() {
        val hasPending = synchronized(debounceLock) {
            if (debounceJob?.isActive == true) {
                debounceJob?.cancel()
                debounceJob = null
                true
            } else {
                false
            }
        }
        if (hasPending) {
            persistImmediately()
        }
    }

    /**
     * 调度防抖落盘任务。
     */
    private fun scheduleDebouncedPersist() {
        synchronized(debounceLock) {
            debounceJob?.cancel()
            debounceJob = persistScope.launch {
                delay(DEBOUNCE_DELAY)
                writeLatestToDisk()
            }
        }
    }

    /**
     * 立即取消在途防抖任务并异步执行落盘。
     */
    private fun persistImmediately() {
        synchronized(debounceLock) {
            debounceJob?.cancel()
            debounceJob = null
        }
        persistScope.launch {
            writeLatestToDisk()
        }
    }

    /**
     * 严格串行落盘防并发覆盖，锁内统一读取最新状态确保磁盘永不回退旧值。
     */
    private suspend fun writeLatestToDisk() {
        try {
            persistMutex.withLock {
                val latest = _state.value
                configManager.saveKey(
                    AppSettingsViewModel.KEY_EMBEDDED_PREVIEW_VOLUME,
                    latest.volumePercent.toString()
                )
                configManager.saveKey(
                    AppSettingsViewModel.KEY_EMBEDDED_PREVIEW_MUTED,
                    latest.isMuted.toString()
                )
                AppConfigStore.notifyConfigChanged()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLogger.w(TAG, "[音频配置] 持久化落盘失败: ${e.message}")
        }
    }

    /**
     * 在类初始化完成后执行一次性同步预热，避免首帧漏音与闪烁，且绝不在 `<clinit>` 中阻塞。
     */
    private fun ensureHydrated() {
        if (hydrated) return
        synchronized(hydrateLock) {
            if (hydrated) return
            _state.value = loadInitialState()
            hydrated = true
        }
    }

    /**
     * 首次加载同步预热初始状态，避免首帧漏音与闪烁。
     */
    private fun loadInitialState(): EmbeddedPreviewAudioState {
        return try {
            val manager = configManager
            runBlocking(Dispatchers.IO) {
                val rawVolume = manager.loadKey(AppSettingsViewModel.KEY_EMBEDDED_PREVIEW_VOLUME)
                val rawMuted = manager.loadKey(AppSettingsViewModel.KEY_EMBEDDED_PREVIEW_MUTED)
                EmbeddedPreviewAudioState.fromPersisted(rawVolume, rawMuted)
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            AppLogger.w(TAG, "[音频配置] 初始化加载失败，回退默认配置: ${e.message}")
            EmbeddedPreviewAudioState()
        }
    }
}
