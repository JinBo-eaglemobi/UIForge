# AI 智能体会话修复后的延后优化项缺陷档案 (TODO Optimization)

> 本档案配套修复方案 `scratch/ai_agent_session_fix_plan.md`（根因审计见 `scratch/ai_session_audit_report.md`）。下列条目均为本轮修复中**已知但未纳入范围**的遗留点，在相关模块重启或重构前请先查阅。

## 一、 功能概述与当前实现现状

### 本轮已落地（桌面端 JVM 静态检查通过）：
1. **密钥脱敏链路**：新增 `SecretRedactor`，`GeminiClient` 日志与流量回调 URL 全量脱敏，`ImageJobManager.onLog`、`AppLogger` 日志出口统一脱敏，流量记录 URL 落盘前脱敏。
2. **视觉回传管线**：工具产出的图片经 `ImageDownscaler` 缩略（长边 ≤ 768）后，以 `GeminiFunctionResponse.images` 回传模型（Interactions 追加 `image` 项，GenerateContent 追加 `inlineData` part），单次模型请求 ≤ 6 张且历史中只保留最近一轮的工具图片；`get_assets` 文本 JSON 彻底移除 base64（改 `imageIndex`，单次最多附图 8 张）。
3. **输入 token 守卫与 400 自愈**：`InteractionsInputSanitizer` 发送前估算，超阈值先剥离内嵌图像与超长文本再重估；服务端返回 token 超限的 400 时自动清洗并重试一次；`ChatErrorType.INPUT_TOKEN_EXCEEDED` 归类纠偏。
4. **声明层门禁**：`buildToolConfigs` / `buildStudioCoreGeminiTools` 补传当前生图模型名并加载门禁目录，被 gate 禁用的工具不再下发给模型。
5. **批量生图轮询**：`query_image_job` 支持 `jobIds` 批量 + `waitSeconds` 工具内等待；`ImageJobManager` 新增注册竞态容忍。
6. **素材哈希一致性**：`AssetLibraryDelegate.revalidateAssetHashes` 在素材库加载、刷新与 `execute_script` 之后重算 SHA-256 短哈希并迁移页面引用。
7. **工具语义修正**：`list_assets` folder 前缀/末段匹配、`read_project_file` 目录回退列举、`LocalFileStorage`（JVM/Android）对目录返回 null、未知参数严格校验、`compose_page_screenshot` 纳入核心工具集。

---

## 二、 遗留缺陷与待优化技术核心 (Core Pending Issues)

### 🚨 待修复缺陷 1：GenerateContent 协议下「当前轮工具结果」重复发送
- **现象描述**：
  `GeminiChatEngine` 的 GenerateContent 路径先完整回放 `history`，再单独追加 `request.functionResults`；而委托每轮把同一批 `functionResponses` 同时写入 history 末项与顶层 `functionResults`，导致当前轮结果（文本）被发送两次。图片部分已由 `AiAgentToolFeedback.appendToolRoundHistory` 把 history 副本的 `images` 清空规避。
- **后续优化思路**：
  在引擎侧对「history 末项的 functionResults 与 request.functionResults 指向同一批次」做去重（例如比较 callId 序列后跳过其一），或在委托侧只保留一处来源。

### 🚨 待修复缺陷 2：工具门禁的 `activeChatModel` 两层均为 null
- **现象描述**：
  声明层 `buildStudioCoreGeminiTools` 与执行层 `dispatchToolCall` 调用 `evaluateBlockedTools` 时 `activeChatModel` 固定传 null，`targetModelScope = "chat"` / `"any"` 的门禁规则永不命中；`default_tool_gates.json` 当前只有 image 作用域规则，暂无实际影响。
- **后续优化思路**：
  参照 `ToolGatePolicyEvaluator.resolveActiveImageModelName()` 增加 `resolveActiveChatModelName()`，并在两层补传；同时把 `AiToolExecutionDispatcher` 与 `DiscoverToolsTool` 中内联的生图模型名解析统一改调 `resolveActiveImageModelName()`。

