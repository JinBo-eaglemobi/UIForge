package com.uiforge.ui.uistudio

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.uiforge.model.assetsheet.AssetSheetParseResult
import com.uiforge.model.ui.BlockRelation
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.utils.findBlockById
import com.uiforge.state.ui.ProjectState
import com.uiforge.model.chat.VisualChatMessage
import com.uiforge.model.chat.VisualChatSession
import com.uiforge.ui.uistudio.model.AssetRecycleEntry
import com.uiforge.ui.uistudio.model.ImportConflictState
import com.uiforge.ui.uistudio.model.NestingRepairPlan
import com.uiforge.ui.uistudio.model.PendingExportAction
import com.uiforge.ui.uistudio.model.PendingExportWarningConfirm
import com.uiforge.ui.uistudio.model.ProjectAgentConfig
import com.uiforge.ui.uistudio.model.UIAssetFolder
import com.uiforge.model.ui.UIViewFolder
import com.uiforge.ui.uistudio.model.UIAssetItem
import com.uiforge.ui.uistudio.model.UIAssetLibrary
import com.uiforge.ui.uistudio.model.UIStudioFocusArea
import com.uiforge.ui.uistudio.model.UIStudioRightTab
import com.uiforge.service.studio.LayoutDiffResult
import kotlinx.serialization.Serializable

/**
 * AI 布局变更撤销保护快照
 */
data class LayoutUndoSnapshot(
    val viewId: String,
    val viewName: String,
    val isReplaced: Boolean,
    val oldBlocks: List<UIStudioBlock>,
    val newBlocks: List<UIStudioBlock>,
    val diff: LayoutDiffResult,
    val timestamp: Long = com.uiforge.getCurrentTimeMillis()
)

/**
 * UI Studio 左侧边栏下半部分 Tab 分类枚举。
 */
enum class UIStudioLeftBottomTab {
    ASSETS,     // 素材库 (Asset Library)
    HIERARCHY   // 图层层级 (Hierarchy)
}

/**
 * UI Studio 界面响应式状态数据模型。
 *
 * @property project 当前正在编辑的模板工程实体
 * @property canvasWidth 画布逻辑宽度（像素）
 * @property canvasHeight 画布逻辑高度（像素）
 * @property scale 当前画布的视图缩放比率 (0.1 ~ 5.0)
 * @property panOffset 当前画布相对中心原点的二维视口平移位移向量
 * @property selectedBlockId 当前在画布中处于选中状态的图元 ID（为空表示未选中任何图元）
 * @property isAssetPanelVisible 左侧素材库面板是否处于展开显示状态
 * @property isSaving 是否处于工程保存中状态
 * @property isImportSheetDialogVisible 导入图集配置弹窗是否可见
 * @property sourceImagePath 待导入的原始大图文件物理路径
 * @property sourceJsonPath 待导入的坐标 JSON 文件物理路径
 * @property parseResult 坐标 JSON 经自适应解析引擎标准化后的结果
 * @property isParsingJson 是否正在执行 JSON 解析运算
 * @property assetLibrary 项目素材库数据（含文件夹体系与素材列表）
 * @property selectedFolderId 素材库当前选中的文件夹 ID（null 表示全部或根目录）
 * @property selectedAssetHash 素材库当前选中的素材 Hash
 * @property isNewFolderDialogVisible 新建素材文件夹弹窗是否可见
 * @property currentViewId 当前活跃选中的视图界面（Page）ID
 * @property viewSearchQuery 视图界面搜索查找关键字
 * @property isNewViewDialogVisible 新建视图界面弹窗是否可见
 * @property isAiChatDialogVisible AI Chat 智能排版会话弹窗是否可见
 * @property leftPanelWidth 左侧边栏宽度
 * @property rightPanelWidth 右侧属性面板宽度
 * @property viewsPanelHeightRatio 左侧栏上半部分（ViewsPanel）所占高度比率 (0.2 ~ 0.8)
 * @property isFitToViewport 是否处于自适应居中模式
 */
