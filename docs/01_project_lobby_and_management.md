# 工程大厅与项目管理体系功能说明书

> 导航：🏠 **[返回功能总入口](README.md)** | ◀ 上一篇：**[00_系统架构与功能图谱总览](00_architecture_overview.md)** | 下一篇：**[03_UI_Studio独立工作台与切片排版系统](03_ui_studio_workbench_and_layout.md)** ▶

> **模块归属**：`AppScreen.HOME`（工程大厅主工作台）  
> **文档定位**：工程项目全生命周期管理、三类工程卡片结构、工作台路由分发、6大应用偏好设置与安全防护规范

---

## 一、 模块核心定位

工程大厅（HomeScreen）是整个系统的门户中枢，承担全部本地工程的统一展示、三类项目分类纳管、云端资产同步、MCP 服务快捷配置、全局偏好设置及工作台路由分发。

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                               工程大厅 (HomeScreen) 实景布局骨架                         │
├────────────────────────────────────────────────────────────────────────────────────────┤
│ 顶部全局操作栏: [标题 & 首页] ... [刷新] [☁️ 云端资产] [MCP] [帮助(?)] [设置(⚙)]         │
├────────────────────────────────────────────────────────────────────────────────────────┤
│                                                                                        │
│   ┌────────────────────┐  ┌────────────────────┐  ┌────────────────────┐               │
│   │ [虚线加号卡片]      │  │ [🎮 游戏项目]       │  │ [✨ UI Studio]      │               │
│   │ + 新建项目         │  │  GameMania (手柄)  │  │  1920 × 1080       │               │
│   │ 创建独立 UI 项目或 │  │  管理模式: PNPM    │  │  New UI Project    │               │
│   │ 从 Git 仓库克隆    │  │  最近打开时间戳    │  │  本地工程 · N 视图  │               │
│   └────────────────────┘  └────────────────────┘  └────────────────────┘               │
│                                                                                        │
├────────────────────────────────────────────────────────────────────────────────────────┤
│ 底部全局状态栏: [就绪状态/最新日志] ... [RAM: 93M (85%) | CPU: 0.6%] [• MCP: 38节点] [ℹ️]│
└────────────────────────────────────────────────────────────────────────────────────────┘
```

---

## 二、 核心功能清单

### 1. 顶层全局导航操作链
- **工程刷新 (Refresh)**：点击循环箭头按钮，实时扫描本地磁盘 `~/.uiforge/templates/`、自定义目录注册表 `~/.uiforge/ui_projects_registry.json`（含 `projects` 目录映射及 `recentParentDirs` 保存父目录历史记忆）与 Git 游戏工程目录，触发双通道冷启动自愈；
- **导入工程 (`import_project`, `Icons.Default.Unarchive`)**：点击顶栏导入按钮唤起文件选择器，支持选择 `.zip` / `.uiforge` 项目归档包，自动预检并弹出 `ProjectImportDialog` 完成安全解压、冲突处理（默认保留两者 / 覆盖 / 取消）与工程注册；
- **独立 UI 项目自定义保存目录与历史记忆**：在「新建项目」表单中选择「保存目录」时，复用 `DropdownInputField` 展示默认保存根目录（带「默认」徽标且不可删除）与最近使用过的自定义父目录历史记录（支持点击 `×` 直接删除单条历史记忆），并支持文件夹选择器与多级不存在父目录自动递归创建及写盘失败映射回滚；
- **云端资产管理器 (`☁️ 云端资产`)**：提供模态弹窗，支持将本地图元资产上传至团队云端，或从云端拉取共享资源（支持 `Upload` 与 `Sync` 操作）；
- **MCP 服务中心快捷入口 (`MCP Service`)**：快速启停 18330 本地 MCP 调试服务，并支持一键配置 5 大主流 AI 客户端；
- **帮助手册 (`?`)**：内置详细的本地 Markdown 手册浏览窗口；
- **应用设置中心 (`⚙`)**：承载全系统的 6 大偏好配置中心。

### 2. 底层全局动态监控与状态栏
- **左侧业务状态回显**：展示系统全局操作最新反馈（如“就绪”、“已保存: 修改页面尺寸”等）；
- **系统硬件资源实时监控胶囊**：动态采集宿主与本进程的真实性能数据（如 `RAM: 93 MB (宿主 85%) | CPU: 0.6% (宿主 100%)`），具备超限变色预警机制；点击展开详细资源弹窗（`SystemResourceBentoPopup`），支持手动触发 GC 与一键直达「性能与掉帧」日志专页；
- **全天候自动掉帧归因与性能监控 (`PerformanceMonitor`)**：在 `App.kt` 驱动统一轻量化 VSync 帧采样循环（自动过滤 `>= 2000ms` 空闲唤醒首帧并通过 3s 同场景冷却抑制刷屏），超过阈值（`MODERATE >= 50ms`、`SEVERE >= 120ms` 或连续 3 慢帧、`CRITICAL >= 350ms`）自动捕获当前屏幕、活跃弹窗、UI Studio 状态、交互操作面包屑、运行中后台任务及 GC/CPU/内存增量生成归因标签，脱敏落盘 `~/.uiforge/logs/app_perf.log`（沿用 5MB/跨天/启动轮转保留 20 分片）；
- **MCP 通信节点状态灯**：绿色指示灯实时感知 MCP 服务是否处于活跃监听中，并显示当前无障碍语义树中已挂载的有效节点总数（如 `• MCP 通信监控 (38 节点)`）；
- **运行时控制台抽屉 (`ℹ️`)**：点击一键展开 `LogViewerDialog`，提供 `ALL`、`INFO`、`ERROR`、`COMMAND` 与 `PERF`（「性能与掉帧」）五大标签页，支持关键词全文检索、正序/倒序切换、打开日志目录、二次确认清空日志以及 `PerformanceOverviewStrip` + `PerformanceLogItemCard` 结构化掉帧分析视图。

### 3. 三类工程卡片的结构与视觉规范
系统大厅以响应式横排卡片带展示以下三种具备明确视觉层级的工程卡片：
1. **新建项目引导卡片 (New Project Card)**：
   - 虚线边框设计，居中加号图标；
   - 标题：`+ 新建项目`，副标题：`创建独立 UI 项目或从 Git 仓库克隆`；
   - 点击直接唤起 [07 游戏工程管线创建向导](07_game_project_pipeline_and_export.md)。
2. **独立游戏工程卡片 (Game Project Card)**：
   - 左上角悬浮紫蓝渐变徽章：`🎮 游戏项目`，中央展示手柄图标；
   - 展示游戏工程名称（如 `GameMania`）、游戏包标识（如 `游戏: premierLeagueS...`）；
   - 展示底层包管理器模式（`管理模式: PNPM` 或 `NPM`）；
   - 底部展示精确到秒的最近打开时间戳，右下角配备 `打开本地目录` 与 `删除工程` 按钮。
3. **UI Studio 独立工程卡片 (UI Studio Card)**：
   - 左上角悬浮徽章：`✨ UI Studio`，中央展示层叠菱形图层图标；
   - 醒目点缀主视图设计分辨率胶囊（如 `1920 × 1080`）；
   - 展示项目名称（如 `New UI Project`）、创建时间与本地工程/视图计数信息，右下角配备 `导出工程 (.zip)`（`Icons.Default.Archive`）等快捷操作按钮；
   - 点击直接路由至 [03 UI Studio独立切片排版工作台](03_ui_studio_workbench_and_layout.md)。

### 4. 应用设置动态扩展中心 (AppSettingsDialog)
点击顶栏齿轮图标唤起设置弹窗，左侧导航支持内置分类与平台扩展槽位（`AppExtensionSlots.SETTINGS_CATEGORIES`）动态合并：
1. **常规设置 (General Settings)**：
   - `JVM 最大堆内存`：支持 1G / 2G / 4G / 8G 预设档位，自动写入 `~/.uiforge/app.vmoptions` 并在下次启动时生效；
   - `外观主题`：支持跟随系统、深色模式（Dark）、浅色模式（Light）；
   - `布局模式`：自适应探测、宽屏沉浸、紧凑模式；
   - `实时帧率监控 (FPS HUD)`：全平台通用实时帧率与帧耗时浮层开关；
   - `界面语言`：跟随系统、简体中文、English；
   - `工程根存储目录`：自定义工程落盘的根物理路径；
   - 支持通过 `AppExtensionSlots.GENERAL_SETTINGS_SECTIONS` 在末尾追加平台专属分组。
2. **渲染与图形 (Rendering & Graphics，桌面端专属扩展注入)**：
   - 由 `desktopApp` 通过 `DesktopExtensions` 直接注入设置导航栏（无需跨端 `expect/actual` 空桩）；
   - 完整覆盖 Skiko `0.144.6` 全部 27 项底层可配置参数，分 5 大可折叠分组（渲染引擎与 GPU 硬件、垂直同步与帧缓冲、FPS 监控与长帧分析、窗口集成与资源回收、底层路径与诊断日志）；
   - 偏离默认值的配置项带「已修改」徽标与单项重置按钮，并自动差分写入 `~/.uiforge/app.vmoptions`（改回默认值自动清除，完整保留非 Skiko JVM 参数）；顶部提供运行后端展示、全部恢复默认与立即重启生效引导。
2. **AI 引擎配置 (AI Engine Settings)**：
   - `Gemini API Key`：密码学掩码脱敏输入与本地加密存储；
   - `网络请求重试次数`：配置接口抖动时的容错重试次数；
   - `默认生图张数`：单次并发生成候选图片数量（默认 4 张）；
   - `默认提示词语言`：中文 / 英文；
   - `通信协议架构`：支持切换官方新一代 `Interactions API (Next-Gen)` 与旧版兼容模式；
   - `生图意图自动模型切换`：开启后智能体感知到生图指令时自动切换为专业生图模型；
   - `默认生图模型`：选用最新模型（如 `Nano Banana 2`）；
   - `AI Agent 最大工具轮询次数`：设置 Agent 单轮交互中 Tool Calling 的硬上限（出厂默认 50 轮）。
3. **提示词模板管理 (Prompt Template Manager)**：
   - 系统级收拢管理 13 种内置提示词模板（整页分析、局部重塑、规范字典、一键精炼、改图组装、SpriteSheet 坐标检测等）；
   - 支持读取本地持久化覆盖版本（`~/.uiforge/prompts/`），并提供一键恢复出厂默认值对比能力。
4. **运行环境检测 (Environment Health Check)**：
   - 自动检测本地 Python 3.9+ 运行环境；
   - 实时监控深度学习与图像库状态：`Rembg (2.0.75)`、`Pillow (12.2.0)`、`ONNX Runtime (1.24.4)`；
   - 提供环境异常时的一键全自动安装、更新与卸载能力；
   - **安装全流程日志实时流式回显与留痕保活**：全流程流式捕获进程输出（命令输出窗口采用基于 `dialogListMaxHeight` 令牌的宽幅舒适高度 `144.dp ~ 336.dp`，可同时完整呈现 15~16 行测速与下载进度日志），安装完成或失败后日志持久化保留（绝不随状态刷新秒级闪退）；
   - **失败错误高亮与控制面板**：失败态醒目呈现红底错误原因横幅，提供“复制日志”与“收起/清除”独立控制面板；
   - **全生命周期打通统一日志系统 (AppLogger) 与倒序系统日志查看器 (`LogViewerDialog`)**：进程启动命令、标准与错误输出、非零退出码及异常栈 100% 写入系统日志文件，支持开发者与运维审计回溯；系统日志查看弹窗默认采用**时间倒序（最新优先）**按完整日志条目（时间戳起始行连同后续堆栈块作为一个整体）聚合渲染，并在顶部过滤栏提供**正序 / 倒序一键切换按钮**，自动贴合“倒序锁顶 / 正序锁底”的智能滚动规则。
   - **多平台传统标准目录寻址与多源 10 秒链接测速择优下载**：
     - **命令输出窗口内显示官方下载地址与外链点击直达**：依赖项外层卡片保持简洁，仅在命令输出界面（`EnvironmentItemLogPanel`）的日志流中前置显示官方下载地址及各候选镜像源 URL，并将所有 `http(s)://` 链接渲染为带下划线的高亮可点击外链，点击直接调用系统默认浏览器打开；
     - **国内外多节点候选源列表与 10 秒链接测速（`DownloadSourceSpeedTester`）**：自动列出探测到的全部国内外候选下载源（涵盖国内华为云/阿里/南大/清华/腾讯/中科大镜像，以及国际/海外官方 Fastly 全球 CDN、亚太韩国 Kakao、美国 OSUOSL、欧洲瑞典 UMU、Python Legacy 等节点），执行 10 秒并发链接测速并输出各源响应耗时，自动择优使用访问最快的下载源；
     - **实时下载速度与进度原位刷新**：下载过程中按滑动时间窗口实时计算并原位刷新当前下载进度与实时网速（`MB/s` / `KB/s`）；
     - **HTTP Range 断点续传与同源原位自愈重试**：下载引擎采用 `.part` 临时文件隔离与 `HTTP Range: bytes=existing-` 断点续传协议（服务端返回 `206 Partial Content` 追加写入，`416` 完整校验）；当长连接因网络抖动或反向代理超时中断时，自动在断点处发起最多 3 次同源原位重试（例如从 96% 断点处继续下载剩余 4%，耗时由数分钟缩短至几秒钟）；切换备用镜像源时自动保留已下载断点进度并尝试续传，下载完全完成并通过校验后方原子提交重命名为正式目标文件，彻底消除中途断流后进度归零重新下载的缺陷；
     - **远程权威大小探测与本地残缺包自动转 .part 续传补全**：下载前优先并发探测远程各镜像源的权威物理大小（`Content-Length`）与版本元数据；若本地已存在完整文件（字节数与远程 100% 严格一致）则直接秒级复用；若本地文件字节数小于远程（历史断流残缺包），系统自动将其转换为 `.part` 临时文件并无缝发起断点续传补全剩余字节，彻底根除因残缺安装包导致的静默崩溃闪退；若本地文件大于远程或损坏则自动清理重下；
     - **PowerShell CLIXML 进度流泄露防御与安装器退出码全景诊断**：在底层执行命令时强制注入 `$ProgressPreference = 'SilentlyContinue'` 并深度过滤原生对象流碎片（`#< CLIXML`），确保控制台回显清晰无乱码；同时在静默安装执行完成后全景捕获进程物理退出码（Exit Code: 0, 3010, 1602, 1603, 1618 等）并透出明确的中文语义化诊断说明（如是否需重启生效、权限受限或已有其它安装进程占用），让安装结果 100% 透明可追溯；
     - **命令输出窗口按需点击折叠/展开与卸载后自动清理**：当且仅当某个依赖项存在命令输出窗口（`EnvironmentItemLogPanel`）时，其上方的依赖项行才激活点击折叠/展开功能（带折叠箭头与折叠态状态标识）；未执行任何命令输出的项无折叠功能与图标；在执行卸载时独立展示“正在卸载...”状态，且卸载成功后自动清空并移除命令输出窗口、同步取消折叠功能；
      - **对标 pip 的包收集与本地持久化缓存复用（`Using cached ...`）**：所有环境安装包统一接入对标 `pip` 标准依赖解析流水线（`Requirement Check -> Collecting -> Downloading -> Installing collected packages`），优先探测本地持久化目录 `~/.uiforge/downloads/`，若命中则直接显示 `Using cached ~/.uiforge/downloads/...` 秒级复用；下载完成后永久保留于该目录供随时离线复用与审计，杜绝反复重复下载；
      - **WinGet 优先策略、分阶段工作流、-DependencyPath 原子级挂载与自包含独立运行库提取**：在 Windows 下安装或卸载 Python 等依赖时，全面践行“WinGet 优先”策略（系统未安装时自动前置下载部署），并将全流程清晰划分为醒目的三阶段结构化工作流（【阶段 1/3】准备 WinGet 前置依赖环境 -> 【阶段 2/3】下载并部署 WinGet 核心程序 -> 【阶段 3/3】优先使用 WinGet 自动安装/卸载目标软件）；在解压安装前置运行库 appx（如 VCLibs、UI.Xaml、WinAppSDK）时，严格过滤排除 ARM/x86 架构包以精准匹配 x64 与 neutral 架构，实时逐项输出 `⚙️ [1/N] 正在注册前置运行库: xxx.appx ...` 及 `✅ 注册成功` 进度明细，彻底杜绝无声卡顿；在阶段 2 注册 WinGet 主安装包（msixbundle）时，脚本首部自动前置创建 `C:\Windows\AppReadiness` 临时工作目录并启动 `AppReadiness` 服务以彻底自愈消除 `0x80073CF9 (无法安装)`报错，且严格遵循微软官方规范携带 `-DependencyPath`（多用户预配携带 `-DependencyPackagePath`）将全部有效依赖包路径一次性原子注入，从底层消除 `0x80073CF3`（找不到 Microsoft.WindowsAppRuntime 框架）依赖断层错误；若系统账户受限（如内置 Administrator 账户），系统自动执行独立解压部署（升级为流式解压日志透出，包含多级容错主包匹配、依赖 DLL 提取计数与即时校验版本），并将 `winget.exe` 的父目录自动绑定为进程工作目录且动态注入进程级 `PATH` 环境变量前端，从底层彻底根除 Windows DLL 加载器因脱离目录无法加载同级伴生 DLL 导致的 `0xC0000135 (STATUS_DLL_NOT_FOUND)` 闪退崩溃，使免安装绿色 WinGet 具备 100% 自包含独立运行能力；
      - **安装与卸载全链路更改目的与模式切换强制用户交互确认门禁**：对标标准命令行终端，当安装或卸载过程中需要偏离原定操作、缺失前置包、WinGet 部署受阻、或 WinGet 卸载未能完全清除需要切换通道（由 WinGet 切换为 Python 官方安装程序或 Windows 注册表静默卸载通道）时，严禁代码擅自决定降级，必须强制暂停当前流程，并在命令输出窗口下方平滑唤起紧凑型 CLI 交互式请示卡片（显示具体的询问事项及高亮 `[Y] 同意并继续` / `[N] 拒绝` 按钮），挂起协程等待用户显式决策；仅当用户授权同意时才允许切换模式，若用户拒绝则立即终止本次操作；
      - **PowerShell 命令 UTF-16LE Base64 安全编码执行（`-EncodedCommand`）**：所有涉及 Windows 注册表读取、包安装、静默卸载的 PowerShell 脚本统一采用 `-EncodedCommand` 执行，彻底杜绝单双引号及特殊字符转义引发的脚本解析语法错误，并 100% 捕获真实错误输出；
     - **软件安装/卸载时自动检测并前置安装 WinGet**：在 Windows 下执行软件安装或卸载（如 Python）时，若检测到系统尚未安装 `winget`，直接在当前命令输出流中自动前置安装 `winget`（输出官方地址、执行 10 秒多源链接测速、显示实时下载速度、支持 `Add-AppxPackage` 与内置 Administrator 账户下独立解压部署兜底），安装完成后无缝继续执行目标软件的安装或卸载，并支持 `winget` 动态版本 ID 卸载与 Windows 注册表 `QuietUninstallString` 双通道静默卸载；
     - **动态寻址器（`PythonEnvResolver`）**：严格扫描 Windows / macOS / Linux 传统操作系统官方标准安装目录（如 Windows `%LOCALAPPDATA%\Programs\Python\Python3*`、`%ProgramFiles%\Python3*`，macOS `/opt/homebrew/bin/python3`、`/Library/Frameworks/Python.framework/Versions/*` 等）以及 `winget` 多路径（`PATH`、`WindowsApps` 别名、`%LOCALAPPDATA%\Programs\WinGet`、`Get-AppxPackage` 安装目录），突破 JVM 缓存旧 `PATH` 限制实现安装后免重启即时识别；
     - **桌面端程序全局管理员权限双轨机制 (Manifest + Self-Elevation) 与 PE 自动注入**：针对 Windows 环境下高级系统管理需求（WinGet 部署、系统运行库注册、`C:\Windows\AppReadiness` 调度与系统级 PATH 写入），系统提供方案 2（Native Application Manifest 内嵌 `requireAdministrator` 清单）与方案 3（程序入口 `main.kt` 原生特权自检与 PowerShell UAC `RunAs` 自动提权自举拉起）双轨保护；同时在 Gradle 打包生命周期（`desktopApp/build.gradle.kts`）挂接 `injectAdminManifest` 自动化后置任务（底层调用 Windows 原生 `Kernel32.dll` 的 `UpdateResourceW` 纯系统 API，解除只读锁并原子替换 `asInvoker` 为 `requireAdministrator` 清单），确保在执行 `:desktopApp:createDistributable` 等打包任务时，生成的 `UIForge.exe` 产物 100% 自动带上 Windows 系统管理员小蓝黄盾牌（UAC Shield），实现启动即享系统最高管理员特权并具备提权防环标记与拒绝降级保护。
     - **管理员权限动态配置开关与敏感操作按需提权交互门禁 (Dynamic Privilege Switch & On-Demand Elevation Gate)**：
       1. **设置内管理员动态开关（默认开启）**：在系统常规设置中提供「以管理员身份启动应用」全局配置开关，出厂默认保持开启状态（`RUN_AS_ADMIN="true"`，保障小白用户开箱即用）；用户若希望低权限日常使用，可手动关闭该开关，启动时系统自动跳过提权直接以普通受限权限运行；切换后若权限模式发生变更，提供重启确认弹窗（“立即重启” / “稍后重启”）；
       2. **高权限敏感操作按需提权交互门禁**：当程序在普通受限权限下运行时，若在“运行环境检测”中执行涉及写系统目录或注册表的底层操作（安装 Python、前置部署 WinGet、注册 AppX 依赖包、执行系统级静默卸载等），流程自动前置检查 `SystemElevationHelper.isAdministrator()`。若当前未具备管理员特权，流程强制暂停并在命令流下方平滑弹出 CLI `[Y/n]` 交互卡片（`env_elevation_required_prompt`），提示用户提升权限；用户点击 `[Y]` 调起 Windows 原生 UAC 提权并以管理员身份重新拉起桌面客户端继续执行，用户点击 `[N]` 则友好终止操作并输出温馨提示，杜绝权限拒绝报错。
