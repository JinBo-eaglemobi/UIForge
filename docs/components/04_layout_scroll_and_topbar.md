# 04 布局分割线、滚动条与顶栏组件速查 (Layout, Scroll & TopBar)

> **页面导航**：🏠 [返回总览目录](../README.md) · 📐 [08 全局设计系统与通用基础组件规范](../08_design_system_and_ui_components.md) · ◀ [03 弹窗与反馈](03_dialogs_and_feedback.md) · ▶ [05 Markdown 与 AI 对话](05_markdown_and_ai_chat.md)

本文档聚焦全项目**三栏面板拖拽分割线、跨平台统一滚动条适配器与首尾直达胶囊、统一顶栏与扩展管线、系统资源胶囊及全局键盘焦点调度器**。

---

## 1. 面板拖拽分割线 (`VerticalSplitter` & `HorizontalSplitter`)

- **包名**：`com.uiforge.ui.component`
- **源码路径**：`ui/component/VerticalSplitter.kt`、`ui/component/HorizontalSplitter.kt`
- **强约束**：严禁在业务工作台中直接裸调 `pointerInput` 拖拽；统一复用标准 Splitter，内部基于 `Modifier.draggable` + `rememberDraggableState`（`startDragImmediately = true`）与 `rememberUpdatedState` 保活，并在 `onDragStopped` 确保 100% 释放拖拽状态。

```kotlin
@Composable
fun VerticalSplitter(
    onDrag: (Float) -> Unit = {},
    onDragEnd: (() -> Unit)? = null,
    modifier: Modifier = Modifier
)

@Composable
fun HorizontalSplitter(
    onDrag: (Float) -> Unit = {},
    onDragEnd: (() -> Unit)? = null,
    modifier: Modifier = Modifier
)
```

---

## 2. 跨平台统一滚动条与首尾直达 (`VerticalScrollbarAdapter` / `HorizontalScrollbarAdapter` / `ScrollEdgeNavConfig`)

- **包名**：`com.uiforge.ui.common`
- **源码路径**：`ui/common/ScrollbarAdapter.kt`、`HorizontalScrollbarAdapter.kt`、`ScrollEdgeNavConfig.kt`
- **布局模式**：使用 `Box` 包裹滚动内容与滚动条（滚动条作为兄弟节点 `Modifier.align(Alignment.CenterEnd)`）；内容侧预留 `8~16.dp` 右/下内边距防遮挡；桌面端自动渲染可拖拽滚动条，Android/JS 自动降级。

```kotlin
@Composable
expect fun VerticalScrollbarAdapter(
    modifier: Modifier = Modifier,
    scrollState: ScrollState,
    edgeNav: ScrollEdgeNavConfig? = null
)

@Composable
expect fun VerticalScrollbarAdapter(
    modifier: Modifier = Modifier,
    scrollState: LazyListState,
    edgeNav: ScrollEdgeNavConfig? = null
)

@Composable
expect fun HorizontalScrollbarAdapter(
    modifier: Modifier = Modifier,
    scrollState: ScrollState
)

@Composable
expect fun HorizontalScrollbarAdapter(
    modifier: Modifier = Modifier,
    scrollState: LazyListState
)
```

### 首尾一键直达胶囊配置 (`ScrollEdgeNavConfig`)
```kotlin
data class ScrollEdgeNavConfig(
    val enabled: Boolean = true,
    val alignment: Alignment = Alignment.BottomEnd,
    val modifier: Modifier = Modifier,
    val showTop: Boolean = true,
    val showBottom: Boolean = true,
    val autoHideWhenAtEdge: Boolean = true,
    val thresholdOffset: Float = 40f
) {
    companion object {
        val DEFAULT = ScrollEdgeNavConfig()
        val CENTER_END = ScrollEdgeNavConfig(alignment = Alignment.CenterEnd)
        val TOP_ONLY = ScrollEdgeNavConfig(showBottom = false)
        val BOTTOM_ONLY = ScrollEdgeNavConfig(showTop = false)
    }
}
```

---

## 3. 统一顶部导航栏与通用扩展槽位 (`AppTopBar` / `TopBarItem` / `ExtensionPipelineHelper`)

