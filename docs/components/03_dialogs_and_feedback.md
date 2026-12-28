---
description: 弹窗基座 AppDraggableDialog、标准标题栏 AppDialogHeader、五阶弹窗宽度 Tokens、UIStudioDialogHost 单宿主铁律及二次确认/Toast/Tooltip 速查
globs: ["shared/**/*Dialog*.kt", "shared/**/ui/**/*.kt", "desktopApp/**/ui/**/*.kt"]
---

# 03 弹窗框架与反馈组件速查 (Dialogs & Feedback)

> **页面导航**：🏠 [返回总览目录](../README.md) · 📐 [08 全局设计系统与通用基础组件规范](../08_design_system_and_ui_components.md) · ◀ [02 输入与检查器](02_inputs_and_inspectors.md) · ▶ [04 布局分割线与顶栏](04_layout_scroll_and_topbar.md)

本文档聚焦全项目**可拖拽弹窗基座、标准标题栏、破坏性操作二次确认与物理落盘调度器、全局气泡通知 (Toast)、防遮挡悬停提示 (Tooltip) 及应用内崩溃视觉取证弹窗**。

> ⚠️ **弹窗基座、百分比宽度 Tokens 与顶层宿主铁律**：
> - 所有业务弹窗必须基于 `AppDraggableDialog` / `AppDraggableAlertDialog` + `AppDialogHeader` 构建（严禁在非基座文件直接调用原生 `androidx.compose.ui.window.Dialog` / `AlertDialog`），并显式设置 `DialogProperties(usePlatformDefaultWidth = false)`；
> - 弹窗宽度与高度统一从 `LocalAppSpacing.current` 取值（基于当前视口宽高百分比动态计算并安全钳位，具体比例与下限以 `docs/rules/ui-design-contract.md` 为单一权威源：`dialogAlertWidth` / `dialogConfirmWidth` / `dialogConfigWidth` / `dialogMediumWidth` / `dialogLargeWidth` / `dialogHugeWidth` / `dialogListMaxHeight` / `dialogContentMaxHeight`），严禁写死固定 `dp` 宽高；
> - UI Studio 内业务弹窗必须统一声明于 `UIStudioDialogHost.kt`，严禁在深层子面板内私自挂载。

---

## 1. 可拖拽与可缩放弹窗基座与状态 (`AppDraggableDialog` / `DraggableDialogState`)

- **包名**：`com.uiforge.ui.component.dialog`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/dialog/AppDraggableDialog.kt` / `DraggableDialogState.kt` / `DialogResizeEdge.kt` / `DialogSizeCacheStore.kt`
- **核心能力**：内置桌面端可拖拽偏移状态与按需开启（默认 `resizable = false`）的 8 向边角拖拽调整大小能力，配合 `cacheKey` 按当前视口分辨率百分比（`widthRatio`/`heightRatio`/`offsetXRatio`/`offsetYRatio`）自动缓存与跨屏还原，以及 `AppDialogHeader(state = ...)` 标题栏拖拽移动；文件/目录选择器（`FilePicker` / `MultiFilePicker`）同步绑定主窗口父级句柄与标题参数（`PlatformFileKitSupport` + `WindowsFilePickerNormalizer` 自动还原 Windows 全屏/最大化 `#32770` 对话框至居中工作区百分比尺寸）。

```kotlin
class DraggableDialogState(
    initialOffset: IntOffset = IntOffset.Zero,
    val resizable: Boolean = false,
    val cacheKey: String? = null,
    val minWidthDp: Dp = 360.dp,
    val minHeightDp: Dp = 260.dp,
    val initialWidthDp: Dp? = null,
    val initialHeightDp: Dp? = null
) {
    var offset: IntOffset private set
    var isDragging: Boolean
    var isResizing: Boolean
    var customWidthPx: Float?
    var customHeightPx: Float?
    var dialogSize: IntSize
    var viewportSize: IntSize

    fun onDragDelta(dragAmount: Offset)
    fun onResizeDelta(edge: DialogResizeEdge, dragDelta: Offset, density: Density)
    fun restoreFromCacheIfNeeded(density: Density)
    fun persistSizeAndOffsetRatio(density: Density)
    fun reset()
    fun resetSize()
}

@Composable
fun rememberDraggableDialogState(
    initialOffset: IntOffset = IntOffset.Zero,
    resizable: Boolean = false,
    cacheKey: String? = null,
    minWidth: Dp = 360.dp,
    minHeight: Dp = 260.dp,
    initialWidth: Dp? = null,
    initialHeight: Dp? = null
): DraggableDialogState

@Composable
fun AppDraggableDialog(
    onDismissRequest: () -> Unit,
    state: DraggableDialogState = rememberDraggableDialogState(),
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    modifier: Modifier = Modifier,
    content: @Composable (state: DraggableDialogState) -> Unit
)
```

---

## 2. 可拖拽警告弹窗 (`AppDraggableAlertDialog`)

