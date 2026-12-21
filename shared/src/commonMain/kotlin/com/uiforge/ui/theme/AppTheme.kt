package com.uiforge.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uiforge.model.app.ThemeMode
import com.uiforge.model.app.LayoutMode
import com.uiforge.utils.RetryingClipboard

/**
 * 全局平台物理真实密度备份。
 * 用于在嵌入 AWT/Swing 原生组件（如 JCEF 浏览器）时恢复 100% 的物理坐标系，
 * 避免因全局紧凑密度（0.7）导致 SwingPanel 计算 Px 位置发生偏离与越界。
 */
val LocalPlatformDensity = staticCompositionLocalOf { Density(1f) }

/**
 * 全局紧凑模式标志。
 * 供组件感知当前是否处于桌面紧凑视图，以便进行自适应尺寸与微调。
 */
val LocalIsCompact = staticCompositionLocalOf { false }

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    // 桌面工业流线标准：将 extraLarge 统一收敛为 8dp 几何微圆角，防止原生按钮变成 100dp 椭圆大胶囊
    extraLarge = RoundedCornerShape(8.dp)
)

private val DefaultTypography = Typography()

// 高密度排版 (用于 PC 端或紧凑视图)
private val CompactTypography = Typography(
    displayLarge = DefaultTypography.displayLarge.copy(fontSize = 40.sp, lineHeight = 48.sp),
    displayMedium = DefaultTypography.displayMedium.copy(fontSize = 32.sp, lineHeight = 40.sp),
    displaySmall = DefaultTypography.displaySmall.copy(fontSize = 28.sp, lineHeight = 36.sp),
    headlineLarge = DefaultTypography.headlineLarge.copy(fontSize = 24.sp, lineHeight = 32.sp),
    headlineMedium = DefaultTypography.headlineMedium.copy(fontSize = 20.sp, lineHeight = 28.sp),
    headlineSmall = DefaultTypography.headlineSmall.copy(fontSize = 18.sp, lineHeight = 24.sp),
    titleLarge = DefaultTypography.titleLarge.copy(fontSize = 16.sp, lineHeight = 22.sp),
    titleMedium = DefaultTypography.titleMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
    titleSmall = DefaultTypography.titleSmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
    bodyLarge = DefaultTypography.bodyLarge.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodyMedium = DefaultTypography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp),
    bodySmall = DefaultTypography.bodySmall.copy(fontSize = 11.sp, lineHeight = 16.sp),
    labelLarge = DefaultTypography.labelLarge.copy(fontSize = 12.sp, lineHeight = 16.sp),
    labelMedium = DefaultTypography.labelMedium.copy(fontSize = 11.sp, lineHeight = 14.sp),
    labelSmall = DefaultTypography.labelSmall.copy(fontSize = 10.sp, lineHeight = 14.sp)
)

/**
 * 为当前 Typography 的所有字阶统一切换指定字体家族
 */
fun Typography.withFontFamily(fontFamily: FontFamily): Typography {
    return this.copy(
        displayLarge = displayLarge.copy(fontFamily = fontFamily),
        displayMedium = displayMedium.copy(fontFamily = fontFamily),
        displaySmall = displaySmall.copy(fontFamily = fontFamily),
        headlineLarge = headlineLarge.copy(fontFamily = fontFamily),
        headlineMedium = headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = headlineSmall.copy(fontFamily = fontFamily),
        titleLarge = titleLarge.copy(fontFamily = fontFamily),
        titleMedium = titleMedium.copy(fontFamily = fontFamily),
        titleSmall = titleSmall.copy(fontFamily = fontFamily),
        bodyLarge = bodyLarge.copy(fontFamily = fontFamily),
        bodyMedium = bodyMedium.copy(fontFamily = fontFamily),
        bodySmall = bodySmall.copy(fontFamily = fontFamily),
        labelLarge = labelLarge.copy(fontFamily = fontFamily),
        labelMedium = labelMedium.copy(fontFamily = fontFamily),
        labelSmall = labelSmall.copy(fontFamily = fontFamily)
    )
}

/**
 * 紧凑模式全局缩放系数：所有以 dp 定义尺寸的组件（菜单项、输入框、按钮及各类内边距）的视觉缩放比例。
 * 取值 0.7 由项目此前手动适配的经验值反推而来（菜单项 48dp→32dp、输入框 56dp→36dp）。
 * 如需调整整体紧凑程度，仅需修改此一处常量即可全局生效。
 */
private const val COMPACT_DENSITY_SCALE = 0.7f

/**
 * UI Forge 专属桌面工业流深色调色盘 (Unity 3D / Figma 科技蓝与深炭黑工业美学)。
 *
 * 严格覆盖 Compose Material 3 官方 ColorScheme 规范全量 48 个色彩字段，杜绝任何官方缺省色彩泄漏：
 * 1. 核心科技蓝 (Primary)：采用 Figma/Unity 标志性纯正科技蓝 0xFF0D99FF 与纯白 onPrimary，形成经典高对比度桌面工程交互；
 * 2. 次级中性灰 (Secondary)：采用中性深炭灰 0xFF262C36 与冷灰文字，专职用于微胶囊标签与选择控件；
 * 3. 表面与 5 阶动态容器：覆盖 surfaceContainerLowest (0xFF0E1013) 至 surfaceContainerHighest (0xFF262A33)，杜绝大色块；
 * 4. 环境光彻底中性化：surfaceTint 锁定为 0xFF16181D，坚决阻断官方环境光往全屏表面掺粉掺蓝；
 * 5. 警示暗红 (Error)：采用纯正内敛工业暗红 0xFFEF5350，彻底废止 Material 3 默认出厂的肉粉色 (0xFFF2B8B5)。
 */
