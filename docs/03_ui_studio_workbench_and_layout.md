# UI Studio 独立工作台与切片排版系统功能说明书

> **模块归属**：`AppScreen.UI_STUDIO`（UI Studio 独立工作台）  
> **文档定位**：素材驱动排版、三栏响应式工作台、多视图多标签独立视口、图元编排与属性检查体系  
> **快速跳转**：[返回总览目录](README.md) · [上一章：02 外部文件只读隔离沙盒预览系统](02_external_sandbox_preview.md) · [下一章：04 切片图集导入与透明图智能去背校对系统](04_sprite_sheet_import_and_matting.md)

---

## 一、 模块核心定位

UI Studio 独立工作台是 UI Forge 针对现代游戏 UI 切片资产拼合与界面排版设立的专属工程环境，采用**纯切片素材驱动架构**：支持多视图界面管理、树形素材库拖拽组装、容器专属独立视口多 Tab 编辑、自由拖拽分割线、`T` 键激活 8 手柄边界变换与毫秒级属性检查。

```
┌────────────────────────────────────────────────────────────────────────────────┐
│                       UI Studio 独立工作台三栏布局体系                           │
├────────────────────────────────────────────────────────────────────────────────┤
│ 顶部工具栏: [返回大厅] [项目名称/分辨率] [视口Tabs: 主界面 | 弹窗容器] [导出配置] │
├─────────────────┬────────────────────────────────────────────┬─────────────────┤
│ 左侧复合工作面板 │ 中间交互画布舞台 (CanvasArea)               │ 右侧属性检查面板 │
│                 │                                            │ (PropertyPanel) │
│ ┌─────────────┐ │ ┌─ 独立视口标签栏 (Tabs) ────────────────┐ │                 │
│ │ 页面视图列表 │ │ │ [Main 视图 x] [Settings 弹窗容器 x] [+]  │ │ ├─ 图元类型选择 │
│ │ (ViewsPanel)│ │ └────────────────────────────────────────┘ │ ├─ 几何位置 (X,Y)│
│ ├─────────────┤ │                                            │ ├─ 几何尺寸 (W,H)│
│ │水平拖拽手柄 │ │  ┌──────────────────────────────────────┐  │ ├─ 不透明度调节 │
│ ├─────────────┤ │  │ 容器专属视口舞台 (画布 Fit to Window)  │  │ ├─ 锚点约束布局 │
│ │ 树形素材资产库│ │  │                                      │  │ └─ 对齐排版工具 │
│ │ (AssetPanel)│ │  │   ┌────────┐          ┌────────┐       │  │                 │
│ │ ├─ 图标文件夹│ │  │   │切片图元│ 拖拽微调 │切片图元│       │  │                 │
│ │ └─ 按钮切片 │ │  │   └────────┘          └────────┘       │  │                 │
│ │ [导入图集]  │ │  │                                      │  │                 │
│ └─────────────┘ │  └──────────────────────────────────────┘  │                 │
│ 垂直调宽分割手柄│ 底部右下角悬浮: [🤖 AI 项目架构师助手呼出胶囊] │ 垂直调宽分割手柄 │
├─────────────────┴────────────────────────────────────────────┴─────────────────┤
│ 底部状态栏: 画布缩放比 | 选中组件标识与图层深度 | 内存与性能监控指示灯         │
└────────────────────────────────────────────────────────────────────────────────┘
```

---

## 二、 核心功能清单

### 1. JetBrains IDEA 风格左右常驻工具条与可拖拽边栏架构 (Tool Stripe & Splitter System)
- **左右中三栏解耦与一体化左侧三段工作区**：
  - 最左侧常驻一条紧凑竖向图标工具条（`UIStudioToolStripeBar`），固定收纳一体化左侧工具组：**`视图`（`VIEWS`）、`图层树`（`HIERARCHY`）与 `预览`（`PREVIEW`）**；最右侧常驻一条竖向图标工具条，收纳 **`属性`（`PROPERTY`）与 `AI 助手`（`AI_CHAT`）**；原独立工具栏入口 `素材库`（`ASSETS`）已作为永久系统文件夹「资源」融合进左侧 `视图` 面板内部（历史布局配置自动迁移）；
  - 左侧一体化工具组展开时共用同一左侧栏宽度（`leftPanelWidth`），按固定自上而下顺序 **`视图 → 图层 → 预览`** 垂直堆叠，各面板均可独立点击工具条图标或面板折叠按钮显隐，多面板同时展开时通过 `HorizontalSplitter` 自由调节各自高度权重，默认高度权重分配为 **`0.50f / 0.25f / 0.25f`**（`leftViewsHeightWeight = 0.50f` / `leftHierarchyHeightWeight = 0.25f` / `leftPreviewHeightWeight = 0.25f`）；
  - 左侧边栏容器、中间交互画布与右侧边栏容器（`UIStudioSidePanelContainer`）通过 `VerticalSplitter` 相互解耦，支持双向自由拉伸；**工具窗口宽度持久化字段已统一采用相对容器宽度的归一化百分比至 `workspace_layout.json` 的 `toolWindowWidthRatios` 字段**（默认属性栏 `PROPERTY = 0.30f` / AI 助手栏 `AI_CHAT = 0.40f` / 左侧一体化面板 `VIEWS`、`HIERARCHY`、`PREVIEW` 统一为 `0.146f`；非法或旧版非百分比缓存直接抛弃回退默认值）；
  - 在左侧「视图」面板单击任意视图页、素材项或 `src` 代码文件时，若左侧「预览」面板处于关闭状态，系统将自动展开「预览」面板（`ensureLeftPreviewVisible`）以便即时预览。
- **右侧跨区拖拽与布局状态持久化**：
  - 右侧工具条图标长按或拖拽超越 `touchSlop` 阈值后，触发悬浮胶囊跟随（`UIStudioToolDragOverlay`），支持在右侧顶部与底部停靠槽之间移动与上下分屏，布局状态实时持久化至 `workspace_layout.json` 的 `toolWindowLayout` 字段（兼容迁移旧版配置）。
- **顶栏左右侧边栏对称折叠切换 (`SidebarToggleIcons`)**：
  - 顶部工具栏提供左侧边栏与右侧边栏独立切换按钮（`UIStudioTopBarItems`），统一采用对称布局面板矢量图标（`PanelLeftFilled` / `PanelLeftOutlined`、`PanelRightFilled` / `PanelRightOutlined`）；
  - 展开态以实心侧栏填充配合 `FILLED_TONAL` 底色高亮，收起态以空心线框配合次级灰显，并与状态感知悬浮提示（展开/收起左/右侧面板）联动；收起时仅隐藏面板内容区，左右常驻工具条始终保留。

### 2. 页面视图管理系统 (ViewsPanel)
- **「视图 → 资源 → 源码」常驻手风琴三根结构与永久系统栏**：
  - 视图面板移除原顶部“视图界面”标题行，改为「搜索框 + `+` 新建图标按钮」单行，在其下方固定展示三个不可删除、不可重命名、且永不随内部列表滚动隐藏的常驻手风琴根栏（文案随系统语言自动切换：`uistudio_root_view_title` / `uistudio_root_res_title` / `uistudio_root_src_title`，其中 `uistudio_root_view_title` 中文显示名称已由「视图」调整为「界面」，形成「界面 → 资源 → 源码」显示语义）；
  - 采用**单展开置顶排序与独立滚动进度持久化**：展开任意根栏时该根栏自动置顶并占据主列表区域（`weight(1f)`），其余折叠根栏按基础顺序（`视图 → 资源 → 源码`）停靠底部；`view` / `res` / `src` 各自持有独立的 `LazyListState`，切换根栏后保持各自滚动位置；
  - 三个根分区（`视图` / `资源` / `源码`）标题栏（含折叠态）及列表空白处均支持右键上下文菜单：统一提供公用项（新建文件夹、全部展开、全部折叠、在资源管理器中显示、刷新）与专属项（`视图`：新建空白页面；`资源`：导入切片图集、导入文件(支持多选)、导入文件夹，其中文件与文件夹导入统一调用项目官方 `FileKit` 原生系统对话框 `rememberMultiFilePicker` + `rememberFilePicker(isFolder = true)`）；
    1. **「视图 (`view`)」根栏 (`SYSTEM_VIEWS_FOLDER_ID`)**：默认展开，使用 `Layers` 功能图标；承载全部用户视图文件夹与视图页（`Delete` 键仅在视图根栏展开且显式选中视图页面时触发删页）；
    2. **「资源 (`res`)」根栏 (`SYSTEM_ASSETS_FOLDER_ID`)**：使用 `Inventory2` 功能图标；完整融合原 `ASSETS` 素材库全部文件夹与素材项，支持子文件夹右键菜单（新建子文件夹、重命名、在文件管理器中打开、删除）、素材多选、Ctrl/Shift 连选、右键重命名/删除以及直接拖拽素材至画布生成图元；
    3. **「源码 (`src`)」根栏 (`SYSTEM_SRC_FOLDER_ID`)**：使用 `Code` 功能图标；映射已配置且初始化的导出工程源码目录（优先识别 `<gameProjectPath>/game/src`，回退 `<gameProjectPath>/src`）；未配置导出工程时右侧显示锁定图标（`Lock`），点击弹出「绑定导出游戏工程目录」激活弹窗；已配置后单击源码文件在左侧「预览」面板实时呈现只读等宽代码预览（支持横纵滚动）。
  - **统一排序规则**：同级目录严格遵循 **「文件夹在前，文件/页面在后，同类型按词典序升序」**。
- **多页面/多场景统一管理**：
  - 支持在一个工程中创建并管理多个独立的游戏视图（如 Main 主界面、Lobby 大厅、Settings 设置弹窗、Backpack 背包等）；
  - 支持视图新建、重命名、复制副本、右键「打开所在文件夹」（高亮定位至磁盘 `pages/{id}.json`）与物理删除（含二次确认保护）；
  - 单击视图项仅选中（支持与文件夹混合多选），**双击视图项**在顶部标签栏开启或激活独立视口并自动展开左侧预览面板（`openViewTab` + `ensureLeftPreviewVisible`）；打开页面时按需从本地磁盘重新加载，关闭页面时立即清空内存图元数据以释放占用并保证磁盘单一事实源。
