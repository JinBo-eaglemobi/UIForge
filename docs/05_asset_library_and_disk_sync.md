# 素材资产管理与磁盘物理双向同步系统功能说明书

> **模块归属**：`UIAssetLibrary`（素材库与资产管理中枢）  
> **文档定位**：树形素材目录、基于 Hash 的不可变资产主键契约、物理磁盘双向同步与孤儿切片冷启自愈  
> **快速跳转**：[返回总览目录](README.md) · [上一章：04 切片图集导入与透明图智能去背校对系统](04_sprite_sheet_import_and_matting.md) · [下一章：06 AI多模态生成与智能体对话系统](06_ai_multimodal_and_agent_chat.md)

---

## 一、 模块核心定位

在现代化游戏排版与工业级资产管线中，素材管理绝不能停留在轻量级内存字典。**素材资产管理系统**（UIAssetLibrary）为 UI Studio 提供了企业级的多级树形目录组织、基于内容密码学 Hash 的不可变资源唯一标识体系、与本地磁盘文件系统的实时物理双向映射，以及应对意外断电或外部改动的冷启动自愈扫描机制。

```
┌────────────────────────────────────────────────────────────────────────┐
│                   素材资产管理中枢 (UIAssetLibrary) 拓扑                │
├────────────────────────────────────────────────────────────────────────┤
│ UI Studio 左侧素材面板 (AssetPanel)                                    │
│ ├─ 根目录 (Root)                                                      │
│ │  ├─ 📁 图标文件夹 (Icons)                                            │
│ │  │  ├─ 🖼️ back_btn.png   [Hash: 9a3f2c...] 80x84                     │
│ │  │  └─ 🖼️ menu_btn.png   [Hash: e81b7a...] 80x84                     │
│ │  ├─ 📁 徽标展台 (Badges)                                             │
│ │  │  ├─ 🖼️ win_banner.png [Hash: f4c391...] 388x132                   │
│ │  │  └─ 🖼️ gift_btn.png   [Hash: 7b21d0...] 307x69                    │
│ │  └─ 📁 卡牌序列 (Cards)                                              │
│ │     └─ 🖼️ card_a.png     [Hash: 3d8e52...] 105x109                   │
│ ├─ [新建文件夹] [导入切片图集] [磁盘定位]                              │
├────────────────────────────────────────────────────────────────────────┤
│ 底层双向同步: 内存状态树 ◄──────── 双向同步 ────────► 本地磁盘物理目录 │
│ (~/.uiforge/templates/{projectName}/assets/...)                  │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 二、 核心功能清单

### 1. 素材资源唯一标识统归为 Hash 闭环体系
- **彻底废除易冲突的数字/随机 ID**：
  - 系统彻底废除了旧架构中不可靠的自增数字或随机字符串 ID 字段；
  - **全链路收敛为 Hash 唯一主键**：每一个素材切片（`UIAssetItem`）以其文件二进制内容的 SHA-256 Hash 值（如 `9a3f2c...`）作为唯一且不可变的主键；
  - **根本优势与强去重铁律 (Content Deduplication Invariants)**：
    1. **天然去重与复用**：导入或图集切片时，若遇到相同内容（相同 Hash）的图片，系统自动识别并复用已有资产项，清理冗余物理文件，并在界面提示复用跳过数量，绝不冗余占用存储空间；
    2. **切片批内去重防重名**：在图集切片批量入库阶段，自动对批内重复图形去重并复用首个切片资产，彻底杜绝单批次内生成多个同 Hash 素材条目；
    3. **素材库加载双通道自愈清洗**：素材库加载（`healAssetLibrary`）时，若检测到历史脏数据中存在相同 Hash 的重复资产项，自动执行清洗去重并立即刷盘持久化，保证内存与磁盘账本中每个 Hash 100% 唯一；
    4. **重命名免疫**：用户在界面任意修改切片显示名称（DisplayName）或将其移动到新文件夹，绑定的画布图元绝对不会丢失引用；
    5. **全链路统一驱动**：UIStudioState、UIStudioPreviewPanel、AssetLibraryDelegate 与 SliceImportDelegate 彻底统归由 `assetHash` 驱动。

### 2. 多级树形文件夹组织与交互 (Folder Hierarchy)
- **自由创建与层级归纳**：
  - 支持在素材库中无限层级新建、重命名与删除文件夹（`UIAssetFolder`）；
  - 支持拖拽切片在不同文件夹之间自由转移归类；
- **目录树人机工程学视觉规范 (Tree Hierarchy Visual Specification)**：
  - **文件夹状态前缀图标**：统一采用标准 `20.dp`（`Icons.Default.Folder` / `FolderOpen`，Primary 主色高亮），杜绝过小导致的单薄感与辨识度不足，并与叶子节点 `24.dp` 微缩图容器形成协调的视觉韵律；
  - **展开/折叠箭头指示**：采用标准 `18.dp`（`Icons.Default.KeyboardArrowDown` / `KeyboardArrowRight`），提供清晰的手势指引；
  - **图标文字间距**：文件夹图标与标题文字之间固定保留 `8.dp` 呼吸边距；
  - **行内快捷操作按钮**：目录行末尾更多操作菜单统一接入 `AppIconButton(tier = AppIconButtonTier.MICRO)`，消除散落硬编码尺寸；
- **快速检索与统计过滤**：
  - 内置素材搜索栏，支持按切片名称实时模糊匹配与高亮；
  - 每个文件夹动态显示其包含的递归切片总数徽章（`getItemsInFolderRecursive`，含所有子孙文件夹内的切片）与占用空间摘要；
  - **多级树形 DFS 递归展平与自然排序（`buildVisibleTreeNodes` / `compareNaturalAssetName`）**：无论是「视图」面板内的「资源」分区（`UIStudioViewsPanel`）还是独立「素材库」面板（`UIStudioAssetPanel`），均统一通过 `UIAssetLibrary.buildVisibleTreeNodes(expandedFolderIds)` 进行深度优先树形展平与防环孤儿降级，按层级缩进渲染子文件夹与切片，并按数字自然序（如 `btn_2` 排在 `btn_10` 之前，与操作系统的文件管理器排序一致）排列文件夹与文件；
  - **文件夹折叠状态工程级持久化**：素材库文件夹的展开/折叠状态（`expandedAssetFolderIds`）随工作台布局配置文件 `templates/{projectId}/workspace_layout.json` 同步持久化保存；切换折叠、一键全展/全折、聚焦定位及切片入库自动建目录时即时刷盘，重新打开工程时自动恢复上次的目录展开拓扑；
  - **本地点击防跳动锁机制**：用户在左侧素材树中直接点选素材切片时，系统通过 `skipNextScrollToSelected` 强制拦截视口自动滚动逻辑；仅当外部动作（如画布图元联动选择）且目标项在当前视口之外不可见时才平滑聚焦，彻底消除用户点击素材时列表强制将其滚到最顶部的严重视野跳跃缺陷；
  - **AI 对话上下文全层级透出与深度递归引用**：
    - 在项目级 AI 智能体对话输入框中键入 `@` 时，系统自动探测并枚举素材库中的全部树形文件夹（包括深度嵌套子目录）；
    - 文件夹候选项动态计算展示该目录及其全部子孙目录内的切片总数（`getItemsInFolderRecursive`）与层级展示路径（`getFolderDisplayPath`）；
    - 选中挂载后，大模型排版上下文自动获得该文件夹及其所有深度子目录的结构化精炼切片清单，严格以资产唯一 Hash 驱动（`- [hash: xxx] 文件名 [宽x高] | 角色: xxx`），彻底剔除冗余无用的磁盘物理路径；大模型在排版时统一使用 `assetHash` 唯一主键装配材质，支持一键点击弹窗预览完整 Markdown 素材表格（核心呈现资产唯一 Hash）。

### 3. 磁盘物理目录双向实时映射与公用服务单一事实源 (`StudioAssetManagerService`)
- **存储路径标准规范**：
  - 物理切片实际存储于：`~/.uiforge/templates/{projectName}/assets/image/...`；
  - 树形结构与元数据存储于：`templates/{projectName}/asset_library.json`；
- **界面手动操作与 AI/MCP 工具 100% 单一事实源合一 (`StudioAssetManagerService`)**：
  - 全项目素材库的文件夹创建（`createFolder`）、文件夹重命名（`renameFolder`）、文件夹级联删除（`deleteFolder`）、素材重命名（`renameAsset`）、素材跨目录移动（`moveAssets`）、素材删除（`deleteAssets`）以及图片入库（`saveImageToLibrary`）统一收口至无 UI 耦合的公用服务 `StudioAssetManagerService`；
  - 界面手动操作（`AssetLibraryDelegate`）与外部/AI 工具（`ManageAssetLibraryTool`、`SaveImageToAssetLibraryTool`、`ListAssetsTool`、`GetAssetsTool`）100% 委托调用同一套公用函数，通过多环境参数（`syncActiveWorkspace`、`showToast`、`conflictPolicy`）自适应不同调用上下文，彻底杜绝工具端二次手搓代码引发的逻辑分裂；
- **所见即物理存在**：
  - 在素材库中新建多级文件夹时，按完整层级路径 `getFolderDisplayPath` 在本地磁盘物理同步创建对应的真实文件目录；
  - 重命名文件夹时，自动将磁盘物理目录迁移至新路径并批量更新该文件夹及所有子孙文件夹下全部素材的 `relativePath`；
  - 重命名或移动切片时，底层立即执行实际物理文件的重命名与跨多级目录移动；
  - 绝不在内存中搞“虚拟文件夹”，从根源上保障与外部 Git 协同或资源打包器的数据绝对一致。

### 4. 冷启动双通道自愈扫描引擎 (healAssetLibrary)
为防止用户在外部资源管理器中直接拷贝、重命名或误删文件导致的数据脱节，系统在工程加载与工作台初始化时强制运行双通道自愈：

```
                    UI Studio 工作台加载工程
                                │
               启动双通道自愈扫描 (healAssetLibrary)
                                │
        ┌───────────────────────┴───────────────────────┐
        ▼                                               ▼
