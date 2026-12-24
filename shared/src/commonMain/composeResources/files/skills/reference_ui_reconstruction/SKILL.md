---
id: reference_ui_reconstruction
name: 设计参考图拆解与 UI 还原工作流
description: 跨品类通用（Slot、棋牌、RPG、活动弹窗等）的“根据设计参考整图/图集拆解切图、精修入库、结构化排版与视觉对比还原”全流程标准作业规范。
triggers:
  - 参考图
  - 原图
  - 还原界面
  - 拆解界面
  - 切图组装
  - 图集拆解
  - 根据图片生成
  - 照着图做
  - reference
  - reconstruct
  - 提供的图片
  - 图片生成
  - 图片转换
  - 这张图
  - 按图
  - 照图
  - 参考图片
  - 图生界面
  - image to ui
---

# 设计参考图拆解与 UI 还原工作流

## 1. 核心定位与职责边界 (Scope & Responsibilities)

本规范专职于 **基于用户提供的设计参考整图或图集进行像素级拆解、批量切图入库、结构化排版组装与视觉还原** 的跨品类通用工作流（适用于 Slot、棋牌、RPG、活动弹窗等各类界面）。

- **职责范围**：既有工程与资产盘点、参考图像素边界测量、批量切图与 Skia 精修入库、`assetHash` 绑定排版、离屏渲染对比与持久化诊断。
- **职责外边界**：不定义特定游戏品类的业务命名契约（特定品类规范按需叠加加载对应品类技能），亦不默认承担无参考图的从零美术创作。

---

## 2. 输入输出与确定性契约 (Contract & Invariants)

1. **确定性输入源契约**：
   - 参考原图以 `<attached_local_images>` 注入的本地物理路径为唯一确定性输入源（例如 `chat_attachments/xxx.jpg`），所有像素测量、切图与视觉比对均直接消费该物理路径。
   - 当且仅当用户明确要求重新生成或替换新美术资源时，方触发图像生成分支。
2. **批处理与视觉资产提取工具契约**：
   - **原生参考图视觉切割与编辑（高保真首选）**：当当前图像模型支持参考图与切割/编辑能力（如 Nano Banana 3）时，**优先调用 `generate_image` 传入 `referenceImagePaths` + `editMode = "SPLIT_CUT"`（切分透明子图元）或 `"EDIT"`（去背景、去文字/局部重绘）进行高保真视觉资产切割、去背景与局部重绘**；
   - **传统像素批处理工具（按可用门禁兜底）**：若未启用原生切割编辑或工具可用，再按需调用 `import_asset_sheet_pipeline`（显式传入 `imagePath`、`jsonContent`/`jsonPath` 与 `coordinateFormat`）或 `process_image_skia` / `remove_background` / `bake_nine_patch` 批量入库；
   - **门禁与脚本防呆红线**：
     - **禁止在工具门禁已屏蔽本地抠图/图像处理工具时强行调用**，也**禁止优先使用 `execute_script` 编写暴力像素扫描脚本来替代 AI 视觉切割**；
     - **禁止脚本休眠等待**：异步生图任务统一用 `query_image_job(jobIds = [...], waitSeconds = 30)` 在工具内批量等待至全部 `SUCCESS`（仍有 `pendingJobIds` 时继续调用），严禁在 `execute_script` 中执行 `time.sleep` / `setTimeout` / `sleep` 等休眠脚本空转；
     - **禁止用脚本创建/覆盖素材库文件或 `asset_library.json`**：修图、裁切、重切必须走 `save_image_to_asset_library` / `import_asset_sheet_pipeline` / `edit_view_layout` 等官方工具，`execute_script` 仅限只读分析（测量、统计、计算）；系统会在每次脚本执行后校验素材完整性并修复被外部改写的哈希，但这是纠偏兜底而绝非许可；
     - **禁止用暴力像素脚本做相似度对比并据此宣称还原度**：还原结论必须以 `compose_page_screenshot` 回传的渲染图做视觉对比为依据，结论须与视觉证据一致。