- **新建视图自定义尺寸与快捷预设配置 (NewViewDialog)**：
  - **主选项：自定义宽高纯整数输入框**：弹窗顶部核心区域提供「画布尺寸 (自定义输入)」的宽度 (W) 与高度 (H) 并列输入框，统一接入 `NumberOutlinedTextField`（整数模式），严密过滤小数点与浮点片段，仅允许纯整数输入；默认自动带入当前工程的全局基准分辨率，支持滚轮/拖拽平滑调值及 100~10000 范围限制校验；
  - **次级选项：快捷预设配置列表**：提供「横屏大屏 (1920×1080)」、「横屏标清 (1280×720)」、「竖屏高清 (1080×1920)」与「移动端小屏 (720×1280)」四组行业常用标准分辨率快捷配置（彻底移除同值冗余的「继承工程」选项）。点击任意预设卡片即可秒级填充至上方宽高输入框；当自定义数值与某预设精确匹配时（首项匹配原则），该预设卡片自动高亮选中并呈现紫色背景与勾选标记；一旦用户手动改写数值脱离预设，预设项自动脱钩取消高亮；
  - **人机工程学与规范化保障**：严格遵循 8pt 设计系统与 `dialogAlertWidth` 紧凑尺寸，内置完备的 I18n 国际化双语支持与 `AppIconButton` 悬浮提示。
- **树状逻辑文件夹与内置可编辑模板菜单 (`UIStudioViewsNewMenu` & `UIStudioViewFolderRow`)**：
  - 点击顶部「+ 新建」按钮弹出 `AppMenu` 分层菜单，支持：**新建空白页面**、**新建视图文件夹**、**添加内置模板**（二级菜单：`init` 初始化与提示包、`common` 公共等待与公告包），以及同步整合的**素材导入分组**（导入切片图集、导入文件(支持多选)、导入文件夹）；内置模板从项目内置缓存 `templates/builtin_ui/{init|common}/pages/*.json` 读取完整可编辑视图，并自动通过 `StudioAssetManagerService` 同步将关联切片入库；创建全新 UI Studio 工程（`TemplateRepository.createStudioProject`）时，默认自动注入 `init` 与 `common` 两个内置模板包及其切片资产；
  - 视图逻辑文件夹支持多级嵌套（统一采用 `spacing.extraLarge * depth` 层级缩进，视觉层次清晰）、展开/折叠（展开/折叠状态会实时持久化写入工程私有目录的 `workspace_layout.json` 中的 `expandedViewFolderIds` 字段，并在重新进入工程时自动过滤无效 ID 并无损恢复展开状态）、右键新建子文件夹/重命名/「打开所在文件夹」（`revealViewFolderInExplorer` 物理定位至工程 `pages/` 目录）/删除（级联一并删除文件夹内的所有子文件夹与视图界面，并允许删空全部视图），支持将单个或多个选中视图自由拖拽放入文件夹或拖回根目录；
  - **右键菜单鼠标跟随定位 (`CursorMenuAnchor`)**：视图行、视图文件夹行、页面标签页、素材库文件夹/切片项以及图层层级节点均支持捕获鼠标右键点击坐标（`contextMenuClickableAt` / `PointerEventPass.Initial` 二次按键）并挂载 `CursorMenuAnchor`，使 `AppMenu` 在光标点击处就近弹出；点击行尾 `MoreVert` 更多按钮时，菜单精准锚定在该按钮下方弹出（不再左对齐整行边缘）；
  - **视图面板 PC 端混合多选交互与批量管理 (`UIStudioViewsBatchBar` & `UIStudioViewsBatchMoveDialog`)**：
    - 文件夹与视图文件支持**统一树级混合多选**（状态字段 `selectedViewFolderIds` + `selectedViewIds` + 统一锚点 `lastSelectedViewTreeKey` `"folder:<id>"` / `"page:<id>"`）：单击文件夹仅选中（高亮 `selectedBackground`/`selectedBorder`），点击左侧折叠箭头或双击文件夹展开/折叠；单击视图文件仅选中（不打开页面），**双击视图文件**才打开页面标签页并展开预览面板；
    - 支持 `Ctrl/Cmd + 单击`（跨文件/文件夹混合追加或反选）、`Shift + 单击`（按当前可见树节点顺序 `visibleViewTreeKeys` 混合区间连选）、`Ctrl/Cmd + A` 全选可见文件与文件夹、`F2` 重命名单个文件或文件夹、`Esc` 清空全部选中态（在 `isTextInputActive` 文本输入焦点下自动放行绝不拦截搜索框输入）；
    - 混合多选态（`selectedViewIds.size + selectedViewFolderIds.size > 1`）时直接在搜索框原槽位原位替换为微型批量操作栏（`UIStudioViewsBatchBar`；纯选文件夹无视图时禁用「批量打开标签页」按钮），支持批量移动至文件夹（`UIStudioViewsBatchMoveDialog` 自动禁用已选文件夹及其后代以防循环嵌套）、全选、取消多选与统一级联批量删除（区分纯视图、纯文件夹与混合删除确认文案）；
    - 在已选中的文件夹或视图文件上右键保留混合多选集合并弹出批量操作菜单，未选节点上右键自动切为该节点单选并弹出常规菜单；
  - 支持在视图栏选中单个或多个文件/文件夹后直接按 `Delete` 键唤起单删/混合批量删除二次确认（与画布图元删除、素材库删除按当前活跃交互焦点区域 `UIStudioFocusArea` 精准分流，互不干扰）。
  - **存储平级与跨文件夹全局同名唯一约束**：所有视图在磁盘 `pages/{id}.json` 依然保持平级同目录存储，新建与重命名强制执行跨文件夹全局同名唯一拦截；
  - **导出合包语义绑定**：位于根目录的视图导出为独立单页 `{pageId}.json`；位于逻辑文件夹（含子文件夹）内的视图导出时强制按所属顶级根文件夹合并为单个 `{rootFolderName}.json`。

### 3. 多标签独立视口与组件-页面一体化系统 (Viewport Tabs & Component-Page Unification)
- **复合组件与视图页面 (UIStudioPage) 1:1 单实例强绑定**：
  - UI Studio 彻底废除传统易割裂的独立 `CONTAINER` 类型概念，实行“组件即页面”的一体化架构；
  - 凡是由多切片组合而成、或包含内部子图元的复合组件（例如老虎机滚轴 `slots_window`、控制底栏 `bottom_control_hud`），系统均自动在工程中为其生成并绑定对应的独立子页面（`UIStudioPage`），具有独立的视口分辨率、背景色与子图元列表；
  - 左侧「视图界面」面板采用层次化树状渲染，根页面下方紧随并缩进展示其所绑定的子页面（带有 `↳` 箭头与专属「组件」徽章）；
- **组件页面视口新开与聚焦（仅限独立页面 VIEW 打开 Tab 铁律）**：
  - **能用顶部 Tab 打开的只能是单独页面的 `VIEW`**：仅当组件为绑定了独立页面（`targetPageId != null` 且在 `studioPages` 中真实存在）的 `VIEW` 组件时，双击画布或图层树中的该组件（或在左侧「视图界面」单击该页面条目），系统才会在顶部标签栏新开或激活对应的独立页面标签页（`openViewTab`）；
  - **严禁非独立页面容器打开临时 Tab**：普通的非独立页面内联容器（`targetPageId == null`）双击或右键不再打开临时容器 Tab，顶部标签栏（`UIStudioPageTabBar`）100% 纯粹承载真实存在的独立页面（`UIStudioPage`）；
- **父子页面双向联动与独立性守恒**：
  - **主界面调整不影响子组件**：在主页面（如 MainPage）调整该复合组件整体的 X/Y 或宽高时，仅改变其在主页面的承载形态，子组件内部的相对坐标与排版保持独立守恒；
  - **子界面修改实时镜像回显**：在组件子页面内部选中子图元修改 X、Y、宽 W、高 H 时，不仅当前子页面画布与微缩预览图即时变化，主页面中的对应复合组件也会实时镜像更新；
  - **图元 1:1 真实渲染与图片缩放模式 (`ImageScaleMode`)**：画布背景阴影层与图元渲染层分离解耦，图元使用 `requiredSize` 严格按照属性面板 `宽 W × 高 H` 1:1 真实尺寸渲染（不因大于画板而被夹紧或被底板阴影裁剪）；`IMAGE` 图元独立使用 `ImageScaleMode`（与图片编辑器离线烘焙 `ImageResizeMode` 解耦），默认 `NONE`（整图按目标宽高直接填充），并支持 `NINE_PATCH`（九宫格四角保护实时绘制，导出 `scale9Grid: [left, top, centerW, centerH]`）与 `TILED`（按原图自然像素尺寸平铺填充，导出 `scaleByTile: true`）；
- **标签页状态管理、溢出滚动引导与职能单一化 (`UIStudioPageTabBar`)**：
  - 顶部标签栏统一管理所有根页面与组件子页面 Tab，支持多标签平滑切换、关闭当前/其他/全部标签页（`AppIconButton` COMPACT 阶）；新建视图入口统一且唯一收拢于左侧「视图界面」面板 Header，确保顶栏功能纯粹；
  - **隐藏式横向滚动与双侧渐隐方向提示**：标签栏隐藏底部可视滚动条以保留紧凑空间与完整触控区，同时支持鼠标滚轮横向滚动，并在左右两端存在溢出隐藏标签时动态展示渐变遮罩与方向提示箭头（`<` / `>`），清晰传达可横向滚动状态；
  - **溢出隐藏页面下拉弹窗**：当标签栏横向超出视口范围（`scrollState.maxValue > 0`）时，右侧自动呈现下拉箭头按钮（`Icons.Default.KeyboardArrowDown`），点击在按钮正下方 `4dp` 处展开 `AppMenu`（通过 `Modifier.matchParentSize()` 与 `isUpwardExplicit = false` 锚定底边防遮挡按钮本体），分区展示「被隐藏的页面」（视口外/被裁切的未完整显示页面）与「当前可见页面」，支持点击直接切换并自动滚动居中显示，以及行内一键关闭标签页（含未保存脏页保护）。
  - **Tab 未保存标识与脏页关闭拦截**：页面存在真实内容修改（增删改图元、调整坐标尺寸/属性、重命名或修改画布分辨率）时，对应 Tab 标题旁实时呈现 `6.dp` 橙色未保存圆点标识（附悬停提示）；纯粹的画板平移/缩放视口相机操作（`onPan`/`onZoom`/`zoomIn`/`zoomOut`/`resetZoomTo100`）仅同步持久化至 `viewport_cache.json`、以及参考底色设置（无变更守卫且即时落盘保存）均不会激活 `dirtyPageIds`；执行关闭单个、关闭其他或关闭全部标签页时，若目标包含未保存脏页，自动拦截并弹出三按钮确认弹窗（「保存并关闭」/「不保存」/「取消」），支持单页与多页批量提示；关闭后立即清空对应页面内存图元数据。
  - **视图删除与失效标签状态感知**：主动删除视图时优先切换至相邻已打开标签页（无已打开标签则清空画布并重置容器编辑态）；若外部或异步操作导致已打开标签指向已删除页面，标签栏显示红色删除线与「已删除」徽章，画布中央显示「视图已被删除」提示卡片与一键关闭失效标签按钮。

