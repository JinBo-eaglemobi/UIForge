---
id: game_network_and_data
name: 游戏通信协议与 Mock 数据层规范 (Cross-Genre)
description: 跨品类通用（Slot、棋牌、RPG、休闲、活动弹窗等）的网络通信层、数据契约、错误码处理、断线重连与本地 Mock 联调适配器标准规范。
triggers:
  - 通信协议
  - 通信数据
  - 网络层
  - 接口对接
  - 协议联调
  - Mock数据
  - 模拟数据
  - 后端接口
  - WebSocket
  - API对接
  - game network
  - mock adapter
---

# 游戏通信协议与 Mock 数据层规范 (Cross-Genre)

## 1. 核心定位与职责边界 (Scope & Responsibilities)

本规范专职于 **跨品类游戏客户端通信层、数据模型契约、异常容错与本地 Mock 联调闭环** 的设计与实现。

- **职责范围**：定义通用的 `Transport / Codec / Endpoint / SessionState / MockAdapter` 五件套抽象、请求/响应强类型 Schema、鉴权/会话、超时重试、断线重连与错误码统一映射。
- **职责外边界**：不负责 UI 节点绑定细节（由 `game_interaction_binding` 承载），也不替代真实服务端安全校验（客户端始终视为不可信展示端）。

---

## 2. 通用五件套架构契约 (Contract & Invariants)

1. **Transport（传输层）**：
   - 统一封装 HTTP/HTTPS 与 WebSocket 发送接口，内置请求超时、请求取消与心跳保活；
   - 禁止在 UI 视图类内直接散落 `fetch` / `XMLHttpRequest` / 裸 `WebSocket` 调用。
2. **Codec（编解码与校验层）**：
   - 遵循 `typescript_code_spec` 强类型与零 `any` 逃逸规范，所有请求与响应均定义强类型接口/DTO（TypeScript `interface` / `type`），在边界处完成字段缺失校验与数值兜底；
   - 显式区分协议版本号与服务端时间戳，避免客户端本地时间漂移导致倒计时错误。
3. **Endpoint（端点与环境配置层）**：
   - 接口地址、协议前缀与开关集中配置于单一环境配置模块（区分 `dev` / `staging` / `prod`）；
   - **严禁**在源码中硬编码正式服私钥、管理员 Token 或未脱敏凭据。
4. **SessionState（会话与状态同步层）**：
   - 统一维护玩家会话态（`token`、`playerId`、货币/余额、配置表、待结算事务 ID、连接状态）；
   - 所有关键写操作（下注、购买、领奖、扣道具）强制附带幂等请求 ID（`clientReqId`），防止网络抖动重复扣费或重发。
5. **MockAdapter（可切换本地模拟适配器）**：
   - 在无后端或联调初期，通过配置开关挂载实现同一接口契约的 `MockAdapter`，返回覆盖完整分支的模拟数据（正常流程、空列表、余额不足、网络超时、业务错误码、特殊玩法触发）；
   - 切换真实后端时，业务层与 UI 层零改动，仅切换 `Transport` / `MockAdapter` 注入实现。

---

## 3. 标准接入流水线 (Workflow Pipeline)

1. **Phase 1 — 盘点现有通信基础设施**：
   - 通过 `list_game_project_files` 与 `read_game_project_file` 检查工程是否已有请求封装、协议定义或环境配置；优先复用既有模块，避免重复造轮子；
   - 若工程已存在 `gameLib.GameServlet`、`Urls` 或 `initSocketEvent`/`addSocketEvent`，按需读取 `game_framework_spec`（`references/03_slot_and_gameplay_contracts.md`）直接继承复用，禁止另起平行网络层。
2. **Phase 2 — 建模协议契约与错误码枚举**：
   - 梳理核心业务链路（初始化/登录 → 配置下发 → 主操作请求/响应 → 状态同步 → 结算/领奖 → 异常通知），输出统一错误码与用户可读提示映射表。
3. **Phase 3 — 实现 Transport + MockAdapter 双轨注入**：
   - 优先确保 `MockAdapter` 可在本地零后端跑通全部核心交互路径；
   - 真实网络分支补充超时、指数退避重试（仅限幂等读请求）与断线重连状态恢复。
4. **Phase 4 — 对接状态层与错误反馈**：
   - 将响应数据写入 `SessionState` 并通知 `game_interaction_binding` 驱动界面刷新；
   - 所有异常统一转为结构化错误对象，记录日志并弹出友好提示或重试入口，杜绝静默吞错。
5. **Phase 5 — 安全与联调自检**：
   - 检查是否存在硬编码密钥、未清理的强制成功/无限余额测试分支，确保生产配置默认关闭 Mock。

---

## 4. 架构物理红线 (Physical Invariants)

- 禁止将任何真实 API Key、私钥或用户凭据明文写入游戏源码、配置或日志。
- 涉及金额、概率、发奖与结算的逻辑，正式环境必须以后端返回结果为准；Mock 模式仅用于开发/预览并需显式标识。
