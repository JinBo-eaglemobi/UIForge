---
description: Compose UI 设计系统、颜色/字号/间距 Tokens、公共组件复用、单实体单文件及多语言 I18n 规范
globs: ["shared/**/*.kt", "shared/**/values*/strings.xml", "desktopApp/**/*.kt", "androidApp/**/*.kt", "webApp/**/*.kt"]
---

# UI 设计系统与代码工程标准

> **按需加载触发说明**：当新建或编辑 Kotlin 代码、Compose UI 组件、弹窗、菜单、按钮、输入框、滚动条、主题颜色/字号/间距 Token 或多语言 `strings.xml` 文案时，必须读取并遵循本规范。

## 4.1 代码组织与实现约定
- **单一实体 / 单一 Composable 单一物理文件**：
  - 每个 `class`、`data class`、`abstract class`、`interface`、`enum class`、`object` 独立保存在与其同名的 `.kt` 文件中（`companion object` 随宿主类；`sealed` 族内仅保留 1~2 行无行为纯数据分支）；
  - 每个 UI 文件仅声明 1 个具名 `@Composable fun`（Slot Lambda 参数除外），子卡片、行项与弹窗覆层拆分为独立文件并归入对应模块的 `component/` 子目录；UI 文件规模保持在 `500~1000` 行；
  - ViewModel、Manager、Service 单文件上限 `1000~1500` 行，超出后按业务子域拆分为独立 Delegate 类（参考 `ui/uistudio/delegate/CanvasEditorDelegate.kt`、`AssetLibraryDelegate.kt`）。
- **精准定位实现体**：编辑 Compose 组件前通过 `grep` 检索，确保修改落实到承载具体逻辑的组件定义体，而非外层调用点。
- **命名、导入与注释**：遵循 Kotlin 官方命名规范（UI 组件 PascalCase，变量 camelCase）；优先使用 `import` 简短类名；所有生成代码附带中文说明与中文注释。
- **多语言 I18n**：UI 文案统一注册于 `shared/src/commonMain/composeResources/values/strings.xml`（默认/英文）与 `values-zh/strings.xml`（中文）并通过 `stringResource(...)` 读取；带参数文本使用 `%1$d` / `%1$s` 标准占位符通过 `stringResource(Res.string.XXX, arg1)` 传参，不手动 `.replace()` 拼接。

## 4.2 Unity 3D / Figma 桌面工业流线设计系统（单一权威源）
全项目界面统一采用专业桌面生产力工具的紧凑工业质感（控件高度 `28~32.dp`，微圆角 `6.dp`/`8.dp`，`AppShapes.extraLarge` 收敛为 `8.dp`）：
- **色彩单一事实源 (`MaterialTheme.colorScheme.*`)**：
  所有颜色统一从 `MaterialTheme.colorScheme.*` 获取；扩展语义（如 `selectedBorder`、`selectedBackground`、`cardBackground`、`destructiveBorder`、`pathBannerBackground`、`success`、`warning`）统一定义在 `ColorSchemeExt.kt`。面板采用深炭黑/深炭灰基底（`0xFF16181D` / `0xFF20232A` / `0xFF22252C`）与细腻中性冷灰高光描边；破坏性按钮常态边框与普通线框按钮保持一致，仅文字使用内敛暗红（`0xFFEF5350`）。
- **字阶单一事实源 (`MaterialTheme.typography.*`)**：
  所有文本字号统一从 `MaterialTheme.typography.*` 获取（对齐 `CompactTypography` 与 `COMPACT_DENSITY_SCALE`）：正文/输入框/数值用 `bodyMedium`（`13.sp`）、副文本/说明/只读路径用 `bodySmall`（`11.sp`）、标准按钮用 `labelLarge`（`12.sp`）、检查器标签用 `labelMedium`（`11.sp`）、微胶囊/状态字用 `labelSmall`（`10.sp`）、分段标题用 `titleSmall`（`12.sp` 加粗）、弹窗与顶栏主标题用 `titleMedium`（`14.sp`）/`titleLarge`（`16.sp`）。
