---
id: slot_game_ui_spec
name: Slot 游戏工业级 UI 构建与全套项目排版规范
description: 专业的 Slot（老虎机/轮盘）游戏全生命周期 UI 架构与排版工程指南。深入阐述底层框架代码已实现的核心功能、UI 契约命名与代码自动识别绑定机制，涵盖 spinBtn（SPIN/STOP双态急停）、autoSpinBtn（自动旋转与局数弹窗）、activityBtn（Gift优惠券系统与抵扣下注）、StakeView（通用步进器与总注额联动）、SlotItem（变暗控制器与落地冲击回弹动效）、JackpotView（靠边悬浮奖池）及全套配套弹窗。
triggers:
  - 创建界面
  - 生成界面
  - 排版
  - 自动排版
  - 生成视图
  - 布局
  - spec
  - 规范
  - 组装
  - 老虎机
  - slot
  - slot游戏
  - 轮盘
  - 转轴
  - 创建slot
---

# Slot 游戏工业级 UI 构建与全套项目排版规范

## 1. 核心定位与职责边界 (Scope & Responsibilities)

本规范专职于 **工业级 Slot（老虎机/轮盘）游戏的 UI 结构拓扑、契约命名、组件类型映射、控制器状态机及动效装配规范**，使 UI Studio 产出的布局可与底层运行框架（`PlayExecLogic`、`PlayConfigLogic`、`BaseSlotView`、`BaseSlotItem` 等）实现无缝自动识别与事件绑定。

- **职责范围**：Slot 游戏全套 14 类页面与组件的节点层级、契约命名、`UIBlockType` 与 `properties` 配置、JSON 控制器/动效定义、以及自底向上的标准装配流水线。
- **职责外边界**：不承担设计参考图像素级切割与脚本测量流程（参考图拆解由 `reference_ui_reconstruction` 承载），亦不硬编码任何特定美术稿的物理像素尺寸。

---

## 2. 输入输出与确定性契约 (Contract & Invariants)

1. **相对尺寸与弹性布局契约**：
   - 全套页面、组件与图元的物理宽高和坐标位置完全依据当前具体游戏的美术设计稿与视口基准分辨率（横屏或竖屏）动态确定，各图元通过相对关联（如 `width-width`、`height-height`、居中 `center-center`、底部 `bottom-bottom` 等）实现弹性适配。
2. **组件类型与 `properties` 装配契约**：
   - 调用 `edit_view_layout` 时，图元 `type` 仅允许从以下 20 个合法基础组件类型中选取，并在创建或更新图元时同步装配对应的 `properties` 配置对象。
3. **外部参考缺省自主推断契约**：
   - 具体的设计参考图拆解流程或外部工程示例仅在实际存在且可读时作为补充参考加载；缺失时直接依据本规范的 14 个标准布局拓扑与契约命名自主完成结构化设计并推进闭环。

---

## 3. 标准流水线与核心组件体系 (Lifecycle & Workflow Pipeline)

### 一、 全局基础组件类型枚举 (`UIBlockType` 唯一合法集合) 与 Properties 高级配置体系

调用 `edit_view_layout` 时，每个图元的 `type` 字段**仅允许从以下 20 个基础组件类型中选取**。
**全量 20 个基础组件均全面支持挂载专属高级配置 `properties`**。在排版时，除了基础几何坐标 (`x, y, width, height`) 外，智能体必须**自动识别图元的业务角色与玩家个性化需求，精准挂载和修改对应的 `properties`**。

#### 全量基础组件类型与 Properties 映射全景表

