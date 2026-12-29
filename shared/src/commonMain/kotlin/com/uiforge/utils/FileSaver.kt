package com.uiforge.utils

import androidx.compose.runtime.Composable

/**
 * 跨平台文件保存选择器启动函数。
 * 桌面端 JVM 基于 FileKit 原生系统级保存对话框驱动，其余暂不支持平台返回空操作回调。
 *
 * @param title 对话框标题
 * @param suggestedName 默认建议保存文件名（不含扩展名）
 * @param extension 默认文件扩展名（例如 "zip"）
 * @param initialPath 初始目录或文件路径（可选）
 * @param onResult 保存结果回调，返回用户保存落盘的绝对路径（取消或不支持时返回 null）
 */
@Composable
expect fun rememberFileSaver(
    title: String = "保存文件",
    suggestedName: String = "project",
    extension: String = "zip",
    initialPath: String? = null,
    onResult: (String?) -> Unit
): () -> Unit
