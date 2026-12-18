# UI Forge 功能模块详细说明总入口 (Navigation Portal)

> **文档性质**：全项目功能规格说明书官方主导航门户  
> **文档定位**：统一总入口、功能检索地图、跨模块流转图谱与全景直达链接中枢  
> **使用指南**：在本地编辑器（IDEA / VS Code）或浏览器中点击对应模块链接即可秒级下钻查阅细节；各分册顶部与底部均配有双向导航手柄，支持自由穿梭。

---

## 🗺️ 全景功能模块导航图谱 (Functional Topology)

整个 UI Forge 围绕用户从**“项目创建/导入 ─► 资产去背与吸附 ─► 画布排版与AI生图 ─► 编译导出与测试”**的端到端研发生命周期构建。点击下方拓扑图中的任一模块名称即可直达对应的详细说明文档：

```
                                  ┌──────────────────────────────────────────────┐
                                  │          🏠 [00_系统架构与功能图谱总览]         │
                                  │   (六大工作台全景、双轨路由判定、数据协同总则)   │
                                  └──────────────────────┬───────────────────────┘
                                                         │
                                                         ▼
                                  ┌──────────────────────────────────────────────┐
                                  │          📁 [01_工程大厅与项目管理体系]         │
                                  │   (卡片/列表多模态、新建、导入导出、冲突解决)    │
                                  └──────────────┬───────────────┬───────────────┘
                                                 │               │
                        ┌────────────────────────┴────────────────────────┐
                        │                                                 │
                        ▼                                                 ▼
┌──────────────────────────────────────────────┐                 ┌──────────────────────────────────────────────┐
│      📐 [03_UI_Studio独立工作台与切片排版系统] │                 │    ✂️ [04_切片图集导入与透明图智能去背校对系统]│
│   (三栏工作台、多Tab独立视口、T键8手柄变换)  │                 │ (本地RemBG去背、Task独立耗时、连通岛吸附引擎) │
└──────────────────────┬───────────────────────┘                 └──────────────────────┬───────────────────────┘
                       │ 唤起 AI 架构师协同                                               │
                       ▼                                                                ▼
┌──────────────────────────────────────────────┐                 ┌──────────────────────────────────────────────┐
│       🤖 [06_AI多模态生成与智能体对话系统]    │                 │      📦 [05_素材资产管理与磁盘物理双向同步系统]│
│  (AI架构师对话、@提及、四层载荷、异步生图)    │                 │   (树形素材库、不可变Hash主键、孤儿切片自愈)  │
└──────────────────────┬───────────────────────┘                 └──────────────────────┬───────────────────────┘
                       │                                                                │
                       └────────────────────────┐               ┌───────────────────────┘
                                                │               │ 转译与导出
                                                ▼               ▼
                                 ┌──────────────────────────────────────────────┐
                                 │       🚀 [07_游戏工程管线与转译导出系统]       │
                                 │   (创建向导、HTML实时热预览、UIFactory导出)   │
                                 └──────────────────────────────────────────────┘
                                                        │
                      ┌─────────────────────────────────┴─────────────────────────────────┐
                      ▼                                                                   ▼
       ┌──────────────────────────────┐                                    ┌──────────────────────────────┐
       │   📐 [08_全局设计系统与规范]   │                                    │   ⚡ [09_三网协同调试与MCP中枢] │
       │ (5阶弹窗Tokens、AppMenu、组件)│                                    │ (IDEA增量、热重载保活、业务MCP)│
       └──────────────────────────────┘                                    └──────────────────────────────┘
```

---

## 📚 详细功能说明文档分册矩阵 (Documentation Matrix)

点击下表中对应的**相对跳转链接**（适用于本地编辑器原生点击）或**本地服务链接**（适用于浏览器/AI 客户端），即可直接查看该模块的功能清单与实现规范：

