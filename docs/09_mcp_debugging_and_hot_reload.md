# 三网协同调试与 MCP 服务中枢功能说明书

> **模块归属**：三网协同调试体系、业务 MCP（端口 18330）、Compose 官方热重载与 IntelliJ IDEA MCP  
> **文档定位**：全自主研发闭环、毫秒级增量编译、保活热重载、实机语义交互与物理窗口二元截图审查体系  
> **页面导航**：[返回总览目录](README.md) · [上一章：08 全局设计系统与通用基础组件规范](08_design_system_and_ui_components.md)

---

## 一、 模块核心定位

三网协同调试体系是 UI Forge 区别于传统软件项目的核心工程中枢。系统构建了**IntelliJ IDEA 研发宿主网**、**Compose 官方热重载网**与**业务级 MCP 视觉交互网**三大通道紧密咬合的闭环体系，实现了“方案设计 ─► 增量构建初筛 ─► 秒级热替换/原生重启 ─► 实机语义交互 ─► 高清截图亲眼审查”的无缝自主研发循环。

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                           三网协同闭环研发矩阵                              │
├──────────────────────┬────────────────────┬─────────────────────────────────┤
│ 第一梯队: IDEA       │ 第二梯队: Compose  │ 第三梯队: 业务 MCP (18330)      │
│ 宿主研发与构建网     │ 官方热重载与保活网 │ 运行态交互与视觉审查网          │
├──────────────────────┼────────────────────┼─────────────────────────────────┤
│ - 文件精准定位       │ - 纯 UI 秒级热替换 │ - 运行时状态探测                │
│ - 毫秒级局部增量编译 │   (reload)         │ - 动态语义树查询                │
│   (非热重载离线环境) │ - 官方原生极速重启 │   (get_runtime_status)          │
│ - 运行时断点取证     │   (restart 3~5s)   │ - 排版与资产工具链              │
│   (xdebug_*)         │ - 严禁滥杀保活铁律 │   (edit_view_layout 等)         │
│                      │ - 动态语义树与交互 │ - 实机二元离屏高清截图          │
│                      │   (get_semantic_tree│   (capture_ui_snapshot)         │
│                      │   / click / type_text)│                               │
└──────────────────────┴────────────────────┴─────────────────────────────────┘
```

---

## 二、 核心功能清单

### 1. 第一梯队：IntelliJ IDEA 研发宿主网 (idea_*)
- **精准毫秒级局部增量编译 (`idea_build_project`)**：
  - 仅在非热重载（离线）环境下需要检查编译时使用；热重载在线环境直接由 `compose-hot-reload` 通道完成增量编译与替换（严禁双构建器并发争抢）；
  - 代码变动后，必须且仅传入修改的具体文件清单（`filesToRebuild = [...]`）；
  - 毫秒级返回结构化编译结果（`isSuccess`、`problems` 列表），确认 0 错误后再向下推进；
  - **【全量 Gradle 绝对禁令】**：日常迭代中严禁发起全量 Gradle 任务（如 `:desktopApp:compileKotlin`），彻底杜绝冗长等待与进程死锁；
- **运行时实机断点取证 (`xdebug_*`)**：
  - 核心宗旨在于直接审查内存真实数据，杜绝凭空猜测；
  - 优先打设非挂起日志断点（`logExpression`），不中断 UI 渲染；
  - 数据核验完毕后，强制彻底清除所有断点（`xdebug_remove_breakpoint(owner = "agent")`），恢复现场。

### 2. 第二梯队：Compose 官方专属热重载体系 (compose-hot-reload_*)
- **桌面窗口常驻保活铁律**：
  - 热重载体系的核心价值在于桌面窗口常驻保活、内存与导航状态不丢；
  - **绝对禁止因局部代码修改或工具超时擅自调用 `Stop-Process` 或 `kill` 强杀桌面进程**；
- **官方三级生效标准**：
  1. **第一级（状态级零杀重置，`reset_ui`）**：丢弃 `remember` 运行时状态并从根重构 UI，耗时 < 50ms；
  2. **第二级（字节码热替换，`reload`）**：日常 UI 与逻辑修改后发起热更，闭环轮询 `status()` 直至状态稳定；
  3. **第三级（官方原生极速重启，`restart`）**：
     - ① 核心数据契约、依赖变更或方法签名改动导致底层无法热更时，由 Hot Reload 守护进程以既有参数极速拉起新进程并自动重连（耗时仅 3~5 秒）；
     - ② **【阶段 B 编译就绪探针与极速逃生快车道】**：当 `build/classes/` 下变动文件的 `.class` 与增量编译账本已物理落盘、且 0 编译错误，但全局 Gradle 流水线卡在下游非核心检查导致 `reloadState == "reloading"` 持续挂起超过 3 秒时，果断调用 `restart()` 极速拉起新进程载入最新字节码，既彻底规避 30~40 秒的冗长等待，又确保下次 Gradle 冷启动直接命中 `UP-TO-DATE`（0 秒冷启动惩罚）。
- **MCP 掉线原生自愈与 3 次物理熔断**：
  - 热更通道掉线时，优先执行非侵入式自动重连，允许连续重试最多 3 次；连续 3 次失败触发物理熔断，强制弹出决策卡片交由用户裁决，绝不私自杀进程。
- **跨项目 Daemon 物理隔离与防分裂门禁 (`daemon_guard.ps1`)**：
  - `gradle.properties` 在 `org.gradle.jvmargs` 与 `kotlin.daemon.jvmargs` 中注入 `-Dorg.uiforge.project=UIForge` 专属标记，避免不同项目因共享或争抢 Daemon 发生堆内存不匹配或排队分裂；
  - `hot-reload-pipeline.ps1` 在热更前内置非阻塞互斥锁并自动调用全局脚本 `C:\Users\10371\.config\opencode\scripts\daemon_guard.ps1`（`-Mode Check` / `-Mode Heal`）：发现多 Daemon 堆积或孤儿 `.run` 时执行定向自愈，若清理后仍为活跃忙碌或未达 `CLEAN`，立即返回 `DAEMON_BUSY_BLOCKED` 阻断；
  - 热更等待循环内置 **90 秒硬熔断**，超时后自动诊断并返回 `DAEMON_CONGESTION` 或 `RELOAD_TIMEOUT`。
- **Kotlin `2.4.10` KMP 增量编译 `KT-62686` 规避**：
  - `gradle.properties` 已开启 `kotlin.internal.incremental.enableUnsafeOptimizationsForMultiplatform=true`，避免修改 `commonMain` 源码时触发 Kotlin `2.4.10` 的保守全量回退（`REBUILD_REASON: Incremental compilation might be incorrect (KT-62686)`，单次全量重编耗时 173~297s）；
  - 若后续修改 `expect/actual` 或同名冲突声明后出现异常符号解析（如 `EXPECT_ACTUAL_IR_MISMATCH`），可清理 `shared/build/kotlin` 并全量重编一次，或临时将该属性设为 `false` 回退默认行为；
  - 另须注意：上一轮编译报错（`FAILED`）会导致增量快照未提交，下一轮仍会触发 `Unknown inputs changes` 全量重编，因此热更前应优先保证语法与编译无误。

### 3. 第三梯队：UIForge 业务级 MCP (端口 18330)
- **MCP 服务与集成中心 (MCP Service Center 界面中枢)**：
  - **核心服务主控台**：软件内建原生高性能 HTTP/SSE MCP 服务器，默认监听 `http://127.0.0.1:18330/mcp`；提供服务启停控制、自定义端口与一键复制地址；
  - **前台界面视觉跟随开关 (`👁️ AI 执行前台界面视觉跟随`)**：
    - 关闭时：后台静默模式，AI 调度 MCP 工具链时全程在后台离屏/无感执行，零干扰前台用户当前的编辑操作；
    - 开启时：视觉跟随模式，AI 检索、点选或重塑图元时，桌面端前台画布自动协同聚焦、高亮对应图元并呈现拟人化交互动效；
  - **主流 AI 客户端一键配置向导**：
    - 自动感知系统安装环境，支持一键无损热注入 6 大主流 AI 研发客户端配置文件：`OpenCode`、`Claude Code`、`Claude Desktop`、`Gemini CLI`、`Cursor` 与 `Antigravity`；
    - 每个客户端提供专属卡片与独立 Toggle 开关，一键开启即自动将端口与协议注入对应配置 JSON，杜绝人工修改语法的踩坑风险；
  - **手动高级配置代码区块**：提供标准 `mcpServers` JSON 片段一键拷贝，供自研客户端或定制代理快速接入。
