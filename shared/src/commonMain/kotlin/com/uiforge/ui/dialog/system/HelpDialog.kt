package com.uiforge.ui.dialog.system

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpCenter
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mikepenz.markdown.model.ImageData
import com.mikepenz.markdown.model.ImageTransformer
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.draggableDialogHandle
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import com.uiforge.utils.toImageBitmap
import uiforge.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import com.uiforge.getPlatform
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.common.ScrollEdgeNavConfig
import com.uiforge.ui.component.markdown.AppMarkdown
import com.uiforge.ui.theme.AppShapes

/**
 * 帮助说明对话框 (一文件一 Composable)。
 *
 * 完整加载并渲染项目内建的 HELP.md 原生 Markdown 文档，
 * 支持代码块语法高亮与一键复制、超链接点击跳转，提供沉浸式原生帮助体验。
 *
 * @param onDismiss 点击关闭按钮或取消对话框时的回调。
 */
@Composable
fun HelpDialog(onDismiss: () -> Unit) {
    var helpContent by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    val imageCache = remember { mutableStateMapOf<String, ImageBitmap?>() }
    val helpImageTransformer = remember {
        object : ImageTransformer {
            @Composable
            override fun transform(link: String): ImageData? {
                val normalized = link.trim().removePrefix("./")
                if (normalized.startsWith("http://") || normalized.startsWith("https://")) {
                    return null
                }
                val resPath = if (normalized.startsWith("files/")) normalized else "files/$normalized"
                LaunchedEffect(resPath) {
                    if (!imageCache.containsKey(resPath)) {
                        val bitmap = try {
                            Res.readBytes(resPath).toImageBitmap()
                        } catch (_: Exception) {
                            null
                        }
                        imageCache[resPath] = bitmap
                    }
                }
                val bitmap = imageCache[resPath] ?: return null
                return ImageData(
                    painter = BitmapPainter(bitmap),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    contentDescription = normalized,
                    contentScale = ContentScale.FillWidth
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        try {
            val bytes = Res.readBytes("files/HELP.md")
            helpContent = bytes.decodeToString()
        } catch (e: Exception) {
            helpContent = "### 帮助文档加载失败\n\n未能读取内建 HELP.md 资源文件，错误原因：`${e.message}`"
        } finally {
            isLoading = false
        }
    }

    val draggableState = rememberDraggableDialogState()

    AppDraggableDialog(
        onDismissRequest = onDismiss,
        state = draggableState,
        modifier = Modifier.widthIn(max = 1100.dp).fillMaxWidth(0.90f).fillMaxHeight(0.90f)
    ) {
        Card(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggableDialogHandle(draggableState),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.HelpCenter,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        stringResource(Res.string.help_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "关闭")
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                )

                // Markdown 内容呈现区域
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(36.dp))
                    } else {
                        val scrollState = rememberScrollState()
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollState)
                                .padding(end = 12.dp)
                        ) {
                            AppMarkdown(
                                content = helpContent ?: "",
                                modifier = Modifier.fillMaxWidth(),
                                imageTransformer = helpImageTransformer
                            )
                        }

                        VerticalScrollbarAdapter(
                            scrollState = scrollState,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .padding(vertical = 4.dp),
                            edgeNav = ScrollEdgeNavConfig(
                                alignment = Alignment.BottomEnd,
                                modifier = Modifier.padding(end = 16.dp, bottom = 12.dp)
                            )
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Footer Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { getPlatform().openInBrowser("https://raw.githubusercontent.com/JinBo-eaglemobi/UIForge/refs/heads/master/shared/src/commonMain/composeResources/files/HELP.md") },
                        modifier = Modifier.weight(1f),
                        shape = AppShapes.medium
                    ) {
                        Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(Res.string.help_action_open_browser))
                    }

                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = AppShapes.medium
                    ) {
                        Text(stringResource(Res.string.close))
                    }
                }
            }
        }
    }
}
