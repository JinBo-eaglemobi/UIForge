package com.uiforge.ui.component.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import com.uiforge.getCurrentTimeMillis
import com.uiforge.extend.readClipboardImageBytes
import com.uiforge.model.ai.AiModelInfo
import com.uiforge.model.app.ApiFlavor
import com.uiforge.model.chat.ThinkingLevel
import com.uiforge.ui.common.HorizontalScrollbarAdapter
import com.uiforge.model.chat.MentionCategory
import com.uiforge.ui.component.AppDropdownMenu
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppMenu
import com.uiforge.ui.component.AppMenuItemRow
import com.uiforge.ui.component.AppMenuTier
import com.uiforge.model.chat.MentionItem
import com.uiforge.model.chat.MentionPayload
import com.uiforge.data.isFileExistsInternal
import com.uiforge.state.MentionState
import com.uiforge.ui.component.chat.mention.MentionDropdownPanel
import com.uiforge.ui.component.chat.mention.MentionHoverPreviewConfig
import com.uiforge.ui.component.chat.mention.MentionPillBar
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.tip
import com.uiforge.ui.component.chat.drop.DropOverlayBox
import com.uiforge.ui.component.chat.drop.onFileDrop
import com.uiforge.ui.component.chat.skill.SkillSelectorPill
import com.uiforge.model.skill.SkillActivationMode
import com.uiforge.model.skill.UiStudioSkill
import com.uiforge.service.canvas.CanvasSnapshotMode
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.utils.Toast
import com.uiforge.utils.readLocalFileBytes
import com.uiforge.service.ai.ImageGenIntentDetector
import com.uiforge.manager.ConfigManager
import com.uiforge.utils.rememberFilePicker
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.chat_imagegen_route_hint
import uiforge.composeapp.generated.resources.chat_input_menu_attach_subtitle
import uiforge.composeapp.generated.resources.chat_input_menu_attach_title
import uiforge.composeapp.generated.resources.chat_input_menu_mention_subtitle
import uiforge.composeapp.generated.resources.chat_input_menu_mention_title
import uiforge.composeapp.generated.resources.chat_input_optimize_cd
import uiforge.composeapp.generated.resources.chat_input_optimize_tip
import uiforge.composeapp.generated.resources.chat_input_optimizing_status
import uiforge.composeapp.generated.resources.chat_input_optimizing_tip
import uiforge.composeapp.generated.resources.chat_input_plus_menu_tip
import uiforge.composeapp.generated.resources.chat_input_plus_menu_title

/**
 * 全场景通用多模态 AI 对话输入控制栏
 *
 * 支持多行自适应输入、多模态附件、动态模型与协议选择，并通过 [leadingActions] 与 [trailingActions] 开放任意自定义操作插槽。
 *
 * @param isGenerating 是否正在后台生成中
 * @param selectedModel 当前选中的 AI 模型
 * @param onModelSelected 模型变更回调
 * @param selectedApiFlavor 当前选中的通信协议
 * @param onApiFlavorSelected 协议变更回调
 * @param onSendMessage 触发发送消息回调 (text, attachments)
 * @param config 通用配置参数
 * @param leadingActions 控制栏前置自定义动作插槽（如系统人设按钮、生图预设等）
 * @param trailingActions 发送按钮旁后置自定义动作插槽
 * @param modifier 修饰符
 */
// 大文件云端上传物理阈值：5MB (5 * 1024 * 1024 字节)
private const val CLOUD_UPLOAD_THRESHOLD_BYTES = 5 * 1024 * 1024L

private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")

private fun isImageFile(path: String): Boolean {
    val ext = path.substringAfterLast('.', "").lowercase()
    return ext in IMAGE_EXTENSIONS
}

