# UIForge 项目结构与核心代码索引 (Project Structure Index)

> **文档定位**：面向 AI 与开发者的**全库唯一权威代码导航索引**。无需再执行全盘 `glob` / `grep` 盲搜，通过本索引即可直接定位任意模块、包、文件、核心类/Delegate、工具注册表、资源文件与运行时磁盘目录。  
> **分段读取导航**（常规任务仅 `read(offset=1, limit=55)`；冷门包按需局部 `read`）：`§一` 高频速查(`L9-30`) · `§二` 开关与符号锚点(`L31-51`) · `§三` 顶层与`~/.uiforge/`(`L52-94`) · `§四` 多端与`jvmMain`(`L95-123`) · `§五` 非UI层(`L124-178`) · `§六` UI层(`L179-228`) · `§七` 资源与文档(`L229-243`)  
> **技术栈**：Kotlin Multiplatform (KMP) + Compose Multiplatform、Ktor、kotlinx-serialization、Skiko；桌面端（JVM）为第一优先级平台。

---

## 一、 高频场景「直达定位」速查表 (Quick Lookup)

| 研发需求 / 问题域 | 直接查阅核心文件（均位于 `shared/src/commonMain/kotlin/com/uiforge/`，除非另有前缀） |
| :--- | :--- |
| **应用根入口 / 全局路由 / 快捷键** | `App.kt`、`model/app/AppScreen.kt`、`viewmodel/AppViewModel.kt`、`state/app/AppState.kt`、`state/app/AppGlobalState.kt` |
| **工程大厅 / 工程卡片 / 建工程向导** | `ui/feature/HomeScreen.kt`、`ui/feature/ModuleCard.kt`、`ui/feature/gameproject/GameProjectCreateScreen.kt`、`StandaloneUIProjectForm.kt` |
| **项目归档导出与导入 (.zip / .uiforge)** | `service/archive/{ProjectArchiveFilter, ProjectArchiveService}.kt`、`jvmMain/.../service/archive/ProjectArchiveService.jvm.kt`、`model/archive/*`、`ui/dialog/archive/{ProjectExportDialog, ProjectImportDialog}.kt`、`utils/FileSaver.kt` |
| **UI Studio 主工作台与三栏布局** | `ui/uistudio/UIStudioScreen.kt`、`UIStudioState.kt`、`UIStudioViewModel.kt`、`component/UIStudioToolStripeBar.kt`、`UIStudioSidePanelContainer.kt`、`UIStudioToolPanelHeader.kt`、`UIStudioCanvasArea.kt` |
| **UI Studio 领域 Delegate** | `ui/uistudio/delegate/`：`PageManagerDelegate`（视图）、`CanvasEditorDelegate`（图元树/撤销/变换）+ `BlockPropertyConverter`（类型迁移）、`AssetLibraryDelegate`（素材库）、`BitmapFontDelegate`（位图字体）、`ViewportDelegate`（视口/布局缓存）、`AiAgentDelegate`、`AiConfigDelegate`、`AiLayoutDelegate`、`ChatSessionDelegate`、`SliceImportDelegate`、`GameExportDelegate` |
| **UI Studio 画布选中 / 8 手柄 / 坐标** | `ui/uistudio/component/UIStudioCanvasArea.kt`、`UIStudioBlockItem.kt`、`UIStudioBlockSelectionOverlay.kt`、`utils/geometry/RectTransformHelper.kt`、`utils/UiGeometryHelper.kt`、`utils/UIBlockUtils.kt` |
| **UI Studio 属性检查器（20 类组件）** | `ui/uistudio/component/UIStudioPropertyPanel.kt`、`UIStudioMainViewInspector.kt`、`component/property/UIStudioSpecificProperties.kt` 及 19 个 `*PropertiesSection.kt` |
| **图元模型与树协议** | `model/ui/BaseBlock.kt`、`UIStudioBlock.kt`、`UIStudioPage.kt`、`UIStudioProjectConfig.kt`、`UIViewFolder.kt`、`BlockProperties.kt`、`UIBlockType.kt`、`SerialRect.kt` |
| **工程持久化 / 分页落盘** | `data/repository/TemplateRepository.kt`、`data/TemplateFile.kt`、`utils/LocalFileStorage.kt` |
| **素材库双向同步 / 切片导入 / 去背** | `service/studio/StudioAssetManagerService.kt`、`ui/uistudio/delegate/AssetLibraryDelegate.kt`（`healAssetLibrary` / `revalidateAssetHashes` 门面）、`ui/uistudio/delegate/AssetHashRevalidator.kt`（哈希重校验算法）、`ui/uistudio/model/AssetHashRemapper.kt`（图元 `assetHash` 引用迁移）、`service/assetsheet/*`、`ui/uistudio/verify/AssetSliceVerifyDialog.kt`、`service/LocalMattingService.kt`、`composeResources/files/scripts/remove_bg.py` |
| **位图字体管理与文本渲染** | `model/font/*`、`service/font/BitmapFontService.kt`、`service/tool/shared/ManageBitmapFontTool.kt`、`ui/component/RenderBitmapFontText.kt`、`ui/uistudio/delegate/BitmapFontDelegate.kt`、`ui/uistudio/dialog/{BitmapFontManagerDialog, component/BitmapFontGlyphRow, component/BitmapFontPreviewRow}.kt` |
| **AI 多轮对话 / 生图 / 流量日志** | `service/ai/GeminiChatEngine.kt`、`service/ai/InteractionsInputSanitizer.kt`（输入 Token 守卫）、`service/chat/ChatErrorClassifier.kt`、`service/chat/ChatErrorRecoveryPolicy.kt`、`service/AIGenerationService.kt`、`service/job/ImageJobManager.kt`、`utils/SecretRedactor.kt`（密钥脱敏）、`ui/uistudio/delegate/AiAgentDelegate.kt`、`ui/uistudio/delegate/AiAgentToolFeedback.kt`（工具反馈：完整性校验 / FunctionResponse 装配）、`ui/component/chat/*`、`ui/component/chat/traffic/StudioSessionLogDialog.kt`、`ui/uistudio/chat/UIProjectAiStudioDialog.kt` |
| **MCP 服务 / 双通道工具注册与策略** | `service/tool/ToolHub.kt`、`ToolExposurePolicy.kt`、`service/tool/mcp/McpToolRegistry.kt`、`service/tool/ai/AiToolRegistry.kt`、`AiToolExecutionDispatcher.kt`、`service/mcp/*`、`jvmMain/.../McpServerManager.kt` |
| **游戏工程脚手架 / UI 导出 / 图集打包 / 校验器** | `viewmodel/GameProjectViewModel.kt`、`ui/feature/gameproject/GameProjectWorkspaceScreen.kt`、`service/game/GameScaffoldBridge.kt`、`commonMain/.../service/game/{GameRuntimeLogEntry, GameRuntimeLogBuffer, GameUiLayoutSerializer, GameUiLayoutValidator}.kt`、`jvmMain/.../service/game/GameUiExportService.kt`、`service/atlas/AtlasPackerService.kt`、`MaxRectsBinPacker.kt`、`ui/uistudio/dialog/TextureSetManagerDialog.kt` |
| **外部文件只读隔离沙盒** | `service/sandbox/ExternalSandboxManager.kt`、`UifbBinaryCodec.kt`、`SandboxJsonLayoutParser.kt`、`ui/sandbox/ExternalSandboxScreen.kt` |
| **全局设计系统 / 公共组件 / 多语言** | `ui/theme/AppTheme.kt`、`AppSpacing.kt`、`ColorSchemeExt.kt`、`ui/component/*`、`ui/component/dialog/*`、`composeResources/values/strings.xml`、`values-zh/strings.xml` |
| **桌面端窗口 / JVM 启动 / 打包发布** | `desktopApp/src/main/kotlin/com/uiforge/main.kt`、`desktopApp/build.gradle.kts`、`shared/build.gradle.kts`、`.github/workflows/release.yml` |

