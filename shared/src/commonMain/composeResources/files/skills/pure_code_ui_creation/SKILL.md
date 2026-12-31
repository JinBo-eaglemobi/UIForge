---
id: pure_code_ui_creation
name: 纯代码创建 UI 规则 (UIFactory)
description: 基于 TSCore UIFactory 的纯代码 FGUI 游戏界面构建规范。涵盖权威指南两级获取契约、元素多态路由（panel/icon/text/graph/button/list）、流式响应式排版、切片资源加载与生命周期挂载。
triggers:
  - 纯代码UI
  - UIFactory
  - 生成UI代码
  - 导出UI
  - 创建UI
  - pure-code-ui
---

# 纯代码 FGUI 界面构建规范 (UIFactory)

## 1. 核心定位与职责边界 (Scope & Responsibilities)

本规范专职于 **TSCore 框架下纯代码实现的 FGUI 游戏界面构建**（通过 `tsCore.UIFactory` 声明式装配界面），适用于不依赖 FGUI 编辑器导出二进制包、直接以 TypeScript 代码组织节点树与响应式布局的场景。

- **职责范围**：权威指南拉取确认、组件技术选型决策、声明式 UI 配置装配与容器挂载。
- **职责外边界**：不直接替代可视化画布 JSON 编辑（画布 JSON 编辑由 `edit_view_layout` 工具体系承载）。

---

## 2. 输入输出与确定性契约 (Contract & Invariants)

1. **权威指南两级获取契约**：
   - **一级本地读取**：若当前工程目录存在外部参考文件 `UIFactory_AI_UI_Creation_Guide.md`，或用户已在 `~/.uiforge/skills/pure_code_ui_creation/` 自行放置，优先调用 `read_skill_spec(skillId = "pure_code_ui_creation", resourcePath = "references/UIFactory_AI_UI_Creation_Guide.md")` 或 `read_project_file` 读取（内置技能纯内存直读，默认不再落盘）。
   - **二级网络直取（本地缺失时）**：若本地路径不存在，直接使用 `web_fetch` 从官方地址下载完整指南并确认全部字段 Schema 与约束后再生成代码：
     ```text
     https://raw.githubusercontent.com/boge-mvp/TypeScriptLib/refs/heads/master/AIGuideKit/UIFactory_AI_UI_Creation_Guide.md
     ```
2. **外部参考缺省自主推断契约**：
   - 上述外部指南仅在实际存在或网络下载成功并可读时作为增强约束加载；当本地与网络均不可达时，直接依据自身工程语义、`tsCore.UIFactory` 类型定义及通用 FGUI/TypeScript 架构常识自主思考推断并推进闭环。
3. **技术选型分级契约**：
   - **首选层**：使用 `UIFactory` 配置化工厂创建组件。`UIFactory` 原生支持 19 类组件与声明式控制器/动效（含 `panel`、`flexbox`、`text`、`icon`、`image`、`graph`、`shadergraph`、`button`、`list`、`tree`、`progressbar`、`slider`、`combobox`、`spine` 等）。
   - **兜底层**：仅自定义原生显示对象（如粒子、自定义 `Laya.Sprite`）通过 `GGraph.setNativeObject` 桥接挂载并统一纳入 FGUI 显示树管理，保持单一渲染管线。
4. **无后缀寻址键规范**：
   - 布局配置引用与加载（如 `@Component({ createUi })`、`@UIBindView`、`loadBundle`、`registerConfig`）统一推荐无扩展名写法（如 `res/layout/mainView`），由 `UIFactory.normalizeConfigKey` 自动归一化处理。
5. **载荷自动识别与依赖补载契约**：
   - `UIFactoryLoader.parsePayload` 按字节内容自动识别 4 种载荷格式（明文 JSON / 仅 deflate-raw / AES-256-ECB+deflate-raw / 仅 AES-256-ECB）；
   - 载入时自动递归扫描 `src`、`vtScrollBar`、`hzScrollBar`、`scrollBar`、`dropdown`、`defaultItem` 补载嵌套依赖布局。
6. **三级视图基类选型契约**：
   - **局部子视图 / 列表项**：继承 `tsCore.View`（搭配 `@UIBindView`）；
   - **独立通用页面**：继承 `tsCore.EView`（搭配 `@UIBindView` 与 `@Component({ createUi })`）；
   - **业务通用页面（引入 GameLib）**：继承 `gameLib.BaseView`（继承自 `EView` 并提供返回栈导航等业务生命周期）。
7. **静态布局与绘制底线契约**：
   - **整型像素**：布局配置中坐标（`x`/`y`）、宽高（`width`/`height`）及文字字号（`fontSize`）必须为整型像素值，自适应与比例适配使用 `layout` 或 `relations`；
   - **按钮内聚与热区**：`button` 强制显式声明 `"opaque": true`，且背景底图与标题必须内聚构建在 `button.elements` 内部，严禁空壳拆分；
   - **线宽禁用 1px**：绘制线条、分割线与描边时严禁使用 `1`（`lineSize: 1` 或厚度 `1px` WebGL 极易退化断线），统一设为 `0` 或 `>= 2`；
   - **列表装配与虚拟化**：静态列表子项使用 `elements`，动态数据列表配置 `defaultItem`（搭配 `@ListProvider`、`@ListRenderer`、`@OnListItemClick` 协同；严禁在 `onConstruct()` 内直接调用 `setVirtual()`，须在渲染器就绪后调用）。

---

## 3. 标准流水线与处理模型 (Lifecycle & Workflow Pipeline)

1. **Phase 1 — 指南加载与确认**：按两级获取契约读取或下载 `UIFactory_AI_UI_Creation_Guide.md`，解析元素多态路由表、响应式参数与 Spine 挂接约定。
2. **Phase 2 — 声明式结构建模**：依据页面职责划分容器与子控件，按选型分级契约确定各节点的工厂配置 Schema 与切片资源引用。
3. **Phase 3 — 代码装配与挂载**：生成符合 TSCore 规范的 TypeScript 构建代码，确保所有子组件按流式/相对布局挂载至目标 `Main` 容器并完成静态语法校验。

---

## 4. 架构物理红线 (Physical Invariants)

- 未经用户明确授权或确认，不得覆盖或删除工程中已有的手写业务脚本与资源文件。
