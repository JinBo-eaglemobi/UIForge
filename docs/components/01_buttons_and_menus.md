# 01 按钮与菜单组件速查 (Buttons & Menus)

> **页面导航**：🏠 [返回总览目录](../README.md) · 📐 [08 全局设计系统与通用基础组件规范](../08_design_system_and_ui_components.md) · ▶ [02 输入与检查器](02_inputs_and_inspectors.md)

本文档聚焦全项目**标准操作按钮、图标按钮与下拉/右键/级联菜单族**，是业务页面与弹窗最常用的高频交互组件速查手册。

> ⚠️ **强制封装红线**：
> - 严禁裸写 Material 3 `Button` / `OutlinedButton`（避免胶囊药丸形状泄漏），统一使用 `AppButton`；
> - 严禁裸写 Compose `IconButton`（避免散落魔法尺寸），统一使用 `AppIconButton`；
> - 严禁退化为裸 `DropdownMenu` 或手写 `Popup + Surface` 充当菜单，统一使用 `AppMenu` / `AppSubMenu` / `AppDropdownMenu` / `AppDropdownSelect`。

---

## 1. 标准操作按钮 (`AppButton` / `AppButtonTier` / `AppButtonVariant`)

- **包名**：`com.uiforge.ui.component`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/AppButton.kt`（及 `AppButtonTier.kt`、`AppButtonVariant.kt`）
- **核心约束**：高度、字号、图标尺寸、内边距与圆角由 `tier` 成对守恒接管；内置 `isLoading` 旋转指示器与 `tooltip` 自动挂载。

### 函数签名与枚举定义
```kotlin
enum class AppButtonTier {
    COMPACT,   // 高 28.dp / 字 11.sp / 图标 14.dp / 圆角 6.dp
    STANDARD,  // 高 32.dp / 字 12.sp / 图标 16.dp / 圆角 8.dp
    LARGE      // 高 36.dp / 字 13.sp / 图标 18.dp / 圆角 8.dp
}

enum class AppButtonVariant {
    PRIMARY,
    TONAL,
    OUTLINED,
    GHOST,
    DESTRUCTIVE_OUTLINED,
    DESTRUCTIVE
}

@Composable
fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    tier: AppButtonTier = AppButtonTier.STANDARD,
    variant: AppButtonVariant = AppButtonVariant.PRIMARY,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    tooltip: String? = null,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    shape: Shape? = null,
    customColor: Color? = null,
    content: (@Composable RowScope.() -> Unit)? = null
)
```

**用法示例**：
```kotlin
AppButton(
    text = stringResource(Res.string.save),
    icon = Icons.Default.Check,
    tier = AppButtonTier.STANDARD,
    variant = AppButtonVariant.PRIMARY,
    isLoading = isSaving,
    onClick = onSave
)
```

---

## 2. 图标按钮 (`AppIconButton` / `AppIconButtonTier` / `AppIconButtonVariant`)

- **包名**：`com.uiforge.ui.component`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/AppIconButton.kt`（及 `AppIconButtonTier.kt`、`AppIconButtonVariant.kt`）
- **核心约束**：四阶尺寸成对守恒（`buttonSize` / `iconSize` / `cornerRadius`），外部仅传 `tier` 与 `variant`。

### 函数签名与枚举定义
```kotlin
enum class AppIconButtonTier(
    val defaultButtonSize: Dp,
    val defaultIconSize: Dp,
    val defaultCornerRadius: Dp
) {
    MICRO(20.dp, 12.dp, 4.dp),
    COMPACT(28.dp, 16.dp, 6.dp),
    STANDARD(32.dp, 18.dp, 6.dp),
    LARGE(36.dp, 20.dp, 8.dp)
}

enum class AppIconButtonVariant {
    GHOST,
    FILLED_TONAL,
    OUTLINED,
    FILLED
}

@Composable
fun AppIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    imageVector: ImageVector? = null,
    painter: Painter? = null,
    contentDescription: String? = null,
    tooltip: String? = null,
    tier: AppIconButtonTier = AppIconButtonTier.COMPACT,
    variant: AppIconButtonVariant = AppIconButtonVariant.GHOST,
    tint: Color? = null,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    shape: Shape? = null,
    content: (@Composable () -> Unit)? = null
)
```