@Composable
fun CommonChatInputBar(
    isGenerating: Boolean,
    selectedModel: AiModelInfo,
    onModelSelected: (AiModelInfo) -> Unit,
    selectedApiFlavor: ApiFlavor,
    onApiFlavorSelected: (ApiFlavor) -> Unit,
    currentThinkingLevel: ThinkingLevel = ThinkingLevel.DEFAULT,
    onThinkingLevelSelected: (ThinkingLevel) -> Unit = {},
    onSendMessage: (text: String, attachments: List<CommonChatAttachment>) -> Unit,
    modifier: Modifier = Modifier,
    inputTextOverride: String? = null,
    onInputTextConsumed: () -> Unit = {},
    config: CommonChatStudioConfig = CommonChatStudioConfig(),
    onImagePreviewRequested: ((String) -> Unit)? = null,
    mentionState: MentionState? = null,
    mentionCandidates: List<MentionItem> = emptyList(),
    mentionMaxHeight: Dp = 480.dp,
    onFilesDropped: ((List<String>) -> Unit)? = null,
    externalDroppedFiles: List<String>? = null,
    onExternalDroppedFilesConsumed: () -> Unit = {},
    onDeleteMentionItem: ((MentionItem) -> Unit)? = null,
    activeSkills: List<UiStudioSkill> = emptyList(),
    allSkills: List<UiStudioSkill> = emptyList(),
    enabledSkillIds: Set<String> = emptySet(),
    onToggleSkill: (String, Boolean) -> Unit = { _, _ -> },
    onRefreshSkills: (() -> Unit)? = null,
    onOpenSkillsDirectory: (() -> Unit)? = null,
    skillMode: SkillActivationMode = SkillActivationMode.AUTO,
    onSkillModeChanged: (SkillActivationMode) -> Unit = {},
    onStopGeneration: (() -> Unit)? = null,
    onCaptureCanvasSnapshotRequested: ((CanvasSnapshotMode, (CommonChatAttachment) -> Unit) -> Unit)? = null,
    isCapturingCanvasSnapshot: Boolean = false,
    onOptimizePrompt: (suspend (String) -> String?)? = null,
    hoverPreviewConfig: MentionHoverPreviewConfig? = null,
    leadingActions: @Composable RowScope.() -> Unit = {},
    trailingActions: @Composable RowScope.() -> Unit = {}
) {
    val spacing = LocalAppSpacing.current
    val scope = rememberCoroutineScope()
    var inputText by remember { mutableStateOf("") }
    var preferCloudUpload by remember { mutableStateOf(true) }
    var attachments by remember { mutableStateOf<List<CommonChatAttachment>>(emptyList()) }
    var isDropHovering by remember { mutableStateOf(false) }
    var previewSnapshotAttachment by remember { mutableStateOf<CommonChatAttachment?>(null) }
    var isSnapshotMenuExpanded by remember { mutableStateOf(false) }
    var isModelMenuExpanded by remember { mutableStateOf(false) }
    var isPlusMenuExpanded by remember { mutableStateOf(false) }
    var isOptimizingPrompt by remember { mutableStateOf(false) }

    // 回填外部重新编辑的文本
    LaunchedEffect(inputTextOverride, isOptimizingPrompt) {
        if (!inputTextOverride.isNullOrBlank() && !isOptimizingPrompt) {
            inputText = inputTextOverride
            onInputTextConsumed()
        }
    }

    // 剪贴板图片挂载方法
    fun pasteImageFromClipboard() {
        scope.launch {
            val bytes = readClipboardImageBytes()
            if (bytes != null && bytes.isNotEmpty()) {
                val time = getCurrentTimeMillis()
                val name = "clipboard_$time.png"
                // 自动保存至应用缓存目录，获得持久化 URI 供 Coil 缩略图异步加载与灯箱全景预览
                val cachedUri = try {
                    val cacheRel = "cache/clipboard/$name"
                    val file = com.uiforge.data.TemplateFile(cacheRel)
                    file.writeBytes(bytes)
                    file.getAbsolutePath()
                } catch (e: Exception) {
                    null
                }
                attachments = attachments + CommonChatAttachment(
                    name = name,
                    localUri = cachedUri,
                    bytes = bytes,
                    mimeType = "image/png"
                )
                Toast.show("已挂载剪贴板截图", ToastType.SUCCESS)
            }
        }
    }

    // 统一将文件物理路径转换为会话附件并追加到列表
    fun addFilesAsAttachments(paths: List<String>) {
        if (paths.isEmpty()) return
        scope.launch {
            val newAttachments = paths.mapNotNull { filePath ->
                try {
                    val fileName = filePath.substringAfterLast('\\').substringAfterLast('/')
                    val bytes = readLocalFileBytes(filePath)
                    val mime = when {
                        fileName.endsWith(".png", true) -> "image/png"
                        fileName.endsWith(".jpg", true) || fileName.endsWith(".jpeg", true) -> "image/jpeg"
                        fileName.endsWith(".webp", true) -> "image/webp"
                        fileName.endsWith(".gif", true) -> "image/gif"
                        fileName.endsWith(".bmp", true) -> "image/bmp"
                        fileName.endsWith(".json", true) -> "application/json"
                        fileName.endsWith(".xml", true) -> "application/xml"
                        fileName.endsWith(".yaml", true) || fileName.endsWith(".yml", true) -> "text/yaml"
                        fileName.endsWith(".md", true) -> "text/markdown"
                        fileName.endsWith(".kt", true) || fileName.endsWith(".kts", true) -> "text/x-kotlin"
                        fileName.endsWith(".txt", true) || fileName.endsWith(".log", true) -> "text/plain"
                        else -> "application/octet-stream"
                    }
                    CommonChatAttachment(name = fileName, localUri = filePath, bytes = bytes, mimeType = mime)
                } catch (_: Throwable) {
                    null
                }
            }
            if (newAttachments.isNotEmpty()) {
                attachments = attachments + newAttachments
            }
        }
    }

    // 核心统一分流接入管道：将拖拽或选择的文件按图片/文档精准路由
    fun handleIncomingFiles(paths: List<String>) {
        if (paths.isEmpty()) return
        val (imagePaths, docPaths) = paths.partition { isImageFile(it) }

        // A. 图片资产：无论是否有 mentionState，统统作为多模态图片附件处理
        if (imagePaths.isNotEmpty()) {
            addFilesAsAttachments(imagePaths)
        }

        // B. 文档与非图片格式：
        if (docPaths.isNotEmpty()) {
            if (onFilesDropped != null) {
                // 宿主提供业务级文件处理（例如 UIStudioViewModel.handleFileDropped 会挂载为 @Mention 参考文档）
                onFilesDropped.invoke(docPaths)
            } else if (mentionState != null) {
                // 宿主启用了工程上下文实体系统（@Mention）：直接挂载为 DOC 胶囊，严禁再进入 attachments！
                docPaths.forEach { docPath ->
                    val fileName = docPath.substringAfterLast('\\').substringAfterLast('/')
                    mentionState.attachMention(
                        MentionItem(
                            id = "doc_$docPath",
                            title = fileName,
                            subtitle = docPath,
                            category = MentionCategory.DOC,
                            icon = Icons.Default.Description,
                            payload = MentionPayload.DocPayload(
                                fileName = fileName,
                                absolutePath = docPath
                            )
                        )
                    )
                }
                Toast.show("已挂载 ${docPaths.size} 份参考文档", ToastType.INFO)
            } else {
                // 纯通用对话场景兜底：作为普通二进制文件附件
                addFilesAsAttachments(docPaths)
            }
        }
    }

    // 监听外部注入的文件（如从聊天主视口拖入）
    LaunchedEffect(externalDroppedFiles) {
        val files = externalDroppedFiles
        if (!files.isNullOrEmpty()) {
            handleIncomingFiles(files)
            onExternalDroppedFilesConsumed()
        }
    }

    // 本地附件选择器
    val filePicker = rememberFilePicker(
        extensions = listOf("png", "jpg", "jpeg", "webp", "json", "txt", "md", "yaml", "xml", "kt", "kts", "sql", "log")
    ) { path ->
        path?.takeIf { it.isNotBlank() }?.let { filePath ->
            handleIncomingFiles(listOf(filePath))
        }
    }

    val loadedPresetModel by produceState<String?>(initialValue = config.defaultImageGenModel, config.defaultImageGenModel) {
        value = if (config.defaultImageGenModel != null) {
            config.defaultImageGenModel
        } else {
            ConfigManager().loadKey("DEFAULT_IMAGE_GEN_MODEL")?.takeIf { it.isNotBlank() }
        }
    }

    val loadedAutoSwitchEnabled by produceState<Boolean>(initialValue = config.isAutoSwitchImageGenModelEnabled ?: true, config.isAutoSwitchImageGenModelEnabled) {
        value = if (config.isAutoSwitchImageGenModelEnabled != null) {
            config.isAutoSwitchImageGenModelEnabled
        } else {
            ConfigManager().loadKey("AUTO_SWITCH_IMAGE_GEN_MODEL")?.toBooleanStrictOrNull() ?: true
        }
    }

    val canSend = (inputText.isNotBlank() || attachments.isNotEmpty()) && !isGenerating && !isOptimizingPrompt

    fun performSend() {
        if (!canSend) return
        val text = inputText.trim()
        val currentAttach = attachments.map { attach ->
            val isLarge = (attach.bytes?.size?.toLong() ?: 0L) >= CLOUD_UPLOAD_THRESHOLD_BYTES
            attach.copy(preferCloudUpload = isLarge && preferCloudUpload)
        }
        inputText = ""
        attachments = emptyList()
        onSendMessage(text, currentAttach)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .onFileDrop(
                onDragStateChanged = { isDropHovering = it },
                onFilesDropped = { paths ->
                    handleIncomingFiles(paths)
                }
            )
    ) {
        val containerWidth = maxWidth

        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
        Column(modifier = Modifier.padding(spacing.medium)) {
            // 0. 已挂载的「@」工程上下文实体药丸胶囊栏
            if (mentionState != null && mentionState.attachedMentions.isNotEmpty()) {
                MentionPillBar(
                    mentions = mentionState.attachedMentions,
                    onRemove = { item -> mentionState.removeMention(item) },
                    onItemClick = { item ->
                        when (val payload = item.payload) {
                            is MentionPayload.DocPayload -> {
                                onImagePreviewRequested?.invoke(payload.absolutePath)
                            }
                            is MentionPayload.AssetPayload -> {
                                onImagePreviewRequested?.invoke(payload.filePath)
                            }
                            else -> {}
                        }
                    },
                    modifier = Modifier.padding(bottom = spacing.small)
                )
            }

            // 1. 已选中的多模态附件预览栏与云端上传选项
            if (attachments.isNotEmpty()) {
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = spacing.small)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.small),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        attachments.forEachIndexed { index, attach ->
                            if (attach.name.contains("画布快照")) {
                                CanvasSnapshotAttachmentPill(
                                    attachment = attach,
                                    onRemove = {
                                        attachments = attachments.toMutableList().apply { removeAt(index) }
                                    },
                                    onPreview = {
                                        previewSnapshotAttachment = attach
                                    }
                                )
                            } else {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(8.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.clickable {
                                        attach.localUri?.let { uri -> onImagePreviewRequested?.invoke(uri) }
                                    }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        if (attach.mimeType.startsWith("image/")) {
                                            val imageModel: Any? = attach.localUri ?: attach.bytes
                                            if (imageModel != null) {
                                                AsyncImage(
                                                    model = imageModel,
                                                    contentDescription = null,
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .clip(RoundedCornerShape(6.dp)),
                                                    contentScale = ContentScale.Crop
                                                )
                                            } else {
                                                Icon(Icons.Default.Image, null, modifier = Modifier.size(24.dp))
                                            }
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(
                                            text = attach.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "移除附件",
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable {
                                                    attachments = attachments.toMutableList().apply { removeAt(index) }
                                                },
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val maxAttachmentBytes = remember(attachments) {
                        attachments.maxOfOrNull { it.bytes?.size?.toLong() ?: 0L } ?: 0L
                    }
                    val hasLargeAttachment = maxAttachmentBytes >= CLOUD_UPLOAD_THRESHOLD_BYTES

                    // 仅当存在 >= 5MB 的大文件附件时才弹出 Google File API 选项；小文件直接 Base64 嵌入，保持输入栏清爽
                    if (hasLargeAttachment) {
                        Spacer(Modifier.height(4.dp))
                        val formattedMb = ((maxAttachmentBytes / (1024.0 * 1024.0) * 10).toInt() / 10.0)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { preferCloudUpload = !preferCloudUpload }
                        ) {
                            Checkbox(
                                checked = preferCloudUpload,
                                onCheckedChange = { preferCloudUpload = it },
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "优先上传至云端服务 (Google File API)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = "⚠️ 包含大文件 (${formattedMb}MB)，建议云端上传",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. 智能「@」联想浮层面板：动态置于输入框正上方，确保输入文字100%肉眼可见
            if (mentionState != null && mentionState.isMentionMenuVisible) {
                MentionDropdownPanel(
                    state = mentionState,
                    candidates = mentionCandidates,
                    maxHeight = mentionMaxHeight,
                    onDeleteItem = onDeleteMentionItem,
                    hoverPreviewConfig = hoverPreviewConfig,
                    onItemSelected = { selected ->
                        if (isOptimizingPrompt) return@MentionDropdownPanel
                        val docPayload = selected.payload as? MentionPayload.DocPayload
                        if (docPayload != null) {
                            scope.launch {
                                if (!isFileExistsInternal(docPayload.absolutePath)) {
                                    mentionState.closeMenu()
                                    val atIndex = inputText.lastIndexOf('@')
                                    if (atIndex >= 0) {
                                        inputText = inputText.substring(0, atIndex)
                                    }
                                    Toast.show(
                                        "引用的文件已在磁盘被删除，已自动清理缓存",
                                        ToastType.INFO
                                    )
                                } else {
                                    mentionState.attachMention(selected)
                                    val atIndex = inputText.lastIndexOf('@')
                                    if (atIndex >= 0) {
                                        inputText = inputText.substring(0, atIndex)
                                    }
                                }
                            }
                        } else {
                            mentionState.attachMention(selected)
                            val atIndex = inputText.lastIndexOf('@')
                            if (atIndex >= 0) {
                                inputText = inputText.substring(0, atIndex)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                )
            }

            // 2.5 视觉审查意图感知胶囊气泡 (当输入涉及排版/布局且未挂载快照时提示)
            val visualIntentKeywords = remember { setOf("排版", "布局", "界面", "视觉", "重叠", "好看", "效果", "对齐") }
            val hasVisualIntent = remember(inputText, attachments) {
                visualIntentKeywords.any { inputText.contains(it) } && attachments.none { it.name.contains("画布快照") }
            }

            if (config.showCanvasSnapshotAction && onCaptureCanvasSnapshotRequested != null && hasVisualIntent) {
                Surface(
                    modifier = Modifier
                        .padding(bottom = 6.dp)
                        .alpha(if (isOptimizingPrompt) 0.5f else 1f)
                        .clickable(enabled = !isOptimizingPrompt) {
                            onCaptureCanvasSnapshotRequested(CanvasSnapshotMode.OFFSCREEN_COMPOSITE) { newAttach ->
                                attachments = attachments + newAttach
                            }
                        },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.selectedBackground
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "检测到排版视觉咨询，点击一键挂载当前画布截图 📷",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // 2.6 生图意图感知与静默路由提示气泡
            val effectivePresetModel = loadedPresetModel
            val isImageIntent = remember(inputText) {
                ImageGenIntentDetector.isImageGenIntent(inputText)
            }
            val isCurrentNonImageModel = remember(selectedModel) {
                !ImageGenIntentDetector.isImageSpecialized(selectedModel)
            }
            val targetImageModel = remember(effectivePresetModel) {
                ImageGenIntentDetector.resolveTargetModel(effectivePresetModel)
            }

            if (loadedAutoSwitchEnabled && isImageIntent && isCurrentNonImageModel) {
                Surface(
                    modifier = Modifier.padding(bottom = 6.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.9f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.Palette,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                        Text(
                            text = stringResource(Res.string.chat_imagegen_route_hint, targetImageModel.displayName),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            // 2.7 AI 文案优化执行状态提示胶囊
            if (isOptimizingPrompt) {
                Surface(
                    modifier = Modifier.padding(bottom = 6.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.5.dp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = stringResource(Res.string.chat_input_optimizing_status),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            // 3. 自适应多行文本输入框
            OutlinedTextField(
                value = inputText,
                enabled = !isOptimizingPrompt,
                onValueChange = { newText ->
                    inputText = newText
                    if (mentionState != null) {
                        val lastAtIndex = newText.lastIndexOf('@')
                        if (lastAtIndex >= 0) {
                            val textAfterAt = newText.substring(lastAtIndex + 1)
                            if (!textAfterAt.contains('\n')) {
                                mentionState.openMenu(textAfterAt)
                            } else {
                                mentionState.closeMenu()
                            }
                        } else {
                            if (mentionState.isMentionMenuVisible) {
                                mentionState.closeMenu()
                            }
                        }
                    }
                },
                minLines = 2,
                maxLines = 6,
                placeholder = {
                    Text(
                        text = if (config.inputPlaceholder.contains("Ctrl+V")) config.inputPlaceholder else "${config.inputPlaceholder} (输入 @ 引用上下文，支持 Ctrl+V 粘贴截图)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                },
                modifier = Modifier
                    .testTag("chat_input_field")
                    .fillMaxWidth()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            if (mentionState?.isMentionMenuVisible == true) {
                                when (event.key) {
                                    Key.DirectionDown -> {
                                        if (mentionCandidates.isNotEmpty()) {
                                            mentionState.selectedIndex = (mentionState.selectedIndex + 1) % mentionCandidates.size
                                        }
                                        return@onPreviewKeyEvent true
                                    }
                                    Key.DirectionUp -> {
                                        if (mentionCandidates.isNotEmpty()) {
                                            mentionState.selectedIndex = if (mentionState.selectedIndex <= 0) {
                                                mentionCandidates.size - 1
                                            } else {
                                                mentionState.selectedIndex - 1
                                            }
                                        }
                                        return@onPreviewKeyEvent true
                                    }
                                    Key.Enter, Key.Tab -> {
                                        if (mentionCandidates.isNotEmpty() && mentionState.selectedIndex in mentionCandidates.indices) {
                                            val selected = mentionCandidates[mentionState.selectedIndex]
                                            mentionState.attachMention(selected)
                                            val atIndex = inputText.lastIndexOf('@')
                                            if (atIndex >= 0) {
                                                inputText = inputText.substring(0, atIndex)
                                            }
                                            return@onPreviewKeyEvent true
                                        }
                                    }
                                    Key.Escape -> {
                                        mentionState.closeMenu()
                                        return@onPreviewKeyEvent true
                                    }
                                }
                            }
                            if (isGenerating && onStopGeneration != null && event.key == Key.Escape) {
                                onStopGeneration()
                                return@onPreviewKeyEvent true
                            }
                            if (isOptimizingPrompt) {
                                if (event.key == Key.Enter || (event.key == Key.V && (event.isCtrlPressed || event.isMetaPressed))) {
                                    return@onPreviewKeyEvent true
                                }
                            }
                            if (event.key == Key.Enter && !event.isShiftPressed) {
                                performSend()
                                true
                            } else if (event.key == Key.V && (event.isCtrlPressed || event.isMetaPressed)) {
                                pasteImageFromClipboard()
                                false
                            } else false
                        } else false
                    },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.selectedBorder,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
            )

            Spacer(Modifier.height(spacing.small))

            // 3. 底部操作控制栏（动态模型选择器、协议切换器、自定义动作插槽、发送按钮）
            // 采用自适应弹性排版：右侧发送按钮绝对固定保底可见，左侧工具群弹性微滚防溢出
            val isUltraNarrow = containerWidth < 440.dp
            val isNarrow = containerWidth < 560.dp

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 左侧工具群（前置插槽 + 附件按钮 + 模型选择 + 协议选择），超出时支持平滑横向微滚
                val toolRowScrollState = rememberScrollState()
                Box(
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 2.dp)
                            .horizontalScroll(toolRowScrollState),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (isUltraNarrow) 4.dp else spacing.small)
                    ) {
                    // 外部自定义前置动作插槽（如系统人设指令入口、生图预设等）
                    leadingActions()

                    // 合并「@」上下文引用与「添加附件」为「+」快捷菜单
                    val canShowMention = mentionState != null && (mentionCandidates.isNotEmpty() || mentionState.isMentionMenuVisible)
                    if (canShowMention || config.showAttachmentPicker) {
                        AppDropdownMenu(
                            expanded = isPlusMenuExpanded,
                            onDismissRequest = { isPlusMenuExpanded = false },
                            matchAnchorWidth = false,
                            contentWidthDp = 240.dp,
                            title = stringResource(Res.string.chat_input_plus_menu_title),
                            trigger = { _, _ ->
                                AppIconButton(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = stringResource(Res.string.chat_input_plus_menu_tip),
                                    enabled = !isOptimizingPrompt,
                                    onClick = { if (!isOptimizingPrompt) isPlusMenuExpanded = true },
                                    tier = AppIconButtonTier.STANDARD,
                                    tooltip = stringResource(Res.string.chat_input_plus_menu_tip),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            menuContent = { dismiss ->
                                if (canShowMention) {
                                    AppMenuItemRow(
                                        title = stringResource(Res.string.chat_input_menu_mention_title),
                                        subtitle = stringResource(Res.string.chat_input_menu_mention_subtitle),
                                        icon = Icons.Default.AlternateEmail,
                                        onClick = {
                                            dismiss()
                                            val newText = "$inputText@"
                                            inputText = newText
                                            mentionState?.openMenu("")
                                        }
                                    )
                                }
                                if (config.showAttachmentPicker) {
                                    AppMenuItemRow(
                                        title = stringResource(Res.string.chat_input_menu_attach_title),
                                        subtitle = stringResource(Res.string.chat_input_menu_attach_subtitle),
                                        icon = Icons.Default.AttachFile,
                                        onClick = {
                                            dismiss()
                                            filePicker()
                                        }
                                    )
                                }
                            }
                        )
                    }

                    // 画布快照多模态挂载按钮 (📷)
                    if (config.showCanvasSnapshotAction && onCaptureCanvasSnapshotRequested != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.height(32.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    onCaptureCanvasSnapshotRequested(CanvasSnapshotMode.OFFSCREEN_COMPOSITE) { newAttach ->
                                        attachments = attachments + newAttach
                                    }
                                },
                                enabled = !isCapturingCanvasSnapshot && !isOptimizingPrompt,
                                modifier = Modifier.size(32.dp).tip("挂载当前画布多模态截图 (纯净整页合成)")
                            ) {
                                if (isCapturingCanvasSnapshot) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.PhotoCamera,
                                        contentDescription = "挂载画布快照",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            AppDropdownMenu(
                                expanded = isSnapshotMenuExpanded,
                                onDismissRequest = { isSnapshotMenuExpanded = false },
                                matchAnchorWidth = false,
                                contentWidthDp = 260.dp,
                                title = "画布快照模式",
                                trigger = { _, _ ->
                                    Icon(
                                        Icons.Default.KeyboardArrowDown,
                                        contentDescription = "切换快照模式",
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .clickable(enabled = !isOptimizingPrompt) { isSnapshotMenuExpanded = true }
                                            .tip("切换快照模式"),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isOptimizingPrompt) 0.3f else 0.7f)
                                    )
                                },
                                menuContent = { dismiss ->
                                    AppMenuItemRow(
                                        title = "纯净整页合成",
                                        subtitle = "100% 原始分辨率 · 无辅助线",
                                        icon = Icons.Default.Screenshot,
                                        onClick = {
                                            dismiss()
                                            onCaptureCanvasSnapshotRequested(CanvasSnapshotMode.OFFSCREEN_COMPOSITE) { newAttach ->
                                                attachments = attachments + newAttach
                                            }
                                        }
                                    )
                                    AppMenuItemRow(
                                        title = "当前视口截图",
                                        subtitle = "所见即所得 · 包含缩放视口",
                                        icon = Icons.Default.PhotoCamera,
                                        onClick = {
                                            dismiss()
                                            onCaptureCanvasSnapshotRequested(CanvasSnapshotMode.VIEWPORT_CLIP) { newAttach ->
                                                attachments = attachments + newAttach
                                            }
                                        }
                                    )
                                }
                            )
                        }
                    }

                    // 技能状态药丸与手动切换 (Spec-to-View 意图自动探测，对齐旗舰自适应尺寸规范)
                    SkillSelectorPill(
                        skills = allSkills,
                        enabledSkillIds = enabledSkillIds,
                        onToggleSkill = onToggleSkill,
                        onRefreshSkills = onRefreshSkills,
                        onOpenSkillsDirectory = onOpenSkillsDirectory,
                        activeSkills = activeSkills,
                        currentMode = skillMode,
                        onModeChanged = onSkillModeChanged,
                        isIconOnly = isUltraNarrow
                    )

                    // 动态模型选择器（对齐公用旗舰 DropdownMenu 下拉卡片菜单）
                    if (config.showModelSelector) {
                        var modelBtnWidthPx by remember { mutableStateOf(0) }
                        Box(modifier = Modifier.onGloballyPositioned { modelBtnWidthPx = it.size.width }) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .alpha(if (isOptimizingPrompt) 0.5f else 1f)
                                    .clickable(enabled = !isOptimizingPrompt) { isModelMenuExpanded = true }
                                    .tip("选择 AI 模型 (当前: ${selectedModel.displayName})")
                            ) {
                                if (isUltraNarrow) {
                                    Box(
                                        modifier = Modifier.size(32.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.SmartToy,
                                            contentDescription = "模型",
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                } else {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = if (isNarrow) {
                                                selectedModel.displayName.replace("Gemini ", "").replace("Experimental", "Exp")
                                            } else {
                                                selectedModel.displayName
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Spacer(Modifier.width(2.dp))
                                        Icon(
                                            Icons.Default.KeyboardArrowDown,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }

                            val modelBtnWidthDp = with(LocalDensity.current) { modelBtnWidthPx.toDp() }
                            CommonModelSelectionMenu(
                                expanded = isModelMenuExpanded,
                                selectedModel = selectedModel,
                                onModelSelected = onModelSelected,
                                onDismissRequest = { isModelMenuExpanded = false },
                                anchorWidth = modelBtnWidthDp,
                                modifier = Modifier.matchParentSize()
                            )
                        }
                    }

                    // 思考模式切换器（紧邻模型选择器，仅当模型支持思考时展现）
                    CommonThinkingLevelSelector(
                        selectedModel = selectedModel,
                        currentLevel = currentThinkingLevel,
                        onLevelSelected = onThinkingLevelSelected,
                        useShortLabel = true,
                        isIconOnly = isUltraNarrow,
                        enabled = !isOptimizingPrompt,
                        offset = DpOffset(0.dp, (-8).dp)
                    )

                    // 输入文案 AI 优化图标按钮
                    if (onOptimizePrompt != null) {
                        if (isOptimizingPrompt) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .tip(stringResource(Res.string.chat_input_optimizing_tip)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            AppIconButton(
                                imageVector = Icons.Default.AutoFixHigh,
                                contentDescription = stringResource(Res.string.chat_input_optimize_cd),
                                enabled = inputText.isNotBlank() && !isGenerating && !isOptimizingPrompt,
                                tier = AppIconButtonTier.STANDARD,
                                tooltip = stringResource(Res.string.chat_input_optimize_tip),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                onClick = {
                                    scope.launch {
                                        isOptimizingPrompt = true
                                        isPlusMenuExpanded = false
                                        isModelMenuExpanded = false
                                        isSnapshotMenuExpanded = false
                                        mentionState?.closeMenu()
                                        try {
                                            val optimized = onOptimizePrompt(inputText)
                                            if (!optimized.isNullOrBlank()) {
                                                inputText = optimized
                                                Toast.show("输入文案已优化", ToastType.SUCCESS)
                                            }
                                        } catch (e: Exception) {
                                            Toast.show("文案优化失败: ${e.message ?: "未知错误"}", ToastType.ERROR)
                                        } finally {
                                            isOptimizingPrompt = false
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                if (toolRowScrollState.maxValue > 0) {
                    HorizontalScrollbarAdapter(
                        scrollState = toolRowScrollState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                    )
                }
            }

                Spacer(Modifier.width(spacing.small))

                // 右侧工具群（外部后置插槽 + 发送按钮），绝对常驻保底展示，绝不被溢出挤压
                Row(
                    modifier = Modifier.wrapContentWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    trailingActions()

                    if (isGenerating && onStopGeneration != null) {
                        Button(
                            onClick = { onStopGeneration() },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.height(34.dp).tip("中止本次 AI 生成 (Esc)")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "中止",
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "中止",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else {
                        Button(
                            onClick = { performSend() },
                            enabled = canSend,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            modifier = Modifier.height(34.dp).tip("发送消息 (Enter)")
                        ) {
                            if (isGenerating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "发送",
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(text = "发送", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 画布快照高清大图预览弹窗
        previewSnapshotAttachment?.let { snapshot ->
            CanvasSnapshotPreviewDialog(
                attachment = snapshot,
                onDismiss = { previewSnapshotAttachment = null }
            )
        }

        // 外部文件拖拽悬停全域遮罩
        DropOverlayBox(
            visible = isDropHovering,
            modifier = Modifier.matchParentSize()
        )
    }
}
}