5. **快捷键一览与自定义 (Keybindings)**：
   - 集中呈现并支持自定义全系统 4 大分组共 19 项全局快捷键：
     1. **历史记录 (2项)**：撤销 (`Ctrl+Z`)、重做 (`Ctrl+Y`)；
     2. **工程与文件 (1项)**：保存项目 (`Ctrl+S`)；
     3. **编辑与图层 (8项)**：复制图层 (`Ctrl+C`)、粘贴图层 (`Ctrl+V`)、剪切图层 (`Ctrl+X`)、克隆图层 (`Ctrl+D`)、全选图层 (`Ctrl+A`)、重命名图层 (`F2`)、删除图层 (`Delete`)、切换变换手柄 (`T`)；
     4. **8 向微调 (8项)**：上/下/左/右单像素微调（`Up` / `Down` / `Left` / `Right`）与 10 像素快速微调（`Shift+Up` / `Shift+Down` / `Shift+Left` / `Shift+Right`）；
   - 支持按键冲突即时高亮提示、键位去重仲裁与一键恢复默认。
6. **关于软件 (About)**：
   - 显示当前桌面客户端版本号（如 v1.0.7）、在线检查更新入口、版权信息与开源协议；
   - **开发模式环境感知与更新免除机制 (Development Mode & Update Exemption)**：
     - **跨平台智能判定**：通过 `Platform.isDevMode` 自动识别当前运行态（检测 IDE 运行时探针、Gradle `build/classes`、热重载代理或 `app.dev=true` 环境变量）；仅打包发布的 Native 安装包（具备 `jpackage.app-path`）确认为生产发布环境；
     - **启动自检秒级免除**：在开发模式下，应用启动生命周期（`App.kt`）自动跳过 GitHub Releases API 更新探测，杜绝非鉴权 IP 频率超限（HTTP 403 Rate Limit）与冗余网络请求；
     - **UI 自适应 DEV 标识**：在“关于”界面中，开发模式下版本号旁点缀醒目的「开发模式 (DEV)」胶囊药丸徽章，更新区域自适应展示开发态免检卡片，并提供「强制检查更新」备用通道供开发者定向测试接口；
   - **首次启动引导重开入口**：在“关于”界面提供「重新运行首次启动引导」按钮，点击后关闭设置弹窗并重新拉起 `OnboardingWizardDialog` 供随时重新配置。

