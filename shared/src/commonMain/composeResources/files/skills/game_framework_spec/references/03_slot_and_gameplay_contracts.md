# 交互状态机、Slot 核心契约与结算模型

## 1. 核心定位与职责边界 (Scope & Responsibilities)

- **适用范围**：将导出的静态 UI 接入可交互业务流程，覆盖显式状态机、防重入锁、Slot 滚动模型、单一结算通道、动效门面、游客试玩与优惠券业务契约。
- **职责分工**：UIFactory 布局、节点绑定、`@Fgui`/`@ClickOn`/`@ListRenderer` 与 `setExtension` 语法由 `node_modules/game-lib/docs/UIFactory_AI_UI_Creation_Guide.md` 承载。

---

## 2. 状态机与防重入契约 (Contract & Invariants)

1. **输入盘点先行**：绑定交互前先遍历并读取工程中的导出清单（如 `export_manifest.json`）及对应视图文件，核查真实节点名、控制器名与动效名。
2. **标准状态流转与防连点锁**：
   - 主流程采用显式状态源：`IDLE` → `PENDING_REQUEST` → `ANIMATING` → `SETTLING` → `ERROR_RECOVERY`；
   - 高频操作按钮（SPIN / 开始 / 提交 / 购买 / 领取）配置防重入锁并与 `GAME_ALL_BTN_CHANGE_STATE` 联动；
   - 请求失败、用户急停或动画中断时统一经由 `finally` 块与 `resetUI()` 干净复位至 `IDLE`。
3. **视图与业务解耦 + 对称清理**：
   - 视图层专职状态渲染、动效播报与动作派发；业务规则与余额校验收敛于 Model / Servlet；
   - 在 `onConstruct` / `onShow` 注册的自定义监听、定时器与 Tween，在 `onHide` / `dispose` 对称注销。
4. **增量局部修改**：优先对目标代码片段执行局部增量编辑，确保正式分支运行逻辑纯净可复现。

---

## 3. Slot 核心契约

1. **`SlotScrollModel<TGameData>` 继承模型**：
   - 采用继承实现：`export class MyModel extends gameLib.SlotScrollModel<GameData>`；
   - 按 `gameLib.d.ts` 签名完整实现基类要求的抽象方法（如 `getDuration`、`getDelay`）。
2. **`BaseSlotGameData` 现有字段复用**：
   - 复用基类已定义的 `betMoney`、`lineValue`、`betValue`、`isFreeModel`、`freeCount`、`hasFreeSpin`、`lotteryId`、`lines`、`userWinArray`、`serverWinMoney`、`totalWinMoney`、`currentBalance`、`autoBetCount`、`getTotalBetMoney()`。
3. **控制台双模式**：
   - 通用 / 竖屏：`BottomView` + `StakeView`（`betStake` / `lineStake`）+ `ActivityButton`；
   - 横屏拆分：`PlayConfigView` / `PlayConfigLogic` + `PlayExecView` / `PlayExecLogic`。
4. **动效门面 `FxAni`**：
   - 金币飞入、爆发与粒子表现统一调用 `FxAni.playFly` / `playObjectFly` / `playBurst` / `playShower`。

---

## 4. 游客试玩与优惠券契约

- **游客试玩分流**：发送关键业务请求前检查 `Player.inst.isGuest`，按宿主契约路由至试玩（DEMO）端点或提示登录。
- **优惠券数据一致性**：通过工程真实 API（如 `getUseCoupon()` / `useCouponNum()`）读取已选优惠券状态，并使用 `CouponWindow.normalizeCouponId` / `isSameCouponId` 完成 ID 归一化与比对。

---

## 5. 架构物理红线 (Physical Invariants)

- **`TopView` 单一结算通道**：收金币飞入动画与顶部余额更新统一通过派发 `GAME_PLAY_COLLECT_GOLD_COINS_ANI` / `GAME_UPDATE_WIN_VALUE` / `GAME_UPDATE_MONEY` 驱动，子游戏业务代码以服务端返回为唯一数值源，不直接覆写 `Player.inst.money`。