### 4. 素材库 PC 端多选交互与批量管理 (AssetPanel)
- **标准修饰键与快捷键多选/取消**：支持常规单击（单选）、`Ctrl/Cmd + 单击`（追加/反选）、`Shift + 单击`（区间范围连续多选）、`Ctrl/Cmd + A` 全选与 `Esc` 一键取消选中；`Esc` 通过「面板本级 `onKeyEvent` → `UIStudioScreen.Scaffold` → `AppFocusCoordinator.escapeFallbackHandler` 根容器兜底」三层链路保障任意非文本焦点下均可即时清除选中状态；
- **标题栏右侧原位批量操作栏 (`UIStudioAssetBatchBar`)**：多选（>1）时保持标题栏左侧图标、标题与总数徽章不动，直接将标题栏右侧常规工具按钮组原位替换为紧凑内联批量操作条（`AppShapes.small`、`spacing.inspectorFieldHeight`），展示已选 N 项徽章、全选、取消多选（`Esc`）与批量删除按钮，彻底避免列表纵向抖动；
- **统一收敛快捷键 (`Delete` / `F2`) 与作用域联动**：物理按键 `Delete` 与 `F2` 已统一收敛为全局 `ShortcutAction.DELETE` / `ShortcutAction.RENAME` 在 `KeyDown` 时刻分发，并与 `UIStudioFocusArea` 作用域精准对齐：当焦点位于素材面板（`ASSET_LIBRARY`）时，按下 `Delete` 唤起素材批量删除二次确认弹窗；当焦点位于画布（`CANVAS`）或图层树（`HIERARCHY`）时，按下 `Delete` 触发图元删除、按下 `F2` 触发节点原位重命名；在任意文本输入态（`isTextInputActive == true`）下强制放行给文本输入控件，避免误触；
- **专属右键多选上下文菜单与光标跟随锚定**：在素材文件夹或素材切片上右键时，弹出菜单通过 `CursorMenuAnchor` 跟随鼠标点击坐标就近弹出，点击行尾 `MoreVert` 按钮时锚定于按钮下方；在已多选素材上右键保留多选集合并弹出批量操作菜单，支持批量彻底删除、批量跨文件夹移动（`moveAssetsToFolder`）、全选与取消选择；
- **图层层级树类型图标、工具栏对齐、共用右键/双击、在库中定位与页面扩展类型 (`UIStudioHierarchyPanel`、`UIStudioHierarchyItem`、`UIStudioBlockActions`、`ReplaceBlockDialog` & `UIStudioMainViewInspector`)**：图层层级面板顶部搜索栏右侧「一键全部锁定/解锁」与「一键全部显示/隐藏」图标均递归扫描全层级子树（含嵌套 `children`）计算状态，并在眼睛图标后追加与下方行末 `MoreVert`（`20.dp`）严格等宽的 `20.dp` 占位 `Spacer`，确保顶部锁与眼睛与下方每行 `UIStudioHierarchyItem` 中的锁与眼睛垂直对齐；图层层级节点左侧统一显示组件类型图标（`block.type.getIcon()`，不再直接覆盖原图缩略图，使 `IMAGE` 与 `LOADER` 等类型一目了然）；图层树与中间渲染画布通过公共组件 `UIStudioBlockActions.kt` 共用同一套双击处理（`handleUIBlockDoubleClick`：支持打开引用子页面、`LIST.defaultItem` 子项页以及 `IMAGE` 图元双击打开 `UIStudioImageEditorDialog`）与上下文右键菜单（`UIBlockContextMenuContent`：包含「打开关联页面」「在库中定位」「转换成组件」「替换」「重命名」「锁定/解锁」「隐藏/显示」「置顶」「置底」「复制 ID」「删除」等），画布右键自动区分拖拽平移与纯点击弹出并跟随光标定位；点击「在库中定位」自动展开左侧栏及「资源」根手风琴、逐级展开祖先文件夹、选中目标切片并平滑滚动定位到该资源；页面扩展组件类型（默认 `panel` 即「(无)」，可选 `button`/`label`/`progressbar`/`scrollbar`/`slider`/`combobox`）在右侧「视图页面属性」检查器的「组件类型」下拉框中设置；右侧图层「组件属性」面板中的「组件类型」一律只读展示（`enabled = false`）；
- **画布选中图元临时置顶开关**：全局通用设置新增「画布选中图元时临时置顶显示」（`BRING_SELECTED_BLOCK_TO_FRONT_IN_CANVAS`，默认关闭 `false`），关闭时画布选中图元严格遵循原有图层 Z-Order 渲染而不临时压盖上层组件；开启时方才将选中图元临时提升至最顶层展示。
- **二次确认防误触**：批量删除强制弹出 `AppConfirmDialog`，经用户授权后物理抹除磁盘文件并即时原子刷盘。

### 5. 素材切片拖拽排版与画布交互
- **切片拖拽即生成图元**：
  - 支持从左侧素材库中选中任意切片，直接拖拽至中间画布释放；
  - 系统自动根据切片真实物理分辨率初始化图元尺寸，并自动挂载对应切片资产 Hash；
- **微观对齐与智能吸附**：
  - 画布内置边缘几何对齐辅助线，图元在移动或拉伸时，靠近相邻图元或容器边缘（$\le 5\text{px}$）自动触发磁力吸附；
  - **选中即现 8 手柄变换模式 (`UIStudioBlockSelectionOverlay`)**：点击选中任意未锁定图元即默认激活 `isTransformMode = true`，在最高置顶层直接渲染双层高对比外框、8 个圆点拉伸手柄与防遮挡尺寸 HUD 药丸（移除静态四角小橙块避免遮挡），并通过 `RectTransformHelper` 实现光标 0 滞后拉伸缩放；按下 `T` 键可按需切换显隐 8 手柄，按下 `Esc` 键或点击画布空白区域直接取消选中并清除选框，切换视图自动复位；
  - 画布实时通过 `UiGeometryHelper.updateViewport` 同步舞台视口位置与缩放倍率，保障 MCP `capture_ui_snapshot` 对单图元做精准窗口局部裁剪截图。

- **画布点击选中与锁定图元穿透规则**：
  - **当前渲染层级作用域隔离**：主视图顶层图元或独立容器直接子图元仅以其自身 `bounds` 作为点击、双击、拖拽与右键命中范围（通过 `UIStudioBlockItem(..., isInteractive = isDirectScopeBlock)` 门禁控制，`isDirectScopeBlock = !info.isFromReferencePage && info.block.id == info.rootBlockId`）；
  - **预览图元与嵌套子图元纯视觉穿透**：展开的引用页面预览图元（`targetPageId` / `LIST` 预览项）与内联嵌套子图元不挂载 `.pointerInput(Unit)`，即使局部坐标超出父容器 `bounds`（例如负坐标或宽高溢出），也只做视觉渲染并在 Compose Hit-Test 阶段完全穿透，绝不截获指针事件或反向选中外层容器；
  - **锁定图元穿透与统一作用域检索**：锁定图元同样不挂载 `.pointerInput(Unit)` 实现事件穿透；外层左键单击与右键上下文菜单统一通过 `UIBlockUtils.findDirectScopeHitBlock` 在直接作用域图元自身 `bounds` 中检索（右键支持锁定图元兜底及「选中置顶」优先级匹配），外层点击命中检测统一结合 `scale` 与 `density` 逆映射至 `.dp` 逻辑坐标系，确保在不同 DPI 与布局模式下均能精准命中图元。
- **画布平移抓手与触控板双击拖动协同规则 (`AppFocusCoordinator`)**：
  - 支持鼠标右键拖动、中键拖动、「按住空格键 + 左键/触控板双击拖动」，以及 **「`H` 键 / 工具栏 `PanTool` 抓手开关」切换模式**（点按切换后无需按住任何键盘按键，即可直接用触控板双击拖动或左键拖动整个画布，再按 `H` / `V` / `Esc` 退出，彻底绕开 Windows 精确式触控板打字防误触限制）；全部平移手势均在 `PointerEventPass.Initial` 原生帧流中完成 `Press -> Move -> Release`（含 `isSpaceDragging` 锁存与事件全消费），避免与图元点击、双击或拖拽冲突；
  - 通过全局 `LocalAppFocusCoordinator` 管理非文本持焦令牌（`activeNonTextFocusOwner`）、`InterceptPlatformTextInput` 全局文本输入会话计数（`isTextInputActive`）与画布抓手转发处理器（`spacebarHandler`）：仅当焦点未落在受控非文本画布/面板上时 `App` 根容器才主动收回文本框焦点，确保按住空格或点按 `H`/`V`/`Esc` 在焦点位于顶部栏/按钮/选项卡时均能可靠响应，同时在属性输入框、搜索框与 AI 对话框等文本输入焦点下绝不拦截输入；应用窗口切后台失焦、进入重命名/模态弹窗或激活文本输入时自动归零临时空格抓手状态。
  - **抓手链路关键状态日志 (`SpacePan`)**：过滤 `KeyEventType.Unknown` / 连续重复 `KeyDown` 噪音，仅在空格/抓手状态跃迁或抓手拖拽起始点记录精简的 `SpacePan` 调试日志，兼顾问题排查与日志可读性。
