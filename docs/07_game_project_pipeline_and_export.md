# 游戏工程管线与转译导出系统功能说明书

> 导航：🏠 **[返回功能总入口](README.md)** | ◀ 上一篇：**[06_AI多模态生成与智能体对话系统](06_ai_multimodal_and_agent_chat.md)** | 下一篇：**[08_全局设计系统与通用基础组件规范](08_design_system_and_ui_components.md)** ▶

> **模块归属**：`AppScreen.GAME_PROJECT_MANAGER`、`GAME_PROJECT_WORKSPACE` 与 `GameUiExportService`  
> **文档定位**：游戏工程初始化向导、开发环境 7 项检测、工程代码资源树管理、嵌入式 Web 游戏热预览、实时分级日志控制台与 UI Studio 转译导出

---

## 一、 模块核心定位

游戏工程管线与转译导出系统是 UI Forge 直面真实游戏生产环境的交付中枢与运行测试沙盒。它将 UI Studio 排版好的图元拓扑、切片素材与样式配置，直接落地导出到真实的游戏工程骨架中（如 LayaAir、FairyGUI、Cocos 等），并提供集成的端到端测试工作台，支持直接在软件内进行 Web 游戏热预览与实时日志调试。

```
┌────────────────────────────────────────────────────────────────────────┐
│                        游戏工程管线与转译导出体系                        │
├────────────────────────────────────────────────────────────────────────┤
│ 1. 新建项目与环境向导 (GAME_PROJECT_MANAGER)                            │
│    ├─ 左侧双模式向导: [独立新建 UI 项目 (UI Studio)] vs [从 Git 仓库克隆] │
│    └─ 右侧环境检测面板: 3 大类 7 项工具链环境就绪度实时扫描 (Node/Git/JDK)│
├────────────────────────────────────────────────────────────────────────┤
│ 2. 游戏项目专属工作台 (GAME_PROJECT_WORKSPACE)                          │
│    ├─ 顶栏元数据: 项目名称 / 游戏代号 / 语言 / 包管理器 / 物理路径直达 │
│    ├─ 左侧资源树: 项目工程代码目录树 (build / common / game / res / package)│
│    ├─ 中间预览视口: 嵌入式 Web 游戏视口 (多视图/Demo与Debug模式/热重载)│
│    ├─ 底部控制台: 嵌入式实时分级日志流水 (ALL/INFO/WARN/ERROR/清空日志) │
│    └─ 右侧检查器: 游戏页面属性与调试抽屉                               │
├────────────────────────────────────────────────────────────────────────┤
│ 3. UI Studio 转译导出管线 (GameUiExportService)                         │
│    └─ 视图配置、图元树、九宫格切片与动效/控制器一站式同步导出            │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 二、 核心功能清单

### 1. 新建项目向导 (GameProjectCreateScreen)

在大厅点击 `+ 新建项目` 虚线卡片即可呼出本向导（顶栏与表单主标题均为 `新建项目`）。界面采用左右分栏排版：

#### 左侧：工程创建双模式分段器
- **模式 A（默认第一个 Tab）：独立新建 UI 项目 (UI Studio)**：
  - **项目名称与目录**：输入工程唯一名称（如 `New_UI_Project`）并可自定义落盘保存父目录（默认 `~/.uiforge/templates`，支持手输、文件夹选择器与一键恢复默认，落盘路径实时预览，自定义目录通过 `~/.uiforge/ui_projects_registry.json` 与 `GlobalAppEnv` 路径路由同步纳管）；
  - **5 大预设画布分辨率卡片**：
    1. `1920 × 1080`：标准 16:9 横屏 FHD（主流 PC / 平板 / 横屏 Slots 游戏）；
    2. `1280 × 720`：经典 16:9 横屏 HD（轻量级休闲网页游戏）；
    3. `1080 × 1920`：标准 9:16 竖屏 FHD（现代移动端竖版 Slots 游戏）；
    4. `720 × 1280`：经典 9:16 竖屏 HD（轻量级休闲竖版游戏）；
    5. `自定义`：自由输入宽度与高度像素值。
  - **执行操作**：点击 `创建项目 UI Studio 工作台`，极速初始化工程并直达 UI Studio 独立排版台。
- **模式 B（第二个 Tab）：从 Git 仓库克隆**：
  - **项目基本信息**：
    - 项目名称（如 `GameMania`）；
    - 仓库地址（支持 HTTPS 与 SSH 协议，如 `git@github.com:...`）；
  - **凭据管理与连通性自测**：
    - 支持配置 SSH 密钥或 Personal Access Token 令牌凭据；
    - 配备 `测试连接` 按钮，直接探测远程仓库可达性，测试成功显示绿色对勾反馈；
  - **高级选项配置**：
    - 保存路径：指定克隆落盘的本地工作目录（附带系统文件夹选择手柄）；
    - 核心开发语言：下拉选择 `TypeScript`（默认）或 `JavaScript`；
    - 包管理器模式：单选配置 `pnpm`（推荐，高速硬链接）或 `npm`；
  - **执行操作**：底部按钮 `创建项目`（原克隆并创建工程），自动在后台拉取仓库、校验依赖并注册至工程大厅。
    4. `720 × 1280`：经典 9:16 竖屏小屏（移动端小游戏）；
    5. `自定义分辨率`：允许自由输入宽度与高度数值；
  - **执行创建**：一键生成独立 UI Studio 工程骨架，直接跳转进入 [03 UI Studio独立工作台与切片排版系统](03_ui_studio_workbench_and_layout.md)。

#### 右侧：开发环境与工具链就绪度检测面板 (7/7 Ready)
在创建游戏项目前，系统自动在后台执行 7 项核心开发工具链的活体扫描，并在右侧卡片中以状态列表直观展示：
1. **Web 运行时与包管理器**：
   - `Node.js 运行时`：检测版本号（如 `v24.19.0`），标明执行路径；
   - `npm 包管理器`：检测版本号（如 `v11.17.0`），标明全局镜像源与路径；
   - `pnpm 高性能包管理器`：检测版本号（如 `v10.34.1`），确认硬链接缓存就绪；
2. **版本协作与辅助脚本**：
   - `Git 版本控制`：检测版本号（如 `v2.53.0`），确认终端环境变量可用；
   - `Python 脚本解释器`：检测版本号（如 `Python 3.11.9`），用于离线抠图与图元分析；
   - `pip 包管理工具`：检测版本号（如 `pip 25.0.1`）；
3. **宿主 JVM 构建环境**：
   - `Java JDK 环境`：检测锁定 JDK 25.0.2 版本，确保 KMP 共享层与桌面宿主顺畅编译；
- **自愈与刷新**：顶部配备 `刷新` 手柄，缺失组件时给出官方安装指引，全绿（7/7 就绪）时放行全部高级编译动作。

---

### 2. 游戏项目专属工作台 (GameProjectWorkspaceScreen)

在大厅点击带有 `🎮 游戏项目` 标签的卡片（如 `GameMania`），直接进入专属游戏工作台。整体布局分为五大交互区域：

#### ① 顶部项目状态栏
- **项目身份摘要**：展示项目名称、游戏内部标识、开发语言（TypeScript）、包管理模式（PNPM）；
- **物理路径直达**：展示工程在本地磁盘上的绝对路径，右侧配备 `打开目录 (文件夹图标)` 按钮，一键调起 Windows 资源管理器定位。

#### ② 左侧项目资源代码树 (Project File Tree)
- 以层次化目录树直观展开游戏工程的物理结构：
  - `build/`：编译构建输出目录；
  - `common/`：游戏通用基础类库与事件总线；
  - `game/`：核心玩法业务逻辑与状态机；
  - `res/`：游戏 UI 切片图集、音频、Spine 动画等静态资源；
  - 核心配置文件：`package.json`、`tsconfig.json`、`GameConfig.json` 等；
- 支持展开/折叠文件夹，单双击文件可快速查看或在编辑器中打开。

#### ③ 中间嵌入式 Web 热预览与测试视口
- **多页面视图切换器**：
  - 顶部标签栏支持在 `index.html`（主游戏视口）、`index2.html`（测试/辅助视图）等多个入口间无缝切换；
- **运行模式双切**：
  - `Demo 模式`：运行纯净发布态页面，验证真实玩家视角下的渲染效果；
  - `Debug 模式`：开启性能监控面板（FPS、DrawCall、内存）与调试网格；
- **视口控制工具栏**：
  - `刷新 (↻)`：强制重新加载页面，拉取最新编译的 JS 代码与 UI 布局；
  - `全屏 (⛶)`：将 Web 游戏视口最大化铺满工作区；
  - `地址栏展示`：直观展示当前视口所加载的本地服务地址（如 `http://127.0.0.1:60227/bin/index.html`）。
