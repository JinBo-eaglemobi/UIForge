package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewQuilt
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.extend.copyOnClick
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.model.font.BitmapFontIndexItem
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.BlockRelation
import com.uiforge.model.ui.CommonElementProperties
import com.uiforge.model.ui.TextStyled
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.createDefaultPropertiesForType
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.DropdownInputField
import com.uiforge.ui.component.InspectorPropRow
import com.uiforge.ui.component.InspectorSectionHeader
import com.uiforge.ui.component.LocalPropertyEditTransaction
import com.uiforge.ui.component.NumberOutlinedTextField
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.component.getDisplayNameRes
import com.uiforge.ui.component.getIcon
import com.uiforge.service.controller.ControllerLogicEngine
import com.uiforge.ui.uistudio.component.property.CommonPropertiesSection
import com.uiforge.ui.uistudio.component.property.UIStudioGearsSection
import com.uiforge.ui.uistudio.component.property.UIStudioRelationsSection
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.*
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.compose.resources.stringResource
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.UIStudioViewModel
import com.uiforge.ui.uistudio.component.property.UIStudioSpecificProperties
import com.uiforge.utils.findBlockById

/**
 * UI Studio 右侧属性检查器面板组件。
 *
 * 宽度由外部动态控制，支持用户拖拽分割线自由调整宽度。
 * 提供当前选中图元或选中素材的尺寸坐标动态编辑、组件类型切换、提示词修改、一键透明去背等功能。
 *
 * @param viewModel UI Studio 核心 ViewModel
 * @param templateRepo 模板工程仓储
 * @param modifier 外部修饰符
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UIStudioPropertyPanel(
    viewModel: UIStudioViewModel,
    modifier: Modifier = Modifier,
    templateRepo: TemplateRepository = remember { TemplateRepository() }
) {
    val spacing = LocalAppSpacing.current
    val dynamicBodyStyle = if (spacing.isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
    val dynamicTitleStyle = if (spacing.isCompact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium
    val dynamicChipStyle = if (spacing.isCompact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
    val state = viewModel.state
    val selectedId = state.selectedBlockId
    val selectedAsset = state.selectedAsset

    val bitmapFontList by viewModel.bitmapFonts.fonts.collectAsState()
    val bitmapFontIndexes = remember(bitmapFontList) {
        bitmapFontList.map { BitmapFontIndexItem(it.id, it.name, it.mode, it.glyphs.size) }
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier.fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(spacing.medium)
        ) {
            // 顶部面板 Header：标题
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = when {
                        selectedAsset != null && selectedId == null -> Icons.Default.Collections
                        selectedId != null -> Icons.Default.Tune
                        else -> Icons.AutoMirrored.Filled.ViewQuilt
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(spacing.iconLargeSize)
                )
                Text(
                    text = when {
                        selectedAsset != null && selectedId == null -> "素材详情"
                        selectedId != null -> "组件属性"
                        state.currentView != null -> "视图页面属性"
                        else -> "工作台属性"
                    },
                    style = dynamicTitleStyle.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(spacing.medium))

            // 挂载高频拖拽 / 滑块属性编辑事务钩子：拖动期间仅实时预览，松手后再统一入栈并标脏
            val propertyEditTransaction = remember(viewModel) {
                Pair(
                    { viewModel.canvasEditor.beginHistoryTransaction("调整组件属性") },
                    { viewModel.canvasEditor.commitHistoryTransaction() }
                )
            }
            DisposableEffect(viewModel) {
                onDispose {
                    if (viewModel.canvasEditor.isHistoryTransactionActive) {
                        viewModel.canvasEditor.commitHistoryTransaction()
                    }
                }
            }

            CompositionLocalProvider(LocalPropertyEditTransaction provides propertyEditTransaction) {
            // 属性内容展示区域
            if (selectedAsset != null && selectedId == null) {
                // 选中素材库素材卡片时的详情面板
                val isMatting = state.isMattingAsset && state.mattingAssetHash == selectedAsset.hash
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing.medium)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                        shape = AppShapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(spacing.medium),
                            verticalArrangement = Arrangement.spacedBy(spacing.small)
                        ) {
                            Text(
                                text = selectedAsset.name,
                                style = dynamicTitleStyle.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("素材 Hash", style = dynamicBodyStyle, color = MaterialTheme.colorScheme.outline)
                                Text(
                                    selectedAsset.hash,
                                    style = dynamicBodyStyle,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.copyOnClick(selectedAsset.hash, "已复制素材 Hash")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("原始尺寸", style = dynamicBodyStyle, color = MaterialTheme.colorScheme.outline)
                                Text("${selectedAsset.width} × ${selectedAsset.height}", style = dynamicBodyStyle, fontFamily = FontFamily.Monospace)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("分类", style = dynamicBodyStyle, color = MaterialTheme.colorScheme.outline)
                                Text(selectedAsset.category.ifBlank { "默认" }, style = dynamicBodyStyle)
                            }
                        }
                    }

                    // 核心功能：一键去除背景生成透明图片
                    AppButton(
                        text = if (isMatting) "正在抠图去背..." else "🪄 一键去除背景 (生成透明图)",
                        onClick = { viewModel.assetLibrary.removeAssetBackground(selectedAsset.hash) },
                        enabled = !isMatting,
                        isLoading = isMatting,
                        tier = AppButtonTier.STANDARD,
                        variant = AppButtonVariant.TONAL,
                        tooltip = "调用本地 Python rembg 高清抠图引擎，彻底去除背景并生成透明 PNG 图片",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else if (selectedId == null) {
                // 默认展示主视图（页面）信息卡片；当未打开任何页面时显示空状态
                val currentView = state.currentView
                if (currentView != null) {
                    UIStudioMainViewInspector(
                        view = currentView,
                        viewModel = viewModel,
                        templateRepo = templateRepo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ViewQuilt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                modifier = Modifier.size(spacing.iconStandardSize)
                            )
                            Text(
                                text = "未打开任何视图界面",
                                style = dynamicBodyStyle,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            } else {
                // 已选中组件：动态编辑属性（尺寸、坐标、类型、名称）
                val currentView = state.currentView
                val selectedBlock = currentView?.blocks?.findBlockById(selectedId) as? UIStudioBlock

                if (selectedBlock != null) {
                    val scrollState = rememberScrollState()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(end = spacing.medium + spacing.extraSmall)
                                .verticalScroll(scrollState),
                            verticalArrangement = Arrangement.spacedBy(spacing.medium)
                        ) {
                        // 1. 基础信息段 (InspectorSectionHeader + 扁平两列无框流式行)
                        var isBasicExpanded by remember { mutableStateOf(true) }
                        InspectorSectionHeader(
                            title = "基础信息",
                            isExpanded = isBasicExpanded,
                            onToggle = { isBasicExpanded = !isBasicExpanded }
                        )

                        if (isBasicExpanded) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing),
                                modifier = Modifier.fillMaxWidth().padding(bottom = spacing.inspectorRowSpacing)
                            ) {
                                // 行 1：组件名称 (直接复用 SelectAllOutlinedTextField，回车或失焦直接保存)
                                var nameText by remember(selectedBlock.id) { mutableStateOf(selectedBlock.id) }
                                InspectorPropRow(
                                    label = "组件名称",
                                    tooltip = "修改组件唯一标识符 ID (回车或失焦自动保存)"
                                ) {
                                    SelectAllOutlinedTextField(
                                        value = nameText,
                                        onValueChange = { nameText = it },
                                        singleLine = true,
                                        onEnterConfirm = {
                                            val trimmed = nameText.trim()
                                            if (trimmed.isNotBlank() && trimmed != selectedBlock.id) {
                                                viewModel.canvasEditor.renameBlock(selectedBlock.id, trimmed, templateRepo)
                                            }
                                        },
                                        onBlurConfirm = {
                                            val trimmed = nameText.trim()
                                            if (trimmed.isNotBlank() && trimmed != selectedBlock.id) {
                                                viewModel.canvasEditor.renameBlock(selectedBlock.id, trimmed, templateRepo)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                // 行 2：组件类型 (图层类型在右侧属性面板一律只读，页面扩展类型请在视图页面属性中设置)
                                InspectorPropRow(
                                    label = "组件类型",
                                    tooltip = stringResource(Res.string.property_type_subcomponent_readonly_tip)
                                ) {
                                    val typeItems = UIBlockType.entries.map {
                                        it to stringResource(it.getDisplayNameRes())
                                    }
                                    val currentTypeLabel = typeItems.find { it.first == selectedBlock.type }?.second
                                        ?: stringResource(selectedBlock.type.getDisplayNameRes())
                                    DropdownInputField(
                                        value = currentTypeLabel,
                                        onValueChange = {},
                                        items = typeItems,
                                        onItemSelected = {},
                                        itemLabel = { it.second },
                                        isSelected = { it.first == selectedBlock.type },
                                        itemIcon = { it.first.getIcon() },
                                        leadingIcon = selectedBlock.type.getIcon(),
                                        readOnly = true,
                                        enabled = false,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                // 行 3：导出初始可见性（仅影响导出数据，与图层面板画布显隐相互独立）
                                val exportVisible = selectedBlock.properties?.common?.visible ?: true
                                val toggleExportVisibility = {
                                    val currentCommon = selectedBlock.properties?.common ?: CommonElementProperties()
                                    val newProps = updateBlockPropertiesCommon(
                                        selectedBlock.properties,
                                        selectedBlock.type,
                                        currentCommon.copy(visible = !exportVisible)
                                    )
                                    viewModel.canvasEditor.updateBlockProperties(selectedBlock.id, newProps, templateRepo)
                                }
                                InspectorPropRow(
                                    label = stringResource(Res.string.visible_checkbox),
                                    modifier = Modifier.tip("导出 UI 组件初始可见性（仅影响导出数据，与图层面板画布显隐眼睛相互独立）")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clickable { toggleExportVisibility() }
                                    ) {
                                        Checkbox(
                                            checked = exportVisible,
                                            onCheckedChange = { toggleExportVisibility() }
                                        )
                                        Spacer(modifier = Modifier.width(spacing.extraSmall))
                                        Text(stringResource(Res.string.visible_checkbox), style = dynamicBodyStyle)
                                    }
                                }
                            }
                        }

                        // 2. 几何坐标与尺寸 (X, Y, W, H 与 双轴独立缩放，支持鼠标水平滑动与滚轮微调)
                        // 组件基准切片尺寸与双轴缩放状态计算 (范围 0.0 ~ 1.0)（哈希引用模型：按素材哈希唯一联动）
                        val matchingAsset = remember(selectedBlock.id, selectedBlock.url, viewModel.state.assetLibrary.items) {
                            viewModel.state.assetLibrary.items.find {
                                it.name == selectedBlock.id ||
                                (selectedBlock.url != null && it.hash == selectedBlock.url)
                            }
                        }
                        // 独立缩放 Transform 状态 (独立于 bounds 宽高)
                        val currentScaleX = (kotlin.math.round(selectedBlock.effectiveScaleX * 100f) / 100f)
                        val currentScaleY = (kotlin.math.round(selectedBlock.effectiveScaleY * 100f) / 100f)
                        val currentOpacity = (kotlin.math.round(selectedBlock.effectiveOpacity * 100f) / 100f)

                        var scaleXText by remember(selectedBlock.id, selectedBlock.effectiveScaleX) {
                            val i = currentScaleX.toInt()
                            mutableStateOf(if (currentScaleX == i.toFloat()) i.toString() else currentScaleX.toString())
                        }
                        var scaleYText by remember(selectedBlock.id, selectedBlock.effectiveScaleY) {
                            val i = currentScaleY.toInt()
                            mutableStateOf(if (currentScaleY == i.toFloat()) i.toString() else currentScaleY.toString())
                        }
                        var opacityText by remember(selectedBlock.id, selectedBlock.effectiveOpacity) {
                            val i = currentOpacity.toInt()
                            mutableStateOf(if (currentOpacity == i.toFloat()) i.toString() else currentOpacity.toString())
                        }

                        // 2. 几何坐标与尺寸 (扁平流式排版，统一无框设计)
                        var isTransformExpanded by remember { mutableStateOf(true) }
                        InspectorSectionHeader(
                            title = "几何变换",
                            isExpanded = isTransformExpanded,
                            onToggle = { isTransformExpanded = !isTransformExpanded },
                            trailingContent = {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(spacing.inspectorFieldCornerRadius),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(spacing.inspectorFieldCornerRadius))
                                        .clickable {
                                            viewModel.canvasEditor.resetBlockBoundsToOriginalSize(
                                                selectedBlock.id,
                                                templateRepo
                                            )
                                        }
                                        .padding(horizontal = spacing.small, vertical = 2.dp)
                                        .tip("一键将宽 W 和高 H 复位为图片原本的真实物理像素尺寸")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(spacing.inspectorControlGap)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AspectRatio,
                                            contentDescription = null,
                                            modifier = Modifier.size(spacing.iconMicroSize),
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                        Text(
                                            text = "原图",
                                            style = dynamicChipStyle.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }

                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    shape = RoundedCornerShape(spacing.inspectorFieldCornerRadius),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(spacing.inspectorFieldCornerRadius))
                                        .clickable {
                                            scaleXText = "1"
                                            scaleYText = "1"
                                            opacityText = "1"
                                            viewModel.viewport.resetBlockTransform(
                                                selectedBlock.id,
                                                templateRepo
                                            )
                                        }
                                        .padding(horizontal = spacing.small, vertical = 2.dp)
                                        .tip("一键重置双轴缩放因数与透明度为 1.0 原寸")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(spacing.inspectorControlGap)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.RestartAlt,
                                            contentDescription = null,
                                            modifier = Modifier.size(spacing.iconMicroSize),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "还原 1.0",
                                            style = dynamicChipStyle.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        )

                        if (isTransformExpanded) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing),
                                modifier = Modifier.fillMaxWidth().padding(bottom = spacing.inspectorRowSpacing)
                            ) {

                                // 若本页面未声明宽高 (<= 0)，按优先级回退：引用页面声明的宽高 -> 关联图片素材自身的宽高
                                val referencedPage = selectedBlock.targetPageId
                                    ?.takeIf { it.isNotBlank() }
                                    ?.let { pid -> state.project?.studioPages?.find { it.id == pid } }
                                val blockAsset = selectedBlock.url
                                    ?.takeIf { it.isNotBlank() }
                                    ?.let { hash -> viewModel.assetLibrary.findAssetByHash(hash) }
                                val effectiveWidth = when {
                                    selectedBlock.bounds.width > 0f -> selectedBlock.bounds.width
                                    (referencedPage?.width ?: 0f) > 0f -> referencedPage!!.width
                                    (blockAsset?.width ?: 0) > 0 -> blockAsset!!.width.toFloat()
                                    else -> selectedBlock.bounds.width
                                }
                                val effectiveHeight = when {
                                    selectedBlock.bounds.height > 0f -> selectedBlock.bounds.height
                                    (referencedPage?.height ?: 0f) > 0f -> referencedPage!!.height
                                    (blockAsset?.height ?: 0) > 0 -> blockAsset!!.height.toFloat()
                                    else -> selectedBlock.bounds.height
                                }

                                // 第 1 行：位置
                                var posXText by remember(selectedBlock.id, selectedBlock.bounds.left) {
                                    val v = selectedBlock.bounds.left
                                    val r = kotlin.math.round(v * 100f) / 100f
                                    mutableStateOf(if (r % 1f == 0f) r.toInt().toString() else r.toString())
                                }
                                var posYText by remember(selectedBlock.id, selectedBlock.bounds.top) {
                                    val v = selectedBlock.bounds.top
                                    val r = kotlin.math.round(v * 100f) / 100f
                                    mutableStateOf(if (r % 1f == 0f) r.toInt().toString() else r.toString())
                                }
                                InspectorPropRow(label = "位置") {
                                    NumberOutlinedTextField(
                                        value = posXText,
                                        onValueChange = {
                                            posXText = it
                                            val newLeft = it.toFloatOrNull()
                                            if (newLeft != null) {
                                                viewModel.canvasEditor.updateBlockBounds(
                                                    selectedBlock.id,
                                                    newLeft,
                                                    selectedBlock.bounds.top,
                                                    effectiveWidth,
                                                    effectiveHeight,
                                                    templateRepo
                                                )
                                            }
                                        },
                                        prefixTag = "X",
                                        isFloat = true,
                                        modifier = Modifier.weight(1f).tip("水平坐标 X (px)")
                                    )
                                    NumberOutlinedTextField(
                                        value = posYText,
                                        onValueChange = {
                                            posYText = it
                                            val newTop = it.toFloatOrNull()
                                            if (newTop != null) {
                                                viewModel.canvasEditor.updateBlockBounds(
                                                    selectedBlock.id,
                                                    selectedBlock.bounds.left,
                                                    newTop,
                                                    effectiveWidth,
                                                    effectiveHeight,
                                                    templateRepo
                                                )
                                            }
                                        },
                                        prefixTag = "Y",
                                        isFloat = true,
                                        modifier = Modifier.weight(1f).tip("垂直坐标 Y (px)")
                                    )
                                }

                                // 第 2 行：尺寸
                                var widthText by remember(selectedBlock.id, effectiveWidth) {
                                    val v = effectiveWidth
                                    val r = kotlin.math.round(v * 100f) / 100f
                                    mutableStateOf(if (r % 1f == 0f) r.toInt().toString() else r.toString())
                                }
                                var heightText by remember(selectedBlock.id, effectiveHeight) {
                                    val v = effectiveHeight
                                    val r = kotlin.math.round(v * 100f) / 100f
                                    mutableStateOf(if (r % 1f == 0f) r.toInt().toString() else r.toString())
                                }
                                InspectorPropRow(label = "尺寸") {
                                    NumberOutlinedTextField(
                                        value = widthText,
                                        onValueChange = {
                                            widthText = it
                                            val newW = it.toFloatOrNull()
                                            if (newW != null && newW > 0) {
                                                viewModel.canvasEditor.updateBlockBounds(
                                                    selectedBlock.id,
                                                    selectedBlock.bounds.left,
                                                    selectedBlock.bounds.top,
                                                    newW,
                                                    effectiveHeight,
                                                    templateRepo
                                                )
                                            }
                                        },
                                        prefixTag = "W",
                                        isFloat = true,
                                        modifier = Modifier.weight(1f).tip("宽度 W (px)")
                                    )
                                    NumberOutlinedTextField(
                                        value = heightText,
                                        onValueChange = {
                                            heightText = it
                                            val newH = it.toFloatOrNull()
                                            if (newH != null && newH > 0) {
                                                viewModel.canvasEditor.updateBlockBounds(
                                                    selectedBlock.id,
                                                    selectedBlock.bounds.left,
                                                    selectedBlock.bounds.top,
                                                    effectiveWidth,
                                                    newH,
                                                    templateRepo
                                                )
                                            }
                                        },
                                        prefixTag = "H",
                                        isFloat = true,
                                        modifier = Modifier.weight(1f).tip("高度 H (px)")
                                    )
                                }

                                // 第 3 行：缩放
                                InspectorPropRow(label = "缩放") {
                                    NumberOutlinedTextField(
                                        value = scaleXText,
                                        onValueChange = { input ->
                                            scaleXText = input
                                            val scaleVal = input.toFloatOrNull()
                                            if (scaleVal != null) {
                                                val clamped = scaleVal.coerceIn(0.0f, 1.0f)
                                                val inTx = viewModel.canvasEditor.isHistoryTransactionActive
                                                if (!inTx && kotlin.math.abs(selectedBlock.effectiveScaleX - clamped) >= 1e-4f) {
                                                    viewModel.canvasEditor.saveSnapshot("调整组件缩放")
                                                }
                                                viewModel.viewport.updateBlockScale(
                                                    selectedBlock.id,
                                                    clamped,
                                                    selectedBlock.scaleY,
                                                    templateRepo,
                                                    recordHistory = !inTx
                                                )
                                            }
                                        },
                                        prefixTag = "X",
                                        isFloat = true,
                                        step = 0.05f,
                                        minVal = 0.0f,
                                        maxVal = 1.0f,
                                        modifier = Modifier.weight(1f).tip("X 轴独立缩放因数 (0.0~1.0)")
                                    )
                                    NumberOutlinedTextField(
                                        value = scaleYText,
                                        onValueChange = { input ->
                                            scaleYText = input
                                            val scaleVal = input.toFloatOrNull()
                                            if (scaleVal != null) {
                                                val clamped = scaleVal.coerceIn(0.0f, 1.0f)
                                                val inTx = viewModel.canvasEditor.isHistoryTransactionActive
                                                if (!inTx && kotlin.math.abs(selectedBlock.effectiveScaleY - clamped) >= 1e-4f) {
                                                    viewModel.canvasEditor.saveSnapshot("调整组件缩放")
                                                }
                                                viewModel.viewport.updateBlockScale(
                                                    selectedBlock.id,
                                                    selectedBlock.scaleX,
                                                    clamped,
                                                    templateRepo,
                                                    recordHistory = !inTx
                                                )
                                            }
                                        },
                                        prefixTag = "Y",
                                        isFloat = true,
                                        step = 0.05f,
                                        minVal = 0.0f,
                                        maxVal = 1.0f,
                                        modifier = Modifier.weight(1f).tip("Y 轴独立缩放因数 (0.0~1.0)")
                                    )
                                }

                                // 第 4 行：不透明度
                                InspectorPropRow(label = "不透明度", tooltip = "不透明度 (0.0~1.0)") {
                                    NumberOutlinedTextField(
                                        value = opacityText,
                                        onValueChange = { input ->
                                            opacityText = input
                                            val opVal = input.toFloatOrNull()
                                            if (opVal != null) {
                                                val clamped = opVal.coerceIn(0.0f, 1.0f)
                                                val inTx = viewModel.canvasEditor.isHistoryTransactionActive
                                                if (!inTx && kotlin.math.abs(selectedBlock.effectiveOpacity - clamped) >= 1e-4f) {
                                                    viewModel.canvasEditor.saveSnapshot("调整组件不透明度")
                                                }
                                                viewModel.viewport.updateBlockOpacity(
                                                    selectedBlock.id,
                                                    clamped,
                                                    templateRepo,
                                                    recordHistory = !inTx
                                                )
                                            }
                                        },
                                        isFloat = true,
                                        step = 0.05f,
                                        minVal = 0.0f,
                                        maxVal = 1.0f,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }

                        // 3. 组件专属属性配置 (Component Specific Properties)
                        var isSpecificExpanded by remember { mutableStateOf(true) }
                        InspectorSectionHeader(
                            title = "${stringResource(selectedBlock.type.getDisplayNameRes())} 专属配置",
                            isExpanded = isSpecificExpanded,
                            onToggle = { isSpecificExpanded = !isSpecificExpanded }
                        )

                        if (isSpecificExpanded) {
                            val allPageIds = remember(state.project?.studioPages) {
                                state.project?.studioPages?.map { it.id } ?: emptyList()
                            }
                            val currentControllerNames = remember(currentView.controllers) {
                                currentView.controllers.mapNotNull {
                                    it["name"]?.jsonPrimitive?.contentOrNull?.takeIf { name -> name.isNotBlank() }
                                }
                            }
                            val availableAssetPaths = remember(viewModel.state.assetLibrary.items) {
                                viewModel.state.assetLibrary.items.mapNotNull {
                                    it.relativePath.ifBlank { it.hash }.takeIf { path -> path.isNotBlank() }
                                }
                            }
                            val boundAssetItem = remember(selectedBlock.url, viewModel.state.assetLibrary.items) {
                                selectedBlock.url?.takeIf { it.isNotBlank() }?.let { hash ->
                                    viewModel.assetLibrary.findAssetByHash(hash)
                                }
                            }
                            val assetDisplayPath = remember(boundAssetItem) {
                                boundAssetItem?.let { asset ->
                                    val fileName = asset.relativePath.substringAfterLast('/').substringAfterLast('\\')
                                    "assets/$fileName"
                                }
                            }
                            val resolveAssetHash: (String) -> String? = remember(viewModel.state.assetLibrary.items) {
                                { input: String ->
                                    val cleanInput = input.trim().replace('\\', '/')
                                    if (cleanInput.isEmpty()) {
                                        null
                                    } else {
                                        val targetFileName = cleanInput.substringAfterLast('/')
                                        viewModel.state.assetLibrary.items.find { item ->
                                            val itemRelative = item.relativePath.trim().replace('\\', '/')
                                            val itemFileName = itemRelative.substringAfterLast('/')
                                            item.hash.equals(cleanInput, ignoreCase = true) ||
                                                itemRelative.equals(cleanInput, ignoreCase = true) ||
                                                "assets/$itemFileName".equals(cleanInput, ignoreCase = true) ||
                                                cleanInput.equals("assets/${item.name}", ignoreCase = true) ||
                                                itemFileName.equals(cleanInput, ignoreCase = true) ||
                                                itemFileName.equals(targetFileName, ignoreCase = true) ||
                                                item.name.equals(cleanInput, ignoreCase = true) ||
                                                item.name.equals(targetFileName, ignoreCase = true)
                                        }?.hash
                                    }
                                }
                            }
                            UIStudioSpecificProperties(
                                block = selectedBlock,
                                onPropertiesChanged = { updatedProps ->
                                    viewModel.canvasEditor.updateBlockProperties(selectedBlock.id, updatedProps, templateRepo)
                                },
                                blockUrl = selectedBlock.url,
                                onBlockUrlChanged = { newUrl ->
                                    viewModel.canvasEditor.updateBlockImageBinding(selectedBlock.id, newUrl)
                                },
                                assetDisplayPath = assetDisplayPath,
                                resolveAssetHash = resolveAssetHash,
                                availablePages = allPageIds,
                                availableControllers = currentControllerNames,
                                availableAssetPaths = availableAssetPaths,
                                draggedPageId = state.draggedPageId,
                                draggedAssetHash = state.draggedAssetHash,
                                dragCursorPosition = state.dragCursorPosition,
                                onOpenEditListData = {
                                    viewModel.canvasEditor.openEditListDataDialog(selectedBlock.id)
                                },
                                bitmapFonts = bitmapFontIndexes,
                                onOpenBitmapFontManager = {
                                    viewModel.bitmapFonts.openManagerDialog((selectedBlock.properties as? TextStyled)?.fontId?.takeIf { it.isNotBlank() })
                                }
                            )
                        }

                        // 若该组件引用了平级视图页面，提供一键直达或缺失补齐入口
                        val refPageId = selectedBlock.targetPageId?.takeIf { it.isNotBlank() }
                        val boundPage = remember(selectedBlock.id, refPageId, state.project?.studioPages) {
                            refPageId?.let { id -> state.project?.studioPages?.find { it.id == id } }
                        }
                        if (refPageId != null) {
                            Spacer(modifier = Modifier.height(spacing.extraSmall))
                            if (boundPage != null) {
                                OutlinedButton(
                                    onClick = { viewModel.pageManager.openViewTab(boundPage.id) },
                                    shape = AppShapes.medium,
                                    modifier = Modifier.fillMaxWidth().tip("打开该组件引用的独立视图进行精细排版")
                                ) {
                                    Icon(Icons.Default.Layers, contentDescription = "Open Bound Page", modifier = Modifier.size(spacing.iconCompactSize))
                                    Spacer(modifier = Modifier.width(spacing.extraSmall))
                                    Text("进入引用视图 (${boundPage.id})", style = dynamicBodyStyle)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { viewModel.pageManager.openNewViewDialog(initialName = refPageId) },
                                    shape = AppShapes.medium,
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                    modifier = Modifier.fillMaxWidth().tip("引用的视图不存在，点击打开新建视图窗口补齐该缺失页面")
                                ) {
                                    Icon(Icons.Default.Warning, contentDescription = "Missing Bound Page", modifier = Modifier.size(spacing.iconCompactSize))
                                    Spacer(modifier = Modifier.width(spacing.extraSmall))
                                    Text("缺失引用视图 ($refPageId)", style = dynamicBodyStyle)
                                }
                            }
                        }

                        // 若该组件引用了图片素材（url），与引用视图一致展示直达或缺失提示入口
                        val refAssetHash = selectedBlock.url?.takeIf { it.isNotBlank() }
                        val boundAsset = remember(selectedBlock.id, refAssetHash, viewModel.state.assetLibrary.items) {
                            refAssetHash?.let { hash -> viewModel.state.assetLibrary.items.find { it.hash == hash } }
                        }
                        if (refAssetHash != null) {
                            val copyToClipboard = rememberClipboardAction()
                            Spacer(modifier = Modifier.height(spacing.extraSmall))
                            if (boundAsset != null) {
                                OutlinedButton(
                                    onClick = { viewModel.assetLibrary.revealAssetInExplorer(boundAsset) },
                                    shape = AppShapes.medium,
                                    modifier = Modifier.fillMaxWidth().tip(
                                        stringResource(Res.string.property_image_ref_open_tip, refAssetHash, boundAsset.relativePath)
                                    )
                                ) {
                                    Icon(
                                        Icons.Default.FolderOpen,
                                        contentDescription = null,
                                        modifier = Modifier.size(spacing.iconCompactSize)
                                    )
                                    Spacer(modifier = Modifier.width(spacing.extraSmall))
                                    Text(
                                        text = stringResource(Res.string.property_image_ref_open, boundAsset.relativePath),
                                        style = dynamicBodyStyle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                val missingCopiedMsg = stringResource(Res.string.property_image_ref_copied, refAssetHash)
                                OutlinedButton(
                                    onClick = { copyToClipboard(refAssetHash, missingCopiedMsg) },
                                    shape = AppShapes.medium,
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                    modifier = Modifier.fillMaxWidth().tip(
                                        stringResource(Res.string.property_image_ref_missing_tip, refAssetHash)
                                    )
                                ) {
                                    Icon(
                                        Icons.Default.Warning,
                                        contentDescription = null,
                                        modifier = Modifier.size(spacing.iconCompactSize)
                                    )
                                    Spacer(modifier = Modifier.width(spacing.extraSmall))
                                    Text(
                                        text = stringResource(Res.string.property_image_ref_missing, refAssetHash),
                                        style = dynamicBodyStyle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // 4. 关联规则配置 (UIStudioRelationsSection)
                        val availableTargets = remember(currentView?.blocks, selectedBlock.id) {
                            val allBlocks = mutableListOf<UIStudioBlock>()
                            fun collect(list: List<UIStudioBlock>) {
                                for (b in list) {
                                    allBlocks.add(b)
                                    if (b.children.isNotEmpty()) {
                                        collect(b.children)
                                    }
                                }
                            }
                            collect(currentView?.blocks ?: emptyList())
                            allBlocks.filter { it.id != selectedBlock.id }.map { it.id to it.id }
                        }

                        UIStudioRelationsSection(
                            block = selectedBlock,
                            availableTargets = availableTargets,
                            hasCopiedRelations = state.copiedRelations != null,
                            onRelationsChanged = { updatedRelations ->
                                viewModel.motionController.updateBlockRelations(selectedBlock.id, updatedRelations)
                            },
                            onCopyRelations = {
                                viewModel.motionController.copyBlockRelations(selectedBlock.id)
                            },
                            onPasteRelations = {
                                viewModel.motionController.pasteBlockRelations(selectedBlock.id)
                            }
                        )

                        // 5. 控制器联动规则配置 (UIStudioGearsSection)
                        val pageControllers = remember(currentView?.controllers) {
                            ControllerLogicEngine.parseControllers(currentView?.controllers.orEmpty())
                        }
                        UIStudioGearsSection(
                            block = selectedBlock,
                            controllers = pageControllers,
                            onGearsChanged = { updatedGears ->
                                viewModel.motionController.updateBlockGears(selectedBlock.id, updatedGears)
                            },
                            bitmapFonts = bitmapFontIndexes
                        )

                        // 6. 通用属性配置（效果：混合模式与颜色滤镜，其它：自定义数据）
                        CommonPropertiesSection(
                            common = selectedBlock.properties?.common ?: CommonElementProperties(),
                            onCommonChanged = { updatedCommon ->
                                val newProps = updateBlockPropertiesCommon(selectedBlock.properties, selectedBlock.type, updatedCommon)
                                viewModel.canvasEditor.updateBlockProperties(selectedBlock.id, newProps, templateRepo)
                            }
                        )

                        Spacer(modifier = Modifier.height(spacing.small))

                        // 6. 危险操作：删除当前组件
                        OutlinedButton(
                            onClick = { viewModel.canvasEditor.requestDeleteBlock(selectedBlock.id, templateRepo) },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            shape = AppShapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Block", modifier = Modifier.size(spacing.iconCompactSize))
                            Spacer(modifier = Modifier.width(spacing.extraSmall))
                            Text("删除此组件", style = dynamicBodyStyle)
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
    }
}

/**
 * 辅助函数：根据当前组件属性或默认属性更新其 [CommonElementProperties]。
 */
