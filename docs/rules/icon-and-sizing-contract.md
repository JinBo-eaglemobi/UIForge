---
description: 图标尺寸阶梯与例外清单、宽高边界限制及百分比优先写入规范（spec-verifier 强制校验）
globs: ["shared/**/*.kt", "desktopApp/**/*.kt", "androidApp/**/*.kt", "webApp/**/*.kt"]
---

# 图标尺寸、宽高限制与百分比优先写入规范

> **生效范围与自动校验说明**：本规范由 `spec-verifier` 基于 `globs` 自动加载，凡新增或修改 `shared/`、`desktopApp/`、`androidApp/`、`webApp/` 下的 Kotlin UI 与布局持久化代码，**必须**逐条核验「图标尺寸规范」「宽高边界限制」「百分比优先写入」三大维度。

---

## 一、 全量图标尺寸现状基线（`shared/src/commonMain/kotlin` 实测）

2026-12 全库静态排查基线：`Icon(` **456 处**、`AppIconButton(` **148 处**。

- **`AppIconButton`（148 处）**：已 100% 收敛至 `AppIconButtonTier` 四阶守恒（`COMPACT` 67 / `STANDARD` 41 / `MICRO` 28 / `LARGE` 12），**0 处**外部尺寸覆写。
- **`Icon(`（456 处）**：
  - 显式字面量 `.dp`：**320 处（70%）**，分布如下：
    - 极小区间（`<= 14.dp`，共 81 处）：`10.dp` (3)、`11.dp` (6)、`12.dp` (8)、`13.dp` (20)、`14.dp` (44)
    - 常规区间：`15.dp` (17 非标)、`16.dp` (70)、`18.dp` (85)、`19.dp` (1 非标)、`20.dp` (31)
    - 大图标区间：`22.dp` (6)、`24.dp` (7)、`26.dp` (2)、`28.dp` (4)、`32.dp` (4)、`36.dp` (4)、`40.dp` (1)、`48.dp` (4)、`56.dp` (1)、`64.dp` (2)
  - 使用 Token / 动态表达式：**107 处**（其中 `ExternalSandboxScreen.kt` L90/L136 曾误将容器 Token `iconButtonLargeSize` 当作图标尺寸，已在本次规范落地时修复为 `iconDisplaySize`）。
  - 未显式传 `size`（退回 Material 默认 `24.dp`）：**29 处**（主要位于 `TextStyleEditor.kt`、`AppDropdownSelect.kt` 等）。
  - 历史硬编码迁移策略：**增量零新增 + 分模块渐进收口**。存量未触及文件不强制一次性全改；凡本次改动涉及的行或新增组件，必须 100% 遵循本规范。

---

## 二、 标准图标尺寸 Token 阶梯与功能映射表 (`AppSpacing.kt`)

唯一合法图标尺寸源为 `LocalAppSpacing.current`（定义于 `shared/src/commonMain/kotlin/com/uiforge/ui/theme/AppSpacing.kt`）。

| Token 字段名 | 尺寸 | 配套容器 Token | 适用功能场景 | 可读性与使用约束 |
| :--- | :---: | :--- | :--- | :--- |
| `iconBadgeSize` | `12.dp` | 无（非交互） | 纯装饰/状态微角标（如模型能力徽标、树节点状态标记） | **严禁用于可点击主操作按钮**；原 `10.dp`/`11.dp` 必须抬升至此下限或 `14.dp` |
| `iconMicroSize` | `12.dp` | `iconButtonMicroSize` (`20.dp`) | `AppIconButtonTier.MICRO` 专用：树展开箭头、极紧凑折叠标记 | 不建议用于带文字说明的常规按钮 |
| `iconInlineSize` | `14.dp` | 无 / 行内紧凑热区 | 行内文本伴随图标、胶囊关闭/移除、时间戳/元数据、下拉菜单分组头 | 替代原散落 `13.dp`/`14.dp` 硬编码 |
| `iconCompactSize` | `16.dp` | `iconButtonCompactSize` (`28.dp`) | 侧栏 Header、画布悬浮工具栏、输入框前后缀、列表行操作按钮 | **常规可交互小按钮推荐起步尺寸** |
| `iconStandardSize` | `18.dp` | `iconButtonStandardSize` (`32.dp`) | 弹窗 Header 关闭键、主要面板顶部工具条、编辑器工具栏 | 桌面高频主工具区默认 |
| `iconLargeSize` | `20.dp` | `iconButtonLargeSize` (`36.dp`) | 全局 TopBar 返回键、大厅全局操作、主工作区核心切换 | 全局导航层 |
| `iconXLargeSize` | `24.dp` | 无 | 卡片主图标、弹窗头部装饰图标、导航区主图标 | 替代裸 `24.dp` 与省略 `size` 的隐式写法 |
| `iconDisplaySize` | `32.dp` | 无 | 局部模块空态、错误态或提示占位图标 | 禁止误用 `iconButtonLargeSize` 充当图标尺寸 |
| `iconHeroSize` | `48.dp` | 无 | 全屏空态、拖拽上传区、新手引导页主视觉图标 | 替代散落 `48.dp` 字面量 |

