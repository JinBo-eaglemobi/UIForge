# 双代架构、品类继承矩阵与启动生命周期契约

## 1. 核心定位与职责边界 (Scope & Responsibilities)

- **适用范围**：明确工程架构世代识别标准、不同游戏品类的基类继承映射、子视图延迟初始化时序与四层最小闭环职责边界。
- **外部参考分工**：基础装饰器语法与成员可见性规则由 `node_modules/game-lib/docs/UIFactory_AI_UI_Creation_Guide.md` 第 8 章承载，本文聚焦宿主业务层生命周期契约。

---

## 2. 双代启动架构契约 (Contract & Invariants)

| 维度 | 装饰器架构（新模板默认） | 存量初始化架构（旧工程维护） |
| :--- | :--- | :--- |
| **入口标记** | `@AppMain` | `App.initClass(...)` |
| **UI 装配** | `@Component({ autoInit: false })` + `@Resource` + `UIFactory` | `addProxy` / `addView` + `.fui` 二进制包 |
| **滚动模型** | `gameLib.SlotScrollModel` | `gameLib.SlotScrollTweenModel` |
| **依赖形态** | `game-lib` (`@boge-mvp/game-lib`)、`tslib` | 工程既有 `libs/` / `gameLib` / `tsCore` |

**一致性原则**：新工程与导出模板默认采用装饰器架构；维护存量工程时延续原工程既有世代，保持单工程架构统一。

### 2.1 依赖上下文的子视图延迟初始化契约
- `BottomView`、`SlotGameView` 等宿主视图基类在构造阶段会读取 `gameLib.Player.inst.gameData` 等运行态上下文；
- 所有继承上述基类或通过 `UIFactory.setExtension` 按需装配的子视图组件，统一声明显式延迟初始化配置：
  ```ts
  @Component({ autoInit: false })
  export class BottomView extends game.BottomView {
      // ...
  }
  ```
- 由 `BaseStarter` 在启动流程中先完成 `Player.inst.gameData` 注入，再于 `onCreateScene` 阶段通过 `UIFactory.loadBundle` / `createFromConfig` / `fgui.GRoot.inst.addChild` 按需实例化并挂载子视图。

---

## 3. 品类继承矩阵与四层最小骨架 (Lifecycle & Workflow Pipeline)

### 3.1 四大游戏品类基类映射

| 品类 | 场景基类 | 主视图基类 | 典型特点 |
| :--- | :--- | :--- | :--- |
| **标准 Slot** | `SlotScene` | `SlotGameView` | 内建转轴、中奖线、连线播报、`TopView`/`BottomView` 联动 |
| **混合/特殊 Slot** | `GameScene` | `SlotGameView` 或 `BaseView` | 非标准棋盘或特殊消除机制 |
| **桌面 / 街机 / 竞猜** | `GameScene` | `BaseView` | 转盘、竞猜、棋牌等非滚轴玩法 |
| **独立自定义（含 3D）** | `BaseScene` | `BaseView` | 完全自定义渲染循环或 3D 场景 |

**横屏控制区拆分模式**：横屏复杂 Slot 推荐将底部控制区拆分为 **`PlayConfigView` / `PlayConfigLogic`**（注额、线数、配置）与 **`PlayExecView` / `PlayExecLogic`**（执行、自动旋转、优惠券）。

### 3.2 四层最小闭环职责
1. **Startup / Main 层（`extends BaseStarter`）**：保持 `start(): void` 同步入口，于 `onCreateScene` 装配资源包与主场景。
2. **Data & Model 层（`extends BaseSlotGameData` / `BaseGameData` + `SlotScrollModel` / `GameModel`）**：集中持有局内数据、档位配置、中奖结果、自动计数与活动状态。
3. **Servlet 层（`extends GameServlet`）**：统一收口 HTTP 下注、初始化、拉取配置、历史记录与游客试玩分流（详见 `references/04_network_and_data.md`）。
4. **Scene & View 层（`extends SlotScene` / `GameScene` + `SlotGameView` / `BaseView`）**：专职 UI 节点绑定、动效播放、状态渲染与基类事件派发（`sendAction` / `regGameAction`），在 `dispose` / `onHide` 对称清理自定义监听、定时器与 Tween。