---

## 二、 高频配置开关与关键符号锚点 (Key Configs & Symbol Anchors)

> **用法**：定位具体开关、下拉菜单、弹窗或状态字段时，优先按本节行号直达局部 `read(offset, limit)`，无需通读大文件全文。

| 业务域 | 精确文件与行号 | 关键类 / 字段 / 菜单锚点 |
| :--- | :--- | :--- |
| **AI 对话显隐与默认配置** | `ui/component/chat/CommonChatConfig.kt:69-90` | `CommonChatStudioConfig`：`showModelSelector`、`showApiFlavorSelector`、`showAttachmentPicker`、`showCanvasSnapshotAction`、`showSessionSearch`、`isEmbeddedMode`、`showInlineSessionSelector`、`defaultModel`、`defaultApiFlavor` |
| **AI 输入栏协议/模型弹窗** | `ui/component/chat/CommonChatInputBar.kt:164-165, 839-974` | `isModelMenuExpanded`（模型选择 `AppMenu` `L839-895`）、`isFlavorMenuExpanded`（`AppMenu("API 通信协议")` `L908-974`） |
| **AI 对话宿主配置入口** | `ui/uistudio/component/UIStudioEmbeddedChatPanel.kt:87`<br>`ui/uistudio/chat/UIProjectAiStudioDialog.kt:69` | 嵌入式右侧栏与独立弹窗各自的 `CommonChatStudioConfig(...)` 实例化处 |
| **UI Studio 运行态与持久化** | `ui/uistudio/UIStudioState.kt:76, 307` | `UIStudioState`（`isTransformMode`、`expandedFolderIds`、`expandedViewFolderIds`、`activeContainerId`）与 `UIStudioLayoutConfig`（`workspace_layout.json`） |
| **UI Studio 画布手势与 8 手柄** | `ui/uistudio/UIStudioScreen.kt`<br>`ui/uistudio/component/UIStudioCanvasArea.kt` | `UIStudioScreen`（`T` 键激活 / `Esc` 退出变换、`Space`/`H` 抓手）；`UIStudioCanvasArea`（`UIStudioBlockSelectionOverlay` + `UiGeometryHelper.updateViewport`） |
| **全局应用设置与快捷键** | `state/app/AppGlobalState.kt:25-40` | `AppGlobalState`：`currentScreen`、`themeMode`、`languageCode`、`apiFlavor`、`defaultImageGenModel`、`shortcuts`、`maxHistorySteps` |
| **双通道工具暴露策略** | `service/tool/ToolExposurePolicy.kt:16-47, 53-60`<br>`service/tool/ToolGatePolicyEvaluator.kt:91-102` | `CORE_TOOL_NAMES`（22 个开箱核心工具，含 `compose_page_screenshot`，`L16-47`）与 `EXCLUDED_AI_TOOL_NAMES`（`L53-60`）；`ToolGatePolicyEvaluator.ensureLoaded`（`L91`）/ `resolveActiveImageModelName`（`L100-102`，声明层与执行层共用的生图模型名来源） |
| **AI 智能体视觉回传、输入守卫与素材哈希一致性** | `service/tool/ai/AiToolExecutionDispatcher.kt:326-348, 353-400`<br>`ui/uistudio/delegate/AiAgentToolFeedback.kt:36-53, 61-89, 98-119`<br>`service/tool/shared/QueryImageJobTool.kt:45-66, 138-165`<br>`service/chat/ChatErrorClassifier.kt:13, 42-49`<br>`service/ai/GeminiChatEngine.kt:296-310, 361-367`<br>`ui/uistudio/delegate/AssetLibraryDelegate.kt:331`<br>`ui/uistudio/delegate/AssetHashRevalidator.kt:48-177` | `attachModelImagePreviews`（工具图片缩略回传，每结果 ≤4 张）与 `buildToolCallRecord`（写入 `modelImageUris`）；`withScriptIntegrityCheck`（`execute_script` 后置完整性校验）与 `buildFunctionResponses`（`imageBudget = 6`）；`query_image_job` 的 `jobId` / `jobIds` / `waitSeconds` schema 与 `pollUntilSettled` 批量轮询（轮询期间经 `onProgress` 回调进度）；`ChatErrorType.INPUT_TOKEN_EXCEEDED`（`classify` 首分支）；`streamChat` 发送前 Token 守卫与 400 自愈；`revalidateAssetHashes`（委托内一行门面，算法在 `AssetHashRevalidator.revalidate`） |
| **工程大厅与工程卡片** | `ui/feature/HomeScreen.kt:44`<br>`ui/feature/ModuleCard.kt:54` | `HomeScreen(...)`（大厅列表与删除确认）、`ModuleCard(...)`（蓝图封面与生成锁定状态） |
| **素材库双向同步与切片校对** | `service/studio/StudioAssetManagerService.kt:46, 533`<br>`ui/uistudio/verify/AssetSliceVerifyDialog.kt:55` | `StudioAssetManagerService.saveImageToLibrary`、`AssetSliceVerifyDialog`（图集导入与去背校对） |
| **游戏 UI 导出与图集配置** | `jvmMain/.../service/game/GameUiExportService.kt:34, 157` | `GameUiExportService.exportPageToGameProject`（布局转译、切片与图集导出） |
| **全局公共交互基础组件** | `ui/component/AppMenu.kt:55, 77`<br>`AppDropdownMenu.kt`<br>`AppDropdownSelect.kt`<br>`AppButton.kt:46` / `AppIconButton.kt:49` | `AppMenu` / `AppMenuTier`、`AppDropdownMenu`、`AppDropdownSelect`、`AppButton` / `AppButtonTier`、`AppIconButton` / `AppIconButtonTier` |

---

## 三、 仓库顶层拓扑与运行时数据目录

### 3.1 仓库根目录结构
```text
UIForge/
├── build.gradle.kts              # 根 Gradle 配置
├── settings.gradle.kts           # 模块声明 (:shared, :desktopApp, :androidApp, :webApp)
├── gradle.properties             # Kotlin daemon 与平台构建参数
├── gradle/
│   ├── libs.versions.toml        # Version Catalog 统一依赖版本（KMP/Compose/Ktor/Skiko/MCP SDK）
│   └── wrapper/                  # Gradle 9.3.1 Wrapper
├── .github/workflows/release.yml # GitHub Actions 按 Tag 后缀分平台发布 CI
├── .opencode/
│   └── agents/                   # 自定义智能体定义（forge-loop / hot-reloader / spec-verifier / ui-designer）
├── AGENTS.md                     # 仓库 AI 智能体核心工程规范
├── README.md                     # 仓库说明文档
├── PROJECT_STRUCTURE.md          # 本文档：全库结构与代码索引
├── scripts/                      # 辅助脚本目录
├── docs/                         # 权威功能规格说明书（README + 00~09 共10册 + components/01~05 + rules/ 工程规范）
├── shared/                       # 核心 KMP 共享业务与 UI 模块
├── desktopApp/                   # 桌面端 JVM 独立宿主壳
├── androidApp/                   # Android 宿主壳
├── webApp/                       # Web JS 浏览器宿主壳
├── iosApp/                       # iOS Xcode 独立宿主工程
└── todo_optimizations/           # 阶段性权衡延后的已知待优化记录
```

