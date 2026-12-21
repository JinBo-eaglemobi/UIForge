package com.uiforge.ui.uistudio.dialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.draggableDialogHandle
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import com.uiforge.formatTimestamp
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.AppSearchField
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.model.AiGeneratedAssetEntry
import com.uiforge.utils.readLocalFileBytes
import com.uiforge.utils.toImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_count_badge
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_default_summary
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_delete
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_delete_cd
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_delete_confirm
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_delete_msg
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_delete_title
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_empty_all
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_empty_current
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_footer_tip
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_img_loading
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_jump_chat
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_no_record
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_remove_bg
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_save_to_lib
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_scope_all
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_scope_current
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_search_placeholder
import uiforge.composeapp.generated.resources.uistudio_ai_gallery_title
import uiforge.composeapp.generated.resources.uistudio_common_close

/**
 * UI Studio 专属 AI 生图资产管理弹窗。
 * 专职聚合当前会话或全工程会话中 AI 回合返回生成的图片，支持：
 * 1. 跳转定位到图片生成所在的对话消息位置（若消息仍在会话中）；
 * 2. 保存至项目素材库（遵循规范：生成图片只能放入素材库，不直接添加到画布）；
 * 3. AI 一键去背景与物理删除清理。
 */
@Composable
fun UIStudioAiAssetGalleryDialog(
    currentSessionId: String?,
    collectAssets: (scopeToCurrentSession: Boolean) -> List<AiGeneratedAssetEntry>,
    onJumpToChatMessage: (sessionId: String, messageId: String) -> Unit,
    onSaveToAssetLibrary: (entry: AiGeneratedAssetEntry) -> Unit,
    onRemoveBackground: suspend (entry: AiGeneratedAssetEntry) -> Unit,
    onDeleteEntry: (entry: AiGeneratedAssetEntry) -> Unit,
    onDismiss: () -> Unit
) {
    val spacing = LocalAppSpacing.current
    val coroutineScope = rememberCoroutineScope()
    var scopeToCurrentSession by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }
    var processingUri by remember { mutableStateOf<String?>(null) }
    var pendingDeleteEntry by remember { mutableStateOf<AiGeneratedAssetEntry?>(null) }
    val listState = rememberLazyListState()

    val rawEntries = remember(scopeToCurrentSession, currentSessionId, refreshTick) {
        collectAssets(scopeToCurrentSession)
    }

    val filteredEntries = remember(rawEntries, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) rawEntries
        else rawEntries.filter { entry ->
            entry.promptSummary.lowercase().contains(q) ||
                entry.sessionTitle.lowercase().contains(q) ||
                (entry.modelName?.lowercase()?.contains(q) == true)
        }
    }

    val dialogState = rememberDraggableDialogState()

    AppDraggableDialog(
        onDismissRequest = onDismiss,
        state = dialogState,
        modifier = Modifier.width(spacing.dialogLargeWidth).heightIn(min = 460.dp, max = 720.dp)
    ) { state ->
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 顶部标题栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggableDialogHandle(state)
                        .padding(horizontal = spacing.medium, vertical = spacing.small),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(Res.string.uistudio_ai_gallery_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = stringResource(Res.string.uistudio_ai_gallery_count_badge, filteredEntries.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    AppIconButton(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(Res.string.uistudio_common_close),
                        tooltip = stringResource(Res.string.uistudio_common_close),
                        onClick = onDismiss,
                        tier = AppIconButtonTier.COMPACT
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                // 范围切换 + 搜索过滤栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.medium, vertical = spacing.extraSmall),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppButton(
                            text = stringResource(Res.string.uistudio_ai_gallery_scope_current),
                            onClick = { scopeToCurrentSession = true },
                            tier = AppButtonTier.COMPACT,
                            variant = if (scopeToCurrentSession) AppButtonVariant.PRIMARY else AppButtonVariant.OUTLINED
                        )
                        AppButton(
                            text = stringResource(Res.string.uistudio_ai_gallery_scope_all),
                            onClick = { scopeToCurrentSession = false },
                            tier = AppButtonTier.COMPACT,
                            variant = if (!scopeToCurrentSession) AppButtonVariant.PRIMARY else AppButtonVariant.OUTLINED
                        )
                    }

                    AppSearchField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = stringResource(Res.string.uistudio_ai_gallery_search_placeholder),
                        modifier = Modifier.weight(1f)
                    )
                }

                // 主体网格预览区
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = spacing.medium)
                ) {
                    if (filteredEntries.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (scopeToCurrentSession) stringResource(Res.string.uistudio_ai_gallery_empty_current)
                                else stringResource(Res.string.uistudio_ai_gallery_empty_all),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        val rows = remember(filteredEntries) { filteredEntries.chunked(3) }
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(vertical = spacing.extraSmall),
                            verticalArrangement = Arrangement.spacedBy(spacing.small),
                            modifier = Modifier.fillMaxSize().padding(end = 12.dp)
                        ) {
                            items(
                                items = rows,
                                key = { row -> row.joinToString("|") { "${it.sessionId}_${it.messageId}_${it.imageUri}" } }
                            ) { rowEntries ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                                ) {
                                    rowEntries.forEach { entry ->
                                        val bitmap by produceState<ImageBitmap?>(null, entry.imageUri, refreshTick) {
                                            value = withContext(Dispatchers.Default) {
                                                readLocalFileBytes(entry.imageUri)?.toImageBitmap()
                                            }
                                        }
                                        val isRemovingBg = processingUri == entry.imageUri

                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                                            border = BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                                            ),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(spacing.extraSmall),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                // 缩略图预览区
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(144.dp)
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(MaterialTheme.colorScheme.surface)
                                                        .border(
                                                            1.dp,
                                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                                            RoundedCornerShape(6.dp)
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (bitmap != null) {
                                                        Image(
                                                            bitmap = bitmap!!,
                                                            contentDescription = entry.promptSummary,
                                                            contentScale = ContentScale.Fit,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    } else {
                                                        Text(
                                                            text = stringResource(Res.string.uistudio_ai_gallery_img_loading),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }

                                                // 摘要与元信息
                                                Text(
                                                    text = entry.promptSummary.ifBlank { stringResource(Res.string.uistudio_ai_gallery_default_summary) },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.heightIn(min = 30.dp)
                                                )

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = entry.sessionTitle,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Text(
                                                        text = formatTimestamp(entry.timestamp, "MM-dd HH:mm"),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }

                                                // 操作栏：跳转对话位置 / 保存至素材库 / 去背景 / 删除（禁止直接加画布）
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    AppButton(
                                                        text = if (entry.isMessageStillExists) {
                                                            stringResource(Res.string.uistudio_ai_gallery_jump_chat)
                                                        } else {
                                                            stringResource(Res.string.uistudio_ai_gallery_no_record)
                                                        },
                                                        onClick = { onJumpToChatMessage(entry.sessionId, entry.messageId) },
                                                        icon = Icons.Default.Forum,
                                                        enabled = entry.isMessageStillExists,
                                                        tier = AppButtonTier.COMPACT,
                                                        variant = AppButtonVariant.OUTLINED,
                                                        modifier = Modifier.weight(1f)
                                                    )

                                                    AppIconButton(
                                                        imageVector = Icons.Default.SaveAlt,
                                                        contentDescription = stringResource(Res.string.uistudio_ai_gallery_save_to_lib),
                                                        tooltip = stringResource(Res.string.uistudio_ai_gallery_save_to_lib),
                                                        onClick = { onSaveToAssetLibrary(entry) },
                                                        tier = AppIconButtonTier.COMPACT,
                                                        variant = AppIconButtonVariant.FILLED_TONAL
                                                    )

                                                    AppIconButton(
                                                        imageVector = Icons.Default.AutoFixHigh,
                                                        contentDescription = stringResource(Res.string.uistudio_ai_gallery_remove_bg),
                                                        tooltip = stringResource(Res.string.uistudio_ai_gallery_remove_bg),
                                                        enabled = processingUri == null,
                                                        isLoading = isRemovingBg,
                                                        onClick = {
                                                            coroutineScope.launch {
                                                                processingUri = entry.imageUri
                                                                val taskId = "gallery_matting"
                                                                val displayName = entry.promptSummary
                                                                    .ifBlank { entry.imageUri.substringAfterLast('/').substringAfterLast('\\') }
                                                                    .take(30)
                                                                BackgroundTaskManager.startTask(
                                                                    id = taskId,
                                                                    title = "画廊图片 AI 去背",
                                                                    detail = "正在处理: $displayName",
                                                                    category = BackgroundTaskCategory.ASSET
                                                                )
                                                                try {
                                                                    onRemoveBackground(entry)
                                                                    BackgroundTaskManager.completeTask(taskId, "已完成去背: $displayName")
                                                                } catch (e: kotlinx.coroutines.CancellationException) {
                                                                    BackgroundTaskManager.cancelTask(taskId, "已取消去背")
                                                                    throw e
                                                                } catch (e: Exception) {
                                                                    BackgroundTaskManager.failTask(taskId, e.message ?: "去背失败")
                                                                } finally {
                                                                    processingUri = null
                                                                    refreshTick++
                                                                }
                                                            }
                                                        },
                                                        tier = AppIconButtonTier.COMPACT,
                                                        variant = AppIconButtonVariant.OUTLINED
                                                    )

                                                    AppIconButton(
                                                        imageVector = Icons.Default.DeleteOutline,
                                                        contentDescription = stringResource(Res.string.uistudio_ai_gallery_delete_cd),
                                                        tooltip = stringResource(Res.string.uistudio_ai_gallery_delete),
                                                        onClick = { pendingDeleteEntry = entry },
                                                        tier = AppIconButtonTier.COMPACT,
                                                        variant = AppIconButtonVariant.GHOST
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    repeat(3 - rowEntries.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        VerticalScrollbarAdapter(
                            scrollState = listState,
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 2.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                // 底部关闭栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.medium, vertical = spacing.small),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(Res.string.uistudio_ai_gallery_footer_tip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AppButton(
                        text = stringResource(Res.string.uistudio_common_close),
                        onClick = onDismiss,
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.OUTLINED
                    )
                }
            }
        }
    }

    val deleteTarget = pendingDeleteEntry
    if (deleteTarget != null) {
        AppConfirmDialog(
            title = stringResource(Res.string.uistudio_ai_gallery_delete_title),
            message = stringResource(Res.string.uistudio_ai_gallery_delete_msg),
            confirmText = stringResource(Res.string.uistudio_ai_gallery_delete_confirm),
            isDestructive = true,
            onConfirm = {
                pendingDeleteEntry = null
                onDeleteEntry(deleteTarget)
                refreshTick++
            },
            onDismiss = { pendingDeleteEntry = null }
        )
    }
}