| 基础组件类型 (`type`) | 属性模型 (`properties`) | 核心默认属性与工业级出厂规范 | 玩家/策划意图自动识别场景 |
| :--- | :--- | :--- | :--- |
| **`LIST`** | `ListProperties` | **`autoResizeItem: true`**（默认自动等比铺满）<br>**`lineGap: 0, columnGap: 0`**（默认行列间距为 0）<br>`listLayout: "SingleRow" \| "SingleColumn" \| "FlowHorizontal" \| "FlowVertical" \| "Pagination"`<br>`lineCount: 0, columnCount: 0`（0 为自适应）<br>`defaultItem: ""`（绑定的子项独立页面模板）<br>`overflow: 2 (Scroll), scrollType: 1 (Vertical)`<br>`align: "left", verticalAlign: "top"`<br>`selectionMode: "None" \| "Single" \| "Multiple"` | • 列距/行距调整（如“间距 6px” $\rightarrow$ `columnGap: 6`）<br>• 单屏显示几行/几列（如“可见 3 行” $\rightarrow$ `lineCount: 3`）<br>• 滚动方向与折行（如“单行横排” $\rightarrow$ `SingleRow`）<br>• 子项单页模板绑定（`defaultItem`）<br>• 单选/多选模式切换 |
| **`BUTTON`** | `ButtonProperties` | `text: ""`（按钮默认文案）<br>`downEffect: 1`（按压视觉反馈：`0: 无, 1: 滤镜变暗, 2: 向心缩放`）<br>`downEffectValue: 0.8f`（缩放系数如 `0.92f`，变暗系数如 `0.8f`）<br>`mode: "Common"`（交互模式：`"Common"` 普通, `"Check"` 勾选, `"Radio"` 单选互斥）<br>`sound: ""`（点击音效名）<br>`isMultiState: false`（是否生成多状态切图） | • 按钮点击缩放/变暗效果<br>• 单选/复选按钮模式<br>• 按钮文案与按键音效指定 |
| **`VIEW`** | `ViewProperties` | `clipOverflow: false`（是否裁剪溢出内容）<br>`layoutType: "none"`（布局模式：`"none"` 绝对定位, `"horizontal"` 横向一维流, `"vertical"` 垂直一维流）<br>`gap: 0`（一维流元素间隙）<br>`flexWrap: false`（横向一维流是否折行）<br>`justifyContent: "flex-start"`（主轴对齐：`"flex-start"`, `"center"`, `"flex-end"`, `"space-between"`, `"space-around"`）<br>`alignItems: "flex-start"`（交叉轴对齐：`"flex-start"`, `"center"`, `"flex-end"`, `"stretch"`）<br>`overflow: 0 (Visible) \| 1 (Hidden) \| 2 (Scroll)`<br>`scrollType: -1 (None) \| 0 (H) \| 1 (V) \| 2 (Both)`<br>`backgroundColor: ""`（背景色十六进制 HEX） | • 容器流式横向/纵向排布<br>• 自动居中对齐/两端分散对齐<br>• 容器是否裁剪/滚动<br>• 容器背景纯色填充 |
| **`PROGRESS_BAR`** | `ProgressBarProperties` | `max: 100.0`, `value: 50.0`<br>`titleType: "Percent"`（展示模式：`"Percent"` 百分比, `"ValueAndMax"` 当前/最大值, `"Value"` 纯数值, `"None"` 不显示） | • 进度条初始进度与最大值<br>• 进度文案格式（百分比 vs 当前/总量） |
| **`SLIDER`** | `SliderProperties` | `min: 0.0`, `max: 100.0`, `value: 50.0`<br>`step: 1.0`, `wholeNumbers: true`（是否仅取整数） | • 滑动条数值范围与步长<br>• 是否允许浮点数滑动 |
| **`COMBO_BOX`** / **`POPUP_MENU`** | `ComboBoxProperties` | `items: []`（选项文本列表）<br>`selectedIndex: 0`（默认选中项索引）<br>`visibleItemCount: 5`（下拉展开最大可见项数） | • 下拉菜单选项列表与默认选项<br>• 菜单展开行数 |
| **`LOADER`** | `LoaderProperties` | `url: ""`（装载的资源 URL 或相对路径）<br>`fill: "none"`（缩放模式：`"none"`, `"scale"`, `"scalefree"`, `"scalenoborder"`, `"scalematchheight"`, `"scalematchwidth"`）<br>`clip: false`（视口边缘裁剪）<br>`align: "center"`, `verticalAlign: "middle"` | • 动态装载切片缩放填充模式<br>• 居中对齐与裁剪 |
| **`SPINE`** | `SpineProperties` | `animationName: "idle"`（默认播放动画名）<br>`skinName: "default"`（骨骼皮肤名）<br>`loop: true`（是否循环播放）<br>`timeScale: 1.0f`（播放速度倍率） | • 骨骼动画名（如 "win", "idle", "attack"）<br>• 循环播放控制与动画倍速 |
| **`TEXT`** | `TextProperties` | `text: ""`（静态文本内容）<br>`fontSize: 14`, `color: "#FFFFFF"`<br>`bold: false`, `italic: false`, `underline: false`<br>`align: "left"` (`"left"`, `"center"`, `"right"`)<br>`verticalAlign: "top"` (`"top"`, `"middle"`, `"bottom"`)<br>`singleLine: false`, `ubb: true`<br>`autoSize: "none"` (`"none"`, `"both"`, `"height"`)<br>`strokeColor: ""`, `strokeWidth: 0f` | • 文本字号与文字颜色 HEX<br>• 粗体/下划线、水平/垂直居中<br>• 单行限制与文字描边 |
| **`IMAGE`** | `ImageProperties` | `resizeMode: "STRETCH"` (`"STRETCH"` 普通拉伸, `"NINE_PATCH"` 九宫格)<br>`ninePatchConfig: { left: 0, top: 0, right: 0, bottom: 0 }` | • 边框底图九宫格拉伸边缘保护 |
| **`SCROLL_BAR`** | `ScrollBarProperties` | `fixedGripSize: false`（是否固定滑块大小）<br>`arrowButton: false`（两端是否有微调箭头） | • 滚动条滑块固定与箭头显示 |
| **`INPUT`** | `InputProperties` | `text: ""`, `promptText: ""`（占位灰色提示文案 Placeholder）<br>`fontSize: 14`, `color: "#FFFFFF"`<br>`maxLength: 0`（0 为不限字数）<br>`keyboardType: "Default"` (`"Default"`, `"Number"`, `"Password"`)<br>`restrict: ""`（允许输入的正则表达式规则） | • 输入框占位文本 Placeholder<br>• 最大字数与纯数字/密码键盘 |
| **`GRAPH`** | `GraphProperties` | `shape: "rect"`, `fillColor: ""`, `lineSize: 0`（禁用 `1`，设为 `0` 或 `>= 2`）, `lineColor: ""`, `cornerRadius: 0`, `sides: 4`, `startAngle: 0f` | • 矢量矩形/圆角矩形/正多边形底板与描边绘制 |
| **`GROUP`** | `GroupProperties` | `groupLayout: 0`, `columnGap: 0`, `lineGap: 0`, `autoSizeDisabled: false`, `excludeInvisibles: false`, `mainGridIndex: -1`, `mainGridMinSize: 50` | • 逻辑分组与自动流式排版容器（对齐 `GGroup`） |
| **`MOVIE_CLIP`** | `MovieClipProperties` | `url: ""`, `frame: 0`, `interval: 100`, `playing: true`, `repeatDelay: 0`, `swing: false`, `timeScale: 1.0f`, `color: "#FFFFFF"` | • 序列帧播放动画（对齐 `GMovieClip`） |
| **`FLEXBOX`** | `FlexboxProperties` | `layoutType: "horizontal"`, `gap: 0`, `flexWrap: false`, `alignItems: "flex-start"`, `justifyContent: "flex-start"`, `backgroundColor: ""`, `clipOverflow: false` | • 一维/换行 Flex 弹性流式排版容器（对齐 UIFactory `flexbox`） |
| **`LABEL`** | `LabelProperties` | `title: ""`, `titleColor: "#FFFFFF"`, `titleFontSize: 16`, `icon: ""`, `editable: false`, `color: "#FFFFFF"` | • 带标题文本与图标的图文标签（对齐 `GLabel`） |
| **`TREE`** | `TreeProperties` | `indent: 20`, `clickToExpand: 0`, `listLayout: "SingleColumn"`, `lineGap: 0`, `columnGap: 0`, `defaultItem: ""`, `selectionMode: "Single"`, `selectionController: ""`, `autoResizeItem: true`, `align: "left"`, `verticalAlign: "top"` | • 层级缩进与折叠展开树形列表（对齐 `GTree`） |
| **`SHADER_GRAPH`** | `ShaderGraphProperties` | `renderOrder: 0`, `shaders: []`, `vectors: {}`（矢量项 `lineSize` 同样禁用 `1`） | • Shader 特效容器与着色器参数挂载（对齐 UIFactory `shadergraph`） |

