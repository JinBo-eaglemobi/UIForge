# Slot 14 个完整布局清单、弹窗生态与自底向上装配流水线

> 适用场景：从零搭建完整 Slot 游戏 UI、补齐配套弹窗生态、执行交付前校验与临时页面清理。

## 一、 14 个核心页面与独立组件全景清单

```
Slot 游戏全套 UI 制作清单
├── 1. 顶层主场景 (Scene): 游戏视口根页面（横屏或竖屏，尺寸依设计稿而定）
│    ├── bg (静态 IMAGE 直铺，或 VIEW -> targetPageId: "BgView" 动态背景)
│    ├── topBar (VIEW -> targetPageId: "TopView" 顶部状态栏)
│    ├── game (VIEW -> targetPageId: "SlotGameView" 核心转轴主视口)
│    ├── bottom (VIEW -> targetPageId: "BottomView" 底部控制操作栏)
│    ├── jackpot (VIEW -> targetPageId: "JackpotView" 靠边悬浮奖池微标)
│    └── aniPanel (VIEW 全景透明动效覆盖层)
│
├── 2. 核心转轴系统 (Reel Matrix System)
│    ├── SlotGameView (转轴主显示容器: 游戏名外框 + 播报文本 + 横向多列 list + 连线层)
│    ├── SlotListItem (单列滚动列模板: 垂直 list 虚拟循环滚动)
│    ├── SlotItem (符号原子模板: c1双态 + icon + 变暗遮罩 + 可选 spine[visible=false] + t2落地回弹)
│    └── LineGraphics (矢量连线画布容器)
│
├── 3. 控制台与步进调节器 (Controls & Stake System)
│    ├── BottomView (控制台: Spin + AutoSpin + winText + totalBetText + 调节器)
│    ├── StakeView (通用步进调节器组件: 承载 lineStake 与 betStake)
│    ├── SymbolBtn (微调加减按钮组件: 减号 / 加号)
│    └── ActivityButton (Gift 优惠券/活动按钮: 礼品图标 + c1双态可用/抵扣文本)
│
├── 4. 悬浮奖池玩法 (Jackpot System)
│    └── JackpotView (靠边悬浮: 宝箱晃动 t0 + ProgressBar + 张数角标)
│
└── 5. 配套弹窗与结算视窗 (Windows & Overlays)
     ├── CouponWindow (Gift 优惠券选择弹窗: c1/c2/c3控制器 + 列表 + 总额统计)
     ├── CouponItem (单张优惠券列表项: Check模式单选框 + 面值 + 门槛 + 张数)
     ├── WinTip (即时行赢分提示浮层: 冒泡淡出动效 t0)
     ├── WinWindow (大奖全屏结算弹窗: 全屏遮罩 + 大数字跳动 + 金币动效)
     ├── FreeSpinView (免费游戏过渡与结算视图: c1双态进入/结算 + 次数播报)
     ├── FreeSpinAdd (免费次数追加提示: "+X FREE SPINS" 悬浮横幅)
     └── HelpWindow (规则与赔率说明窗口: 关闭按键 + 赔率表 Paytable 与连线图 Lines)
```

> **提示**：若工程已引入 `common` / `gameCommon` / `init` 默认模板，请先核查 `game_framework_spec` 的 `references/04_builtin_ui_reuse_list.md`，已存在页面直接复用，不要重复创建。

---

## 二、 配套弹窗与结算视窗生态

- **`WinTip`**：小额或单线中奖即时赢分气泡，大号高亮描边数值文本 + 动效 `t0`（Alpha 0 → 1 → 漂移淡出）。
- **`WinWindow`**：Big/Mega/Super Win 全屏结算，半透明暗色背景遮罩 + 位图字体跳动文本 + 金币爆发动效。
- **`FreeSpinView` / `FreeSpinAdd`**：`c1` 双页 `["进入", "结算"]` + 确认大按钮（入场动效 `t0`）；`FreeSpinAdd` 为 `"+X FREE SPINS"` 悬浮横幅。
- **`HelpWindow`**：全景外框 + 关闭按键 + 垂直滚动容器（`VIEW`, `overflow: 2`, `scrollType: 1`），放置 Paytable 与 Paylines。

---

## 三、 自底向上 (Bottom-Up) 装配与交付流水线

0. **第零步（盘点）**：调用 `get_template` 检查工程内已存在页面（含默认模板）与主场景，调用 `list_assets` 盘点已入库素材及其 `assetHash` / 实际宽高。
1. **第一步（原子组件）**：构建 `SlotItem`、`SymbolBtn`、`CouponItem`。
2. **第二步（复合微控件与单列模板）**：构建 `StakeView`、`ActivityButton`、`SlotListItem`、`LineGraphics`、`JackpotView`。
3. **第三步（核心转轴与控制台）**：构建 `SlotGameView`（或 `"GameView"`）、`BottomView`、`TopView`。
4. **第四步（配套弹窗生态）**：构建 `CouponWindow`、`WinTip`、`WinWindow`、`FreeSpinView`、`HelpWindow`（跳过默认模板已存在项）。
5. **第五步（主场景顶层组装）**：挂载 `bg`（静态 `IMAGE` 或 `VIEW -> BgView`）、`topBar`、`game`、`bottom`、`jackpot`。
6. **第六步（预览数据、清理临时页、落盘与健康诊断）**：
   - 复用组件（`SlotItem`、`SlotListItem`、`StakeView` 等）全工程仅保留 **1 份唯一模板页面**，静态预览通过 `LIST.listItems` 展开；
   - 保持 `SlotGameView.list` → `SlotListItem.list` → `SlotItem` 两层嵌套；
   - 为截图临时创建的辅助预览页面，**完成后必须立即 `edit_view_layout(mode="DELETE_PAGE", viewName="...")` 彻底删除**；
   - 调用 `save_project` 原子落盘；
   - 调用 `diagnose_view_data` 确认 `isHealthy == true` 且 0 孤儿节点/0 悬空引用；
   - 按需调用 `compose_page_screenshot` 渲染主场景与关键子视图做视觉复核。
