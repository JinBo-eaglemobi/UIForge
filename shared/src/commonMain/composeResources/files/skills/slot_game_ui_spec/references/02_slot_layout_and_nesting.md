# Slot 核心组件契约、两层嵌套与自动绑定规范

> 适用场景：制作或修改 `spinBtn`、`autoSpinBtn`、`activityBtn`/`CouponWindow`、`StakeView`、`SlotItem`、`SlotGameView`、`SlotListItem`、`JackpotView`、`TopView`。

## 一、 核心旋转组件 (`spinBtn` / `SpinBotton`)

- **节点组成**：底板与光晕 (`n0` / 背景)、动态图标槽 (`icon`，`LOADER`)、提示文本 (`title`，`TEXT`，如 `"UNTIL STOP"`、`"STOP"`)。
- **控制器 `c1`（双页）**：`c1 = 0` (SPIN 待机态)；`c1 = 1` (STOP 旋转中态)；交互状态由 `ButtonProperties`（`downEffect` / `mode`）及按钮四态（`up`, `down`, `disabled`）控制。
- **自动绑定（`PlayExecLogic` 捕获 `getChild("spin")` / `getChild("spinBtn")`）**：
  - 自动监听点击并分发 `onSpinClick()`；
  - 启动旋转自动调用 `onChangeSpinText(1)` 切为 `STOP`；
  - 再次点击触发提前急停 `stopRollSlot()`；
  - 落地结算后自动调用 `onChangeSpinText(0)` 复位；
  - 余额低于总注额时自动置为 `disabled`。

---

## 二、 自动旋转系统 (`autoSpinBtn` / `PopupMenu`)

- **`AutoSpin`（`BUTTON`）**：外框底图 (`n0`) + 文本标签 (`title`，默认 `"Auto Spin"`)，支持动态刷新剩余局数。
- **`PopupMenu` / `AutoSpinWindow`**：预设档位按键（`10`, `20`, `50`, `100`, `UNTIL STOP`）及可选高级停止条件（单次赢分阈值、余额增减阈值、触发 Free Spin 停止）。
- **自动绑定（`PlayExecLogic.initPopupMenu()`）**：点击弹出菜单 → 写入 `gameData.autoBetCount` 启动连转 → 每局调用 `onUpdateAutoCount()` 刷新 `title`（如 `"Auto (18)"`）→ 再次点击调用 `onStopAutoSpin()` 平滑退出。

---

## 三、 Gift 优惠券系统 (`activityBtn` / `CouponWindow` / `CouponItem`)

- **`ActivityButton`（挂载于 `BottomView`）**：礼包图标 (`n7`) + 箭头 (`n6`) + `"Gift "` 静态标签 (`n1`) + 动态文本 (`title` / `n10`)；控制器 `c1`：`0` 未选优惠券显示可用余额，`1` 已选优惠券显示抵扣金额（如 `"[color=#ff0000]-10Ksh[/color]"`）。
- **`CouponWindow`**：
  - `c1`：双页 `["没有优惠卷", "有优惠卷"]`；
  - `c2`：四页 `["获取更多", "使用投注劵", "使用抵用券", "停止使用"]`；
  - `c3`：双页 `["竖版", "横版"]`；
  - 内部节点：背景底图外框 + 关闭按钮 + `list` (`LIST`, 默认项 `CouponItem`) + 空状态文本 + 总额统计 + 底部大按钮。
- **`CouponItem`**：`BUTTON`（`ButtonProperties.mode = "Check"`）；包含底板、单选框 (`n4`)、对勾 (`n9`)、面值 (`title`)、货币单位、拥有张数、门槛说明（受 `c1=1` 联动）。
- **自动绑定（`PlayExecLogic.initCouponsMenu()`）**：自动计算可用礼金并刷新入口 → 点击弹出 `CouponWindow` → 互斥单选并校验注额门槛 (`onUseActivity()`) → 下注自动附加优惠券 ID。

---

## 四、 通用步进调节器 (`StakeView` / `SymbolBtn`)

- 线数调节器 (`lineStake`) 与单注调节器 (`betStake`) 统一复用 `StakeView`：
  - 底板背景 (`n0`)、标题标签 (`n1`：`"Line"` / `"BET"`)、当前数值文本 (`title`)、减少按钮 (`leftBtn` / `n5`)、增加按钮 (`rightBtn` / `n4`)，复用 `SymbolBtn`。
