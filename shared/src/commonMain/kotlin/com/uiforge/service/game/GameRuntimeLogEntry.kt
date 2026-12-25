package com.uiforge.service.game

import kotlinx.serialization.Serializable

/**
 * 游戏工程构建与预览运行日志条目。
 */
@Serializable
data class GameRuntimeLogEntry(
    val timestampMs: Long,
    val level: String,
    val source: String,
    val message: String,
    val projectPath: String = ""
)