data class UIStudioState(
    val project: ProjectState? = null,
    val canvasWidth: Float = 1920f,
    val canvasHeight: Float = 1080f,
    val scale: Float = 1.0f,
    val panOffset: Offset = Offset.Zero,
    val selectedBlockId: String? = null,
    val isTransformMode: Boolean = false,
    val isAssetPanelVisible: Boolean = true,
    val isSaving: Boolean = false,
    val isDirty: Boolean = false,
    val showExitConfirmDialog: Boolean = false,
    /** 退出确认弹窗是否由跨项目切换触发（true=切换项目，false=关闭/退出项目） */
    val exitConfirmIsSwitch: Boolean = false,
    val editingListDataBlockId: String? = null,
    val isImportSheetDialogVisible: Boolean = false,
    val sourceImagePath: String = "",
    val sourceJsonPath: String = "",
    val isSourceImageFileExists: Boolean = false,
    val isSourceJsonFileExists: Boolean = false,
    val sourceImageError: String? = null,
    val sourceJsonError: String? = null,
    val parseResult: AssetSheetParseResult? = null,
    val isParsingJson: Boolean = false,
    val isVerifySliceDialogVisible: Boolean = false,
    val verifySliceItems: List<com.uiforge.model.assetsheet.NormalizedAssetItem> = emptyList(),
    val importDraft: com.uiforge.model.assetsheet.AssetImportDraft? = null,
    val isDraftPromptVisible: Boolean = false,
    val isSlicingAssets: Boolean = false,
    val sliceProgress: Float = 0f,
    val sliceStatusText: String = "",
    val sliceTaskItems: List<SliceTaskItemState> = emptyList(),
    val sliceStartTimeMillis: Long = 0L,
    val sliceCurrentStage: SliceStage = SliceStage.PREPARING,
    val sliceCurrentItemName: String = "",
    val isAiDetectingCoords: Boolean = false,
    val aiDetectStatusText: String = "",
    val assetLibrary: UIAssetLibrary = UIAssetLibrary(),
    val isRefreshingAssetLibrary: Boolean = false,
    val selectedFolderId: String? = null,
    val selectedAssetHash: String? = null,
    val selectedAssetHashes: Set<String> = emptySet(),
    val isNewFolderDialogVisible: Boolean = false,
    val currentViewId: String? = null,
    val openViewIds: List<String> = emptyList(),
    val selectedViewIds: Set<String> = emptySet(),
    val selectedViewFolderIds: Set<String> = emptySet(),
    val lastSelectedViewId: String? = null,
    val lastSelectedViewTreeKey: String? = null,
    val leftBottomTab: UIStudioLeftBottomTab = UIStudioLeftBottomTab.ASSETS,
    val renamingBlockId: String? = null,
    val viewSearchQuery: String = "",
    val isNewViewDialogVisible: Boolean = false,
    val newViewDialogInitialName: String = "",
    val isAiChatDialogVisible: Boolean = false,
    val leftPanelWidth: Dp = 280.dp,
    val rightPanelWidth: Dp = 320.dp,
    val activeRightTab: UIStudioRightTab = UIStudioRightTab.PROPERTY,
    val isRightSidebarVisible: Boolean = true,
    val propertySidebarWidth: Dp = 320.dp,
    val aiChatSidebarWidth: Dp = 716.dp,
    val viewsPanelHeightRatio: Float = 0.45f,
    val propertyPanelHeightRatio: Float = 0.55f,
    val containerWidthDp: Dp = 1920.dp,
    /** IDEA 风格左右工具条与双区面板布局状态 */
    val toolWindowLayout: ToolWindowLayoutState = ToolWindowLayoutState(),
    /** 各工具窗口宽度占视口容器宽度的归一化比例映射 */
    val toolWindowWidthRatios: Map<UIStudioToolWindow, Float> = defaultToolWindowWidthRatios(),
    /** 各工具窗口独立记忆的宽度映射 */
    val toolWindowWidths: Map<UIStudioToolWindow, Dp> = defaultToolWindowWidths(),
    val isCanvasDragHovered: Boolean = false,
    val canvasWindowBounds: com.uiforge.model.ui.SerialRect? = null,
    val lastDragHoverPos: androidx.compose.ui.geometry.Offset? = null,
    val isBlockBordersVisible: Boolean = false,
    val isFitToViewport: Boolean = false,
    val fitToViewportTrigger: Long = 0L,
    val isViewportInitialized: Boolean = false,
    val density: Float = 1.0f,
    val isMattingAsset: Boolean = false,
    val mattingAssetHash: String? = null,
    val autoRemoveBgOnSlice: Boolean = false,
    val expandedFolderIds: Set<String> = emptySet(),
    val renamingFolder: UIAssetFolder? = null,
    val renamingAsset: UIAssetItem? = null,
    val deletingFolder: UIAssetFolder? = null,
    val deletingAsset: UIAssetItem? = null,
    val renamingView: UIStudioPage? = null,
    val deletingView: UIStudioPage? = null,
    val deletingViewIds: List<String> = emptyList(),
    val deletingViewFolderIds: List<String> = emptyList(),
    val expandedViewFolderIds: Set<String> = setOf("__system_views_folder__"),
    val isNewViewFolderDialogVisible: Boolean = false,
    val targetParentViewFolderId: String? = null,
    val renamingViewFolder: UIViewFolder? = null,
    val deletingViewFolder: UIViewFolder? = null,
    val hoveredViewFolderId: String? = null,
    val activeFocusArea: UIStudioFocusArea = UIStudioFocusArea.CANVAS_OR_HIERARCHY,
    val unloadedPageIds: Set<String> = emptySet(),
    val dirtyPageIds: Set<String> = emptySet(),
    val pendingCloseViewIds: List<String> = emptyList(),
    val projectAgentConfig: ProjectAgentConfig = ProjectAgentConfig(),
    val isSystemInstructionDialogVisible: Boolean = false,
    val deletingSession: VisualChatSession? = null,
    val isClearingCurrentSession: Boolean = false,
    val chatSessions: List<VisualChatSession> = emptyList(),
    val currentChatSessionId: String? = null,
    val chatSearchQuery: String = "",
    val streamingAiText: String = "",
    val streamingAiThought: String = "",
    val aiChatAttachments: List<String> = emptyList(),
    val isAiChatSending: Boolean = false,
    val pendingAiResumeStatus: String? = null,
    val pendingCreateContainer: Pair<String, String>? = null,
    val pendingRemoveLastChildAction: Triple<String, String, Boolean>? = null,
    val pendingDragRemoveLastChild: DragRemoveLastChildContext? = null,
    val openContainerTabs: List<String> = emptyList(),
    val activeContainerId: String? = null,
    val draggedAssetHash: String? = null,
    val draggedPageId: String? = null,
    val draggedPageIds: Set<String> = emptySet(),
    val hoveredFolderId: String? = null,
    val viewViewportCache: Map<String, ViewportState> = emptyMap(),
    val dragCursorPosition: androidx.compose.ui.geometry.Offset? = null,
    val undoStack: List<UIStudioHistoryEntry> = emptyList(),
    val redoStack: List<UIStudioHistoryEntry> = emptyList(),
    val clipboardBlock: UIStudioBlock? = null,
    val pendingLayoutResult: com.uiforge.service.studio.UiStudioLayoutService.ApplyLayoutResult? = null,
    val lastLayoutUndoSnapshot: LayoutUndoSnapshot? = null,
    val lastTurnCheckpoint: com.uiforge.ui.uistudio.model.TurnCheckpoint? = null,
    val turnCheckpoints: Map<String, com.uiforge.ui.uistudio.model.TurnCheckpoint> = emptyMap(),
    val showMaxToolRoundsContinueDialog: Boolean = false,
    val currentToolLoopRound: Int = 0,
    val maxToolLoopRoundLimit: Int = 200,
    val importConflictState: ImportConflictState? = null,
    val isGameActivationDialogVisible: Boolean = false,
    val isGameActivating: Boolean = false,
    val isRunningPreview: Boolean = false,
    val embeddedPreviewUrl: String? = null,
    val embeddedPreviewReloadSeq: Int = 0,
    val embeddedPreviewPresentation: com.uiforge.model.export.EmbeddedPreviewPresentation =
        com.uiforge.model.export.EmbeddedPreviewPresentation.WINDOW,
    val embeddedPreviewTitle: String = "",
    val isEmbeddedPreviewTabActive: Boolean = false,
    val isCompilingExport: Boolean = false,
    val isCompilingCode: Boolean = false,
    val gameActivationStep: Int = 0,
    val gameActivationTotalSteps: Int = 6,
    val gameActivationMessage: String = "",
    val gameActivationLogs: List<String> = emptyList(),
    val gameActivationError: String? = null,
    val pendingNestingRepair: NestingRepairPlan? = null,
    val isRepairingNesting: Boolean = false,
    val pendingExportAction: PendingExportAction? = null,
    val pendingExportWarningConfirm: PendingExportWarningConfirm? = null,
    val maxHistorySteps: Int = 500,
    val isHistoryDialogVisible: Boolean = false,
    val editingImageTarget: com.uiforge.ui.uistudio.model.UIStudioImageEditTarget? = null,
    val isAiAssetGalleryVisible: Boolean = false,
    val showAssetRecycleBinDialog: Boolean = false,
    val showProjectExportDialog: Boolean = false,
    val showExportArchiveDirtyDialog: Boolean = false,
    val assetRecycleEntries: List<AssetRecycleEntry> = emptyList(),
    val targetScrollChatMessageId: String? = null,
    /** 导出工程 `src` 源码目录映射标签与文件树节点 */
    val srcDirectoryLabel: String? = null,
    val srcEntries: List<com.uiforge.model.export.ExportSrcEntry> = emptyList(),
    val expandedSrcFolderPaths: Set<String> = emptySet(),
    val selectedSrcFilePath: String? = null,
    val selectedSrcFileContent: String? = null,
    val locateAssetRequest: Pair<String, Long>? = null,
    /** 复制的组件关联关系剪贴板快照 */
    val copiedRelations: List<BlockRelation>? = null,
    /** 当前正在时间轴中编辑的动画过渡名称 */
    val editingTransitionName: String? = null,
    /** 时间轴播放指针当前游标秒数 */
    val timelinePlayheadSec: Float = 0f,
    /** 时间轴刻度缩放倍率 */
    val timelineScale: Float = 1f,
    /** 时间轴当前是否处于实时播放预览状态 */
    val isTimelinePlaying: Boolean = false
) {
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    /** 工程级或任意页面存在未保存修改时返回 true */
    val hasUnsavedChanges: Boolean get() = isDirty || dirtyPageIds.isNotEmpty()
    /**
     * 当前处于激活独立编辑状态的父容器组件 [UIStudioBlock]（若处于整页模式则为 null）。
     */
    val activeContainerBlock: UIStudioBlock?
        get() {
            val cid = activeContainerId ?: return null
            // 视图树内类型同质（均为 UIStudioBlock），收敛转换安全
            return currentView?.blocks?.findBlockById(cid) as? UIStudioBlock
        }
    /**
     * 获取当前处于活跃对话状态的会话单元 [VisualChatSession]。
     */
    val currentChatSession: VisualChatSession?
        get() {
            if (chatSessions.isEmpty()) return null
            val id = currentChatSessionId ?: return chatSessions.firstOrNull()
            return chatSessions.find { it.id == id } ?: chatSessions.firstOrNull()
        }
    /**
     * 获取当前处于活跃编辑状态的视图界面 [UIStudioPage]。
     * 若所有标签已全部关闭或未指定活跃视图，则严格返回 null，清空画布渲染。
     */
    val currentView: UIStudioPage?
        get() {
            val pages = project?.studioPages ?: return null
            if (pages.isEmpty() || openViewIds.isEmpty()) return null
            val viewId = currentViewId ?: return null
            return pages.find { it.id == viewId }
        }

    /**
     * 获取当前处于选中状态的图元对象 [UIStudioBlock]。
     */
    val selectedBlock: UIStudioBlock?
        get() {
            val id = selectedBlockId ?: return null
            return currentView?.blocks?.find { it.id == id }
        }

    /**
     * 获取当前处于选中状态的素材资产 [UIAssetItem]。
     */
    val selectedAsset: UIAssetItem?
        get() = assetLibrary.items.find { it.hash == selectedAssetHash }

    /**
     * 获取当前处于多选集合中的所有素材资产 [UIAssetItem] 列表。
     */
    val selectedAssetItems: List<UIAssetItem>
        get() = if (selectedAssetHashes.isEmpty()) {
            selectedAsset?.let { listOf(it) } ?: emptyList()
        } else {
            assetLibrary.items.filter { it.hash in selectedAssetHashes }
        }
}