- **UI Studio 统一快捷键一览表**：
  工作台业务快捷键全部收敛至 `shared/commonMain` 由 `ShortcutAction` 与 `App.kt` 统一管理（支持在「系统设置 → 快捷键」中自定义），常规动作统一于 `KeyDown` 触发；强绑定瞬态 UI 状态的交互键通过局部白名单豁免监听：

  | 分组 | 动作名称 / 枚举标识 | 默认键位 | 触发时机与作用域 | 说明 |
  | :--- | :--- | :--- | :--- | :--- |
  | **历史记录** | 撤销 (`UNDO`) | `Ctrl+Z` (`Cmd+Z`) | `KeyDown` / 全局非文本输入态 | 回退画布与页面编辑快照 |
  | **历史记录** | 重做 (`REDO`) | `Ctrl+Y` (`Cmd+Shift+Z`) | `KeyDown` / 全局非文本输入态 | 前进重做画布与页面编辑快照 |
  | **工程文件** | 保存项目 (`SAVE`) | `Ctrl+S` (`Cmd+S`) | `KeyDown` / 全局（允许文本输入态穿透） | 保存工程数据并原子刷盘 |
  | **编辑与图层** | 复制图层 (`COPY`) | `Ctrl+C` (`Cmd+C`) | `KeyDown` / 画布/图层树选中图元 | 复制当前选中图元至剪贴板 |
  | **编辑与图层** | 粘贴图层 (`PASTE`) | `Ctrl+V` (`Cmd+V`) | `KeyDown` / 全局非文本输入态 | 粘贴剪贴板图元到当前页面 |
  | **编辑与图层** | 剪切图层 (`CUT`) | `Ctrl+X` (`Cmd+X`) | `KeyDown` / 画布/图层树选中图元 | 剪切当前选中图元至剪贴板 |
  | **编辑与图层** | 克隆图层 (`DUPLICATE`) | `Ctrl+D` (`Cmd+D`) | `KeyDown` / 画布/图层树选中图元 | 原位克隆当前选中图元 |
  | **编辑与图层** | 全选图层 (`SELECT_ALL`) | `Ctrl+A` (`Cmd+A`) | `KeyDown` / 画布/图层树 | 选中当前页面直接作用域全部图元 |
  | **编辑与图层** | 重命名图层 (`RENAME`) | `F2` | `KeyDown` / 图层树或素材库选中项 | 激活当前图元或素材的原位重命名输入框 |
  | **编辑与图层** | 删除图层 (`DELETE`) | `Delete` (`Backspace` on Mac) | `KeyDown` / 依 `UIStudioFocusArea` 作用域 | 选中图元直接删除 / 素材面板唤起二次确认弹窗 |
  | **编辑与图层** | 切换变换手柄 (`TOGGLE_TRANSFORM`) | `T` | `KeyDown` / 画布选中图元 | 切换 8 向拉伸手柄与尺寸 HUD 药丸显隐 |
  | **8向微调** | 向上微调 1px (`MOVE_UP`) | `Up` | `KeyDown` / 画布选中图元 | 沿 Y 轴向上移动 1 像素 |
  | **8向微调** | 向上快移 10px (`MOVE_UP_FAST`) | `Shift+Up` | `KeyDown` / 画布选中图元 | 沿 Y 轴向上快速移动 10 像素 |
  | **8向微调** | 向下微调 1px (`MOVE_DOWN`) | `Down` | `KeyDown` / 画布选中图元 | 沿 Y 轴向下移动 1 像素 |
  | **8向微调** | 向下快移 10px (`MOVE_DOWN_FAST`) | `Shift+Down` | `KeyDown` / 画布选中图元 | 沿 Y 轴向下快速移动 10 像素 |
  | **8向微调** | 向左微调 1px (`MOVE_LEFT`) | `Left` | `KeyDown` / 画布选中图元 | 沿 X 轴向左移动 1 像素 |
  | **8向微调** | 向左快移 10px (`MOVE_LEFT_FAST`) | `Shift+Left` | `KeyDown` / 画布选中图元 | 沿 X 轴向左快速移动 10 像素 |
  | **8向微调** | 向右微调 1px (`MOVE_RIGHT`) | `Right` | `KeyDown` / 画布选中图元 | 沿 X 轴向右移动 1 像素 |
  | **8向微调** | 向右快移 10px (`MOVE_RIGHT_FAST`) | `Shift+Right` | `KeyDown` / 画布选中图元 | 沿 X 轴向右快速移动 10 像素 |
  | **局部豁免** | 临时平移抓手 | `Spacebar` (长按) | `KeyDown`/`KeyUp` 瞬态监听 | 按住空格键临时切抓手，配合鼠标左键/触控板拖动画布 |
  | **局部豁免** | 点按抓手模式切换 | `H` / `V` | `KeyDown` / 无修饰键点按 | 点按 `H` 开启/退出抓手模式，按 `V` 或 `Esc` 退出 |
  | **局部豁免** | 取消与退出 | `Escape` | `KeyDown` / 三层级联兜底 | 优先退出手柄变换/退出抓手/取消多选/关闭弹窗灯箱 |

### 6. 右侧动态属性检查器 (PropertyPanel) 与工业流线排版体系
- **100% 纵向全高舒展视口与单一工业流线风 (STUDIO_COMPACT)**：
  - 彻底废除旧版高占位经典卡片风（`UIStyleMode.MATERIAL_CARD`），将工业流线风确立为全系统唯一排版标准（无冗余外层卡片套娃、折叠分组标题 `InspectorSectionHeader` 极简分隔、双列对称垂直共线）；
  - 数值调节与表单组件 100% 统一收拢至极简封装组件体系：**唯一通用行容器 `InspectorPropRow`**（左列固定 `inspectorLabelWidth`、右列统一 `weight(1f)` 锁死全行左起基准线与 50%/50% 双列栅格）、`InspectorSectionHeader`、`InspectorCheckboxRow`、`InspectorSegmentedIconGroup`，以及升级后的统一组件 `DropdownInputField`（底层接入 `AppMenu` + `AppMenuItemRow` + `Modifier.matchParentSize()` 向下 4dp 精准展开防遮挡）、`NumberOutlinedTextField`（支持内嵌前缀标签 `prefixTag` 实现与文本/下拉控件 0 误差左对齐）、`SelectAllOutlinedTextField`（失焦/回车自动提交 + 高对比主色光标）与 `ColorPickerField`（`showFloatingLabel = false` 流线配色行）；
  - 全部尺寸（高度、标签宽度、输入框宽度、间距、图标尺寸）与字号 100% 动态取自 `LocalAppSpacing.current` 与 `MaterialTheme.typography.*`，严禁写死 `.sp` 与静态布局标志；切换 **桌面高密度 (`COMPACT`)** 与 **移动端触控 (`TOUCH`)** 布局模式时，字号、控件热区高度与间距全自动同步缩放；
  - 指针悬停数值输入框即可滚轮/水平拖拽平滑微调。
  - **主视图页面检查器与画板参考底色 (`UIStudioMainViewInspector`)**：未选中组件时呈现当前视图页面属性（视图 ID 与重命名、分辨率宽高及横竖屏常用预设、舞台缩放与 100% 一键重置），并提供**「参考底色」**配置（支持与外层舞台保持明度对比的默认画板底色 `artboardBackground` / `artboardBorder`、5 组经典预设色块以及复用 `ColorPickerField` 的自定义 Hex 色盘与一键恢复默认底色），右侧集成 `VerticalScrollbarAdapter`。
- **全组件专属属性配置面板 (UIStudioSpecificProperties)**：
  - 根据选中的图元类型，自动分发呈现对应的无框流线专属配置面板：
    1. **`LIST` (动态列表与网格)**：配置 `listLayout`（SingleColumn/SingleRow/FlowHorizontal/FlowVertical/Pagination）、`lineCount`/`columnCount`（行数/列数）、`lineGap`/`columnGap`（行距/列距）、`itemWidth`/`itemHeight`（项宽/项高）、`align`/`verticalAlign`（业内通用水平/垂直双组三段式图标切换器 `InspectorSegmentedIconGroup`）、`overflow`/`scrollType`、`selectionMode`、`defaultItem`（**子项单页**：禁止手动输入，支持只读下拉列表选取或直接从左侧「视图界面」拖拽页面释放赋值；在画布或图层树**双击 `LIST` 组件**或通过右键菜单可直接打开该子项单页视图），以及默认启用的 `autoResizeItem`（默认 `true`）、`foldHiddenItems`、`scrollItemToViewFully` 复选开关；
    2. **`BUTTON` (交互按钮)**：配置文案 `text`、`downEffect`（按压变暗/中心向心缩放）、`downEffectValue`、`mode`（Common/Check/Radio）、单选关联控制器与页面 ID；
    3. **`TEXT` (文本与数值)**：配置内容 `text`、字号 `fontSize`、颜色 Hex、排版对齐、富文本 `isUbb` 开关、加粗、倾斜、下划线、单行限制、描边与行间距；
    4. **`INPUT` (文本输入框)**：配置占位提示 `promptText`、字号、颜色、最大输入长度限制与密码模式；
    5. **`PROGRESS_BAR` (进度条)**：配置当前数值 `value`、最大数值 `max` 与标题格式（百分比/数值/无文本）；
    6. **`SLIDER` (滑动条)**：配置最小值 `min`、最大值 `max`、当前值 `value`、步长 `step` 与整型限制；
    7. **`COMBO_BOX` (下拉框)**：配置选项列表（逗号分隔）、默认选中项索引与展开可见项数；
    8. **`LOADER` (动态装载器)**：配置默认地址 `url`、填充拉伸模式 `fill` 与视口强裁剪 `clip`；
    9. **`SPINE` (骨骼动画)**：配置动作名 `animationName`、皮肤名 `skinName`、循环播放与速度；
    10. **`SCROLL_BAR` (滚动条)**：配置固定滑块尺寸与微调箭头；
    11. **`COMPONENT` (容器组件)**：配置一维流式排版模型（vertical/horizontal/none）、流间距 `gap`、折行 `flexWrap`、交叉轴/主轴对齐约束、滚动与背景色；
    12. **`IMAGE` (图片图元)**：乘性染色 `color` 与亮度 `brightness`、镜像翻转 `flip`、进度填充（`fillMethod` / `fillOrigin` / `fillClockwise` / `fillAmount`），以及全组件通用的可见性 `visible`、混合模式 `blendMode`、颜色滤镜 `colorFilter` 与自定义数据 `data`（在「其它」分组采用独立标签行 + 3~6 行多行 `SelectAllOutlinedTextField` 垂直排布，支持回车换行与失焦确认；注：独立缩放模式 `scaleMode` 与九宫格拉伸切边 `ninePatchConfig` 已迁入「图像高级编辑器」右侧面板统一维护，双击图元或通过引用图片入口即可打开配置）；当图元绑定了 `assetHash` 时，紧邻「引用视图」按钮下方展示同款 `OutlinedButton` 图片引用入口——资源存在时显示 `引用图片 (<relativePath>)` 并点击调用 `revealAssetInExplorer` 弹出原始所在目录；资源缺失或填错时以红色警示样式显示 `缺失引用图片 (<assetHash>)` 并点击复制引用值（无 `assetHash` 时不展示占位）。