- **独立预览窗口工具栏声音控制与本地缓存 (`EmbeddedPreviewBridge.jvm.kt` / `EmbeddedPreviewToolbarActions.jvm.kt`)**：
  - **一键静音开关 + 音量滑块 + 百分比显示**：独立预览弹窗 `38.dp` 工具栏内嵌原生 Swing（避免 JCEF HWND Airspace 遮挡）的一键静音按钮（4 态矢量扬声器图标 + 静音错误色语义胶囊，保留上次非零音量记忆）、连续拖拽/点击/滚轮（`±5%`）音量滑块（`NativeToolbarVolumeSlider`）与等宽音量百分比读数；
  - **JCEF 全源音频统一控制 (`EmbeddedBrowserAudioController`)**：基于进程内 `CefDevToolsClient`（`Page.enable` + `Page.addScriptToEvaluateOnNewDocument`）及跨 Frame 运行时同步，统一拦截控制页面内 Web Audio API（`AudioContext` 主增益总线 + 15ms 防爆音平滑 + `createMediaElementSource` 防双重衰减）与 `HTMLMediaElement`（`<audio>`/`<video>`/`new Audio()`），同时保持游戏侧逻辑 `volume`/`muted` 读数不受干扰；
  - **本地持久化缓存 (`EmbeddedPreviewAudioPreferences`)**：通过 `ConfigManager` 将 `embedded_preview_volume`（`1..100`）与 `embedded_preview_muted`（`true`/`false`）串行原子持久化至 `~/.uiforge/config.conf`（滑块/滚轮 `180ms` 防抖写盘、一键静音与窗口关闭立即落盘），冷启动与重开窗口首次渲染前同步预热，零首帧漏音。

#### ④ 底部嵌入式实时控制台 (Console Panel)
- **多级别日志分流过滤**：
  - 顶部提供 `ALL`、`INFO`、`WARN`、`ERROR` 四态分段过滤器与条目计数徽章；
- **游戏引擎控制台消息捕获**：
  - 完整捕获底层浏览器与游戏引擎标准输出（如 LayaAir 的 `[Audio] AudioContext init`、`[tsCore] game loop started`、WebGL 渲染警告等）；
  - 每条日志带毫秒级时间戳、日志级别颜色标识（黄色的 WARN、红色的 ERROR）；