- **间距、栅格与弹窗全量百分比尺寸 Tokens (`LocalAppSpacing.current`)**：
  - 间距与尺寸统一从 `LocalAppSpacing.current` / `AppSpacing.kt` 读取；表单行统一使用 `InspectorPropRow`（左侧 `68.dp` 单行标签，右侧 `50%/50%` 垂直共线栅格）。
  - **图标尺寸阶梯、例外清单与强制校验**：详见独立权威规范 `docs/rules/icon-and-sizing-contract.md`（覆盖 `iconBadgeSize` 12dp、`iconMicroSize` 12dp、`iconInlineSize` 14dp、`iconCompactSize` 16dp、`iconStandardSize` 18dp、`iconLargeSize` 20dp、`iconXLargeSize` 24dp、`iconDisplaySize` 32dp、`iconHeroSize` 48dp；严禁混用 `iconButton*Size` 容器 Token、禁止新增 `< 12.dp` 或非标 `.dp` 图标、`spec-verifier` 自动强制核验图标大小、宽高边界限制与百分比优先写入）。
  - **弹窗尺寸与高度全量百分比 Tokens 体系**：所有业务弹窗统一基于 `AppDraggableDialog` / `AppDraggableAlertDialog` + `AppDialogHeader` 构建（严禁在非基座文件直接裸调 `androidx.compose.ui.window.Dialog` / `AlertDialog`），并显式声明 `properties = DialogProperties(usePlatformDefaultWidth = false)`，尺寸由 `LocalAppSpacing.current` 基于视口宽高动态计算并安全钳位（严禁写死固定 `dp` 宽高）：
    - `dialogAlertWidth` (`0.28f` 视口宽，下限 320.dp)：微型警告、单行输入；
    - `dialogConfirmWidth` (`0.28f` 视口宽，下限 320.dp)：二次确认；
    - `dialogConfigWidth` (`0.34f` 视口宽，下限 380.dp)：配置表单、添加图层、编译环境、崩溃取证；
    - `dialogMediumWidth` (`0.45f` 视口宽，下限 480.dp)：中型详情、历史记录、MCP 交互提问；
    - `dialogLargeWidth` (`0.62f` 视口宽，下限 640.dp)：大型面板、工程克隆、调试控制台；
    - `dialogHugeWidth` (`0.80f` 视口宽，下限 760.dp)：全景通信档案、切片微观校对；
    - `dialogListMaxHeight` (`0.28f` 视口高，下限 180.dp)：列表/日志/冲突项滚动区最大高；
    - `dialogContentMaxHeight` (`0.58f` 视口高，下限 320.dp)：复杂表单内容区最大高。
  - 响应式百分比与断点布局约定：面板分栏与可变容器优先基于父容器比例（`0f..1f`）或 `weight` 分配，配合最小/最大安全边界钳位与 `BoxWithConstraints` 适配不同屏幕宽度。

## 4.3 公共组件强制复用红线与按需检索路由

- **UI Studio 弹窗单宿主铁律**：UI Studio 内所有业务弹窗与浮动配置器 100% 集中挂载于 `UIStudioDialogHost.kt`（状态收口至 `UIStudioState`），严禁在属性面板或树节点卡片中局部挂载 `if (showDialog) ...`（详见 `docs/08_design_system_and_ui_components.md`）。`spec-verifier` 静态核验时，若发现 `ui/uistudio/` 新增 `*Dialog.kt` 未接入 `UIStudioDialogHost.kt`，或非基座文件直接调用原生 `Dialog` / `AlertDialog`，直接判定为 **`Blocker`**。
- **禁止裸调原生控件**：严禁裸用原生 `Button`/`OutlinedButton`/`TextButton`（统一用 `AppButton`）、`IconButton`（统一用 `AppIconButton`）、`DropdownMenu` 或 `Popup + Surface`（纯下拉用 `AppDropdownSelect<T>`，自定义触发器用 `AppDropdownMenu`，浮层内核用 `AppMenu`）、**`Dialog` / `AlertDialog`（统一用 `AppDraggableDialog` / `AppDraggableAlertDialog` + `AppDialogHeader`）**、手写气泡（统一用 `Toast.show`）或裸滚动容器（统一接入 `VerticalScrollbarAdapter` / `HorizontalScrollbarAdapter`）。

