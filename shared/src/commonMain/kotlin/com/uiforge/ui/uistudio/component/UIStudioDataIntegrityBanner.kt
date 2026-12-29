package com.uiforge.ui.uistudio.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.warning
import com.uiforge.ui.theme.warningContainer
import com.uiforge.ui.uistudio.model.UIStudioDataError
import com.uiforge.ui.uistudio.model.UIStudioDataErrorType
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.uistudio_integrity_fix_now
import uiforge.composeapp.generated.resources.uistudio_integrity_ignore_type
import uiforge.composeapp.generated.resources.uistudio_integrity_resize_fix

/**
 * 判断诊断类型是否属于 WARNING 级别；其余类型统一归为 ERROR 级别（红色最高优先级）。
 */
private fun isWarningErrorType(errorType: UIStudioDataErrorType): Boolean =
    errorType == UIStudioDataErrorType.LAYOUT_SCHEMA_WARNING ||
        errorType == UIStudioDataErrorType.IMAGE_OVERSIZED_WARNING ||
        errorType == UIStudioDataErrorType.UNUSED_ASSET_WARNING ||
        errorType == UIStudioDataErrorType.DUPLICATE_ASSET_NAME_WARNING

/**
 * UI Studio 画布顶部常驻的数据健康与完整性诊断横幅。
 * 依据诊断严重级别动态配色（红色 ERROR 最高，黄色 WARNING 次之）；
 * 错误与警告并存时，标题栏分项展示红/黄图标与计数，明细列表将 ERROR 置顶并为每条记录标注对应级别图标。
 */
