package com.uiforge.service.game

import com.uiforge.getCurrentTimeMillis
import kotlin.concurrent.Volatile

/**
 * 跨平台游戏工程构建与运行预览日志环形缓冲区。
 *
 * 专职收集 [GameScaffoldBridge] 构建/导出输出与嵌入式 Web 预览控制台日志，
 * 供 AI 工具 (`get_game_runtime_logs`) 分级检索与排障自愈。
 */
object GameRuntimeLogBuffer {

    const val SOURCE_BUILD = "BUILD"
    const val SOURCE_PREVIEW = "PREVIEW"
    const val SOURCE_SYSTEM = "SYSTEM"

    const val LEVEL_INFO = "INFO"
    const val LEVEL_WARN = "WARN"
    const val LEVEL_ERROR = "ERROR"

    private const val MAX_CAPACITY = 1000

    @Volatile
    private var entries: List<GameRuntimeLogEntry> = emptyList()

    /**
     * 追加一条日志；若未显式传入 [level]，则根据文本内容自动推断级别。
     */
    fun append(
        message: String,
        source: String = SOURCE_SYSTEM,
        level: String? = null,
        projectPath: String = ""
    ) {
        val trimmed = message.trim()
        if (trimmed.isEmpty()) return
        val resolvedLevel = level?.uppercase()?.takeIf { it in setOf(LEVEL_INFO, LEVEL_WARN, LEVEL_ERROR) }
            ?: inferLevel(trimmed)
        val normalizedSource = source.uppercase().ifBlank { SOURCE_SYSTEM }
        val entry = GameRuntimeLogEntry(
            timestampMs = getCurrentTimeMillis(),
            level = resolvedLevel,
            source = normalizedSource,
            message = trimmed,
            projectPath = projectPath.replace('\\', '/')
        )
        val updated = (entries + entry)
        entries = if (updated.size > MAX_CAPACITY) {
            updated.takeLast(MAX_CAPACITY)
        } else {
            updated
        }
    }

    /**
     * 按级别、来源、关键词与条数上限查询最新日志（按时间正序返回）。
     */
    fun query(
        level: String = "ALL",
        source: String = "ALL",
        keyword: String = "",
        limit: Int = 100
    ): List<GameRuntimeLogEntry> {
        val normalizedLevel = level.trim().uppercase()
        val normalizedSource = source.trim().uppercase()
        val normalizedKeyword = keyword.trim().lowercase()
        val safeLimit = limit.coerceIn(1, 300)

        return entries
            .asSequence()
            .filter { entry ->
                (normalizedLevel.isEmpty() || normalizedLevel == "ALL" || entry.level == normalizedLevel) &&
                    (normalizedSource.isEmpty() || normalizedSource == "ALL" || entry.source == normalizedSource) &&
                    (normalizedKeyword.isEmpty() || entry.message.lowercase().contains(normalizedKeyword))
            }
            .toList()
            .takeLast(safeLimit)
    }

    /**
     * 清空缓冲区（主要用于测试或重置会话日志）。
     */
    fun clear() {
        entries = emptyList()
    }

    private fun inferLevel(message: String): String {
        val lower = message.lowercase()
        return when {
            lower.contains("error") ||
                lower.contains("exception") ||
                lower.contains("failed") ||
                lower.contains("失败") ||
                lower.contains("错误") ||
                lower.contains("异常") ||
                lower.contains("ts2") ||
                lower.contains("uncaught") -> LEVEL_ERROR

            lower.contains("warn") ||
                lower.contains("warning") ||
                lower.contains("警告") ||
                lower.contains("deprecated") -> LEVEL_WARN

            else -> LEVEL_INFO
        }
    }
}