- **包名**：`com.uiforge.ui.component.dialog`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/dialog/AppDraggableAlertDialog.kt`
- **标题排版契约**：所有基于 `AppDraggableAlertDialog` 的 Alert 弹窗标题统一采用水平绝对居中显示（`Box` + `Arrangement.Center` + `TextAlign.Center`），开启 `showCloseButton` 时自动对称预留水平安全边距，防止长标题与关闭按钮重叠。

```kotlin
@Composable
fun AppDraggableAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(16.dp),
    containerColor: Color = MaterialTheme.colorScheme.surface,
    tonalElevation: Dp = 0.dp,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false)
)
```

---

## 3. 统一弹窗标题栏 (`AppDialogHeader`)

- **包名**：`com.uiforge.ui.component.dialog`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/dialog/AppDialogHeader.kt`
- **核心能力**：提供一致的图标、标题、`leftActions`、右侧操作区 `actions` 及关闭按钮；传入 `state: DraggableDialogState` 后自动支持按住标题栏拖拽整窗。

```kotlin
@Composable
fun AppDialogHeader(
    title: String,
    modifier: Modifier = Modifier,
    state: DraggableDialogState? = null,
    icon: (@Composable () -> Unit)? = null,
    leftActions: (@Composable RowScope.() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    onClose: (() -> Unit)? = null
)
```

---

## 4. 二次确认弹窗与物理落盘调度器 (`AppConfirmDialog` & `executeConfirmedAction`)

- **包名**：`com.uiforge.ui.dialog.system` / `com.uiforge.utils`
- **源码路径**：
  - `shared/src/commonMain/kotlin/com/uiforge/ui/dialog/system/AppConfirmDialog.kt`
  - `shared/src/commonMain/kotlin/com/uiforge/utils/ConfirmedActionHelper.kt`
- **强约束**：任何物理删除文件、清空资产库、覆盖工程模板等破坏性操作**必须**弹出 `AppConfirmDialog(isDestructive = true)`，确认后通过 `executeConfirmedAction` 执行内存更新、磁盘清理与持久化刷盘。

```kotlin
@Composable
fun AppConfirmDialog(
    title: String = "",
    message: String = "",
    confirmText: String = "确认",
    isDestructive: Boolean = false,
    onConfirm: () -> Unit = {},
    onDismiss: () -> Unit = {}
)

fun executeConfirmedAction(
    actionName: String,
    scope: CoroutineScope,
    onApplyState: () -> Unit,
    onDiskIo: (suspend () -> Unit)? = null,
    onFlushPersistence: (suspend () -> Unit)? = null,
    successToast: String? = null,
    onFailure: ((Throwable) -> Unit)? = null
)
```

---

## 5. 应用内崩溃取证弹窗 (`AppCrashDialog`)

- **包名**：`com.uiforge.ui.component.dialog`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/dialog/AppCrashDialog.kt`
- **核心能力**：替代 OS 原生灰色模态 Error 框，将未捕获异常与完整堆栈路由至应用内可截图弹窗。

```kotlin
@Composable
fun AppCrashDialog(
    payload: CrashPayload,
    onExit: () -> Unit,
    onDismiss: () -> Unit
)
```

---

## 6. 全局轻量气泡通知与通知中心 (`Toast`、`NotificationManager`、`NotificationCapsule` & `NotificationCenterDialog`)

- **包名**：`com.uiforge.utils` / `com.uiforge.manager` / `com.uiforge.model.app` / `com.uiforge.ui.component` / `com.uiforge.ui.dialog`
- **源码路径**：`utils/Toast.kt`、`ui/component/AppToast.kt`、`manager/NotificationManager.kt`、`model/app/NotificationRecord.kt`、`model/app/NotificationFilterType.kt`、`ui/component/NotificationCapsule.kt`、`ui/dialog/NotificationCenterDialog.kt`
- **通知留存与自动溯源**：每次调用 `Toast.show(...)` 在展示顶部浮层气泡的同时，自动采集激活时间戳、通知级别、完整显示内容及调用点溯源（`resolveToastCallerLocation()` 自动定位业务触发类与方法行号）记入全局 `NotificationManager`（最多保留 200 条）；右下角状态栏最右侧常驻 `NotificationCapsule` 通知图标与未读徽标，点击弹出 `NotificationCenterDialog` 支持按类型筛选、查看完整内容、复制记录及清空管理。

```kotlin
enum class ToastType { INFO, SUCCESS, ERROR }

data class ToastData(
    val message: String,
    val type: ToastType = ToastType.INFO,
    val durationMillis: Long = 3000L,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    val id: Long = getCurrentTimeMillis()
)

object Toast {
    val toastData: StateFlow<ToastData?>
    fun show(
        message: String,
        type: ToastType = ToastType.INFO,
        durationMillis: Long = 3000L,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    )
    fun hide()
}
```

**用法示例**：
```kotlin
Toast.show(stringResource(Res.string.save_success), ToastType.SUCCESS)
```

---

## 7. 防遮挡悬停提示 (`Modifier.tip` & `GlobalTooltipHost`)

- **包名**：`com.uiforge.ui.component`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/AppTooltip.kt`
- **核心能力**：桌面端所有可交互按钮/图标必挂；文案需来自 `stringResource(...)`；内置视口下/右边缘自动翻转，杜绝文字被窗口边缘裁切。

```kotlin
val LocalGlobalTooltip: ProvidableCompositionLocal<GlobalTooltipState>

fun Modifier.tip(text: String?): Modifier

@Composable
fun GlobalTooltipHost()
```

---

> 📖 **组件分册导航**：[01 按钮与菜单](01_buttons_and_menus.md) · [02 输入与检查器](02_inputs_and_inspectors.md) · **03 弹窗与反馈** · [04 布局分割线与顶栏](04_layout_scroll_and_topbar.md) · [05 Markdown 与 AI 对话](05_markdown_and_ai_chat.md)