### 5. 首次启动引导向导 (`OnboardingWizardDialog`)
针对全新安装用户提供 ≤60 秒的 4 步非阻塞式初始化向导（占主窗体 62%×78% 居中卡片弹窗，支持随时跳过、老用户无感静默迁移）：
1. **触发与老用户静默迁移 (`AppViewModel.reloadEffectiveSettings`)**：
   - 使用 `ONBOARDING_COMPLETED` 持久化标记；若未记录且检测到本地已配置 `GEMINI_API_KEY` 或已有本地工程（老用户升级），自动静默补写 `ONBOARDING_COMPLETED="true"` 不打扰；仅当全新无历史数据时自动弹出引导向导；
2. **4 步引导闭环 (`ui/dialog/onboarding/`)**：
   - **Step 1 欢迎与外观 (`OnboardingWelcomeStep`)**：语言偏好（跟随系统/中文/English）与布局模式（自动探测/移动端/PC端）采用自适应平铺选项卡 (`OnboardingSegmentedTabs`) 一键直选；外观主题采用三态模拟窗口图案预览卡片 (`OnboardingThemePreviewCards`) 直观切换；
   - **Step 2 工程目录 (`OnboardingWorkspaceStep`)**：选择或保持默认本地工程存储根目录（Web 端自动跳过此步）；
   - **Step 3 AI 与环境 (`OnboardingAiEnvStep`)**：支持环境变量自动识别（`GEMINI_API_KEY` 自动回填徽章及输入框加密掩码占位符提示）、API Key 与通信协议配置，以及 Python / Rembg 抠图依赖实时检测与非阻塞后台一键安装；
   - **Step 4 就绪起航 (`OnboardingReadyStep`)**：汇总 4 项配置就绪状态，提供「进入工程大厅」与「创建第一个项目」直达 `AppScreen.GAME_PROJECT_MANAGER`。

