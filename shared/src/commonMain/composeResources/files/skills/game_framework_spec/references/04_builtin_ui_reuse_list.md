# 内置默认 UI 模板复用清单 (`templates/builtin_ui/`)

> 适用场景：当工程引入 UIForge 内置默认 UI 模板（`common` / `gameCommon` / `init`）时，在创建任何新页面或新弹窗前**必须先核对本清单**，已存在的页面直接复用或引用，严禁重复创建。

## 1. `common` 包（全局通用基础 UI）

- **主场景与基础容器**：`MainScene`
- **弹窗与等待层**：`PromptWindow`、`MessageTip`、`RemindTransferWindow`、`BonusWinWindow`、`GlobalModalWaiting`、`WindowModalWaiting`
- **转账与充值**：`AccountTransfer*`、`DepositItem*`
- **基础控件与模块**：`按钮/*`、`引导/*`、`下载提示/DownloadWindow`、`房间/*`、`网页加载动画/loadingIcon`

## 2. `gameCommon` 包（游戏公共控制台与玩法弹窗）

- **顶栏与底栏**：`TopView`、`TopViewH`、`BottomView`、`TopMenu*`
- **注额与规则**：`StakeView`、`StakeViewH`、`HelpWindow`、`HelpWindowH`
- **自动与下注流程**：`AutoSpinSetupWindow`、`CompleteBetWindow`、`WaitResult`
- **活动与优惠券**：`ActivityButton`、`BetActivityBtn`、`优惠卷/CouponWindow`、`CouponHelpWindow`、`CouponChangeBetWindow`
- **奖池与表情**：`奖金池/JackpotView`、`JackpotWindow`、`JackpotWinWindow`、`表情/FaceWindow`

## 3. `init` 包（启动加载与大厅提示）

- `LoadingWindow`
- `HomePrompt`

---

## 4. 防重复创建自检规则

1. 新建 UI 页面前，先用 `get_template` 或 `list_game_project_files` 检查目标工程是否已包含上述包或同名页面；
2. 若已存在：
   - **直接引用**（如 `TopView`、`BottomView`、`StakeView`、`CouponWindow`、`JackpotView`）；
   - 需要视觉差异时，优先换皮/覆盖资源或通过独立子组件微调，**不要**另外新建一套 `MyHelpWindow`、`NewCouponWindow`、`CustomTopView` 破坏框架自动绑定。
3. 仅当上述清单明确未覆盖该游戏的专属玩法界面（例如特色 Bonus 小游戏棋盘、专属收集面板）时，才在当前游戏包内新建独立页面。
