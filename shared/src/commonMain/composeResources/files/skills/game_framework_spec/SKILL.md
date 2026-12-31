---
id: game_framework_spec
name: 宿主游戏框架架构与复用规范 (gameLib / tsCore / common)
description: 面向基于 tsCore + gameLib + common（以及新代 @AppMain/@Component/@Resource + UIFactory）构建的完整游戏开发规范。采用渐进式披露按需加载：先读本路由入口，再按当前子任务只读取对应的 references/*.md。
triggers:
  - 游戏框架
  - 完整游戏框架
  - gameLib
  - tsCore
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
  - 复用框架
  - 继承扩展
  - 游戏骨架
---

# 宿主游戏框架架构与复用规范

## 1. 核心定位与使用方式（渐进式披露）

本技能提供 **`tsCore` + `gameLib` + `common`** 宿主游戏框架的架构契约与复用指南。
**禁止一次读取全部参考文档**：先根据当前子任务在下表定位 **1 篇**对应文档，再调用：
`read_skill_spec(skillId = "game_framework_spec", resourcePath = "references/...")`

| 当前子任务 | 按需读取的目标文档 |
| :--- | :--- |
| 搭新游戏骨架、判断新代/老代模式、选择 Scene/View 基类 | `references/01_architecture_and_bootstrap.md` |
| 查询 `gameLib` / `tsCore` / `common` 高频 API、`ActionLib` 事件、做继承或属性扩展 | `references/02_framework_api_reuse.md` |
| 接入 Slot 结算、`TopView` 收金币、`BottomView`/`PlayConfigView`/`PlayExecView`、`FxAni`、优惠券、游客试玩、HTTP/Socket | `references/03_slot_and_gameplay_contracts.md` |
| 引入默认模板后核查哪些页面/组件已内置（防止重复创建 UI） | `references/04_builtin_ui_reuse_list.md` |

---

## 2. 开工前 3 步快速探测

1. **看工程世代**：检查入口是否使用 `@AppMain` / `@Component` / `@Resource` / `UIFactory`（新代）还是 `App.initClass` + `addProxy`/`addView` + `.fui`（存量老代）。
2. **查既有基础设施**：用 `list_game_project_files` 确认 `common/`、`gameLib`、`tsCore` 声明及已存在的 `Urls`、`TopView`、`BottomView`、`FxAni`、`builtin_ui` 包。
3. **按需加载 reference**：只读与当前任务直接相关的 1 篇 reference，不要把无关模块塞进上下文。

---

## 3. 全局三条物理红线

1. **禁止直接修改框架源码与共享公共组件**：
   - 严禁直接修改 `gameLib`、`tsCore`、`libs/`、`*.d.ts`、`package.json` 或共享 `common` 基类源码；
   - **三级复用决策**：
     1. **直接复用**：能力已满足时直接调用或实例化；
     2. **非侵入式扩展**：定制行为优先在**当前游戏模块内**通过 `extends` 继承 + `override` 方法、或局部 `Object.defineProperty`（挂载只读/扩展属性）实现；
     3. **独立新建**：仅当框架完全无对应能力且无法通过扩展表达时，才在当前游戏目录新建独立模块。
2. **引入默认模板后禁止重复创建已有公共页面**：
   - 工程引入 `common` / `gameCommon` / `init` 默认模板后，直接复用已存在的弹窗与公共条（如 `TopView`、`BottomView`、`StakeView`、`HelpWindow`、`CouponWindow`、`JackpotView`、`PromptWindow`、`MessageTip`、`LoadingWindow` 等），严禁另建同名或同职责页面；细节见 `references/04_builtin_ui_reuse_list.md`。
3. **单一结算通道**：
   - 金币收取动画与余额更新统一交由 `TopView` / `ActionLib` 结算事件流驱动，**严禁在子游戏业务代码中直接修改 `Player.inst.money`**。
