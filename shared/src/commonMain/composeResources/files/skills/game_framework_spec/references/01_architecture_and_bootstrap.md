# 双代架构、四大继承品类与四层最小骨架

> 适用场景：新建完整游戏、判断现有工程属于哪一代架构、选择正确的 Scene / View / Model / Servlet 基类。

## 1. 双代启动架构对比（基于 46 个真实子游戏统计）

| 维度 | 新代装饰器架构（15 个，UIForge 新模板默认） | 存量老代架构（31 个，维护旧工程时遵循） |
| :--- | :--- | :--- |
| **入口标记** | `@AppMain` | `App.initClass(...)` |
| **UI 装配** | `@Component("...")` + `@Resource(...)` + `UIFactory` 纯代码 JSON Bundle | `addProxy` / `addView` + `.fui` 二进制包 |
| **滚动模型** | `gameLib.SlotScrollModel`（新代优先） | `gameLib.SlotScrollTweenModel`（老代存量） |
| **依赖包** | `game-lib` (`@boge-mvp/game-lib`)、`tslib` | 工程既有 `libs/` / `gameLib` / `tsCore` |

**原则**：
- 新建游戏或 UIForge 导出的工程默认遵循**新代装饰器架构**；
- 修改已有存量工程时**延续原工程世代**，禁止混写或未经授权强行跨代迁移。

---

## 2. 四大游戏品类继承矩阵

| 品类 | 代表规模 | 推荐场景基类 | 推荐主视图基类 | 关键说明 |
| :--- | :---: | :--- | :--- | :--- |
| **标准 Slot（主流）** | 23/46 | `SlotScene` | `SlotGameView` | 内建转轴、中奖线、连线播报、`TopView`/`BottomView` 联动 |
| **早期/混合 Slot** | 9/46 | `GameScene` | `SlotGameView` 或自定义 `BaseView` | 常见于非标准棋盘/特殊消除机制 |
| **桌面 / 街机 / 竞猜** | 9/46 | `GameScene` | `BaseView` | 转盘、竞猜、棋牌、小游戏等非滚轴玩法 |
| **独立自定义（含 3D）** | 5/46 | `BaseScene` | `BaseView` | 完全自定义渲染循环或 3D 场景 |

**横屏拆分变体（推荐用于横屏复杂 Slot）**：
- 将底部控制区拆为 **`PlayConfigView` / `PlayConfigLogic`**（注额、线数、配置）与 **`PlayExecView` / `PlayExecLogic`**（SPIN/STOP、自动旋转、优惠券）。

---

## 3. 四层最小闭环骨架

一个可完整运行的子游戏建议保持清晰四层职责（按当前工程目录结构落位）：

1. **Startup / Main 层（继承 `BaseStarter`）**：
   - 负责加载配置、注册场景与事件、拉起 `LoadingWindow` → 主场景。
2. **Data & Model 层（继承 `BaseSlotGameData` / `BaseGameData` + `GameModel`）**：
   - 持有当前局数据、档位配置（`betChange` / `linesChange`）、中奖结果、`autoBetCount`、活动/优惠券状态；
   - **禁止**在 View 内直接写业务规则或拼装请求参数。
3. **Servlet 层（继承 `GameServlet`）**：
   - 统一收口 HTTP 下注、初始化、拉配置、历史记录与游客试玩分流；
   - 若为实时联网品类，在独立模块封装 Socket 事件（见 `references/03_slot_and_gameplay_contracts.md`）。
4. **Scene & View 层（继承 `SlotScene` / `GameScene` + `SlotGameView` / `BaseView`）**：
   - 仅负责 UI 节点绑定、动效播放、状态切换与通过 `ActionLib` 派发意图；
   - 所有监听、计时器与 Tween 在 `dispose` / `onHide` 对称清理。
