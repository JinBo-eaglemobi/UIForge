package com.uiforge.ui.feature.gameproject.preview

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 游戏 HTML 预览面板（平台抽象）。
 * 桌面端 (JVM) 使用嵌入式 Chromium (jcefmaven) 渲染 build 目录中的 HTML 页面；
 * 其余平台暂以占位提示实现（待适配，遵循桌面版优先规范）。
 *
 * @param htmlPath 当前要加载的 HTML 文件绝对路径；null 表示未选择页面
 * @param debugMode 调试模式开关：开启后注入 laya.debugtool.js 并建立调试桥
 * @param inspectTarget 当前要查询属性的调试节点 ID（值变化时触发一次属性查询）
 * @param onDebugMessage 调试桥消息回调（JSON 原文，common 层解析为 DebugBridgeMessage）
 * @param onUrlComputed 完整预览 URL 计算完成回调
 * @param directUrl 直接加载的完整预览 URL（非空时跳过 local htmlPath 与 gameConfig 参数重组，直接交由内置浏览器加载）
 * @param isVisible 是否可见
 * @param audioVolume 预览音频音量（0.0 ~ 1.0），默认为 1.0
 * @param audioMuted 预览音频是否静音，默认为 false
 * @param modifier 布局修饰符
 */
@Composable
expect fun GameHtmlPreview(
    htmlPath: String?,
    debugMode: Boolean = false,
    inspectTarget: String? = null,
    onDebugMessage: (String) -> Unit = {},
    reloadTrigger: Int = 0,
    devToolsTrigger: Int = 0,
    isDemoSelected: Boolean = true,
    isDebugSelected: Boolean = true,
    selectedGame: String = "",
    onUrlComputed: (String) -> Unit = {},
    directUrl: String? = null,
    isVisible: Boolean = true,
    audioVolume: Float = 1f,
    audioMuted: Boolean = false,
    modifier: Modifier = Modifier
)
