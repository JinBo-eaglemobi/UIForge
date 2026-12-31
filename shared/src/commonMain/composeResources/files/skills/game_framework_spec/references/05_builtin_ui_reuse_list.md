# 内置默认 UI 模板复用清单 (`templates/builtin_ui/`)

## 1. 核心定位与职责边界 (Scope & Responsibilities)

- **适用范围**：当目标工程引入 UIForge 内置默认 UI 模板（`common` / `gameCommon` / `init`）时，提供已内置页面与组件的全量索引，支持开发前快速检索与直接复用。

---

## 2. 内置包资产索引 (Contract & Invariants)

### 2.1 `common` 包（全局通用基础 UI）
- **主场景与基础容器**：`MainScene`
- **弹窗与等待层**：`PromptWindow`、`MessageTip`、`RemindTransferWindow`、`BonusWinWindow`、`GlobalModalWaiting`、`WindowModalWaiting`
- **转账与充值**：`AccountTransfer*`、`DepositItem*`
- **基础控件与模块**：`按钮/*`、`引导/*`、`下载提示/DownloadWindow`、`房间/*`、`网页加载动画/loadingIcon`

### 2.2 `gameCommon` 包（游戏公共控制台与玩法弹窗）
- **顶栏与底栏**：`TopView`、`TopViewH`、`BottomView`、`TopMenu*`
- **注额与规则**：`StakeView`、`StakeViewH`、`HelpWindow`、`HelpWindowH`
- **自动与下注流程**：`AutoSpinSetupWindow`、`CompleteBetWindow`、`WaitResult`
- **活动与优惠券**：`ActivityButton`、`BetActivityBtn`、`优惠卷/CouponWindow`、`CouponHelpWindow`、`CouponChangeBetWindow`
- **奖池与表情**：`奖金池/JackpotView`、`JackpotWindow`、`JackpotWinWindow`、`表情/FaceWindow`

### 2.3 `init` 包（启动加载与大厅提示）
- `LoadingWindow`
- `HomePrompt`

---

## 3. 复用决策流程 (Lifecycle & Workflow Pipeline)

1. **创建页面前检索**：检查目标工程的模板清单与目录结构，确认已引入的包与既有页面；
2. **命中既有资产时**：
   - 直接引用既有页面与组件（如 `TopView`、`BottomView`、`StakeView`、`CouponWindow`、`JackpotView`），保持框架自动绑定关系完整；
   - 如需定制视觉表现，通过皮肤资源覆盖或独立子组件扩展实现差异化；
3. **未命中既有资产时**：针对当前游戏的专属玩法界面（如特色 Bonus 小游戏棋盘、专属收集面板），在当前游戏包内新建独立页面。