> 📌 **【组件属性装配铁律】**：图元在创建或修改时，智能体**除基础几何与素材绑定外，必须主动为其装配对应的 `properties`**；当用户提出具体排版或样式需求时，**必须自动识别并转化为对应组件 `properties` 字段的修改**！

---

## 二、 整体架构需在 UI 上制作的 14 个完整布局全景清单

搭建一个生产级完备的 Slot 游戏，需要在 UI Studio 中制作以下 **14 个核心页面与独立组件**：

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
│    ├── 4. SlotGameView (转轴主显示容器: 游戏名外框 + 播报文本 + 横向多列 list + 连线层)
│    ├── 5. SlotListItem (单列滚动列模板: 垂直 list 虚拟循环滚动)
│    ├── 6. SlotItem (符号原子模板: c1双态控制器 + icon + 变暗遮罩 + 可选 spine[无动画文件可不创建；若创建必须 visible=false（可配合画布隐藏 isVisible=false）] + t2落地回弹)
│    └── 14. LineGraphics (矢量连线画布容器)
│
├── 3. 控制台与步进调节器 (Controls & Stake System)
│    ├── 7. BottomView (控制台: Spin主按键 + AutoSpin + winText + totalBetText + 调节器)
│    ├── 8. StakeView (通用步进调节器组件: 承载 lineStake 与 betStake)
│    ├── 9. SymbolBtn (微调加减按钮组件: 减号 / 加号)
│    └── 11. ActivityButton (Gift 优惠券/活动按钮: 礼品图标 + c1双态可用/抵扣文本)
│
├── 4. 悬浮奖池玩法 (Jackpot System)
│    └── 10. JackpotView (界面空白处靠边悬浮: 宝箱晃动动效 t0 + ProgressBar + 张数角标)
│
└── 5. 配套弹窗与结算视窗 (Windows & Overlays Ecosystem)
     ├── 12. CouponWindow (Gift 优惠券选择弹窗: c1/c2控制器 + 优惠券列表 + 总额统计)
     ├── 13. CouponItem (单张优惠券列表项: Check模式单选框 + 面值 + 门槛 + 张数)
     ├── WinTip (即时行赢分提示浮层: 局部坐标冒泡淡出动效 t0)
     ├── WinWindow (大奖全屏结算弹窗: 全屏遮罩 + 大数字跳动 + 金币动效)
     ├── FreeSpinView (免费游戏过渡与结算视图: c1双态进入/结算 + 次数播报)
     ├── FreeSpinAdd (免费次数追加提示: "+X FREE SPINS" 悬浮横幅)
     └── HelpWindow (规则与赔率说明窗口: 关闭按键 + 赔率表 Paytable 与连线图 Lines)