- **操作手柄**：右侧配备 `清空日志 (扫把图标)`，支持一键清空堆栈。

#### ⑤ 右侧页面与调试信息抽屉
- 可折叠收起，展示当前加载视图的运行参数、视口缩放比例以及跨平台转译导出配置。

---

### 3. 纯代码 UIFactory 纯静态资源导出引擎与融合控制中心 (GameUiExportService & GameProjectExportSettingDialog)

彻底废除将界面布局拼装为单个 TypeScript 源码类（`layoutConfig.ts`）的违规旧模式（对齐《UIFactory 指南》§九 铁律九：**UI 布局配置必须 100% 静态数据驱动，严禁在业务代码中动态拼装配置**）。确立标准的三维定制化纯静态资源导出体系：

- **项目配置与导出控制中心 (`GameProjectActivationDialog`)**：
  - **多合一高度集成与内容自适应**：将外部游戏工程物理保存路径配置（尚未绑定 `gameProjectPath` 时，默认以当前 UI 项目物理目录 `projectDir ?: GlobalAppEnv.resolveProjectDir(sanitized)` 作为初始保存目录，项目名称默认附加 `_Runtime` 后缀以避免与保存目录形成双层同名路径）、环境健康扫描、主界面入口选择、运行预览 URL 参数缓存与纯代码资源导出格式定制 100% 深度融合为一个统一弹窗（「项目配置」）。弹窗高度改为按内容自适应并设视口上限，彻底移除内嵌终端日志控制台，执行中保留全部操作按钮的禁用态以杜绝重复并发点击；
  - **顶栏常驻唤起手柄与后台任务统管 (`BackgroundTasksDialog`)**：UI Studio 顶栏常驻配备「编译打包」图标按钮 (`Icons.Default.Build`)、「运行预览」按钮 (`Icons.Default.PlayArrow`) 与「项目配置」图标按钮 (`Icons.Default.Tune`)，形成「编译打包 → 运行预览 → 项目配置」的直观操作流水线。其中点击「编译打包」会跳过 `isExportUpToDate` 缓存判定，强制按当前设定格式全量覆盖重新导出全部 UI 资源并执行源码编译校验（不自动打开浏览器），并与「运行预览」通过 `isCompilingExport` / `isRunningPreview` 互斥防重入；后台任务弹窗（`BackgroundTasksDialog`）升级为宽屏自适应尺寸，统一收口初始化、导出与编译的完整指令日志，任务卡片默认折叠并简略显示最新一行文字，支持展开查阅、滚动与一键复制；
  - **主界面入口指定 (`UIExportConfig.mainPageId` / `followActivePage` / `MainPageConfigSection`)**：从当前 UI Studio 工程的现有页面（支持按所属文件夹分组展示，仅限根节点 `type == "panel"` 的界面）显式指定游戏启动加载的主界面入口，模型默认空字符串（严禁硬编码 `"Main"`）；下拉菜单顶部提供「无（跟随当前编辑页）」选项（`followActivePage = true`），选中时清空默认 `mainPageId`，每次导出/预览自动使用当前正在编辑的页面并同步游戏画布尺寸；在固定主界面模式下，每次导出成功后若缓存缺失或指向已删除页面，自动将真实导出页回写至 `template.json`；导出时校验所选主界面是否有效并精确计算其所属包路径 `mainBundleUrl` 与布局键 `mainLayoutKey`，同时同步更新 `forge-game.json` 的 `canvasWidth/canvasHeight` 与 `build/config.js` 的 `window.__uiforgeExported` 及 `window.gameConfig`（`gameWidth/gameHeight`）；
  - **运行预览参数缓存 (`UIExportConfig.previewParams` / `PreviewParamsConfigSection`)**：支持动态增删改及启停控制运行预览 URL 查询参数（`PreviewUrlParam(key, value, enabled)`），默认预置 `gameId=1001` 与 `demo=1`，随 `UIExportConfig` 原子持久化至 `template.json`；`GameExportDelegate` 全部预览/复用服务打开入口统一通过 `UIExportConfig.buildPreviewUrl(baseUrl)` 自动追加已启用的查询参数；
  - **工业流线信息指示卡 (Path Preview Banner)**：完整路径展示彻底剥离仿输入框表单外壳，升级为带有深色半透明底板、微弱细描边、目录层级拆解高亮（父路径中性中灰 + 目标工程名粗体高亮）以及一键快速复制图标按钮的只读信息提示条，杜绝输入框误导；
  - **单行紧凑分段切换条**：「纯代码资源导出格式」已升级为单行紧凑分段切换条（`明文 JSON (.json)` / `二进制 (.bin)`），彻底移除原有高占比卡片布局，极大释放纵向展示空间，呈现专业控制台美学；
  - **统一标准按钮 (`AppButton`) 交互底座**：底部清除配置、取消、保存配置、保存并立即导出等全部操作按钮统一接入 `AppButton`，锁定 `32dp` 容器高度与 `8dp` 精致几何微圆角，告别椭圆药丸胶囊；
  - **初次导出智能引导与记忆**：工程尚未绑定外部路径或尚未配置导出格式时，点击运行/导出键自动拦截并唤出该弹窗引导用户一次性完成配置；用户确认后原子持久化记录到 `template.json` (`gameProjectPath` + `exportConfig`)，后续导出默认直接以选定格式秒级执行；关联已有成熟工程（`bindExistingGameProject`）后同步执行全量页面导出与按需编译校验。
  - **未保存页面拦截提示与自动保存续导**：点击运行预览、保存并立即导出、初始化并激活或直接关联接入时，若检测到存在未保存的页面修改（`hasUnsavedChanges`），先弹出 `AppConfirmDialog` 确认弹窗提示未保存页面清单；用户确认后自动原子保存页面数据至磁盘并继续导出构建流水线。
  - **导出前实时重读磁盘源文件（零内存空壳污染）**：由 `GameExportDelegate` 与 `GameUiLayoutSerializer` 协同完成导出前磁盘刷新，通过 `TemplateRepository.getTemplateByName` 与 `AssetLibraryDelegate.loadAssetLibraryFromDisk` 从磁盘实时读取全部独立页面（含编辑器未打开的 `unloadedPageIds` 视图）与素材库索引；`isExportUpToDate` 同步校验 `build/config.js` 的 `__UIFORGE_EXPORT_BEGIN__` 清单标记与工程 `assets/` 切片源文件修改时间，图片同步比对大小与 `lastModified()`。
  - **二元编码格式体系 (`UIExportFormat`) 与统一合包规则**（默认导出路径统一归入 `build/assets/{gameDir}/`，与 `res.js` 同目录）：
    - **导出合包规则**：
      - **根文件夹下页面**：按所属顶级根文件夹名合并打包为 `{rootFolderName}.{ext}`（如 `init.json` / `init.bin`、`common.json` / `common.bin`）；
      - **根目录页面**：根目录下的全部页面（`folderId == null`）合并打包为 `{projectName}.{ext}`；
      - **包结构契约**：所有导出包结构高度统一，均内含 `layouts`（页面定义字典，键为 `pageId`，值为页面完整布局树）与内嵌 `atlas`（若有图集坐标定义）；
      - **组件依赖引用**：凡引用了其他界面的组件实例（`targetPageId != null`），统一输出纯页面 ID（`"src": "{targetPageId}"`，精确命中 `UIFactory.registeredConfigs`），运行时由 UIFactory 自动递归解析实例化，实现完美的组件解耦；
      - **资源清单同步**：导出完成后同步将全部布局包与图集/切片资源以 `{gameDir}/...` 相对路径写入 `build/assets/{gameDir}/res.js`。
    - **二元编码格式**：
      1. **明文 JSON 格式 (`PLAIN_JSON`，开发期推荐)**：导出为明文 JSON 包（`{rootFolderName}.json` 或 `{projectName}.json`）；
      2. **二进制压缩格式 (`BINARY`，生产期高压)**：对每个合包采用与 TypeScriptLib `bundle-layouts.js` 完全对齐的无头 `Raw Deflate + AES-256-ECB` 格式，输出 `{name}.bin`，体积缩减 95%；支持通过 `UIExportConfig.binaryCompress` 与 `binaryEncrypt` 按需独立控制压缩与加密开关（下游 `UIFactoryLoader.parsePayload` 自动识别明文、仅压缩、仅加密、压缩+加密 4 种载荷组合）。
  - **统一图集打包导出与单图纹理集策略 (`AtlasPackerService` & `AssetAtlasExportMode`)**：
    - **默认统一按图集导出**：彻底删除全局 `packAtlas` 开关，图集打包作为系统默认唯一标准流水线自动执行；
    - 基于 `commonMain` 纯 Kotlin 零依赖 `MaxRectsBinPacker` 算法与项目内置 `org.jetbrains.skia` 离屏合成引擎（`AtlasPackerService`），将切片素材自动合成为透明 PNG 图集并内嵌图集坐标；**图集分页命名统一为 1-based**：纹理集 `0` 分页依次输出为 `atlas_0_1.png`、`atlas_0_2.png`、`atlas_0_3.png`、`atlas_0_4.png`；单图单独导出模式输出为 `atlas_<8位crc>.<ext>`；
    - **尺寸与边界选项**：在「项目配置」弹窗的纹理集设置区块（`AtlasExportConfigSection`）中支持微调：最大尺寸 Chip 按钮组支持 `256 / 512 / 1024 / 2048 / 4096 / 8192 px`（默认 `2048 px`），尺寸选项为紧凑 2 项 Chip 切换「不限制 (NPOT)」/「2 的幂次方 (POT)」，保留「超出后自动分页」「正方形」「允许旋转」「裁剪图片边缘空白」；移除「切片间距」UI 配置，底层默认统一启用 `1px` 边缘像素复制外扩（对齐 FairyGUI `Extend.COPY`，支持旋转与非旋转分支，彻底消除线性采样黑边/黑线）；新增可选「Alpha 预乘」（默认关闭，Straight Alpha）与「分离 Alpha 通道 (`!a.png`)」（默认关闭，输出主图 RGB 不透明 + `!a.png` 灰度透明通道图）；
    - **坐标描述输出契约**：不再单独导出 `atlas.json` / `atlas.atlas` 或每页独立描述文件；对齐 `UIFactory_AI_UI_Creation_Guide.md` §8.1 唯一格式，以 `Record<string, Record<string, IAtlasFrame>>` 直接内嵌至导出合包根节点的 `atlas` 字段（再按 `PLAIN_JSON` / `BINARY` 输出 `.json` / `.bin`）。未裁切帧省略 `spriteSourceSize` 与 `sourceSize`，未旋转帧省略 `rotated`；导出后自动清理散图残留并同步写入 `res.js` 及 `UIExportManifest.atlasFiles`；
    - **单图高级纹理集策略配置与管理**：对于素材库中的单张图片，可在图像高级编辑器（`UIStudioImageEditorDialog`）的「纹理集」下拉中精准配置导出策略：
      - `默认`：默认策略，打入工程默认图集；
      - `单独`：作为独立切片散图导出（命名格式 `atlas_<8位crc>.<ext>`），不合入任何图集；
      - `单独(NPOT)`：作为独立散图导出，且强制保持非 2 的幂次方 NPOT 原始尺寸；
      - `0: 默认` 及自定义图集分组名：将该切片定向分配至指定名称的图集分组（分页输出 `atlas_{group}_{page}.png`，不含 `单独(4的倍数)`）；
      - **纹理集管理弹窗 (`TextureSetManagerDialog`)**：在下拉框旁点击「管理」按钮唤出，支持自定义索引增删移与排序管理；内置「0: 默认」项锁定不可修改、删除或移动；删除已分配纹理集时弹出二次确认并自动将关联资产重置回「默认」；
      - 由底层模型 `AssetAtlasExportMode`（`DEFAULT` / `STANDALONE` / `STANDALONE_NPOT` / `ASSIGNED`）与 `atlasGroup` 驱动。
  - **动态编译写入 `build/config.js` 防 404 按需加载与尺寸同步**：每次导出完成后，自动将本次实际导出的 `mainPageId`、`mainBundleUrl`、`mainLayoutKey`、`standalonePages`、`folderBundles` 与 `init` 预加载项写入游戏工程 `build/config.js`（同时同步 `window.gameConfig` 的 `gameWidth`/`gameHeight` 及 `forge-game.json` 的 `canvasWidth`/`canvasHeight` 为当前有效主页面尺寸），游戏端 `{Game}Starter` 与 `{Game}Scene` 启动时直接读取 `window.__uiforgeExported.mainBundleUrl` 与 `mainLayoutKey` 零猜测加载主场景，彻底杜绝回退误加载其他页面或未导出包导致的 404 报错。
