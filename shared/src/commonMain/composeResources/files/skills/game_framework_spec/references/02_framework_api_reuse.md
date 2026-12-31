# 框架高频 API 复用清单、ActionLib 事件总线与非侵入扩展

> 适用场景：编写具体组件、交互、工具逻辑前快速确认框架是否已有现成 API，避免重复造轮子或误改框架源码。

## 1. 三级复用与扩展红线

1. **直接复用**：优先调用 `gameLib` / `tsCore` / `common` 既有类与工具；
2. **非侵入式扩展**：需要定制行为时，**只在当前游戏模块内**通过以下两种方式扩展：
   - **继承 + `override`**：`class MySlotItem extends SlotSpineItem { ... }`、`class MyServlet extends GameServlet { ... }`；
   - **`Object.defineProperty` 扩展属性/能力**：当第三方或宿主对象不宜改写源码且不便继承时，使用 `Object.defineProperty(target, "propName", { ... })` 安全挂载扩展（参考项目内 `DefineConfig.ts` 惯例），避免直接覆写框架原型核心逻辑。
3. **禁止直改**：严禁修改 `gameLib` / `tsCore` / `libs/` / `*.d.ts` / 公共 `common` 源码。

---

## 2. 高频复用 API 清单

### `gameLib`
- **事件与状态**：`ActionLib`、`StateCode`、`AnalyticsManager`
- **玩家与全局配置**：`Player`、`GameConfigKit`、`LibStr`
- **场景与视图基类**：`BaseStarter`、`SceneManager`、`BaseView`、`BaseWindow`、`BaseSkeletonWindow`、`PromptWindow`、`WaitResult`
- **数据与通信**：`GameServlet`、`BaseSlotGameData`、`BaseGameData`、`GameModel`
- **Slot 核心**：`BaseSlotItem`、`SlotScrollModel`（新代）、`SlotScrollTweenModel`（老代）

### `tsCore`
- **容器与 UI**：`App`、`UIFactory`、`EButton`、`ELabel`、`MessageTip`
- **音频与动效**：`SoundUtils`、`SpineUtils`、`GSkeleton`、`GSpineSkeleton`、`NumberTween`
- **网络与工具**：`AjaxRequest`、`HTTPUtils`、`ConfigKit`、`MathKit`、`StringUtil`、`DateUtils`、`Range`、`UtilKit`、`SystemKit`、`Log`

### `common` (`game`)
- **场景与控制条**：`SlotScene`、`GameScene`、`SlotGameView`、`TopView`、`BottomView`、`StakeView`、`PlayConfigView`、`PlayExecView`
- **Slot 元素与奖池**：`SlotSpineItem`、`SlotListItem`、`JackpotView`、`BonusBtn`、`BonusView`
- **弹窗与动效**：`RemindTransferWindow`、`BonusWindow`、`BonusWinWindow`、`FxAni`（优先替代废弃 `goldAniUtils`）
- **常量与路由**：`Action`、`Urls`

---

## 3. `ActionLib` 高频事件 Top 20

**按钮与全局状态**：
- `GAME_ALL_BTN_CHANGE_STATE`（禁用/恢复全部操作按钮）
- `GAME_DISPOSE`（全局销毁与资源回收）
- `GAME_CLOSE_ALL_ANI`（强行关闭/跳过当前动效）
- `GAME_CHANGE_SPIN_TEXT`（切换 SPIN/STOP 文本或状态）
- `GAME_UPDATE_AUTO_SPIN_NUMBER`（刷新自动旋转剩余局数）

**开局、滚轴与结算**：
- `GAME_START`（开局通知）
- `GAME_PLAY_SLOT_LIST_RUN_ANI`（驱动滚轴启动）
- `GAME_PLAY_LOTTERY_ANI` / `GAME_LOTTERY_ANI_COMPLETE`（开奖动效开始/结束）
- `GAME_SHOW_SETTLE_WIN_UI`（展示结算赢分 UI）
- `GAME_UPDATE_WIN_VALUE`（刷新赢分文本）
- `GAME_PLAY_COLLECT_GOLD_COINS_ANI`（收金币飞入动效）
- `GAME_UPDATE_MONEY`（刷新余额显示）

**活动、免费游戏与通用提示**：
- `GAME_UPDATE_USE_ACTIVITY_CHANGE` / `GAME_STOP_USE_ACTIVITY`（优惠券/活动状态联动）
- `GAME_SHOW_FREE_IN_WINDOW` / `GAME_SHOW_FREE_OUT_WINDOW`（免费游戏进入/结算）
- `GAME_SHOW_HELP`（打开帮助/赔率窗口）
- `GAME_SHOW_DEFAULT_TIP`（展示默认提示）
- `GAME_PLAY_BG_MUSIC`（切换背景音乐）
