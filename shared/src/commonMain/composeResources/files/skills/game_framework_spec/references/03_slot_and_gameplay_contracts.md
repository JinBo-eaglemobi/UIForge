# Slot 与通用玩法运行时契约

> 适用场景：实现下注结算、余额刷新、控制栏、飞金币动效、优惠券抵扣、游客试玩分流、HTTP/Socket 通信对接。

## 1. 余额与收金币单一结算通道（红线）

- `TopView` 是收金币飞入动画与顶部余额刷新的**唯一通道**；
- **严禁**在子游戏业务代码里直接写 `Player.inst.money = ...` 或手动篡改余额文本；
- 正确做法：结算完成后派发 `ActionLib` 的 `GAME_PLAY_COLLECT_GOLD_COINS_ANI` / `GAME_UPDATE_WIN_VALUE` / `GAME_UPDATE_MONEY`，由 `TopView` 与框架统一同步数值与动画。

---

## 2. 控制台双模式

- **通用/竖屏**：`BottomView` + `StakeView`（承载 `betStake` / `lineStake`）+ `ActivityButton`；
- **横屏拆分**：`PlayConfigView` / `PlayConfigLogic`（注额、线数配置） + `PlayExecView` / `PlayExecLogic`（SPIN/STOP、急停、自动旋转、优惠券弹窗）。
- 两种模式都遵循：
  - 下注中派发 `GAME_ALL_BTN_CHANGE_STATE` 锁定交互按钮；
  - 异常或急停走统一 `finally` 复位。

---

## 3. 动效门面：`FxAni`

- 统一使用 `FxAni` 播放金币喷洒、飞入、通用奖励特效；
- 禁止新建重复的金币飞粒子轮子，也不要再调用已废弃的旧 `goldAniUtils`。

---

## 4. 游客试玩与优惠券业务契约

- **游客试玩分流**：发送关键请求前判断 `Player.inst.isGuest`，按宿主契约走试玩端点或游客态提示（避免把游客请求打到真金下注接口）。
- **优惠券 ID 规范化**：比对与传递优惠券 ID 时复用 `CouponWindow.normalizeCouponId` / `isSameCouponId`（避免字符串/数字混用导致匹配失败或无法取消选券）。

---

## 5. HTTP 与 Socket 双通道契约

- **HTTP（主流回合制/Slot）**：继承 `gameLib.GameServlet`，接口路径集中管理于 `Urls`；写操作防止连点重入并做错误码分流（如余额不足弹窗 `RemindTransferWindow`）。
- **Socket（实时桌面/多人品类）**：遵循工程既有模式（`initSocketEvent` + `addSocketEvent`，或独立 `MySocket` 封装），在场景销毁时**对称注销**全部事件监听与重连定时器。
