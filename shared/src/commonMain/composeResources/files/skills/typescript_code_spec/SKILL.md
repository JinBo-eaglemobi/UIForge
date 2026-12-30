---
id: typescript_code_spec
name: TypeScript 开发通用规范 (Cross-Project)
description: 跨项目通用 TypeScript / TSX 源码规范，涵盖单文件单实体、最小导出面、强类型边界、命名注释、异步异常处理、生命周期清理与构建兼容要求。
triggers:
  - TypeScript规范
  - TS规范
  - TS代码风格
  - 编写TS
  - 重构TS
  - 类型安全
  - typescript spec
  - ts code style
---

# TypeScript 开发通用规范 (Cross-Project)

## 1. 核心定位与优先级
- **适用范围**：所有 TypeScript / TSX 源码的新增、修改与重构（包括 UIForge 绑定的外部游戏工程 `game/src/` / `src/`）。
- **优先级原则**：**目标工程既有约定优先**——编码前先读取 `tsconfig.json`、同目录示例源码及 `*.d.ts` 类型声明；工程未显式约定的部分统一按本规范执行。

---

## 2. 模块组织与文件粒度
1. **单文件单实体**：每个 `.ts` 源文件仅承载单一核心类型实体（一个 `class`、一个 `interface` 或一个 `enum`），文件与导出实体同名（`PascalCase`）。
2. **文件体量控制**：单一职责，建议单文件不超过 `1000` 行；超限按子域拆分为独立模块或 Delegate。
3. **最小导出面**：
   - 仅导出外部消费所需的公共契约符号；
   - 内部辅助声明使用 `@internal` 标记（配合 `stripInternal: true`）；
   - Barrel `index.ts` 使用精确具名重导出，避免 `export *` 无差别通配重导出影响 Tree-Shaking。
4. **导入与模块语法兼容**：
   - 遵循工程 `tsconfig.json` 的 `module` / `target` / 路径别名设置；
   - 禁止混用 `require(...)` 与 ESM `import`（尤其在 `.mjs` 或 ESM 构建下）；
   - 禁止引入未在工程依赖清单中安装的新包。

---

## 3. 类型安全与编译契约
1. **严格编译**：默认按 `strict: true` 与 `noImplicitOverride: true` 思路编码（覆写父类方法显式标注 `override`）。
2. **零类型逃逸**：禁止使用 `as any`、`(this as any)` 或无理由的 `: any`；遇到未知外部数据时使用 `unknown` 配合显式类型守卫或可辨识联合类型在边界处一次性收窄。
3. **避免冗余运行时防御**：对已具备明确静态类型的变量、参数与属性直接按契约调用，**不要重复编写多余的 `typeof` / `instanceof` / 成员探测 `if` 分支**。
4. **显式数值与空值边界**：仅在外部输入（协议响应、配置表、可选 UI 节点）使用 `??`、有限数校验（`Number.isFinite`）与空值守卫；内部核心链路保持确定类型流转。

---

## 4. 命名、注释与代码风格
1. **命名规范**：
   - 类 / 接口 / 枚举 / 类型别名：`PascalCase`
   - 函数 / 方法 / 变量 / 属性：`camelCase`
   - 枚举成员 / 全局不可变常量：`UPPER_SNAKE_CASE`
   - 布尔语义变量/函数以 `is` / `has` / `can` / `should` 开头。
2. **注释克制且有信息量**：
   - 公共类、导出接口、协议 DTO 字段与关键状态机转换补充精简中文 JSDoc；
   - 禁止写解释显而易见代码的废话注释。
3. **不可变与声明**：默认使用 `const`，确需重赋值才用 `let`，禁用 `var`。
4. **禁止遗留无用代码**：不保留废弃注释块、未使用的导入/变量或无环境开关的调试后门。

---

## 5. 异步、错误处理与日志
1. **禁止静默吞错**：禁用空 `catch {}`；捕获异常须记录上下文并走统一错误处理/降级逻辑，或向上抛出。
2. **状态锁与异步收尾**：涉及请求锁、禁用态、加载态的异步流程统一使用 `try / finally` 复位，防止异常路径导致界面永久锁死。
3. **结构化日志**：优先复用工程既有日志/错误上报器（如 `ErrorReporter`），避免在业务代码中散落裸 `console.log`。
4. **超时与并发安全**：网络请求、长动画、异步队列需支持取消或过期丢弃（避免旧响应覆盖新状态）。

---

## 6. 生命周期与资源清理
- 凡在构造 / 显示阶段（如 `onConstruct` / `onShow`）注册的事件监听、定时器（`setTimeout` / `setInterval`）、Tween 动效或列表回调，必须在 `onHide` / `dispose` 中**对称注销**，防止内存泄漏与重复触发。
- 禁止在 UI 视图层直接散落裸 `fetch` / `XMLHttpRequest` / `WebSocket` 调用，统一走传输层服务。

---

## 7. 交付自检清单
- [ ] 是否已先读取目标工程 `tsconfig.json` 与既有代码/声明文件？
- [ ] 是否符合单文件单实体、最小导出面与无 `export *` 通配重导出？
- [ ] 是否零 `as any` / `(this as any)` 逃逸，且未对明确类型滥用 `typeof`/`instanceof`？
- [ ] 是否无空 `catch {}`、无未清理监听/定时器、无未安装依赖与 `require` 混用？
- [ ] 是否只修改源码，未直接触碰 `build/`、`dist/`、`out/`、`libs/`、`*.min.js`、`*.d.ts` 与依赖清单/锁文件？
- [ ] 是否已完成编译校验并确保 0 类型/编译报错？
