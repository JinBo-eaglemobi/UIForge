# 全局基础组件类型枚举 (`UIBlockType`) 与 Properties 配置映射表

> 适用场景：调用 `edit_view_layout` 创建或修改图元时，确认合法的 `type` 与对应的 `properties` 高级配置字段。

调用 `edit_view_layout` 时，每个图元的 `type` 字段**仅允许从以下 20 个基础组件类型中选取**。
**全量 20 个基础组件均全面支持挂载专属高级配置 `properties`**。在排版时，除了基础几何坐标 (`x, y, width, height`) 外，智能体必须**自动识别图元的业务角色与玩家个性化需求，精准挂载和修改对应的 `properties`**。

| 基础组件类型 (`type`) | 属性模型 (`properties`) | 核心默认属性与工业级出厂规范 | 玩家/策划意图自动识别场景 |
| :--- | :--- | :--- | :--- |
| **`LIST`** | `ListProperties` | **`autoResizeItem: true`**（默认自动等比铺满）<br>**`lineGap: 0, columnGap: 0`**（默认行列间距为 0）<br>`listLayout: "SingleRow" \| "SingleColumn" \| "FlowHorizontal" \| "FlowVertical" \| "Pagination"`<br>`lineCount: 0, columnCount: 0`（0 为自适应）<br>`defaultItem: ""`（绑定的子项独立页面模板）<br>`overflow: 2 (Scroll), scrollType: 1 (Vertical)`<br>`align: "left", verticalAlign: "top"`<br>`selectionMode: "None" \| "Single" \| "Multiple"` | • 列距/行距调整（如“间距 6px” → `columnGap: 6`）<br>• 单屏显示几行/几列（如“可见 3 行” → `lineCount: 3`）<br>• 滚动方向与折行（如“单行横排” → `SingleRow`）<br>• 子项单页模板绑定（`defaultItem`）<br>• 单选/多选模式切换 |
| **`BUTTON`** | `ButtonProperties` | `text: ""`（按钮默认文案）<br>`downEffect: 1`（按压视觉反馈：`0: 无, 1: 滤镜变暗, 2: 向心缩放`）<br>`downEffectValue: 0.8f`（缩放系数如 `0.92f`，变暗系数如 `0.8f`）<br>`mode: "Common"`（`"Common"` 普通, `"Check"` 勾选, `"Radio"` 单选互斥）<br>`sound: ""`（点击音效名）<br>`isMultiState: false`（是否生成多状态切图） | • 按钮点击缩放/变暗效果<br>• 单选/复选按钮模式<br>• 按钮文案与按键音效指定 |
| **`VIEW`** | `ViewProperties` | `clipOverflow: false`（是否裁剪溢出内容）<br>`layoutType: "none"`（`"none"` 绝对定位, `"horizontal"` 横向一维流, `"vertical"` 垂直一维流）<br>`gap: 0`（一维流元素间隙）<br>`flexWrap: false`（横向一维流是否折行）<br>`justifyContent: "flex-start"`（主轴对齐：`"flex-start"`, `"center"`, `"flex-end"`, `"space-between"`, `"space-around"`）<br>`alignItems: "flex-start"`（交叉轴对齐：`"flex-start"`, `"center"`, `"flex-end"`, `"stretch"`）<br>`overflow: 0 (Visible) \| 1 (Hidden) \| 2 (Scroll)`<br>`scrollType: -1 (None) \| 0 (H) \| 1 (V) \| 2 (Both)`<br>`backgroundColor: ""`（背景色十六进制 HEX） | • 容器流式横向/纵向排布<br>• 自动居中对齐/两端分散对齐<br>• 容器是否裁剪/滚动<br>• 容器背景纯色填充 |
| **`PROGRESS_BAR`** | `ProgressBarProperties` | `max: 100.0`, `value: 50.0`<br>`titleType: "Percent"`（`"Percent"` 百分比, `"ValueAndMax"` 当前/最大值, `"Value"` 纯数值, `"None"` 不显示） | • 进度条初始进度与最大值<br>• 进度文案格式（百分比 vs 当前/总量） |
| **`SLIDER`** | `SliderProperties` | `min: 0.0`, `max: 100.0`, `value: 50.0`<br>`step: 1.0`, `wholeNumbers: true`（是否仅取整数） | • 滑动条数值范围与步长<br>• 是否允许浮点数滑动 |
| **`COMBO_BOX`** / **`POPUP_MENU`** | `ComboBoxProperties` | `items: []`（选项文本列表）<br>`selectedIndex: 0`（默认选中项索引）<br>`visibleItemCount: 5`（下拉展开最大可见项数） | • 下拉菜单选项列表与默认选项<br>• 菜单展开行数 |
| **`LOADER`** | `LoaderProperties` | `url: ""`（装载的资源 URL 或相对路径）<br>`fill: "none"`（`"none"`, `"scale"`, `"scalefree"`, `"scalenoborder"`, `"scalematchheight"`, `"scalematchwidth"`）<br>`clip: false`（视口边缘裁剪）<br>`align: "center"`, `verticalAlign: "middle"` | • 动态装载切片缩放填充模式<br>• 居中对齐与裁剪 |
| **`SPINE`** | `SpineProperties` | `animationName: "idle"`（默认播放动画名）<br>`skinName: "default"`（骨骼皮肤名）<br>`loop: true`（是否循环播放）<br>`timeScale: 1.0f`（播放速度倍率） | • 骨骼动画名（如 `"win"`, `"idle"`, `"attack"`）<br>• 循环播放控制与动画倍速 |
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

> 📌 **【组件属性装配铁律】**：图元在创建或修改时，除基础几何与素材绑定外，必须主动为其装配对应的 `properties`；当用户提出具体排版或样式需求时，必须自动识别并转化为对应组件 `properties` 字段的修改。
