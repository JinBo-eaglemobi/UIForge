package com.uiforge.ui.uistudio.dialog

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontFamily
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.draggableDialogHandle
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.uiforge.ui.component.tip
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.appSwitchColors
import com.uiforge.ui.theme.cardBackground
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.uistudio.UIStudioViewModel
import com.uiforge.utils.rememberFilePicker

/**
 * 导入图集配置与零预设自适应解析预览弹窗。
 *
 * 负责选择原图大图与异构坐标 JSON，即时自适应解析并呈现 31 个图元的概览信息与推导类型。
 *
 * @param viewModel UI Studio 视图模型 [UIStudioViewModel]
 * @param onProceedToVerify 用户确认解析结果并流转至切图前交互式预审（阶段三）的回调
 */
@Composable
fun ImportAssetSheetDialog(
    viewModel: UIStudioViewModel,
    onProceedToVerify: () -> Unit
) {
    val state = viewModel.state
    val spacing = LocalAppSpacing.current
    var isManualTextMode by remember { mutableStateOf(false) }
    var manualJsonText by remember { mutableStateOf("") }

    // 文件选择器：选择原图 SpriteSheet
    val pickImage = rememberFilePicker(
        title = "选择图集原始大图",
        isFolder = false,
        extensions = listOf("png", "jpg", "jpeg", "webp")
    ) { path ->
        path?.let { viewModel.sliceImport.updateSourceImagePath(it) }
    }

    // 文件选择器：选择异构坐标 JSON
    val pickJson = rememberFilePicker(
        title = "选择图元坐标 JSON 文件",
        isFolder = false,
        extensions = listOf("json", "txt")
    ) { path ->
        path?.let { viewModel.sliceImport.updateSourceJsonPath(it) }
    }

    val draggableState = rememberDraggableDialogState(
        resizable = true,
        cacheKey = "import_asset_sheet_dialog",
        minWidth = 720.dp,
        minHeight = 480.dp,
        initialWidthRatio = 0.55f,
        initialHeightRatio = 0.72f
    )

    AppDraggableDialog(
        onDismissRequest = { viewModel.sliceImport.closeImportSheetDialog() },
        state = draggableState
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(spacing.large)
            ) {
                // 顶部标题栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggableDialogHandle(draggableState),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.cardBackground),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(spacing.small))
                        Column {
                            Text(
                                text = "导入图集素材与坐标",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "支持任意异构 JSON 坐标结构自适应解析与 4 位数组智能推导",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = { viewModel.sliceImport.closeImportSheetDialog() },
                        modifier = Modifier.tip("关闭")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(spacing.medium))

                // 输入区域：原图大图路径
                Text(
                    text = "图集原始大图 (SpriteSheet)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(spacing.extraSmall))
                val isImageError = state.sourceImageError != null
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SelectAllOutlinedTextField(
                        value = state.sourceImagePath,
                        onValueChange = { viewModel.sliceImport.updateSourceImagePath(it) },
                        isError = isImageError,
                        placeholder = {
                            Text(
                                text = "例如：E:\\dir/xxx.png",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                        },
                        contentPadding = PaddingValues(start = 0.dp, top = 8.dp, end = 0.dp, bottom = 8.dp),
                        leadingIcon = {
                            Box(
                                modifier = Modifier.padding(start = 14.dp, end = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Image,
                                    contentDescription = null,
                                    tint = if (isImageError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        },
                        trailingIcon = {
                            if (state.sourceImagePath.isNotBlank()) {
                                Box(
                                    modifier = Modifier.padding(end = 12.dp, start = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (state.isSourceImageFileExists) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "文件存在",
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    } else if (isImageError) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "文件不存在",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).height(56.dp),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                    )
                    Spacer(modifier = Modifier.width(spacing.small))
                    FilledTonalButton(
                        onClick = { pickImage() },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(56.dp)
                            .tip("从本地磁盘浏览并选择图片")
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("浏览", style = MaterialTheme.typography.labelLarge)
                    }
                }
                AnimatedVisibility(
                    visible = isImageError,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Row(
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = state.sourceImageError ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                Spacer(modifier = Modifier.height(spacing.medium))

                // 输入区域：坐标配置（切换模式：选文件 vs 粘贴）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "图元坐标配置 (JSON)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "可选",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = { isManualTextMode = !isManualTextMode },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.tip("切换为直接输入或粘贴 JSON 文本")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isManualTextMode) "选择文件模式" else "手动粘贴 JSON",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(spacing.extraSmall))

                if (isManualTextMode) {
                    OutlinedTextField(
                        value = manualJsonText,
                        onValueChange = {
                            manualJsonText = it
                            if (it.isNotBlank()) {
                                viewModel.sliceImport.parseJsonContent(it)
                            }
                        },
                        placeholder = { Text("在此粘贴任意格式的坐标 JSON（可选），如 {\"btn_spin\": [500, 600, 120, 120]} ...") },
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    )
                } else {
                    val isJsonError = state.sourceJsonError != null
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SelectAllOutlinedTextField(
                            value = state.sourceJsonPath,
                            onValueChange = { viewModel.sliceImport.updateSourceJsonPath(it) },
                            isError = isJsonError,
                            placeholder = {
                                Text(
                                    text = "选填，例如：E:\\dir/xxx/xxx.json",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                )
                            },
                            contentPadding = PaddingValues(start = 0.dp, top = 8.dp, end = 0.dp, bottom = 8.dp),
                            leadingIcon = {
                                Box(
                                    modifier = Modifier.padding(start = 14.dp, end = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Description,
                                        contentDescription = null,
                                        tint = if (isJsonError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            },
                            trailingIcon = {
                                if (state.sourceJsonPath.isNotBlank()) {
                                    Box(
                                        modifier = Modifier.padding(end = 12.dp, start = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (state.isSourceJsonFileExists) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = "文件存在",
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        } else if (isJsonError) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "文件不存在",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).height(56.dp),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                        )
                        Spacer(modifier = Modifier.width(spacing.small))
                        FilledTonalButton(
                            onClick = { pickJson() },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(56.dp)
                                .tip("从本地磁盘浏览并选择 JSON 文件")
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("浏览", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    AnimatedVisibility(
                        visible = isJsonError,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Row(
                            modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = state.sourceJsonError ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(spacing.medium))

                // 解析结果概览看板
                val result = state.parseResult
                if (state.isAiDetectingCoords) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.selectedBackground)
                            .border(1.dp, MaterialTheme.colorScheme.selectedBorder, RoundedCornerShape(8.dp))
                            .padding(spacing.medium),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                            Spacer(modifier = Modifier.height(spacing.small))
                            Text(
                                text = state.aiDetectStatusText.ifBlank { "Gemini 视觉大模型正在反向提取图元..." },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                } else if (state.isParsingJson) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(spacing.small))
                            Text(
                                text = "正在自适应解析异构坐标结构...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else if (result != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                            .padding(spacing.small)
                    ) {
                        // 顶部指标栏
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(spacing.extraSmall))
                                Text(
                                    text = "已识别 ${result.items.size} 个图元组件",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            // 画布尺寸徽章
                            val cw = result.canvasWidth
                            val ch = result.canvasHeight
                            if (cw > 0 && ch > 0) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = "画布: ${cw.toInt()} × ${ch.toInt()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(spacing.extraSmall))

                        // 图元列表预览区（高度受限滚动）
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surface)
                        ) {
                            items(result.items) { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = spacing.small, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        item.category.let { cat ->
                                            Text(
                                                text = cat,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    // 类型徽章与坐标药丸
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = MaterialTheme.colorScheme.tertiaryContainer
                                        ) {
                                            Text(
                                                text = item.type.name,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(spacing.extraSmall))
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant
                                        ) {
                                            val b = item.bounds
                                            Text(
                                                text = "[${b.left.toInt()}, ${b.top.toInt()}, ${b.width.toInt()}×${b.height.toInt()}]",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (state.sourceImagePath.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.selectedBackground)
                            .border(1.dp, MaterialTheme.colorScheme.selectedBorder, RoundedCornerShape(8.dp))
                            .padding(spacing.small),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(spacing.small))
                        Text(
                            text = "未提供坐标 JSON 时，将由 Gemini AI 视觉多模态大模型自动识别图集中的全部图元组件并定位坐标。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Spacer(modifier = Modifier.height(spacing.medium))

                // 进入校对前自动执行整图去背景选项，默认关闭
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.small),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.small)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "进入校对前自动执行整图去背景",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "开启后进入校对界面将自动调用 AI 抠图去除整图背景，校对底图与入库切片均透明",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                        Switch(
                            checked = state.autoRemoveBgOnSlice,
                            onCheckedChange = { viewModel.assetLibrary.updateAutoRemoveBgOnSlice(it) },
                            colors = MaterialTheme.colorScheme.appSwitchColors(),
                            modifier = Modifier.scale(0.85f)
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f, fill = false).heightIn(min = spacing.medium))

                // 底部操作按钮
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { viewModel.sliceImport.closeImportSheetDialog() },
                        modifier = Modifier.height(44.dp).tip("取消并关闭弹窗")
                    ) {
                        Text("取消")
                    }

                    Spacer(modifier = Modifier.width(spacing.medium))

                    val hasImage = state.isSourceImageFileExists
                    val hasJsonConfigured = state.sourceJsonPath.isNotBlank() || isManualTextMode
                    val hasJsonResult = result != null && result.items.isNotEmpty() && (isManualTextMode || state.isSourceJsonFileExists)
                    // 门禁：大图必须物理存在；若配置了 JSON 则 JSON 必须物理存在且解析出 items，若未配置 JSON 则可启动 AI 识别
                    val canProceed = hasImage && !state.isAiDetectingCoords && !state.isParsingJson &&
                            (if (hasJsonConfigured) hasJsonResult else true)

                    Button(
                        onClick = {
                            if (hasJsonResult) {
                                viewModel.sliceImport.closeImportSheetDialog()
                                onProceedToVerify()
                            } else {
                                viewModel.sliceImport.startAiDetectAndProceed()
                            }
                        },
                        enabled = canProceed,
                        modifier = Modifier.height(44.dp).tip(
                            when {
                                !hasImage -> "大图文件在磁盘上不存在，无法继续"
                                hasJsonConfigured && !hasJsonResult -> "坐标 JSON 尚未正确解析或文件不存在，无法继续"
                                hasJsonResult -> "确认识别结果并进入切图前交互式预审"
                                else -> "使用 AI 视觉模型自动识别图集图元并进入校对"
                            }
                        )
                    ) {
                        if (state.isAiDetectingCoords) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("AI 识别中...")
                        } else if (!hasJsonResult && hasImage) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("AI 自动识别图元并校对")
                        } else {
                            Text("进入可视化校对")
                        }
                    }
                }
            }
        }
    }
}