- **游戏端入口纯数据驱动 (`Main.ts` & `GameScene.ts`)**：
  - 彻底废除 `import { layoutConfig } from "./ui/layoutConfig"` 与官方 `.fui` 二进制包（`UIPackage`、`//common/*`、`//gameCommon/*`、`ui://`、`bindView`、`insertExtUrl`、`createView`）硬编码；
  - 脚手架全面接入 GM 装饰器体系与自动模板扫描流水线：
       - `GameScaffoldService` 自动扫描 `templates/game_scaffold/` 全量模板与静态资源并统一执行全局 `{{PLACEHOLDER}}` 替换（`game_entry` 目录段映射为 `{gameDir}`），新增模板无需改动 Kotlin 代码；
       - `{Game}Starter` 使用 `@AppMain`、`implements IRunApplication` 与 `@Resource` 注入 `@Component` 管理的 `GameData`，并在 `start()` 中集中初始化 `tsCore.UIFactory.resBasePath` 与 `Player.inst.gameData`；`{Game}Scene` 使用 `@Component({autoInit: false})`，`res.js` 不写死 `completeFun` 由 `gameLib` 自动走 `runApplication()` 激活。
       - 主类 `{Game}Starter.ts` 与场景 `{Game}Scene.ts` 基于 `window.__uiforgeExported` 动态识别 `PLAIN_JSON` 与 `BINARY` 格式，在资源加载完成后通过 `tsCore.UIFactory.registerBundle` 注册 `init` / `common` 布局包，并直接依据 `mainBundleUrl` 与 `mainLayoutKey` 通过 `tsCore.UIFactory.loadBundle` + `createFromConfig` 构建渲染主界面。
