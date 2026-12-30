# AI 多模态生成与智能体对话系统功能说明书

> **模块归属**：AI 生成服务、`CommonChatStudioDialog` 与 `UIProjectAiStudioDialog`  
> **文档定位**：视觉多模态生图、项目级 AI 架构师对话、四层协议载荷解耦与通信自愈审计  
> **快速跳转**：[返回总览目录](README.md) · [上一章：05 素材资产管理与磁盘物理双向同步系统](05_asset_library_and_disk_sync.md) · [下一章：07 游戏工程管线与转译导出系统](07_game_project_pipeline_and_export.md)

---

## 一、 模块核心定位

AI 体系是 UI Forge 的智能大脑与核心生产力引擎。系统聚焦**项目级 AI 架构师对话协同**（图元布局理解、切片识别、资产生成与代码建议）。系统底层遵循企业级四层协议解耦标准，在保证极致大模型隐式缓存命中率（降低延迟与 Token 开销）的同时，提供完整的离线报文审计与图片缓存自愈机制。

```
┌────────────────────────────────────────────────────────────────────────┐
│                        AI 多模态智能中枢架构体系                         │
├────────────────────────────────────────────────────────────────────────┤
│ 1. 项目级 AI 架构师对话中枢 (UIProjectAiStudioDialog / 嵌入式 Chat 面板)│
│    ├─ 通用模块化对话体系 (com.uiforge.ui.component.chat)               │
│    ├─ @提及图元/切片联想输入 (MentionItemRow 模糊匹配高亮)               │
│    ├─ 剪贴板位图原生捕获 (Ctrl+V 一键粘贴图像附件)                       │
│    ├─ 旗舰大模型动态探测与切换 (Gemini 2.5/Flash/Pro 等最新矩阵)        │
│    └─ 思考链深度等级调节 (CommonThinkingLevelSelector)                  │
├────────────────────────────────────────────────────────────────────────┤
│ 2. 底层安全与审计中枢                                                  │
│    ├─ 四层协议载荷解耦 (静态系统指令 / 数据隔离 / 轮次注入 / 工具中枢)    │
│    └─ 报文审计与断网自愈 (traffic/RESP.json 回溯自动恢复已删图片缓存)    │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 二、 核心功能清单

### 1. 项目级 AI 架构师通用对话体系 (CommonChatStudioDialog)
- **业务解耦与通用插槽模型**：
  - 全项目对话体系收拢于纯净通用组件库（`component/chat`），严禁业务专有逻辑污染；
  - 开放四重插槽扩展定制：顶部操作栏动作（`topBarActions`）、单消息气泡动作（`messageActions`）、输入框前置工具（`inputLeadingActions`）与后置发送扩展（`inputTrailingActions`）；
- **@提及图元与切片联想系统 (Mention System)**：
  - 用户在输入框键入 `@` 时，实时呼出历史引用、切片素材、素材库文件夹、视图界面与图层图元联想悬浮卡片（`MentionItemRow`）；
  - **素材库文件夹（含深度子文件夹）定向注入**：
    - 支持实时探测素材库中的全部自定义文件夹，展示包含切片总数（含全部子孙目录统计）及完整层级相对路径；
    - 选中文件夹后，挂载为 `📁 文件夹名 (共 N 项)` 专属药丸，与“全部素材库清单”同等待遇；
    - 发送时自动深度递归提取该文件夹及其所有深度子目录内的全部素材，按 `AssetManifestHelper` 转换为紧凑清单 `<asset_folder_manifest>`，**严格遵循资产唯一 Hash 驱动契约**（格式为 `- [hash: xxx] 文件名 [宽x高] | 角色: xxx`），彻底剔除无意义的本地物理文件路径；大模型在调用万能排版工具（`edit_view_layout`）装配图元时，一律使用该 `assetHash` 唯一主键精准绑定材质；
    - 会话气泡中的药丸与输入框胶囊均支持点击弹出 Markdown 沉浸式切片清单表格预览，表格核心字段由切片名、资产唯一 Hash、尺寸及语义角色构成，零冗余路径字段；
  - 采用跨平台纯 Kotlin 集合与模糊拼音/字母匹配，高亮命中字符；
  - 点击选中的图元/切片作为上下文结构化卡片挂载在输入框，发送时自动携带该图元的精确几何参数与切片信息；
- **剪贴板位图快捷捕获**：
  - 输入框原生监听系统级快捷键 `Ctrl+V` / `Cmd+V`，直接读取系统剪贴板中的截图或位图，秒级挂载为对话附件；
- **大模型动态探测与思考等级**：
  - 动态从 `AiModelRegistry`（外置缓存 `models/ai_models.json` + 内置 `files/default_ai_models.json`）/ `AiModelResolver` 读取最新可用模型矩阵及外置 `defaults` 默认角色配置（源码中不预置任何具体模型 ID），支持设置页与对话菜单手动在线更新（刷新时保留既有 `defaults` 配置）；
  - 集成思考等级调节器，按需调节思考深度（Low、Medium、High）。

### 2. 四层协议载荷解耦架构规范 (Four-Tier Payload Decoupling)
系统与大语言模型通信严格遵循工业级四层物理载荷解耦：
1. **纯净静态系统指令 (Pure Static System Instruction)**：
   - `systemInstruction` 专职且仅承载智能体元身份定位与安全准则；
   - **严禁拼接动态图元树或临时文档**，确保系统指令全局静态一致，100% 触发大模型官方隐式上下文缓存（Implicit Caching），极速降低延迟；
2. **外部资料的数据属性隔离**：
   - 用户拖入的参考文档、需求表仅作为用户消息内的 `<reference_documents>` 隔离数据块传输，并附带防注入隔离声明；
3. **动态环境轮次注入 (Workspace Observation)**：
   - 当前画布视口分辨率与素材状态作为运行时环境观察，绑定于提问时刻的当前轮次，杜绝跨轮次幽灵状态污染；
4. **原生 Function Calling 工具调用**：
   - 技能与操作通过标准工具定义下发，拒绝长篇大论的手册塞入人设；
   - **全量工具英文契约与精准工具发现 (`DiscoverToolsTool` & `ToolExposurePolicy`)**：全部大模型/MCP 工具的 `description`、`inputSchema` 参数描述及面向模型的提示文案统一采用专业英文，消除中英混杂导致的检索漏配与冗余 Token 消耗；`CORE_TOOL_NAMES`（当前 22 个）纳入 `list_templates`、`import_asset_sheet_pipeline`、`search_skills`、`read_skill_spec`、`read_project_file`、`compose_page_screenshot` 等高频核心工具；`discover_tools` 内置英文同义词检索增强（如 `slice`/`crop`/`atlas`/`spritesheet`）并返回完整的 `required` 必填数组与精简 `parameters` 契约（含 `type`/`enum`/`description`）；`read_project_file` 支持安全列目录（复用 `LocalFileStorage`）；
   - **工具回传轮零重复传图**：`AiAgentDelegate` 在工具循环回传轮次显式置空 `attachments`，`GeminiChatEngine.executeInteractionsStream` 对 `previousInteractionId` + `functionResults` 续接轮次自动跳过附件重复编码，避免首图在多轮工具调用中线性放大 Token 成本；
   - **工具图片视觉回传闭环**：工具产出的图片不再“只给 UI 不给模型”——`AiToolExecutionDispatcher.attachModelImagePreviews` 将 `ToolContent.Image` 经 `utils/ImageDownscaler` 降采样为长边 ≤768 的缩略图 Data URI（每个工具结果最多 4 张，`MAX_MODEL_PREVIEW_IMAGES`），`buildToolCallRecord` 写入 `ChatToolCallRecord.modelImageUris`；`AiAgentToolFeedback.buildFunctionResponses(records, imageBudget = 6)` 将其映射为 `GeminiFunctionResponse.images`（单次模型请求 ≤6 张，历史轮次只保留最近一轮的工具图片）；`GeminiChatEngine` 在 Interactions 协议的每个 `function_result` 输入项后追加 `{type: "image", data, mime_type}` 项、在 GenerateContent 协议的 `functionResponse` part 后追加 `inlineData` part，彻底消除模型“盲排版”（详见 §四 规则 24）；
   - 默认下发精炼核心工具（`CORE_TOOL_NAMES`），并专属配备素材资产清单查询工具 **`list_assets`** 与批量素材详情提取工具 **`get_assets`**，支持大模型在规划布局或发现引用失效时，全景获取库内切片清单与 Hash，并通过 `assetHashes: Array<String>` 批量提取素材真实规格与语义角色（`includeImageData = true` 时图片以视觉内容缩略图回传，单次最多 8 张，响应文本绝不含 Base64），彻底打通“清单检索 -> Hash定位 -> 排版装配”的完整闭环链路；
   - **跨通道人机问询与交互工具常驻暴露与宿主窗口工具隔离**：问询与通知工具（`ask_user_question`、`ask_user_choice`、`ask_user_confirmation`、`notify_user`）统一定位于 `service.tool.shared` 共享包并在 `AiToolRegistry` 注册；其中核心问询工具 **`ask_user_question`** 与即时通知 **`notify_user`** 纳入 `ToolExposurePolicy.CORE_TOOL_NAMES` 常驻下发给大模型，确保大模型在提呈界面方案、收集修改意见或执行重大操作前，主动分发结构化单选/多选卡片弹窗，杜绝退化为纯文本问答；同时 `AiToolRegistry` 与 `AiToolExecutionDispatcher` 严格隔离外部 MCP 专用的宿主窗口 UI 自动化工具（`get_semantic_tree`、`click_ui_node`、`set_ui_input_text`、`get_ui_roadmap`），防止内置排版 AI 越权调用宿主窗口树，且 `ComposeAccessibilityGateway` 自动剪除聊天消息 Markdown 正文内容树与离屏零尺寸节点。

### 3. 通信报文审计与本地缓存自愈机制
- **标准化磁盘分级存储**：
  - 生成图片落盘：`~/.uiforge/templates/{projectName}/assets/{blockId}/`；
  - 原始通信完整报文：`~/.uiforge/sessions/{safeScope}/{sessionId}/traffic/`；
  - 自定义根路径（新根路径）项目的项目级会话与通信档案通过 `templates/{projectName}/sessions/...` 相对路径经 `GlobalAppEnv.remapTemplatePath(...)` 自动映射到自定义项目物理目录，严禁手拼 `$root/templates/...` 绝对路径绕过重映射；
- **报文检视与巨型载荷脱敏折叠**：
  - 通信报文档案卡片针对请求/响应报文中数万至百万字符的巨型 Base64 图片载荷与 Gemini 3 系列思维链签名（`signature` / `thought_signature`）自动执行 UI 级脱敏折叠，彻底根除 Compose 文本组件内存溢出与主线程掉帧；
  - **双模态操作与二元差异化查看器**：卡片 Header 动态识别并展示“含图像”（`Image`）与“含签名”（`Psychology`）双徽章，在卡片操作栏与报文文本底部提供直达按钮；图片载荷唤起带格式魔数校验（PNG/JPEG/WEBP/GIF）的高清 Base64 图像预览器，签名载荷唤起思维签名查看器并支持一键复制，实现图像与数字签名的二元完全解耦；
- **自动再次缓存与自愈恢复**：
  - 当本地磁盘的生成图片被意外删除或转移时，用户在历史会话中点击「应用」，系统自动回溯读取对应轮次的 `RESP.json` 完整通信报文，重新解码提取 Base64 图片数据并无感重新写回磁盘，实现绝对的高可用闭环。

### 4. Interactions API 云端全生命周期管控与过期自愈重锚定机制
- **云端状态物理销毁闭环 (DELETE /v1beta/interactions/{id})**：
  - **单轮撤销回退**：当用户删除单条模型消息（`deleteChatMessage`）时，系统自动提取该轮次绑定的 `interactionId`，在后台异步分发调用 Google 官方 DELETE 接口注销云端节点；同时自动将会话的 `latestInteractionId` 精确回退至剩余有效历史消息中的最后一条节点 ID 并原子持久化；
  - **全会话物理注销**：当用户清空当前会话（`clearCurrentChatSessionMessages`）或删除完整会话（`deleteChatSession`）时，系统不仅清理本地磁盘文件，还自动遍历提取会话生命周期内全部关联的 `interactionId` 集合，在后台多协程并发调用注销接口彻底销毁云端资源，杜绝云端幽灵节点残留；
- **乐观链式交互与 404/过期无缝自愈续接 (Context Re-anchoring)**：
  - Interactions API 云端数据保留周期根据 Google 账号等级自动浮动（Free 1天，Paid 7~55天），且 API 协议中并不提供 TTL 或过期时间戳；
  - 系统采用零时延乐观推进策略（杜绝前置 GET 探测增加网络往返延迟），在多轮对话首轮与重新生成时，若捕获到云端 Interaction 出现 404、`expired`、`not_found`、或 `interaction does not exist` 时，底层自动将本地保存的历史消息序列化转换为标准化的 `<conversation_history>` 容器无缝拼装至当前提示词头部，自动重置 `previousInteractionId = null` 并发起无缝重试；
  - 自愈重试成功后，系统自动提取生成的新 `interactionId` 重新锚定为会话主键并持久化落盘，确保用户在经历长期会话间隔后完全无感知、零报错、零断流。

### 5. 异步生图任务中枢与结果就地内联呈现机制
- **秒级异步提交与任务句柄**：
  - `generate_image` 改造为秒级异步提交机制，入参校验通过后立即返回唯一的 `jobId` 与后台执行状态，彻底消除大模型与网络客户端的长耗时等待阻塞；
- **状态轮询工具与四阶生命周期**：
  - 配套提供 `query_image_job` 专用轮询工具，支持单任务（`jobId`）与批量（`jobIds`，同时出现时以 `jobIds` 为准）查询，并可传入 `waitSeconds`（0~60，默认 0 立即返回；>0 时工具内每 1000ms 轮询至全部任务终态或等待超时，轮询期间通过 `onProgress` 回调进度），实时查询任务的四阶生命周期状态（`SUBMITTED` 提交中 -> `RUNNING` 生成中 -> `SUCCESS` 成功 / `FAILED` 失败）；
  - 任务执行中实时返回当前进度（%）与已耗时；结果为统一 JSON（顶层 `status: SUCCESS | RUNNING | PARTIAL_FAILED | FAILED`、`jobs[]`（每项含 `jobId`、`status: SUCCESS | RUNNING | FAILED | NOT_FOUND`、`progress`、`elapsedSeconds`、`statusMessage?`、`assetPath?`、`width?`、`height?`、`errorMessage?`）、`pendingJobIds` 与 `summary`），成功项以 `ToolContent.Image` 视觉内容回传（文本不含 Base64），全部文本字段经 `SecretRedactor.redact` 脱敏；
- **工具卡片结果就地内联呈现与资产操作栏二元白名单**：
  - `ToolExecutionStatusCard` 工具卡片原生内联渲染 `record.imageUri`，生成图片直接在调用工具正下方即时显示；
  - **二元白名单精准管控**：仅限明确属于视觉资产生成类的工具（`generate_image`、`query_image_job`）产出的图片，才会在卡片下方挂载「存入素材库...」与「添加到当前页面」操作栏；
  - 属于系统观测、自审与排版测试的截图类工具（如 `capture_ui_snapshot`、`compose_page_screenshot` 等）产出的图片仅作为视觉对账展示，绝对严禁展示素材资产操作栏，彻底避免用户混淆与无意义的误操作。
- **会话规范存储与按需入库**：
  - 生成图片默认完整保留在会话日志中，是否落盘归档至素材库由用户在操作栏手动触发或由后续 AI 调用指定，严格遵循数据隔离原则；
  - **AI 生图资产管理弹窗 (`UIStudioAiAssetGalleryDialog`)**：UI Studio 嵌入式 AI 对话面板顶部工具栏提供专属 AI 生图资产管理入口，支持切换「当前会话」与「全部会话」范围、关键词检索；每张生图卡片支持**跳转定位至生成该图的对话消息位置**（当前会话内平滑滚动定位，跨会话自动切换会话后定位）、AI 一键去背入库、存入项目素材库（**严格遵循生成的图不能直接添加到画布，只能放入素材库**），以及带 `AppConfirmDialog` 二次确认的记录清理。
- **UI Studio 生图执行引擎合一 (Unified Image-Gen Engine)**：
  - UI Studio Agent 中无论用户选择普通对话模型（经 Function Calling 回调 `generate_image`）还是生图专属模型（生图轮由代码构造合成 `generate_image` 调用，`modelName` 透传用户所选模型），**生图执行一律统一经 `GenerateImageTool → ImageJobManager → AIGenerationService.generateImages` 同一管道**，完整享有批次重试、本地透明抠图与素材库归档能力；界面交互（模型菜单自由选择、消息卡片出图呈现）保持现状不变；
  - 生图专属模型轮次不再经 `GeminiChatEngine` chat 通道直连出图，由 `AiAgentDelegate.executeImageGenTurnViaUnifiedTool` 统一编排：生成图像自动落盘至项目 `chat_attachments/` 目录后以图片卡片呈现，会话持久化保持轻量；
  - `generate_image` 工具新增三个可选参数（对 MCP 通道完全向后兼容，缺省行为不变）：`targetWidth` / `targetHeight`（精确像素尺寸，成对提供且宽高比在 0.05~20 内时优先于 aspectRatio 枚举档位，支撑“选中图元同尺寸换风格重生”场景）、`waitSeconds`（同步等待秒数，默认 0 保持秒级异步提交语义，>0 时阻塞至任务终态并返回轻量元数据 `ToolContent.Text` 与 `ToolContent.Image`（供 UI 卡片预览，并经缩略图回传模型），严禁将百万字节级 `base64Data` 塞入文本 JSON 导致 Token 爆表）；
  - `ImageJobManager` 新增 `awaitJobCompleted(jobId, timeoutSeconds, pollIntervalMs)` 挂起轮询辅助（默认 120s，物理夹具 5~300s），供同步语义与编排方复用；`generate_image` 工具超时上限同步提升至 310s 以覆盖同步等待窗口；`awaitJobCompleted` 首轮未取到任务记录时经 `awaitJobRegistration`（最长 3000ms、每 50ms 重试）容忍 `submitJob` 的注册竞态，消除「生图任务记录不存在或已被清理」误报。

---

## 三、 跨模块联动关系

```
┌─────────────────────────────────┐      唤起架构师    ┌─────────────────────────────┐
│ UI Studio 独立工作台 (Studio)   ├──────────────────►│ UIProjectAiStudioDialog     │
└─────────────────────────────────┘                   └──────────────┬──────────────┘
                                                                     │
                                      ┌──────────────────────────────┼──────────────────────────────┐
                                      ▼                              ▼                              ▼
                       ┌─────────────────────────────┐┌─────────────────────────────┐┌─────────────────────────────┐
                       │ 统一工具域 (ToolHub)         ││ 报文审计与缓存存储           ││ Google Gemini 旗舰大模型     │
                       │ 图元调整/离屏渲染/状态探针  ││ traffic/RESP.json 物理备份  ││ 多模态视觉理解与代码生成    │
                       └─────────────────────────────┘└─────────────────────────────┘└─────────────────────────────┘