> **禁止混淆红线**：`iconButton*Size`（`20/28/32/36.dp`）是**按钮外框容器 Token**，`icon*Size`（`12/14/16/18/20/24/32/48.dp`）才是**图标本身尺寸 Token**，严禁跨类混用。

---

## 三、 确需固定不同大小的例外清单（合法豁免表）

以下场景因密度双态切换、底层组件守恒或品牌展示需要，允许保留非主阶梯尺寸；新增其他例外须先更新本表并说明理由：

| 例外类别 | 允许尺寸 / Token | 所属位置与正当理由 |
| :--- | :--- | :--- |
| 检查器双态行内图标 | `inspectorInlineIconSize`（紧凑 `14.dp` / 触控 `18.dp`） | `AppSpacing.kt`，随桌面高密度与触控大热区双态自动切换 |
| 工具条双态图标 | `toolStripeIconSize`（紧凑 `18.dp` / 触控 `20.dp`） | `AppSpacing.kt`，IDEA 风格左右工具条专用 |
| 外部沙盒专属图标 | `sandboxOverlayIconSize` / `sandboxMissingAssetIconSize`（`20/22.dp`）、`sandboxToolbarInlineIconSize`（`13/14.dp`） | `AppSpacing.kt`，沙盒画布覆层与紧凑检查工具条专用 |
| `AppButton` 按钮内图标 | `14.dp` (`COMPACT`) / `16.dp` (`STANDARD`) / `18.dp` (`LARGE`) | `AppButtonTier` 内部成对守恒接管 |
| 超大展示 / 品牌占位 | `28.dp` / `36.dp` / `40.dp` / `56.dp` / `64.dp`（全库仅 12 处存量） | 引导页主视觉、品牌徽标、画布占位等展示级场景，**须附中文注释说明用途** |

---

## 四、 宽高边界限制规范

1. **弹窗平台默认宽度逃逸**：所有自定义 `Dialog` 必须显式声明 `properties = DialogProperties(usePlatformDefaultWidth = false)`，防止平台默认窄宽度截断排版。
2. **可变容器禁止裸写超大固定宽高**：弹窗、抽屉、侧边栏、大卡片等可变容器不得直接写死如 `width(720.dp)` / `height(560.dp)`；必须基于 `LocalAppSpacing.current` 视口百分比 Token（`dialogAlertWidth` / `dialogConfigWidth` / `dialogMediumWidth` / `dialogLargeWidth` / `dialogHugeWidth`）或 `BoxWithConstraints` 动态计算，并配合 `coerceIn(min, max)` / `widthIn` / `heightIn` 安全钳位。
3. **滚动与列表容器高度封顶**：弹窗或面板内的可变列表、日志区、冲突清单与长表单区，必须声明高度约束（优先 `spacing.dialogListMaxHeight` / `spacing.dialogContentMaxHeight` 或 `heightIn(max = ...)`），并优先使用 `LazyColumn` + `VerticalScrollbarAdapter` 避免超高溢出或不可滚动。
4. **安全下限保护**：所有可缩放窗口、侧栏、分栏与弹窗都必须设置最小可读宽高下限（参考 `docs/rules/ui-design-contract.md` 的五大核心弹窗基线），防止用户拖至极窄/极矮不可操作。

---

## 五、 百分比优先写入规范（持久化与布局）