- **组件类型无损切换缓存与画布差异化实时渲染 (`BlockPropertyConverter` & `unsavedTypeCache`)**：
  - **跨类型属性智能迁移**：在属性检查器切换组件类型时，自动通过 `BlockPropertyConverter` 尽量迁移同名或等价属性（如 `IMAGE` ➔ `LOADER` 自动从工程素材库解析当前切片文件名并写入 `LoaderProperties.url`、默认 `fill = "scalefree"`；`TEXT` ↔ `INPUT` ↔ `BUTTON` 迁移文本/字号/颜色/对齐；`PROGRESS_BAR` ↔ `SLIDER` 迁移 `value`/`max`；`COMPONENT` ↔ `LIST` 迁移 `gap`/`layout`/`overflow`），不支持的字段自动使用目标类型默认值；
  - **未保存前无损缓存**：在 `CanvasEditorDelegate` 维护会话级 `unsavedTypeCache`（按 `(pageId, blockId, UIBlockType)` 存储快照）。未保存前在任意类型间反复切换时，原始类型与原始数据（含 `assetHash`/`properties`/`text`/`targetPageId`/`children`）无损保留，切回原类型即刻 1:1 还原，且全程接入撤销重做快照栈；仅当工程通过 `saveProject` 成功持久化落盘或重新加载新工程（`loadProject`）时才清空缓存；
  - **画布差异化实时渲染 (`UIStudioBlockItem`)**：`LOADER` 根据 `url` 动态解析工程素材切片并按 `fill`（`none`/`scale`/`scalefree`/`scaleMatchWidth`/`scaleMatchHeight`）、`align`/`verticalAlign` 与 `clip` 裁剪规则实时渲染；`TEXT`、`INPUT`、`PROGRESS_BAR`、`SLIDER`、`SPINE`、`SCROLL_BAR`、`COMBO_BOX` 均在画布呈现各自真实的字体/颜色/对齐/进度条/滑块等预览形态。
- **即时持久化与撤销快照**：
  - 修改面板中任何配置参数，通过 `updateBlockProperties` 即时更新图元树并标脏，且完整纳入撤销重做（Undo/Redo）快照栈。

### 7. 左侧边栏高保真实时预览面板 (UIStudioPreviewPanel)
- **左侧边栏三层就近联动布局**：
  - 迁移至左侧边栏最底部（位于素材库与图层树下方，中间以 `HorizontalSplitter` 水平分割并支持自由拖拽高度）；
  - **就近直观联动**：在左侧素材库点选切片或在图层树点选图元时，左侧底部就近实时呈现高清切片原画与微缩预览，视线零跨度；
- **双模态智能预览感知**：
  - **素材模式 (AssetPreviewView)**：当左侧素材库选中特定切片资产时，自适应呈现切片原画与素材规格详情（名称、物理尺寸、文件哈希）；
  - **图元模式 (BlockPreviewView)**：当画布选中切片图元时，动态加载所绑定切片原画并展示图元尺寸与坐标；
  - **容器与引用页面穿透模式 (ContainerPreviewView)**：
    - **自动穿透平级引用页面 (`targetPageId`)**：当选中的复合容器或子组件引用了独立平级页面时，自动穿透展开其内部所有子图元；
    - **多层嵌套相对坐标累加与透明度继承**：逐层累加局部相对偏移量 `(relX, relY)` 与级联透明度 `effectiveOpacity`，将深层嵌套的叶子切片图元按精确网格相对坐标微缩排布；
    - **1:1 真实画面最终渲染**：直接异步加载内部所有切片的本地物理图片，在左下角微缩视口中 100% 完整呈现最终视觉切片全貌；
    - **信息卡片智能感知**：清晰呈现当前组件 ID、关联的引用页面 ID、微缩容器实际几何尺寸及所包含渲染图元的总数量。
- **沉浸式原寸灯箱大图查看 (CommonImageLightbox)**：
  - 预览视口右上角挂载半透明毛玻璃放大镜快捷按键（`Icons.Default.ZoomIn`），画面主体支持点击直接唤起灯箱；
  - 基于真实磁盘绝对物理路径无损加载，支持鼠标滚轮以光标为中心 0.1x~8.0x 平滑缩放、1:1 原寸还原、拖拽平移与 ESC 一键关闭；
- **素材库相对路径展示与一键复制**：
  - 信息卡片底部新增结构化相对路径行（展示 `📁 templates/{projectName}/assets/...`），内置 `Modifier.copyOnClick`，单击整行一键复制相对路径至系统剪贴板。

### 8. 常驻工具条 AI 架构师协同入口（支持独立大窗弹出）
- 移除画布右下角悬浮胶囊与右侧面板头部 Tab 切换条，将 `AI 助手`（`AI_CHAT`）作为常驻工具窗口图标收纳于边栏工具条（默认位于右侧顶部），点击即可在边栏嵌入式展开，并通过面板标题栏「独立大窗」按钮随时弹出 `UIProjectAiStudioDialog` 项目级 AI 架构师；
- 架构师具备完整感知当前视口图元树、素材库清单与排版状态的能力，支持自然语言分发排版指令；
- **生图执行引擎合一**：架构师对话中无论选择普通对话模型（Function Calling）还是生图专属模型（生图轮直调），生图执行统一经 `generate_image` 工具管道（重试/抠图/素材库归档齐备）；模型菜单保持自由选择不变，详见[06 AI多模态生成与智能体对话系统](06_ai_multimodal_and_agent_chat.md)；
- **同尺寸重生链路**：选中画布图元后以文案要求“换风格重生”，架构师可经 `get_runtime_status` 查询选中图元精确 bounds → `generate_image(targetWidth/targetHeight)` 以像素级同尺寸生成 → `patch_view_elements` 原位替换素材绑定。

### 9. 全局统一顶部专业工具栏 (`AppTopBar` + `UIStudioTopBarItems`)
- **双顶栏合二为一**：
  - 彻底消除了传统外层全局顶栏与工作区顶栏上下叠放的两行并存冗余，整个工作台顶部**恒定保持单一行 52dp 统一专业顶栏**，纵向画布编辑视口高度直接扩容 52dp；
  - **左侧面包屑层级**：单返回键（`←` 返回大厅，带未保存拦截）+ 软件名称（`UI Forge`）+ `/` + `[UI Studio]` 模式胶囊 + 当前项目名称 + 视图基准分辨率药丸（如 `680 × 390`）；
  - **右侧工作区功能组**：左侧面板开闭手柄、右侧检查器开闭手柄、撤销 (`Ctrl+Z`)、重做 (`Ctrl+Y`)、历史步骤查看 (`UIStudioHistoryDialog`)、▶ 运行游戏预览、💾 一键保存工程（带未保存动态橙点提示）；
  - **右侧系统通用功能组（用细分割线解耦隔开）**：● MCP 服务中心（带运行态健康绿点指示，点击唤出通信监控面板）、? 使用帮助手册、⚙ 全局设置中心。
- **历史步骤快速回溯与 500 步可配置上限 (`UIStudioHistoryDialog`)**：
  - 点击顶栏历史步骤图标按钮即可唤出 `UIStudioHistoryDialog`，集中展示重做栈（Redo）、当前节点与撤销栈（Undo）快照列表；弹窗打开时自动滚动定位至当前渲染状态位置（`current_active_marker`），存在多次撤销时直接高亮呈现当前所处节点；支持点击任意步骤一键跳转到目标历史状态（`jumpToHistory`）或一键还原至初始状态（`resetToInitialHistory`）；
  - 画布与页面历史记录最大步数默认提升至 **500 步**，并在全局通用设置（`GeneralSettings`）中提供 `10..2000` 步区间持久化配置（`CANVAS_MAX_HISTORY_STEPS`），实时同步至 `UIStudioViewModel`。
- **素材库切片与 IMAGE 图元高级图像编辑器 (`UIStudioImageEditorDialog`)**：
  - 双击左侧素材库切片项（`UIStudioAssetTreeLeafItem`）或中间画布中的 `UIBlockType.IMAGE` 图元，直接唤出大窗规格的 `UIStudioImageEditorDialog`。编辑器配备独立顶部通栏标题栏（包含标题、透明底棋盘格默认勾选开关、顶部裁剪工具激活开关与保存操作按钮），删除右下角冗余的取消按钮，直接通过右上角关闭；
  - **视口与裁剪交互优化**：画面支持鼠标滚轮缩放与拖拽平移，默认开启透明底棋盘格背景；右侧完全移除冗余独立的裁剪与烘焙页面，裁剪功能作为顶部工具栏轻量激活开关直接在主画布开启/关闭交互框；保存时若裁剪框处于激活状态，自动应用当前裁剪并弹出二次确认弹窗（`AppConfirmDialog`）保障资产安全；
  - **缩放模式与九宫格拖拽切线迁移**：将原属性面板的缩放模式 `scaleMode`（无 / 九宫格 / 平铺）与 `ninePatchConfig` 完整迁入图像编辑器右侧面板（从画布图元打开时可编辑，从纯素材库打开时提示图元上下文约束）；在九宫格模式下支持直接在主视口可视化拖拽上下左右 4 条参考切线或在右侧数值框精确调整；
  - **纹理集配置与管理弹窗**：右侧面板提供纹理集快捷选择（默认 / 单独 / 单独(NPOT) / 自定义图集）及「管理」按钮，点击弹出宽屏双栏「纹理集管理」弹窗（`TextureSetManagerDialog`），支持自定义索引增删移与排序，内置「0: 默认」图集锁定防误删，删除被引用纹理集时提供引用数警示与降级确认。

### 10. 游戏项目激活脚手架与全自动构建运行闭环 (Game Project Activation & Build Lifecycle)
- **TopBar 【▶ 运行预览】交互入口与智能增量闭环**：
  - 顶栏右侧配备专属「运行预览」操作按钮，根据当前工程是否激活自适应呈现紫色强调或绿色就绪高亮，执行期间呈现加载指示并防重点击；
  - 若当前工程已激活（检测到有效的 `forge-game.json` 且 `build/index.html` 存在）：
    1. **界面资源智能增量导出**：当界面无未保存变动（`!isDirty`）且导出目录已存在当前选定格式对应的完整导出资源、且其修改时间新于当前项目最后修改时间时，自动跳过资源导出动作；否则按配置格式同步导出界面资源；
    2. **源码库变更检测与增量编译**：自动扫描外部游戏工程源码目录（`game/src` 或 `src`）及构建配置（`tsconfig.json`、`game/build.js`），若检测到源码修改时间新于运行 JS 库产物（如 `build/main.min.js`）或产物缺失，则自动调度执行 `node game/build.js`（或 `pnpm run build`）编译生成最新运行 JS 库，编译完成后再调起系统默认浏览器访问本地方案预览地址（`http://localhost:1234/<Drive>/.../build/index.html`）；若源码无变化则直接秒级打开页面；
  - 若尚未激活，单击秒级弹出【激活游戏项目】专属向导弹窗（`GameProjectActivationDialog`）。