### 6. 项目归档导出与导入体系 (`ProjectArchiveService`)
支持将 UI Studio 工程完整打包为标准 `.zip` 归档包用于跨设备分享（零新增第三方依赖，基于 JDK `java.util.zip` 实现）：
1. **多入口触达**：
   - 工程大厅顶栏：`导入工程`（支持 `.zip` 与 `.uiforge` 扩展名）；
   - 工程大厅 `ModuleCard` 右下角：`导出工程`（`ProjectExportDialog`）；
   - UI Studio 顶栏 `run_preview` 分裂菜单：`导出工程包 (.zip)`（若存在未保存改动，先弹出脏数据拦截确认框提示保存后再导出）。
2. **归档包结构与过滤规则 (`ProjectArchiveFilter`)**：
   - **包清单**：根目录附带 `uiforge_package_manifest.json`（格式版本、应用版本、工程名、页面/素材计数、是否包含 AI 会话、导出时间戳与原始总字节数）；
   - **默认包含**：`template.json`（导出时自动清空本机绝对路径 `projectDir` / `gameProjectPath`）、`pages/**`、`asset_library.json`、`assets/image/**`、`assets/{hash}/**`、`reference_docs.json`、`detected_coords.json`；
   - **可选包含（默认不勾选）**：`sessions/**`、`chat_attachments/**`；
   - **强制排除与兜底排除目录**：`.recycle_bin/`、`.turn_trash/`、`assets/import/`、`workspace_layout.json`、`viewport_cache.json`、`config.conf`、`agent_pref.json`、`agent_config.json`、`pending_ai_turn.json`、`import_draft.json`、`uiforge_package_manifest.json`；新增构建与环境兜底排除目录：`node_modules/`、`.git/`、`.idea/`、`.gradle/`、`dist/`、`build/`、`out/` 以及 `template.json` 中位于工程内部的子目录 `gameProjectPath`（如 `*_Runtime/`）；
   - **多层级作用域忽略规则**：自动识别并按目录层级作用域执行 `.gitignore`、`.ignore`、`.uiforgeignore` 忽略规则（复用 `GitIgnoreMatcher`，命中目录且无反选覆盖时直接 `SKIP_SUBTREE` 剪枝）。
