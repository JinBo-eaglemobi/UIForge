---
id: game_interaction_binding
name: 游戏交互绑定与状态机规范 (Cross-Genre)
description: 跨品类通用（Slot、棋牌、RPG、休闲、活动弹窗等）的“将静态导出 UI 契约节点接入事件监听、状态机、防连点锁、表现队列、多语言与音效钩子”标准工程规范。
triggers:
  - 接入交互
  - 绑定交互
  - 补全逻辑
  - 状态机
  - 按钮事件
  - 交互功能
  - 逻辑绑定
  - game interaction
  - bind ui logic
  - state machine
---

# 游戏交互绑定与状态机规范 (Cross-Genre)

## 1. 核心定位与职责边界 (Scope & Responsibilities)

本规范专职于 **跨品类游戏工程中“静态导出 UI → 可交互运行逻辑”的完整接入与补全**。

- **职责范围**：节点契约发现、事件监听挂载、状态机与防连点锁、异步表现队列（动效/结算/弹窗）、多语言与音效钩子、异常恢复与视图重置。
- **职责外边界**：不负责 UI 画布排版（由 `slot_game_ui_spec` 等品类技能承载）、不定义网络传输协议细节（由 `game_network_and_data` 承载）、不直接修改 `GameUiExportService` 静态导出产物。

---

## 2. 输入输出与确定性契约 (Contract & Invariants)

1. **只读契约先行**：接入前先通过 `list_game_project_files` 与 `read_game_project_file` 盘点目标工程入口（如 `Main.ts`、视图类、`export_manifest.json` / `forge-game.json`），严格依据真实节点名、控制器名与动效名绑定，禁止臆造节点 ID。
2. **单一状态源与防重入锁**：
   - 每个主交互流程必须显式建模状态枚举（如 `IDLE` → `PENDING_REQUEST` → `ANIMATING` → `SETTLING` → `ERROR_RECOVERY`）；
   - 高频触发按钮（开始、提交、下注、购买、领取）强制加防连点锁与禁用态联动，请求异常或动画中断时必须走统一 `finally` 复位，杜绝界面永久锁死。
3. **表现层与数据层解耦**：
   - UI 视图仅负责渲染状态、播动效与派发用户意图回调；
   - 业务规则判定、余额/库存校验与结算数据统一从逻辑控制器或 `game_network_and_data` 定义的服务层获取。
4. **生命周期对称清理**：
   - 每次在 `onConstruct` / `onShow` 注册的事件监听、定时器、Tween 或列表回调，必须在 `onHide` / `dispose` 对称注销，防止重复触发与内存泄漏。
5. **品类与框架技能叠加机制**：
   - 当会话同时激活特定品类技能（如 `slot_game_ui_spec`）时，自动将该品类的契约节点（如 `spinBtn`、`autoSpinBtn`、`StakeView`、`activityBtn`、`SlotItem`、`JackpotView`、`CouponWindow` 等）映射为本规范的状态机与事件绑定；
   - 检测到工程基于 `tsCore` / `gameLib` / `common` 时，按需叠加读取 `game_framework_spec` 对应 `references/`，优先复用框架既有基类与事件总线，禁止直接修改框架源码。

---

## 3. 标准接入流水线 (Workflow Pipeline)

1. **Phase 1 — 盘点工程结构与导出清单**：
   - 调用 `list_game_project_files` 确认源码目录（`game/src` 或 `src`）及现有视图基类（如 `tsCore.View` / `tsCore.EView` / `gameLib.BaseView`）。
   - 读取 `export_manifest.json`（若存在）及目标视图源码，列出全部可交互节点、控制器（`c1/c2/...`）、动效（`t0/t1/...`）和列表项模板。
2. **Phase 2 — 补全视图绑定与控件初始化**：
   - 为每个交互节点补全空值安全的引用捕获、初始态设置、文案多语言键与音效钩子；
   - 为列表控件配置渲染器、点击回调与空状态控制器切换；
   - 为步进器/开关/输入框补全上下界禁用与值变更联动。
3. **Phase 3 — 接入状态机与异步表现队列**：
   - 实现状态切换守卫（非法状态迁移安全忽略并记 WARN 日志）；
   - 将网络返回后的表现步骤编排为可取消/可急停的异步队列（支持快速跳过或中断收尾）。
4. **Phase 4 — 异常兜底与边界复位**：
   - 处理超时、取消、余额/资源不足、窗口关闭与切后台恢复，确保 `resetUI()` 能将界面完全恢复至干净的 `IDLE` 态。
5. **Phase 5 — 增量写回与校验交接**：
   - 优先使用 `write_game_project_file(mode = "edit")` 做局部精确改动，保留工程既有代码风格，并配合 `typescript_code_spec` 保持 TS 源码规范；
   - 完成后交由 `game_build_and_release` 执行编译验证与日志核查。

---

## 4. 架构物理红线 (Physical Invariants)

- 未经用户显式授权，不得删除或整体覆写工程中既有业务模块；优先局部增量编辑。
- 不得把调试捷径（跳过校验、强制中奖、无限余额等）直接写入正式交互分支而不加环境隔离开关。
