package com.uiforge.utils

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Collections

/**
 * Windows 原生文件/目录选择器窗口状态规格化器。
 * 监控并自愈 Windows 原生文件选择器窗口异常全屏/最大化行为。
 */
object WindowsFilePickerNormalizer {
    private val processedHwnds = Collections.synchronizedSet(HashSet<Long>())
    private var activeJob: Job? = null

    fun watchAndNormalize(scope: CoroutineScope) {
        if (!WindowsWindowUtils.isWindows) return
        activeJob?.cancel()
        activeJob = scope.launch(Dispatchers.IO) {
            repeat(50) {
                WindowsWindowUtils.normalizeTopLevelFileDialogsForCurrentPid(processedHwnds)
                delay(80)
            }
        }
    }

    fun notifyResult() {
        activeJob?.cancel()
        activeJob = null
    }
}
