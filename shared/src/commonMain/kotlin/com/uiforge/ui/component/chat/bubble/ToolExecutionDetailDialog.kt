package com.uiforge.ui.component.chat.bubble

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.uiforge.model.chat.ChatToolCallRecord
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.tip
import com.uiforge.ui.component.dialog.AppDialogHeader
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import com.uiforge.ui.component.markdown.AppMarkdown
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.success
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * AI 工具调用执行详情弹窗。
 *
 * 遵循《UI 设计系统与代码工程标准》与《03 弹窗框架与反馈组件速查》：
 * - 统一使用 [AppDraggableDialog] 与 [AppDialogHeader]；
 * - 尺寸自适应视口百分比与 LocalAppSpacing 规范；
 * - 支持多分类同时展开查看，统一调用同包下的 [ToolDetailAccordionSection]；
 * - 纯 JSON 负载格式化为 Markdown 语法高亮代码块。
 *
 * @param record 工具调用持久化执行记录
 * @param onDismiss 弹窗关闭回调
 * @param onImageClick 图片点击预览回调
 * @param imageActions 工具产出图片挂载操作插槽（存入素材库/添加到页面等）
 * @param isAssetGenerationTool 是否为生成类视觉资产工具（决定是否展示 imageActions）
 */
@Composable
fun ToolExecutionDetailDialog(
    record: ChatToolCallRecord,
    onDismiss: () -> Unit,
    onImageClick: ((String) -> Unit)? = null,
    imageActions: (@Composable (imageUri: String) -> Unit)? = null,
    isAssetGenerationTool: Boolean = false
) {
    val spacing = LocalAppSpacing.current

    val dialogState = rememberDraggableDialogState(
        resizable = false,
        cacheKey = "tool_execution_detail_dialog",
        minWidth = 480.dp,
        minHeight = 320.dp,
        initialWidthRatio = 0.62f,
        initialHeightRatio = null
    )

    val scrollState = rememberScrollState()

    // 动态判断各分类内容有效性
    val hasArguments = remember(record.argumentsJson) {
        record.argumentsJson.isNotBlank() && record.argumentsJson.trim() != "{}"
    }
    val hasSummary = remember(record.resultSummary, record.rawOutput) {
        !record.resultSummary.isNullOrBlank() && record.resultSummary.trim() != record.rawOutput?.trim()
    }
    val effectiveOutput = remember(record.rawOutput, record.resultSummary) {
        record.rawOutput?.takeIf { it.isNotBlank() } ?: record.resultSummary?.takeIf { it.isNotBlank() }
    }
    val hasOutput = !effectiveOutput.isNullOrBlank()
    val hasImages = remember(record.imageUri, record.modelImageUris) {
        !record.imageUri.isNullOrBlank() || record.modelImageUris.isNotEmpty()
    }

    // 默认展开项优先级：output -> arguments -> summary -> images（执行概览常驻直显，不参与折叠）
    val defaultSectionKey = remember(record) {
        when {
            hasOutput -> "output"
            hasArguments -> "arguments"
            hasSummary -> "summary"
            hasImages -> "images"
            else -> null
        }
    }

    var expandedSections by remember(record) {
        mutableStateOf(setOfNotNull(defaultSectionKey))
    }
    val toggleSection: (String) -> Unit = { key ->
        expandedSections = if (key in expandedSections) {
            expandedSections - key
        } else {
            expandedSections + key
        }
    }

    AppDraggableDialog(
        onDismissRequest = onDismiss,
        state = dialogState,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth(0.62f)
                .widthIn(min = 480.dp)
        ) {
            val maxDialogHeight = (maxHeight * 0.72f).coerceAtLeast(320.dp)

            // 按最大高度居中占位，内部弹窗顶部对齐，确保切换/展开分类时顶边 Y 坐标固定不变
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(maxDialogHeight),
                contentAlignment = Alignment.TopCenter
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxDialogHeight),
                    shape = AppShapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 8.dp
                ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                // 1. 标题栏
                AppDialogHeader(
                    title = record.toolName,
                    state = dialogState,
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Handyman,
                            contentDescription = null,
                            modifier = Modifier.size(spacing.iconStandardSize),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    actions = {
                        val callIdVal = record.callId?.takeIf { it.isNotBlank() } ?: record.id.takeIf { it.isNotBlank() }
                        if (callIdVal != null) {
                            val fieldCallId = stringResource(Res.string.tool_detail_field_call_id)
                            Surface(
                                shape = AppShapes.small,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                                modifier = Modifier.tip("$fieldCallId: $callIdVal")
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = callIdVal,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .widthIn(max = 260.dp)
                                            .padding(horizontal = spacing.small, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(spacing.small))
                        }
                        if (record.durationMs > 0) {
                            Text(
                                text = "${record.durationMs}ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                            Spacer(Modifier.width(spacing.small))
                        }
                        val statusColor = if (record.isSuccess) MaterialTheme.colorScheme.success else MaterialTheme.colorScheme.error
                        Surface(
                            shape = AppShapes.small,
                            color = statusColor.copy(alpha = 0.15f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = spacing.small, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (record.isSuccess) Icons.Default.CheckCircle else Icons.Default.Error,
                                    contentDescription = null,
                                    modifier = Modifier.size(spacing.iconInlineSize),
                                    tint = statusColor
                                )
                                Text(
                                    text = stringResource(if (record.isSuccess) Res.string.tool_detail_status_success else Res.string.tool_detail_status_failed),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusColor
                                )
                            }
                        }
                    },
                    onClose = onDismiss
                )

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    thickness = 1.dp
                )

                // 2. 主体滚动区与滚动条（高度自适应内容，上限受 maxDialogHeight 约束）
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .padding(spacing.medium)
                            .padding(end = spacing.small),
                        verticalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                        // 1. 调用入参 ("arguments")
                        if (hasArguments) {
                            ToolDetailAccordionSection(
                                title = stringResource(Res.string.tool_detail_section_arguments),
                                icon = Icons.Default.Code,
                                isExpanded = "arguments" in expandedSections,
                                onToggle = { toggleSection("arguments") }
                            ) {
                                val formattedArgs = remember(record.argumentsJson) {
                                    formatToolPayloadAsMarkdown(record.argumentsJson)
                                }
                                SelectionContainer {
                                    AppMarkdown(content = formattedArgs)
                                }
                            }
                        }

                        // 3. 结果摘要 ("summary")
                        if (hasSummary && record.resultSummary != null) {
                            ToolDetailAccordionSection(
                                title = stringResource(Res.string.tool_detail_section_summary),
                                icon = Icons.Default.Description,
                                isExpanded = "summary" in expandedSections,
                                onToggle = { toggleSection("summary") }
                            ) {
                                SelectionContainer {
                                    AppMarkdown(content = record.resultSummary)
                                }
                            }
                        }

                        // 4. 执行输出 ("output")
                        if (!effectiveOutput.isNullOrBlank()) {
                            val outputAccent = if (record.isSuccess) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                            ToolDetailAccordionSection(
                                title = stringResource(Res.string.tool_detail_section_output),
                                icon = Icons.Default.Terminal,
                                isExpanded = "output" in expandedSections,
                                onToggle = { toggleSection("output") },
                                accentColor = outputAccent
                            ) {
                                val formattedOutput = remember(effectiveOutput) {
                                    formatToolPayloadAsMarkdown(effectiveOutput)
                                }
                                SelectionContainer {
                                    AppMarkdown(content = formattedOutput)
                                }
                            }
                        }

                        // 5. 产出与回传图片 ("images")
                        if (hasImages) {
                            ToolDetailAccordionSection(
                                title = stringResource(Res.string.tool_detail_section_images),
                                icon = Icons.Default.Image,
                                isExpanded = "images" in expandedSections,
                                onToggle = { toggleSection("images") }
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(spacing.medium)
                                ) {
                                    record.imageUri?.takeIf { it.isNotBlank() }?.let { mainUri ->
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(max = 360.dp)
                                                    .clip(AppShapes.medium)
                                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), AppShapes.medium)
                                                    .background(MaterialTheme.colorScheme.surface)
                                                    .clickable { onImageClick?.invoke(mainUri) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AsyncImage(
                                                    model = mainUri,
                                                    contentDescription = stringResource(Res.string.tool_detail_main_image_label),
                                                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                                                    contentScale = ContentScale.Fit
                                                )
                                            }
                                            Text(
                                                text = stringResource(Res.string.tool_detail_main_image_label),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (isAssetGenerationTool && imageActions != null) {
                                                Spacer(Modifier.height(spacing.extraSmall))
                                                imageActions(mainUri)
                                            }
                                        }
                                    }

                                    if (record.modelImageUris.isNotEmpty()) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                        ) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(spacing.small),
                                                verticalArrangement = Arrangement.spacedBy(spacing.small),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                record.modelImageUris.forEachIndexed { index, previewUri ->
                                                    Column(
                                                        modifier = Modifier.width(140.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(140.dp)
                                                                .clip(AppShapes.small)
                                                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), AppShapes.small)
                                                                .background(MaterialTheme.colorScheme.surface)
                                                                .clickable { onImageClick?.invoke(previewUri) },
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            AsyncImage(
                                                                model = previewUri,
                                                                contentDescription = stringResource(Res.string.tool_detail_model_preview_label, index + 1),
                                                                modifier = Modifier.fillMaxSize(),
                                                                contentScale = ContentScale.Fit
                                                            )
                                                        }
                                                        Text(
                                                            text = stringResource(Res.string.tool_detail_model_preview_label, index + 1),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier.matchParentSize(),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        VerticalScrollbarAdapter(
                            scrollState = scrollState,
                            modifier = Modifier.fillMaxHeight()
                        )
                    }
                }
            }
            }
        }
        }
    }
}

private val toolPayloadJson = Json {
    prettyPrint = true
    isLenient = true
    ignoreUnknownKeys = true
}

/**
 * 将工具执行入参或输出内容安全格式化为 Markdown 代码块或富文本。
 */
private fun formatToolPayloadAsMarkdown(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
        try {
            val element = toolPayloadJson.parseToJsonElement(trimmed)
            val pretty = toolPayloadJson.encodeToString(JsonElement.serializer(), element)
            return "```json\n$pretty\n```"
        } catch (_: Throwable) {
            // 解析失败，回退到原始文本
        }
    }
    return raw
}