### 4.3.1 静态机械拦截清单（供 `spec-verifier` 自动核验）
- **适用范围**：`shared/**/ui/**/*.kt`、`desktopApp/**/*.kt`、`androidApp/**/*.kt`、`webApp/**/*.kt`；
- **白名单例外**：公共封装基座目录 `shared/src/commonMain/kotlin/com/uiforge/ui/component/**` 豁免；业务文件确有特殊原因需绕过时，须在对应行上方添加显式注释 `// spec-exempt: <具体原因>`，否则按以下等级判定：

| 等级 | 匹配模式（正则 / 字面量） | 违规原因 | 强制替代组件 |
| :--- | :--- | :--- | :--- |
| `Blocker` | `import androidx\.compose\.ui\.window\.Dialog` 或 `\bAlertDialog\s*\(` | 裸调原生弹窗 | `AppDraggableDialog` / `AppDraggableAlertDialog` + `AppDialogHeader` |
| `Blocker` | `\bDropdownMenu\s*\(` 或 `\bPopup\s*\(` | 裸调原生下拉/浮层 | `AppDropdownSelect<T>` / `AppDropdownMenu` / `AppMenu` |
| `Blocker` | `\b(?:androidx\.compose\.material3\.)?(?:Button|OutlinedButton|TextButton)\s*\(` | 裸调原生按钮 | `AppButton`（指定 `AppButtonVariant`） |
| `Blocker` | `\b(?:androidx\.compose\.material3\.)?IconButton\s*\(` | 裸调原生图标按钮 | `AppIconButton` |
| `Blocker` | `ui/uistudio/` 新增 `*Dialog*.kt` 且未被 `UIStudioDialogHost.kt` 引用 | 弹窗未收口单宿主 | 集中挂载至 `UIStudioDialogHost.kt` |
| `Warning` | 同一文件同时出现 `ArrowDropDown` 与 `AppMenu(` / `DropdownMenu(` | 疑似手写下拉输入/选择 | 优先检查是否可用 `DropdownInputField` 或 `AppDropdownSelect<T>` |
| `Warning` | 业务文件直接使用 `verticalScroll(` / `horizontalScroll(` 且未出现 `VerticalScrollbarAdapter` / `HorizontalScrollbarAdapter` | 滚动容器缺少桌面滚动条 | 接入 `VerticalScrollbarAdapter` / `HorizontalScrollbarAdapter` |
| `Warning` | `Modifier.clickable` + 文本/图标自拼按钮且未挂 `Modifier.tip(` | PC 交互控件缺悬浮提示 | 优先复用 `AppButton` / `AppIconButton` 并补 `Modifier.tip(...)` |