```

---

## 三、 核心旋转组件深度规范与代码自动绑定 (`spinBtn` / `SpinBotton`)

### 1. 样式组成与内部图元节点
`spinBtn`（或组件 `SpinBotton`）是玩家操作权重最高的按键，其内部由以下结构组成：
- **底板与光晕 (`n0` / 背景)**：大圆形或胶囊形态的金属/宝石质感底座；
- **动态图标槽 (`icon`，`LOADER`)**：负责根据状态显示不同的图标纹理；
- **提示文本 (`title`，`TEXT`)**：在自动旋转或急停状态下展示辅助说明（如 `"UNTIL STOP"`、`"STOP"`）。

### 2. 控制器 (Controllers) 规范
- **状态控制器 `c1`**（写入节点 `controllers` JSON 数组）：**强制定义为双页控制器**
  - **`c1 = 0` (SPIN 待机态)**：显示旋转初始图标；
  - **`c1 = 1` (STOP 旋转中态)**：通过控制器绑定切换为停止（STOP）图标；
- **交互状态**：由 `BUTTON` 图元的 `ButtonProperties`（`downEffect` / `mode`）及按钮四态（`up`, `down`, `disabled`）控制。

### 3. 底层代码实现的功能与自动识别绑定
底层 `PlayExecLogic` 模块已封装完备的状态机逻辑，在初始化时自动通过 `getChild("spin")` 或 `getChild("spinBtn")` 捕获该节点：
- **自动绑定点击事件**：无需手动挂载回调，框架自动监听点击并分发 `onSpinClick()`；
- **启动旋转与自动变身 STOP**：点击触发旋转后，框架自动调用 `onChangeSpinText(1)`，将 `spinBtn.c1` 切换为 `1`，视觉上瞬间从 **SPIN** 变为 **STOP**；
- **提前急停机制 (Skill Stop)**：转轴正在高速巡航时，若玩家再次点击已变为 STOP 的按键，框架捕获该事件并立刻调用 `stopRollSlot()`，驱动滚轴按序紧急刹车落地；
- **复位与结算**：当所有滚轴急停落地并完成连线结算后，框架自动调用 `onChangeSpinText(0)`，将控制器切回 `0`，图标平滑恢复为 **SPIN** 待机态；
- **余额不足与禁用保护**：当玩家余额低于当前总注额时，框架自动将 `spinBtn` 置为 `disabled` 状态，防止非法请求。

---

## 四、 自动旋转系统与局数选择弹窗 (`autoSpinBtn` / `PopupMenu`)

### 1. 自动按键布局与样式 (`AutoSpin`，`BUTTON`)
- **节点结构**：外框底图 (`n0`) + 文本标签 (`title`，`TEXT`，默认文本 `"Auto Spin"`)；
- **角标/剩余次数提示**：支持在文本或微标上动态刷新剩余局数。

### 2. 自动旋转局数选择弹窗/菜单 (`PopupMenu` / `AutoSpinWindow`)
当点击 `autoSpinBtn` 时，底层自动弹出的局数配置视窗结构：
- **局数选择按钮组 (Button List)**：提供标准预设档位按键（如 `10`, `20`, `50`, `100`, `UNTIL STOP (无限次)`）；
- **高级停止条件选项 (可选)**：
  - 单次赢分超过特定额度时停止；
  - 余额增加/减少超过特定阈值时停止；
  - 触发免费游戏 (Free Spin) 时自动停止。

### 3. 底层代码实现的功能与自动识别绑定
底层 `PlayExecLogic.initPopupMenu()` 自动为 `autoSpinBtn` 建立全生命周期交互：
- **点击自动呼出选择菜单**：点击 `autoSpinBtn` 自动唤起预设局数弹窗；
- **局数选定与巡航启动**：玩家点击某个局数后，框架自动将数值写入 `gameData.autoBetCount` 并启动自动连转流水线；
- **实时倒计时与数字刷新**：每局结算时，框架自动调用 `onUpdateAutoCount()`，将剩余局数（如 `"Auto (18)"`）实时刷新到 `autoSpinBtn.title` 上；
- **一键终止自动巡航**：自动旋转进行中，`autoSpinBtn` 处于激活高亮态，玩家随时再次点击该按钮，框架立即执行 `onStopAutoSpin()`，本局结束后平滑退出自动模式。

---

## 五、 Gift 优惠券系统深度规范 (`activityBtn` / `CouponWindow` / `CouponItem`)

成熟商业 Slot 游戏均具备优惠券/免费投注券（Gift/Coupon）抵扣下注功能，底层框架 `PlayExecLogic.initCouponsMenu()` 已完整实现了数据驱动与抵扣下注闭环。

### 1. 控制台入口组件布局 (`ActivityButton`，挂载于 `BottomView`)
- **节点结构**：
  - 礼包/优惠券图标 (`n7`) + 折叠展开状态指示箭头 (`n6`)；
  - 标题标签 (`n1`，`TEXT`)：静态展示 `"Gift "`；
  - 动态状态文本 (`title` / `n10`，`TEXT`)；
- **控制器 `c1`（双态切换）**：
  - **`c1 = 0 (未选优惠券)`**：显示可用礼金余额文本（如 `"BAL 99000 Available"`）；
  - **`c1 = 1 (已选优惠券)`**：显示当前抵扣面值文本（如 `"[color=#ff0000]-10Ksh[/color]"`）。

### 2. 优惠券管理弹窗布局 (`CouponWindow`)
- **控制器体系（JSON `controllers` 数组）**：
  - **`c1`**：双页 `["没有优惠卷", "有优惠卷"]`（`0`: 无券显示空状态文本，`1`: 有券显示滚动列表）；
  - **`c2`**：四页 `["获取更多", "使用投注劵", "使用抵用券", "停止使用"]`（联动控制底部大按钮的图标与行为）；
  - **`c3`**：双页 `["竖版", "横版"]`（自适应横竖屏关闭按钮坐标）；
- **内部节点结构**：
  - 背景底图外框 + 关闭按钮；
  - 优惠券滚动列表 (**`list`，`LIST`**，默认项模板为 `CouponItem`)；
  - 空状态提示文本（`"Currently no available gifts."`，受 `c1=0` 联动）；
  - 优惠券总额统计文本（`"Total: KES 5000"`）；
  - 底部操作大按钮（受 `c2` 联动切换）。

### 3. 优惠券列表项组件布局 (`CouponItem`)
- **组件类型**：`BUTTON`（在 `ButtonProperties` 中设置 `mode: "Check"` 单选勾选模式）；
- **节点结构**：
  - 背景底板 + 选中单选框 (`n4`) + 绿色对勾图标 (`n9`，选中时显示)；
  - 优惠券面值大文本 (`title`，如 `"500"`) + 货币单位文本（如 `"KSH"`）；
  - 拥有张数文本（`"Amount: {num=12}"`）；
  - 使用门槛限制说明文本（`"On Stakes of {num=10} or More"`，受 `c1=1` 联动显示）。

### 4. 底层代码实现的功能与自动识别绑定
- **自动检测与入口刷新**：框架登录后自动拉取玩家背包优惠券数据，自动计算可用礼金并刷新 `activityBtn` 上的显示；
- **点击自动弹出弹窗**：点击 `activityBtn` 自动实例化并弹出 `CouponWindow`；
- **单选互斥与门槛校验**：列表中每个 `CouponItem` 互斥单选，当玩家勾选某张券时，框架底层 `onUseActivity()` 自动比对当前注额是否满足门槛；若满足，自动将下注额标记为优惠券抵扣；
- **下注抵扣与回显联动**：选定后，`activityBtn` 自动切为 `c1=1`，以醒目红字显示抵扣金额；在发送下注协议时自动附加优惠券 ID，实现零现金扣除下注！

---

## 六、 通用步进调节器组件深度规范 (`StakeView` / `SymbolBtn`)

### 1. 组件内部结构与节点命名
线数调节器 (`lineStake`) 与单注调节器 (`betStake`) **强制统一复用标准的通用步进组件 `StakeView`**：
- **底板背景 (`n0`，`IMAGE` 或 `VIEW`)**：外框底座；
- **标题标签 (`n1`，`TEXT`)**：标识调节维度（由实例属性动态赋为 `"Line"` 或 `"BET"`）；
- **当前数值文本 (`title`，`TEXT`)**：居中大号加粗文本，显示当前挡位数值（如 `"20"`, `"1"`）；
- **减少按钮 (`leftBtn` / `n5`，`BUTTON`)** 与 **增加按钮 (`rightBtn` / `n4`，`BUTTON`)**：复用微调按键模板 `SymbolBtn`。

### 2. 底层代码实现的功能与自动识别绑定
底层 `PlayConfigLogic` 模块在初始化时自动通过 `getChild("betStake")` 与 `getChild("lineStake")` 捕获组件：
- **档位数组自动挂接**：框架根据服务端下发的注额梯阶配置 `betChange: ValueSwitcher` 与线数梯阶配置 `linesChange: ValueSwitcher`；
- **点击加减自动步进与边界置灰**：
  - 点击 `rightBtn`，框架自动切换到下一个更高的档位；若已达最高档，框架自动将 `rightBtn` 置灰禁用 (`enabled = false`)；
  - 点击 `leftBtn`，框架自动切换到上一个更低的档位；若已达最低档，框架自动将 `leftBtn` 置灰禁用 (`enabled = false`)；
- **实时联动计算总下注额**：每当线数或单注发生变动，框架自动触发 `onUpdateTotalBet()`：
  $$\text{总注额} = \text{单注 (bet)} \times \text{线数 (lines)}$$
  并自动将计算好的格式化总注额实时刷新到控制台主界面上的 **`totalBetText`**（`GRichTextField`）中，实现完全零代码的自动化数据联动！

---

## 七、 符号原子组件全状态机与落地冲击动效 (`SlotItem`)

### 1. 节点结构与分层拓扑
- **底层图标槽 (`icon`，`LOADER` 或 `IMAGE`)**：居中展示静态符号切片纹理；
- **中层变暗遮罩 (`n1`，矩形遮罩图元)**：黑色半透明矩形，受 `c1` 控制器驱动；
- **顶层骨骼特效 (`spine` / `skeleton`，`SPINE`，可选/条件隐藏节点)**：中奖高光动画层，须严格遵守以下两条硬性规范：
  1. **未提供 Spine 动画文件时可不创建**：构建 `SlotItem` 面板时，若未提供 Spine 骨骼动画文件（如 `.json` / `.skel` / `.atlas` 等资产），**`spine` (`type = "SPINE"`) 模块可以不用创建**，仅保留 `icon`（`LOADER` 或 `IMAGE`）与 `n1` 变暗遮罩即可；
  2. **即使创建了也必须设导出初始不可见（`visible: false`）**：若为了预留结构契约而创建了 `spine` (`type = "SPINE"`) 节点（在未提供 Spine 动画文件或尚未触发中奖时），**必须在创建时显式设置 `visible: false`**，控制游戏运行时初始隐藏导出（与右侧属性「可见性」对应）；若同时需在 UIForge 画布与预览渲染中隐藏空白占位框、避免遮挡静态 `icon`，可额外设置编辑器专属的 `isVisible: false`（图层眼睛开关，仅作用于本程序编辑器，不影响导出）。

### 2. 控制器与动效契约
- **状态控制器 `c1`**（JSON `controllers`）：双页 `["正常", "变暗"]`（`0` 正常态，`1` 变暗态）；
- **动效 `t0`**（JSON `transitions`）：缩放呼吸微动效（Scale 1.0 $\rightarrow$ 0.9 $\rightarrow$ 1.0）；
- **动效 `t2`（落地回弹冲击动效，JSON `transitions`）**：定义 `XY` 轴微小下沉并快速弹起归位（模拟真实物理重力撞击底座的回弹感）。

### 3. 底层代码实现的功能与自动识别绑定
`SlotItem` 继承自框架基类 `BaseSlotItem`，框架在滚轴转动与结算周期内自动调用其生命周期钩子：
- **急停落地物理冲击 (`playLandingAni`)**：当单列滚轴急停落地的那一瞬间，框架自动触发该列所有符号的 `playLandingAni()`，调用动效 **`t2`** 播放下沉微弹跳，呈现拳拳到肉的机械击打声画质感；
- **中奖高亮与骨骼自动播放 (`showWin`)**：待机态下 `spine`（若存在）游戏运行时属性始终保持初始不可见（`visible = false`；编辑器图层眼睛可按需配合 `isVisible = false` 在画布隐藏占位框）。当判定本局某条线中奖时，中奖线上的符号自动触发 `showWin()`：仅当实际存在 Spine 动画文件时，框架才隐藏静态 `icon`、将 `spine` 运行时设为可见（`visible = true`）并循环播放炫酷的骨骼动画或粒子光效；若未提供 Spine 动画文件（节点已省略或保持 `visible = false`），则保持 `spine` 不可见或省略，仅高亮展示静态 `icon`；
- **未中奖暗态压暗 (`dark`)**：同时，所有未中奖的陪衬符号自动触发 `dark()`：框架自动将其控制器切为 `c1 = 1`，呼出黑色半透明遮罩 `n1`，使未中奖区域整体压暗，强力聚焦中奖路线！
- **重置复原 (`resetUI`)**：新一局开始时，框架自动调用 `resetUI()`，切回 `c1 = 0`，恢复隐藏 `spine`（游戏运行时 `visible = false`；不影响编辑器图层 `isVisible`）、显示静态 `icon`，回归纯净待机态。

---

## 八、 核心转轴主视口与矢量中奖连线 (`SlotGameView` / `LineGraphics`)

### 1. 结构与节点规范
- **游戏标题外框 (`name` / `title`，`IMAGE`)**；
- **状态播报文本框 (`msgInfo` / `winLineTextField`，`TEXT`)**：居中横跨于转轴上方，富文本格式；
- **横向多列转轴列表 (`list`，`LIST`)**：
  - **工业级标准属性默认值**：
    - **`listLayout: "SingleRow"`**（单行横排多列）
    - **`autoResizeItem: true`**（默认自动等比铺满容器）
    - **`lineGap: 0, columnGap: 0`**（默认行列间距为 0，若有具体视觉留白需求则动态调整 `columnGap`）
    - **`columnCount: 5`**（5列标准转轴）
    - **`overflow: 1`**（`"Hidden"`，严格裁剪超出轮盘框体的内容）
    - **`scrollType: -1`**（不可触控随意乱划滚动）
    - **`defaultItem: "SlotListItem"`**（必须绑定单列独立页面模板！）
  - **【两层嵌套与列表项独立性强制红线】**：
    - **严禁**为了直接铺设 15 个符号而在 `SlotGameView.list` 中绕过 `SlotListItem` 改为 `listLayout: "FlowHorizontal"` + `defaultItem: "SlotItem"`；
    - 必须保持 `SlotGameView.list`（`SingleRow`, `columnCount: 5`, `defaultItem: "SlotListItem"`, `listItems` 填 5 个空占位 `{}` 或 `{ "url": "SlotListItem" }`）➔ `SlotListItem.list`（`SingleColumn`, `lineCount: 3`, `defaultItem: "SlotItem"`, `listItems` 填 3 个符号图标）的两层嵌套结构；
    - 多层嵌套 `LIST` 保持各层 `listItems` 独立展开、不跨层透传覆盖。
- **矢量连线画布 (`linePanel`，`VIEW`，设置 `targetPageId: "LineGraphics"`)**：挂载于转轴列表正上方。

> 📌 **【转轴职责单一边界】**：`SlotGameView` 专职承载滚轴列表 `list`、连线层 `linePanel` 与状态播报文本；`bonusProgress`、活动礼盒、奖池宝箱等玩法挂件按独立职责剥离为 `JackpotView` 或独立活动组件，直接挂载于主场景 `Scene / Main` 的视口空白边缘。

### 2. 单列垂直滚动模板标准属性规范 (`SlotListItem`)
- **内部垂直滚动列表 (`list`，`LIST`)**：
  - **工业级标准属性默认值**：
    - **`listLayout: "SingleColumn"`**（单列垂直排布）
    - **`autoResizeItem: true`**（默认子项自动铺满列宽）
    - **`lineGap: 0, columnGap: 0`**（默认子项紧密贴合）
    - **`lineCount: 3`**（可见 3 行标准符号高度）
    - **`overflow: 2`**（`"Scroll"`，物理滚动视口）
    - **`scrollType: 1`**（`"Vertical"`，垂直无限循环滚动）
    - **`defaultItem: "SlotItem"`**（必须绑定单符号独立原子模板！）

### 3. 底层代码实现的功能与自动识别绑定
底层 `BaseSlotView` 自动接管连线逻辑：
- **矢量折线动态绘制**：中奖结算时，框架自动读取中奖线配置与当前中奖索引，在 `linePanel` 表面通过矢量绘图 API 以亮色（如青色 `#40ffff`、高光描边）瞬间绘制出贯穿各轴符号中心点的中奖折线；
- **轮播中奖线与文案播报**：若同时中多条线，框架自动启动轮播计时器，每隔 1~2 秒切换高亮一条中奖线，并自动在 `winLineTextField` 上实时更新文本：`"You won line 3 !"`，直至下一次旋转开始。