- **全属性 100% 保真序列化**：
  - 严格依据各图元的 `BlockProperties` 与页面根级 `controllers`/`transitions` 输出完整的专属属性：
    - `list`: 完整导出 `listLayout`、`lineGap`、`columnGap`、`itemWidth`、`itemHeight`、`align`、`verticalAlign`、`scrollType`、`overflow`、`autoResizeItem`、`defaultItem`、`elements` 等；
    - `button`: 导出 `downEffect`、`downEffectValue`、`mode`、`relatedController`、`pageId`、`text` 以及内部 `icon`；
    - `text`: 导出 `fontSize`、`color`、`align`、`valign`、`isUbb`、`bold`、`italic`、`stroke`、`strokeColor`、`leading`、`letterSpacing`、`autoSize` 等（文本为空时导出 `""`，不再回填节点 ID）；
    - `input`: 导出 `isInput: true`、`promptText`、`fontSize`、`color`、`maxLength`、`isPassword`、`singleLine` 等；
    - `progressBar`: 导出 `max`、`value`、`titleType`；
    - `slider`: 导出 `min`、`max`、`value`、`step`、`wholeNumbers`；
    - `comboBox`: 导出 `items`、`selectedIndex`、`visibleItemCount`；
    - `loader` (`type: "icon"`): 导出 `fill`、`clip`、`align`、`valign` 等装载器属性，对应运行时 `fgui.GLoader`；
    - `spine`: 导出 `animationName`、`skinName`、`loop`、`timeScale`；
    - `panel`: 导出 `layoutType`、`gap`、`flexWrap`、`alignItems`、`justifyContent`、`scrollType`、`overflow` 与 `background`；
    - `image` (`type: "image"`): 静态 `IMAGE` 图元（含按钮默认底图与容器背景）导出为原生 `fgui.GImage`，九宫格图元导出 `scale9Grid: 'left,top,right,bottom'`；
    - `controllers` & `transitions`: 页面根级控制器与动效原样输出至 Root panel。

---

## 三、 跨模块联动关系

