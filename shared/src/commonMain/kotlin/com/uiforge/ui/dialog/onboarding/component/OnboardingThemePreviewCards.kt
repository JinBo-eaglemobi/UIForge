package com.uiforge.ui.dialog.onboarding.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.model.app.ThemeMode
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder

/**
 * 首次引导向导：主题外观图案预览选择卡片组。
 *
 * 横向排列展示系统跟随、浅色明亮与深色暗夜三种外观缩略图，提供直观的拟真窗口图景选择。
 */
@Composable
fun OnboardingThemePreviewCards(
    selectedMode: ThemeMode,
    systemLabel: String,
    lightLabel: String,
    darkLabel: String,
    onSelectMode: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current

    val themeOptions = listOf(
        Triple(ThemeMode.SYSTEM, systemLabel, Icons.Default.BrightnessAuto),
        Triple(ThemeMode.LIGHT, lightLabel, Icons.Default.LightMode),
        Triple(ThemeMode.DARK, darkLabel, Icons.Default.DarkMode)
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.small)
    ) {
        themeOptions.forEach { (mode, label, icon) ->
            val isSelected = selectedMode == mode
            val cardColor = if (isSelected) {
                MaterialTheme.colorScheme.selectedBackground
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
            val cardBorder = if (isSelected) {
                BorderStroke(1.5.dp, MaterialTheme.colorScheme.selectedBorder)
            } else {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }

            Surface(
                onClick = { onSelectMode(mode) },
                modifier = Modifier
                    .weight(1f)
                    .pointerHoverIcon(PointerIcon.Hand),
                shape = AppShapes.medium,
                color = cardColor,
                border = cardBorder
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.small),
                    verticalArrangement = Arrangement.spacedBy(spacing.small),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // 卡片上半部分：模拟窗口缩略图案（高约 64.dp）
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clip(AppShapes.small)
                    ) {
                        when (mode) {
                            ThemeMode.LIGHT -> {
                                // LIGHT 浅色图案：浅色画布 + 顶部浅灰条 + 左侧窄边栏 + 右侧内容区两个白色小块与一个蓝色高亮块
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0xFFF5F7FA))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(10.dp)
                                            .background(Color(0xFFE2E8F0))
                                    )
                                    Row(modifier = Modifier.fillMaxSize()) {
                                        Box(
                                            modifier = Modifier
                                                .width(18.dp)
                                                .fillMaxHeight()
                                                .background(Color(0xFFFFFFFF))
                                        )
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .padding(horizontal = 4.dp, vertical = 5.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.85f)
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(Color(0xFFFFFFFF))
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.55f)
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(Color(0xFF3B82F6))
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.70f)
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(Color(0xFFFFFFFF))
                                            )
                                        }
                                    }
                                }
                            }

                            ThemeMode.DARK -> {
                                // DARK 深色图案：深色画布 + 顶部深灰条 + 左侧暗色边栏 + 右侧内容区两个深灰小块与一个蓝色高亮块
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0xFF141820))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(10.dp)
                                            .background(Color(0xFF1E2430))
                                    )
                                    Row(modifier = Modifier.fillMaxSize()) {
                                        Box(
                                            modifier = Modifier
                                                .width(18.dp)
                                                .fillMaxHeight()
                                                .background(Color(0xFF191F29))
                                        )
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .padding(horizontal = 4.dp, vertical = 5.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.85f)
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(Color(0xFF232A38))
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.55f)
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(Color(0xFF60A5FA))
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.70f)
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(Color(0xFF232A38))
                                            )
                                        }
                                    }
                                }
                            }

                            ThemeMode.SYSTEM -> {
                                // SYSTEM 跟随系统图案：左右对半拼接（左半边浅色画布+浅色块，右半边深色画布+深色块）
                                Row(modifier = Modifier.fillMaxSize()) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .background(Color(0xFFF5F7FA))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(10.dp)
                                                .background(Color(0xFFE2E8F0))
                                        )
                                        Row(modifier = Modifier.fillMaxSize()) {
                                            Box(
                                                modifier = Modifier
                                                    .width(9.dp)
                                                    .fillMaxHeight()
                                                    .background(Color(0xFFFFFFFF))
                                            )
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                                    .padding(horizontal = 3.dp, vertical = 5.dp),
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(0.85f)
                                                        .height(6.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(Color(0xFFFFFFFF))
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(0.55f)
                                                        .height(6.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(Color(0xFF3B82F6))
                                                )
                                            }
                                        }
                                    }

                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .background(Color(0xFF141820))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(10.dp)
                                                .background(Color(0xFF1E2430))
                                        )
                                        Row(modifier = Modifier.fillMaxSize()) {
                                            Box(
                                                modifier = Modifier
                                                    .width(9.dp)
                                                    .fillMaxHeight()
                                                    .background(Color(0xFF191F29))
                                            )
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                                    .padding(horizontal = 3.dp, vertical = 5.dp),
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(0.85f)
                                                        .height(6.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(Color(0xFF232A38))
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(0.55f)
                                                        .height(6.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(Color(0xFF60A5FA))
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 选中态右上角叠加角标
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .background(MaterialTheme.colorScheme.surface, CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    // 卡片下半部分：展示主题图标与名称标签
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