### 3.2 运行时本地数据目录 (`~/.uiforge/`)
由 `GlobalAppEnv` 与 `LocalFileStorage` 管理：
- `templates/{sanitizedProjectName}/`（或自定义保存父目录 `{customParentDir}/{sanitizedProjectName}/`，由 `ui_projects_registry.json` 映射）：
  - `template.json`：`UIStudioProjectConfig`（工程元信息、`projectDir`、`viewFolders`、`pageIndex` 轻量清单、`fontIndex` 字体清单、`exportConfig`、`gameProjectPath`）
  - `pages/{pageId}.json`：各平级视图 `UIStudioPage` 独立原子落盘
  - `fonts/{fontId}.json`：位图字体定义 `BitmapFontDefinition` 独立落盘
  - `asset_library.json` 与 `assets/`：素材库账本与本地切片资产
  - `viewport_cache.json`、`workspace_layout.json`：视图/容器缩放平移记忆、面板比例与文件夹展开态（`expandedFolderIds` / `expandedViewFolderIds`）
  - `sessions/{sessionId}.json`、`agent_config.json`、`agent_pref.json`、`reference_docs.json`：项目级 AI 会话、Agent 偏好与外链文档索引
- `ui_projects_registry.json`：自定义目录 UI Studio 项目路径映射注册表（`UIProjectRegistry`）
- `sessions/{safeScope}/{sessionId}/traffic/`：`{seq}_REQ.json` / `{seq}_RESP.json` 原始模型通信报文
- `prompts/`、`skills/`、`scripts/`：外部覆写优先的 AI 提示词、技能规范与 Python 抠图脚本
- `gameProjects/registry.json`：已纳管游戏工程注册表
- `logs/`、`screenshot_cache/`、`app.vmoptions`：分级日志、MCP 截图缓存与桌面端 JVM 参数覆写

---

## 四、 多端宿主壳工程与平台源码集

### 4.1 四端宿主模块
| 模块 | 关键文件与职责 |
| :--- | :--- |
| **`desktopApp/`** | `build.gradle.kts`（Tag 版本推导、JVM 参数与 MSI/EXE/DMG/DEB 打包）；`src/main/kotlin/com/uiforge/main.kt`（异常拦截、Windows UAC 自提权、`app.vmoptions` 启动注入与重启、`LocalAppExtensionRegistry` 注入、独立置顶 FPS HUD 与性能监控窗体宿主）；`extension/{DesktopExtensions, DesktopWindowChromeState}.kt`；`rendering/{SkikoRenderApiOption, SkikoGpuPriorityOption, SkikoBufferingOption, SkikoRenderingConfig, SkikoVmOptionsCodec, SkikoVmOptionsStore}.kt`（27 项 Skiko 参数与差分落盘）；`ui/{DesktopWindowDragArea, DesktopWindowControls, DesktopExitConfirmDialog, DesktopFpsHudWindow, DesktopPerformanceWindow}.kt`、`ui/settings/{DesktopSkikoRenderingSettings.kt, component/{SkikoSettingRowWrapper, SkikoTextSettingControl}.kt}`；`src/test/.../SkikoVmOptionsCodecTest.kt`；`resources/{app.manifest, app_icon.ico, app_icon.icns}`（`requireAdministrator` 与 Windows/macOS 多分辨率图标） |
| **`androidApp/`** | `build.gradle.kts`；`AndroidManifest.xml`；`src/main/kotlin/com/uiforge/MainActivity.kt`（Edge-to-Edge、初始化 Context 并挂载 `App()`）；`res/`（图标与 `strings.xml`） |
| **`webApp/`** | `build.gradle.kts`；`webpack.config.d/`（`force_dev_mode.js`, `https.js`, `webpack.resolve.js`）；`src/webMain/kotlin/com/uiforge/main.kt`（预加载 `AlimamaShuHeiTi-Bold.woff2` 后 `ComposeViewport` 挂载 `App()`）；`resources/{index.html, styles.css}` |
| **`iosApp/`** | Xcode 工程（独立于 Gradle）：`Configuration/Config.xcconfig`、`iosApp/{iOSApp.swift, ContentView.swift, Info.plist, Assets.xcassets}`，消费 `shared/iosMain` 导出的 `Shared.framework`（`MainViewControllerKt.MainViewController()`） |

### 4.2 `shared` 平台源码集 (`jvmMain` / `androidMain` / `jsMain` / `iosMain` / `commonTest`)
- **共性 `expect/actual` 桥接（四端均具备对应 `.jvm.kt` / `.android.kt` / `.js.kt` / `.ios.kt`）**：
  `Platform`、`AppWindowHolder`、`PlatformLocale`、`accessibility/PlatformSemanticsBridge`、`data/TemplateFile`、`manager/ConfigManager`、`service/{EnvironmentCheckService, FrameDropStackSampler, SystemMetricsCollector}`、`service/archive/ProjectArchiveService`、`service/cert/LocalSslCertBridge`、`service/game/GameScaffoldBridge`、`service/mcp/{McpController, McpClientConfigManager}`、`service/sandbox/UifbBinaryCodec`、`ui/theme/PlatformTheme`、`ui/uistudio/model/BuiltInTemplateResourceLoader`、`utils/{AppLogger, BlockingAwait, ConcurrentCollections, DeviceIdProvider, FileSaver, FileSystemExtend, FileUtils, ImageExtensions, LocalFileStorage, PlatformFileKitSupport, ResourceUtils}`。
- **桌面端/移动端特有 `actual`**：
  - `extend/ClipboardExtend.{jvm,android}.kt`、`ui/component/chat/drop/FileDropTarget.{jvm,android}.kt`
  - `ui/common/{ScrollbarAdapter, HorizontalScrollbarAdapter}.{jvm,android,js}.kt`
  - `ui/feature/gameproject/preview/GameHtmlPreview.{jvm,android,js}.kt`（JVM 使用 JCEF Chromium，Android 使用 WebView）
  - `service/{GitService, NodeEnvService, PnpmDependencyService, ResourceTreeService, ScriptExecutionService}.{jvm,android,js}.kt`（`ScriptExecutionService` 含 `iosMain` 实现）
  - `iosMain` 入口：`MainViewController.kt`
- **`jvmMain` 专属核心服务与工具（无其他端对应）**：
  - **游戏导出与脚手架**：`commonMain/.../service/game/GameUiLayoutSerializer.kt`（转译为 `tsCore.UIFactory` JSON）、`commonMain/.../service/game/GameUiLayoutValidator.kt`（导出、舞台诊断与 AI `edit_view_layout` 统一校验器）、`GameUiExportService.kt`（布局/切片/图集与清单导出）、`GameScaffoldService.kt`、`GameEnvironmentManager.kt`、`EffectiveExportDirs.kt`、`LocalPreviewServer.kt`（内置 HTTP / HTTPS 双模预览服务，绑定 `127.0.0.1` 随机空闲端口）、`EmbeddedPreviewBridge.jvm.kt` / `EmbeddedPreviewToolbarActions.jvm.kt` / `NativeToolbarVolumeSlider.jvm.kt` / `EmbeddedBrowserAudioController.jvm.kt` / `EmbeddedPreviewAudioPreferences.jvm.kt`（独立预览窗口工具栏音频控制、JCEF 全源音量/静音拦截与 `~/.uiforge/config.conf` 本地缓存持久化）、`service/cert/LocalSslCertManager.kt`（本地 Root CA / 叶子证书签发与多环境信任库发布引擎）、`service/cert/LocalSslCertEnvInstaller.kt`（增强 `openssl` 探测与跨平台自动安装自愈）
  - **内置 MCP 服务**：`service/mcp/McpServerManager.kt`（Ktor CIO + MCP Kotlin SDK Streamable HTTP 服务端）
  - **JCEF 与运行环境**：`service/CefEnvironment.jvm.kt`、`utils/SystemElevationHelper.kt`、`PythonEnvResolver.kt`、`DownloadSourceSpeedTester.kt`
  - **SLF4J 与命令审计日志**：`utils/{AppLoggerWrapper, AppLoggerSlf4jProvider, AppLoggerFactory, CommandLogger}.kt` + `resources/META-INF/services/org.slf4j.spi.SLF4JServiceProvider`
