---
id: slot_game_ui_spec
name: Slot 游戏工业级 UI 构建与全套项目排版规范
description: 专业的 Slot（老虎机/轮盘）游戏全生命周期 UI 架构与排版工程指南。采用渐进式披露按需加载：先读本路由入口，再按当前 UI 子任务只读取对应的 references/*.md，避免一次性塞入无关规范。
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

## 1. 核心定位与使用方式（渐进式披露）

本规范专职于 **Slot（老虎机/轮盘）游戏的 UI 结构拓扑、契约命名、组件类型映射、控制器状态机及动效装配规范**。
**不要一次读取全部子文档**：先在下表定位与你当前任务直接相关的 **1 篇**参考文档，再调用：
`read_skill_spec(skillId = "slot_game_ui_spec", resourcePath = "references/...")`

| 当前子任务 | 按需读取的目标文档 |
| :--- | :--- |
| 查阅 20 个合法 `UIBlockType` 类型与专属 `properties` 字段 | `references/01_component_properties.md` |
| 制作或修改具体契约组件（`spinBtn`、`autoSpinBtn`、`CouponWindow`、`StakeView`、`SlotItem`、`SlotGameView` 两层嵌套、`JackpotView`、`TopView`） | `references/02_slot_layout_and_nesting.md` |
| 从零搭建完整 14 个页面、配套弹窗生态、自底向上装配与交付自检 | `references/03_standard_pages_and_pipeline.md` |

- **职责外边界**：设计参考图切割与脚本测量由 `reference_ui_reconstruction` 承载；完整游戏框架 API、继承扩展与默认模板防重复清单由 `game_framework_spec` 承载。

---

## 2. 全局确定性契约与物理红线

1. **相对尺寸与弹性布局**：物理宽高与坐标依据当前设计稿与视口基准动态确定，通过相对关联实现弹性适配，不硬编码特定美术稿像素尺寸。
2. **合法组件类型与 `properties` 装配**：调用 `edit_view_layout` 时，`type` 仅允许从 20 个合法基础组件类型中选取，并同步挂载对应 `properties`。
3. **转轴两层嵌套红线**：严禁绕过 `SlotListItem` 在 `SlotGameView.list` 中直铺 15 个符号；必须保持 `SlotGameView.list`（`SingleRow`, `columnCount: 5`, `defaultItem: "SlotListItem"`）➔ `SlotListItem.list`（`SingleColumn`, `lineCount: 3`, `defaultItem: "SlotItem"`）。
4. **Spine 可选与隐藏红线**：无 Spine 动画文件时 `SlotItem.spine` 可不创建；若为契约预留而创建，必须设 `visible: false`（画布需隐藏占位框时可配合 `isVisible: false`）。
5. **默认模板防重复创建**：若工程已引入 `common` / `gameCommon` / `init` 默认模板（核查 `game_framework_spec` 的 `references/05_builtin_ui_reuse_list.md`），直接复用已存在的 `TopView`、`BottomView`、`StakeView`、`HelpWindow`、`CouponWindow`、`JackpotView` 等页面，禁止重复创建同名或同职责页面。
6. **破坏性操作保护**：任何删除既有工程页面、清空资产库或未授权覆盖既有自定义布局的操作，必须先经用户显式确认。
7. **外部参考缺省推断**：参考图或示例缺失时，直接依据本规范分册自主完成结构化设计并推进闭环。
