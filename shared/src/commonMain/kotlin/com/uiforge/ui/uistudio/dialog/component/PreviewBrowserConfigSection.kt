package com.uiforge.ui.uistudio.dialog.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.WebAsset
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.model.export.EmbeddedPreviewPresentation
import com.uiforge.model.export.PreviewBrowserMode
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.cardBackground
import com.uiforge.ui.theme.success
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.preview_browser_kernel_missing
import uiforge.composeapp.generated.resources.preview_browser_kernel_ready
import uiforge.composeapp.generated.resources.preview_browser_mode_embedded
import uiforge.composeapp.generated.resources.preview_browser_mode_embedded_desc
import uiforge.composeapp.generated.resources.preview_browser_mode_external
import uiforge.composeapp.generated.resources.preview_browser_mode_external_desc
import uiforge.composeapp.generated.resources.preview_browser_presentation_label
import uiforge.composeapp.generated.resources.preview_browser_presentation_page
import uiforge.composeapp.generated.resources.preview_browser_presentation_page_desc
import uiforge.composeapp.generated.resources.preview_browser_presentation_window
import uiforge.composeapp.generated.resources.preview_browser_presentation_window_desc
import uiforge.composeapp.generated.resources.preview_browser_section_desc
import uiforge.composeapp.generated.resources.preview_browser_section_title

/**
 * 导出/运行预览设置弹窗中的「运行预览浏览器」配置区块。
 * 支持切换外置系统浏览器 / 内置 Chromium 浏览器，并选择内置打开形态（独立窗口 / 页面浮层）。
 */
@Composable
fun PreviewBrowserConfigSection(
    browserMode: PreviewBrowserMode,
    onBrowserModeChange: (PreviewBrowserMode) -> Unit,
    presentation: EmbeddedPreviewPresentation,
    onPresentationChange: (EmbeddedPreviewPresentation) -> Unit,
    isKernelReady: Boolean,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val theme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val cardShape = RoundedCornerShape(spacing.small)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(theme.cardBackground)
            .border(1.dp, theme.outlineVariant.copy(alpha = 0.35f), cardShape)
            .padding(spacing.medium),
        verticalArrangement = Arrangement.spacedBy(spacing.small)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.small)
        ) {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = null,
                tint = theme.onSurface,
                modifier = Modifier.size(spacing.iconStandardSize)
            )
            Column(verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)) {
                Text(
                    text = stringResource(Res.string.preview_browser_section_title),
                    style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = theme.onSurface
                )
                Text(
                    text = stringResource(Res.string.preview_browser_section_desc),
                    style = typography.bodySmall,
                    color = theme.onSurfaceVariant
                )
            }
        }

        // 外置 / 内置 二选一
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.small)
        ) {
            BrowserOptionCard(
                title = stringResource(Res.string.preview_browser_mode_external),
                desc = stringResource(Res.string.preview_browser_mode_external_desc),
                icon = Icons.Default.OpenInBrowser,
                selected = browserMode == PreviewBrowserMode.EXTERNAL,
                onClick = { onBrowserModeChange(PreviewBrowserMode.EXTERNAL) },
                modifier = Modifier.weight(1f)
            )
            BrowserOptionCard(
                title = stringResource(Res.string.preview_browser_mode_embedded),
                desc = stringResource(Res.string.preview_browser_mode_embedded_desc),
                icon = Icons.Default.Language,
                selected = browserMode == PreviewBrowserMode.EMBEDDED,
                onClick = { onBrowserModeChange(PreviewBrowserMode.EMBEDDED) },
                modifier = Modifier.weight(1f)
            )
        }

        // 选中内置浏览器时展开打开形态与内核状态提示
        if (browserMode == PreviewBrowserMode.EMBEDDED) {
            Text(
                text = stringResource(Res.string.preview_browser_presentation_label),
                style = typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = theme.onSurfaceVariant,
                modifier = Modifier.padding(top = spacing.extraSmall)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                BrowserOptionCard(
                    title = stringResource(Res.string.preview_browser_presentation_window),
                    desc = stringResource(Res.string.preview_browser_presentation_window_desc),
                    icon = Icons.Default.DesktopWindows,
                    selected = presentation == EmbeddedPreviewPresentation.WINDOW,
                    onClick = { onPresentationChange(EmbeddedPreviewPresentation.WINDOW) },
                    modifier = Modifier.weight(1f)
                )
                BrowserOptionCard(
                    title = stringResource(Res.string.preview_browser_presentation_page),
                    desc = stringResource(Res.string.preview_browser_presentation_page_desc),
                    icon = Icons.Default.WebAsset,
                    selected = presentation == EmbeddedPreviewPresentation.PAGE,
                    onClick = { onPresentationChange(EmbeddedPreviewPresentation.PAGE) },
                    modifier = Modifier.weight(1f)
                )
            }

            // 内核状态单行提示
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(spacing.extraSmall))
                    .background(
                        if (isKernelReady) theme.success.copy(alpha = 0.08f)
                        else theme.primaryContainer.copy(alpha = 0.35f)
                    )
                    .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Icon(
                    imageVector = if (isKernelReady) Icons.Default.CheckCircle else Icons.Default.CloudDownload,
                    contentDescription = null,
                    tint = if (isKernelReady) theme.success else theme.primary,
                    modifier = Modifier.size(spacing.iconCompactSize)
                )
                Text(
                    text = stringResource(
                        if (isKernelReady) Res.string.preview_browser_kernel_ready
                        else Res.string.preview_browser_kernel_missing
                    ),
                    style = typography.bodySmall,
                    color = if (isKernelReady) theme.onSurface else theme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun BrowserOptionCard(
    title: String,
    desc: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val theme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val shape = RoundedCornerShape(spacing.extraSmall)

    Surface(
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = if (selected) theme.primaryContainer.copy(alpha = 0.35f) else theme.surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) theme.primary else theme.outlineVariant.copy(alpha = 0.4f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.small, vertical = spacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick,
                modifier = Modifier.size(20.dp)
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) theme.primary else theme.onSurfaceVariant,
                modifier = Modifier.size(spacing.iconCompactSize)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = typography.bodySmall.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = if (selected) theme.onSurface else theme.onSurfaceVariant
                )
                Text(
                    text = desc,
                    style = typography.labelSmall,
                    color = theme.onSurfaceVariant
                )
            }
        }
    }
}