- **`shared/src/commonTest/kotlin/com/uiforge/`（12 个测试文件）**：
  `PathTest.kt`、`extension/ExtensionPipelineHelperTest.kt`、`service/GeminiModelsTest.kt`、`service/PerformanceMonitorTest.kt`、`service/atlas/MaxRectsBinPackerTest.kt`、`service/atlas/AtlasPackerServiceTest.kt`、`service/chat/ChatErrorClassifierTest.kt`、`service/tool/shared/CaptureUiSnapshotToolTest.kt`、`service/tool/shared/GetPerformanceMetricsToolTest.kt`、`ui/uistudio/delegate/AiAgentToolFeedbackTest.kt`、`service/canvas/ListPreviewExpanderTest.kt`、`ui/uistudio/component/CanvasHitTestTest.kt`。

---

## 五、 `shared/commonMain` 核心业务层索引 (`com.uiforge.*`)

### 5.1 根包、无障碍、事件与扩展
- **根包 (`com/uiforge/*.kt`)**：`App.kt`（根路由、全局弹窗宿主、焦点与快捷键分发）、`AppWindowHolder.kt`、`Platform.kt`、`PlatformLocale.kt`、`WithFontResourcesLoaded.kt`、`LoggingFactoryKt.kt`（遗留注释占位）。
- **`accessibility/`**：`PlatformSemanticsBridge.kt`、`ComposeAccessibilityGateway.kt`（语义节点检索、点击/输入派发与 Bounds 导出）。
- **`event/`**：`LogEvent.kt`。
- **`extension/`（16 个文件）**：通用平台扩展槽位框架：`AppExtensionRegistry.kt`、`AppExtensionSlots.kt`、`LocalAppExtensionRegistry.kt`、`WrapperSlotHost.kt`、`ExtensionPipelineHelper.kt`、`ExtensionPlacement.kt`、`ExtensionSlot.kt`、`OrderedExtensionSlot.kt`、`WrapperExtensionSlot.kt`、`ActionExtensionSlot.kt`、`OrderedExtensionItem.kt`、`OrderedExtensionEntry.kt`、`WrapperExtension.kt`、`SettingsExtensionContext.kt`、`SettingsCategoryExtension.kt`、`SettingsSectionExtension.kt`。
- **`extend/`**：`ClipboardExtend.kt`、`CommonExtend.kt`、`ContextMenuExtend.kt`、`KeyboardExtend.kt`、`KtorExtend.kt`。

### 5.2 `data/`、`manager/`、`state/`、`viewmodel/`
- **`data/`**：
  - `TemplateFile.kt`、`TemplateFileSerializer.kt`（强类型相对路径持久化）
  - `repository/TemplateRepository.kt`（`UIStudioProjectConfig` 与 `pages/{id}.json` 分包读写、`createStudioProject`、兼容降级解析旧工程）
  - `remote/ApiConfig.kt`、`remote/NetworkClient.kt`（Gemini REST / Interactions / File API 端点与 Ktor 单例）
- **`manager/`**：
  - `AppConfigStore.kt`、`BackgroundTaskManager.kt`、`NotificationManager.kt`、`ConfigManager.kt`、`CalibrationOptionsManager.kt`、`CloudAssetManager.kt`、`DeviceIdManager.kt`、`EnvironmentCacheManager.kt`、`ExternalDocManager.kt`、`GameProjectManager.kt`、`PromptManager.kt`、`PromptPresetManager.kt`、`ScriptManager.kt`、`SessionCacheManager.kt`、`SessionTrafficStore.kt`、`TrafficLogPreferences.kt`、`UiStudioSkillManager.kt`（`buildToolConfigs` `:202-223`）、`resource/ExternalResourceLoader.kt`
- **`state/`**：
  - `app/AppGlobalState.kt`、`app/AppState.kt`
  - `ui/ProjectState.kt`、`ui/GameProjectFormState.kt`
  - `sandbox/ExternalSandboxState.kt`、`MentionState.kt`
- **`viewmodel/`**：
  - `AppViewModel.kt`、`AppSettingsViewModel.kt`、`AppUpdateViewModel.kt`、`AppEnvViewModel.kt`、`GameProjectViewModel.kt`
  - *(注：`UIStudioViewModel` 位于 `ui/uistudio/UIStudioViewModel.kt`)*

### 5.3 `model/`（领域数据模型，144 个文件）
| 子包 | 核心模型 |
| :--- | :--- |
| **`model/` 根 & `model/ai/`** | `SystemMetrics.kt`、`FrameDropEvent.kt`、`FrameDropSeverity.kt`、`FrameDropThresholdConfig.kt`、`CapturedUiStack.kt`、`LivePerformanceSummary.kt`；`model/ai/`：`AiModelInfo.kt`、`ImageModelCapabilities.kt`、`AiModelCatalog.kt`、`AiModelRole.kt`、`AiModelDefaultsConfig.kt`、`AiModelDefaults.kt`、`AiModelGroup.kt`、`AiModelMeta.kt`、`AiModelResolver.kt`、`ToolGateRule.kt`、`ToolGateCatalog.kt` |
| **`model/archive/`（8 个）** | `ProjectArchiveManifest.kt`、`ProjectArchiveScanResult.kt`、`ProjectArchiveInspectResult.kt`、`ProjectArchiveProgress.kt`、`ProjectImportConflictStrategy.kt`、`ProjectArchiveResult.kt`、`ProjectArchiveFileCategory.kt`、`ProjectArchiveFileEntry.kt` |
| **`model/font/`（4 个）** | `BitmapFontMode.kt`、`BitmapFontGlyph.kt`、`BitmapFontDefinition.kt`、`BitmapFontIndexItem.kt` |
| **`model/ui/`** | `BaseBlock.kt`、`UIStudioBlock.kt`、`UIStudioPage.kt`、`UIPageExtensionType.kt`、`UIStudioPageIndexItem.kt`、`UIStudioProjectConfig.kt`、`UIProjectRegistry.kt`、`UIViewFolder.kt`、`UIStudioNestingContract.kt`、`BlockProperties.kt`（`TextStyled`/`ImageResizeMode`/`NinePatchConfig`/`BlockProperties`）、`UIBlockType.kt`、`UIBlockTypeSerializer.kt`、`SerialRect.kt`、`SerialRectSerializer.kt`、`DropPosition.kt` |
| **`model/export/`** | `PreviewUrlParam.kt`、`EmbeddedPreviewAudioState.kt`、`UIExportConfig.kt`、`UIExportFormat.kt`、`AtlasMetadataFormat.kt`、`UIExportManifest.kt`、`UIFactoryLayoutBundle.kt`、`UIFactoryPanelConfig.kt` |
| **`model/sandbox/`** | `SandboxDocumentTab.kt`、`SandboxContentType.kt`、`SandboxLayoutPage.kt`、`SandboxLayoutNode.kt`、`SandboxLayoutFormat.kt`、`SandboxJsonNode.kt`、`SandboxJsonKind.kt`、`SandboxTransitionDef.kt`、`SandboxRelationItem.kt`、`SandboxRelationCategory.kt`、`SandboxAssetResolution.kt`、`SandboxUifbMetadata.kt`、`UifbDecodeOutcome.kt`、`MarkdownHeadingItem.kt` |
| **`model/controller/`** | 统一控制器领域模型（UI Studio 与外部沙盒共用）：`ControllerPageDef.kt`、`ControllerDef.kt`、`ControllerBindingRole.kt`、`ControllerBinding.kt`、`ResolvedControllerState.kt` |
| **`model/gameproject/`** | `GameProjectInfo.kt`、`GameProjectRegistry.kt`、`GameProjectSession.kt`、`GameProjectKind.kt`、`GameProjectInspection.kt`、`GameLanguage.kt`、`ForgeGameProjectConfig.kt`、`CloneStep.kt`、`CloneProgress.kt`、`GitCredentialInfo.kt`、`NodeEnvStatus.kt`、`PnpmDependencyStatus.kt`、`PackageManagerMode.kt`、`ResourceTreeNode.kt`、`DebugBridgeModels.kt` |
| **`model/chat/` & `api/`** | `VisualChatSession.kt`（含 `ChatMentionTag`/`ChatToolCallRecord`/`VisualChatMessage`）、`ChatCompressionRecord.kt`、`ChatTimelineStepType.kt`、`ChatTimelineStep.kt`、`ThinkingLevel.kt`、`MentionItem.kt`、`TrafficRecord.kt`；`api/{ChatMessage, GitHubRelease, GitHubAsset, InteractionModels, gemini/GeminiFile*}` |
| **`model/app/` & 其余** | `AppScreen.kt`（`HOME`/`GAME_PROJECT_MANAGER`/`GAME_PROJECT_WORKSPACE`/`UI_STUDIO`/`EXTERNAL_SANDBOX`）、`ApiFlavor.kt`、`BackgroundTaskCategory.kt`、`BackgroundTaskItem.kt`、`BackgroundTaskStatus.kt`、`NotificationFilterType.kt`、`NotificationRecord.kt`、`CachedEnvironmentState.kt`、`DeviceIdentity.kt`、`EnvironmentStatus.kt`、`LayoutMode.kt`、`PipPackageInfo.kt`、`TopPipPackageInfo.kt`、`PromptLanguage.kt`、`ReferenceDisplayMode.kt`、`RemoteSourceMetadata.kt`、`SettingCategory.kt`、`ShortcutAction.kt`、`ThemeMode.kt`、`UIModule.kt`、`UIStyleMode.kt`、`UpdateInfo.kt`；`assetsheet/AssetSheetModels.kt`；`code/{CodeFoldScope, VisibleCodeProjection}.kt`；`skill/{UiStudioSkill, SkillMarkdownParser}.kt`；`prompt/PromptKey.kt`；`history/HistoryEntry.kt`；`crash/CrashPayload.kt` |