- **自动绑定（`PlayConfigLogic`）**：挂接 `betChange: ValueSwitcher` 与 `linesChange: ValueSwitcher`，到达上下界自动禁用对应按钮，并自动触发 `onUpdateTotalBet()`（`总注额 = bet × lines`）实时刷新 **`totalBetText`**。

---

## 五、 符号原子组件 (`SlotItem`)

- **分层拓扑**：
  - 底层图标槽 (`icon`，`LOADER` 或 `IMAGE`)；
  - 中层变暗遮罩 (`n1`，黑色半透明矩形，受 `c1` 驱动)；
  - 顶层骨骼特效 (`spine` / `skeleton`，`SPINE`，**可选/条件隐藏**)：
    1. 未提供 Spine 动画文件时可不创建；
    2. 若为预留契约而创建，**必须显式设置 `visible: false`**（如需在画布隐藏占位框可额外设 `isVisible: false`）。
- **控制器与动效**：`c1` 双页 `["正常", "变暗"]`；`t0` 缩放呼吸微动效；`t2` 落地回弹冲击动效（XY 微小下沉弹起）。
- **自动绑定（`BaseSlotItem`）**：`playLandingAni()` 触发 `t2`；`showWin()` 仅在存在 Spine 文件时隐藏 `icon` 并播放 `spine`（否则仅高亮静态 `icon`）；`dark()` 切 `c1 = 1`；`resetUI()` 切回 `c1 = 0` 并隐藏 `spine`、恢复 `icon`。

---

## 六、 核心转轴主视口与矢量连线 (`SlotGameView` / `SlotListItem` / `LineGraphics`)

- **`SlotGameView`**：游戏标题外框 (`name` / `title`) + 播报富文本 (`msgInfo` / `winLineTextField`) + 横向多列列表 (`list`) + 矢量连线画布 (`linePanel`，`VIEW`，`targetPageId: "LineGraphics"`)。
  - `list` 属性：`listLayout: "SingleRow"`, `autoResizeItem: true`, `lineGap: 0, columnGap: 0`, `columnCount: 5`, `overflow: 1`, `scrollType: -1`, `defaultItem: "SlotListItem"`，`listItems` 填 5 个空占位 `{}` 或 `{ "url": "SlotListItem" }`。
- **`SlotListItem`**：垂直滚动列表 (`list`)：`listLayout: "SingleColumn"`, `autoResizeItem: true`, `lineGap: 0, columnGap: 0`, `lineCount: 3`, `overflow: 2`, `scrollType: 1`, `defaultItem: "SlotItem"`，`listItems` 填 3 个符号图标。
- **两层嵌套与职责边界红线**：
  - 严禁绕过 `SlotListItem` 改为 `FlowHorizontal` + `defaultItem: "SlotItem"`；多层嵌套 `LIST` 保持各层 `listItems` 独立展开；
  - `SlotGameView` 专职滚轴、连线与播报；`bonusProgress`、活动礼盒、奖池宝箱剥离为 `JackpotView` 或独立挂件挂于主场景边缘。
- **自动绑定（`BaseSlotView`）**：自动在 `linePanel` 绘制亮色中奖折线，并轮播中奖线与更新 `winLineTextField`。

---

## 七、 悬浮奖池 (`JackpotView` / `BonusBtn`)

- 定位在转轴外部空白安全区（与主矩阵和顶栏保持清晰呼吸间距）；
- 包含 `BonusBtn` (`BUTTON`)：宝箱图标 (`n0`，挂常驻微晃动 `t0`) + 奖池收集进度条 (`n6`，`PROGRESS_BAR`) + 收集角标 (`n8`, `n9`)。

---

## 八、 顶部状态栏 (`TopView` / `topBar`)

| 契约节点 `id` | 强制 `type` | 说明与结构要求 |
| :--- | :---: | :--- |
| **`balanceText`** | **`TEXT`** | 玩家当前可用金币/余额文本（底板为 `balanceBar`，`balanceText` 必须为 `TEXT`） |
| **`backBtn`** | **`BUTTON`** | 返回退出大厅按键 |
| **`menuBtn`** | **`COMBO_BOX`** 或 **`BUTTON`** | 下拉菜单按键（静音、帮助、历史记录等） |
| **`depositBtn`** | **`BUTTON`** | 充值/商城入口按键 |
| **`list`** | **`LIST`** | 顶部常驻活动、礼物或跑马灯入口列表 |