- **保存父目录设定与最终存放目录动态联动**：
  - 采用现代 IDE 架构：用户输入「游戏项目名称」，并通过原生目录手柄选择「游戏保存父目录」；
  - **未配置严格为 null 与杜绝硬编码默认路径**：当前工程若未关联代码项目，其路径配置严格保持为 `null`，向导弹窗中保存父目录与最终存放目录默认保持为空白与破折号占位，绝对杜绝任何写死的默认路径（如 `D:/WorkSpace/LayaBox`），未明确选择保存目录时「初始化并激活」按钮强制保持禁用；
  - **工程专属持久化与一键清除解绑**：关联的游戏代码工程路径（`gameProjectPath`）作为当前 UI Studio 工程的专有属性，在保存与加载时 100% 同步落盘于该工程私有目录下的 `template.json` 中，互不干扰；弹窗与业务层支持显式一键「清除配置」，将项目代码路径重置为 `null` 并即时原子刷盘；
  - 界面动态高亮展示「最终存放目录」（父目录 + 项目名），并随用户输入实时联动刷新，杜绝路径层级混乱；
  - **私有缓存物理拦截**：强校验拦截机制，对最终存放目录严格排查，严禁选在软件私有缓存目录（`~/.uiforge` 及其子路径）下，确保项目代码的持久安全与独立归属。
- **工程特征智能探测与无损接入机制 (Smart Inspection & Lossless Activation)**：
  - **非侵入式四态特征探测**：在用户选定或输入路径时，系统自动对目标目录进行非侵入式特征排查，精准识别四种工程状态：已激活工程（`ALREADY_ACTIVATED`）、完整成熟工程（`COMPLETE_PROJECT`，已具备 `package.json`、源码与构建产物 `build/index.html`/`main.min.js`）、源码工程（`PARTIAL_SOURCE_PROJECT`，具备源码但缺少构建产物）以及空白/新目录（`EMPTY_OR_NEW`）；
  - **既有工程文件与依赖绝对保护**：全面废除盲目覆写逻辑。脚手架写入时对目标工程中任何已存在的文件（`package.json`、`tsconfig.json`、源码等）严格执行物理只读保护，严禁覆写；检测到已存在 `node_modules` 依赖库时自动跳过耗时的全量安装，彻底保障既有代码与依赖的完整性；
  - **自适应动态卡片与秒级无损接入**：弹窗实时呈现工程特征诊断卡片与安全盾牌，按钮根据工程分类自适应分流——成熟工程显示高亮【直接关联接入 (无需初始化)】，点击仅在根目录写入/同步 `forge-game.json` 标识并在当前工程 `template.json` 中持久化路径，零编译、零改动、耗时 < 50ms；源码工程展示【补齐构建并激活】；空白目录展示【初始化并激活】。
- **运行环境自动检测与静默就绪 (Node.js & PNPM)**：
  - 初始化流水线第一步自动探测宿主机环境是否已安装 Node.js 与 pnpm；
  - 若缺失环境，全自动在后台执行静默安装与环境就绪，确保用户零配置即开即用。
- **脚手架资源模板外置与零缓存实时读取规范**：
  - 脚手架与嵌入式模板全部外置收归至资源目录（`shared/src/commonMain/resources/templates/game_scaffold/`），坚决杜绝代码硬编码模板字符串；`GameScaffoldService.openTemplateStream` 优先直接从源码物理资源目录实时开流读取，打包环境回退至 `URLConnection.useCaches = false` 实时读取，内存严禁缓存模板数据；
  - 自动向目标目录写入核心配置文件：`package.json`（依赖 `@boge-mvp/game-lib`）、`pnpm-workspace.yaml`、`tsconfig.json`、`copyFiles.js`、`game/build.js`；
  - 写入运行目录静态模板：`build/index.html`（动态注入 `{{PROJECT_NAME}}` 与横竖屏方向 `{{SCREEN_ORIENTATION}}`）、`build/config.js`、`build/index.js`（动态注入 `{{SCREEN_ORIENTATION}}` 并按序加载 LayaAir、FairyGUI、gameLib、tsCore、common.min.js 与 main.min.js）、`build/common.min.js` 及 `build/font/outfit.{woff2,woff,ttf}` 字体资产；
  - 写入对齐 `GameMania` 架构的 TypeScript 源码骨架：引导层 `game/src/main/Main.ts`（`UrlParam` 构造传参 + 独立赋值 `Player.inst.gameId`）、`FontLoader.ts`、`LoginServlet.ts`、`HttpFilter.ts`、`MainProxy.ts`、类型声明 `game/libs/common.d.ts`，以及游戏模块层 `game/src/{gameDir}/GameData.ts`（继承 `gameLib.BaseSlotGameData`）、`{Game}Starter.ts`（绑定 `Player.inst.gameData = new GameData()`）与 `view/{Game}Scene.ts`（继承 `gameLib.BaseScene<GameData>`）。
- **全自动构建流水线与物理产物断言**：
  - 依次在后台调度执行：`pnpm install`（安装项目依赖） $\rightarrow$ `node copyFiles.js`（分发核心类库至 `build/` 目录） $\rightarrow$ `node game/build.js`（通过 Rollup 打包 `main` 至 `build/main.min.js` 及各游戏模块至 `build/assets/js/{gameDir}.min.js`）；
  - 增量编译校验（`compileGameSourceIfNeeded`）同步校验 `build/main.min.js` 与 `build/assets/js/{gameDir}.min.js` 的存在性与源码时间戳；
  - 物理断言 `build/main.min.js` 与 `build/index.html` 真实存在，在根目录原子持久化专属识别配置文件 `forge-game.json`，将项目标记为已激活状态，并在向导弹窗中流式展示控制台日志与步骤进度条；全部流程不出错即代表初始化完成！
- **命令行控制台人机工程学与全屏沉浸模式**：
  - 控制台可视高度扩容至 240dp，外层原生接入 `SelectionContainer`，支持自由鼠标划词、多行框选文字并通过 `Ctrl+C` 快捷复制；
  - 控制台操作栏与弹窗 Header 均配备一键切换【全屏沉浸模式】（弹窗舒展至 960dp，上部表单折叠为单行紧凑胶囊摘要，控制台高度自适应提升至 480dp）与【一键复制全部日志】（内置成功气泡通知），极大改善长日志排错与查看体验。

---

## 三、 跨模块联动关系

```
┌───────────────────────────┐      切片入库与读取  ┌─────────────────────────────┐
│                           ├────────────────────►│ 树形素材库 (UIAssetLibrary) │
│                           │      唤起校对弹窗    ├─────────────────────────────┤
│                           ├────────────────────►│ 图集导入与校对 VerifyDialog  │
│ UI Studio 独立工作台       │      状态持久化      ├─────────────────────────────┤
│ (AppScreen.UI_STUDIO)     ├────────────────────►│ 本地磁盘 asset_library.json │
│                           │      打开 AI 协同    ├─────────────────────────────┤
│                           ├────────────────────►│ UIProjectAiStudioDialog     │
│                           │      转译代码导出    ├─────────────────────────────┤
│                           ├────────────────────►│ FGUI / HTML 统一导出管线     │
└───────────────────────────┘                     └─────────────────────────────┘
```

1. **与切片导入校对弹窗联动**：外部导入 SpriteSheet 图集后，自动进入[04 切片图集导入与透明图智能去背校对系统](04_sprite_sheet_import_and_matting.md)的校对界面，完成去背与吸附后批量入库并展现在 AssetPanel；
2. **与磁盘物理文件实时双向同步**：任何素材文件的重命名、文件夹归类或删除，秒级同步更新磁盘物理文件与 JSON 元数据，详见[05 素材资产管理与磁盘物理双向同步系统](05_asset_library_and_disk_sync.md)；
3. **与项目级 AI 对话中枢联动**：常驻悬浮入口一键唤起架构师，详见[06 AI多模态生成与智能体对话系统](06_ai_multimodal_and_agent_chat.md)，生成的切片排版方案在气泡中以常驻操作胶囊呈现，仅在用户主动点击「应用排版方案到画布」时才弹出确认弹窗，彻底杜绝会话结束或生图完毕时的突兀强弹窗打断；
4. **与游戏工程转译管线联动**：完成界面切片排版后，通过[07 游戏工程管线与转译导出系统](07_game_project_pipeline_and_export.md)一键导出为 FGUI 布局与 HTML 预览。

---

## 四、 行业业务规则与安全红线

