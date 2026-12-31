package com.uiforge.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Compose Material 3 [ColorScheme] 专属工业流线扩展色彩体系 (ColorSchemeExt)。
 *
 * 遵循极简单一 API 入口原则：
 * 业务组件无论访问官方原生色彩角色还是自研扩展语义色彩，统一通过 `MaterialTheme.colorScheme.*` 直接调用。
 */

/**
 * 选中卡片/条目的细腻中性冷灰高光描边
 */
val ColorScheme.selectedBorder: Color
    get() = Color(0xFFECEFF4).copy(alpha = 0.65f)

/**
 * 选中卡片/条目的深炭微提亮底板
 */
val ColorScheme.selectedBackground: Color
    get() = surfaceContainerHighest.copy(alpha = 0.85f)

/**
 * 未选中卡片的平整深炭底板
 */
val ColorScheme.cardBackground: Color
    get() = surfaceContainerHighest.copy(alpha = 0.35f)

/**
 * 破坏性危险操作（如清除配置）的常态中性深炭灰边框（与保存配置完全一致，绝不常态顶着刺眼红框）
 */
val ColorScheme.destructiveBorder: Color
    get() = outlineVariant.copy(alpha = 0.65f)

/**
 * 破坏性危险操作的内敛柔和暗红文字
 */
val ColorScheme.destructiveContent: Color
    get() = error.copy(alpha = 0.9f)

/**
 * 只读完整路径指示条的中性深炭底板
 */
val ColorScheme.pathBannerBackground: Color
    get() = surfaceVariant.copy(alpha = 0.22f)

/**
 * 工业微胶囊标签的深炭灰底板
 */
val ColorScheme.badgeBackground: Color
    get() = surfaceVariant.copy(alpha = 0.6f)

/**
 * 工业微胶囊标签的浅冷灰文字
 */
val ColorScheme.badgeContent: Color
    get() = onSurfaceVariant.copy(alpha = 0.9f)

/**
 * 主操作按钮默认自适应底色（基于 `onSurface` 12% 透明叠加，自动随所在背景明度与色相和谐过渡，不偏色不突兀）
 */
val ColorScheme.primaryButtonBackground: Color
    get() = onSurface.copy(alpha = 0.12f)

/**
 * 主操作按钮默认前景色（与 [primaryButtonBackground] 配对）
 */
val ColorScheme.primaryButtonContent: Color
    get() = onSurface

/**
 * 主操作按钮默认细描边（基于 `onSurface` 18% 透明叠加，与底色同源呼应）
 */
val ColorScheme.primaryButtonBorder: Color
    get() = onSurface.copy(alpha = 0.18f)

/**
 * 桌面无边框窗体聚焦态外边框（基于 `onSurface` 20% 透明叠加，深浅色下均清晰界定窗体与背景软件边界）
 */
val ColorScheme.windowBorderFocused: Color
    get() = onSurface.copy(alpha = 0.20f)

/**
 * 桌面无边框窗体失焦态外边框（基于 `onSurface` 8% 透明叠加，保持弱存在感且不与背景融为一体）
 */
val ColorScheme.windowBorderUnfocused: Color
    get() = onSurface.copy(alpha = 0.08f)

/**
 * 全局统一业务成功/就绪/运行状态绿色 (Success)
 */
val ColorScheme.success: Color
    get() = Color(0xFF10B981)

/**
 * 成功状态微底板
 */
val ColorScheme.successContainer: Color
    get() = Color(0xFF10B981).copy(alpha = 0.15f)

/**
 * 全局统一业务警示/未保存脏数据点/吸附中状态橙色 (Warning)
 */
val ColorScheme.warning: Color
    get() = Color(0xFFF59E0B)

/**
 * 警告状态微底板
 */
val ColorScheme.warningContainer: Color
    get() = Color(0xFFF59E0B).copy(alpha = 0.15f)

/**
 * 全局统一信息蓝色 (Info)
 */
val ColorScheme.info: Color
    get() = primary

/**
 * 信息状态微底板
 */
val ColorScheme.infoContainer: Color
    get() = primaryContainer

/**
 * 画布与预览底板的纯粹深炭黑背景（替代历史硬编码 0xFF0F172A 深海军蓝）
 */