---

## 九、 悬浮奖池体系规范 (`JackpotView` / `BonusBtn`)

### 1. 视口排布与人机工程学
- **排布特征**：定位于转轴外部的界面空白安全区（如右上角或左上角）；
- **安全区契约**：与核心滚轴主矩阵及顶栏状态文本保持清晰无重叠的呼吸间距，形成边缘悬浮布局。

### 2. 页面结构规范与动效 (`JackpotView`)
内部包含奖池入口按钮 **`BonusBtn`**（`BUTTON`）：
- **宝箱/奖池图标 (`n0`)**：居中展示切片，挂载常驻微晃动过渡动效 **`t0`**（自动循环播放位移下沉与角度微倾斜动效，吸引玩家注意力）；
- **奖池收集进度条 (`n6`)**：采用 **`PROGRESS_BAR`**（`ProgressBar`），实时呈现当前奖池蓄水进度（`value / max`）；
- **收集角标 (`n8`, `n9`)**：显示玩家当前积攒的抽奖券张数或奖池等级倍数文本。

---

## 十、 配套弹窗与结算视窗生态规范 (Windows & Overlays)

### 1. 即时行赢分提示浮层 (`WinTip`)
- **功能**：小额或单线中奖时，在对应中奖连线位置浮现冒出的即时赢分气泡；
- **结构**：大号高亮描边数值文本框，挂载透明度淡出动效 `t0`（Alpha 0 $\rightarrow$ 1 $\rightarrow$ 漂移淡出）。