---

## 2.5 分裂式下拉图标按钮 (`AppSplitIconButton`)

- **包名**：`com.uiforge.ui.component`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/AppSplitIconButton.kt`
- **核心能力**：主体区域承接默认高频动作（支持 `isLoading` 旋转指示器与 `tooltip`），右侧下拉箭头独立挂载 `menuTooltip` 并复用 `AppDropdownMenu` 展开次级动作菜单，适用于顶栏「运行预览 ▾（编译代码 / 导出资源）」等复合操作入口。

### 函数签名
```kotlin
@Composable
fun AppSplitIconButton(
    imageVector: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    tooltip: String? = null,
    menuTooltip: String? = null,
    tier: AppIconButtonTier = AppIconButtonTier.COMPACT,
    tint: Color? = null,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    menuTitle: String? = null,
    menuContentWidthDp: Dp? = 180.dp,
    menuContent: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit
)
```

---

## 3. 统一浮动菜单与下拉选择族 (`AppDropdownMenu` / `AppDropdownSelect` / `AppMenu`)

- **包名**：`com.uiforge.ui.component`
- **源码路径**：
  - `shared/src/commonMain/kotlin/com/uiforge/ui/component/AppDropdownMenu.kt`
  - `shared/src/commonMain/kotlin/com/uiforge/ui/component/AppDropdownSelect.kt`
  - `shared/src/commonMain/kotlin/com/uiforge/ui/component/AppMenu.kt`
- **核心能力**：
  - **`AppMenu`**：内置 `AppMenuPositionProvider`（基于 `Popup` 实时读取真实 `anchorBounds` 与 `popupContentSize`），精确控制 Y 轴贴边不遮挡与 X 轴左右边缘对齐（向右展开左对齐、向左展开严格右对齐），并支持缩放淡入动效；
  - **`AppDropdownMenu`**：通过 `Modifier.matchParentSize()` 将触发器真实边界透传至 `AppMenu`，支持 `tier`、`isUpwardExplicit`、`matchAnchorWidth` 与最小宽度保底；
  - **`AppDropdownSelect<T>`**：零胶水下拉选择复合组件，内置 `CAPSULE`、`OUTLINED`、`COMPACT_CELL`、`BUTTON` 四种视觉变体（`AppDropdownSelectVariant`），完美替代分散各处的自定义下拉框；
  - **立体浮层视觉层级**：统一采用 `surfaceContainerHigh` 抬升底色 + `1.dp` `outline.copy(alpha = 0.45f)` 冷灰高光描边 + `tonalElevation = 6.dp` / `shadowElevation = 12.dp` 物理投影。

### 核心签名
```kotlin
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    matchAnchorWidth: Boolean = true,
    contentWidthDp: Dp? = null,
    minWidth: Dp = 80.dp,
    tier: AppMenuTier = AppMenuTier.COMPACT,
    isUpwardExplicit: Boolean? = null,
    title: String? = null,
    totalCount: Int? = null,
    headerContent: (@Composable ColumnScope.() -> Unit)? = null,
    footerContent: (@Composable ColumnScope.() -> Unit)? = null,
    trigger: @Composable (isExpanded: Boolean, toggle: () -> Unit) -> Unit,
    menuContent: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit
)

@Composable
fun <T> AppDropdownSelect(
    items: List<T>,
    selectedItem: T?,
    onItemSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    variant: AppDropdownSelectVariant = AppDropdownSelectVariant.CAPSULE,
    itemLabel: (T) -> String = { it.toString() },
    itemSubtitle: ((T) -> String)? = null,
    itemIcon: ((T) -> ImageVector)? = null,
    matchAnchorWidth: Boolean = true,
    contentWidthDp: Dp? = null,
    minWidth: Dp = 80.dp,
    enabled: Boolean = true,
    title: String? = null,
    customTrigger: @Composable ((selected: T?, isExpanded: Boolean, toggle: () -> Unit) -> Unit)? = null
)
```
