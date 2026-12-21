# 02 输入控件与属性检查器组件速查 (Inputs & Inspectors)

> **页面导航**：🏠 [返回总览目录](../README.md) · 📐 [08 全局设计系统与通用基础组件规范](../08_design_system_and_ui_components.md) · ◀ [01 按钮与菜单](01_buttons_and_menus.md) · ▶ [03 弹窗与反馈](03_dialogs_and_feedback.md)

本文档聚焦全项目**下拉选择输入框、全选聚焦文本输入框、滚轮调值数值框、紧凑搜索栏、颜色/文本样式编辑器、右侧属性检查器表单组件及设置页行组件**。

---

## 1. 下拉选择输入框 (`DropdownInputField<T>`)

- **包名**：`com.uiforge.ui.component`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/DropdownInputField.kt`
- **核心能力**：同时支持「可编辑 + 候选下拉」与「`readOnly = true` 纯只读选择器」两种模式；内置 `AppMenu` 浮层、清除按钮、条目徽标（`itemBadge`）、单条候选删除按钮（`onDeleteItem` / `canDeleteItem`）、尾部扩展插槽（`trailingExtraContent`）、拖放值接收（`draggedValue`/`onDropValue`）与紧凑模式（`compactCell`）。

```kotlin
@Composable
fun <T> DropdownInputField(
    value: String,
    onValueChange: (String) -> Unit,
    items: List<T>,
    onItemSelected: (T) -> Unit,
    itemLabel: (T) -> String,
    isSelected: (T) -> Boolean = { false },
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    placeholder: String = "",
    leadingIcon: ImageVector? = null,
    itemIcon: ((T) -> ImageVector?)? = null,
    itemBadge: ((T) -> String?)? = null,
    onDeleteItem: ((T) -> Unit)? = null,
    canDeleteItem: ((T) -> Boolean) = { true },
    trailingExtraContent: (@Composable RowScope.() -> Unit)? = null,
    readOnly: Boolean = false,
    enabled: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    showClearButton: Boolean = !readOnly,
    emptyText: String? = null,
    streamlined: Boolean = (label == null),
    shape: Shape = MaterialTheme.shapes.small,
    textStyle: TextStyle? = null,
    maxLines: Int = 1,
    draggedValue: String? = null,
    dragCursorPosition: Offset? = null,
    onDropValue: ((String) -> Unit)? = null,
    compactCell: Boolean = false,
    matchAnchorWidth: Boolean = true
)
```

---

## 2. 全选聚焦输入框 (`SelectAllOutlinedTextField`)

- **包名**：`com.uiforge.ui.component`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/SelectAllOutlinedTextField.kt`
- **核心能力**：获得焦点时自动全选文本；支持 `onEnterConfirm` 与 `onBlurConfirm` 提交回调及流线型无边框样式（`streamlined`）。当 `streamlined && label == null` 且 `singleLine = false`（多行模式）时，自动采用顶部对齐（`Alignment.Top` / `Alignment.TopStart`）与垂直内边距（`spacing.textFieldPaddingVertical`），确保多行文本与占位提示从左上角自然换行排布。

```kotlin
@Composable
fun SelectAllOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    shape: Shape = MaterialTheme.shapes.small,
    textStyle: TextStyle? = null,
    readOnly: Boolean = false,
    enabled: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    singleLine: Boolean = maxLines == 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    isError: Boolean = false,
    contentPadding: PaddingValues? = null,
    streamlined: Boolean = (label == null),
    onEnterConfirm: (() -> Unit)? = null,
    onBlurConfirm: (() -> Unit)? = null
)
```

---

## 3. 滚轮数值输入框 (`NumberOutlinedTextField`)

- **包名**：`com.uiforge.ui.component`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/NumberOutlinedTextField.kt`
- **核心能力**：内置鼠标悬停滚轮增减数值、自动范围 Clamp（`minVal`/`maxVal`/`range`）、非法字符过滤、前导标签 `prefixTag`（如 `X` / `Y` / `W` / `H`）与自适应步长。

```kotlin
@Composable
fun NumberOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    prefixTag: String? = null,
    singleLine: Boolean = true,
    isFloat: Boolean = true,
    step: Float = 1f,
    minVal: Float? = null,
    maxVal: Float? = null,
    range: ClosedFloatingPointRange<Float>? = null,
    enabled: Boolean = true,
    contentPadding: PaddingValues? = null,
    onEnterConfirm: (() -> Unit)? = null
)
```

---

## 4. 统一搜索过滤栏 (`AppSearchField`)

- **包名**：`com.uiforge.ui.component`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/AppSearchField.kt`
- **核心能力**：统一 `34.dp` 紧凑高度、内置搜索图标与一键清除按钮。