### 5.4 `service/`（业务引擎、双通道工具与导出管线）
- **`service/tool/`（统一工具域，63 个文件）**：
  - **中立契约与策略**：`ToolDefinition.kt`、`ToolHub.kt`（`"ai"` / `"mcp"` 双源聚合）、`ToolExposurePolicy.kt`（`CORE_TOOL_NAMES` 23 个核心工具（含 `compose_page_screenshot`、`get_performance_metrics`）+ `EXCLUDED_AI_TOOL_NAMES`）、`ToolGatePolicyEvaluator.kt`（外置模型-工具门禁求值；`resolveActiveImageModelName` `:100-102` 供声明层与执行层共用生图模型名）、`ToolAnnotations.kt`、`ToolContent.kt`（`Image.modelPreviewBase64` / `modelPreviewMimeType` 承载回传模型的缩略图）、`ToolResult.kt`
  - **AI 通道 (`service/tool/ai/`)**：`AiToolRegistry.kt`（`buildStudioCoreGeminiTools` `:170-197`，`suspend` + `ensureLoaded()` + 门禁过滤）、`AiToolExecutionDispatcher.kt`（`dispatchToolCall` `:254-321`，未知参数严格校验 `:274-284`；`attachModelImagePreviews` `:326-348`；`buildToolCallRecord` `:353-400` 写入 `modelImageUris`）；专属工具 `exclusive/`：`CalculateGeometryTool`、`GetCurrentTimeTool`、`ListAssetsTool`（`folder` 前缀/末段匹配 `:89-92`）、`ReadProjectFileTool`（目录列举分支 `:74-85`）、`ReadSkillSpecTool`、`SearchSkillsTool`、`WebFetchTool`
  - **MCP 通道 (`service/tool/mcp/`)**：`McpToolRegistry.kt`；专属工具 `exclusive/`：`GetUiRoadmapTool`、`GetSemanticTreeTool`、`ClickUiNodeTool`、`SetUiInputTextTool`、`SetProjectGeneratingStatusTool`
  - **双通道共享 (`service/tool/shared/`，43 个文件)**：`ToolCategoryDictionary.kt`、`DiscoverToolsTool.kt`、`ExecuteScriptTool.kt`、`CreateTemplateTool.kt`、`GetTemplateTool.kt`、`ListTemplatesTool.kt`、`SaveProjectTool.kt`、`AddBlockTool.kt`、`UpdateBlockTool.kt`、`MoveBlockTool.kt`、`DeleteBlockTool.kt`、`EditViewLayoutTool.kt`、`DiagnoseViewDataTool.kt`、`ImportAssetSheetPipelineTool.kt`、`ProcessImageSkiaTool.kt`、`ManageAssetLibraryTool.kt`、`ManageBitmapFontTool.kt`、`GetAssetsTool.kt`（`includeImageData` 附图契约：`imageIndex` / `imageOmitted` / `attachedImageCount` / `imageNote`，单次 ≤8 张、文本无 Base64）、`SaveImageToAssetLibraryTool.kt`、`GenerateImageTool.kt`、`QueryImageJobTool.kt`（批量语义：`jobId` / `jobIds` / `waitSeconds` schema `:47-66`，`timeoutMs = 75_000` `:45`，`pollUntilSettled` `:138-165`（轮询期间经 `onProgress` 回调进度））、`RemoveBackgroundTool.kt`、`BakeNinePatchTool.kt`、`ComposePageScreenshotTool.kt`（核心工具集；页面级离屏渲染图自动回传模型）、`CompareWithReferenceTool.kt`、`CaptureUiSnapshotTool.kt`（`targetNodeId` / `region` / `mode` (`offscreen` | `native`) / `bringToFront`，schema `:60-90`）、`ListChatSessionsTool.kt`、`GetTrafficRecordTool.kt`、`GetRuntimeStatusTool.kt`、`GetPerformanceMetricsTool.kt`（实时 FPS/帧耗时/系统样本/掉帧场景归因及 `app_perf.log` 尾日志）、`CheckEnvTool.kt`、`GetJobStatusTool.kt`、`CancelJobTool.kt`、`ListPromptsTool.kt`、`GetPromptTool.kt`、`SavePromptTool.kt`、`ResetPromptTool.kt`、`ListMattingPresetsTool.kt`、`InvokeAiTextTool.kt`、`AskUserQuestionTool.kt`、`AskUserChoiceTool.kt`、`AskUserConfirmationTool.kt`、`NotifyUserTool.kt`
