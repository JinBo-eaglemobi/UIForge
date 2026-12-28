package com.uiforge.ui.uistudio.dialog.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.cardBackground
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 导出配置弹窗中的图集打包设置区块组件 (AtlasExportConfigSection)。
 *
 * 严格对齐 FairyGUI 纹理集发布设置面板排版并融入项目工业深灰风，参数区始终直接可见：
 * 1. 紧凑标题行（图集图标与说明）与分割线；
 * 2. 参数设置区：
 *    - 行 1（最大尺寸）：标签「最大尺寸」 + Chip 按钮组 (256px/512px/1024px/2048px/4096px/8192px) + Checkbox「超出后自动分页」
 *    - 行 2（尺寸选项）：标签「尺寸选项」 + Chip 切换组（不限制 / POT）
 *    - 行 3（其它选项）：标签「其它选项」 + Checkbox「裁剪图片边缘空白」/「正方形」/「允许旋转」
 *    - 行 4（切片间距）：标签「切片间距」 + Chip 按钮组 (0px/2px/4px)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AtlasExportConfigSection(
    atlasMaxSize: Int,
    onAtlasMaxSizeChange: (Int) -> Unit,
    atlasPadding: Int,
    onAtlasPaddingChange: (Int) -> Unit,
    atlasPowerOfTwo: Boolean,
    onAtlasPowerOfTwoChange: (Boolean) -> Unit,
    atlasAutoPage: Boolean,
    onAtlasAutoPageChange: (Boolean) -> Unit,
    atlasForceSquare: Boolean,
    onAtlasForceSquareChange: (Boolean) -> Unit,
    atlasAllowRotation: Boolean,
    onAtlasAllowRotationChange: (Boolean) -> Unit,
    atlasTrimTransparent: Boolean,
    onAtlasTrimTransparentChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val theme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val cardShape = RoundedCornerShape(spacing.small)
    val chipShape = RoundedCornerShape(spacing.extraSmall)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(theme.cardBackground)
            .border(1.dp, theme.outlineVariant.copy(alpha = 0.35f), cardShape)
            .padding(spacing.medium),
        verticalArrangement = Arrangement.spacedBy(spacing.small)
    ) {
        // 紧凑标题行
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.small)
        ) {
            Icon(
                imageVector = Icons.Default.GridView,
                contentDescription = null,
                tint = theme.onSurface,
                modifier = Modifier.size(spacing.iconStandardSize)
            )
            Column(verticalArrangement = Arrangement.spacedBy(spacing.inspectorFieldPaddingVertical)) {
                Text(
                    text = stringResource(Res.string.export_atlas_toggle_label),
                    style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = theme.onSurface
                )
                Text(
                    text = stringResource(Res.string.export_atlas_toggle_desc),
                    style = typography.bodySmall,
                    color = theme.onSurfaceVariant
                )
            }
        }

        HorizontalDivider(color = theme.outlineVariant.copy(alpha = 0.25f))

        // 行 1（最大尺寸）：标签「最大尺寸」 + Chip 按钮组 (256px/512px/1024px/2048px/4096px/8192px) + Checkbox「超出后自动分页」
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.medium)
        ) {
            Text(
                text = stringResource(Res.string.export_atlas_max_size_label),
                style = typography.labelMedium,
                color = theme.onSurfaceVariant,
                modifier = Modifier.width(spacing.inspectorLabelWidth)
            )
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(spacing.inspectorControlGap),
                verticalArrangement = Arrangement.spacedBy(spacing.inspectorControlGap)
            ) {
                listOf(256, 512, 1024, 2048, 4096, 8192).forEach { sizeOption ->
                    val selected = atlasMaxSize == sizeOption
                    Box(
                        modifier = Modifier
                            .heightIn(min = spacing.inspectorChipHeight)
                            .clip(chipShape)
                            .background(if (selected) theme.selectedBackground else theme.surfaceVariant.copy(alpha = 0.4f))
                            .border(
                                width = 1.dp,
                                color = if (selected) theme.selectedBorder else theme.outlineVariant.copy(alpha = 0.3f),
                                shape = chipShape
                            )
                            .clickable { onAtlasMaxSizeChange(sizeOption) }
                            .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${sizeOption}px",
                            style = typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (selected) theme.onSurface else theme.onSurfaceVariant
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                modifier = Modifier
                    .clickable { onAtlasAutoPageChange(!atlasAutoPage) }
                    .padding(vertical = spacing.extraSmall)
            ) {
                Checkbox(
                    checked = atlasAutoPage,
                    onCheckedChange = { onAtlasAutoPageChange(it) }
                )
                Text(
                    text = stringResource(Res.string.export_atlas_auto_page_label),
                    style = typography.bodySmall,
                    color = theme.onSurface
                )
            }
        }

        // 行 2（尺寸选项）：标签「尺寸选项」 + Chip 切换组（不限制 / POT）
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.medium)
        ) {
            Text(
                text = stringResource(Res.string.export_atlas_size_option_label),
                style = typography.labelMedium,
                color = theme.onSurfaceVariant,
                modifier = Modifier.width(spacing.inspectorLabelWidth)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.inspectorControlGap),
                verticalArrangement = Arrangement.spacedBy(spacing.inspectorControlGap)
            ) {
                listOf(
                    false to stringResource(Res.string.export_atlas_size_option_unlimited),
                    true to stringResource(Res.string.export_atlas_size_option_pot)
                ).forEach { (potValue, label) ->
                    val selected = atlasPowerOfTwo == potValue
                    Box(
                        modifier = Modifier
                            .heightIn(min = spacing.inspectorChipHeight)
                            .clip(chipShape)
                            .background(if (selected) theme.selectedBackground else theme.surfaceVariant.copy(alpha = 0.4f))
                            .border(
                                width = 1.dp,
                                color = if (selected) theme.selectedBorder else theme.outlineVariant.copy(alpha = 0.3f),
                                shape = chipShape
                            )
                            .clickable { onAtlasPowerOfTwoChange(potValue) }
                            .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (selected) theme.onSurface else theme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 行 3（其它选项）：标签「其它选项」 + Checkbox「裁剪图片边缘空白」/「正方形」/「允许旋转」
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.medium)
        ) {
            Text(
                text = stringResource(Res.string.export_atlas_other_options_label),
                style = typography.labelMedium,
                color = theme.onSurfaceVariant,
                modifier = Modifier.width(spacing.inspectorLabelWidth)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.medium),
                verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                    modifier = Modifier
                        .clickable { onAtlasTrimTransparentChange(!atlasTrimTransparent) }
                        .padding(vertical = spacing.extraSmall)
                ) {
                    Checkbox(
                        checked = atlasTrimTransparent,
                        onCheckedChange = { onAtlasTrimTransparentChange(it) }
                    )
                    Text(
                        text = stringResource(Res.string.export_atlas_trim_blank_label),
                        style = typography.bodySmall,
                        color = theme.onSurface
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                    modifier = Modifier
                        .clickable { onAtlasForceSquareChange(!atlasForceSquare) }
                        .padding(vertical = spacing.extraSmall)
                ) {
                    Checkbox(
                        checked = atlasForceSquare,
                        onCheckedChange = { onAtlasForceSquareChange(it) }
                    )
                    Text(
                        text = stringResource(Res.string.export_atlas_square_label),
                        style = typography.bodySmall,
                        color = theme.onSurface
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                    modifier = Modifier
                        .clickable { onAtlasAllowRotationChange(!atlasAllowRotation) }
                        .padding(vertical = spacing.extraSmall)
                ) {
                    Checkbox(
                        checked = atlasAllowRotation,
                        onCheckedChange = { onAtlasAllowRotationChange(it) }
                    )
                    Text(
                        text = stringResource(Res.string.export_atlas_allow_rotation_label),
                        style = typography.bodySmall,
                        color = theme.onSurface
                    )
                }
            }
        }

        // 行 4（切片间距）：标签「切片间距」 + Chip 按钮组 (0px/2px/4px)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.medium)
        ) {
            Text(
                text = stringResource(Res.string.export_atlas_padding_label),
                style = typography.labelMedium,
                color = theme.onSurfaceVariant,
                modifier = Modifier.width(spacing.inspectorLabelWidth)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.inspectorControlGap),
                verticalArrangement = Arrangement.spacedBy(spacing.inspectorControlGap)
            ) {
                listOf(0, 2, 4).forEach { padOption ->
                    val selected = atlasPadding == padOption
                    Box(
                        modifier = Modifier
                            .heightIn(min = spacing.inspectorChipHeight)
                            .clip(chipShape)
                            .background(if (selected) theme.selectedBackground else theme.surfaceVariant.copy(alpha = 0.4f))
                            .border(
                                width = 1.dp,
                                color = if (selected) theme.selectedBorder else theme.outlineVariant.copy(alpha = 0.3f),
                                shape = chipShape
                            )
                            .clickable { onAtlasPaddingChange(padOption) }
                            .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${padOption}px",
                            style = typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (selected) theme.onSurface else theme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
