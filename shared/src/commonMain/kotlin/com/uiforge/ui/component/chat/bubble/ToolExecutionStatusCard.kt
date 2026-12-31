package com.uiforge.ui.component.chat.bubble

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Handyman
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.uiforge.model.chat.ChatToolCallRecord
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.success
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.tool_card_view_detail_tip

/**
 * 视觉资产生成类工具名称白名单。
 * 仅此类工具产出的图片，才被认定为新生成的视觉图片资产，并在卡片下方展示「存入素材库/添加到页面」操作栏。
 * 审查、观测、截图类工具（如 capture_ui_snapshot, compose_page_screenshot 等）绝不展示资产操作栏。
 */
private val ASSET_GENERATION_TOOL_NAMES: Set<String> = setOf(
    "generate_image",
    "query_image_job",
    "chat_refine_image",
    "generate_block_asset",
    "generate_all_assets"
)

/**
 * AI 工具调用执行状态展示 (遵循 ui-design-contract.md 规范)
 *
 * 采用极简无框左对齐行样式，点击弹出详情弹窗 [ToolExecutionDetailDialog]，
 * 并支持工具产出图像（imageUri）就地内联预览。
 */
@Composable
fun ToolExecutionStatusCard(
    record: ChatToolCallRecord,
    modifier: Modifier = Modifier,
    onImageClick: ((String) -> Unit)? = null,
    imageActions: (@Composable (imageUri: String) -> Unit)? = null
) {
    var showDetailDialog by remember { mutableStateOf(false) }
    val spacing = LocalAppSpacing.current

    val statusColor = if (record.isSuccess) {
        MaterialTheme.colorScheme.success
    } else {
        MaterialTheme.colorScheme.error
    }

    Column(
        modifier = modifier.fillMaxWidth()
    ) {
        // 顶栏：工具图标、工具名称、状态图标与耗时（直接左对齐显示，轻量悬停点击反馈）
        DisableSelection {
            Row(
                modifier = Modifier
                    .tip(stringResource(Res.string.tool_card_view_detail_tip))
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { showDetailDialog = true }
                    .padding(vertical = 2.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Handyman,
                    contentDescription = null,
                    modifier = Modifier.size(spacing.iconCompactSize),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = record.toolName,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (record.isSuccess) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "执行成功",
                        modifier = Modifier.size(spacing.iconCompactSize),
                        tint = statusColor
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Error,
                        contentDescription = "执行失败",
                        modifier = Modifier.size(spacing.iconCompactSize),
                        tint = statusColor
                    )
                }

                if (record.durationMs > 0) {
                    Text(
                        text = "${record.durationMs}ms",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }
        }

        // 若工具产出了图片（如 generate_image / query_image_job），在工具行正下方就地呈现图片
        record.imageUri?.takeIf { it.isNotBlank() }?.let { imgUri ->
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .size(180.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable { onImageClick?.invoke(imgUri) },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = imgUri,
                    contentDescription = "工具产出图片",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            }
            // 仅限新生成的视觉图片资产才挂载操作栏（存入素材库/添加到页面）
            // 截图与审查类工具（如 capture_ui_snapshot）仅供视觉自审，严禁展示资产操作栏
            val isAssetGenerationTool = record.toolName in ASSET_GENERATION_TOOL_NAMES
            if (isAssetGenerationTool && imageActions != null) {
                Spacer(Modifier.height(4.dp))
                imageActions(imgUri)
            }
        }
    }

    if (showDetailDialog) {
        ToolExecutionDetailDialog(
            record = record,
            onDismiss = { showDetailDialog = false },
            onImageClick = onImageClick,
            imageActions = imageActions,
            isAssetGenerationTool = record.toolName in ASSET_GENERATION_TOOL_NAMES
        )
    }
}