```kotlin
@Composable
fun AppSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索...",
    enabled: Boolean = true,
    height: Dp? = null,
    onClear: (() -> Unit)? = null
)
```

---

## 5. 颜色与文本样式编辑器 (`ColorPickerField` / `TextStyleToolbar`)

- **包名**：`com.uiforge.ui.component`
- **源码路径**：`shared/src/commonMain/kotlin/com/uiforge/ui/component/TextStyleEditor.kt`

```kotlin
fun parseHexColor(hex: String, defaultColor: Color = Color.Black): Color

@Composable
fun ColorPickerField(
    label: String,
    hexColor: String,
    onColorChanged: (String) -> Unit,
    modifier: Modifier = Modifier,
    showFloatingLabel: Boolean = true
)

@Composable
fun TextStyleToolbar(
    isBold: Boolean,
    onBoldChanged: (Boolean) -> Unit,
    isItalic: Boolean,
    onItalicChanged: (Boolean) -> Unit,
    horizontalAlign: String,
    onHorizontalAlignChanged: (String) -> Unit,
    verticalAlign: String,
    onVerticalAlignChanged: (String) -> Unit
)
```

---

## 6. 属性检查器表单组件族 (`Inspector*`)

- **包名**：`com.uiforge.ui.component`
- **源码路径**：`InspectorPropRow.kt`、`InspectorSectionHeader.kt`、`InspectorCheckboxRow.kt`、`InspectorSegmentedIconGroup.kt`、`InspectorSegmentedIconOption.kt`
- **核心规范**：左侧固定 `68.dp`（或 `labelWidth`）单行 `labelMedium` 标签（启用 `TextOverflow.Ellipsis` 与右侧间距防重叠保护），右侧 `50%/50%` 垂直共线双列栅格。对于需要多行输入或长标签的场景（如「文本内容」、「自定义数据」），应脱离 `InspectorPropRow` 改用 `Column` 上下垂直布局。

```kotlin
@Composable
fun InspectorPropRow(
    label: String,
    modifier: Modifier = Modifier,
    labelWidth: Dp? = null,
    tooltip: String? = null,
    content: @Composable RowScope.() -> Unit
)

@Composable
fun InspectorSectionHeader(
    title: String,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable RowScope.() -> Unit)? = null
)

@Composable
fun InspectorCheckboxRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    tooltip: String? = null
)

@Composable
fun InspectorSegmentedIconGroup(
    options: List<InspectorSegmentedIconOption>,
    selectedKey: String,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier
)

data class InspectorSegmentedIconOption(
    val key: String,
    val icon: ImageVector,
    val tooltip: String
)
```

---

## 7. 系统设置页标准行与分组容器 (`SettingItemRow` / `SettingSectionCard` / `SettingGroupHeader`)

- **包名**：`com.uiforge.ui.dialog.system.settings.component`
- **源码路径**：`ui/dialog/system/settings/component/SettingItemRow.kt`、`SettingSectionCard.kt`、`SettingGroupHeader.kt`

```kotlin
@Composable
fun SettingItemRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    controlMaxWidth: Dp = 320.dp,
    tooltip: String? = null,
    content: @Composable RowScope.() -> Unit
)

@Composable
fun SettingSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    initiallyExpanded: Boolean = true,
    actions: @Composable (RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
)

@Composable
fun SettingGroupHeader(
    title: String,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null,
    onToggleExpand: (() -> Unit)? = null
)
```

---

> 📖 **组件分册导航**：[01 按钮与菜单](01_buttons_and_menus.md) · **02 输入与检查器** · [03 弹窗与反馈](03_dialogs_and_feedback.md) · [04 布局分割线与顶栏](04_layout_scroll_and_topbar.md) · [05 Markdown 与 AI 对话](05_markdown_and_ai_chat.md)
