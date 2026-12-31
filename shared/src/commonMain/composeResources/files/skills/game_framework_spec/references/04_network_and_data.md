# 网络通信、GameServlet 契约与 Mock 数据层规范

## 1. 核心定位与职责边界 (Scope & Responsibilities)

- **适用范围**：规范宿主游戏的后端接口对接、`GameServlet` 调用范式、Slot 盘面数据结构映射、实时 Socket 通道以及本地可切换 Mock 层设计。

---

## 2. 通用五件套分层契约 (Contract & Invariants)

1. **Transport（传输层）**：请求统一收口于 `GameServlet` 或工程既有 Socket 封装类。
2. **Codec（强类型编解码）**：与 `typescript_code_spec` 保持一致，在协议边界完成字段校验、缺失处理与类型转换。
3. **Endpoint（端点集中配置）**：接口 URL 统一从 `game.Urls` 或工程单一配置对象读取。
4. **SessionState（会话态与幂等）**：写操作（下注、购买、领奖）绑定防重入状态并携带必要幂等标识。
5. **MockAdapter（显式开关模拟层）**：联调阶段通过显式配置开关挂载覆盖正常、空数据、余额不足、超时与特殊玩法分支的本地模拟数据；正式环境配置默认关闭。

---

## 3. HTTP / `GameServlet` 与盘面映射 (Lifecycle & Workflow Pipeline)

### 3.1 `GameServlet` 调用流程
对接前先读取目标工程中 `GameServlet` 声明及参考子游戏的既有实现：
- **发送请求**：复用基类 `this.sendBet(url, data, Laya.Handler.create(...))` 与 `this.postData(...)` 回调机制；
- **等待遮罩管理**：配合 `WaitResult.inst` 显示等待层，并在成功与异常全分支确保关闭遮罩；
- **业务状态码校验**：按宿主响应契约判定业务成功码（经典宿主协议为 `json.code == 200`）；余额不足等异常状态统一交由 `RemindTransferWindow.inst.show()` 或 `PromptWindow` 处理；
- **游客分流**：依据 `Player.inst.isGuest` 切换至对应试玩（DEMO）端点。

### 3.2 Slot 盘面数据映射 (`lottery_id`)
- 对齐后端返回的 `lottery_id` 结构（常见为 15 元素一维平铺数组对应 5 列 × 3 行，或二维矩阵）与模板 `GameData` / `SlotScrollModel` 的行列索引顺序；
- 涉及优惠券请求时，同步对齐请求参数（如 `coupon_id` / `coupon_type`）与 `CouponWindow.normalizeCouponId` 规范化输出。

### 3.3 Socket 实时通道
- 实时桌面与多人品类沿用工程既有封装（`initSocketEvent` + `addSocketEvent` 或独立 `MySocket` 类）；
- 内建超时检测、心跳保活与断线重连策略，在场景销毁生命周期内对称注销全部事件监听与定时器。

---

## 4. 安全物理红线 (Physical Invariants)

- 源码、配置与日志中不写入任何真实 API Key、私钥或用户凭据；
- 正式环境下的金额、概率、发奖与结算结果一律以后端权威返回为准，Mock 数据严格通过显式配置隔离。