1. **【素材唯一主键 Hash 守恒】**：素材切片在整个工作台内以内容 SHA-256 Hash 为唯一不可变标识，杜绝同名重命名引发的资产错乱；
2. **【分割线手势保活铁律】**：严禁在业务界面裸调手势，必须统一复用[08 全局设计系统与通用基础组件规范](08_design_system_and_ui_components.md)中的标准 Splitter 组件，确保拖拽停止时 100% 释放拖拽状态；
3. **【视口状态无损切换、标签页关闭内存保活与脏状态隔离】**：多标签页切换或退出进入容器视口时，原视口的缩放比例与平移偏移行程必须无损保留；视口平移/缩放仅写入 `viewport_cache.json`，严禁污染 `dirtyPageIds` 误标页面未保存状态；关闭未修改（非脏）的页面标签时，`PageManagerDelegate.releasePagesMemoryAndClose` 保留其内存 `blocks` 树而不置入 `unloadedPageIds`，防止父页面/嵌套 `LIST` 的跨页引用或截图渲染变空白；仅当放弃未保存修改时才标记 `unloadedPageIds` 并异步从磁盘重载洁净副本，同时 MCP 工具（`get_template`、`compose_page_screenshot`、`diagnose_view_data`）在读取前通过 `TemplateRepository.hydrateUnloadedPages` 自动补全未加载页。
4. **【排版应用显式授权触发红线】**：AI 生成的排版方案严禁在对话流式结束或生图工具收口时自动向画布中央强推全屏模态弹窗，必须严格遵循“气泡常驻操作胶囊 + 用户主动点击按需唤起确认”的无感原则，保障用户视觉审阅与排版探索的绝对掌控权；
5. **【全平级页面与多重引用实例架构红线】**：UI Studio 内部所有页面（`UIStudioPage`）地位完全平级，无任何硬编码的“谁是谁的子页面”层级从属。页面间通过组件实例的 `targetPageId` 进行单向或多重随意引用；源页面修改时自动跨页面将内部元素镜像同步到所有引用实例中，而在宿主页面调整实例坐标与宽高仅影响其实例外观，确保任意组件可在全项目多页面中自由复用；
6. **【页面引用零篡改存储与纯动态按引用渲染架构红线 (Zero-Interference Persistence & Dynamic Reference Rendering)】**：
   - **保存零篡改与原样保留 (Zero-Interference Persistence)**：彻底废除历史遗留的保存自动脱敏（`stripPageReferences`）逻辑。在将平级独立页面物理落盘至 `pages/{pageId}.json` 时，系统执行 1:1 原样序列化。若历史或脏数据中存在 `children`，程序绝对不理会、不干预、不破坏，原封不动持久化保留，确保用户正在修改或暂存的数据永不被误删；
   - **加载零注水 (Zero-Hydrate Loading)**：彻底废除历史遗留的加载注水（`hydratePageReferences`）逻辑。系统加载反序列化各个平级页面时，原样读取各自独立 JSON 并仅重建自身父子指针（`.bindParents()`），绝对严禁跨页面深拷贝图元树并强行塞入宿主容器的 `children` 中；
   - **绝对禁止后台自动切割与隐式建页 (Ban Auto-Split)**：彻底废除 `ensurePageForBlock` 与后台自动拆分逻辑，坚决杜绝程序在加载或渲染时背着用户私自将带子图元的容器自动切割为独立子页面；
   - **渲染层纯动态递归解析 (Pure Dynamic Reference Rendering)**：画布在收集渲染图元时，一旦图元持有 `targetPageId`（组件实例），无论其自身在持久化层是否存留历史 `children`，渲染引擎一律**直接忽略自身 children**，纯动态递归按引用实时解析并投影目标平级页面的最新图元树，实现数据零拷贝与界面 100% 动态实时联动；
   - **常驻数据完整性诊断与定位 (Studio Data Diagnostics & Banner)**：在画布视口顶部居中挂载常驻数据完整性诊断横幅（`UIStudioDataIntegrityBanner`），长期、直观地提示哪个视图页面的哪个组件存在“既引用了页面又包含冗余 children”或“引用目标页面不存在”的异常，并提供一键直达与展开定位；
   - **AI 工具契约硬拦截 (AI Tool Reference Invariant & Hard Rejection)**：万能排版工具 `edit_view_layout` 的 Schema 明确声明“设置 targetPageId 时绝对严禁传入 children”。在 `REPLACE_PAGE`、`REPLACE_CONTAINER` 与 `PATCH` 数据审核层执行 100% 刚性硬拦截：凡发现试图向引用组件注入 `children`、或在图元中同时传入 `targetPageId` 与 `children` 的操作，系统一律立即打回拒绝并明确指出具体违规组件与修复指引，从源头彻底杜绝新脏数据产生；
   - **双通道异常诊断工具 (diagnose_view_data)**：封装独立的视图数据完整性诊断工具，100% 复用 `StudioDataDiagnostics` 逻辑，支持按 `viewName` / `viewId` 定向过滤或扫描全工程，向外部 MCP 客户端与内部 AI 架构师输出结构化 JSON 报告，详细列明问题分类（`REFERENCE_WITH_CHILDREN` / `TARGET_PAGE_NOT_FOUND`）与具体排版修复指引；
   - **纯粹基础组件体系与废除冗余字段**：全系统 `UIBlockType` 收敛为 20 个纯粹基础 UI 组件枚举（`BUTTON, COMPONENT, TEXT, IMAGE, LIST, SPINE, COMBO_BOX, PROGRESS_BAR, POPUP_MENU, LOADER, SCROLL_BAR, SLIDER, INPUT, GRAPH, GROUP, MOVIE_CLIP, FLEXBOX, LABEL, TREE, SHADER_GRAPH`，兼容别名 `VIEW`），彻底删除 `REEL, SPIN_BUTTON, WIN_DISPLAY, BACKGROUND, SYMBOL, HEADER, FOOTER, CONTAINER` 等业务耦合枚举，并彻底移除 `BaseBlock` / `UIStudioBlock` / `UIBlock` 中冗余的 `isPureContainer` 字段（复合容器或页面实例统一使用 `UIBlockType.COMPONENT` / `UIBlockType.LIST`）；
   - **全量基础组件专属 Properties 高级配置与画板实时渲染红线**：全量 20 个基础组件均全面支持挂载专属高级配置 `properties: BlockProperties`；属性检查器中对多行文本等大文本组件提供上下舒展布局与充裕高度，支持直观换行与段落审阅；画板渲染层（`UIStudioBlockItem`）全面接入真实文本与样式渲染（`RenderStyledText`），当图元为 `TEXT` 时直接按照配置的 `textColor`、`textSize`、`isBold`、`horizontalAlign`、`verticalAlign` 以及 `letterSpacing`（字符间距实时生效）等参数实时在画布上绘制带样式的排版文字；
   - **文本组件自动大小 (autoSize) 与 Skia 同源度量联动红线**：文本组件属性对齐 FGUI 标准 5 项 `autoSize` 枚举（`(无)` none、`宽度和高度` both、`高度` height、`自动收缩` shrink、`显示省略号` ellipsis），默认值为 `both`；字号与字距严格限制为纯整数（`Int`，禁止小数）；JVM 桌面端采用与 Compose 渲染引擎同源的 Skia `ParagraphBuilder` 执行物理度量（完整纳入 `isBold`、`isItalic`、`strokeWidth`、`leading`、`letterSpacing` 与 `singleLine`），且渲染层 `RenderStyledText` 统一通过 `.dp.toSp()` 对齐逻辑像素单位并锁定 `lineHeight` 消除隐式继承偏差；当文本组件处于 `both` 状态时，文本内容或样式变动将即时动态测算最新外包尺寸并更新 bounds，使属性栏 W/H 实时刷新；而一旦用户手动输入修改宽 W 或高 H，系统自动将 `autoSize` 从 `both` 联动切换为 `none`（无），防止自适应与定宽定高冲突；
7. **【原图尺寸物理守恒与一键复位红线】**：属性面板必须提供「原图尺寸」一键复位能力，自动依据图元绑定的素材物理 Hash（或引用页面的源尺寸）秒级复位当前组件的宽 W 与高 H（保持左上角定位恒定），杜绝拉伸失真后无法还原初始比例的体验缺陷；
8. **【项目公用配置文件、单一页面 ID 契约与复合页面分包存储红线】**：UI Studio 项目工程存储严格遵循项目公用配置与复合页面分包架构（对齐 Figma / VSCode 工业级工程标准）。主配置文件 `template.json` 彻底纯净化为项目级公用配置文件（`UIStudioProjectConfig`，`formatVersion: "2.0"`），专职记录工程元信息（`projectId`、`projectName`、`createdAt`、`updatedAt`、`gameProjectPath`）以及仅含唯一标识 `id` 的 `pageIndex` 页面索引清单，绝对禁止包含任何界面专属私有信息；`UIStudioPage` 彻底废除 `nameStr` 字段，**全系统仅保留唯一的 `id` 属性，且物理文件名 `templates/{projectName}/pages/{id}.json` 与 `page.id` 100% 强绑定**（重命名视图即同步更新 `page.id`、关联图元的 `targetPageId` 并自动删除旧文件名）；所有 JSON 文件的物理落盘必须通过 `saveToFileAtomic` 执行原子交换协议（Temporary Swap + 底层 `fsync` 硬件刷盘 + `ATOMIC_MOVE` 原子替换），彻底杜绝系统崩溃或断电导致配置坏损。

9. **【AI 页面命名纯英文标识符红线】**：AI 架构师助手在通过工具（`apply_view_layout`）自动创建或重构视图界面时，其视图名称（`viewName`）必须且仅能使用合法的英文、数字与下划线标识符（如 `Game_HUD`, `Settings_Dialog`, `Reel_Column`），绝对严禁使用任何中文字符；后端装配层（`UiStudioLayoutService.assembleViewPage`）内置 ASCII 正则自愈清洗与英文时间戳兜底断言，彻底杜绝中文页面标识在多平台转译、文件导出与引用索引中的潜在隐患；同时，用户在客户端手动通过新建弹窗创建或重命名视图界面时完全不受此限制，继续享有完备的中英文多语言命名自由。

10. **【AI 排版数据格式刚性审核准入与引用智能路由红线 (AI Layout Rigorous Validation & Reference Auto-Routing)】**：
    - **数据格式刚性准入审核**：系统在接收到 AI 返回的视图排版数据（`apply_view_layout`）或图元增量补丁（`patch_view_elements`）时，必须执行前置的数据完整性与合法性刚性审核。凡出现：图元缺失必填 `id`、同一视图内 `id` 冲突、图元宽或高 $\le 0$、引用了已废弃的 `CONTAINER` 类型、图元声明的 `targetPageId` 在工程中不存在、或在页面引用实例节点（`targetPageId != null`）的 `children` 中内联塞入子图元等违规情况，系统一律立即拒绝执行并阻断，直接反馈执行失败，并通过 Toast 气泡与执行结果明确告知具体的违规字段与错误原因；
    - **页面引用实例智能自动路由与零反向污染**：在执行 `ADD` 增量补丁时，若目标父节点（`parentBlockId`）为页面引用组件（`targetPageId != null`），系统严禁将其直接追加到当前宿主页面的 children 中，而是智能拦截并自动路由重定向追加至对应的目标独立子页面（`targetSubPage`）顶层；同时在任何子页面更新或保存时，**绝对禁止调用 `syncReferencedPageRecursively` 将子页面的图元反向复制塞回宿主引用节点的 `children` 中**；当外部通过 `REPLACE_PAGE` 重建页面、或通过 `PATCH` (`op = "UPDATE"`) 显式传入 `children: []` / 绑定 `targetPageId` 清理了该节点的 `children` 时，其 `children` 彻底清空为 `emptyList()` 并落盘，不再保存任何历史 `children`（而对于未经外部触碰处理的历史本地文件节点，仍原样保留磁盘原有的 `children` 供后续新建页面提取）；
    - **纯容器/引用节点免误绑与切片槽位内切等比适配 (Contain Fit)**：`autoFitAssetsToSlots` 严格跳过 `isPureContainer == true` 与 `targetPageId != null` 的节点，杜绝容器被自动绑上贴图或篡改尺寸；当绑定切片的图元顯式指定了槽位框 `[x, y, w, h]` 且与切片原生宽高比存在偏差（$> 5\%$）时，采用框内等比内切居中（`scale = minOf(w / assetW, h / assetH)`），确保切片既保持原生纵横比不变形，又绝不超出或撑破父容器底边。