1. **持久化唯一合法单位（`0f..1f`）**：桌面主窗体、独立监控窗体、UI Studio 边栏/工具窗口、可拖拽弹窗及内部分栏面板（`VerticalSplitter` / `HorizontalSplitter`）的尺寸与位置持久化字段，**必须统一写入相对于宿主屏幕可用区（`usableBounds`）或直接父容器的归一化百分比（`0f..1f`）**；严禁新增写死 `dp`/`px` 尺寸或绝对坐标的持久化字段。
2. **非法/旧版缓存直接抛弃**：读取持久化缓存时，凡遇到缺失、格式非法、越界（不在 `0f..1f` 或合理区间内）或旧版非百分比字段，**直接抛弃并回退默认百分比值**，不做历史折算兼容。
3. **防抖与零脏标记**：拖拽过程中的百分比持久化须防抖（建议 `>= 300ms`），且绝不触发工程业务脏标记（`isDirty`）。
4. **布局百分比优先**：多栏与自适应容器布局优先使用 `Modifier.weight(...)`、`fillMaxWidth(fraction)`、`fillMaxHeight(fraction)` 或 `BoxWithConstraints` 比例计算；仅固定窄控件（按钮高度、图标、表单固定标签列、分割线厚度）使用语义 Token `dp`。

---

## 六、 `spec-verifier` 交付前必检清单（分级判定）

校验本次新增或修改的 `.kt` 文件时，逐项核验：

| 检查维度 | 等级 | 违规判定条件 | 修复建议 |
| :--- | :---: | :--- | :--- |
| 图标尺寸 | `Blocker` | 误将容器 Token（`iconButtonMicroSize`/`iconButtonCompactSize`/`iconButtonStandardSize`/`iconButtonLargeSize`）作为 `Icon(` 的 `size` | 替换为对应的 `icon*Size`（如 `iconDisplaySize`、`iconLargeSize`） |
| 图标尺寸 | `Blocker` | 新增/修改的 `Icon(` 使用 `< 12.dp`（如 `10.dp`/`11.dp`）或非标字面量（如 `13.dp`/`15.dp`/`19.dp`） | 抬升并替换为 `spacing.iconBadgeSize` / `iconInlineSize` / `iconCompactSize` / `iconStandardSize` 等标准 Token |
| 图标尺寸 | `Blocker` | 业务代码裸调原生 `IconButton` 或通过 `.size/.width/.height` 覆写 `AppIconButton` 外框 | 统一改为 `AppIconButton(tier = ...)` |
| 图标尺寸 | `Warning` | 新增/修改的 `Icon(` 裸写 `.dp` 字面量未引用 `LocalAppSpacing.current` 且不在第三章例外清单内 | 收口至 `AppSpacing.kt` 对应阶梯 Token |
| 图标尺寸 | `Warning` | 新增/修改的 `Icon(` 省略 `modifier = Modifier.size(...)` 隐式使用 Material 默认 `24.dp` | 显式声明 `Modifier.size(spacing.iconXLargeSize)` 或对应阶梯 Token |
| 宽高限制 | `Blocker` | 自定义 `Dialog` 未显式声明 `DialogProperties(usePlatformDefaultWidth = false)` | 补充 `properties = DialogProperties(usePlatformDefaultWidth = false)` |
| 宽高限制 | `Warning` | 可变容器/弹窗/面板直接写死超大固定宽高（无比例 Token、无 `min`/`max`/`coerceIn` 钳位） | 改为视口百分比 Token 或 `coerceIn` / `widthIn` / `heightIn` 钳位 |
| 宽高限制 | `Warning` | 可变列表/日志/表单滚动区缺少最大高度限制（如 `dialogListMaxHeight` / `dialogContentMaxHeight` / `heightIn(max = ...)`） | 补充最大高度约束并优先使用 `LazyColumn` |
| 百分比写入 | `Blocker` | 新增持久化字段将窗口/弹窗/分栏尺寸或坐标以绝对 `dp`/`px` 写入缓存或配置文件 | 改为归一化百分比 `0f..1f`（相对 `usableBounds` 或直接父容器） |
| 百分比写入 | `Blocker` | 百分比缓存读取逻辑未对缺失/越界/旧版非百分比字段执行抛弃回退 | 增加合法性校验，非法时直接抛弃并回退默认百分比 |
| 百分比写入 | `Warning` | 新写多栏/响应式布局未使用 `weight` / `fillMaxWidth(fraction)` / `BoxWithConstraints` 而用硬编码宽度拼凑 | 改为比例分配 + 最小/最大安全边界钳位 |