3. **多线程并行扫描与打包流水线（JVM 桌面端）**：
   - **单次 Syscall 扫描与防软链接穿透**：JVM 端改用 `Files.walkFileTree`（默认不跟随符号链接/Junction）配合 `BasicFileAttributes` 单次 syscall 完成属性与体积统计，从底层避免 pnpm `node_modules` 等软链接穿透导致的体积虚增与无限递归；
   - **并行扫描整理 + 目录剪枝**：`shouldSkipDirectory` 配合 `SKIP_SUBTREE` 在进入排除目录前直接剪枝；`scanDirectoryParallel` 按顶层目录（子目录数 `≥ 4` 的大节点自动二级拆分）分发至 `Dispatchers.IO` 并发统计，并发度 `availableProcessors().coerceIn(2, 8)`，各协程局部无锁累积汇总；
   - **树形查看与三态勾选排除**：导出弹窗（`ProjectExportDialog`）支持树形查看视图（`pages/`）与素材（`assets/`）、三态勾选排除指定文件或目录（透传 `excludedPaths` 至导出流水线与 `manifest.json` 统计），并支持一键全部折叠/展开；
   - **纯流式多线程预处理流水线**：使用有界 `Channel`（容量 `parallelism * 2`）与 `Semaphore(parallelism)` 并发执行 `template.json` 脱敏清洗与已压缩二进制格式（`.png` / `.jpg` / `.jpeg` / `.webp` / `.gif` / `.mp4` / `.mp3` / `.ogg` / `.zip` / `.gz` / `.7z` / `.woff2` / `.pdf` 等）的 `64 KB` 流式 `CRC32` 计算（零业务文件整块读入内存）；写盘时统一采用 `64 KB` 缓冲区边读边写直入 `ZipOutputStream`，已压缩格式使用 `ZipEntry.STORED` 跳过二次 `DEFLATED` 压缩；
   - **进度节流与原子落盘**：`onProgress` 按 `80ms` 节流（首尾强制触发），避免 UI 刷屏；导出临时文件 `.tmp` 落盘后优先 `ATOMIC_MOVE` 原子替换（跨文件系统不支持时回退 `REPLACE_EXISTING`）。