@Composable
fun UIStudioDataIntegrityBanner(
    errors: List<UIStudioDataError>,
    onNavigateToPage: (pageId: String) -> Unit,
    onFixRequested: (() -> Unit)? = null,
    onIgnoreErrorType: ((pageId: String, errorType: UIStudioDataErrorType) -> Unit)? = null,
    onResizeOversizedImage: ((pageId: String, blockId: String, assetHash: String?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (errors.isEmpty()) return

    val spacing = LocalAppSpacing.current
    var isExpanded by remember { mutableStateOf(false) }

    val sortedErrors = remember(errors) {
        errors.sortedBy { if (isWarningErrorType(it.errorType)) 1 else 0 }
    }
    val errorCount = remember(sortedErrors) { sortedErrors.count { !isWarningErrorType(it.errorType) } }
    val warningCount = sortedErrors.size - errorCount
    val hasErrors = errorCount > 0
    val hasWarnings = warningCount > 0

    val theme = MaterialTheme.colorScheme
    val surfaceBase = theme.surfaceContainerHigh
    val bannerBg = if (hasErrors) {
        theme.errorContainer.copy(alpha = 0.92f).compositeOver(surfaceBase)
    } else {
        theme.warningContainer.copy(alpha = 0.30f).compositeOver(surfaceBase)
    }
    val bannerBorder = if (hasErrors) {
        theme.error.copy(alpha = 0.65f)
    } else {
        theme.warning.copy(alpha = 0.65f)
    }
    val bannerAccent = if (hasErrors) theme.error else theme.warning
    val bannerTitleColor = if (hasErrors) theme.onErrorContainer else theme.onSurface
    val bannerSubTextColor = if (hasErrors) {
        theme.onErrorContainer.copy(alpha = 0.82f)
    } else {
        theme.onSurfaceVariant
    }

    val scrollState = rememberScrollState()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.medium, vertical = spacing.extraSmall)
            .background(bannerBg, RoundedCornerShape(8.dp))
            .border(1.dp, bannerBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = spacing.medium, vertical = spacing.small)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (hasErrors) Icons.Default.ErrorOutline else Icons.Default.WarningAmber,
                        contentDescription = if (hasErrors) "数据错误" else "数据警告",
                        tint = bannerAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(spacing.small))
                    Text(
                        text = when {
                            hasErrors && hasWarnings -> "数据完整性警示"
                            hasErrors -> "数据完整性错误 (检测到 $errorCount 处错误)"
                            else -> "数据完整性警告 (检测到 $warningCount 处警告)"
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        ),
                        color = bannerTitleColor
                    )
                    if (hasErrors && hasWarnings) {
                        Spacer(modifier = Modifier.width(spacing.small))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(theme.error.copy(alpha = 0.16f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = "错误数量",
                                tint = theme.error,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "$errorCount 错误",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = theme.error
                            )
                        }
                        Spacer(modifier = Modifier.width(spacing.extraSmall))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(theme.warning.copy(alpha = 0.16f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = "警告数量",
                                tint = theme.warning,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "$warningCount 警告",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = theme.warning
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(spacing.medium))
                    if (!isExpanded) {
                        Text(
                            text = sortedErrors.first().message,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = bannerSubTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val hasFixable = sortedErrors.any { it.errorType == UIStudioDataErrorType.INLINE_PAGE_NESTED }
                    if (hasFixable && onFixRequested != null) {
                        Text(
                            text = stringResource(Res.string.uistudio_integrity_fix_now),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = theme.error,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(theme.error.copy(alpha = 0.2f))
                                .clickable { onFixRequested() }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                        Spacer(modifier = Modifier.width(spacing.medium))
                    }

                    Text(
                        text = if (isExpanded) "收起详情" else "展开详情 (${sortedErrors.size})",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = bannerAccent
                    )
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = bannerAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = spacing.small)
                        .heightIn(max = 360.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .padding(end = spacing.small)
                    ) {
                        sortedErrors.forEachIndexed { index, error ->
                            val isWarning = isWarningErrorType(error.errorType)
                            val itemAccent = if (isWarning) theme.warning else theme.error
                            val itemTextColor = if (isWarning) theme.onSurface else theme.onErrorContainer
                            val itemIcon = if (isWarning) Icons.Default.WarningAmber else Icons.Default.ErrorOutline

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = itemIcon,
                                        contentDescription = if (isWarning) "警告" else "错误",
                                        tint = itemAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(spacing.extraSmall))
                                    Text(
                                        text = "${index + 1}. ${error.message}",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 12.sp,
                                            fontWeight = if (!isWarning && hasWarnings) FontWeight.Medium else FontWeight.Normal
                                        ),
                                        color = itemTextColor,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = spacing.small)
                                ) {
                                    if (error.errorType == UIStudioDataErrorType.IMAGE_OVERSIZED_WARNING && error.blockId.isNotBlank() && onResizeOversizedImage != null) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .clickable { onResizeOversizedImage(error.pageId, error.blockId, error.assetHash) }
                                                .padding(end = spacing.small)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.AutoFixHigh,
                                                contentDescription = stringResource(Res.string.uistudio_integrity_resize_fix),
                                                tint = itemAccent,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(modifier = Modifier.width(2.dp))
                                            Text(
                                                text = stringResource(Res.string.uistudio_integrity_resize_fix),
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = itemAccent
                                            )
                                        }
                                    }
                                    if ((error.errorType == UIStudioDataErrorType.IMAGE_OVERSIZED_WARNING ||
                                            error.errorType == UIStudioDataErrorType.UNUSED_ASSET_WARNING ||
                                            error.errorType == UIStudioDataErrorType.DUPLICATE_ASSET_NAME_WARNING) &&
                                        onIgnoreErrorType != null
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .clickable { onIgnoreErrorType(error.pageId, error.errorType) }
                                                .padding(end = spacing.small)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.VisibilityOff,
                                                contentDescription = stringResource(Res.string.uistudio_integrity_ignore_type),
                                                tint = itemAccent,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(modifier = Modifier.width(2.dp))
                                            Text(
                                                text = stringResource(Res.string.uistudio_integrity_ignore_type),
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = itemAccent
                                            )
                                        }
                                    }
                                    val isProjectLevelAudit = error.errorType == UIStudioDataErrorType.UNUSED_ASSET_WARNING ||
                                        error.errorType == UIStudioDataErrorType.DUPLICATE_ASSET_NAME_WARNING
                                    if (!isProjectLevelAudit && error.pageId.isNotBlank()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.clickable { onNavigateToPage(error.pageId) }
                                        ) {
                                            Text(
                                                text = "前往该页面",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = itemAccent
                                            )
                                            Spacer(modifier = Modifier.width(2.dp))
                                            Icon(
                                                imageVector = Icons.Default.OpenInNew,
                                                contentDescription = "前往",
                                                tint = itemAccent,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    VerticalScrollbarAdapter(
                        scrollState = scrollState,
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                    )
                }
            }
        }
    }
}