### 🚨 待修复缺陷 3：回合回滚与撤销栈可能把旧 assetHash 写回页面
- **现象描述**：
  `revalidateAssetHashes` 把账本与页面引用迁到新哈希后，若 `TurnCheckpoint` 快照取自迁移之前，回滚（或撤销/重做栈）会把旧哈希写回页面，而账本已是新哈希，形成悬挂引用；下次素材库加载/刷新时会再次自愈修复。
- **后续优化思路**：
  让 `TurnCheckpoint` 快照携带 `assetLibrary`，或在 `restoreTurnCheckpoint` 后按 `remapped` 映射重放迁移。

### ⚠️ 待优化缺陷 4：素材哈希迁移未覆盖 UI 状态字段
- **现象描述**：
  `selectedAssetHash` / `selectedAssetHashes` / `mattingAssetHash` / `draggedAssetHash` / `editingImageTarget.assetHash` / `renamingAsset` 不参与重映射，修复后选中态可能短暂丢失；图像编辑器中对同一素材「覆写原图」会走「另存」分支。
- **后续优化思路**：
  在账本纠偏处按 `remapped` 顺带重映射上述状态字段。

### ⚠️ 待优化缺陷 5：`removeAssetBackground` 的「去背景保持原哈希」设计前提不再成立
- **现象描述**：
  去背景后文件内容已变但刻意保持原哈希；下次加载/刷新时 `revalidateAssetHashes` 会改为真实 SHA-256 并迁移页面引用。功能自洽，但与 `docs/05` 历史上「Hash 守恒」的表述不一致（文档已同步声明该行为变化）。
- **后续优化思路**：
  评估是否在去背景流程内直接走统一的「重算哈希 + 迁移引用」通道，消除两类语义并存。

### ⚠️ 待优化缺陷 6：批量 `query_image_job` 的 UI 工具卡片仅内联首图
- **现象描述**：
  `ChatToolCallRecord.imageUri` 为单值，批量查询返回多张成功图时工具卡片只显示首张并挂「存入素材库」操作栏，其余图片仅以缩略图回传模型。
- **后续优化思路**：
  将 `imageUri` 扩展为列表（需处理会话 JSON 兼容与 `extractGeneratedImageUri` 消费方）。

### ⚠️ 待优化缺陷 7：`get_assets` 带图时首张原图 data URI 仍随会话持久化
- **现象描述**：
  `buildToolCallRecord` 既有逻辑把首个 `ToolContent.Image` 的完整 base64 写入 `ChatToolCallRecord.imageUri`，`get_assets` 附图时该字段体积较大并落入会话 JSON（相比旧实现 `rawOutput` 含全部 base64 已大幅减小）。
- **后续优化思路**：
  对非生图类工具改用缩略图（`modelPreviewBase64`）填充 `imageUri`，或改为落盘缓存路径引用。

### ⚠️ 待优化缺陷 8：Interactions 云端累积上下文本地不可裁剪
- **现象描述**：
  经 `previous_interaction_id` 续接时，历史留存于服务端，本地 `sanitizeRequest` 只能裁剪当前增量；云端上下文逼近上限时只能依赖 400 → 清洗重试 → 仍失败则提示「拆分任务」，无法真正缩减云端上下文。
- **后续优化思路**：
  结合 `ChatCompressionManager`（当前按消息条数阈值 14 触发）改为按 token 用量触发压缩，并在压缩后换锚（`latestInteractionId = null` 重新打包）。

### ⚠️ 待优化缺陷 9：`execute_script` 完整性校验警示仅模型可见
- **现象描述**：
  脚本改写素材后追加的 `[系统警告]` 文本进入 `rawOutput` 并回传模型，但 UI 卡片的 `resultSummary` 截断为 300 字，脚本输出较长时用户在界面上看不到该警告。
- **后续优化思路**：
  在工具卡片中对系统警告文本做置顶展示，或为 `ChatToolCallRecord` 增加独立 `systemNotice` 字段。

### ℹ️ 待适配项 10：非桌面平台未验证
- `AppLogger` 出口脱敏后，Android 不再经过 `Log.getStackTraceString` 对 `UnknownHostException` 链的刷屏抑制、JS 控制台不再收到可展开的异常对象、iOS 控制台格式变化——均未实机验证。
- `LocalFileStorage` 仅 JVM / Android 的 `readFromFile` / `readBytesFromFile` 增加了目录判定；iOS / JS 未改（JS 对目录本就抛异常后被工具层 catch 走目录回退分支）。