3. **合法图元、列表复用与动态文本契约**：
   - 排版组装时图元 `type` 仅使用合法集合：`BUTTON`, `COMPONENT`（兼容别名 `VIEW`）, `TEXT`, `IMAGE`, `LIST`, `SPINE`, `COMBO_BOX`, `PROGRESS_BAR`, `POPUP_MENU`, `LOADER`, `SCROLL_BAR`, `SLIDER`, `INPUT`, `GRAPH`, `GROUP`, `MOVIE_CLIP`, `FLEXBOX`, `LABEL`, `TREE`, `SHADER_GRAPH`。
   - 图片图元绑定唯一 `assetHash`，可复用子界面通过 `type: "COMPONENT"` 配合 `targetPageId` 引用；动态数字与可配置文案使用 `TEXT` 图元独立呈现，与底图分离。
   - **单模板复用与临时页面清理铁律**：`SlotItem`、`SlotListItem` 等可复用子项仅建唯一 1 份模板页面，多实例预览通过 `LIST.properties.listItems`（填入 `url`/`title`/`icon`）驱动画布与截图展开；若为特定截图效果临时创建了辅助页面，**截图完成后必须调用 `edit_view_layout(mode="DELETE_PAGE", viewName="...")` 清理删除，严禁残留在工程内**。
4. **外部参考缺省自主推断契约**：
   - 特定游戏品类的规范文档（如 `slot_game_ui_spec`）仅在实际存在且可读时作为增强约束按需加载；缺失时直接依据参考图结构特征与通用游戏 UI 分层架构自主推断节点层级与命名并推进闭环。

---

## 3. 标准流水线与处理模型 (Lifecycle & Workflow Pipeline)

1. **Phase 1 — 盘点工程与定位原图**：调用 `get_template` 与 `list_assets` 盘点已有页面、画布基准尺寸及已入库 `assetHash`，并从 `<attached_local_images>` 提取参考图物理路径。
2. **Phase 2 — 视觉资产提取与边界测量**：
   - 若当前模型支持参考图切割/编辑（如 Nano Banana 3），**优先使用 `generate_image(referenceImagePaths = [...], editMode = "SPLIT_CUT" / "EDIT", isPng = true)` 直接从参考图提取高保真独立透明切片、去除多余背景或重绘遮挡区域**，禁止在工具门禁已屏蔽本地抠图工具时强行调用，亦禁止优先使用 `execute_script` 编写暴力像素扫描脚本替代 AI 视觉切割；
   - 批量提交 `generate_image` 后，统一调用 `query_image_job(jobIds = [...], waitSeconds = 30)` 在工具内批量轮询直至全部任务 `SUCCESS`（仍有 `pendingJobIds` 时继续调用），严禁用 `execute_script` 休眠等待；全部 `SUCCESS` 前严禁预填伪造的 `assetHash`；
   - 若需获取参考图物理尺寸以辅助排版坐标计算，可调用 `execute_script`（`language: "auto"`）读取图片宽高。
3. **Phase 3 — 资产精修入库**：将提取或裁剪出的切片通过 `save_image_to_asset_library`（或工具门禁放行时的 `import_asset_sheet_pipeline`、`process_image_skia`、`remove_background`、`bake_nine_patch`）入库，产出完整的 `assetHash` 与尺寸映射表。
4. **Phase 4 — 品类规范叠加与自底向上组装**：按需读取对应品类规范后，调用 `edit_view_layout`（及 `add_block`/`update_block`）自底向上装配子组件与主场景。
5. **Phase 5 — 离屏渲染对比与临时页面清理**：调用 `compose_page_screenshot(pageId = "...")` 按设计分辨率离屏渲染成品页面（渲染图自动回传模型，作为视觉对比证据），结合回传渲染图与参考图比对位置、比例与遮挡（可辅以 `compare_with_reference`），通过 `update_block` 精准微调；还原结论必须与回传的视觉证据一致，未取得渲染图时须如实说明，不得宣称「高度还原 / 已对齐」；若为特定截图效果创建了临时辅助页面，务必在保存前使用 `edit_view_layout(mode="DELETE_PAGE", viewName="...")` 清理删除。
6. **Phase 6 — 原子落盘与健康诊断**：调用 `save_project` 原子保存工程，并调用 `diagnose_view_data` 断言 `isHealthy == true`（零孤儿节点、零悬空引用）。

---

## 4. 架构物理红线 (Physical Invariants)

- 未经用户显式授权或确认弹窗放行，不得擅自调用 `generate_image` 覆盖或重绘美术资源，亦不得破坏性覆盖工程中既有非目标页面。