val ColorScheme.canvasBackground: Color
    get() = surfaceContainerLowest

/**
 * UI Studio 默认画板（Artboard）参考底色（与外层深炭黑舞台形成清晰柔和的明度阶梯，便于辨识画板空间大小）
 */
val ColorScheme.artboardBackground: Color
    get() = surfaceContainerHigh

/**
 * UI Studio 画板（Artboard）轮廓描边（保障任意底色下画板边界清晰可见）
 */
val ColorScheme.artboardBorder: Color
    get() = outline.copy(alpha = 0.65f)

/**
 * 画布图元选中与区域框选的中性冷白高光（替代历史电光青 0xFF00E5FF / Color.Cyan）
 */
val ColorScheme.canvasSelection: Color
    get() = Color(0xFFECEFF4)

/**
 * 画布辅助参考线与层级树拖拽插入指示线（琥珀高光，替代 0xFF03A9F4）
 */
val ColorScheme.canvasGuideLine: Color
    get() = warning

/**
 * 代码折叠高亮与语法辅助中性银灰（替代 0xFF61AFEF）
 */
val ColorScheme.codeAccent: Color
    get() = onSurfaceVariant

/**
 * 沙盒图元线框类型色彩映射（统一收拢至主题扩展，避免业务层硬编码 Color）
 */
fun ColorScheme.sandboxFrameColor(nodeType: String): Color = when (nodeType.lowercase()) {
    "panel", "container", "group" -> Color(0xFF38BDF8)
    "button" -> success
    "list" -> Color(0xFFA78BFA)
    else -> outline
}

/**
 * 沙盒 JSON 结构树节点类型色彩映射
 */
fun ColorScheme.sandboxJsonColor(kindName: String): Color = when (kindName.uppercase()) {
    "OBJECT" -> Color(0xFF8B5CF6)
    "ARRAY" -> Color(0xFF06B6D4)
    "STRING" -> success
    "NUMBER" -> warning
    "BOOLEAN" -> Color(0xFF3B82F6)
    else -> onSurfaceVariant
}

/**
 * 沙盒资源丢失警示红（对齐 UI Studio 图元红框规则）
 */
val ColorScheme.sandboxMissingAsset: Color
    get() = Color(0xFFEF4444)

/**
 * 沙盒画布图元选中亮橙边框（对齐 UI Studio 选中规则）
 */
val ColorScheme.sandboxNodeSelected: Color
    get() = Color(0xFFFF9100)

/**
 * 沙盒控制器标签与状态胶囊高亮青色
 */
val ColorScheme.sandboxControllerBadge: Color
    get() = Color(0xFF06B6D4)

/**
 * 沙盒关联关系与外部引用组件紫罗兰强调色
 */
val ColorScheme.sandboxRelationBadge: Color
    get() = Color(0xFFA78BFA)

/**
 * 沙盒程序导出 UIFB 二进制包专属琥珀标识色
 */
val ColorScheme.sandboxBinaryBadge: Color
    get() = Color(0xFFF59E0B)

/**
 * MCP 流量入站指示色（语义绿）
 */
val ColorScheme.inboundBadge: Color
    get() = success

/**
 * MCP 流量出站指示色（中性冷灰）
 */
val ColorScheme.outboundBadge: Color
    get() = tertiary

/**
 * 中性冷银灰品牌指示色（替代蓝色品牌光）
 */
val ColorScheme.brandNeutral: Color
    get() = Color(0xFF9AA2B1)

/**
 * 图片灯箱涂鸦画笔调色板（统一收拢至主题扩展，避免业务层硬编码 Color）
 */
val ColorScheme.lightboxBrushPalette: List<Color>
    get() = listOf(
        Color(0xFFFF1744),
        Color(0xFFFFEA00),
        Color(0xFF00E676),
        Color(0xFF9AA2B1),
        Color(0xFFFFFFFF)
    )

/**
 * 全局统一 Switch 开关配色：开启态采用科技蓝轨道与纯白滑块，关闭态采用深炭灰轨道
 */
@Composable
fun ColorScheme.appSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = onPrimary,
    checkedTrackColor = primary,
    checkedBorderColor = primary,
    uncheckedThumbColor = outline,
    uncheckedTrackColor = surfaceVariant,
    uncheckedBorderColor = outlineVariant
)