### 2. 大奖结算全屏弹窗 (`WinWindow`)
- **功能**：触发 Big Win / Mega Win / Super Win 等大额奖励时的全屏高潮结算界面；
- **结构**：全屏半透明暗色背景遮罩 + 大号位图字体动态跳动文本 + 金币爆发动效。

### 3. 免费游戏过渡与结算视图 (`FreeSpinView` / `FreeSpinAdd`)
- **双状态控制器 `c1`**（JSON `controllers`）：双页 `["进入", "结算"]`；
- `c1=0 (进入)`：展示获得的免费旋转总次数，提示用户点击开始；
- `c1=1 (结算)`：展示免费游戏累积赢得的总金币，提示用户结算领取；
- 确认大按钮（`Play Now` / `Claim`），挂载入场平活动效 `t0`。
- `FreeSpinAdd`：免费模式中再次命中 Scatter 时的 "+X FREE SPINS" 悬浮奖励横幅。

### 4. 规则与赔率说明窗口 (`HelpWindow`)
- 全景外框 + 关闭按键 + 垂直滚动容器（`VIEW`，设置 `overflow: 2 (Scroll)` 与 `scrollType: 1 (Vertical)`，内部放置赔率表 Paytable 与连线走势图 Paylines 的 `IMAGE`/`TEXT`/`LIST` 节点）。