```

1. **与 UI Studio 独立工作台联动**：常驻悬浮架构师感知视口切片树并执行自然语言排版协同，详见[03 UI Studio独立工作台与切片排版系统](03_ui_studio_workbench_and_layout.md)；
2. **与统一工具域中枢联动**：AI Function Calling 工具库与外部 MCP 服务共用架构契约，详见[09 三网协同调试与MCP服务中枢](09_mcp_debugging_and_hot_reload.md)；
3. **与全局基础设计组件联动**：对话弹窗与浮层严格遵循[08 全局设计系统与通用基础组件规范](08_design_system_and_ui_components.md)组件复用红线。

---

## 四、 行业业务规则与安全红线

1. **【密钥安全性红线】**：API Keys（特别是 Gemini 与相关后端凭据）绝对禁止在日志、控制台或对外报文中明文输出，必须进行脱敏显示：
    - **统一脱敏器**：`utils/SecretRedactor`（`redact` / `redactUrl` / `mask`）对 URL 查询串（`key` / `api_key` / `apikey` / `access_token` / `token`）、Google 密钥（`AIza…`）、`Bearer …` 及 `x-goog-api-key` 等请求头做就地脱敏，替换为 `***REDACTED***`，供日志、流量报文落盘与工具结果透传前统一调用；
    - **日志出口兜底**：`AppLogger.log()` 对 message 统一脱敏后才进入控制台与持久化队列，文件侧对堆栈文本脱敏（`redactedStackTraceOf`），各级方法（`d` / `i` / `w` / `e` / `cmd`）签名保持不变，间接覆盖 `NetworkClient` 的 Ktor 日志回流；
    - **封堵点**：`GeminiClient.logRequest` 的 `onLog` 仅回调单行摘要 `[AI REQUEST] POST <脱敏URL> (body=N chars)`，完整脱敏日志仅进 `AppLogger`；`GeminiClient` 全部 `onRawTraffic` 回调（请求与响应两个方向）统一传 `SecretRedactor.redactUrl(url)`；`ImageJobManager` 的 `onLog` 写入 `statusMessage` 与后台任务详情前执行 `SecretRedactor.redact(logMsg).take(300)`；`AiAgentDelegate` 落盘 traffic 记录时对 `url` 脱敏；`QueryImageJobTool` 全部文本字段输出前脱敏。
2. **【交互轮次守恒铁律】**：在官方 Interactions 协议下，系统指令属于 Interaction-scoped，每轮交互必须完整重发 `system_instruction`，杜绝多轮交互角色丢失；
3. **【多模态生图载荷自适应提取规范】**：在解析 Interactions API 与 GenerateContent 协议返回的流式多模态生图产物时，解析器必须同时兼容传统 `inlineData` / `inline_data` 结构以及 Interactions API 原生流式 `delta: { mime_type, data }` 直接返回图像的报文，杜绝在模型仅返回图片 Base64 产物且无独立文本时发生空响应误判；
4. **【排版方案卡片与流式文案渲染门禁规范】**：
   - 排版布局方案卡片必须以提取到真实且非空的 `elements` 数组图元为准入前提，严禁仅凭报文中包含 `edit_view_layout` 关键字粗暴拦截，彻底杜绝普通对话中因提及工具名而导致 AI 真实回复被覆盖并产生假排版方案数据兜底的缺陷；
   - 气泡组件必须支持直接接入 `streamingText` 流式文本，保证模型在逐字生成阶段即时渲染打字流效果，并在多轮工具执行后等待最终文本时提供平滑微光加载提示；
5. **【非阻塞防假死】**：AI 生成与多模态推理必须运行在后台异步协程调度器，严禁阻塞 UI 渲染主线程；AI 对话会话本身不列入全局后台进程悬浮胶囊清单（保留聊天区流式发送态与停止按钮控制）。
6. **【AI 声明式万能排版与复合流水线规范】**：AI 针对界面的排版与图元微调，强制统一调用工业级万能排版工具（`edit_view_layout`）。工具采用 `operations` 数组流水线机制，统一使用 `elements` 描述图元载荷，支持三大核心模式组合调用：① `REPLACE_PAGE`（整页重构/新建，自适应更新视口宽高）；② `REPLACE_CONTAINER`（指定 `targetId` 目标容器，仅局部替换其子图元，杜绝误杀整页）；③ `PATCH`（声明式精确补丁，按 `op: UPDATE/ADD/REMOVE` 执行局部增删改）；修改后系统自动针对变动页面执行原子落盘与多层引用组件树的跨页面镜像同步，且排版工具执行后系统自动构造 `ToolCallRecord` 向大模型反哺 FunctionResponse，彻底解除工具循环硬中断；
7. **【异步生图批量轮询与下游依赖阻断红线】**：`generate_image` 属于秒级提交任务，返回 `jobId` 并不代表生图完成；AI 在调用 `generate_image` 后必须调用 `query_image_job` 轮询其完成状态——单任务用 `query_image_job(jobId = "...")`，**同时提交多个任务时必须用 `query_image_job(jobIds = [...], waitSeconds = 30)` 批量等待**（工具内每 1000ms 轮询，直至全部任务终态或等待超时，工具 `timeoutMs = 75_000`；轮询期间通过 `onProgress` 回调进度），**绝对严禁改用 `execute_script` 执行休眠脚本（`time.sleep` 等）空转等待**；在 `query_image_job` 确凿确认全部任务产物就绪（顶层 `status = SUCCESS`）之前，**绝对严禁**执行任何依赖该生图结果的下游联动任务（如界面排版 `edit_view_layout`、截图 `capture_ui_snapshot` / `compose_page_screenshot` 或下发关联操作），也**绝对严禁**在 `edit_view_layout` 中预填伪造的 `assetHash`，确保上下游依赖链条严格守恒闭环。
8. **【界面修改后原子持久化与保存闭环铁律】**：系统为 AI 核心工具白名单常驻配备 `save_project` 工具；凡是通过 `edit_view_layout` 或其他手段对图元、样式、尺寸进行修改后，系统在底层自动执行全工程（所有变动页面 + `template.json` + `workspace_layout.json`）原子持久化刷盘并清空脏状态（`isDirty = false`），同时约束 AI 必须主动调度 `save_project` 工具闭环确认落盘，杜绝仅在内存留存导致软件关闭时修改丢失。
9. **【AI 会话异常自动重试与零污染错误自愈铁律】**：
   - 系统为网络瞬态异常（包括 `UnresolvedAddressException`、网络连接超时、SocketTimeout、503 服务过载、429 配额限制等）提供全链路自动退避重试能力；重试次数由设置面板“AI 会话异常自动重试次数”动态管控（出厂默认 10 次，不设人为上限，支持任意非负整数）；
   - 当遇到网络/服务异常时，严禁向客户端弹出阻断式或烦扰型 Toast 红色浮层；异常信息必须且仅能在会话气泡内通过专业的 `ChatErrorActionCard` 高亮展示结构化错误诊断信息与原始异常复制功能（不再提供「重新生成」或「切换协议重试」按钮）；
   - 异常发生时，系统绝对禁止向 `VisualChatMessage.prompt` 中硬编码注入机械错误字符串，确保本地通信日志与大模型多轮历史上下文绝对纯净（零污染）；当用户点击重试或网络恢复重新请求成功后，系统自动将 `isError` 置为 `false` 并清空 `errorMessage`，错误卡片在毫秒级内自动消除自愈。
   - **输入 Token 超限自愈与错误分类纠偏**：`GeminiChatEngine.streamChat` 在发送前守卫超阈值、或服务端返回 400 且命中 `InteractionsInputSanitizer.isInputTokenExceeded` 时，自动剥离内嵌图像与超长文本并重试一次（不计入网络重试次数）；`ChatErrorClassifier` 新增 `ChatErrorType.INPUT_TOKEN_EXCEEDED`（`when` 首分支，先于 `INVALID_REQUEST`），友好标题「输入内容超出模型上下文上限」、建议「减少单次读取的素材数量或拆分任务后重试」，不再把 token 超限误导性归为请求参数/协议错误（详见规则 25）。

10. **【图片落盘素材库受控授权与人机确认铁律】**：
    - AI 持有临时生图或 Base64 图片数据时，**严禁擅自静默落盘至项目素材库**；
    - 在调用 `save_image_to_asset_library` 工具之前，**必须首先调用 `ask_user_question` 向用户汇报拟落盘的意图**：包括 AI 自动命名的语义化英文文件名（如 `bg_beach_soccer`）、拟归入的素材库子目录（如 `backgrounds`）、以及图片格式（JPG / 透明 PNG 去背）；
    - 仅当用户明确点击同意或授权放行后，方可调用 `save_image_to_asset_library` 完成物理写入与素材账本登记。
11. **【界面图元装配全景方案先行与独立二次确认铁律】**：
    - 素材入库仅代表资产就绪，**绝对禁止未经确认直接调用 `edit_view_layout` 装配到界面**；
    - 装配前必须基于当前图元树分析，向用户输出完整的【5维全景装配方案卡片】：① 装配模式（替换现有容器还是新建图元）；② 归属父容器（目标 `targetId`）；③ Z-Order 渲染层深；④ 逻辑坐标与目标宽高；⑤ 组件类型与语义；
    - 获得用户二次明确同意后，方可调用 `edit_view_layout` 执行装配，并在底层由素材库哈希强校验机制保障绑定的 `assetHash` 真实合法。
12. **【页面新增与宏观重构方案先行确认铁律】**：
    - 严禁在接收到模糊或宏观重构指令时（如“帮我重做主页”、“添加设置界面”）直接全量调用 `edit_view_layout(mode: REPLACE_PAGE)` 覆写当前界面；
    - 必须遵循“探测 ─► 方案 ─► 确认 ─► 执行”四部曲：① 先调用 `get_template` 探测当前工程页面、分辨率与素材现状；② 向用户汇报包含页面纯英文标识符 (`viewName`)、画布分辨率与核心模块清单的大纲方案；③ 通过 `ask_user_question` 单选卡片获取确认授权；④ 获批后方允许调用 `edit_view_layout`，执行后调用 `save_project` 持久化。
13. **【组件新建、删除与跨容器迁移 5 维结构方案确认铁律】**：
    - 凡涉及当前页面的图元新增 (`ADD`)、删除 (`REMOVE`)、或跨父容器迁移等结构级变更，严禁擅自直接分发工具执行；
    - 必须先审查当前页面图元树，向用户提呈包含【装配模式、归属父容器、Z-Order前后遮挡关系、坐标尺寸、组件语义】的结构方案卡片，经 `ask_user_question` 确认后方可调用 `edit_view_layout`。
14. **【微观精准属性指令低摩擦直通与撤销兜底铁律】**：
    - 仅当用户明确指示具体数值或文本微调参数时（如“把标题文案改成‘游戏大厅’”、“把这个按钮向右移动 20px”、“透明度调为 0.5”），AI 豁免弹窗确认，允许直接调用 `edit_view_layout(mode: PATCH)` 执行并即时在对话中清晰反馈修改结果，系统内置撤销栈保障高沉浸感与低摩擦操作流。
15. **【三级分流确认安全门禁双重防御体系】**：
    - 系统确立“规范层思维引导 + 工具层防呆拦截”双重防御机制：规范层通过出厂 System Prompt 严格塑造智能体行为认知，工具层通过 Schema 红线约束与 `edit_view_layout` 容器边界防覆盖检查，坚决守住用户数据安全底线。
16. **【Interactions 节点生命周期一致性与自愈守恒铁律】**：
    - 客户端本地会话变更（消息删除撤销、会话清空、全量删除）必须 100% 触发后台云端对应 `interactionId` 的异步物理注销（`DELETE /v1beta/interactions/{id}`），杜绝云端残留孤儿会话节点；
    - 面对云端数据淘汰机制（Free 1天 / Paid 7~55天），客户端绝对禁止向用户弹出粗暴的 404 错误弹窗；底层必须统一拦截 404/expired 错误并触发“本地历史打包重锚定（Context Re-anchoring）”自愈流水线，以完全透明的方式完成多轮会话自动续接。
17. **【用户决策问询人机工程学与解耦闭环规范 (AskUser Ergonomics & Decoupled Architecture)】**：
    - **同步阻塞、无限挂起等待与零僵尸弹窗安全门禁**：交互类工具（`ask_user_question`、`ask_user_choice`、`ask_user_confirmation`）在入参未显式传入 `async` 时，底层执行逻辑**强制默认为同步阻塞模式（`isAsync = false`）且无限期挂起等待用户真实操作（`timeoutMs = Long.MAX_VALUE`）**，绝不因用户离开或阅读方案超时（如 240 秒）而擅自超时跳过用户决策；当后台等待协程因用户点击停止按钮取消或异常退出时，`McpInteractionBridge` 自动向 `McpInteractionHost` 广播 `McpInteractionRequest.Dismiss` 事件毫秒级同步关闭前台弹窗，彻底杜绝残留无法交互的“僵尸弹窗”；问询弹窗（`AskUserQuestionDialog`）彻底移除右上角 Close 按钮与底部取消按钮，禁用 ESC 键与外部遮罩点击退出（`dismissOnBackPress = false, dismissOnClickOutside = false`），强制用户通过明确选项做出单向决断，彻底根绝意外关闭导致后台协程死锁；
    - **1200dp 宽屏与 94% 视口极限弹性高度**：问询弹窗彻底摆脱人工写死的高度限制，基于 Compose 原生 `Dialog + BoxWithConstraints + Surface` 打造全屏宽屏弹性外壳，宽度自适应扩展至 **1200dp**（自适应视口 96% 弹性拉伸），最大高度开放至当前视口高度的 **94%**（几乎贴边拉满屏幕垂直可用空间）；
    - **纵向自适应三段式解耦**：正文方案描述区与选项卡片区彻底分离：
      ① 正文大纲区外层包裹 `SelectionContainer`，原生支持鼠标自由划词高亮与 `Ctrl+C` 复制大纲内容；正文彻底废除硬编码高度上限，纯粹采用 `Modifier.weight(1f, fill = false)` 自适应弹性舒展，短文案紧凑收敛零空白，面对 25~30 行复杂大纲时自动拉伸撑满屏幕剩余的全部纵向空间，直至达到 94% 视口极限后才由专属垂直滚动条 `VerticalScrollbarAdapter` 平滑滚动，彻底杜绝小窗口局促感；
      ② 选项卡片区（包含推荐方案置顶徽章卡片、普通方案卡片、原位变形自定义输入卡片、常驻内置终止任务卡片）完全脱离滚动容器，永远完整平铺可见，绝不滚出视口；
    - **自定义答案原位内联变形为输入框 (In-Place Transforming Card)**：
      自定义答案选项摒弃传统的“下挂额外输入框”冗余结构，采用内联无感变形卡片 `CustomAnswerOptionCard`：
      - 未激活态：保持标准选项卡片外观（单选框 + 标题“自定义答案” + 副标题说明）；
      - 激活态：点击后直接在该卡片内部**原位切换为无边框透明内联输入框**，原本的文案直接转化为占位提示词（Placeholder），点击瞬间自动获取光标焦点，用户可直接敲击键盘输入补充意见，右下角「确认选择」按钮实时高亮点亮；零多余外挂控件，零视觉层级割裂；
    - **常驻安全退出通道**：选项区末尾固定常驻「结束任务（放弃修改并终止对话）」退出通道；用户选中提交后，工具直接向大模型反哺明确的拒绝意图（`reason: "user_terminated"`），并物理中断多轮工具循环，彻底消除误操作与不可控执行风险。
18. **【工具声明单一事实源与零去重安全红线 (Single-Source Tool Declaration & Zero-Deduplication Redline)】**：
    - 向大模型（如 Google Gemini）下发 Function Declarations 工具清单时，所有工具的 JSON Schema 定义**必须且仅能以中立工具类（如 `EditViewLayoutTool` 实现 `ToolDefinition`）为唯一事实源**；
    - 严禁在业务管理者（如 `UiStudioSkillManager`）或请求组装管道中手动重复硬编码同一工具的 Schema 声明；
    - 传输管道中**绝对禁止使用 `distinctBy` 等静默去重过滤器**进行掩盖兜底；任何重复注册或契约冲突必须通过单一事实源治理直接消除病因，确保语法、参数与注册流程的 100% 透明严谨，杜绝因隐藏静默缺陷而破坏底层系统的错误暴露与自检能力。
19. **【页面数据异常诊断与修复指引工具规范 (diagnose_view_data) 及内置系统提示词契约对齐】**：
    - 系统为外部 MCP 客户端与内置 AI 架构师常驻配备专用数据完整性诊断工具（`diagnose_view_data`），纳入 `CORE_TOOL_NAMES` 核心直通集合；
    - 工具复用纯静态诊断分析器 `StudioDataDiagnostics`，提供对当前工程或指定视图（`viewName`/`viewId`，二者均省略即全工程诊断，同一阶段仅需调用 1 次、禁止逐视图重复调用）的结构化体检能力，精准识别数据异常：① `REFERENCE_WITH_CHILDREN`（图元引用了独立页面却仍包含冗余历史子图元）；② `TARGET_PAGE_NOT_FOUND`（引用的目标页面不存在）；③ `INLINE_PAGE_NESTED`（无 `targetPageId` 的 `COMPONENT` 内联子界面，违反嵌套契约 `UIStudioNestingContract`）；④ `CONTRACT_CHILD_INVALID`（官方复合组件契约子节点违规）及页面根配置异常 `ROOT_CONFIG_INVALID`；
    - 工具返回结构化异常清单及针对每一项问题的 `repairGuidance` 具体修复指引，引导大模型使用 `edit_view_layout` 正确执行排版与修复，形成“诊断 ─► 建议 ─► 排版修复 ─► 保存”的完整治理闭环；
    - 出厂内置系统提示词（`prompts/ui_studio_agent_prompt.md`）与核心技能规范（`skills/slot_game_ui_spec/SKILL.md`，全量技能严格遵循业界标准一技能一独立目录 `skills/<skill_id>/SKILL.md` 封装架构）100% 与 `ToolExposurePolicy.CORE_TOOL_NAMES` 及 20 个基础 `UIBlockType`（含 `LIST`、`SPINE`）对齐：统一指示调用 `edit_view_layout`、`discover_tools`、`diagnose_view_data`、`save_project`，明确移除 `isPureContainer` 与 7 个旧业务类型；规定主舞台三大契约实例命名为 `topBar (TopView)`、`game (SlotGameView)`、`bottom (BottomView)`，构建滚动 Slot 列表必须建立 `SlotGameView`（转轴显示页面）、`SlotListItem`（单列 `LIST` 滚动页面）、`SlotItem`（单个符号元素页面）三大标准界面，`SlotGameView`（`SingleRow`、`columnCount: 5`、`defaultItem: "SlotListItem"`）➔ `SlotListItem`（`SingleColumn`、`lineCount: 3`、`defaultItem: "SlotItem"`）➔ `SlotItem` 为强制两层结构，严禁绕过 `SlotListItem` 退化为 `FlowHorizontal + defaultItem: "SlotItem"`，各层 `listItems` 独立展开、不跨层覆盖（其中 `SlotItem` 的 `spine` 模块在未提供 Spine 动画文件时可不创建，即使创建占位也必须显式设为 `visible: false` 导出运行时初始隐藏；需在画布同步隐藏占位框时可配合编辑器专属 `isVisible: false`），且在 `AiAgentDelegate` 中开启会话全历史上下文技能激活感知，确保多轮微调与「重新生成」绝不丢失技能规范；
    - 出厂提示词第 3 条的常驻核心工具清单与 `CORE_TOOL_NAMES` 的 23 个工具保持一致（含 `compose_page_screenshot` 与 `get_performance_metrics`），并追加第 15 条【工程文件写入唯一通道】（工程文件只能经官方工具写入，`execute_script` 仅限只读分析且严禁脚本休眠等待）、第 16 条【诊断与截图工具使用契约】（`diagnose_view_data` 缺省全工程诊断、`capture_ui_snapshot` 支持 `targetNodeId` / `region` / `mode`（`"offscreen"` | `"native"`，优先默认 `"offscreen"`，仅重大渲染问题使用 `"native"` 且优先搭配 `bringToFront=true`） / `bringToFront` 且拒绝 `viewName` / `pageId` / `projectName`、页面级离屏渲染用 `compose_page_screenshot`、严格按工具 schema 传参）、第 17 条【结论与证据一致性】（宣称「高度还原 / 已对齐」前必须持有回传的视觉证据）及「排版契约速查」段落（图元 ID 同一视图内唯一、`COMPONENT` 不允许内嵌 `children`、`edit_view_layout` 校验失败后按报错精确修正）。
20. **【对话轮次级零开销检查点与页面/资源 `< 10ms` 极速还原规范 (Turn-Level Checkpoint & CoW Restore)】**：
    - **发送提问 0 毫秒拍快照**：每当用户发起新一轮对话提问时，系统在内存中直接记录不可变对象引用 `TurnCheckpoint`（涵盖 `projectSnapshot: ProjectState`、`assetLibrarySnapshot: UIAssetLibrary`、`currentViewId` 与 `openViewIds`），耗时 `< 0.01ms` 且零磁盘拷贝开销；
    - **写时复制暂存区 (`.turn_trash`)**：当对话中触发物理删除或去背覆盖某张已有素材图片时，`StudioAssetManagerService` 先将原文件备份至 `templates/{projectName}/.turn_trash/{hash}.bak`（平时不删改图片则 0 开销）；
    - **重新生成与撤回 `< 10ms` 原子全量还原**：当用户通过气泡右键菜单点击「↻ 重新生成」或点击「↩️ 撤回排版」时（错误卡片已移除重试按钮），系统自动调用 `restoreTurnCheckpoint`：① 物理删除本轮新增图片、将本轮重命名/移动的图片移回原路径、从 `.turn_trash` 复活被删/被改图片并恢复 `asset_library.json`；② 调用 `saveTemplate` 原子重写 `template.json` 与 `pages/*.json`（自动清理本轮新建页面文件，即使中途已调用过 `save_project` 亦 100% 物理覆写还原），确保重新生成永远在提问前的干净基线上运行。
21. **【工具声明全量英文契约、图集切片解耦入库、Skia 图像处理与生图授权门禁规范】**：
    - **全量工具英文契约与安全发现**：`service/tool/` 下所有双通道工具的 `description`、`inputSchema` 参数描述及模型侧回传提示统一采用英文；`DiscoverToolsTool` 内置英文同义词组并返回完整精简参数契约（`required` + `parameters`）；`ReadProjectFileTool` 复用 `LocalFileStorage` 支持目录安全列举（`relativePath` 指向目录时稳定返回 `{directory, directories, files}`；JVM / Android 的 `LocalFileStorage.readFromFile` / `readBytesFromFile` 对目录返回 null）；`GenerateImageTool` 在同步等待模式下仅返回轻量文本元数据及 `ToolContent.Image`，严禁向文本结果注入 `base64Data`（`imageUri` 字段已彻底移除，下游工具一律改用 `savedRelativePath`；异步提交的返回提示引导多任务时改用 `query_image_job(jobIds = [...], waitSeconds = 30)` 批量等待，不得用脚本休眠）；`AiAgentDelegate` 与 `GeminiChatEngine` 在工具回传轮禁止重复上传首轮附件并注入落盘附件本地路径 `<attached_local_images>`。
    - **AI 轻量切图入库 (`import_asset_sheet_pipeline`)**：面向大模型调用时强制要求传入 `jsonContent` 或 `jsonPath` 切割坐标（禁用内部二次 `AssetSheetAiDetector`），支持 `imagePath` 或 `imageBase64`，彻底剥离 UI 页面创建/覆写逻辑，切图后直接调用 `StudioAssetManagerService.saveImageToLibrary` 归档至素材库并返回每个切片的 `assetHash` 与尺寸清单，所有异常直接返回给 AI 处理。
    - **跨平台 Skia 图像优化 (`process_image_skia`)**：纳入 `CORE_TOOL_NAMES`，支持 `imagePath`、`assetHash` 与 `imageBase64` 三源输入及 `crop`、`resize`、`trim_transparent`、`round_corners`、`remove_bg`、`convert_png` 操作，直接处理并按需归档至项目素材库。
    - **生图调用授权门禁**：当用户提问未明确表达生图意图且未使用生图专属模型时，若 AI 尝试调用 `generate_image`，`AiAgentDelegate` 自动通过 `McpInteractionBridge.requestConfirmation` 弹出原生二次确认弹窗拦截；确认弹窗附带默认不选中的「以后允许 AI 免确认调用生图」复选框（勾选并点击「允许生图」后自动将对应配置持久化为 `true`，该开关与脚本门禁统一收归「设置 → AI → 工具门禁」独立分组 `AISettings` / `ALLOW_AI_IMAGE_GEN_AUTO_EXECUTION`，默认 `false`）；用户拒绝后禁止本轮继续生图，引导 AI 改用切图或 Skia 处理现有资产。
22. **【自适应多语言脚本执行与图像处理工具批量模式规范】**：
    - **自适应多语言脚本执行 (`execute_script`)**：通过跨平台 `ScriptExecutionService`（`expect/actual`）复用 `PythonEnvResolver` 与 `NodeEnvService` 探测能力，支持 `auto`（按脚本语法或文件扩展名自动选择最佳可用运行时：Python / Node.js / Shell）、`python`、`node`、`shell`，并扩展 `check_environment` 返回 Node.js 与 Shell 可用状态；默认每次调用均通过 `McpInteractionBridge.requestConfirmation` 弹出原生确认框，确认弹窗附带默认不选中的「以后允许 AI 免确认执行本地脚本」复选框（勾选并点击「允许执行」后自动持久化为 `true`），两项门禁开关已统一收归「设置 → AI → 工具门禁」独立分组（`AISettings` / `ALLOW_AI_SCRIPT_AUTO_EXECUTION`、`ALLOW_AI_IMAGE_GEN_AUTO_EXECUTION`，默认均为 `false`）；
    - **脚本只读定位与工程文件完整性校验**：`execute_script` 的 `description` 明确声明仅用于只读分析（测量、统计、计算），严禁创建/覆盖/删除 `asset_library.json`、`assets/**` 与页面 JSON，素材与排版一律经 `save_image_to_asset_library` / `edit_view_layout` 等官方工具管理；每次脚本执行完成后，`AiAgentToolFeedback.withScriptIntegrityCheck` 调用 `AssetLibraryDelegate.revalidateAssetHashes("execute_script")` 校验素材完整性，发现失配项（`repaired > 0`）即自动重算哈希、迁移全部页面引用，并向该工具结果追加「[系统警告] 检测到脚本执行期间 N 个素材文件被外部改写，已自动重算哈希并迁移页面引用。请勿使用脚本直接改写工程文件……」文本回传模型（只做「可检测 + 自愈 + 回传警示」，不做硬拦截）；严禁用脚本休眠等待异步任务（统一改用 `query_image_job(jobIds = [...], waitSeconds = 30)` 批量等待）。
    - **图像工具兼容单条与批量模式**：`import_asset_sheet_pipeline`（`sheets` 数组 + 真实图片像素基准修复 + `coordinateFormat` 参数）、`process_image_skia`（`items` 数组 + `trimAfterCrop` + 源图字节内存复用）、`remove_background`（`items` 数组 + 可选 `saveToLibrary`）与 `bake_nine_patch`（`items` 数组）全面支持批量调度，大幅减少多轮工具调用开销。
23. **【Nano Banana 3 生图全能化、配置化工具门禁与思考链穿插折叠规范】**：
    - **全能化生图与参考图编辑 (`generate_image`)**：扩展 `BaseImageGenerator`、`GeminiImageGenerator`、`ImageJobManager` 与 `GenerateImageTool`，支持 `referenceImagePaths`（本地路径 / 项目相对路径 / `assetHash` 自动解析）、`editMode`（`GENERATE` / `EDIT` / `SPLIT_CUT` / `FUSE`）、`imageSize`（`1k` / `2k` / `4k`，依 `ImageModelCapabilities` 动态校验）、`style` 与 `previousInteractionId`（链式多轮微调，不重复上传参考图）；`AiModelInfo` 与 `default_ai_models.json` 新增 `imageCapabilities` 外置能力描述（`gemini-3.1-flash-image-preview` / `gemini-3-pro-image-preview` 等 Nano Banana 3 模型默认全支持）；在产物解码后、本地抠图与落盘前按三级策略自动规范化尺寸（P1 显式 `targetWidth`/`targetHeight` 允许放大与缩小对齐；P2 `EDIT` 整图编辑对齐第 1 张参考图；P3 `SPLIT_CUT` / `GENERATE` / `FUSE` 等有参考图模式仅等比缩小不强拉放大），复用 `ImageUtils.decodeImageSize` 与 `rescaleImageBytes(..., isPng)` 并回填真实像素尺寸至 `ImageJobRecord`；修复 `GenerateImageTool` 在未显式指定 `aspectRatio` 且成对传入合法 `targetWidth`/`targetHeight` 时默认 `"1:1"` 覆盖目标宽高比的 Bug（改传 `"auto"` 由目标宽高计算）。
    - **配置化工具门禁 (`ToolGateCatalog` & `ToolGatePolicyEvaluator`)**：通过外置规则文件 `default_tool_gates.json`（及 `~/.uiforge/models/tool_gates.json` 用户覆盖）声明工具禁用与推荐引导策略；在 `ToolExposurePolicy`、`AiToolRegistry`、`DiscoverToolsTool` 与 `AiToolExecutionDispatcher` 全链路拦截生效；声明层与执行层共用 `ToolGatePolicyEvaluator.resolveActiveImageModelName()`（用户预设 `DEFAULT_IMAGE_GEN_MODEL` 优先，回退 `AiModelRegistry.getDefaultModelId(AiModelRole.IMAGE)`）解析当前生效的生图模型名，`UiStudioSkillManager.buildToolConfigs` 与 `AiToolRegistry.buildStudioCoreGeminiTools` 均为 `suspend` 函数、首行 `ensureLoaded()` 并显式传入 `activeImageModel`，修复「gate 已禁用的工具仍下发给模型」（如当运行/生图模型属于 Nano Banana 3 系列时，自动隐藏并禁用 `remove_background` 等本地冗余工具，引导优先使用 `generate_image` 配合参考图完成切割、编辑与生成）；同步升级 `reference_ui_reconstruction`（补全高频口语触发词支持与 `slot_game_ui_spec` 正交双激活）、`transparent_image_generation` 技能及 `ui_studio_agent_prompt.md`；`ExternalResourceLoader` 新增基于 `.builtin_sync_manifest.json` SHA-256 指纹的 `syncBuiltinText` 同步机制，内置技能与提示词升级后自动覆写未改动的旧出厂磁盘文件，同时保护用户手动定制版本。
    - **思考链按输出位置穿插渲染与默认折叠 (`ChatTimelineStep` & `ThinkingProcessCard`)**：`VisualChatMessage` 新增有序时间线字段 `timelineSteps: List<ChatTimelineStep>`（`THINKING` / `TEXT` / `TOOL_CALL`，其中 `THINKING` 持久化 `startedAtMs` 与 `durationMs` 分段真实耗时），`AiAgentDelegate` 按推理流式输出顺序实时追加步骤并结算分段耗时，`CommonModelBubble` 按时间线原位穿插渲染 `ThinkingProcessCard`、正文与工具卡片（旧会话 `timelineSteps` 为空时自动回退兼容旧版渲染）；`ThinkingProcessCard` 标题精简为 `"思考"`（附带按秒计算的用时与字数）且默认处于折叠状态（`isExpanded = false`），避免长思考链遮挡工具调用与最终答复。
24. **【工具图片视觉回传管线规范 (Visual Feedback Pipeline)】**：彻底解决 AI「盲排版」——工具产出的图片必须以视觉内容回传模型，而绝不能以 Base64 文本塞入 JSON：
    - **挂载**：`AiToolExecutionDispatcher.attachModelImagePreviews` 在每次工具执行后，将 `ToolContent.Image`（新增 `modelPreviewBase64` / `modelPreviewMimeType` 字段）经 `utils/ImageDownscaler.downscaleToDataUri` 降采样为长边 ≤768 的缩略图 Data URI（质量 80，WEBP 优先、编码不可用时降级 JPEG / PNG；缺省 MIME 按 WEBP 计），每个工具结果最多 4 张（`MAX_MODEL_PREVIEW_IMAGES`），缩略阶段的任何异常都不得使工具结果变为失败；
    - **记录**：`buildToolCallRecord` 把缩略图写入 `ChatToolCallRecord.modelImageUris`（Data URI，缺省 MIME `image/webp`），`imageUri` 仍保留原图供 UI 工具卡片展示；
    - **回传**：`AiAgentToolFeedback.buildFunctionResponses(records, imageBudget = 6)` 将 `modelImageUris` 解码为 `GeminiFunctionResponse.images`（`service/ai/GeminiFunctionImage`），单次模型请求内全部响应的图片合计 ≤6 张，超出部分丢弃；`AiAgentToolFeedback.appendToolRoundHistory` 只保留最近一轮的工具图片（历史项的 `images` 清空，避免 GenerateContent 回放 history 后重复发送同一批图片）；主循环、断点恢复与「重新生成」三条路径共用；
    - **协议映射**：`GeminiChatEngine.executeInteractionsStream` 在每个 `function_result` 输入项后追加 `{type: "image", data, mime_type}` 输入项，`executeGenerateContentStream` 在 `functionResponse` part 后追加 `inlineData` part，与用户附件图片项同构；
    - **去 Base64 文本**：`get_assets`（`includeImageData = true`）的文本 JSON 彻底删除 `imageData`，改为 `ToolContent.Text` + 多个 `ToolContent.Image`（契约详见 05 册 §二.6）；`generate_image` 同步等待结果删除 `imageUri` 字段，统一提示改用 `savedRelativePath`。
25. **【输入 Token 守卫、业界标准压缩重构与分级换锚自愈规范 (Input Token Guard & Standard Compaction)】**：
    - **业界标准自动压缩规则（`ChatCompressionManager` 唯一事实源）**：已彻底废除旧的按消息条数触发逻辑（`AUTO_COMPRESS_MESSAGE_THRESHOLD = 14` / `PRESERVE_RECENT_ROUNDS = 4`），统一采用：
      - `DEFAULT_BUFFER_RATIO = 0.15`（`15%` 窗口缓冲，达到 **`85%`** 水位自动触发压缩换锚）+ `MIN_BUFFER_TOKENS = 16_000L`（最小安全缓冲）；
      - `DEFAULT_KEEP_TOKENS = 15_000L`（倒序累加文本 Token 保留最近高保真对话，忽略历史图片二进制；提炼摘要时附加每条消息最近 ≤8 条 `toolCalls` 摘要以保留 `assetHash`、相对路径与变更页名）；
      - `buildLocalFallbackMemory` 提供零网络纯本地兜底记忆，确保远程摘要失败时仍可安全换锚清空 `latestInteractionId`。
    - **真实 Token 水位校准 + 增量估算兜底**：`AiAgentDelegate` 在工具循环每轮响应后优先读取服务端真实返回的 `result.totalTokens ?: result.promptTokens` 校准 `knownContextTokens`；网关未吐 `usage` 时再回退使用 `InteractionsInputSanitizer.estimateRoundDeltaTokens(request)` 累加估算；`InteractionsInputSanitizer.resolveModelWindowTokens(model)` 提供统一模型窗口基准（`model.inputTokenLimit`，≤0 回退 `600_000L`）。
    - **发送前守卫与 400 自愈**：`GeminiChatEngine.streamChat` 发送前 `isOverLimit` 超阈值则先 `sanitizeRequest`（支持 `stripAttachments` 可选剥离附件）再重估，仍超限则直接返回错误；请求失败且命中 `isInputTokenExceeded` 时引擎层自动清洗并重试一次（`sanitizedOnce`）；`ChatErrorClassifier` 优先判定 `ChatErrorType.INPUT_TOKEN_EXCEEDED`。
    - **工具循环内主动换锚与事中分级自愈**：`AiAgentDelegate` 在 `INTERACTIONS` 协议工具循环每轮发送前若 `knownContextTokens + delta >= resolveCompressThreshold(modelWindow)` 提前执行预防性压缩换锚（`buildPivotRequest`：切断 `previousInteractionId = null`、清图片、注入 `<design_memory>` + `<resume_context>`）；捕获 `INPUT_TOKEN_EXCEEDED` 时受 `maxRetries` 管控且物理封顶 `3` 次（第 1 级 LLM 摘要换锚，第 2~3 级零 LLM 纯本地强制换锚精简并清空 `functionResults`）。
    - **存量已超限报错会话 3 路零删消息修复**：`ChatErrorRecoveryPolicy` 已放开 `INPUT_TOKEN_EXCEEDED` 的 `canContinueExecution = true`，支持 ① 点击错误卡片「继续执行」 ② 点击顶部「压缩上下文」（`canCompressManually`，支持仅 2 条超长工具消息并带本地降级） ③ 直接发送新消息（自动检测上次 `INPUT_TOKEN_EXCEEDED` 报错并强制换锚清 `latestInteractionId`）三条路径救活会话。
    - **常驻时间线压缩标记卡片（对齐 OpenCode 风格）**：每次手动或自动压缩（`manual` / `preflight_auto` / `preflight_repair` / `loop_pivot` / `overflow_heal`）激活时，由 `ChatCompressionManager.appendRunningMarker` 立即在 `session.messages` 对应位置写入持久化 `VisualChatMessage(role = "system_compression", compressionRecord = ChatCompressionRecord(isRunning = true, ...))`，完成后经 `finalizeMarker` 原地更新为完成态（`llm_summary` / `local_fallback`）；`CommonChatMessageList` 直接在时间线原位置渲染可折叠 `CompressedHistoryCard`（展开显示触发方式、执行模式、时间戳、压缩/保留条数、Token 水位/窗口上限、节省估算、换锚状态、触发详情及 `AppMarkdown` 摘要正文），且所有 LLM 历史拼装与 Token 统计均跳过 `compressionRecord != null` 的纯 UI 留痕节点。
26. **【未知参数严格校验规范 (Strict Unknown-Parameter Rejection)】**：`AiToolExecutionDispatcher.dispatchToolCall` 对不在工具 `inputSchema.properties` 且不在上游注入白名单（`UPSTREAM_INJECTED_PARAM_KEYS`，仅 `projectName`）的参数直接返回错误 `Unknown parameter '<k>' for tool '<name>'. Accepted parameters: [...]`；`AiAgentDelegate`（判定在 `AiAgentToolFeedback.acceptsViewNameInjection`）仅向 schema 已声明 `viewName` 的工具（及例外集合 `edit_view_layout`）注入 `viewName`，因此该键无需进入白名单。由此杜绝 `capture_ui_snapshot(viewName = "MainPage")` 被静默忽略后 AI 得出错误结论；`capture_ui_snapshot` 的 schema 支持 `targetNodeId` / `region` / `mode`（`"offscreen"` | `"native"`，优先默认 `"offscreen"`，仅重大渲染问题使用 `"native"` 且优先搭配 `bringToFront=true`） / `bringToFront`（截图自动以缩略图回传模型），工具 `description` 同步声明不支持 `viewName` / `pageId` / `projectName`；出厂提示词第 16 条要求严格按工具 schema 传参、不得臆造参数名。
27. **【页面级离屏截图纳入核心工具集规范 (compose_page_screenshot)】**：`compose_page_screenshot` 纳入 `ToolExposurePolicy.CORE_TOOL_NAMES`（当前共 22 个核心工具），按 `pageId` 以设计分辨率经 Skia 离屏渲染整页（含引用子页面与绑定材质），渲染图经视觉回传管线自动回传模型用于与参考图对比；`capture_ui_snapshot` 仅保留窗口级 / 图元级截图；`reference_ui_reconstruction` 技能 Phase 5 与出厂提示词第 16 / 17 条统一要求页面级视觉核对使用 `compose_page_screenshot`，宣称「高度还原 / 已对齐」前必须持有回传的视觉证据。
28. **【AI 智能体会话修复的已知局限与行为变更声明】**：
    - **云端累积上下文与主动换锚**：Interactions 协议经 `previous_interaction_id` 续接时历史留存于云端，`sanitizeRequest` 仅清洗本地上行增量；当真实 Token 水位接近窗口 `85%` 或命中 `INPUT_TOKEN_EXCEEDED` 时，由 `AiAgentDelegate` 主动置空 `previousInteractionId` 并挂载 `<design_memory>` + `<resume_context>` 完成云端换锚；
    - **chat 作用域门禁规则不命中**：`ToolGatePolicyEvaluator` 在声明层与执行层的 `activeChatModel` 仍为 null，仅 `image` 作用域规则生效；
    - **未知参数由「静默忽略」改为「报错」**：短期可能增加 1 次模型往返，但可消除错误结论；
    - **Token 估算为近似值**：阈值取 0.7 倍上限留余量，仅用于触发清洗，不作为精确计量；
    - **图片回传增加云端上下文累积**：已通过缩略 + 单次 8 张 / 每请求 6 张预算控制，长会话下仍会逐步增长，由守卫兜底；
    - **素材哈希一致性副作用**（详见 05 册 §四）：`TurnCheckpoint` 回滚与撤销栈可能把旧哈希写回页面（下次加载/刷新自愈）；`selectedAssetHash` 等 UI 状态不重映射；`removeAssetBackground` 的「去背景保持原哈希」不再成立（下次加载/刷新会改为真实 SHA-256 并迁移引用）。
29. **【智能继续执行、错误自适应恢复与严禁切换协议规范】**：
    - **严禁切换 API 协议铁律**：在 AI 对话、工具流与错误恢复卡片（`ChatErrorActionCard` / `ChatErrorRecoveryPolicy`）中**永远禁止**实现或引导“切换 API 协议”的功能与提示；API 通信协议（`GENERATE_CONTENT` / `INTERACTIONS`）仅允许用户自行前往全局「设置」手动切换；
    - **重试次数严格遵循设置**：所有自动重试与自愈循环（`GeminiChatEngine` 网络重试及 `AiAgentDelegate` 的 `INPUT_TOKEN_EXCEEDED` 自动压缩自愈续跑）均统一读取 `chatEngine.resolveEffectiveMaxRetryCount()`，严禁硬编码额外静默重试；
    - **未识别服务端错误码记录与显式提示**：`ChatErrorClassifier` 在 `UNKNOWN` 分支自动提取未适配的 HTTP 错误码（`unrecognizedErrorCode`），通过 `AppLogger.w` 落盘并在 `ChatErrorActionCard` 展示开发者提示条，便于后续针对性适配；
    - **工具轨迹投影与断点智能续跑**：`AiAgentToolFeedback.buildHistoryItemText` 与 `buildResumeContextBlock` 将中断/失败消息的 `toolCalls` 摘要与 `errorMessage` 投影至历史上下文；`checkAndResumePendingAiTurn` 在远端 `interactionId` 过期时降级为本地历史续跑；用户点击错误卡片「继续执行」按钮（`resumeInterruptedTurn`）或输入短恢复指令（如「继续」「继续执行」「continue」）时自动注入 `<resume_context>` 并约束模型先核对最新状态、勿重复已完成工作。
30. **【断点快照增量持久化与流式引擎协程帧隔离规范】**：
    - **快照完整持久化与时间线还原**：`PendingAiTurnSnapshot` 同步持久化 `timelineSteps`、`assistantPrompt` 与 `assistantTimestamp`，且 `AiAgentDelegate` 在关键节点通过互斥锁串行增量落盘会话，恢复时完整还原或兜底合成历史时间线，杜绝断点续跑后思维链与正文气泡丢失；
    - **流式引擎协程状态机隔离**：`GeminiChatEngine.streamChat` 通过独立挂起函数 `executeSingleStreamAttempt` 隔离单次流式缓冲（`StringBuilder`）与重试循环协程帧（如 `sanitizedOnce`、`toolOverride`），彻底消除 Kotlin JVM 协程编译器局部变量槽位复用导致的 `ClassCastException: StringBuilder cannot be cast to Boolean`，保障网络断开重连稳定性。

---

> **导航**：[返回总览目录](README.md) · [上一章：05 素材资产管理与磁盘物理双向同步系统](05_asset_library_and_disk_sync.md) · [下一章：07 游戏工程管线与转译导出系统](07_game_project_pipeline_and_export.md)