/**
 * 拖拽将最后一个子组件移出父容器时的上下文信息。
 */
data class DragRemoveLastChildContext(
    val draggedId: String,
    val oldParentId: String,
    val targetId: String?,
    val position: com.uiforge.model.ui.DropPosition
)

/**
 * UI Studio 历史操作版本快照。
 */
data class UIStudioHistoryEntry(
    val label: String,
    val project: ProjectState,
    val timestamp: Long = com.uiforge.getCurrentTimeMillis(),
    val id: String = "hist_${com.uiforge.getCurrentTimeMillis()}_${(0..9999).random()}"
)

/**
 * 视图界面的视口历史状态（缩放比例与平移位移）。
 */
@Serializable
data class ViewportState(
    val scale: Float,
    val panX: Float,
    val panY: Float,
    val isFitToViewport: Boolean = false
)

/**
 * UI Studio 工作台边栏与面板尺寸布局持久化配置。
 */
@Serializable
data class UIStudioLayoutConfig(
    val leftPanelWidthDp: Float = 280f,
    val rightPanelWidthDp: Float = 320f,
    val viewsPanelHeightRatio: Float = 0.45f,
    val propertyPanelHeightRatio: Float = 0.55f,
    val propertySidebarWidthDp: Float = 320f,
    val aiChatSidebarWidthDp: Float = 440f,
    val activeRightTabName: String = "PROPERTY",
    val isRightSidebarVisible: Boolean = true,
    /** 上次打开的视图标签页 ID 列表（持久化记忆恢复） */
    val openViewIds: List<String> = emptyList(),
    /** 上次处于激活状态的视图 ID */
    val currentViewId: String? = null,
    /** 素材库已展开的文件夹 ID 列表（持久化记忆恢复） */
    val expandedAssetFolderIds: List<String> = emptyList(),
    /** 视图面板已展开的逻辑文件夹 ID 列表（持久化记忆恢复） */
    val expandedViewFolderIds: List<String> = emptyList(),
    /** 左侧边栏下半部分激活的 Tab 名称（ASSETS / HIERARCHY） */
    val activeLeftBottomTabName: String = UIStudioLeftBottomTab.ASSETS.name,
    /** IDEA 风格左右工具条与双区面板布局持久化（为空时从旧版字段自动迁移） */
    val toolWindowLayout: ToolWindowLayoutState? = null,
    /** 各工具窗口独立记忆的宽度映射（单位 dp，为空时从旧版字段自动迁移） */
    val toolWindowWidthsDp: Map<UIStudioToolWindow, Float> = emptyMap(),
    /** 各工具窗口独立记忆的宽度归一化比例映射 */
    val toolWindowWidthRatios: Map<UIStudioToolWindow, Float> = emptyMap(),
    /** 时间轴面板高度占视口归一化百分比（在 0.16f..0.50f 之间钳位） */
    val timelineHeightRatio: Float = 0.28f
) {
    /** 经安全钳位后的时间轴面板高度百分比 */
    val clampedTimelineHeightRatio: Float
        get() = timelineHeightRatio.coerceIn(0.16f, 0.50f)
}