- **包名**：`com.uiforge.ui.component` / `com.uiforge.ui.component.topbar` / `com.uiforge.extension`
- **源码路径**：`ui/component/AppTopBar.kt`、`ui/component/topbar/TopBarItem.kt`、`extension/ExtensionPipelineHelper.kt`、`extension/AppExtensionRegistry.kt`、`extension/AppExtensionSlots.kt`
- **核心能力**：统一承载返回按钮、模式徽标、`leftTrailingContent` 面包屑、可扩展右侧按钮管线 `leadingRightItems`，并通过 `LocalAppExtensionRegistry` 接入 `AppExtensionSlots.TOP_BAR_RIGHT_ITEMS` 与 `TOP_BAR_CONTAINER`；`TopBarItem.flushEndPadding` 控制贴边按钮零右内边距。

```kotlin
@Composable
fun AppTopBar(
    modeBadge: String,
    showBackButton: Boolean,
    onNavigateBack: () -> Unit,
    backTooltip: String = stringResource(Res.string.back_to_home),
    showBreadcrumbSlash: Boolean = false,
    leftTrailingContent: (@Composable RowScope.() -> Unit)? = null,
    leadingRightItems: List<TopBarItem> = emptyList(),
    onMcpClicked: () -> Unit = {},
    onHelpClicked: () -> Unit = {},
    onSettingsClicked: () -> Unit = {},
    modifier: Modifier = Modifier
)

data class TopBarItem(
    override val id: String,
    val flushEndPadding: Boolean = false,
    val content: @Composable () -> Unit
) : OrderedExtensionItem

object ExtensionPipelineHelper {
    fun <T : OrderedExtensionItem> applyPlacement(items: List<T>, item: T, placement: ExtensionPlacement): List<T>
    fun <T : OrderedExtensionItem> merge(baseItems: List<T>, entries: List<OrderedExtensionEntry<T>>): List<T>
    fun <T : OrderedExtensionItem> addBefore(items: List<T>, targetId: String, newItem: T): List<T>
    fun <T : OrderedExtensionItem> addAfter(items: List<T>, targetId: String, newItem: T): List<T>
    fun <T : OrderedExtensionItem> insertAt(items: List<T>, index: Int, newItem: T): List<T>
    fun <T : OrderedExtensionItem> replace(items: List<T>, targetId: String, newItem: T): List<T>
    fun <T : OrderedExtensionItem> indexOf(items: List<T>, targetId: String): Int
}
```

---

## 4. 系统资源胶囊 (`SystemResourceCapsule`)

- **包名**：`com.uiforge.ui.component`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/SystemResourceCapsule.kt`
- **核心能力**：展示实时内存/系统资源状态胶囊，用于全局顶栏或底部状态栏。

```kotlin
@Composable
fun SystemResourceCapsule(
    modifier: Modifier = Modifier
)
```

---

## 5. 全局焦点与热键协调器 (`AppFocusCoordinator`)

- **包名**：`com.uiforge.ui.component`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/AppFocusCoordinator.kt`
- **核心能力**：协调文本输入焦点与画布空格拖拽平移 (`isSafeForSpacebarPan`)、Esc 逐级回退等全局热键冲突。

```kotlin
class AppFocusCoordinator {
    var activeNonTextFocusOwner: Any?
    var spacebarHandler: ((KeyEvent) -> Boolean)?
    var escapeFallbackHandler: ((KeyEvent) -> Boolean)?
    val isTextInputActive: Boolean
    val isSafeForSpacebarPan: Boolean
    fun beginTextInputSession()
    fun endTextInputSession()
}

val LocalAppFocusCoordinator: ProvidableCompositionLocal<AppFocusCoordinator?>
```

---

> 📖 **组件分册导航**：[01 按钮与菜单](01_buttons_and_menus.md) · [02 输入与检查器](02_inputs_and_inspectors.md) · [03 弹窗与反馈](03_dialogs_and_feedback.md) · **04 布局分割线与顶栏** · [05 Markdown 与 AI 对话](05_markdown_and_ai_chat.md)