```
┌─────────────────────────────────┐      图元与切片供给  ┌─────────────────────────────┐
│ UI Studio 独立工作台            ├───────────────────►│ GameUiExportService 导出引擎 │
└─────────────────────────────────┘                    └──────────────┬──────────────┘
                                                                      │
                                                      ┌───────────────┴───────────────┐
                                                      ▼                               ▼
                                       ┌──────────────────────────────┐┌──────────────────────────────┐
                                       │ 导出配置 ExportConfigDialog  ││ 游戏工作台 (Workspace)       │
                                       │ 工程骨架与资源目录校验       ││ Web视口/目录树/实时日志控制台│
                                       └──────────────────────────────┘└──────────────────────────────┘
```

1. **与 UI Studio 工作台联动**：直接消费 [03 UI Studio独立工作台与切片排版系统](03_ui_studio_workbench_and_layout.md) 编排的图元树与切片资产；在 UI Studio 顶部提供「运行预览」快捷动作，支持一键无感激活游戏脚手架并调度 Rollup 打包与构建；
2. **与全局基础设计组件联动**：导出配置弹窗与激活向导弹窗严格遵循 [08 全局设计系统与通用基础组件规范](08_design_system_and_ui_components.md) 中的五阶弹窗规范与滚动条适配器；
3. **与三网协同体系联动**：产物构建与代码校验深度集成 [09 三网协同调试与MCP服务中枢](09_mcp_debugging_and_hot_reload.md) 中的 IDEA MCP 局部增量编译、18330 业务 MCP 运行态感知与单一终端构建红线。

---

## 四、 业务规则与安全红线

1. **【宿主内置服务优先铁律】**：HTML 测试与 Web 预览必须复用应用内置 `LocalPreviewServer`（`shared/src/jvmMain/kotlin/com/uiforge/service/game/LocalPreviewServer.kt`，默认开启局域网访问并监听 `0.0.0.0`，可在设置页「服务与证书」中配置自定义固定 HTTP/HTTPS 端口，支持手动启动/停止/重启与跟随程序自启动，自动发现网卡名称与局域网 IP 列表，支持 HTTP / HTTPS 双模，路由 `/preview/<rootKey>/<entryHtml>`，随桌面端退出自动停机；`.bin` 等未知二进制资源不发送 `Content-Type` 以避免下载器劫持），工作台内置预览视口 `GameHtmlPreview` 亦统一复用该服务，禁止依赖未纳管的外部 `localhost:1234` 或第三方 HTTP 服务进程；
   - **本地 SSL 证书管理与跨平台环境探测**：通过 `LocalSslCertBridge` / `LocalSslCertManager`（`~/.uiforge/certs/`）与 `LocalSslCertEnvInstaller.kt` 管理本地 Root CA 与叶子证书（SAN + `serverAuth`，365 天）、`server.p12`（并暴露 `getRootCaPemPath()` 与 `getLocalIpv4Addresses()`）。增强跨平台 `openssl` 探测能力（Windows 覆盖 PATH、ShiningLight OpenSSL 目录、Git 常见目录、Scoop/Chocolatey、`where.exe git` 动态推导；macOS/Linux 覆盖常见 bin 目录），并支持按需发布/回滚到 Windows `CurrentUser\Root`、JVM `cacerts`（变更前自动备份）与 Node.js `NODE_EXTRA_CA_CERTS`；证书未就绪时启用 HTTPS 自动安全回退 HTTP；
   - **干净机器启用 HTTPS 4 步闭环与自愈**：在干净机器上启用 HTTPS 预览时严格走 4 步进度流闭环（① 探测本机环境与证书状态 → ② 缺 `openssl` 时自动安装自愈 → ③ 签发 Root CA 与服务端叶子证书 → ④ 发布根证书到本地信任库）。自动安装在 Windows 下调用 `winget install ShiningLight.OpenSSL.Light`、macOS 调用 `brew install openssl`、Linux 调用 root 包管理器；
   - **缺失组件与失败手动指引明示**：当自动安装失败或系统缺少 `winget` / `brew` 时，严禁笼统报错，必须显式返回结构化错误信息（具体缺失组件名称、失败原因以及官方手动安装指引/命令）；若在发布阶段缺少 `keytool`（JDK）或 `certutil`（Windows 组件），亦须明确指出缺失组件与受影响的信任库（如提示安装 JDK 或配置 `JAVA_HOME`）；
   - **设置页「服务与证书」（`ServerAndCertSettings`）与项目配置弹窗（`GameProjectActivationDialog`）解耦**：原独立证书管理弹窗 `LocalSslCertDialog.kt` 已物理移除，所有服务监听配置（默认开启局域网访问、支持手动启动/停止/重启与跟随程序自启动、自动发现网卡名称与 IP 刷新、HTTP/HTTPS 端口、运行状态与可访问地址）、SSL 证书管理（环境探测、缺失 `openssl` 一键安装、SAN 含「自动填入局域网 IP」快捷按钮、信任库发布/回滚、导入/导出）及跨网络访问指引（`root-ca.pem` 安全分发红线警示、虚拟专网/异地组网、公网反代）统一收口至系统设置 `SettingCategory.SERVER`（`PreviewServerConfigCard` / `SslCertManagerCard` / `CrossNetworkAccessGuideCard`）；项目配置弹窗 `PreviewHttpsConfigSection` 仅保留「启用 HTTPS 预览」开关、证书状态徽章与跳转「服务与证书」设置页的入口按钮；
   - **底部状态栏服务运行状态胶囊（`PreviewServerStatusCapsule`）**：仅当 `LocalPreviewServer` 处于运行态时显示在 `App.kt` 底部状态栏；点击直接跳转到设置页「服务与证书」，鼠标移入（250ms 防抖）浮层展示当前可访问的本机与局域网 HTTP/HTTPS 地址列表，点击列表链接直接通过 `LocalUriHandler.openUri` 打开浏览器；