private fun updateBlockPropertiesCommon(
    currentProps: BlockProperties?,
    type: UIBlockType,
    updatedCommon: CommonElementProperties
): BlockProperties {
    val base = currentProps ?: createDefaultPropertiesForType(type)
    return when (base) {
        is BlockProperties.ImageProperties -> base.copy(common = updatedCommon)
        is BlockProperties.ButtonProperties -> base.copy(common = updatedCommon)
        is BlockProperties.TextProperties -> base.copy(common = updatedCommon)
        is BlockProperties.ViewProperties -> base.copy(common = updatedCommon)
        is BlockProperties.InputProperties -> base.copy(common = updatedCommon)
        is BlockProperties.ListProperties -> base.copy(common = updatedCommon)
        is BlockProperties.ProgressBarProperties -> base.copy(common = updatedCommon)
        is BlockProperties.SliderProperties -> base.copy(common = updatedCommon)
        is BlockProperties.ComboBoxProperties -> base.copy(common = updatedCommon)
        is BlockProperties.LoaderProperties -> base.copy(common = updatedCommon)
        is BlockProperties.SpineProperties -> base.copy(common = updatedCommon)
        is BlockProperties.ScrollBarProperties -> base.copy(common = updatedCommon)
        is BlockProperties.GraphProperties -> base.copy(common = updatedCommon)
        is BlockProperties.GroupProperties -> base.copy(common = updatedCommon)
        is BlockProperties.MovieClipProperties -> base.copy(common = updatedCommon)
        is BlockProperties.FlexboxProperties -> base.copy(common = updatedCommon)
        is BlockProperties.LabelProperties -> base.copy(common = updatedCommon)
        is BlockProperties.TreeProperties -> base.copy(common = updatedCommon)
        is BlockProperties.ShaderGraphProperties -> base.copy(common = updatedCommon)
    }
}