- **运行态工作区实时感知与性能诊断 (`get_runtime_status` / `get_performance_metrics` / 独立性能监控窗体)**：
  - `get_runtime_status` 除返回软件版本与 API 凭证脱敏状态外，实时通过 `McpUiActionPipeline` 暴露 `activeWorkspace` 对象；
  - `get_performance_metrics`（核心直露工具）实时聚合返回 FPS、平均/P95/峰值帧耗时、`SystemPerformanceMonitor` 历史样本趋势（最多 120 条）、`PerformanceMonitor` 自动捕获并归因的掉帧场景明细（支持 `minSeverity`、`minFrameMs`、`dropLimit` 过滤与 `resetStats`）、真实采样并脱敏的 UI 线程阻塞堆栈（`FrameDropStackSampler`）及可选 `app_perf.log` 磁盘尾日志；
  - **独立性能监控窗体与置顶 FPS HUD**：性能诊断已从 `LogViewerDialog` 彻底拆分为独立桌面自由窗体 `DesktopPerformanceWindow`（非桌面端回退 `PerformanceMonitorDialog`），支持即时设定掉帧判定阈值（最低 FPS / 单帧耗时上限 / 堆栈采样阈值）并在卡片内展开与复制阻塞堆栈；FPS 浮窗在桌面端以独立 `alwaysOnTop = true`、`Type.UTILITY`、非抢焦透明小窗（`DesktopFpsHudWindow`）常驻置顶，不会被应用内任意弹窗或遮罩盖住；底栏“系统和性能”浮层（`SystemResourceCapsule`）点击钉住后支持点击外部区域自动收起；
  - 涵盖当前活跃工作区模式（`UI_STUDIO`）、工程名（`projectName`）、当前活动视图与分辨率、当前页面被选中的元素组件（`selectedBlock` 及其内部子组件 `children` 的 ID/类型/宽高摘要）以及当前激活容器视口（`activeContainer`），供 AI 自主调用工具查询，零上下文注入污染；