2. **【单一终端编译校验红线】**：凡涉及命令行编译验证，一律且仅指定单一终端模块编译任务（如 `:desktopApp:compileKotlin`），严禁并列上游 `:shared` 任务；
3. **【空路径阻断拦截】**：未指定 `rootDir` 或 `outputDir` 时，系统在弹窗层严格阻断并弹出 Toast 警示，杜绝将文件写到非法未定义路径；
4. **【游戏工程私有缓存隔离红线】**：游戏项目的源码、依赖库与运行编译产物必须保存在用户显式指定的外部独立物理目录中，**绝对严禁**存放在程序自身私有缓存目录（如 `~/.uiforge/templates/...`）下；
5. **【专属配置文件单一事实源红线 (forge-game.json) 与外部必须文件配置表】**：未包含有效专属识别配置文件 `forge-game.json` 的目录，系统坚决不认定为有效游戏工程；运行预览时若项目已激活，自动判定界面资源时效性（无未保存变动且导出产物新于项目最后修改时间时跳过导出）与源码库变更状态（有变更则编译运行 JS 库后打开，无变更直接打开）；未激活则强制弹出向导弹窗完成环境就绪、脚手架写入与完整构建流水线校验。同时，项目运行必须文件清单外部化配置于 `shared/src/commonMain/composeResources/files/templates/game_scaffold_required_files.json`（与 `game_scaffold/` 同级以避免被误拷贝，零硬编码），每次执行导出（`GameUiExportService.exportPageToGameProject`）、编译或预览（`GameScaffoldService.compileGameSourceIfNeeded`）时自动调用 `GameScaffoldService.ensureRequiredProjectFiles` 实时读取配置表并检查文件是否齐全：仅对缺失项从内部模板复制/渲染补齐（严禁覆写已有用户文件），并按 `effect`（`INSTALL_DEPS` / `COPY_FILES` / `COMPILE_SOURCE` / `NONE`）联动执行 `pnpm install`、`node copyFiles.js` 与源码编译；
6. **【纯代码组件按 Type 严格分发与按钮点击变暗特效红线】**：导出配置时**必须 100% 严格依据图元强类型 `block.type`（`UIBlockType`）决定导出组件类型，禁止依据图元名称猜测**；凡 `UIBlockType.BUTTON` 导出为 `type: "button"` 时默认注入点击变暗特效（`downEffect: 1, downEffectValue: 0.8`）；
7. **【真实鼠标自动化安全红线】**：凡在测试游戏工作台手势、Web 视口交互时涉及到真实接管物理鼠标设备（如 OS 真实光标移动、Win32 消息级点击）的操作，**必须先弹起置顶弹窗并触发 3 秒安全倒计时**，结束后方可执行；并在测试完毕后即时告知且在 3 秒后平滑自动关闭弹窗，坚决杜绝静默夺取物理鼠标控制权破坏用户工作流。
8. **【统一布局校验器、AI 零容忍拦截与通知栏公告】**：
   - `GameUiLayoutSerializer` 与 `GameUiLayoutValidator` 已统一下沉至 `shared/src/commonMain/kotlin/com/uiforge/service/game/`，作为导出、UI Studio 舞台数据健康横幅（`StudioDataDiagnostics`）以及 AI `edit_view_layout` 工具的**唯一校验源**；
   - AI 调用 `edit_view_layout` 提交布局前强制执行全量校验，只要出现任意 `ERROR` 或 `WARNING` 均直接拒绝应用并逐条反馈明细供修正；
   - `NotificationManager` 新增公开 `publish(message, type, sourceLocation)` 公告接口；`AppToast.kt` 补齐 `ToastType.WARNING` 枚举项与警告色/图标分支；导出完成若存在布局警告则在通知栏发布 `WARNING` 公告并引导至后台任务查看明细，同时 `BackgroundTasksDialog` 识别 `⚠️` / `警告` 日志并高亮为警告色。
   - **导出前警告确认拦截（`ExportWarningConfirmDialog`）**：`GameExportDelegate` 在 `executeExportAndPreview`、`executeRunPreview`（需重导出时）与 `executeCompileExport` 写入目标目录之前先调用统一校验器预检；若无 `ERROR` 但存在 `WARNING`，则挂起至 `UIStudioState.pendingExportWarningConfirm` 并弹出可滚动的 `ExportWarningConfirmDialog`（宽 `spacing.dialogMediumWidth`、列表高上限 `viewportHeight * dialogListMaxHeightRatio`），禁止静默导出，需用户显式点击「忽略警告并继续导出」才继续写入。
   - **通知中心右侧停靠工具窗（仅项目内生效）**：已移除底部状态栏右下角 `NotificationCapsule` 与 `App.kt` 全局抽屉（大厅及其他页面不可见）。通知中心正式作为 `UIStudioToolWindow.NOTIFICATIONS` 注册于 UI Studio 右侧工具条（与 `PROPERTY` / `AI_CHAT` 同级，支持点击切换、折叠、拖拽重排、上下分屏、百分比宽度自适应与未读数量角标），内容面板实现于 `UIStudioNotificationsPanel.kt`。

---

## 五、 跨品类游戏开发技能与 AI 工具链闭环

在不耦合、不修改既有 `GameScaffoldService`（脚手架初始化/激活/编译）与 `GameUiExportService`（纯静态 UI 导出）底层实现的前提下，UIForge 收口整合为 **6 个正交内置技能** 与 **8 个游戏工程 AI 专属工具**，打通“静态 UI → 权威依赖文档读取 → 交互/通信编码 → 导出编译 → 浏览器实机验收 → 发布上线”的完整链路：