### ⚠️ 待优化缺陷 11：历史超限 Delegate 文件未按子域拆分完毕
- **现象描述**：
  `AiAgentDelegate.kt`（约 2900+ 行）与 `AssetLibraryDelegate.kt`（约 1800+ 行）为历史超限文件（约定 ViewModel/Manager/Service/Delegate 上限约 1000–1500 行并按子域拆分）。本轮新增子域已外移——工具反馈（`viewName` 注入判定 / `execute_script` 后置完整性校验 / FunctionResponse 与历史项装配）位于 `AiAgentToolFeedback`，素材哈希重校验算法位于 `AssetHashRevalidator`（`AssetLibraryDelegate.revalidateAssetHashes` 仅作一行门面），页面图元 `assetHash` 引用迁移位于 `AssetHashRemapper`——两文件外移后分别约 2850 行与 1640 行，Delegate 内净增量趋近 0；存量主体仍超限，按子域拆分另行立项。
- **后续优化思路**：
  另行立项将 `AiAgentDelegate` 的多轮工具循环 / 断点续跑 / 消息版本切换与重新生成 / traffic 归档，以及 `AssetLibraryDelegate` 的素材库加载与自愈扫描 / 外部导入管道 / 素材树交互 / 图片编辑落库等存量子域逐个外移为独立 Delegate 或子域引擎（宿主依赖经构造器注入，保持行为零变化），并同步 `PROJECT_STRUCTURE.md` 锚点。

---

## 三、 相关代码与核心资产清单
- **引擎与守卫**：`shared/src/commonMain/kotlin/com/uiforge/service/ai/GeminiChatEngine.kt`、`InteractionsInputSanitizer.kt`、`GeminiChatModels.kt`、`GeminiFunctionImage.kt`
- **错误分类**：`shared/src/commonMain/kotlin/com/uiforge/service/chat/ChatErrorClassifier.kt`、`ui/component/chat/bubble/ChatErrorActionCard.kt`
- **密钥脱敏**：`shared/src/commonMain/kotlin/com/uiforge/utils/SecretRedactor.kt`、`utils/AppLogger.kt`、`service/GeminiClient.kt`
- **工具分发与门禁**：`shared/src/commonMain/kotlin/com/uiforge/service/tool/ai/AiToolExecutionDispatcher.kt`、`service/tool/ai/AiToolRegistry.kt`、`service/tool/ToolGatePolicyEvaluator.kt`、`service/tool/ToolExposurePolicy.kt`、`manager/UiStudioSkillManager.kt`
- **图片缩略**：`shared/src/commonMain/kotlin/com/uiforge/utils/ImageDownscaler.kt`
- **生图任务**：`shared/src/commonMain/kotlin/com/uiforge/service/job/ImageJobManager.kt`、`service/tool/shared/QueryImageJobTool.kt`、`service/tool/shared/GenerateImageTool.kt`
- **素材查询**：`shared/src/commonMain/kotlin/com/uiforge/service/tool/shared/GetAssetsTool.kt`、`service/tool/ai/exclusive/ListAssetsTool.kt`
- **素材一致性**：`shared/src/commonMain/kotlin/com/uiforge/ui/uistudio/delegate/AssetLibraryDelegate.kt`、`ui/uistudio/delegate/AssetHashRevalidator.kt`（重校验算法）、`ui/uistudio/model/AssetHashRemapper.kt`（页面哈希引用迁移）、`ui/uistudio/model/AssetHashRevalidateResult.kt`
- **回合编排**：`shared/src/commonMain/kotlin/com/uiforge/ui/uistudio/delegate/AiAgentDelegate.kt`、`ui/uistudio/delegate/AiAgentToolFeedback.kt`（工具反馈）
- **会话模型**：`shared/src/commonMain/kotlin/com/uiforge/model/chat/VisualChatSession.kt`、`service/tool/ToolContent.kt`
- **压缩管理**：`shared/src/commonMain/kotlin/com/uiforge/service/chat/ChatCompressionManager.kt`
- **去背景流程**：`AssetLibraryDelegate.removeAssetBackground`
