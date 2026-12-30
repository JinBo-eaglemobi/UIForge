---
id: game_build_and_release
name: 游戏导出、编译自愈与发布上线规范 (Cross-Genre)
description: 跨品类通用游戏工程闭环交付规范。编排既有脚手架初始化/激活衔接、UI 静态导出、增量编译打包、分级运行日志回捞自愈（3次熔断）与上线前发布门禁检查。
triggers:
  - 导出游戏
  - 编译游戏
  - 打包上线
  - 发布上线
  - 构建游戏
  - 编译报错
  - 运行日志
  - 游戏联调
  - game build
  - export game
  - release checklist
---

# 游戏导出、编译自愈与发布上线规范 (Cross-Genre)

## 1. 核心定位与职责边界 (Scope & Responsibilities)

本规范专职于 **UIForge 到外部游戏工程的导出、编译、运行日志自愈排障与发布上线门禁**，形成从“UI 完稿”到“可发布完整游戏链”的最终闭环。

- **职责范围**：工程激活状态核验、触发 UI 静态导出、执行增量编译/打包、分级日志回捞与报错自愈、上线前检查清单。
- **架构协同原则**：**底层初始化、导出与编译服务维持独立职责**——`GameScaffoldService` 负责脚手架激活与构建，`GameUiExportService` 负责纯静态 UI 导出与 `export_manifest.json` 生成；本规范仅通过标准工具层统一编排，不耦合或篡改导出服务逻辑。

---

## 2. 工具链与确定性契约 (Contract & Invariants)

通过 `discover_tools` 按需激活以下游戏工程专用工具：
1. **`list_game_project_files`**：扫描目标游戏工程目录树与关键配置（`forge-game.json`、`package.json`、`src/`、`export_manifest.json`）。
2. **`read_game_project_file`**：按路径与行号切片读取源码/配置（严格限制在游戏工程目录内）。
3. **`write_game_project_file`**：以 `edit`（局部精确替换）或 `write`（新建/整文件写入）更新游戏工程源码。
4. **`export_ui_to_game_project`**：调用现有 `GameUiExportService` 将当前 UI Studio 工程导出为纯静态 UI 资源与清单（不会篡改业务源码）。
5. **`build_game_project`**：调用现有 `GameScaffoldService.compileGameSourceIfNeeded`（支持 `force`）执行依赖检查与编译打包，并返回结构化摘要与尾部日志。
6. **`get_game_runtime_logs`**：按 `level`（`ALL`/`INFO`/`WARN`/`ERROR`）、`source`（`ALL`/`BUILD`/`PREVIEW`/`SYSTEM`）、`keyword`、`limit` 回捞构建与预览控制台日志。

### 3 次自愈熔断铁律
- 执行“定位报错 → `write_game_project_file` 修复 → `build_game_project` 验证 → `get_game_runtime_logs` 复核”循环时，**同一阻塞问题最多重试 3 轮**；
- 超过 3 轮仍未收敛时立即停止改码，汇总 3 轮改动、根因分析与 2–3 个备选方案交由用户裁决。

---

## 3. 标准交付与发布流水线 (Lifecycle & Workflow Pipeline)

1. **Phase 1 — 工程状态核验与首次激活衔接**：
   - 调用 `list_game_project_files` 检查目标目录是否存在 `forge-game.json` 与 `build/` 入口产物。
   - 若工程尚未绑定或尚未激活（`isGameProjectActivated == false`），先提示用户通过工作台既有初始化/绑定流程完成首次激活（绝不绕过 `GameScaffoldService` 私造脚手架）。
2. **Phase 2 — UI 静态资源导出**：
   - 先确保 UI Studio 当前改动已 `save_project` 且 `diagnose_view_data` 健康；
   - 调用 `export_ui_to_game_project` 导出最新布局、图集与 `export_manifest.json`。
3. **Phase 3 — 增量编译与日志自愈**：
   - 调用 `build_game_project` 执行编译打包；
   - 若失败或存在错误，调用 `get_game_runtime_logs(level = "ERROR", source = "BUILD")` 读取精确报错行号，结合 `read_game_project_file` 与 `write_game_project_file(mode = "edit")` 修复后重试（≤ 3 轮）。
4. **Phase 4 — 运行预览日志复核**：
   - 在嵌入式 Web 预览运行关键流程后，调用 `get_game_runtime_logs(level = "ERROR", source = "PREVIEW")` 确认零运行时未捕获异常、零资源 404 与零节点绑定空指针。
5. **Phase 5 — 发布上线门禁清单（Release Gate）**：
   - [ ] UI 导出最新且 `diagnose_view_data` 无孤儿节点/悬空引用；
   - [ ] `build_game_project` 零编译错误；
   - [ ] `get_game_runtime_logs` 无阻塞级 `ERROR`；
   - [ ] 正式环境配置已关闭 Mock 开关与调试后门；
   - [ ] 源码与配置中无明文密钥、私钥或个人路径；
   - [ ] 核心业务路径（初始化 → 主操作 → 结算 → 异常恢复 → 重置）已验证通过。

---

## 4. 架构物理红线 (Physical Invariants)

- 严禁修改 `~/.uiforge/` 私有内部目录、`node_modules/` 或 `.git/` 内容。
- 禁止通过 `write_game_project_file` 直接修改编译产物（`build/`、`dist/`、`out/`、`*.min.js`、`*.min.css`、`*.js.map`、`*.css.map`）及依赖库/依赖清单（`libs/`、`vendor/`、`bower_components/`、`*.d.ts`、`package.json`、`package-lock.json`、`pnpm-lock.yaml`、`yarn.lock`）；仅允许只读查询，编译产物须修改源码后调用 `export_ui_to_game_project` 或 `build_game_project` 重新生成。
- 涉及覆盖用户已有未提交源码、切换正式服生产配置或执行发布上传前，必须获得用户显式确认。