---

## 十一、 顶部状态栏 (`TopView` / `topBar`) 组件契约

主舞台顶层实例名为 **`topBar`**，独立页面名为 **`TopView`**：
| 契约节点 `id` | 强制 `type` | 说明与结构要求 |
| :--- | :---: | :--- |
| **`balanceText`** | **`TEXT`** | 玩家当前可用金币/余额文本（若有底板切图，底板为 `balanceBar`，`balanceText` 必须为 **`TEXT`**） |
| **`backBtn`** | **`BUTTON`** | 返回退出大厅按键 |
| **`menuBtn`** | **`COMBO_BOX`** 或 **`BUTTON`** | 下拉菜单按键（包含静音、帮助、历史记录等） |
| **`depositBtn`** | **`BUTTON`** | 充值/商城入口按键 |
| **`list`** | **`LIST`** | 顶部常驻活动、礼物或跑马灯入口列表 |

---

## 十二、 标准工程化自底向上装配与交付流水线

当在 UI Studio 中构建或修复一个完整的 Slot 游戏项目时，必须遵循**自底向上（Bottom-up）的装配顺序**，所有图元尺寸与坐标均依据当前设计稿进行赋值，保证所有依赖的子组件模板先行就绪，最终完成顶层主场景组装：

0. **第零步（盘点现有工程与素材库）**：
   - 先调用 `get_template` 检查工程内已存在的页面与主场景，并调用 `list_assets` 盘点已入库素材及其 `assetHash` / 实际宽高（若素材缺失或需从设计参考图提取，优先遵循参考图拆解或按需补充素材后再组装）。
