package com.uiforge.model.export

/**
 * 嵌入式预览弹窗的声音控制状态。
 *
 * @property volumePercent 记忆的有效音量百分比（[MIN_ACTIVE_VOLUME_PERCENT]..[MAX_VOLUME_PERCENT]）
 * @property isMuted 是否处于静音状态
 */
data class EmbeddedPreviewAudioState(
    val volumePercent: Int = DEFAULT_VOLUME_PERCENT,
    val isMuted: Boolean = false,
) {
    /**
     * UI 显示用的音量百分比。静音时显示为 0，非静音时为有效范围内的音量百分比。
     */
    val displayVolumePercent: Int
        get() = if (isMuted) 0 else volumePercent.coerceIn(MIN_ACTIVE_VOLUME_PERCENT, MAX_VOLUME_PERCENT)

    /**
     * 实际生效的线性音量倍率 (0.0f..1.0f)。静音时为 0f。
     */
    val effectiveVolume: Float
        get() = if (isMuted) 0f else (volumePercent.coerceIn(MIN_ACTIVE_VOLUME_PERCENT, MAX_VOLUME_PERCENT) / 100f)

    /**
     * 切换静音/恢复状态。
     *
     * - 当前非静音：保留当前非零音量并切换为静音；
     * - 当前已静音：恢复非静音，若记忆音量小于 [MIN_ACTIVE_VOLUME_PERCENT] 则兜底恢复为 [DEFAULT_VOLUME_PERCENT]。
     */
    fun toggleMute(): EmbeddedPreviewAudioState {
        return if (!isMuted) {
            copy(
                volumePercent = volumePercent.coerceIn(MIN_ACTIVE_VOLUME_PERCENT, MAX_VOLUME_PERCENT),
                isMuted = true,
            )
        } else {
            val restored = if (volumePercent < MIN_ACTIVE_VOLUME_PERCENT) {
                DEFAULT_VOLUME_PERCENT
            } else {
                volumePercent
            }
            copy(
                volumePercent = restored,
                isMuted = false,
            )
        }
    }

    /**
     * 设置指定音量百分比。
     *
     * - 先限制在 `0..MAX_VOLUME_PERCENT`；
     * - 若结果 `<= 0`，保留上次非零记忆音量并进入静音态；
     * - 若结果 `> 0`，解除静音并更新为该音量。
     */
    fun withVolumePercent(rawPercent: Int): EmbeddedPreviewAudioState {
        val clamped = rawPercent.coerceIn(0, MAX_VOLUME_PERCENT)
        return if (clamped <= 0) {
            copy(
                volumePercent = volumePercent.coerceIn(MIN_ACTIVE_VOLUME_PERCENT, MAX_VOLUME_PERCENT),
                isMuted = true,
            )
        } else {
            copy(
                volumePercent = clamped,
                isMuted = false,
            )
        }
    }

    /**
     * 基于当前显示音量按步长增减并返回新状态。
     */
    fun adjustBy(deltaPercent: Int): EmbeddedPreviewAudioState {
        return withVolumePercent(displayVolumePercent + deltaPercent)
    }

    companion object {
        const val MIN_ACTIVE_VOLUME_PERCENT: Int = 1
        const val MAX_VOLUME_PERCENT: Int = 100
        const val DEFAULT_VOLUME_PERCENT: Int = 100
        const val WHEEL_STEP_PERCENT: Int = 5

        /**
         * 从持久化字符串中安全解析音频状态。
         */
        fun fromPersisted(rawVolume: String?, rawMuted: String?): EmbeddedPreviewAudioState {
            val parsedVolume = rawVolume?.trim()?.toIntOrNull()
            val parsedMuted = rawMuted?.trim()?.toBooleanStrictOrNull()

            return if (parsedVolume != null && parsedVolume <= 0) {
                EmbeddedPreviewAudioState(
                    volumePercent = DEFAULT_VOLUME_PERCENT,
                    isMuted = true,
                )
            } else {
                val volume = (parsedVolume ?: DEFAULT_VOLUME_PERCENT)
                    .coerceIn(MIN_ACTIVE_VOLUME_PERCENT, MAX_VOLUME_PERCENT)
                val muted = parsedMuted ?: false
                EmbeddedPreviewAudioState(
                    volumePercent = volume,
                    isMuted = muted,
                )
            }
        }
    }
}
