# 全局设计系统与通用基础组件规范说明书

> **模块归属**：全局设计系统（Design Tokens）、`AppSpacing`、`AppTheme` 与公共组件库  
> **文档定位**：五阶弹窗宽度体系、强制封装组件注册表、交互人机工程学标准与单一实体单文件规范  
> **页面导航**：[返回总览目录](README.md) · [上一章：07 游戏工程管线与转译导出系统](07_game_project_pipeline_and_export.md) · [下一章：09 三网协同调试与MCP服务中枢](09_mcp_debugging_and_hot_reload.md)

---

## 一、 模块核心定位

全局设计系统是保障 UI Forge 界面美学、交互一致性与高维护性的基石。全项目彻底告别散落硬编码魔法数字（如 `8.dp`、`16.dp`、`440.dp`），建立了一套覆盖五阶弹窗宽度、强制封装组件注册表、视口智能碰撞感知与剪贴板异常自愈的标准组件库。

```
┌────────────────────────────────────────────────────────────────────────┐
│                        全局设计系统与 Tokens 规范骨架                   │
├────────────────────────────────────────────────────────────────────────┤
│ 1. 五阶弹窗宽度 Tokens (LocalAppSpacing)                                │
│    [440dp Alert] ─► [520dp Config] ─► [720dp Medium] ─► [960dp Large]  │
│    └─► [1280dp Huge 全景对比] (usePlatformDefaultWidth = false 逃逸)    │
├────────────────────────────────────────────────────────────────────────┤
│ 2. 强制封装组件注册表 (Mandatory Widget Registry)                      │
│    ├─ 统一下拉菜单: AppMenu / AppDropdownMenu / AppDropdownSelect      │
│    ├─ 面板分割手柄: VerticalSplitter / HorizontalSplitter (零死区手势) │
│    ├─ 滚动条适配器: VerticalScrollbarAdapter (一键直达首尾胶囊)        │
│    ├─ 数值输入调节: NumberOutlinedTextField (指针滚轮调值 + 范围Clamp) │
│    ├─ 紧凑搜索栏目: AppSearchField (34dp 标准高 + 一键清除)            │
│    ├─ 统一图标按钮: AppIconButton (MICRO/COMPACT/STANDARD/LARGE 四阶守恒) │
│    ├─ 统一操作按钮: AppButton (COMPACT 28dp / STANDARD 32dp / LARGE 36dp 三阶守恒 + 8dp微圆角) │
│    ├─ 剪贴板动作链: Modifier.copyOnClick + rememberClipboardAction     │
│    ├─ 视口翻转提示: Modifier.tip (下边缘自动向上翻转防遮挡)             │
│    └─ 轻量气泡通知: Toast.show (单例分发，严禁手搓浮层)                │
├────────────────────────────────────────────────────────────────────────┤
│ 3. 架构红线: One Entity / One Composable Per File (单一实体单文件)      │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 二、 核心功能与规范清单

### 1. 五阶标准弹窗宽度与高度 Tokens 体系（全量百分比响应式）
全项目自定义弹窗（Dialog / Surface / AlertDialog）严禁手写非标数字或固定写死绝对尺寸，必须统一使用 `LocalAppSpacing.current` 声明的标准 Tokens。所有弹窗尺寸与高度约束均基于当前视口宽高百分比（`viewportWidth` / `viewportHeight`）动态计算并结合安全范围钳位：
1. **`dialogAlertWidth` (`dialogAlertWidthRatio = 0.28f`)**：基于当前视口宽度 28% 动态计算（下限 320.dp，钳位区间 `320.dp ~ (viewportWidth * 0.92f)`），专职于轻量警告、操作二次确认、简单单行输入等微型弹窗（如删除工程确认、重命名视图、新建文件夹）；
2. **`dialogConfirmWidth` (`dialogConfirmWidthRatio = 0.28f`)**：兼容现有确认弹窗调用点，对应 `dialogAlertWidth`（28% 视口宽），专职于二次确认、风险提示等微型确认弹窗；
3. **`dialogConfigWidth` (`dialogConfigWidthRatio = 0.34f`)**：基于当前视口宽度 34% 动态计算（下限 380.dp，钳位区间 `380.dp ~ (viewportWidth * 0.92f)`），专职于单列基础设置、添加图层、编译环境配置、保存切片图片配置、布局应用确认与崩溃详情弹窗；
4. **`dialogMediumWidth` (`dialogMediumWidthRatio = 0.45f`)**：基于当前视口宽度 45% 动态计算（下限 480.dp，钳位区间 `480.dp ~ (viewportWidth * 0.94f)`），专职于中型详情展示、图元重命名、历史版本记录、MCP 交互提问与普通列表弹窗；
5. **`dialogLargeWidth` (`dialogLargeWidthRatio = 0.62f`)**：基于当前视口宽度 62% 动态计算（下限 640.dp，钳位区间 `640.dp ~ (viewportWidth * 0.95f)`），专职于大型 PC 仪表盘、工程克隆、2 列 Bento、MCP 服务中心与调试控制台；
6. **`dialogHugeWidth` (`dialogHugeWidthRatio = 0.80f`)**：基于当前视口宽度 80% 动态计算（下限 760.dp，钳位区间 `760.dp ~ (viewportWidth * 0.96f)`），专职于全景宽屏通信档案、切片导入微观校对（VerifyDialog）与全景对比编辑器；
- **弹窗内部高度约束 Tokens**：
  - **`dialogListMaxHeight` (`dialogListMaxHeightRatio = 0.28f`)**：基于当前视口高度 28% 动态计算（下限 180.dp，钳位区间 `180.dp ~ (viewportHeight * 0.60f)`），约束弹窗内列表、冲突文件清单、日志控制台等滚动条区域的最大高度；
  - **`dialogContentMaxHeight` (`dialogContentMaxHeightRatio = 0.58f`)**：基于当前视口高度 58% 动态计算（下限 320.dp，钳位区间 `320.dp ~ (viewportHeight * 0.85f)`），约束弹窗内复杂表单配置区、长文本滚动区等内容容器的最大高度；
- **平台默认宽度逃逸铁律**：所有自定义弹窗必须声明 `properties = DialogProperties(usePlatformDefaultWidth = false)`，防止 Compose 原生平台默认窄宽度（约 280~320dp）破坏设计排版。

### 2. 色彩、字阶与双布局模式 Tokens 规范
- **纯 Kotlin 扩展 Material 3 色彩架构 (`ColorSchemeExt.kt` & 48 官方字段全覆盖)**：
  - **唯一单一 API 入口**：坚决不增加多余的 `CompositionLocalProvider`，直接利用 Kotlin 扩展属性（`ColorSchemeExt.kt`）为 `ColorScheme` 扩展专属工业色彩属性（如 `selectedBorder`, `selectedBackground`, `cardBackground`, `destructiveBorder`, `pathBannerBackground`, `canvasBackground`, `artboardBackground`, `artboardBorder`, `canvasSelection`, `canvasGuideLine`, `codeAccent`, `inboundBadge`, `outboundBadge`, `brandNeutral`, `lightboxBrushPalette`, `appSwitchColors()` 等）；全软件业务组件 100% 统一且唯一面向 `MaterialTheme.colorScheme.*` 取色，彻底消灭散落硬编码 `Color(0xFF...)`；
  - **48 官方字段全覆盖**：严格对齐 Compose M3 官方 `ColorScheme.kt` 源码（Primary 科技蓝 `0xFF0D99FF`、Secondary 中性次色、Surface 5 阶动态容器全阶梯、`surfaceTint` 彻底中性化为 `0xFF16181D` 阻断环境光泛粉泛蓝、Error 纯正暗红 `0xFFEF5350`）；
- **字阶全量对齐紧凑标准 (`CompactTypography`)**：
  - 彻底清除业务代码中散落手写的 `fontSize = X.sp`，100% 严格复用系统官方字阶：默认正文 `bodyMedium` (13sp)、辅助副文本 `bodySmall` (11sp)、标准按钮 `labelLarge` (12sp)、微胶囊标签 `labelSmall` (10sp)、分段与卡片标题 `titleSmall` (12sp)；
- **全局主题原生组件兜底守护 (`AppShapes.extraLarge`)**：
  - 在 `AppTheme.kt` 中将 `AppShapes.extraLarge` 统一收窄锁定为 `RoundedCornerShape(8.dp)`；即使个别底层第三方或历史遗留代码不得不裸调官方原生 `Button` / `OutlinedButton`，其默认继承的 `extraLarge` 也会从源头收敛为 8dp 工业微圆角，坚决阻断胶囊药丸泄漏；
- **双布局模式 (`LayoutMode.COMPACT` vs `LayoutMode.TOUCH`) 动态适配与去硬编码红线**：
  - 所有组件禁止写死 `compactStyle = true` 等固定布局标志与任何 `.sp` 字号常数；
  - 所有控件尺寸、高度、标签宽度、输入框宽度、间距与图标大小 100% 读取 `LocalAppSpacing.current`（在 `CompactSpacing` 与 `DefaultSpacing` 中成对配置双态值）；
  - 所有字号 100% 读取 `MaterialTheme.typography.*`（配合 `spacing.isCompact` 自适应切换桌面高密度字阶与移动触控可读字阶），确保运行时切换布局模式即时全量生效。

### 3. 单一实体与单一 Composable 单一物理文件红线 (One Entity Per File)
全项目严格贯彻极其严苛的代码可维护性标准：
1. **一个类一个文件**：凡 `class`、`data class`、`interface`、`enum class`、`object` 必须独立保存在与其同名的单一物理文件内，严禁在文件头尾就地顺手声明；
2. **一个 Composable 一个文件**：除极简的内联 Slot Lambda 外，严禁在同一个 `.kt` 文件中声明 2 个或以上独立命名的 `@Composable fun`；
3. **单文件规模黄金区间**：UI 文件代码量严格控制在 **100 ~ 300 行** 黄金区间（上限不超过 400 行）；业务中枢类（ViewModel/Manager）超过 500 行必须强制采用 Delegate（委托模式）剥离。

### 4. 真实物理鼠标自动化接管安全倒计时与置顶弹窗体系 (Real Mouse Automation Safe Overlay)
在涉及底层物理光标移动、操作系统真实点击拖拽、Win32/Robot/UIAutomation 等真实物理输入驱动调用的场景下，系统强制推行三阶段安全门禁：
1. **前置门禁（置顶提示 + 安全倒计时）**：物理接管前必须弹出系统级置顶（Always On Top）全屏遮罩弹窗，显示明确告警并触发 3 秒倒计时（`3... 2... 1...`），倒计时结束前严禁发送任何鼠标事件；
2. **执行锁定态**：倒计时结束后切换为“正在执行鼠标自动化操作...”，维持置顶保护物理光标运行轨迹，防止用户误触与争夺；
3. **后置自愈闭环（即时告知 + 3 秒自动平滑关闭）**：操作结束后立即切换为“✅ 鼠标自动化操作已完成！”，展示 3 秒后自动淡出并关闭弹窗，恢复用户正常交互。

### 5. UI Studio 顶层弹窗与浮窗集中统管契约 (Dialog Single-Host Invariant)
为了杜绝由于局部 Composable 树尺寸约束（如右侧属性检查器、树节点）导致的弹窗尺寸被死锁截断（如宽度被卡死在几百 dp），以及父容器重组或滚动导致的弹窗闪退异常，UI Studio 实行**全局顶层集中挂载铁律**：
- **唯一宿主原则**：UI Studio 内所有的业务弹窗、浮动工具窗口、大尺寸数据配置器、复杂校验器（如 `ListDataEditorDialog`、`ImportAssetSheetDialog`、`NewViewDialog`、`UIProjectAiStudioDialog` 等），**100% 集中声明并挂载在根层级 `UIStudioDialogHost.kt` 中**。
- **严禁局部私自挂载**：严禁在属性面板（如 `ListPropertiesSection`）、树节点卡片（如 `UIStudioAssetTreeLeafItem`）、画布局部或深层子组件树中私自内嵌 `if (showDialog) MyDialog(...)`。
- **意图驱动与状态收口**：子面板或交互组件仅通过回调或向 ViewModel Delegate 发送意图动作（例如 `viewModel.canvasEditor.openEditListDataDialog(blockId)`）；展示状态统一收归到 `UIStudioState`（例如 `editingListDataBlockId: String? = null`），由 `UIStudioDialogHost` 在最外层全景视口中完成自适应布局与渲染。

### 6. 按钮与菜单强制封装原则 (AppButton / AppIconButton / AppMenu)
- 严禁在业务代码中裸调 Compose 原生 `Button`、`OutlinedButton`、`IconButton` 与 `DropdownMenu`。
- **`AppIconButton`**：尺寸与内部图标 100% 由四阶 `tier`（`MICRO` / `COMPACT` / `STANDARD` / `LARGE`）成对守恒接管，外部禁用 `.size()` 覆写，强制通过 `tooltip` 注入提示文案并支持加载防重点击。
- **`AppButton`**：尺寸与圆角由三阶 `tier`（`COMPACT` / `STANDARD` / `LARGE`，6dp/8dp 微圆角去药丸）与六类 `variant`（含内敛线框破坏态 `DESTRUCTIVE_OUTLINED`）统一接管，内置 `isLoading` 与 `tooltip`。
- **`AppMenu` / `AppDropdownMenu` / `AppDropdownSelect`**：二元分级宽度（`COMPACT 280dp` / `WIDE 320dp`）与双 Slot 几何贴边展开，支持 `AppDropdownSelect<T>` 四大预设形态、上下文右键就近弹出与视口边界防遮挡。
- 👉 **详细参数签名与用法速查**：[01 按钮与菜单](components/01_buttons_and_menus.md)

### 7. 表单输入与工业流线检查器原则 (Inputs & Inspectors)
- 统一封装 **`DropdownInputField`**（流线胶囊选择器）、**`SelectAllOutlinedTextField`**（Tab 全选与失焦/回车提交）、**`NumberOutlinedTextField`**（滚轮调值与范围 Clamp）、**`AppSearchField`**（34dp 紧凑搜索）与 **`ColorPickerField`**（十六进制与调色板）。
- 属性检查器（`InspectorPropRow`、`InspectorSectionHeader`、`InspectorCheckboxRow`、`InspectorSegmentedIconGroup`）遵循 50%/50% 双列栅格与左对齐规范；设置面板（`SettingItemRow`、`SettingGroupHeader`）遵循左侧固定 220dp 标签与右侧垂直共线规范。
- 👉 **详细参数签名与用法速查**：[02 输入与检查器](components/02_inputs_and_inspectors.md)

### 8. 弹窗、悬浮提示与异常视觉取证原则 (Dialogs, Tooltip & AppCrashDialog)
- **弹窗与确认闭环**：统一使用 `AppDraggableDialog`、`AppDialogHeader` 与 `AppConfirmDialog`（破坏性操作 `isDestructive = true`），经确认后通过 `executeConfirmedAction` 同步更新内存、后台清理物理文件并立即持久化。
- **Tooltip 智能翻转与气泡通知**：桌面端所有交互按钮强制挂载 `Modifier.tip(...)`（底边碰撞自动向上翻转防遮挡）；轻量反馈统一使用 `Toast.show` 单例分发。
- **应用内高保真异常取证 (`AppCrashDialog`)**：拦截 AWT EDT 与未捕获异常并路由至应用自建 `AppCrashDialog`，杜绝 OS 原生灰色模态框阻断事件循环与 MCP `capture_ui_snapshot` 截屏取证；点击「确定并退出」严格调用 `exitApplicationProcess(1)` 安全退出，同时支持「复制详情」与「尝试忽略」容灾。
- 👉 **详细参数签名与用法速查**：[03 弹窗与反馈](components/03_dialogs_and_feedback.md)

### 9. 分割线、滚动条与 TopBar 动态管线原则 (Splitter, Scrollbar & TopBar)
- **分割线手柄 (`VerticalSplitter` / `HorizontalSplitter`)**：基于 `Modifier.draggable` 与 `startDragImmediately = true` 实现零死区即时捕获，`onDragStopped` 确保重置拖拽状态防高亮锁死。
- **滚动条与首尾胶囊 (`VerticalScrollbarAdapter` / `HorizontalScrollbarAdapter`)**：可滚动容器默认接入滚动条适配器（`UIStudioPageTabBar` 等紧凑标签栏采用滚轮 + 渐变箭头 + 溢出清单替代），支持 `ScrollEdgeNavConfig` 一键直达首尾。
- **TopBar 扩展槽位与桌面无边框闭环 (`AppTopBar` & `AppExtensionRegistry`)**：通过 `OrderedExtensionItem` 语义 ID、`TopBarItem.flushEndPadding` 及通用平台扩展槽位（`AppExtensionSlots.TOP_BAR_RIGHT_ITEMS` / `TOP_BAR_CONTAINER`）实现零平台偏见扩展；`desktopApp` 直接在宿主模块注入全栏 AWT 拖拽双击、三联控制按钮（含费茨定律右上角贴边 `0.dp`）、`DesktopExitConfirmDialog` 退出确认闭环，以及桌面端专属 `desktop_skiko_rendering` 设置页。
- 👉 **详细参数签名与用法速查**：[04 布局分割线与顶栏](components/04_layout_scroll_and_topbar.md)

### 10. Markdown 渲染与高性能代码折叠原则 (AppMarkdown & AppMarkdownCodeBlock)
- **零装箱作用域折叠 (`CodeScopeFoldingEngine`)**：基于预分配原始数组栈支持括号、XML/HTML 标签与 Python/YAML 缩进三大策略，内置单行紧凑 JSON 自动美化（`formatIfCompactJson`）与 $\ge 80$ 行超长代码智能自动折叠（`computeInitialFoldedLines`），200 万字符扫描 $< 2\text{ms}$。
- **双单节点视口级虚拟裁剪**：将可见行号列（`DisableSelection`）与带内联折叠胶囊的代码正文合并为恒定 2 个 `Text` 节点，结合 `TextLayoutResult` 视口裁剪挂载行号折叠手柄。
- **全域收口复用**：报文档案、MCP 监控、配置片段、代码/JSON 预览统一复用 `AppMarkdownCodeBlock`，结构化问询与记忆卡片正文统一复用 `AppMarkdown`（首帧同步解析防闪烁）。
- 👉 **详细参数签名与用法速查**：[05 Markdown 与 AI 对话](components/05_markdown_and_ai_chat.md)

### 11. 界面尺寸与布局位置百分比缓存规范
- **全域归一化百分比持久化**：桌面主窗体、独立监控窗体、UI Studio 边栏/工具窗口、可拖拽弹窗及内部分栏面板（`VerticalSplitter` / `HorizontalSplitter`）的尺寸与坐标持久化，**必须统一使用相对于宿主屏幕可用区（usableBounds）或直接父容器的归一化百分比（`0f..1f`）**，严禁新增写死 `dp`/`px` 尺寸或绝对坐标的持久化字段。
- **非法与旧版缓存直接抛弃原则**：读取本地缓存时必须执行严格的有限值与合法区间校验（如 `isFinite()` 且落入规定上下限比例内）；凡识别到缺失、格式非法、越界或旧版非百分比字段的缓存数据，**一律直接抛弃，不作历史折算兼容，直接使用默认百分比值渲染显示**。
- **防抖与状态隔离**：尺寸与拖拽位置持久化需做防抖处理（建议 $\ge 300\text{ms}$），且绝不触发工程业务脏标记（`isDirty`）。
- **安全边界钳位**：运行时由百分比还原为像素/dp 后，必须配合最小可读宽度/高度下限与视口/屏幕边缘安全边距钳位。
- **核心容器与窗口默认比例参考基线**：
  - **独立性能监控窗（桌面原生独立窗口）**：默认比例 `0.65f × 0.80f`（宽度占屏幕 65%，高度占屏幕 80%）；
  - **UI Studio 工作台布局**：属性面板（`PROPERTY`）默认宽度占比 `0.30f`，AI 助手栏（`AI_CHAT`）默认宽度占比 `0.40f`，左侧一体化边栏（`VIEWS` / `HIERARCHY` / `PREVIEW`）默认宽度占比 `0.146f`；左侧一体化三栏高度权重默认为 `0.50f / 0.25f / 0.25f`（`leftViewsHeightWeight = 0.50f` / `leftHierarchyHeightWeight = 0.25f` / `leftPreviewHeightWeight = 0.25f`）；
  - **三大可拖拽/可缩放核心弹窗**：应用设置弹窗（`AppSettingsDialog`）、AI Studio 工程生成弹窗（`UIProjectAiStudioDialog`）、性能监控弹窗（`PerformanceMonitorDialog`）默认宽高比例统一为 `0.70f × 0.80f`。

---

## 三、 跨模块联动关系

设计系统贯穿整个项目的全部工作台与数十个弹窗组件，所有界面自适应读取 `LocalAppSpacing`、`AppTheme` 并在主题与尺寸发生全局调整时，实现一处变更、全应用秒级自动响应：
- **弹窗尺寸 Tokens 联动**：
  - `dialogAlertWidth` / `dialogConfirmWidth` (`0.28f`) 轻量告警与确认弹窗服务于 [01 工程大厅与项目管理体系](01_project_lobby_and_management.md) 的工程删除与 [05 素材资产管理系统](05_asset_library_and_disk_sync.md) 的切片物理删除二次确认；
  - `dialogConfigWidth` (`0.34f`) 配置弹窗服务于新建视图、编译环境配置、保存切片图片配置与真实物理鼠标自动化接管门禁（3 秒倒计时前置拦截、执行中锁定提示与完成后 3 秒自闭环）；
  - `dialogMediumWidth` (`0.45f`) 详情弹窗服务于任务历史记录、MCP 交互提问与通知中心；
  - `dialogLargeWidth` (`0.62f`) 与 `dialogHugeWidth` (`0.80f`) 宽屏弹窗服务于 [07 游戏工程管线与转译导出系统](07_game_project_pipeline_and_export.md) 的工程创建向导与转译导出配置中心；
- **基础交互手柄联动**：
  - `VerticalSplitter` 与 `HorizontalSplitter` 全量承载 [03 UI Studio独立工作台](03_ui_studio_workbench_and_layout.md) 与 [07 游戏专属工作台](07_game_project_pipeline_and_export.md) 的三栏拖拽排版；
- **统一下拉菜单与搜索栏联动**：
  - `AppMenu` 统一驱动 [06 AI多模态生成系统](06_ai_multimodal_and_agent_chat.md) 的模型下拉切换与 [05 素材资产管理系统](05_asset_library_and_disk_sync.md) 的右键上下文菜单；
  - `AppSearchField` 统一接管素材库与图层树的关键字动态过滤；
- **单实体代码规范与编译中枢联动**：
  - 单一实体单文件与 100~300 行黄金区间规范，为 [09 三网协同调试与MCP服务中枢](09_mcp_debugging_and_hot_reload.md) 中 IntelliJ IDEA MCP 的单文件毫秒级局部增量编译提供了物理基础。

---

## 四、 行业业务规则与安全红线

1. **【严禁硬编码尺寸 (Design Tokens)】**：代码评审中凡发现未经 Tokens 声明的裸 `dp` 常数（特殊 1px 细线除外），强制判定为不合格；
2. **【颜色 100% 统一收拢至 MaterialTheme.colorScheme（严禁散落硬编码任何 Color）】**：
   - 全软件所有组件（涵盖 UI Studio、大厅、设置中心、MCP 监控、弹窗与侧边栏）**绝对禁止在业务代码中手写任何 `Color(0x...)`、`Color.Red`、`Color.Green`、`Color.Black` 等私有硬编码颜色**；
   - **唯一合法取色源必须且仅能来自 `MaterialTheme.colorScheme.*`**；
   - 若官方 Material 3 调色盘未涵盖特定的桌面工业流线语义，**必须且仅能通过 Kotlin 扩展属性（`ColorSchemeExt.kt`）直接为 `ColorScheme` 扩展属性**（如 `theme.selectedBorder`, `theme.selectedBackground`, `theme.cardBackground`, `theme.destructiveBorder`, `theme.pathBannerBackground`, `theme.success`, `theme.warning` 等）；全软件业务层 100% 统一面向单一 API 入口 `MaterialTheme.colorScheme.*` 取色，彻底杜绝各自为政的颜色硬编码；
3. **【字阶 100% 统一收拢至 MaterialTheme.typography（严禁散落手写任何 fontSize = X.sp）】**：
   - 全软件所有 UI 视图组件**绝对禁止随手手写 `fontSize = 9.sp`、`10.sp`、`11.sp`、`11.5.sp`、`12.sp`、`13.sp` 等任意 `.sp` 硬编码字号**；
   - **唯一合法字阶源头必须且仅能来自系统统一的 `MaterialTheme.typography.*`**（严格对齐紧凑模式 `CompactTypography` 与 `COMPACT_DENSITY_SCALE` 物理像素补偿体系）：
     - 默认正文、输入框内容、属性数值：必须使用 `MaterialTheme.typography.bodyMedium`（**13.sp** / 行高 18.sp）；
     - 辅助副文本、说明提示语、只读路径：必须使用 `MaterialTheme.typography.bodySmall`（**11.sp** / 行高 16.sp）；
     - 标准操作按钮文案：必须使用 `MaterialTheme.typography.labelLarge`（**12.sp**，由 `AppButton` 统一接管）；
     - 属性检查器标签列 (InspectorPropRow)：必须使用 `MaterialTheme.typography.labelMedium`（**11.sp**）；
     - 微胶囊标签、微状态字：必须使用 `MaterialTheme.typography.labelSmall`（**10.sp** / 行高 14.sp，消灭手写 9sp）；
     - 检查器分段标题、卡片组标题：必须使用 `MaterialTheme.typography.titleSmall`（**12.sp**，加粗）；
     - 弹窗与顶栏主标题：必须使用 `MaterialTheme.typography.titleMedium`（**14.sp**）/ `titleLarge`（**16.sp**）；
4. **【国际化 I18n 铁律】**：严禁在 UI 文件中硬编码中英文字符串，新增文案必须通过 `strings.xml` 注册并由 `stringResource` 注入；
5. **【平台默认宽度逃逸铁律】**：所有全屏或宽屏自定义弹窗必须声明 `DialogProperties(usePlatformDefaultWidth = false)`，严禁破坏 Tokens 设定的目标物理尺寸；
6. **【真实鼠标自动化接管安全门禁铁律】**：凡是在测试、校准或自动化中需要真实接管物理鼠标设备时，**必须强制先弹出置顶弹窗并倒计时结束后方可开始操作；操作结束后立即提示告知并在 3 秒后自动关闭**，严禁静默直接夺取光标控制权；
7. **【图标按钮强制封装、图标尺寸阶梯与例外校验红线】**：全项目严禁裸调 Compose `IconButton` 散落手写随意尺寸，必须统一调用 `AppIconButton`（外框与内图标由 `tier` 成对守恒）；普通 `Icon(` 须统一使用 `LocalAppSpacing.current` 的扩展阶梯（`iconBadgeSize`/`iconMicroSize`/`iconInlineSize`/`iconCompactSize`/`iconStandardSize`/`iconLargeSize`/`iconXLargeSize`/`iconDisplaySize`/`iconHeroSize`），严禁误用 `iconButton*Size` 容器 Token 或新增 `< 12.dp`/非标 `.dp` 硬编码。全量现状、功能映射、固定例外清单及 `spec-verifier` 强制校验项详见 [rules/icon-and-sizing-contract.md](rules/icon-and-sizing-contract.md)；
8. **【标准操作按钮强制封装与圆角去药丸红线】**：全项目严禁裸写官方 Material 3 `Button` / `OutlinedButton` 导致 100dp 胶囊药丸泄漏，统一调用 `AppButton`，外框高度、内边距与字号必须且仅能由 `tier` 成对守恒接管，且形状强制为 6dp/8dp 工业微圆角；若个别底层场景必须使用原生官方组件，全局主题 `AppShapes.extraLarge` 统一收敛为 8dp 进行兜底保护；
9. **【未捕获异常应用内视觉取证与生命周期契约铁律】**：严禁任由底层弹出操作系统原生模态灰色 Error 对话框阻断 MCP 截图与事件循环。所有未捕获异常必须由 AWT 事件队列安全代理与 `GlobalCrashState` 路由至应用自建的 `AppCrashDialog`，确保 MCP 截图 100% 捕获完整报错画面与堆栈，点击确定并退出后严格遵循系统原有退出契约；
10. **【界面尺寸与布局位置归一化百分比缓存与非法抛弃铁律】**：严禁在本地缓存或配置文件中新增硬编码像素/dp 的绝对尺寸或窗口坐标持久化字段。桌面主窗体、独立监控窗体、UI Studio 边栏/工具窗口、可拖拽弹窗及内部分栏面板必须统一采用相对于宿主屏幕可用区（usableBounds）或直接父容器的归一化百分比（`0f..1f`）；凡读取到缺失、格式非法、越界或旧版非百分比字段的缓存数据，**一律直接抛弃，不作历史折算兼容，直接使用默认百分比值渲染显示**；运行时必须严格执行最小尺寸与屏幕边缘安全边距钳位，持久化须防抖（建议 $\ge 300\text{ms}$）且绝不触发工程业务脏标记（`isDirty`）。

---

## 五、 通用 UI 组件按业务速查分册 (`docs/components/`)

为避免单文件过长并方便按需精准检索，公共组件的函数签名、枚举约束与典型用法已按业务拆分为以下 5 个独立分册：

| 分册 | 涵盖核心组件 | 跳转链接 |
| :--- | :--- | :--- |
| **01 按钮与菜单** | `AppButton`、`AppIconButton`、`AppMenu`、`AppDropdownMenu`、`AppDropdownSelect`、`AppSubMenu`、`AppMenuItemRow`、`CursorMenuAnchor` | [components/01_buttons_and_menus.md](components/01_buttons_and_menus.md) |
| **02 输入与检查器** | `DropdownInputField`、`SelectAllOutlinedTextField`、`NumberOutlinedTextField`、`AppSearchField`、`ColorPickerField`、`InspectorPropRow`、`SettingItemRow` | [components/02_inputs_and_inspectors.md](components/02_inputs_and_inspectors.md) |
| **03 弹窗与反馈** | `AppDraggableDialog`、`AppDialogHeader`、`AppConfirmDialog`、`executeConfirmedAction`、`AppCrashDialog`、`Toast`、`Modifier.tip` | [components/03_dialogs_and_feedback.md](components/03_dialogs_and_feedback.md) |
| **04 布局分割线与顶栏** | `VerticalSplitter`、`HorizontalSplitter`、`VerticalScrollbarAdapter`、`ScrollEdgeNavConfig`、`AppTopBar`、`TopBarPipelineHelper`、`AppFocusCoordinator` | [components/04_layout_scroll_and_topbar.md](components/04_layout_scroll_and_topbar.md) |
| **05 Markdown 与 AI 对话** | `AppMarkdown`、`AppMarkdownCodeBlock`、`RenderStyledText`、`CommonChatStudioContent`、`CommonModelSelectionMenu`、`MentionDropdownPanel` | [components/05_markdown_and_ai_chat.md](components/05_markdown_and_ai_chat.md) |

---

> 📖 **全书导航**：[返回总览目录](README.md) · [上一章：07 游戏工程管线与转译导出系统](07_game_project_pipeline_and_export.md) · [下一章：09 三网协同调试与MCP服务中枢](09_mcp_debugging_and_hot_reload.md)