4. **导入多线程纯流式解压、安全防御与冲突策略**：
   - **预检明细与按需排除解压**：`ProjectArchiveInspectResult.fileEntries` 在导入预检阶段精准返回压缩包内文件明细（含相对路径、解压体积与压缩体积）；`ProjectArchiveService.importProject` 支持 `excludedPaths` 集合，按需跳过指定文件解压并自动剪枝空目录；
   - **树形三态选择与弹窗交互升级**：`ProjectImportDialog` 升级为 `dialogMediumWidth`，优化摘要卡片与表单排版（「默认」徽标外置、「浏览」按钮行对齐），复用 `ProjectExportTreeSection` 提供与导出一致的树形三态选择（支持视图/素材层级勾选与一键折叠/展开）及可选 AI 对话历史开关，顶部统计随勾选状态实时动态更新；
   - **无硬性条数/大小限制 & 全量原样解压**：移除历史 `20,000` 条与 `2 GB` 硬拦截，不忽略任何文件，单纯将压缩包内未排除的全部文件夹与文件原样解压至目标目录（仅保留严格的 Zip Slip 路径穿越安全校验，兼容单层顶级包裹目录 `entryPrefix`）；
   - **真多线程 + 纯 64KB 流式直落磁盘**：先顺序创建显式目录条目，再按 CPU 核心数并发（`availableProcessors().coerceIn(2, 8)`）调用线程安全的 `ZipFile.getInputStream(entry)`，每个工作线程独立 `64 KB` 缓冲边读边写直落磁盘（零整文件驻留内存）；通过 `AtomicInteger` / `AtomicLong` 按 `80ms` 节流实时上报字节级进度（导入弹窗按字节比例驱动进度条并显示百分比与 `已解压 / 总体积`）；
   - 先解压至临时目录校验通过后再原子替换目标目录，支持同名冲突策略：`KEEP_BOTH`（默认自动重命名）/ `OVERWRITE` / `CANCEL`。