- **`service/ai/`**：`GeminiChatEngine.kt`（`streamChat` `:279-380`：发送前 Token 守卫 `:296-310`、400 自愈 `:361-367`；工具图片 part 追加：GenerateContent `:540, 568`、Interactions `:806-814`）、`GeminiChatModels.kt`（`GeminiFunctionResponse.images`）、`GeminiFunctionImage.kt`（`function_result` 随行的图片载荷）、`InteractionsInputSanitizer.kt`（`estimateInputTokens` `:33-52`、`resolveInputTokenLimit` `:54-57`、`sanitizeRequest` `:89-100`、`isInputTokenExceeded` `:102-108`）、`UnifiedAiModels.kt`、`ChatPayloadAssembler.kt`、`ChatPayloadViewProjector.kt`、`ChatCompressionManager.kt`、`ImageGenIntentDetector.kt`
- **`service/mcp/`**：`McpController.kt`、`McpConfig.kt`、`McpClientModels.kt`、`McpClientConfigManager.kt`、`McpUiActionPipeline.kt`（仅持有 `activeUiStudioViewModel`）、`McpInteractionBridge.kt`、`McpJobManager.kt`、`McpTrafficInspector.kt`、`McpTrafficModels.kt`、`UiRoadmapModel.kt`（`UiRoadmapRegistry`）、`McpCommandDictionary.kt`
- **`service/studio/`**：`UiStudioLayoutService.kt`、`StudioAssetManagerService.kt`、`LayoutDiffCalculator.kt`、`NameConflictPolicy.kt`
- **`service/archive/`**：`ProjectArchiveFilter.kt`（归档包含/排除与目录剪枝规则，复用 `GitIgnoreMatcher` 作用域忽略规则）、`ProjectArchiveService.kt`（跨平台 `expect object`，JVM 实现位于 `jvmMain` 改用 `Files.walkFileTree` 防软链接穿透，支持多线程并发扫描、生产者-消费者预读与 `ZipEntry.STORED` 直存）
- **`service/atlas/`**：`MaxRectsBinPacker.kt`、`AtlasPackerService.kt` 及 `Atlas{SpriteInput, SizeItem, PageLayout, PackedFrame, PageResult, PackResult}.kt`
- **`service/font/`**：`BitmapFontService.kt`（位图字体增删改查、字形规范化与轻量索引双向同步）
- **`service/game/`**：`GameScaffoldBridge.kt`（跨平台契约，具体实现在 `jvmMain/service/game/`）
- **`service/controller/`**：`ControllerLogicEngine.kt`（统一控制器解析、绑定提取与状态演算引擎，UI Studio 与外部沙盒共用）
- **`service/sandbox/`**：`ExternalSandboxManager.kt`、`UifbBinaryCodec.kt`、`SandboxJsonLayoutParser.kt`、`SandboxLayoutMetadataExtractor.kt`、`SandboxAssetResolver.kt`、`SandboxMarkdownHeadingParser.kt`、`SandboxSecurityConfig.kt`、`SandboxParseOutcome.kt`、`SandboxPageParseStats.kt`、`AtlasFrameEntry.kt`
- **`service/assetsheet/`、`canvas/`、`chat/`、`job/` 与顶层**：`AssetSheetAiDetector.kt`、`AssetSheetNormalizer.kt`；`CanvasScreenshotService.kt`、`ListPreviewExpander.kt`（多层嵌套 LIST 独立展开与防跨层覆盖）；`ChatErrorClassifier.kt`（`ChatErrorType.INPUT_TOKEN_EXCEEDED` `:13`，`classify` 首分支 `:42-49`，未识别错误码提取）、`ChatErrorRecoveryPolicy.kt`（错误自适应恢复决策）；`ImageJobManager.kt`（`awaitJobCompleted` `:130-157`、`awaitJobRegistration` `:165-172`、`onLog` 脱敏 `:256`）、`ImageJobRecord.kt`、`ImageJobStatus.kt`；顶层 `AIGenerationService.kt`、`BaseImageGenerator.kt`、`GeminiImageGenerator.kt`、`GeminiClient.kt`（`logRequest` `:177-185` 单行摘要回调，`onRawTraffic` 回调 URL 统一脱敏）、`ContextCompressionEngine.kt`、`LocalMattingService.kt`、`UpdateService.kt`、`EnvironmentCheckService.kt`、`NodeEnvService.kt`、`ScriptExecutionService.kt`、`PnpmDependencyService.kt`、`GitService.kt`、`GitIgnoreMatcher.kt`、`GameProjectCloneService.kt`、`ResourceTreeService.kt`、`SystemMetricsCollector.kt`、`SystemPerformanceMonitor.kt`、`PerformanceMonitor.kt`、`PerformanceContextTracker.kt`、`PerformanceContextSnapshot.kt`、`FrameDropStackSampler.kt`、`PerformanceWindowController.kt`

### 5.5 `utils/`（通用工具层）
- **存储与环境**：`LocalFileStorage.kt`、`GlobalAppEnv.kt`、`FileUtils.kt`、`FileSystemExtend.kt`、`FilePicker.kt`、`FileSaver.kt`、`MultiFilePicker.kt`、`PlatformFileKitSupport.kt`、`FileDownloader.kt`、`ResourceUtils.kt`、`JvmOptionsDefaults.kt`、`EnvCliPromptCoordinator.kt`
- **几何、图元与图像**：`UiGeometryHelper.kt`（视口投影与 `BaseBlock` 窗口裁剪框）、`UIBlockUtils.kt`（`bindParents` / `findHitBlock` / `findDirectScopeHitBlock` / `toAbsoluteBounds` / `toLocalBounds` 等）、`geometry/RectTransformHelper.kt`（8 手柄锚定拉伸算法）、`SmartEdgeSnapper.kt`、`PatternOverlapEvaluator.kt`、`TextDimensionCalculator.kt`、`PlatformTextMeasurer.kt`、`ImageUtils.kt`、`ImageExtensions.kt`、`ImageCacheManager.kt`、`ImageDownscaler.kt`（`downscaleToDataUri` `:28-63` 回传模型缩略图长边 ≤768 / `decodeDataUri` `:65-77`）
- **资产、代码与通信辅助**：`asset/{AssetFileNameGuard, AssetManifestHelper}.kt`、`code/CodeScopeFoldingEngine.kt`、`AppJson.kt`（`looseJson`）、`JsonFormatterUtils.kt`、`AppLogger.kt`（`log()` `:195-205` 出口统一脱敏、`redactedStackTraceOf` `:100`）、`LogFilterType.kt`、`SecretRedactor.kt`（`redact` / `redactUrl` / `mask`）、`GlobalCrashState.kt`、`TrafficSummaryExtractor.kt`、`Toast.kt`、`ConfirmedActionHelper.kt`、`ShortcutUtils.kt`、`RetryingClipboard.kt`、`MentionFuzzyMatcher.kt`、`ConcurrentCollections.kt`、`BlockingAwait.kt`

---

## 六、 `shared/commonMain/kotlin/com/uiforge/ui/` 表现层索引（330 个文件）

### 6.1 `ui/theme/` 与 `ui/common/`
- **`ui/theme/`**：`AppTheme.kt`（`IndustrialDarkColorScheme` / `AppShapes` / 紧凑排版）、`AppSpacing.kt`（`LocalAppSpacing`、5 阶弹窗宽度 Tokens）、`ColorSchemeExt.kt`、`PlatformTheme.kt`
- **`ui/common/`**：`ScrollbarAdapter.kt`、`HorizontalScrollbarAdapter.kt`、`ScrollEdgeNavCapsule.kt`、`ScrollEdgeNavConfig.kt`

