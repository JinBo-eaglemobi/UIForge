# 框架 API 复用清单、ActionLib 调用与非侵入扩展契约

## 1. 核心定位与职责边界 (Scope & Responsibilities)

- **适用范围**：为游戏模块提供 `gameLib`、`tsCore`、`common` 的真实高频 API 索引、命名空间导入方式、`ActionLib` 基类调用范式以及非侵入扩展规范。
- **职责边界**：所有类与方法的精确参数签名及返回类型以目标工程 `*.d.ts` 与既有源码为唯一事实源。

---

## 2. 导入写法与三级复用契约 (Contract & Invariants)

### 2.1 命名空间导入范式
命名空间宿主工程采用与同目录既有文件一致的 `import =` 别名引用：
```ts
import Player = gameLib.Player;
import Urls = game.Urls;
import Action = game.Action;
import SoundUtils = tsCore.SoundUtils;
```

### 2.2 三级复用与扩展模型
1. **直接复用**：优先调用 `gameLib` / `tsCore` / `common` 既有类、单例与工具方法。
2. **非侵入式扩展**（作用范围限定于当前游戏模块）：
   - **继承覆写**：通过 `class MySlotItem extends SlotSpineItem`、`class MyServlet extends GameServlet` 等子类覆写 `override` 方法扩展行为；
   - **属性挂载**：当宿主对象不宜继承时，使用 `Object.defineProperty(target, "propName", { ... })` 安全挂载扩展属性。
3. **新增实现**：仅当框架与内置模板均无对应能力时，在当前游戏业务目录下新建独立实现。

---

## 3. 高频真实 API 索引

### `gameLib`
- **事件与状态**：`ActionLib`、`StateCode`、`AnalyticsManager`
- **玩家与全局配置**：`Player`（`Player.inst.isGuest`、`Player.inst.gameData`、`Player.inst.getUseCoupon()` / `useCouponNum()`）、`GameConfigKit`、`LibStr`
- **场景与视图基类**：`BaseStarter`、`SceneManager`、`BaseView`、`BaseWindow`、`BaseSkeletonWindow`、`PromptWindow`、`WaitResult`（单例 `WaitResult.inst`）
- **数据与通信**：`GameServlet`、`BaseSlotGameData`、`BaseGameData`、`GameModel`
- **Slot 核心**：`BaseSlotItem`、`SlotScrollModel`、`SlotScrollTweenModel`

### `tsCore`
- **容器与 UI**：`App`、`UIFactory`、`EButton`、`ELabel`、`MessageTip`（`MessageTip.showTip(...)`）
- **音频与动效**：`SoundUtils`（`SoundUtils.playSound(...)`）、`SpineUtils`、`GSkeleton`、`GSpineSkeleton`、`NumberTween`
- **网络与工具**：`AjaxRequest`、`HTTPUtils`、`ConfigKit`、`MathKit`、`StringUtil`、`DateUtils`、`Range`、`UtilKit`、`SystemKit`、`Log`

### `common` (`game`)
- **场景与控制条**：`SlotScene`、`GameScene`、`SlotGameView`、`TopView`、`BottomView`、`StakeView`、`PlayConfigView`、`PlayExecView`
- **Slot 元素与奖池**：`SlotSpineItem`、`SlotListItem`、`JackpotView`、`BonusBtn`、`BonusView`
- **单例弹窗与动效**：`RemindTransferWindow.inst`、`BonusWindow.inst`、`BonusWinWindow.inst`（统一通过 `.inst.show()` 调用）；`FxAni`（`playFly` / `playObjectFly` / `playBurst` / `playShower`）
- **常量与路由**：`Action`、`Urls`

---

## 4. `ActionLib` 调用范式与高频事件

在 `View` / `Scene` / `Model` 子类内部，统一通过基类封装方法完成动作注册与派发（具体参数列表核对工程 `gameLib.d.ts`）：
- **注册**：`this.regGameAction(...)`
- **派发**：`this.sendAction(...)`

**高频事件常量（核对 `game.Action` 枚举定义）**：
- **按钮与全局状态**：`GAME_ALL_BTN_CHANGE_STATE`、`GAME_DISPOSE`、`GAME_CLOSE_ALL_ANI`、`GAME_CHANGE_SPIN_TEXT`、`GAME_UPDATE_AUTO_SPIN_NUMBER`
- **开局、滚轴与结算**：`GAME_START`、`GAME_PLAY_SLOT_LIST_RUN_ANI`、`GAME_PLAY_LOTTERY_ANI`、`GAME_LOTTERY_ANI_COMPLETE`、`GAME_SHOW_SETTLE_WIN_UI`、`GAME_UPDATE_WIN_VALUE`、`GAME_PLAY_COLLECT_GOLD_COINS_ANI`、`GAME_UPDATE_MONEY`
- **活动、免费游戏与提示**：`GAME_UPDATE_USE_ACTIVITY_CHANGE`、`GAME_STOP_USE_ACTIVITY`、`GAME_SHOW_FREE_IN_WINDOW`、`GAME_SHOW_FREE_OUT_WINDOW`、`GAME_SHOW_HELP`、`GAME_SHOW_DEFAULT_TIP`、`GAME_PLAY_BG_MUSIC`

---

## 5. 架构物理红线 (Physical Invariants)

- `gameLib`、`tsCore`、`libs/`、`*.d.ts` 及公共 `common` 源码属于只读依赖，业务扩展收敛于当前游戏目录内；
- 运行时异常显式上报或交由统一错误处理器处理，保持错误链路可观测。