5. **跨平台现状**：桌面端（JVM）完整实现；Android / iOS / JS 端已提供 `expect/actual` 桩（待适配 / 未验证）。

---

## 三、 跨模块联动关系

```
┌─────────────────┐      路由跳转      ┌─────────────────────────────┐
│                 ├──────────────────►│ [UI Studio 独立切片排版工作台](03_ui_studio_workbench_and_layout.md)  │
│                 │      唤起向导      ├─────────────────────────────┤
│                 ├──────────────────►│ [游戏工程创建向导](07_game_project_pipeline_and_export.md)   │
│ 工程大厅         │      数据读写      ├─────────────────────────────┤
│ (HomeScreen)    ├──────────────────►│ [云端资产管理中心](05_asset_library_and_disk_sync.md)        │
│                 │      配置感知      ├─────────────────────────────┤
│                 ├──────────────────►│ [AppSettingsDialog 设置中心](08_design_system_and_ui_components.md)     │
│                 │      状态联动      ├─────────────────────────────┤
│                 ├──────────────────►│ [底部 MCP 与三网协同状态栏](09_mcp_debugging_and_hot_reload.md)      │
└─────────────────┘                   └─────────────────────────────┘
```

---

## 四、 行业业务规则与安全红线

1. **【零数据丢失红线】**：导入同名工程未获用户明确二次裁决前，严禁任何形式的自动静默覆盖写入；
2. **【唯一主键与路径规范】**：工程名在磁盘作为目录名，严格限制非法字符（如 `\ / : * ? " < > |`），新建与重命名时前端即时校验阻断；
3. **【空工程冷启动自愈】**：首次启动或工作目录为空时，大厅提供高品质“空状态”引导卡片，引导用户一键新建或导入示例工程，杜绝白屏与茫然感；
4. **【真实鼠标自动化接管安全红线】**：凡在大厅中执行真实鼠标手势测试或点击模拟时，必须强制弹出置顶弹窗并执行 3 秒倒计时，操作结束后立即告知并在 3 秒后自动关闭。

---

## 🔗 快速穿梭导航

- 🏠 **[返回功能说明总入口 (README.md)](README.md)**
- ◀ 上一篇：**[00_系统架构与功能图谱总览](00_architecture_overview.md)**
- ▶ 下一篇：**[02_外部文件只读隔离沙盒预览系统](02_external_sandbox_preview.md)**
- 📚 关联业务分册：
  - [05_素材资产管理与磁盘物理双向同步系统](05_asset_library_and_disk_sync.md)
  - [07_游戏工程管线与转译导出系统](07_game_project_pipeline_and_export.md)
  - [08_全局设计系统与通用基础组件规范](08_design_system_and_ui_components.md)
  - [09_三网协同调试与MCP服务中枢](09_mcp_debugging_and_hot_reload.md)