### 6.2 `ui/component/`（全局公共基础组件，110 个文件）
| 子包 | 核心组件清单 |
| :--- | :--- |
| **`component/` 根（39 个）** | 按钮与菜单：`AppButton` / `AppButtonTier` / `AppButtonVariant`、`AppIconButton` / `AppIconButtonTier` / `AppIconButtonVariant`、`AppMenu` / `AppSubMenu` / `AppMenuItemRow` / `AppMenuSectionHeader`、`CursorMenuAnchor`、`AppDropdownMenu`、`AppDropdownSelect` / `AppDropdownSelectVariant`；输入与检查器：`AppSearchField`、`DropdownInputField`、`NumberOutlinedTextField`、`SelectAllOutlinedTextField`、`InspectorPropRow`、`InspectorCheckboxRow`、`InspectorSectionHeader`、`InspectorSegmentedIconGroup` / `Option`；文本与图元：`RenderStyledText`、`RenderBitmapFontText`、`UbbTextParser`、`TextAlignmentExt`、`TextStyleEditor`、`UIBlockTypeExt`；布局与系统：`AppTopBar`、`FpsHudOverlay`、`VerticalSplitter`、`HorizontalSplitter`、`AppFocusCoordinator`、`AppToast`、`AppTooltip`、`BackgroundTaskCapsule`、`SystemResourceCapsule` / `SystemResourceBentoPopup` |
| **`component/chat/`（19 个）** | `CommonChatStudioContent`、`CommonChatStudioDialog`、`CommonChatInputBar`、`CommonChatMessageList`、`CommonChatSessionSidebar`、`CommonChatSessionItem`、`CommonChatConfig`、`CommonImageLightbox`、`CommonModelSelectionMenu`、`CommonThinkingLevelSelector` / `Card`、`CommonSystemInstructionDialog` / `Card`、`CommonConfirmModalOverlay` / `CommonConfirmCard`、`CanvasSnapshotAttachmentPill` / `PreviewDialog`、`CompressedHistoryCard`、`LayoutDiffSummaryCard` |
| **`chat/bubble/`（6 个）** | `CommonUserBubble`、`CommonModelBubble`、`CommonGeneratingBubble`、`ThinkingProcessCard`、`ToolExecutionStatusCard`、`ChatErrorActionCard` |
| **`chat/cards/` & `empty/`（3 个）** | `LocalToolExecutionCard`、`UiLayoutArtifactCard`；`CommonChatEmptyWelcomeView` |
| **`chat/drop/` & `scroll/`（5 个）** | `DropOverlayBox`、`FileDropTarget`；`ChatScrollMemoryManager`、`ChatScrollToBottomButton`、`ChatTimeDivider` |
| **`chat/mention/`（12 个）** | `MentionDropdownPanel`、`MentionCategoryHeader`、`MentionItemRow`、`MentionPillBar`、`MentionPillChip`、`MentionHoverPreviewPopup`、`MentionHoverPreviewCard`、`MentionHoverPreviewConfig`、`MentionHoverAssetPreview`、`MentionHoverCanvasPreview`、`MentionHoverDocPreview`、`MentionHoverSlicePreview` |
| **`chat/skill/`（4 个）** | `CommonSkillSelectionMenu`、`SkillItemCard`、`SkillModeItemCard`、`SkillSelectorPill` |
| **`chat/traffic/`（6 个）** | `StudioSessionLogDialog`、`TrafficListToolbar`、`TrafficRecordCard`、`TrafficPayloadViewer`、`TrafficSortOrder`、`StatsInfo` |
| **`component/dialog/`（8 个）** | `AppDraggableDialog`、`AppDraggableAlertDialog`、`AppDialogHeader`、`DraggableDialogState`、`DraggableDialogExtensions`、`DialogResizeEdge`、`AppCrashDialog`、`BackgroundTasksDialog` |
| **`component/icon/` & `topbar/`（3 个）** | `SidebarToggleIcons`；`HomeTopBarItems`、`TopBarItem` |
| **`component/markdown/`（6 个）** | `AppMarkdown`、`AppMarkdownCodeBlock`、`AppMarkdownCodeHeader`、`CodeBlockScrollCoordinator`、`CodeLineFoldHandle`、`LocalMarkdownConfig` |

### 6.3 `ui/dialog/`、`ui/feature/` 与 `ui/sandbox/`
- **`ui/dialog/`（51 个文件）**：
  - 根：（已将通知中心迁入 `ui/uistudio/component/UIStudioNotificationsPanel.kt`）
  - `archive/`：`ProjectExportDialog.kt`、`ProjectImportDialog.kt` 及 `component/{ProjectExportTreeNode, ProjectExportTreeRow, ProjectExportTreeSection}.kt`
  - `asset/`：`CloudAssetDialog.kt`、`ImageEditorDialog.kt`
  - `doc/`：`DocumentPreviewDialog.kt`
  - `mcp/`：`McpServerDialog.kt`、`McpTrafficInspectorDialog.kt` 及 `component/{ClientBentoCard, CollapsibleSectionCard, CommandDictionaryDialog, TrafficRecordItem}.kt`
  - `onboarding/`：`OnboardingStep.kt`、`OnboardingWizardDialog.kt`、`OnboardingWelcomeStep.kt`、`OnboardingWorkspaceStep.kt`、`OnboardingAiEnvStep.kt`、`OnboardingReadyStep.kt` 及 `component/{OnboardingSegmentedTabs, OnboardingThemePreviewCards}.kt`
  - `system/`：`AppConfirmDialog.kt`、`AppImportConflictDialog.kt`、`AppSettingsDialog.kt`、`AskUserQuestionDialog.kt`、`HelpDialog.kt`、`LogViewerDialog.kt`、`McpInteractionHost.kt`、`PerformanceMonitorDialog.kt`、`component/{CustomAnswerOptionCard, QuestionOptionCard, PerformanceOverviewStrip, PerformanceLogItemCard, PerformanceMonitorPanel}.kt`、`settings/{AboutSection, AISettings, EnvironmentSettings, GeneralSettings, PromptSettings, SettingSharedUI, ShortcutSettings}.kt` 及 `settings/component/{EnvironmentCoreItemCard, EnvironmentItemLogPanel, EnvironmentMarketPackageCard, EnvironmentPipPackageCard, PromptTemplateFlowRow, SettingGroupHeader, SettingItemRow, SettingSectionCard, ShortcutSettingRow}.kt`
- **`ui/feature/`（30 个文件）**：
  - 根：`HomeScreen.kt`、`ModuleCard.kt`
  - `gameproject/`：`GameProjectCreateScreen.kt`、`GameProjectWorkspaceScreen.kt`、`GameProjectCloneDialog.kt`、`GameProjectCard.kt`、`NewGameProjectCard.kt`、`preview/GameHtmlPreview.kt`、以及 `clone/component/*`（5 个）、`create/component/*`（6 个）、`workspace/*`（7 个 + `property/component/*` 4 个）
- **`ui/sandbox/`（17 个文件）**：
  - `ExternalSandboxScreen.kt` 及 `component/*`（16 个：多标签栏、只读工具栏、布局预览/树/检查器、JSON 结构树、Markdown 大纲与拖放路由）

