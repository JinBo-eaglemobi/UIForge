# 外部文件只读隔离沙盒预览系统功能说明书

> **模块归属**：`AppScreen.EXTERNAL_SANDBOX`（`ExternalSandboxScreen` / `ExternalSandboxManager`）  
> **文档定位**：外部 JSON / Markdown / UIFB 二进制布局文件的零污染只读隔离沙盒、三栏界面还原、JSON DOM 树与标题大纲联动  
> **快速跳转**：[返回总览目录](README.md) · [上一章：01 工程大厅与项目管理体系](01_project_lobby_and_management.md) · [下一章：03 UI Studio 独立工作台与切片排版系统](03_ui_studio_workbench_and_layout.md)

---

## 一、 模块核心定位

外部文件只读隔离沙盒预览系统（`ExternalSandboxScreen`）为用户提供与本地工程完全隔离的独立文件审阅沙盒，支持直接拖入外部 `.json`、`.md`/`.markdown` 或高压 `.bin`（`UIFB`）布局包，在不污染任何工作区工程与资产库的前提下完成布局界面还原、只读属性检查与文档大纲预览。

---

## 二、 核心功能清单

### 1. 安全箱绝对隔离边界 (`ExternalSandboxManager`, `SandboxSecurityConfig` & `UifbBinaryCodec`)
- **纯内存零污染隔离**：全流程仅在纯内存状态与隔离位图缓存中运行，绝不写入、修改或污染任何工程数据（`ProjectState` / `TemplateRepository` / `UIAssetLibrary`）；关闭页签或返回即刻销毁全部内存与位图缓存。
- **根层拖拽冒泡与非图片透传路由**：`UIStudioAssetPanel` 仅拦截图片与目录入库，拖入 `.json`/`.md`/`.bin` 等单文件自动通过 `LocalSandboxDropRouter` 透传沙盒；`SandboxDropOverlay` 采用极速 60ms 轻量悬浮胶囊提示，无延迟限制。
- **`UIFB` 二进制格式探测与防炸弹解压**：对非 `.json` / `.md` / `.markdown` 的拖入文件自动探测 `UIFB` 28 字节大端头，确认为本程序导出的高压 `.bin` 布局二进制包后执行防炸弹 Raw-Deflate 解压与 CRC32 校验并无缝还原界面与 JSON 结构；若既非 JSON/MD 又非合法 `UIFB` UI 二进制，立即弹出「不支持该格式文件」安全提示。
- **体积与路径穿越防护**：严格执行单文件体积上限（10 MB）、解压上限（20 MB）、JSON 最大嵌套深度（64 层）、最大解析节点数（10,000 节点）、外部 `src` 子组件递归上限（12 层）与同目录 `..` / 绝对路径 / 网络协议穿越阻断校验。

### 2. 三栏布局界面还原、常规图层工具栏与结构化检查器
- **「JSON 结构」双栏视图**：对所有合法 JSON 与 `UIFB` 二进制提供左侧可搜索/可折叠 JSON DOM 树 + 右侧 `AppMarkdownCodeBlock(fillAvailableHeight = true)` 100% 垂直铺满全高展示完整格式化源码。
- **「界面预览」三栏工作台**：自动识别程序导出的 4 类布局格式（单页与 `src` 子组件兼容 `panel` / `component` / `button` / `progressBar` / `slider` / `comboBox` / `scrollBar` / `list` / `label` 及含 `width/height + elements` 的独立复合组件根节点）并优先切入：
  1. **左栏图层树 (`SandboxLayoutNodeTreeSidebar`)**：对齐 `UIStudioHierarchyPanel` 常规图层工具栏（搜索过滤、一键全部展开/折叠、一键全部显隐切换、单行眼睛显隐联动祖先变暗），并显示控制器绑定与外部 `src` 徽标；
  2. **中栏隔离画布与控制器切换条 (`SandboxLayoutPreviewPane`)**：从同目录及安全子目录（同级 / `assets` / `images` / `res` / `atlas*.json` 图集裁切）解析绑定图片资产，缺失严格渲染警示红框与「资源丢失」占位；支持切换页面根控制器状态，通过统一的 `ControllerLogicEngine`（与 UI Studio 共用）实时预览显隐联动；在画布或左栏图层树**双击含 `src`/`targetPageId` 引用模块**可直接解析同目录 `.json`/`.bin` 文件并在沙盒顶部新建 Page 页签打开；
  3. **右栏只读结构化检查器 (`SandboxLayoutInspectorSidebar`)**：配备全局一键折叠/展开，并按 5 张工业流线卡片规范展示基础几何（双列 50%/50% 键值行）、资产绑定（状态/来源/九宫格/图集裁切）、关联关系（可点击父节点/外部引用/关联动效）、控制器与各状态页属性变化矩阵以及控件业务属性键值对。

### 3. Markdown 正文与右侧标题大纲联动
- 拖入 `.md` / `.markdown` 文件时使用 `AppMarkdown` 渲染完整正文，并由 `SandboxMarkdownHeadingParser`（自动跳过围栏代码块伪 `#` 注释）提取 H1~H6 标题列表呈现于右侧可拖拽调宽大纲侧栏，支持关键字筛选、点击大纲平滑滚动正文定位及正文滚动反向同步高亮当前章节。

---

## 三、 跨模块联动关系

1. **与 UI Studio 与资产面板拖拽联动**：`UIStudioAssetPanel` 仅拦截图片与目录入库，非图片单文件通过 `LocalSandboxDropRouter` 无缝透传至沙盒预览；
2. **与游戏导出管线格式对齐**：直接消费 [07 游戏工程管线与转译导出系统](07_game_project_pipeline_and_export.md) 产出的 `PLAIN_JSON` 与 `UIFB` 二进制布局包，以及 [05 Markdown 与 AI 对话](components/05_markdown_and_ai_chat.md) 提供的 `AppMarkdown` / `AppMarkdownCodeBlock` 渲染引擎。

---

## 四、 业务规则与安全红线

1. **【绝对只读零持久化红线】**：沙盒模式严禁向工作区工程 `template.json`、`asset_library.json` 或磁盘源文件执行任何写入操作。
2. **【路径穿越与压缩炸弹防御红线】**：外部 `src` 引用与资产寻址必须严格限制于同级及白名单安全子目录，禁止 `..`、绝对盘符或远程 URL 越界加载；解压体积超过 20 MB 或节点超 10,000 时立即阻断。

---

> **导航**：[返回总览目录](README.md) · [上一章：01 工程大厅与项目管理体系](01_project_lobby_and_management.md) · [下一章：03 UI Studio 独立工作台与切片排版系统](03_ui_studio_workbench_and_layout.md)