【通道一：孤儿切片物理自动收录】                【通道二：死链切片自动剔除】
扫描 assets/ 物理磁盘所有图片                检查 asset_library.json 登记项
比对 JSON 记录，发现未登记文件                比对物理文件，发现磁盘已不存在
计算 SHA-256 Hash 并提取尺寸                 自动从素材树与索引中安全注销
自动补齐加入对应文件夹根节点                  防止画布呈现破图或调用崩溃
```

**哈希一致性重校验 (`AssetHashRevalidator.revalidate`)**：`healAssetLibrary` 只对账「文件是否存在 / 是否已登记」，对已登记路径不重算内容哈希，因此外部工具改写素材文件内容后，账本 Hash 会与磁盘内容脱节、页面引用随之悬挂。`AssetHashRevalidator.revalidate(reason)`（`ui/uistudio/delegate/AssetHashRevalidator.kt`）作为其补位引擎，遵循「纠偏而非删除」原则（不弹确认框与 Toast）；`AssetLibraryDelegate.revalidateAssetHashes(reason)` 仅保留一行门面转调，宿主的状态读写桥接与账本落盘动作（`saveAssetLibrary()`）经构造器注入：
- **触发点**：① 素材库加载完成后（`loadAssetLibrary` → `loadAssetLibraryFromDisk` 之后后台执行一次，`reason = "load"`）；② `refreshAssetLibrary` 物理刷新完成后（`reason = "refresh"`）；③ AI `execute_script` 执行完成后（`AiAgentToolFeedback.withScriptIntegrityCheck`，`reason = "execute_script"`，`repaired > 0` 时向工具结果追加「[系统警告]」文本回传模型）。
- **对账流程**：`revalidateMutex` 串行化（同一时刻仅一轮，重入调用排队等待）；遍历账本每项并以 `calculateShortFileHash` 重算物理文件哈希，单轮上限 3000 项（`MAX_REVALIDATE_ITEMS`，超出部分仅告警不处理）；失配项改写为新 Hash、重读物理宽高并刷新 `updatedAt`；新 Hash 与账本其他素材冲突（内容重复）或物理文件缺失的项跳过并记日志；完成后 `saveAssetLibrary()` 原子刷盘账本，返回 `AssetHashRevalidateResult`（`checked` / `repaired` / `remapped`（旧 → 新映射）/ `skipped`）。
- **页面引用迁移与磁盘回写**：对全部 `studioPages` 以 `AssetHashRemapper.replaceAssetHashRecursive`（`ui/uistudio/model/AssetHashRemapper.kt`，与图片编辑「覆写原图」`applyEditedImage` 共用同一递归替换实现）迁移图元的 `assetHash` 引用（按映射顺序逐条应用，兼容「某项新哈希恰为另一项旧哈希」的链式接管）：已加载且无未保存编辑的页面迁移内存后直接回写磁盘（回写失败则标脏，交由常规保存落盘）；已有未保存编辑的脏页只迁移内存并保留脏标记，同时把磁盘基线一并迁移（放弃编辑后重载亦不悬挂）；已卸载（`unloadedPageIds`）的页面只在磁盘副本上迁移并回写，内存保持卸载态；期间工程被切换或卸载则放弃本轮纠偏。
- **与 `healAssetLibrary` 的分工**：`healAssetLibrary` 负责「收录孤儿文件 / 剔除死链项 / 清洗重复 Hash」，作用于条目的增删；`AssetHashRevalidator.revalidate` 负责「已登记条目的内容哈希对账与页面引用迁移」，作用于条目主键的纠正，二者互补且互不替代。

### 5. 破坏性操作二次确认即时物理落盘与级联删除 (executeConfirmedAction)
- **通用调度管道架构**：
  - 针对任何需要用户二次确认的破坏性或严肃变更操作，系统统一接入通用调度器 `executeConfirmedAction`；
  - **人机工程学心理契约**：二次确认一旦获批，立即执行【内存状态更新】与【后台物理磁盘 IO】，并在操作完成后**自动即时将账本持久化刷盘（如 `asset_library.json`）**，绝对杜绝等待用户在顶部导航栏手动寻找保存按钮才落盘的严重体验缺陷；
- **文件夹彻底级联物理删除 (Cascade Delete)**：
  - 用户在素材库删除文件夹时，弹出二次确认弹窗明确告知：“是否确认彻底删除文件夹「xxx」及其包含的全部素材切片？该操作将从磁盘永久物理删除，不可撤销”；
  - **确认后物理连根拔起**：
    1. 内存中级联移除目标文件夹及其所有子孙文件夹、以及归属于这些文件夹的全部素材条目；
    2. 物理磁盘上调用 `TemplateFile(folderRelPath).delete(recursive = true)` 彻底递归删除整个文件夹目录及内部所有图片切片；
    3. 立即将最新的 `asset_library.json` 原子刷盘落盘；
  - **彻底终结死而复生缺陷**：因磁盘目录与切片已物理不复存在，冷启动自愈扫描（`healAssetLibrary`）绝不会再次探测到残留目录并错误重建，彻底杜绝文件夹“删除后重新打开又复活”的严重退化；
- **切片物理删除二次确认**：
  - 点击删除素材切片时，弹出破坏性警示对话框（`AppConfirmDialog`）；
  - 经用户显式确认后，通过 `executeConfirmedAction` 同步抹除磁盘物理切片文件并即时更新落盘元数据记录。
- **素材资源 PC 端常规批量选中与批量彻底删除 (Batch Asset Selection & Deletion)**：
  - **PC 端标准修饰键多选交互规范**：
    1. **普通单击**：单选目标素材切片，并自动清空先前的其他已选项，保持光标焦点集中；
    2. **Ctrl / Cmd + 单击**：反转当前素材切片的多选态（已选则剔除，未选则追加），支持灵活点选多项；
    3. **Shift + 单击**：以最近一次点击的素材为基准锚点，在当前列表所有可见素材序列（`visibleAssetHashes`）中计算区间并执行连续范围多选；
  - **动态微型批量操作栏 (UIStudioAssetBatchBar)**：
    - 当 `selectedAssetHashes.size > 1` 时，素材库面板 Header 与素材列表之间自动平滑浮现批量操作控制卡片；
    - 呈现清晰的已选数量徽章（如「已选 6 项」），并提供快捷「全选」与「取消」胶囊；
    - 提供警示级「批量删除」操作按钮；
  - **Windows 物理键盘 Delete 键极速删除**：
    - 素材库面板接入 `FocusRequester` 与 `Modifier.focusable().onKeyEvent`，在选中素材时自动保持焦点捕获；
    - 严格仅监听物理按键 `Key.Delete`（KeyUp 触发，不响应退格键），在选中素材时一键调起批量删除二次确认弹窗；
  - **右键多选专属上下文菜单与批量操作**：
    - 鼠标右键交互智能分流：若在未选中的素材项上右键，自动重置单选焦点至该项并弹出单项常规菜单；若在已多选的素材项上右键，自动保留多选集合并展开专属「多选上下文菜单」；
    - 多选上下文菜单包含：醒目的「已选择 N 项素材」标题指示头、警示级「批量彻底删除 (Delete)」、批量移动至文件夹...、全选所有素材与取消多选；
    - **批量跨文件夹移动 (moveAssetsToFolder)**：支持在弹窗中选择目标文件夹，将多选的素材切片批量迁移至新目录，自动维护本地磁盘物理文件移动与 `asset_library.json` 目录结构同步；
  - **破坏性批量删除二次确认与即时原子刷盘**：
    - 触发批量删除时，强制弹出带有明确数量警示的二次确认弹窗（`AppConfirmDialog`）；
    - 用户确认授权后，系统通过 `AssetLibraryDelegate.deleteAssets` 遍历清除所有目标素材对应的本地磁盘物理切片文件，并在内存资产树中同步剔除，随后即时完成 `asset_library.json` 的原子刷盘持久化，杜绝磁盘孤儿文件与死而复生。

### 6. AI 专属素材资源查询工具集 (ListAssetsTool & GetAssetsTool)
- **素材清单全景检索 (List Assets)**：
  - 工具名称：`list_assets`
  - 核心入参：`projectName: String?`（可选，工程名称）；`query: String?`（可选，按文件名模糊搜索）；`category: String?`（可选，按素材分类过滤）；`folder: String?`（可选，按文件夹名或相对路径过滤；大小写不敏感、首尾斜杠忽略，支持「全路径精确 / 父目录前缀 / 末段文件夹名」三种匹配）
  - 核心产出：返回当前工程素材库中所有素材清单（含 `fileName`、`hash`、物理分辨率 `width` x `height`、所属 `category` 与 `folder`），供大模型快速掌握当前库中全部可用素材清单并获取 Hash。
  - **`folder` 容错匹配**：`ListAssetsTool` 先去除 `folder` 首尾的 `/` 与 `\` 并统一小写，再与素材所属文件夹展示路径（`getFolderDisplayPath`）的小写形式比对，命中任一条件即匹配：① 全路径精确相等；② 以 `"<folder>/"` 为前缀（如 `god_cup` 命中 `god_cup/ui`）；③ 以 `"/<folder>"` 结尾（如 `buttons` 命中 `ui/buttons`）。
  - **核心暴露保证**：`ListAssetsTool` 注册于 AI 核心暴露集（`ToolExposurePolicy.CORE_TOOL_NAMES`），作为默认随请求直接下发的开箱工具。
- **批量哈希定位能力 (Batch Asset Extraction)**：
  - 工具名称：`get_assets`
  - 核心入参：`assetHashes: Array<String>`（必填，素材唯一不可变 Hash 列表）；`includeImageData: Boolean = false`（可选，是否以视觉内容回传图片缩略图）；`projectName: String?`（可选）
  - 核心产出：
    1. **全套规格参数**：文件名、物理宽高、推断语义角色（`inferAssetRole`）、所属文件夹与展示路径；
    2. **工程图元反查 (usedInBlocks)**：自动反查并统计当前工程各视图画布中哪些图元已引用了该素材；
    3. **多模态图像本体 (可选视觉回传)**：当设置 `includeImageData = true` 时，自动读取物理图片并以 `ToolContent.Image` 附带回传（经 `AiToolExecutionDispatcher.attachModelImagePreviews` 统一缩略后作为视觉内容送达模型），让大模型能直接从视觉上审阅材质与排版契合度；
    4. **附图契约 (`includeImageData = true`)**：
       - **文本永不含 Base64**：响应文本 JSON 彻底删除 `imageData` 字段，Base64 绝不进入文本；
       - **`imageIndex`**：每个命中项携带 `imageIndex`（从 0 开始的整数，对应该次结果所附图片的顺序；未能附图时为 `null`）；
       - **`imageOmitted: true`**：超出单次附图配额的项仅返回元数据并标记该字段；
       - **顶层字段**：`attachedImageCount`（实际附图数量）与 `imageNote`（固定为 `"Images are attached as visual content; base64 data is never returned in text."`）；
       - **8 张上限**：单次调用最多附带 `MAX_INLINE_IMAGES = 8` 张图片，命中项按 `assetHashes` 的请求顺序优先分配配额；
       - **返回结构**：`ToolResult = Text(JSON) + 多个 Image`，图片经分发器缩略（长边 ≤768）后进入视觉回传管线（详见 06 册 §四 规则 24）；
- **双通道一致性保障**：
  - `ListAssetsTool` 与 `GetAssetsTool` 均注册于 AI 核心暴露集（`ToolExposurePolicy.CORE_TOOL_NAMES`）；
  - 同时在通用素材管理工具 `ManageAssetLibraryTool` 中扩充 `action = "get_assets"`，实现 MCP 客户端与大模型对话双通道无缝调用。

### 7. Base64 图片受控落盘素材库与双重限制防御体系 (SaveImageToAssetLibraryTool)
- **工具名称**：`save_image_to_asset_library`
- **定位与职责**：
  专职且仅负责将内存或会话中的图片 Base64 数据持久化写入项目素材库（`templates/{projectName}/assets/image/{folder}/{fileName}.{ext}`），并自动登记资产账本（`asset_library.json`）。工具彻底剥离图元装配与画布修改旁路，杜绝静默篡改画布。
- **核心入参**：
  - `base64Data: String`（必填，待落盘图片的 Base64 数据编码，支持纯 Base64 或 `data:image/...;base64,` 前缀）；
  - `fileName: String`（必填，AI 根据图的作用自动语义化命名的文件名，无需后缀，如 `bg_beach_soccer`）；
  - `folder: String?`（可选，素材库内部子目录，如 `backgrounds`、`icons`，留空默认存入 `assets/image/` 根目录）；
  - `isTransparent: Boolean = false`（可选，是否要求透明去背，默认为 false 存为 JPG；若为 true 自动触发本地离线 Python rembg 剔除背景并存为透明 PNG）；
  - `projectName: String?`（可选，目标工程名称，省略时自动获取当前活跃工作区工程）。
- **双重限制防御体系 (Double-Layer Defense)**：
  1. **规范层（Prompt 认知引导）**：AI 严禁擅自静默将临时图片落盘。落盘前必须调用 `ask_user_question` 向用户明确汇报拟定的文件名、子目录及格式并征得同意；
  2. **工具层（刚性代码拦截与全景方案锚定）**：
     - 本工具成功后，返回不可变的 `assetHash`，并在返回值中注入严格的操作红线提示；
     - `patch_view_elements` 底层刚性校验所传入的 `assetHash` 必须在当前素材库中真实存在，彻底杜绝虚构假 Hash 或未落盘即装配；
     - AI 在装配到界面前，必须基于图元树分析并向用户输出包含【装配模式(替换/新建)、所属父容器、Z-Order层深、坐标尺寸、组件语义】的 5 维全景方案卡片，获得用户二次明确授权后方可执行装配。
- **纯文件名独立词元解析 (Token-Based Parsing)**：
  - 彻底剥离素材相对路径（如 `templates/.../assets/...`），仅分析纯文件名（剥离后缀），杜绝系统父目录带来的单字母或关键字污染；
  - 采用标准分隔符（`_`、`-`、空格）切分独立词元，严禁跨词元任意匹配无边界字母；
- **工业级命名契约矩阵**：
  1. `SPIN_BUTTON` (核心旋转按键)：明确含 `spin` 且包含 `btn`/`button`/`main`/`auto`，且排除 `symbol`/`free_spin`；
  2. `BUTTON` (交互按键)：前缀 `btn_`/`button_` 或后缀 `_btn`/`_button`，或独立控制词元 `close`/`back`/`menu`/`play` 等；
  3. `BACKGROUND` (全景/局部底图)：前缀 `bg_`/`background_` 或后缀 `_bg`/`_background`；
  4. `HUD_FRAME` (边框/数值底栏)：前缀 `hud_`/`panel_`/`bar_`/`frame_` 或后缀 `_hud`/`_panel`/`_bar`/`_frame`；
  5. `TITLE_LOGO` (标题/Logo微标)：前缀 `logo_`/`title_`/`header_` 或后缀 `_logo`/`_title`；
  6. `REEL_SYMBOL` (游戏元素/滚轴符号)：带 `sym_`/`symbol_`/`card_` 前缀，或为标准扑克牌符号词元（如 `card_a`, `card_10`, `sym_k`）；
  7. `OVERLAY_FX` (光影/特效层)：前缀 `fx_`/`effect_`/`glow_`/`overlay_` 或后缀 `_fx`/`_glow`；
- **未识别切片角色彻底留白铁律 (Unrecognized Fallback)**：
  - 凡命名不规范（如 `D02`, `temp_1`, `123` 等）而无法达到 100% 高置信度推断的切片，**角色一律输出为 `null`（清单标注 `(角色未标识，由AI审阅图片)`，表格显示 `未标识 (待AI视觉审阅)`）**；
  - 坚决杜绝粗暴扣帽子或伪造兜底角色；在大模型系统指令（`spec_to_view.md`）中明确引导智能体：对于未标识角色的切片，必须调用 `get_assets(includeImageData = true)` 直接审阅其以视觉内容回传的缩略图画面视觉材质（响应文本不含 Base64），自主决策其排版定位。

---

## 三、 跨模块联动关系

```
┌─────────────────────────────────┐      拖拽入画布    ┌─────────────────────────────┐
│ 树形素材库 (UIAssetLibrary)     ├──────────────────►│ UI Studio 画布舞台          │
│                                 │      写入新切片    ├─────────────────────────────┤
│                                 │◄─────────────────┤ 图集导入校对弹窗 VerifyDialog│
│                                 │      持久化读写    ├─────────────────────────────┤
│                                 ├──────────────────►│ 本地磁盘 asset_library.json │
│                                 │      安全定位目录  ├─────────────────────────────┤
│                                 ├──────────────────►│ 操作系统文件管理器 (Explorer) │
└─────────────────────────────────┘                   └─────────────────────────────┘
```

1. **与 UI Studio 画布联动**：作为画布图元的数据供给源，提供切片预览并实时响应图元添加，详见[03 UI Studio独立工作台与切片排版系统](03_ui_studio_workbench_and_layout.md)；
2. **与切片导入校对弹窗联动**：接收[04 切片图集导入与透明图智能去背校对系统](04_sprite_sheet_import_and_matting.md)校对、去背完成后的批量入库派发，生成资产条目；
3. **与全局基础设计组件联动**：删除切片时的二次警示弹窗遵循[08 全局设计系统与通用基础组件规范](08_design_system_and_ui_components.md)中的 AppConfirmDialog 规范与破坏性操作安全红线；
4. **与外部文件管理器联动**：支持右键任意素材或文件夹“在资源管理器中安全定位”。

---

## 四、 行业业务规则与安全红线

1. **【绝对 Hash 主键红线】**：严禁在任何新业务逻辑中为素材重新引入易变 ID，必须 100% 遵守以 Hash 作为不可变单一事实源；
2. **【磁盘同步防悬挂】**：任何文件写入必须带有防并发瞬锁保护，物理移动失败时立即回滚内存状态，杜绝内存与磁盘脱节；
3. **【孤儿扫描零遗漏】**：外部手工拖拽拷入的图片，在下一次打开工作台时必须被 100% 自动扫描收录，杜绝资产丢失；
4. **【二次确认即时物理落盘铁律】**：全项目所有带有显式二次确认的破坏性或严肃变更操作，确认后必须通过 `executeConfirmedAction` 立即完成磁盘物理操作与元数据原子刷盘，严禁依赖手动保存，彻底杜绝冷启动状态回退；
5. **【高置信度角色识别与未识别留白铁律】**：严禁在素材角色推断中使用无边界单字母或包含系统路径进行正则模糊匹配；凡无法达到 100% 高置信度的非标命名切片，角色必须保持留白为 `null`，严禁强行分配伪造定位，由 AI 大模型结合多模态图像审阅自主决策排版位置。
6. **【哈希一致性重校验与行为变更声明】**：素材主键以磁盘内容为准——已登记素材被外部改写后，系统在素材库加载、`refreshAssetLibrary` 刷新与 AI `execute_script` 执行完成后自动重算哈希并迁移页面引用（算法位于 `AssetHashRevalidator.revalidate`，`AssetLibraryDelegate.revalidateAssetHashes` 为门面；单轮上限 3000 项，冲突项跳过并记日志，详见 §二.4），该修复属于纠偏而非删除，不触发 `AppConfirmDialog`。随之确立以下行为边界：
   1. **去背景不再保持原哈希**：`removeAssetBackground` 原地覆盖写入透明 PNG 后仅在当次保持账本 Hash 不变（仅刷新 `updatedAt` 与物理宽高以触发 UI 刷新），由于磁盘内容已改变，下一次素材库加载或刷新时 `revalidateAssetHashes` 会将其改为真实 SHA-256 并迁移全部页面引用——「去背景保持原哈希」不再成立；
   2. **回滚可能写回旧哈希**：`TurnCheckpoint` 回滚与撤销栈可能把旧哈希写回页面，由下次加载 / 刷新的重校验自愈；
   3. **UI 状态不重映射**：`selectedAssetHash` 等素材面板选中态不在迁移范围内，哈希纠正后选中可能失效；
   4. **脚本改写工程文件可被检测**：AI `execute_script` 执行后系统校验素材完整性，发现失配即自动修复并向模型回传「[系统警告]」，但这是纠偏兜底而非许可——工程文件（`asset_library.json`、`assets/**`、页面 JSON）只能经 `save_image_to_asset_library` / `import_asset_sheet_pipeline` / `edit_view_layout` / `save_project` 等官方工具写入，`execute_script` 仅限只读分析。

---

> **导航**：[返回总览目录](README.md) · [上一章：04 切片图集导入与透明图智能去背校对系统](04_sprite_sheet_import_and_matting.md) · [下一章：06 AI多模态生成与智能体对话系统](06_ai_multimodal_and_agent_chat.md)