| 编号 | 模块分册名称 | 核心职责与关键能力 | 相对跳转 (本地编辑器) | 本地服务链接 (浏览器/AI) |
| :---: | :--- | :--- | :---: | :---: |
| **00** | **系统架构与功能图谱总览** | 五大工作台拓扑、工程路由机制、跨系统协同网络与全局质量铁律 | [进入阅读](00_architecture_overview.md) | [本地直达](http://localhost:1234/D/WorkSpace/Idea/Kotlin/UIForge/docs/00_architecture_overview.md) |
| **01** | **工程大厅与项目管理体系** | 网格卡片/列表视图、统一 UI Studio 路由、新建/导入导出、同名冲突仲裁、删除二次确认、目录安全定位 | [进入阅读](01_project_lobby_and_management.md) | [本地直达](http://localhost:1234/D/WorkSpace/Idea/Kotlin/UIForge/docs/01_project_lobby_and_management.md) |
| **02** | **外部文件只读隔离沙盒预览系统** | 外部 `.json`/`.md`/`UIFB .bin` 零污染只读沙盒、三栏界面还原、JSON DOM 树与 Markdown 标题大纲联动 | [进入阅读](02_external_sandbox_preview.md) | [本地直达](http://localhost:1234/D/WorkSpace/Idea/Kotlin/UIForge/docs/02_external_sandbox_preview.md) |
| **03** | **UI Studio独立工作台与切片排版系统** | 三栏响应式工作台、多视图页面管理、容器专属多Tab独立视口、T键8手柄变换、切片拖拽排版、属性检查器、AI架构师协同 | [进入阅读](03_ui_studio_workbench_and_layout.md) | [本地直达](http://localhost:1234/D/WorkSpace/Idea/Kotlin/UIForge/docs/03_ui_studio_workbench_and_layout.md) |
| **04** | **切片图集导入与透明图智能去背校对系统**| SpriteSheet解析、本地RemBG去背、600dp大窗体Task独立耗时卡片、连通岛微观吸附引擎（IoU与距离打分、双向修剪）、撤销重做 | [进入阅读](04_sprite_sheet_import_and_matting.md) | [本地直达](http://localhost:1234/D/WorkSpace/Idea/Kotlin/UIForge/docs/04_sprite_sheet_import_and_matting.md) |
| **05** | **素材资产管理与磁盘物理双向同步系统** | 树形文件夹层级、素材主键全量收敛为SHA-256 Hash、磁盘物理双向实时同步、冷启动双通道自愈扫描（孤儿图片收录） | [进入阅读](05_asset_library_and_disk_sync.md) | [本地直达](http://localhost:1234/D/WorkSpace/Idea/Kotlin/UIForge/docs/05_asset_library_and_disk_sync.md) |
| **06** | **AI多模态生成与智能体对话系统** | AI架构师会话（通用解耦插槽）、@图元切片模糊联想、四层载荷解耦、异步生图引擎、报文自愈恢复 | [进入阅读](06_ai_multimodal_and_agent_chat.md) | [本地直达](http://localhost:1234/D/WorkSpace/Idea/Kotlin/UIForge/docs/06_ai_multimodal_and_agent_chat.md) |
| **07** | **游戏工程管线与转译导出系统** | 游戏项目创建向导、专属工作台、HTML实时热预览、UIFactory 纯代码与切片导出管线 | [进入阅读](07_game_project_pipeline_and_export.md) | [本地直达](http://localhost:1234/D/WorkSpace/Idea/Kotlin/UIForge/docs/07_game_project_pipeline_and_export.md) |
| **08** | **全局设计系统与通用基础组件规范** | 五阶弹窗宽度体系（Tokens 440~1280dp）、强制封装组件注册表（AppMenu、Splitter、滚动条适配器、数值输入、Tooltip翻转）、单实体单文件红线 | [进入阅读](08_design_system_and_ui_components.md) | [本地直达](http://localhost:1234/D/WorkSpace/Idea/Kotlin/UIForge/docs/08_design_system_and_ui_components.md) |
| **09** | **三网协同调试与MCP服务中枢** | IDEA MCP（增量编译与断点取证）、Compose官方热重载（保活与原生重启）、18330业务MCP（语义树交互、整窗/局部高清截图）、双层回显铁律 | [进入阅读](09_mcp_debugging_and_hot_reload.md) | [本地直达](http://localhost:1234/D/WorkSpace/Idea/Kotlin/UIForge/docs/09_mcp_debugging_and_hot_reload.md) |

---

## 📦 通用 UI 组件速查分册矩阵 (`docs/components/`)

按业务领域拆分的公共基础组件速查手册（含精确 `@Composable` 签名、枚举定义与强约束）：

| 编号 | 分册文件名 | 涵盖核心组件 (`com.uiforge.ui.*`) | 相对跳转 |
| :---: | :--- | :--- | :---: |
| **01** | `buttons_and_menus` | `AppButton`、`AppIconButton`、`AppMenu`、`AppDropdownMenu`、`AppDropdownSelect`、`AppSubMenu`、`AppMenuItemRow`、`AppMenuSectionHeader`、`CursorMenuAnchor` | [进入阅读](components/01_buttons_and_menus.md) |
| **02** | `inputs_and_inspectors` | `DropdownInputField`、`SelectAllOutlinedTextField`、`NumberOutlinedTextField`、`AppSearchField`、`ColorPickerField`、`TextStyleToolbar`、`InspectorPropRow`、`InspectorSectionHeader`、`InspectorCheckboxRow`、`InspectorSegmentedIconGroup`、`SettingItemRow` | [进入阅读](components/02_inputs_and_inspectors.md) |
| **03** | `dialogs_and_feedback` | `AppDraggableDialog`、`AppDraggableAlertDialog`、`AppDialogHeader`、`DraggableDialogState`、`AppConfirmDialog`、`executeConfirmedAction`、`AppCrashDialog`、`Toast`、`Modifier.tip` / `GlobalTooltipHost` | [进入阅读](components/03_dialogs_and_feedback.md) |
| **04** | `layout_scroll_and_topbar` | `VerticalSplitter`、`HorizontalSplitter`、`VerticalScrollbarAdapter`、`HorizontalScrollbarAdapter`、`ScrollEdgeNavConfig`、`AppTopBar`、`TopBarItem`、`ExtensionPipelineHelper`、`AppExtensionRegistry`、`SystemResourceCapsule`、`AppFocusCoordinator` | [进入阅读](components/04_layout_scroll_and_topbar.md) |
| **05** | `markdown_and_ai_chat` | `AppMarkdown`、`AppMarkdownCodeBlock`、`RenderStyledText`、`CommonChatStudioContent`、`CommonChatStudioDialog`、`CommonChatStudioConfig`、`CommonModelSelectionMenu`、`CommonThinkingLevelSelector`、`CommonSkillSelectionMenu`、`MentionDropdownPanel` | [进入阅读](components/05_markdown_and_ai_chat.md) |

---

## 🛡️ 工程强约束规范集 (`docs/rules/`)

面向编码与交付校验的按需加载高密度工程契约（由 `AGENTS.md` 按场景路由）：

| 规范文件 | 适用场景与核心约束 | 相对跳转 |
| :--- | :--- | :---: |
| `ui-design-contract.md` | Compose UI 设计系统、颜色/字号/间距 Tokens、单实体单文件、公共组件强制复用红线与 I18n | [进入阅读](rules/ui-design-contract.md) |
| `architecture-invariants.md` | UI Studio 工程架构、图元树坐标系、画布 8 手柄、AI 四层载荷与统一工具域契约 | [进入阅读](rules/architecture-invariants.md) |
| `build-release-notes.md` | Gradle 依赖、版本生成 (`ProjectConfig`)、GitHub Actions CI、Android 签名与环境脚本 | [进入阅读](rules/build-release-notes.md) |

---

## 🔍 高频业务场景快速直达 (Quick Scenarios)

若您正在处理特定研发或排查任务，可参考以下场景入口一键跳转：

- ❓ **如何解决透明切片去背后吸附偏大或吞噬隔壁图元？**  
  👉 请直接进入：[04_切片图集导入与透明图智能去背校对系统 - 核心算法解析](04_sprite_sheet_import_and_matting.md#4-透明底图各向独立连通岛智能吸附引擎-smartedgesnapper)
- ❓ **为什么素材重命名后画布图元仍然能精准显示不丢图？**  
  👉 请直接进入：[05_素材资产管理与磁盘物理双向同步系统 - Hash唯一主键闭环](05_asset_library_and_disk_sync.md#1-素材资源唯一标识统归为-hash-闭环体系)
- ❓ **双击画布容器后如何进入独立标签页进行深层子图元微观排版？**  
  👉 请直接进入：[03_UI_Studio独立工作台与切片排版系统 - 独立视口多Tab体系](03_ui_studio_workbench_and_layout.md#3-多标签独立视口画布系统-viewport-tabs--active-container)
- ❓ **为什么弹窗宽度严禁随意写死 800dp？标准宽度有哪些？**  
  👉 请直接进入：[08_全局设计系统与通用基础组件规范 - 五阶弹窗Tokens体系](08_design_system_and_ui_components.md#1-五阶标准弹窗宽度-tokens-体系)
- ❓ **代码修改后如何利用局部增量编译与 Compose 热重载秒级生效？**  
  👉 请直接进入：[09_三网协同调试与MCP服务中枢 - 官方三级生效标准](09_mcp_debugging_and_hot_reload.md#2-第二梯队compose-官方专属热重载体系-compose-hot-reload_)

---

## 🛡️ 研发红线与校验技能联动声明

根据项目根目录 `AGENTS.md` 铁律，全项目所有涉及业务功能的新增、重构或修改：
1. **施工前**：必须锁定上述分册阅读功能与联动清单；
2. **施工后**：必须主动同步更新修改对应的分册；
3. **交付前**：强制调用专用的波及影响与回归校验技能：
   ```
   feature-impact-verifier
   ```
   自动对照上述文档基线执行无损回归校验，坚决杜绝功能退化！