### 1. 内置技能清单（`builtin_skills.json`，共 6 项，纯内存直读与渐进式披露）
`builtin_skills.json` 统一采用 `[{ "id": "...", "files": [...] }]` 结构。`UiStudioSkillManager` 采用**双层合并加载**：内置技能直接从 `composeResources` 内存读取（零落盘、升级即生效）；用户目录 `~/.uiforge/skills/<id>/` 仅承载新增自定义技能或同名覆盖（免清单自动发现 `references/`、`docs/`、`scripts/`、`assets/`）。技能停用状态统一由 `ConfigManager`（键名 `DISABLED_SKILLS`）持久化，不再在 `skills/` 目录生成独立 `disabled_skills.json`。首次升级启动时通过 `SKILLS_LEGACY_CACHE_CLEANED` 一次性标记自动迁移旧版 `disabled_skills.json` 并清理旧版释放的 `builtin_skills.json` 及同名内置技能副本目录（保留非内置的用户自定义目录）。配合 `ReadSkillSpecTool`（可选 `resourcePath` 参数）实现标准 Folder-per-Skill 多目录技能的**渐进式按需读取**。
- **`autonomous_game_pipeline`**（全自动一条龙游戏交付管线 / Autopilot 顶层编排器）：遵循“一次启动后全程零干预”模式，串联 `P1 输入分流 → P2 资产加工入库 → P3 UI 拼装与视觉自审 → P4 游戏工程初始化/绑定 → P5 静态 UI 导出 → P6 交互与通信编码 → P7 编译自愈（≤3 轮） → P8 本地预览与发布门禁报告`。
- **`game_framework_spec`**（宿主游戏框架开发、交互与构建主规范，**精简入口 + 6 篇 `references/`**）：已合并原 `game_interaction_binding`、`game_network_and_data`、`game_build_and_release` 与 `pure_code_ui_creation` 的差异化增量；顶部显式要求写代码前一级读取依赖库文档 `node_modules/@boge-mvp/game-lib/docs/UIFactory_AI_UI_Creation_Guide.md` 与 `uifactory-layout.schema.json`（零重复声明）。6 篇按需参考：`01_architecture_and_bootstrap.md`（含 `@Component({ autoInit: false })` 致命红线）、`02_framework_api_reuse.md`、`03_slot_and_gameplay_contracts.md`、`04_network_and_data.md`、`05_builtin_ui_reuse_list.md`、`06_build_and_verify.md`（含浏览器 `?gameId=<id>&debug=1&demo=1` 实机验收门禁）。
- **`slot_game_ui_spec`**（Slot 游戏 UI 规范，**精简入口 + 3 篇 `references/`**）：按需加载 20 类组件属性表、契约组件与两层嵌套、14 个标准页面与自底向上装配流水线。
- **`transparent_image_generation`**、**`reference_ui_reconstruction`**、**`typescript_code_spec`**：美术生图抠图、参考图复刻与通用 TS 代码精简规范。

### 2. 游戏工程 AI 专属工具（`service/tool/ai/exclusive/`，经 `discover_tools` 按需发现）
| 工具名 | 分类 | 核心职责与安全边界 |
| :--- | :--- | :--- |
| `init_or_bind_game_project` | `template` | 智能探测目标外部目录（复用/无损绑定/脚手架初始化）并自动回写 `gameProjectPath`（禁止 `~/.uiforge/`） |
| `list_game_project_files` | `template` | 扫描绑定的外部游戏工程目录树（自动排除 `.git` / `node_modules` / `.idea` / `.gradle`） |
| `read_game_project_file` | `template` | 按 `offset/limit` 行号切片安全读取源码或配置（限制 `1MB`、禁止路径穿越） |
| `write_game_project_file` | `template` | 支持 `edit`（局部精确替换，推荐）与 `write`（新建/覆写），拦截二进制扩展名、受保护目录（.git / node_modules）、编译产物（build/、dist/、out/、*.min.js、*.min.css、*.js.map、*.css.map）及依赖库/清单（libs/、vendor/、bower_components/、*.d.ts、package.json 与锁文件），只读访问保持放行 |
| `export_ui_to_game_project` | `template` | 编排调用既有 `GameUiExportService.exportPageToGameProject` 执行纯静态 UI 导出 |
| `build_game_project` | `runtime` | 编排调用既有 `GameScaffoldService.compileGameSourceIfNeeded`（支持 `force`）并采集日志 |
| `get_game_preview_url` | `runtime` | 获取宿主内置 `LocalPreviewServer` 的可运行本地预览 URL（HTTP/HTTPS） |
| `get_game_runtime_logs` | `runtime` | 按 `level` / `source` / `keyword` / `limit` 从 `GameRuntimeLogBuffer` 检索构建与预览运行日志 |

- **统一日志环形缓冲区（`GameRuntimeLogBuffer`）**：最大保留 `1000` 条结构化条目（`GameRuntimeLogEntry`），同步收集 `GameScaffoldBridge.jvm.kt`（构建与导出输出）与 `GameProjectViewModel`（`appendLog` 构建日志与 `appendDebugLog` 预览调试日志）。

---

> 导航：🏠 **[返回功能总入口](README.md)** | ◀ 上一篇：**[06_AI多模态生成与智能体对话系统](06_ai_multimodal_and_agent_chat.md)** | 下一篇：**[08_全局设计系统与通用基础组件规范](08_design_system_and_ui_components.md)** ▶