- **滚动列表优先使用 `LazyColumn`（虚拟化）**：凡项数可变或可能增长的滚动列表（如会话列表、通信抓包列表、后台任务、冲突列表、批量选择列表、长日志/历史消息等），一律优先使用 `LazyColumn` + `items(..., key = ...)` + `VerticalScrollbarAdapter(LazyListState)`，避免 `Column + verticalScroll` 一次性全量组合导致性能卡顿或超高节点交互失灵；仅固定项表单、属性面板或需跨段落连续划选的整篇文档/代码块容器保留 `verticalScroll`。
- **交互与操作安全红线**：PC 端可交互按钮必挂 `Modifier.tip(...)`（文案取自 `stringResource`）；剪贴板写入使用 `rememberClipboardAction()` / `Modifier.copyOnClick(...)`；破坏性/覆写操作通过 `AppConfirmDialog` + `executeConfirmedAction` 即时清理并持久化；含 2 个及以上可折叠卡片的界面顶部需提供 `UnfoldLess` / `UnfoldMore` 一键折叠按钮。
- **界面尺寸与位置百分比缓存红线**：所有窗口、边栏、弹窗、分栏的持久化缓存必须使用相对屏幕可用区或父容器的归一化百分比（`0f..1f`），严禁持久化写死 dp/px；读取到缺失、越界或旧版非百分比缓存时直接抛弃并回退默认百分比（详见 `docs/08_design_system_and_ui_components.md` 第 11 节）。
- **五大核心可缩放弹窗与独立窗体默认基线比例**：
  - 应用设置弹窗（`AppSettingsDialog`）：默认 `0.70f × 0.80f`（最小 `720.dp × 480.dp`）；
  - AI Studio 工程生成弹窗（`UIProjectAiStudioDialog`）：默认 `0.70f × 0.80f`（最小 `760.dp × 500.dp`）；
  - 性能监控弹窗（`PerformanceMonitorDialog`）：默认 `0.70f × 0.80f`（最小 `820.dp × 560.dp`）；
  - 切片导入与图集弹窗（`ImportAssetSheetDialog`）：默认 `0.55f × 0.72f`（最小 `720.dp × 480.dp`）；
  - 新手引导向导弹窗（`OnboardingWizardDialog`）：默认 `0.48f × 0.65f`（最小 `640.dp × 500.dp`）；
  - 独立性能监控窗（桌面原生独立窗口）：默认 `0.65f × 0.80f`；
  - 桌面主窗体（`main.kt`）：默认 `0.90f × 0.85f`。

> 需要核查精确 `@Composable` 函数签名、枚举变体、尺寸默认值与典型用法时，**按业务场景按需读取 `docs/components/` 对应分册**（单一权威 API 事实源）：

| 业务需求场景 | 核心复用组件 (`com.uiforge.ui.*`) | 按需查阅分册 |
| :--- | :--- | :--- |
| 按钮、图标按钮、下拉选择框、下拉/右键/级联菜单 | `AppButton`、`AppIconButton`、`AppDropdownSelect<T>`、`AppDropdownMenu`、`AppMenu`、`AppSubMenu`、`AppMenuItemRow`、`CursorMenuAnchor` | `docs/components/01_buttons_and_menus.md` |
| 下拉输入框、数值/全选/搜索框、颜色、属性检查器、设置行 | `DropdownInputField`、`SelectAllOutlinedTextField`、`NumberOutlinedTextField`、`AppSearchField`、`ColorPickerField`、`InspectorPropRow`、`SettingItemRow` | `docs/components/02_inputs_and_inspectors.md` |
| 可拖拽弹窗、二次确认落盘、崩溃弹窗、Toast、Tooltip | `AppDraggableDialog`、`AppDialogHeader`、`AppConfirmDialog`、`executeConfirmedAction`、`AppCrashDialog`、`Toast`、`Modifier.tip` | `docs/components/03_dialogs_and_feedback.md` |
| 分割线、跨平台滚动条与首尾胶囊、顶栏管线、焦点调度 | `VerticalSplitter`、`HorizontalSplitter`、`VerticalScrollbarAdapter`、`HorizontalScrollbarAdapter`、`ScrollEdgeNavConfig`、`AppTopBar`、`AppFocusCoordinator` | `docs/components/04_layout_scroll_and_topbar.md` |
| Markdown/代码块渲染、AI 对话工作室、模型/技能/@提及面板 | `AppMarkdown`、`AppMarkdownCodeBlock`、`RenderStyledText`、`CommonChatStudioContent`、`CommonModelSelectionMenu`、`MentionDropdownPanel` | `docs/components/05_markdown_and_ai_chat.md` |
