package com.uiforge.service.tool.ai.exclusive

import com.uiforge.service.mcp.McpUiActionPipeline

/**
 * 解析当前 AI 工具调用目标游戏工程根目录：
 * 优先取显式参数 [explicitPath]，缺省时回退到当前活跃 UI Studio 工程绑定的 `gameProjectPath`。
 */
internal object GameToolPathResolver {
    fun resolve(explicitPath: String?): String? {
        val candidate = explicitPath?.trim()?.takeIf { it.isNotEmpty() }
        if (candidate != null) return candidate
        val vm = McpUiActionPipeline.getActiveUiStudioViewModel()
        return vm?.state?.project?.gameProjectPath?.trim()?.takeIf { it.isNotEmpty() }
    }
}
