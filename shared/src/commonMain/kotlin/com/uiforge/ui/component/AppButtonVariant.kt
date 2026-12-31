package com.uiforge.ui.component

import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.uiforge.ui.theme.destructiveContent
import com.uiforge.ui.theme.primaryButtonBackground
import com.uiforge.ui.theme.primaryButtonContent

/**
 * 全局统一标准操作按钮视觉形态变体枚举 (AppButtonVariant)。
 *
 * 覆盖工业流线设计系统的所有交互层级：
 * - [PRIMARY]：主操作，基于 `onSurface` 透明叠加的自适应底色与同源细描边，自动与所在背景呼应；
 * - [TONAL]：次操作，低饱和微底板 + 极细内边框；
 * - [OUTLINED]：线框次操作，常态透明背景 + 1dp 中性深炭灰线框；
 * - [GHOST]：幽灵/轻量操作，常态透明无边框，悬停微高亮（替代原生 TextButton）；
 * - [DESTRUCTIVE_OUTLINED]：破坏性内敛线框操作（如清除配置），常态中性细边框与柔和暗红文本；
 * - [DESTRUCTIVE]：破坏性核心操作（如永久删除），纯正工业暗红实心背景。
 */
enum class AppButtonVariant {
    /** 核心主操作（背景自适应低饱和同源主操作） */
    PRIMARY,

    /** 次级辅助操作（微底板） */
    TONAL,

    /** 线框次操作（中性描边） */
    OUTLINED,

    /** 幽灵文本操作（常态透明） */
    GHOST,

    /** 破坏性线框操作（中性灰框 + 柔和暗红字） */
    DESTRUCTIVE_OUTLINED,

    /** 破坏性主操作（实心暗红） */
    DESTRUCTIVE
}

/**
 * 根据视觉变体动态解析 Compose ButtonColors (100% 消费 ColorScheme 及其扩展)
 */
@Composable
fun resolveButtonColors(
    variant: AppButtonVariant,
    customColor: Color? = null,
    enabled: Boolean = true
): ButtonColors {
    val theme = MaterialTheme.colorScheme

    return when (variant) {
        AppButtonVariant.PRIMARY -> {
            val bg = customColor ?: theme.primaryButtonBackground
            val fg = when {
                customColor == null -> theme.primaryButtonContent
                customColor == theme.primary -> theme.onPrimary
                bg.luminance() > 0.55f -> Color.Black
                else -> theme.onPrimary
            }
            ButtonDefaults.buttonColors(
                containerColor = bg,
                contentColor = fg,
                disabledContainerColor = bg.copy(alpha = 0.35f),
                disabledContentColor = fg.copy(alpha = 0.5f)
            )
        }
        AppButtonVariant.TONAL -> {
            ButtonDefaults.buttonColors(
                containerColor = theme.surfaceContainerHighest.copy(alpha = 0.65f),
                contentColor = theme.onSurface,
                disabledContainerColor = theme.surfaceContainerHighest.copy(alpha = 0.25f),
                disabledContentColor = theme.onSurface.copy(alpha = 0.38f)
            )
        }
        AppButtonVariant.OUTLINED -> {
            ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = customColor ?: theme.onSurface,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = theme.onSurface.copy(alpha = 0.38f)
            )
        }
        AppButtonVariant.GHOST -> {
            ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = customColor ?: theme.onSurfaceVariant,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = theme.onSurfaceVariant.copy(alpha = 0.38f)
            )
        }
        AppButtonVariant.DESTRUCTIVE_OUTLINED -> {
            // Unity 3D / Figma 破坏性操作内敛准则：文字使用 ColorScheme.destructiveContent，常态透明
            ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = theme.destructiveContent,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = theme.destructiveContent.copy(alpha = 0.38f)
            )
        }
        AppButtonVariant.DESTRUCTIVE -> {
            ButtonDefaults.buttonColors(
                containerColor = theme.error,
                contentColor = theme.onError,
                disabledContainerColor = theme.error.copy(alpha = 0.35f),
                disabledContentColor = theme.onError.copy(alpha = 0.5f)
            )
        }
    }
}
