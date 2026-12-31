---
id: autonomous_game_pipeline
name: 全自动一条龙游戏交付管线 (Autopilot Game Pipeline)
description: 行业标准 8 阶段 Agentic Pipeline 顶层编排技能。当用户投递参考图、效果图或已切好的资源包并希望完成完整游戏时，主动推荐一键启动 Autopilot 模式；获一次授权后全程零人工干预自动完成“资源入库/切片 → UI 拼装与视觉自审 → 游戏工程初始化/绑定 → 静态导出 → 交互与通信编码 → 编译自愈（≤3轮） → 本地预览与发布门禁报告”。
triggers:
  - 一条龙
  - 全自动
  - 自动做完游戏
  - 完整游戏
  - 从图到游戏
  - 效果图转游戏
  - 零人工干预
  - 发布完整游戏
  - autopilot
  - full game pipeline
  - end to end game
---

# 全自动一条龙游戏交付管线 (Autopilot Game Pipeline)

## 1. 核心定位与行业标准模式

本技能是 UIForge 的 **顶层总编排元技能（Orchestrator Skill）**，遵循业界主流 `Detect → One-Click Authorize → Autopilot Execute → Self-Heal → Verify → Release` 状态机规范，负责把以下正交能力串联为端到端闭环：
- **品类视觉技能**（如 `slot_game_ui_spec`、`reference_ui_reconstruction`、`transparent_image_generation`）
- **宿主框架与全链路研发主规范**：`game_framework_spec`（覆盖架构、API 复用、交互状态机、网络与数据、内置模板复用、构建与浏览器实机验收；按需只读对应 `references/`，且优先读取依赖库自带 `node_modules/game-lib/docs/UIFactory_AI_UI_Creation_Guide.md`）
- **通用 TypeScript 规范**：`typescript_code_spec`

---

## 2. 主动推荐与「一次启动后全程零干预」授权契约

1. **主动推荐时机**：
   - 当用户投递参考图 / 完整效果图 / 已切割素材包，或表达“帮我拼完并做个完整游戏 / 直接能跑能上线 / 一条龙实现”时，**必须主动向用户推荐本管线**。
2. **一次启动授权（One-Click Autopilot）**：
   - 使用 `ask_user_question` 仅发起 **1 次**简洁的启动确认，清晰列出将自动执行的 P1~P8 阶段、目标画布与外部游戏工程目录（若尚未绑定目录，则一并询问一次外部路径）；
   - 用户选择「同意启动一键全自动（Autopilot）」后，**本轮流水线 P1~P8 全程零干预直通执行**，期间豁免：
     - `save_image_to_asset_library` 前的二次确认弹窗；
     - `edit_view_layout` 装配/拆页前的二次确认弹窗；
     - 初始化游戏工程、写入业务代码、触发导出与编译的逐项确认弹窗。
3. **仅允许中止/询问的 3 个硬边界**：
   - 缺失合法外部游戏工程目录（严禁写入 `~/.uiforge/` 私有缓存目录）；
   - 同一编译/运行时阻塞问题连续自愈 **超过 3 轮**（物理熔断）；
   - 发现拟覆盖用户已有未提交重大业务源码或涉及真实生产服密钥/公网部署。

---

## 3. 确定性 8 阶段流水线 (P1 ~ P8)

启动后依次推进，并在关键节点简短同步进度（不弹窗阻塞）：

### P1 — `INTAKE_AND_INSPECT`（输入感知与智能分流）
- 调用 `list_assets` / `get_assets` / `get_template` 盘点当前 UI 工程与素材库现状；
- 自动判定输入形态并分流：
  - **路径 A（单张整图/参考效果图）**：进入 P2 执行切片/去背/补画独立组件素材；
  - **路径 B（已切割好的资源包 + 完整效果图）**：保留全部既有切片素材并对照效果图记录布局拓扑与层级关系，跳过重复生图。

### P2 — `ASSET_PIPELINE`（资产加工与原子入库）
- 整图场景调用 `generate_image`（`editMode = "SPLIT_CUT"` 或 `isPng = true`）或 `import_asset_sheet_pipeline` 完成切片去背；
- 统一规范纯英文小写下划线命名并调用 `save_image_to_asset_library` 落盘获取真实 SHA-256 `assetHash`。

### P3 — `UI_ASSEMBLY_AND_VERIFY`（自动拼装与视觉自审闭环）
- 按需叠加品类规范（如 `slot_game_ui_spec` / `reference_ui_reconstruction`）；若工程已引入 `common`/`gameCommon`/`init` 默认模板，先查 `game_framework_spec`（`references/05_builtin_ui_reuse_list.md`）直接复用既有页面；
- 使用 `edit_view_layout` 完成拆页（纯英文 `viewName`）、`COMPONENT` 外连引用（`targetPageId` 且 `children` 为空）、`LIST`/`BUTTON`/`TEXT` 等 20 类基础组件装配与根级 `controllers`/`transitions` 声明；
- 紧跟 `save_project` 原子落盘；
- 调用 `diagnose_view_data` 确认 `isHealthy == true`（0 错误），并调用 `compose_page_screenshot` 获取离屏视觉截图与参考效果图自审比对，若存在明显错位/遮挡立即执行 `PATCH` + `save_project` 修正。