1. **第一步（原子组件与微控件）**：
   - 构建 **`SlotItem`**（原子符号模板：含 `icon` 图标、`n1` 变暗遮罩、`c1` 变暗控制器、`t2` 落地冲击动效，以及可选 `spine` 节点——无 Spine 动画文件可不创建；若创建则必须设为 `visible: false`，并可配合画布隐藏 `isVisible: false`）；
   - 构建 **`SymbolBtn`**（微调加减按钮模板）；
   - 构建 **`CouponItem`**（单张优惠券 Check 模板）；
2. **第二步（复合微控件与单列模板）**：
   - 构建 **`StakeView`**（步进调节器模板：含底板、标签、数值、复用 `SymbolBtn` 加减键）；
   - 构建 **`ActivityButton`**（Gift 优惠券按钮模板：含礼品图标、`c1` 双态可用/抵扣文本）；
   - 构建 **`SlotListItem`**（单列滚动模板：含垂直滚动列表 `list` $\rightarrow$ 槽位实例引用 `targetPageId: "SlotItem"`）；
   - 构建 **`LineGraphics`**（矢量连线画布容器）；
   - 构建 **`JackpotView`**（悬浮奖池微标：含 `BonusBtn`、晃动动效 `t0`、收集进度条 `ProgressBar`）；
3. **第三步（核心转轴与控制台）**：
   - 构建 **`SlotGameView`** (或 `"GameView"`，转轴主视口：含横向列列表 `list` $\rightarrow$ 各列实例引用 `targetPageId: "SlotListItem"`，以及连线层 `linePanel`、状态富文本 `msgInfo`)；
   - 构建 **`BottomView`**（控制台：含 Spin、AutoSpin、注额与线数复用 `StakeView`、优惠券复用 `ActivityButton`、总注额与赢分文本）；
   - 构建 **`TopView`**（顶部状态栏）；
4. **第四步（配套弹窗生态）**：
   - 构建 **`CouponWindow`**（Gift 优惠券管理弹窗）；
   - 构建 **`WinTip`**（即时赢分提示浮层）；
   - 构建 **`WinWindow`**（大奖结算弹窗）；
   - 构建 **`FreeSpinView`**（免费游戏过渡与结算视图）；
   - 构建 **`HelpWindow`**（规则与赔率说明窗口）；
5. **第五步（主场景顶层组装）**：
   - 构建 **主场景根页面 (Scene)**：
     - 若为纯静态背景，挂载底层单张 `bg: IMAGE`（模式 A）；若为复合动态背景，挂载 `bg: VIEW` 并设置 `targetPageId: "BgView"`（模式 B）；
     - 挂载 `topBar: VIEW`（`targetPageId: "TopView"`，通栏顶置对齐）；
     - 挂载 `game: VIEW`（`targetPageId: "SlotGameView"`，核心区域居中对齐）；
     - 挂载 `bottom: VIEW`（`targetPageId: "BottomView"`，通栏底置对齐）；
     - 挂载 `jackpot: VIEW`（`targetPageId: "JackpotView"`，定位在转轴外部空白处靠边悬浮）；
6. **第六步（列表预览数据与临时辅助页面清理、持久化与健康诊断）**：
   - 复用组件（`SlotItem`、`SlotListItem`、`StakeView` 等）全工程仅保留 **1 份唯一模板页面**；需要多图标/多文案静态预览效果时，优先通过 `LIST` 的 `listItems` 列表数据填入各行 `icon` / `title` 实现画布与截图静态展开；
   - **转轴两层嵌套与预览红线**：**严禁**为了直接铺设 15 个符号而在 `SlotGameView.list` 中绕过 `SlotListItem` 改为 `listLayout: "FlowHorizontal"` + `defaultItem: "SlotItem"`；必须保持 `SlotGameView.list`（`SingleRow`, `columnCount: 5`, `defaultItem: "SlotListItem"`, `listItems` 填 5 个空占位 `{}` 或 `{ "url": "SlotListItem" }`）➔ `SlotListItem.list`（`SingleColumn`, `lineCount: 3`, `defaultItem: "SlotItem"`, `listItems` 填 3 个符号图标）的两层嵌套结构；多层嵌套 `LIST` 保持各层 `listItems` 独立展开、不跨层透传覆盖；
   - 若为了特定页面效果截图而临时创建了辅助预览页面，**截图完成后必须立即调用 `edit_view_layout(mode="DELETE_PAGE", viewName="...")` 彻底删除，严禁将临时页面残留在工程内**；
   - 立即调用 `save_project` 执行磁盘原子落盘；
   - 调用 `diagnose_view_data` 进行全工程数据完整性断言，确保 `isHealthy == true` 且 0 孤儿节点/0 悬空引用；
   - 按需调用 `compose_page_screenshot` 渲染主场景与关键子视图截图进行最终视觉复核。

---

## 4. 架构物理红线 (Physical Invariants)

- 任何涉及删除既有工程页面、清空资产库或未授权覆盖用户既有自定义布局的操作，必须经用户显式确认或通过破坏性二次确认弹窗放行后方可执行。