val IndustrialDarkColorScheme = darkColorScheme(
    primary = Color(0xFF0D99FF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF262A33),
    onPrimaryContainer = Color(0xFFECEFF4),
    inversePrimary = Color(0xFF4A9EFF),

    secondary = Color(0xFF4C5566),
    onSecondary = Color(0xFFECEFF4),
    secondaryContainer = Color(0xFF20232A),
    onSecondaryContainer = Color(0xFF9AA2B1),

    tertiary = Color(0xFF8A93A6),
    onTertiary = Color(0xFF0E1013),
    tertiaryContainer = Color(0xFF1B1E24),
    onTertiaryContainer = Color(0xFFECEFF4),

    background = Color(0xFF0E1013),
    onBackground = Color(0xFFECEFF4),

    surface = Color(0xFF16181D),
    onSurface = Color(0xFFECEFF4),
    surfaceVariant = Color(0xFF20232A),
    onSurfaceVariant = Color(0xFF9AA2B1),
    surfaceTint = Color(0xFF16181D),
    inverseSurface = Color(0xFFECEFF4),
    inverseOnSurface = Color(0xFF16181D),

    surfaceBright = Color(0xFF262A33),
    surfaceDim = Color(0xFF111317),
    surfaceContainerLowest = Color(0xFF0E1013),
    surfaceContainerLow = Color(0xFF14161B),
    surfaceContainer = Color(0xFF1B1E24),
    surfaceContainerHigh = Color(0xFF22262E),
    surfaceContainerHighest = Color(0xFF262A33),

    outline = Color(0xFF4A5060),
    outlineVariant = Color(0xFF2B2F3A),
    scrim = Color(0xFF000000),

    error = Color(0xFFEF5350),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF381A1C),
    onErrorContainer = Color(0xFFFFCDD2)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTheme(
    themeMode: ThemeMode,
    layoutMode: LayoutMode = LayoutMode.AUTO,
    customTypography: Typography? = null,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    val colors = if (useDarkTheme) {
        IndustrialDarkColorScheme
    } else {
        lightColorScheme()
    }

    val actualLayoutMode = if (layoutMode == LayoutMode.AUTO) getSystemDefaultLayoutMode() else layoutMode
    val isCompact = actualLayoutMode == LayoutMode.COMPACT

    // 提取外部注入的自定义字体（如 JS 端加载的 WOFF2 字体）
    val customFontFamily = customTypography?.bodyMedium?.fontFamily

    // 精确融合：确保紧凑排版字号/行高 与 自定义字体 能够同时生效
    val currentTypography = when {
        customFontFamily != null && isCompact -> CompactTypography.withFontFamily(customFontFamily)
        customFontFamily != null -> DefaultTypography.withFontFamily(customFontFamily)
        isCompact -> CompactTypography
        else -> DefaultTypography
    }

    // 在高密度/PC模式下，禁用M3默认的48dp最小触摸目标限制，并使用紧凑间距
    val currentSpacing = if (isCompact) CompactSpacing else DefaultSpacing

    // ===== 全局紧凑样式定型点（唯一配置处，业务层无需再做任何布局模式判断） =====
    // 通过重映射 LocalDensity 实现"启动时一次配置，全局生效"：
    // 1. density × COMPACT_DENSITY_SCALE：所有以 dp 定义尺寸的 M3 组件（菜单项、输入框、
    //    按钮及各类内边距/间距）视觉上整体等比缩小，无需逐组件手动设值；
    // 2. fontScale ÷ COMPACT_DENSITY_SCALE：精确补偿文字的 sp 像素换算，保证文字视觉大小
    //    不变，字号层级仍完全由上方 currentTypography（CompactTypography）独立管理；
    // 3. 位图资源按固有像素显示、不走 dp，不受此配置影响（画布等场景如需精确控制请单独处理）。
    val baseDensity = LocalDensity.current
    val uiDensity = if (isCompact) {
        Density(
            density = baseDensity.density * COMPACT_DENSITY_SCALE,
            fontScale = baseDensity.fontScale / COMPACT_DENSITY_SCALE
        )
    } else {
        baseDensity
    }

    CompositionLocalProvider(
        LocalDensity provides uiDensity,
        LocalPlatformDensity provides baseDensity, // ★ 备份系统的物理真实密度，供 SwingPanel 等原生嵌入组件隔离使用
        LocalIsCompact provides isCompact,
        LocalMinimumInteractiveComponentSize provides if (isCompact) 0.dp else 48.dp,
        LocalAppSpacing provides currentSpacing,
        // 带重试兜底的剪贴板：统一容忍 Windows 剪贴板瞬锁异常，
        // 覆盖所有粘贴入口（键盘 Ctrl+V / 右键菜单 / 系统剪贴板历史）的读取路径
        LocalClipboard provides RetryingClipboard(LocalClipboard.current)
    ) {
        MaterialTheme(
            colorScheme = colors,
            shapes = AppShapes,
            typography = currentTypography
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val responsiveSpacing = currentSpacing.copy(
                    viewportWidth = maxWidth,
                    viewportHeight = maxHeight
                )
                CompositionLocalProvider(
                    LocalAppSpacing provides responsiveSpacing
                ) {
                    content()
                }
            }
        }
    }
}