### 6.4 `ui/uistudio/`（UI Studio 独立工作台，140 个文件）
- **根（3 个）**：`UIStudioScreen.kt`、`UIStudioState.kt`、`UIStudioViewModel.kt`
- **`chat/`（1 个）**：`UIProjectAiStudioDialog.kt`
- **`delegate/`（14 个）**：`AiAgentDelegate`（工具反馈调用点 `:307, 361, 1701, 1709, 2066, 2076, 2638, 2648`、traffic `url` 脱敏 `:1809, 1916, 2468, 2554`）、`AiAgentToolFeedback`（`VIEW_NAME_INJECTION_EXCEPTIONS` `:23`、`acceptsViewNameInjection` `:26`、`withScriptIntegrityCheck` `:36-53`、`buildFunctionResponses` `:61-89`、`appendToolRoundHistory` `:98-119`）、`AiConfigDelegate`、`AiLayoutDelegate`、`AssetHashRevalidator`（`revalidate` `:48-59`、`revalidateAssetHashesLocked` `:61-177`、`migrateAssetHashes` `:183-189`、`measureAssetDimensions` `:194-206`、`persistPageQuietly` `:211-225`、`MAX_REVALIDATE_ITEMS` `:228`）、`AssetLibraryDelegate`（`assetHashRevalidator` `:71`、`revalidateAssetHashes` 门面 `:331`、加载触发点 `:84`、刷新触发点 `:544`）、`BitmapFontDelegate`、`BlockPropertyConverter`、`CanvasEditorDelegate`、`ChatSessionDelegate`、`GameExportDelegate`、`PageManagerDelegate`、`SliceImportDelegate`、`ViewportDelegate`
- **`component/`（43 个）**：
  - 布局骨架：`UIStudioTopBarBreadcrumb`、`UIStudioTopBarItems`、`UIStudioToolStripeBar`、`UIStudioSidePanelContainer`、`UIStudioToolPanelHeader`、`UIStudioToolDragOverlay`、`UIStudioLeftSidebar`、`UIStudioPageTabBar`、`UIStudioCanvasArea`、`UIStudioCanvasToolbar`、`UIStudioRightSidebar`、`UIStudioRightSidebarHeader`、`UIStudioNotificationsPanel`、`UIStudioDialogHost`、`UIStudioDataIntegrityBanner`
  - 视图与图层树：`UIStudioViewsPanel`、`UIStudioViewFolderRow`、`UIStudioViewRowItem`、`UIStudioViewsNewMenu`、`UIStudioViewsBatchBar`、`UIStudioViewsBatchMoveDialog`、`UIStudioViewsPanelDialogs`、`UIStudioPageDragGhostBadge`、`ViewTreeNode`、`UIStudioHierarchyPanel`、`UIStudioHierarchyItem`
  - 素材与切片：`UIStudioAssetPanel`、`UIStudioAssetTreeLeafItem`、`UIStudioAssetBatchBar`、`UIStudioDragGhostBadge`、`AssetImportDraftDialog`、`AssetSlicingItemCard`、`AssetSlicingProgressOverlay`
  - 画布图元、检查器与对话：`UIStudioBlockActions`、`UIStudioBlockItem`（按需 `graphicsLayer`、`isInteractive` 作用域交互隔离、支持内层视觉 `BlendMode` 与透明层隔离）、`UIStudioBlockSelectionOverlay`（`T` 键激活 8 手柄）、`RenderableBlockInfo`、`UIStudioPropertyPanel`、`UIStudioMainViewInspector`、`UIStudioPreviewPanel`、`UIStudioChildPreviewThumbnail`、`UIStudioEmbeddedChatPanel`、`ChatImageActionRow`、`UIStudioSearchField`
- **`component/property/`（24 个）**：`UIStudioSpecificProperties`、`CommonPropertiesSection`、`ColorFilterMenu`、`ColorFilterSliderRow`、`ListDataEditorDialog` + `Button`/`ComboBox`/`Component`/`Flexbox`/`Graph`/`Group`/`Image`/`Input`/`Label`/`List`/`Loader`/`MovieClip`/`ProgressBar`/`ScrollBar`/`ShaderGraph`/`Slider`/`Spine`/`Text`/`Tree` 共 19 个属性分区表单
- **`dialog/`（23 个）**：`ApplyLayoutConfirmDialog`、`BitmapFontManagerDialog`、`ExportWarningConfirmDialog`、`GameProjectActivationDialog`、`ImportAssetSheetDialog`、`NestingRepairConfirmDialog`、`NewFolderDialog`、`NewViewDialog`、`ReplaceBlockDialog`、`SaveChatImageToAssetDialog`、`TextureSetManagerDialog`、`UIStudioAiAssetGalleryDialog`、`UIStudioHistoryDialog`、`UIStudioImageEditorDialog`、`UIStudioRenameDialog` + `component/{ActivationLogConsole, ActivationProjectSection, AtlasExportConfigSection, BitmapFontGlyphRow, BitmapFontPreviewRow, ExportFormatCard, MainPageConfigSection, PreviewParamsConfigSection}`
- **`model/`（34 个）**：`AgentPreference`、`AiGeneratedAssetEntry`、`AssetAtlasExportMode`、`AssetHashRemapper`（`replaceAssetHashRecursive` `:11-23`）、`AssetHashRevalidateResult`、`BuiltInTemplateResourceLoader`、`BuiltInViewPackageType`、`BuiltInViewTemplates`、`ImportConflictFile`、`ImportConflictState`、`ImportConflictStrategy`、`NestingRepairPlan`、`PendingAiTurnSnapshot`、`PendingExportAction`、`PendingExportWarningConfirm`、`ReplaceBlockTab`、`StudioBlendMode`、`ToolWindowDragState`、`ToolWindowDropTarget`、`ToolWindowLayoutState`、`ToolWindowSide`、`ToolWindowSlot`、`TurnCheckpoint`、`TypeSwitchCacheKey`、`TypeSwitchSnapshot`、`UIAssetTreeNode`、`UIStudioAssetModels`（含 `compareNaturalAssetName` / `buildVisibleTreeNodes`）、`UIStudioDataError`、`UIStudioDataErrorType`、`UIStudioFocusArea`、`UIStudioImageEditTarget`、`UIStudioRightTab`、`UIStudioToolWindow`、`UIStudioToolWindowExt`
- **`utils/`（2 个）**：`StudioDataDiagnostics.kt`、`StudioNestingRepairService.kt`
- **`verify/`（11 个）**：`AssetSliceVerifyDialog`、`AssetSliceVerifyTopBar`、`AssetSliceCanvas`、`AssetSliceListPanel`、`AssetSlicePropertyPanel`、`AssetSliceSidebar`、`AssetSliceVerifyModels`、`component/{MattingTaskProgressCard, MattingTaskStepRow}`、`model/{MattingStepItem, MattingStepStatus}`

---

## 七、 资源、内置模板与功能文档索引

- **`shared/src/commonMain/composeResources/`**：
  - `values/strings.xml`（英文）、`values-zh/strings.xml`（中文）、`drawable/{app_icon.png, compose-multiplatform.xml}`
  - `files/`：
    - `default_ai_models.json`：AI 模型目录与角色默认映射出厂底包
    - `default_tool_gates.json`：外置模型-工具门禁默认规则底包（支持 `~/.uiforge/models/tool_gates.json` 覆盖）
    - `HELP.md`：应用内帮助文档
    - `prompts/`（9 个）：`ui_studio_agent_prompt.md`、`matting_presets.json`、`gemini_image_gen.txt`、`ai_optimize_prompt.txt`、`optimize_instruction_{zh,en}.txt`、`normalize_asset_sheet.txt`、`normalize_asset_sheet_user.txt`、`detect_asset_sheet_coords.txt`
    - `scripts/remove_bg.py`：RemBG 本地智能去背脚本
    - `skills/`：`builtin_skills.json`（统一 `{ id, files }` 对象数组清单，共 6 项；旧格式/损坏自动覆盖更新）、`{autonomous_game_pipeline, game_framework_spec(+6 references/), slot_game_ui_spec(+3 references/), transparent_image_generation, reference_ui_reconstruction, typescript_code_spec}/SKILL.md`（支持渐进式披露与外部自定义目录免清单自动发现；UIFactory 与基础装饰器规范以依赖库 `game-lib/docs/UIFactory_AI_UI_Creation_Guide.md` 为唯一权威源）
- **`shared/src/commonMain/resources/`**：
  - `templates/builtin_ui/`：内置 UI 模板（`init/pages/` 4 个、`common/pages/` 48 个、`common/assets/` 66 张图片）
  - `templates/game_scaffold/`：TypeScript 游戏脚手架模板（根配置 4 个、`build/` 13 个、`game/` 19 个模板与定义文件）
- **`docs/`**：`README.md`（总入口）、`00_architecture_overview.md`、`01_project_lobby_and_management.md`、`02_external_sandbox_preview.md`、`03_ui_studio_workbench_and_layout.md`、`04_sprite_sheet_import_and_matting.md`、`05_asset_library_and_disk_sync.md`、`06_ai_multimodal_and_agent_chat.md`、`07_game_project_pipeline_and_export.md`、`08_design_system_and_ui_components.md`、`09_mcp_debugging_and_hot_reload.md`，以及 `components/`（5 册按业务拆分组件速查库：`01_buttons_and_menus.md` ~ `05_markdown_and_ai_chat.md`）与 `rules/`（工程规范：`ui-design-contract.md`、`architecture-invariants.md`、`build-release-notes.md`、`bitmap-font-spec.md`）