- **Compose 动态语义感知与拟人化交互（由 `compose-hot-reload` 提供）**：
  - 调用 `compose-hot-reload_get_semantic_tree` 实时获取运行中 UI 的原生无障碍语义树（含 `isPopup` 浮层弹窗节点与精确 `bounds`）；
  - 杜绝硬编码易失性数字 Node ID，动态检索文本与特征后调用 `compose-hot-reload_click` / `compose-hot-reload_long_click` / `compose-hot-reload_type_text` / `compose-hot-reload_scroll` 进行真实事件分发；
  - 注：`ui-forge`（18330）已剥离通用 UI 树点击工具，专职提供 `get_runtime_status`、业务排版/资产工具链及实机截图 `capture_ui_snapshot`（支持双模式截图：常规视觉核查优先默认 `mode = "offscreen"` 进行 Skia 离屏重绘，最小化或遮挡均可截取干净应用画面；仅重大 GPU/渲染或闪烁问题时使用 `mode = "native"`，基于 AWT `Robot.createMultiResolutionScreenCapture` 进行高 DPI 原生屏幕窗口抓屏，且使用 native 时优先搭配 `bringToFront = true` 临时唤醒置前，用于实机验证 GPU 交换链、窗口边框及系统合成后的真实屏幕呈现；在 `click` 触发弹层后，先调用 `compose-hot-reload_get_semantic_tree` 确认 `isPopup` 节点已渲染就绪再截图，即可完整捕获包含下拉菜单/弹窗在内的画面）。
- **实机物理窗口审查与二元截图铁律 (Dual-Mode Visual Inspection)**：
  - **微观组件对齐特写**：单图元、按键或切片校准时，截取目标局部区域并外扩 32~48px 呼吸边距，呈现 1:1 细节；
  - **宏观工作台全景审查**：涉及三栏布局、标签页联动、画布视口全景时，必须截取整窗大图；
  - **双层回显铁律**：数据层输出磁盘保存绝对路径（`C:\Users\...\window_*.webp`）；展示层必须将其转换为本地方案链接（`http://localhost:1234/C/...`）并使用 Markdown 图片语法直接渲染本体画面，严禁口头断言。

