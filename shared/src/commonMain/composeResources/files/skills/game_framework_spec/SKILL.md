---
id: game_framework_spec
name: 宿主游戏框架开发、交互与构建规范 (gameLib / tsCore / common)
description: 基于 tsCore + gameLib + common（及装饰器架构 @AppMain/@Component/@Resource + UIFactory）的完整游戏代码研发主规范。定义框架分层、API 复用、交互状态机、网络与数据、内置模板复用、构建与浏览器运行态验收契约；与依赖库自带的 UIFactory_AI_UI_Creation_Guide.md 正交互补。
triggers:
  - 游戏框架
  - 完整游戏框架
  - gameLib
  - tsCore
  - UIFactory
  - 纯代码UI
  - 生成UI代码
  - SlotScene
  - SlotGameView
  - SlotScrollModel
  - PlayExecView
  - PlayConfigView
  - BaseStarter
  - GameServlet
  - ActionLib
  - builtin_ui
  - 默认UI模板
  - 接入交互
  - 绑定交互
  - 补全逻辑
  - 状态机
  - 通信协议
  - 接口对接
  - Mock数据
  - 导出游戏
  - 编译游戏
  - 打包上线
  - 发布上线
  - 编译报错
  - 运行日志
  - 复用框架
  - 继承扩展
  - 游戏骨架
---

# 宿主游戏框架开发、交互与构建规范

## 1. 核心定位与职责边界 (Scope & Responsibilities)

- **适用范围**：在宿主游戏框架（`tsCore` + `gameLib` + `common` 及装饰器体系）内完成游戏逻辑架构设计、API 复用、交互状态机绑定、网络与数据层实现、内置模板复用、构建打包与浏览器运行态验收。
- **职责分工**：
  - **UI 布局与基础装饰器语法**由依赖库自带权威文档 `UIFactory_AI_UI_Creation_Guide.md` 及同级 `uifactory-layout.schema.json` 承载（本规范与其正交互补，仅做引用不重复声明）；
  - **业务框架与工程交付**由本规范承载，聚焦生命周期时序、真实 API 契约、状态机、结算通道、网络层与运行态验收闭环。

---

## 2. 权威参考与确定性输入契约 (Contract & Invariants)

### 2.1 权威依赖文档读取优先级
开展 UI、装饰器或布局相关编码前，按以下优先级定位权威文档：
1. **本地依赖库（优先）**：
   - `node_modules/@boge-mvp/game-lib/docs/UIFactory_AI_UI_Creation_Guide.md`（或别名 `node_modules/game-lib/docs/UIFactory_AI_UI_Creation_Guide.md`）
   - JSON 布局字段唯一事实源：同级 `uifactory-layout.schema.json`
2. **远程兜底（本地缺失时）**：
   - `https://raw.githubusercontent.com/boge-mvp/TypeScriptLib/refs/heads/master/AIGuideKit/UIFactory_AI_UI_Creation_Guide.md`

> **外部参考缺省自主推断契约**：上述外部参考资料仅在实际存在且可读时作为增强约束加载；当本地与远程文档均不可达时，直接依据目标工程 `*.d.ts` 类型声明、既有源码模式与通用 TypeScript 架构常识自主推断并推进闭环。

### 2.2 唯一事实源原则 (Single Source of Truth)
- 方法签名、参数类型、事件常量与数据结构字段均以目标工程 `*.d.ts` 声明及既有源码实现为唯一事实源；
- 代码采用显式强类型声明与清晰的异常传播路径，通过真实编译与运行态验证确认契约一致性。

### 2.3 渐进式披露路由表 (按需单篇加载)
依据当前子任务从下表选取对应 **1 篇**参考文档，按需读取对应路径 `references/...`：

| 当前子任务 | 目标参考文档 |
| :--- | :--- |
| 搭建骨架、识别架构世代、选择 Scene/View 基类、装饰器生命周期时序 | `references/01_architecture_and_bootstrap.md` |
| 查询 `gameLib` / `tsCore` / `common` API、`ActionLib` 调用方式与非侵入扩展模式 | `references/02_framework_api_reuse.md` |
| 交互状态机、防重入锁、Slot 滚动模型、`TopView` 结算通道、`FxAni`、游客态与优惠券 | `references/03_slot_and_gameplay_contracts.md` |
| `GameServlet` 调用、`WaitResult`、HTTP/Socket 通道、盘面映射与 `MockAdapter` | `references/04_network_and_data.md` |
| 盘点内置模板 `builtin_ui`（`common` / `gameCommon` / `init`）已包含页面与复用策略 | `references/05_builtin_ui_reuse_list.md` |
| UI 静态导出、增量/全量编译自愈与浏览器运行态验收交付门禁 | `references/06_build_and_verify.md` |

---

## 3. 标准工作流 (Lifecycle & Workflow Pipeline)

1. **Phase 1 — 工程探测与世代识别**：
   - 核查权威文档可读性，识别工程入口世代（装饰器架构 `@AppMain` / `@Component` / `@Resource` + `UIFactory` 或存量 `App.initClass` + `.fui`）；
   - 遍历目标工程目录，盘点 `game/src/`、`common/`、`Urls`、`TopView`、`BottomView`、`FxAni`、`export_manifest.json`、`forge-game.json` 与 `builtin_ui` 包。
2. **Phase 2 — 三级复用决策与架构落地**：
   - 按顺序执行：**① 直接复用既有组件与工具 → ② 在当前游戏模块内通过 `extends` + `override` 或 `Object.defineProperty` 非侵入扩展 → ③ 仅当无对应能力时在当前游戏目录新建实现**。
   - 涉及内置模板已覆盖的界面时，直接引用既有包与页面，视觉差异通过资源覆盖或子组件扩展实现。
3. **Phase 3 — 强类型实现与单一结算通道**：
   - 按 `references/02`~`04` 实现视图绑定、状态机、网络层与结算联动；依赖运行态上下文的子视图声明 `@Component({ autoInit: false })`，待宿主完成上下文注入后再挂载。
4. **Phase 4 — 构建自愈与运行态实机验收**：
   - 按 `references/06_build_and_verify.md` 执行导出、编译（受控自愈 `<= 3` 轮）并在浏览器中携带工程约定的入口参数完成运行态验证与交付报告。

---

## 4. 架构物理红线 (Physical Invariants)

1. **框架、依赖与构建产物只读边界**：仅在当前游戏业务源码目录内实施修改；`gameLib`、`tsCore`、`node_modules/`、`libs/`、`*.d.ts`、`package.json`、锁文件及编译产物目录（`build/`、`dist/`、`out/`、`*.min.js`）保持只读。
2. **单一数值结算源**：玩家余额与金币飞入表现统一经由 `TopView` / `ActionLib` 结算通道驱动，业务层以服务器返回数据为唯一数值源，不直接覆写 `Player.inst.money`。
3. **凭据与发布安全**：源码、配置与日志中不写入真实 API Key、私钥或用户凭据；涉及覆盖未提交重大源码、切换生产环境配置或执行公网部署前须获用户显式授权。