/**
 * 返回所有工具窗口的默认宽度占视口容器宽度的归一化比例映射。
 */
fun defaultToolWindowWidthRatios(): Map<UIStudioToolWindow, Float> = mapOf(
    UIStudioToolWindow.VIEWS to 0.146f,
    UIStudioToolWindow.ASSETS to 0.146f,
    UIStudioToolWindow.HIERARCHY to 0.146f,
    UIStudioToolWindow.PREVIEW to 0.146f,
    UIStudioToolWindow.PROPERTY to 0.30f,
    UIStudioToolWindow.TRANSITIONS to 0.30f,
    UIStudioToolWindow.AI_CHAT to 0.40f,
    UIStudioToolWindow.NOTIFICATIONS to 0.28f
)

/**
 * 返回所有工具窗口的默认独立宽度映射。
 */
fun defaultToolWindowWidths(): Map<UIStudioToolWindow, Dp> = mapOf(
    UIStudioToolWindow.VIEWS to 280.dp,
    UIStudioToolWindow.ASSETS to 280.dp,
    UIStudioToolWindow.HIERARCHY to 280.dp,
    UIStudioToolWindow.PREVIEW to 280.dp,
    UIStudioToolWindow.PROPERTY to 320.dp,
    UIStudioToolWindow.TRANSITIONS to 320.dp,
    UIStudioToolWindow.AI_CHAT to 716.dp,
    UIStudioToolWindow.NOTIFICATIONS to 320.dp
)

/**
 * 切片任务单项状态
 */
enum class SliceItemStatus {
    PENDING,    // 排队等待
    SLICING,    // 物理切片中
    SLICED,     // 物理切片已保底落盘 (待去背)
    MATTING,    // AI 去背中
    SUCCESS,    // 处理完成
    FAILED      // 失败/已降级
}

/**
 * 切片入库当前整体阶段
 */
enum class SliceStage {
    PREPARING,   // 准备解码图集
    SLICING,     // 物理多核切片
    MATTING,     // AI 批量透明去背
    REGISTERING, // 素材库登记
    FINISHED     // 全部完成
}

/**
 * 切片条目实时状态模型
 */
data class SliceTaskItemState(
    val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    val category: String = "",
    val status: SliceItemStatus = SliceItemStatus.PENDING,
    val errorMessage: String? = null
)