11. **【页面扁平化架构契约、官方复合组件白名单与 Root-Only 导出透传红线 (Flat Page Hierarchy & Root-Only Export)】**：
    - **规范 S1 页面扁平化与界面级复合单元外连引用**：单页面（`UIStudioPage`）内所有图元必须直接平铺于根级 `blocks`；界面级复合单元（如 `lineStake`、`settlementArea`）必须拆分为独立页面文件（`pages/{id}.json`），并在宿主页面中以 `type=COMPONENT + targetPageId` 引用实例存在；无引用的普通 `COMPONENT` 严禁携带 `children`（违规将触发 `INLINE_PAGE_NESTED` 阻断诊断与横幅警示）；
    - **规范 S2 官方复合组件白名单与契约子节点约束**：仅官方复合组件（`BUTTON`、`PROGRESS_BAR`、`SLIDER`、`SCROLL_BAR`）允许携带子节点，且子节点必须为叶子图元；受限类型的子节点命名受严格契约集合约束（`PROGRESS_BAR` 仅限 `bar/bar_v/title`；`SLIDER` 仅限 `bar/bar_v/grip/title`；`SCROLL_BAR` 仅限 `grip/bar/arrow1/arrow2/title`；`BUTTON` 允许自由命名叶子装饰槽，上限 8 个）；
    - **规范 S2-1 LIST 预置 item 特权与引用解耦**：`LIST` 具备定制数据功能，其携带 `children` 的合法性与 `targetPageId` 完全解耦——无论 `LIST` 是否引用了其它页面，均允许携带 `children` 预置 item 数据；item 可为叶子图元、`targetPageId` 引用实例、或内联定制容器（如 `CouponItem`，此为 S1 红线的唯一合法豁免位）；但内联定制 item 自身的 children（孙层）必须全部为叶子或引用实例，**孙层封死**，严禁在 item 内部再嵌套界面级复合单元；
    - **规范 S3 控制器与动效 Root-Only 声明、导出透传与统一实时联动**：页面状态机控制器（`controllers`）与补间动效（`transitions`）必须在单页面根节点（`UIStudioPage`）声明；JSON 持久化层严格遵循 `GameUiLayoutValidator` 标准**平铺字段**（`gearDisplay`/`gearXY`/`gearSize`/`gearLook`/`gearColor`/`gearText`/`gearIcon`/`gearAnimation`/`gearDisplay2`/`gearFontSize`，禁止输出 `"gears"` 数组）；内存态通过 `UIStudioBlock.gears: List<JsonObject>` 承载绑定规则，由 `UiStudioLayoutService.parseBlockGears` 解析平铺字段入内存，经 `GameUiLayoutSerializer` 按 `type` 平铺写出。UI Studio 与外部沙盒统一复用 `com.uiforge.model.controller.*` 与 `ControllerLogicEngine` 完成控制器解析、绑定提取及状态演算；画布（`UIStudioCanvasArea` / `UIStudioBlockItem`）按瞬态 `ResolvedControllerState` 实时覆写渲染且不篡改持久化数据；属性检查器挂载 `UIStudioGearsSection` 支持可视化增删改各状态页联动规则（通过 `MotionControllerDelegate.updateBlockGears` 写入并记入撤销栈）；在通过 `GameUiExportService` 导出 `layoutConfig.ts` 时，页面根级的 `controllers` 与 `transitions` 100% 原样透传输出至 Root panel 节点，实现零损耗纯代码编译闭环；
    - **数据完整性常驻诊断与迭代收敛一键修复**：画布顶部横幅（`UIStudioDataIntegrityBanner`）实时对工程全量页面执行契约扫描；检测到 `INLINE_PAGE_NESTED` 时动态呈现「一键修复」按钮，经用户弹窗二次确认后，通过 `StudioNestingRepairService` 迭代收敛拆分，利用图元局部相对坐标天然无损的几何优势自动生成独立页面并建立引用，全程支持 `Ctrl+Z` 整体撤销。
12. **【图元高级渲染、属性修改历史与手势交互规范】**：
    - **画布实时高级渲染响应**：`UIStudioBlockItem` 渲染全量图元时实时响应 `CommonElementProperties.blendMode`（通过 `StudioBlendMode` 统一映射 `Normal`/`None`/`Add`/`Multiply`/`Screen` 至 Compose `BlendMode.SrcOver`/`Src`/`Plus`/`Multiply`/`Screen`，并将透明度与混合模式合置于内层视觉包装层，保障选中边框清晰且不阻断下层像素混合；`CanvasScreenshotService` 离屏绘制亦同步遵循），同时渲染 `ImageProperties` 的独立缩放模式（`ImageScaleMode`：`NONE` 无[默认] / `NINE_PATCH` 九宫格切边 / `TILED` 原图平铺）、翻转（`flip` 水平/垂直镜像）、乘性染色（`color` 十六进制与亮度 `ColorFilter.tint(..., BlendMode.Modulate)`），以及公用 `ColorFilterConfig` 4 维参数（亮度、对比度、饱和度、色相）构成的 Compose `ColorMatrix` 颜色滤镜；右侧属性栏通过无全局遮罩的锚定弹出菜单（`ColorFilterMenu` + `ColorFilterSliderRow`，基于 `AppDropdownMenu`）实时调校滤镜参数，避免弹窗遮罩干扰画布观察；`UIStudioBlockItem` 与 `UIStudioChildPreviewThumbnail` 按需挂载 `Modifier.graphicsLayer`（仅在存在非 `1.0f` 缩放/镜像翻转、透明度 `< 0.9999f` 或非默认 `SrcOver` 混合模式时才启用离屏层），且 `UIStudioCanvasArea` 按 `(currentView.id, rootBlockId, block.id, index)` 键控隔离防跨页节点槽位复用；
    - **数字框自适应阻尼归零手势**：`NumberOutlinedTextField` 采用阻尼比例手势，以当前按下时的全局坐标为起点，向左滑动至距离当前窗口左侧边界 20% 时绝对归零（或达到最小值），告别呆滞的固定步长累加；向右滑动按自适应阻尼平滑放大；
    - **右侧属性修改与连续拖拽历史事务合并**：`CanvasEditorDelegate` 提供 `beginHistoryTransaction` / `commitHistoryTransaction` 事务机制：在画布图元拖拽/8 手柄缩放、数值框 `NumberOutlinedTextField` 拖拽微调及滤镜滑块 `ColorFilterSliderRow` 连续拖动期间，仅实时刷新 UI 预览状态，不写入 `undoStack` 与脏标记；仅在松手结束并确认实际发生变更时一次性提交一条完整历史记录并标脏；常规离散修改（输入框提交、复选框、下拉切换等）仍在更新前保存快照 `saveSnapshot`，全面支持 `Ctrl+Z` 撤销与重做；
    - **画板空白区域取消选中**：在画板区域未命中任何图元时可靠调用 `clearSelection`，联动属性栏切回当前视图页面级属性。
13. **【列表属性对齐、删除项宽高、编辑列表数据与 `DELETE_PAGE` 清理红线】**：
    - **标签亮度统一与删除冗余项宽高**：`NumberOutlinedTextField` 内嵌 `prefixTag` 统一采用 `MaterialTheme.colorScheme.onSurfaceVariant`，与主标签保持一致亮度；彻底删除 `ListProperties` 的 `itemWidth`、`itemHeight` 及属性面板对应输入框。
    - **全量列表高级属性与编辑列表数据**：`ListProperties` 补齐 `childrenRenderOrder`（`Ascent` / `Descent` / `Arch` + `apexIndex`）、`selectionController`、`pageController`、`margin`（`top,bottom,left,right`）、`treeView` 与 `listItems: List<ListItemData>`；属性面板提供「编辑列表数据」弹窗（`ListDataEditorDialog`），画布实时渲染（`UIStudioCanvasArea`）与离屏截图（`CanvasScreenshotService`）统一通过 `ListPreviewExpander` 内存级展开 `listItems` 多实例静态预览（支持按 `icon`、`title` 覆写子项），零篡改模板页；多层嵌套 `LIST` 保持**各层 `listItems` 独立展开、不跨层覆盖**（`ListPreviewExpander.applyOverridesRecursive` 遇到嵌套 `UIBlockType.LIST` 或 `targetPageId` 节点时仅按比例缩放 `bounds` 并截断外层 `icon`/`title` 覆写渗透；`listItems` 为空时不展开）。
    - **AI 临时页面清理能力**：`edit_view_layout` 新增 `DELETE_PAGE` 操作模式，允许并约束 AI 在为特定截图效果创建临时辅助页面后立即删除清理，严禁残留于工程目录。
14. **【`REPLACE_PAGE` 空画布 `elements: []` 放开与工具侧 `elements` 契约统一红线】**：
    - **`REPLACE_PAGE` 允许空 `elements: []`**：针对连线绘板或占位容器页面（如 `LineGraphics`），`UiStudioLayoutService.applyLayoutChanges` 放开 `REPLACE_PAGE` 的空数组限制，允许 `elements: []`（仍严格校验 `elements` 键必须存在且为合法 JSON 数组）；
    - **工具层统一使用 `elements` 术语且彻底拆分 `visible`（导出可见性）与 `isVisible`/`isLocked`（编辑器画布控制）**：清理 `UiStudioLayoutService.kt`、`DiagnoseViewDataTool.kt`、`EditViewLayoutTool.kt` 及 `values/strings.xml` 中对外向 AI/用户暴露的 `blocks` 误称，统一采用 `elements`（底层持久化模型 `UIStudioPage.blocks` 与历史 JSON 兼容读取逻辑保持不变）；编辑器图层面板的「眼睛 (`isVisible`) / 锁定 (`isLocked`)」与右侧属性检查器的「可见性 (`CommonElementProperties.visible`)」彻底拆分：`isVisible` 与 `isLocked` 仅用于 UIForge 本程序画布与预览面板中的编辑态显隐/锁控，**永不向导出游戏 UI JSON 输出任何数据**；游戏工程导出 `"visible": false` 仅由 `CommonElementProperties.visible` 决定；`EditViewLayoutTool.kt` Schema 与 `UiStudioLayoutService.kt`（`parseBlockRecursive` 及 `PATCH` `UPDATE` 分支）严格区分 `visible`（导出初始可见性）与 `isVisible`（编辑器画布显隐，不再混读），二者均缺省为 `true`（如无动画文件时保留占位的 `SPINE` 节点应设 `visible: false`，需同步隐藏画布占位框时可额外设 `isVisible: false`）。

---

> **导航**：[返回总览目录](README.md) · [上一章：02 外部文件只读隔离沙盒预览系统](02_external_sandbox_preview.md) · [下一章：04 切片图集导入与透明图智能去背校对系统](04_sprite_sheet_import_and_matting.md)