### P4 — `GAME_BOOTSTRAP`（游戏工程自动探测、绑定与激活）
- 通过 `discover_tools(category = "template")` 激活 `init_or_bind_game_project`；
- 自动探测目标外部游戏工程目录：
  - 已激活 → 直接复用；
  - 已有完整/半成品源码 → 无损绑定（保护现有代码）；
  - 空白未激活目录 → 自动执行脚手架初始化、依赖安装与首次构建；
- 成功后自动回写活跃 UI 工程的 `gameProjectPath` 并持久化。

### P5 — `UI_STATIC_EXPORT`（纯静态 UI 资源导出）
- 调用 `export_ui_to_game_project` 将最新视图、切片图集与 `export_manifest.json` 导出至目标游戏工程（不篡改业务源码）。

### P6 — `CODE_GEN_AND_BINDING`（交互逻辑、通信与 Mock 数据编写）
- 按 `game_framework_spec`（`references/01`~`04`）与 `typescript_code_spec` 推进（涉及 UIFactory/装饰器先读 `node_modules/game-lib/docs/UIFactory_AI_UI_Creation_Guide.md`）：
  - 调用 `list_game_project_files` 与 `read_game_project_file` 盘点真实视图入口与导出清单；
  - 通过 `write_game_project_file(mode = "edit" / "write")` 补全：
    - 节点事件监听、状态机、防连点锁、异步表现队列与异常复位（`resetUI()`）；
    - `Transport / Codec / Endpoint / SessionState / MockAdapter` 五件套（默认挂载可零后端跑通全部核心流程的 `MockAdapter`，凭据经由安全配置注入）。

### P7 — `BUILD_AND_SELF_HEAL`（增量编译与分级日志自愈 ≤3 轮）
- 调用 `build_game_project` 执行编译打包；
- 若失败，调用 `get_game_runtime_logs(level = "ERROR", source = "BUILD")` 读取精确报错行号，结合 `read_game_project_file` 与 `write_game_project_file(mode = "edit")` 修复后重编；
- **严格限制最多重试 3 轮**；超过 3 轮立即停止改码，汇总根因分析与 2–3 个备选方案交由用户裁决。

### P8 — `PREVIEW_AND_RELEASE`（本地预览验证与上线门禁报告）
- 调用 `get_runtime_status` 获取宿主内置 `LocalPreviewServer` 的 `previewUrl` 及 `embeddedBrowser` 状态对象；
- 遵循三态运行规则：
  1. 若 `embeddedBrowser.kernelReady == false`，系统不会提供 `browser_*` 工具；此时直接复用 `previewUrl` 完成自动化验证；
  2. 若 `browser_*` 工具可用且 `hasActiveBrowser == false`（即使当前用户预览模式为 `EXTERNAL`），先调用 `browser_status`，再调用 `browser_tab_control(action = "open_preview", url = <previewUrl>)` 或 `browser_navigate(action = "goto", url = <previewUrl>)` 按需拉起独立内置预览窗口（不改动用户偏好）；
  3. 随后通过 `browser_get_console` / `browser_get_network` / `browser_screenshot` 及 `get_game_runtime_logs` 核验无阻塞级运行时异常；
- 按 `game_framework_spec`（`references/06_build_and_verify.md`）核验浏览器实机验收与上线门禁清单，输出结构化交付报告：
  1. 已建/已改 UI 视图清单与视觉自审结论；
  2. 目标游戏工程目录、新增/修改源码文件清单；
  3. 编译结果与日志健康度；
  4. **可立即打开体验的本地预览 URL**；
  5. 上线前待办项（例如将 `MockAdapter` 切换为真实生产服端点）。

---

## 4. 安全与架构物理红线

- 严禁把游戏工程创建或写入 `~/.uiforge/` 私有缓存目录；
- 禁止直接修改编译产物（`build/`、`dist/`、`out/`、`*.min.js`、`*.min.css`、`*.js.map`、`*.css.map`）及依赖库/依赖清单（`libs/`、`vendor/`、`bower_components/`、`*.d.ts`、`package.json` 与锁文件）；如需更新编译产物须修改源码后调用 `export_ui_to_game_project` 或 `build_game_project`；
- 严禁在源码、配置或日志中写入真实 API Key、私钥或个人凭据；
- 严禁未经额外授权直接向外部公网生产服务器执行上传或部署（P8 交付物为本地完整可发布构建产物与预览地址）；
- 若拿不到视觉截图证据，不得宣称“已高度还原”。