### 4. 真实物理鼠标自动化接管安全倒计时与置顶弹窗体系 (Real Mouse Automation Safe Protocol)
在自动化测试、真实手势操作或需要接管物理光标（操作系统真实鼠标设备、Win32/Robot/UIAutomation 等物理输入驱动）的场景下，系统推行绝对安全门禁，彻底杜绝人机争抢光标导致的误操作：
1. **操作前（系统级置顶提示 + 安全倒计时）**：物理接管前必须弹出系统级置顶（Always On Top）全屏遮罩弹窗，显示明确告警并触发 3 秒倒计时（`3... 2... 1...`），倒计时结束前严禁发送任何底层鼠标事件；
2. **操作中（防干扰锁定态）**：倒计时结束后无缝切换为“正在执行鼠标自动化操作...”，维持置顶遮罩，保护物理光标运行轨迹；
3. **操作后（即时结果告知 + 3 秒自动平滑关闭）**：底层鼠标操作结束后，弹窗立即切换为“✅ 鼠标自动化操作已完成！”及执行耗时摘要，并在展示 3 秒后自动平滑淡出关闭，完全恢复用户的正常操作。

---

## 三、 跨模块联动关系

```
┌─────────────────────────────────┐  增量编译 / 热更  ┌─────────────────────────────┐
│ 开发者 / AI 智能体修改代码      ├──────────────────►│ IntelliJ IDEA MCP 构建中枢  │
└─────────────────────────────────┘                   └──────────────┬──────────────┘
                                                                     │ 确认 0 错误
                                                                     ▼
                                                      ┌─────────────────────────────┐
                                                      │ Compose 官方热重载中枢      │
                                                      │ 秒级热更 / 原生重启保活     │
                                                      └──────────────┬──────────────┘
                                                                     │ 生效完成
                                                                     ▼
                                                      ┌─────────────────────────────┐
                                                      │ 业务 MCP 运行态视觉中枢     │
                                                      │ 语义节点查询 / 实机高清截图 │
                                                      └─────────────────────────────┘
```

三网协同中枢是整个 UI Forge 项目所有业务模块的研发运行与测试底座：
- **全业务模块热更与验证闭环**：
  无论是 [01 工程大厅](01_project_lobby_and_management.md)、[03 UI Studio独立工作台](03_ui_studio_workbench_and_layout.md)、[04 切片图集校对](04_sprite_sheet_import_and_matting.md)、[05 素材资产管理](05_asset_library_and_disk_sync.md)、[06 AI多模态生成](06_ai_multimodal_and_agent_chat.md)、[07 游戏工程管线](07_game_project_pipeline_and_export.md) 还是 [08 全局设计系统](08_design_system_and_ui_components.md)，任何代码修改在热重载在线时直接通过 Compose 官方热重载完成增量编译与秒级生效，在非热重载（离线）环境下需要检查编译时通过 IDEA MCP 的 `idea_build_project` 进行局部增量编译校验，杜绝全量 Gradle 冗长构建；
- **业务 MCP 工具中枢契约**：
  业务 MCP (18330) 暴露的所有工具（包括模板提取、用户通知、节点交互等）均统一挂载在 [06 分册中定义的 ToolHub 单例中枢](06_ai_multimodal_and_agent_chat.md) 中，遵循中立的 `ToolDefinition` 协议；
- **实机视觉审查与回显闭环**：
  截取的窗口图片直接内嵌渲染于 AI 对话与工程日志中，为 [04 分册中的去背与吸附校对](04_sprite_sheet_import_and_matting.md) 以及 [03 分册中的 UI Studio 画布排版](03_ui_studio_workbench_and_layout.md) 提供了 100% 真实透明的物理事实依据。

---

## 四、 行业业务规则与安全红线

1. **【严禁滥杀冷启铁律】**：严禁将冷重启应用作为偷懒手段，守护进程与桌面端必须最大化保活常驻；
2. **【超时防重杀红线】**：运行配置命令超时到期绝不等于进程消亡，严禁盲目发起第二次同名运行，防止 IDEA 发送 `SIGTERM` 强杀旧进程导致死锁；
3. **【审查黑盒杜绝红线】**：调用截图功能后必须即时向用户渲染呈现截屏画面本体，确保视觉审查过程完全透明、公开可核验；
4. **【真实鼠标接管安全红线】**：凡涉及到真实物理光标与硬件级点击测试时，必须严格执行置顶弹窗 3 秒倒计时前置拦截、执行中锁定提示与任务结束后 3 秒自动平滑关闭闭环，绝对严禁静默夺取光标控制权。

---

> 📖 **全书导航**：[返回总览目录](README.md) · [上一章：08 全局设计系统与通用基础组件规范](08_design_system_and_ui_components.md)
