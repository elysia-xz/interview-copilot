# 项目状态（PROJECT-STATUS）

> **单一状态看板**：本文件是 Interview Copilot 的项目进度唯一登记处。
> **维护规则**：每完成一个功能/任务（TASK-xxx 转 DONE）后 **必须** 更新本文件，与 `docs/TASK-PLAN.md` 的状态字段保持一致；冲突时以 TASK-PLAN 的任务卡为准，但本文件需在当次提交内同步。
> **禁止**：把"计划中""进行中"的任务标记为已完成；本文件不记录测试结果细节（见 `docs/reports/TEST-REPORT-<version>.md`）。

---

## 当前快照

| 项目 | 内容 |
|---|---|
| 项目 | Interview Copilot |
| 当前版本 | V0.1 |
| 当前阶段 | Sprint 0（进行中） |
| 已完成阶段 | 第一阶段：技术文档设计 + 架构一致性审查；Sprint 0 第一批（TASK-001～004）、TASK-005 |
| 更新时间 | 2026-12-02 |
| 代码状态 | Monorepo + 工程规范 + npm workspaces + **可运行的后端骨架（`/api/v1/health`）**；前端仍无业务代码 |
| 当前提交 | 见「状态更新记录」 |
| 任务进度 | DONE 13 / 64（TODO 51） |

---

## 已完成

### 第一阶段：技术文档设计（12 份交付文档）

- [x] `docs/PRD.md` — 产品需求文档（FR-001–FR-018、非功能需求、产品红线）
- [x] `docs/ARCHITECTURE.md` — 架构设计（模块边界、时序图、ADR-001–020）
- [x] `docs/DATABASE.md` — 数据库设计（V1/V2 DDL、数据字典、Flyway 策略）
- [x] `docs/ER-DIAGRAM.md` — ER 图（7 个 V0.1 实体 + 规划中实体）
- [x] `docs/API.md` — 接口规范（26 个端点、SSE 协议、22 个错误码）
- [x] `docs/AI-INTEGRATION.md` — AI 集成（三协议适配、流式归一化、重试/取消）
- [x] `docs/ELECTRON.md` — 桌面端设计（进程模型、IPC 契约、窗口/快捷键/托盘、CSP）
- [x] `docs/SECURITY.md` — 安全设计（威胁模型、密钥生命周期、CredMan/DPAPI）
- [x] `docs/DEVELOPMENT.md` — 开发指南（环境、脚本、规范、Windows 常见问题）
- [x] `docs/TEST-PLAN.md` — 测试计划（UT/IT/E2E/ST 用例、覆盖率门禁）
- [x] `docs/DEPLOYMENT.md` — 部署与打包（jlink、electron-builder、NSIS、发布检查单）
- [x] `docs/TASK-PLAN.md` — 任务计划（TASK-001–TASK-064、Sprint 0–4）

### 第一阶段：架构一致性检查

- [x] 五组独立审查报告落盘于 `docs/_review/`（核心组 / 平台组 / 数据组 / 计划 A 组 / 计划 B 组）
- [x] 审查发现的 P0/P1 问题已由各文档作者修复并复审（详见各 `review-*.md` 的复审结论章节）
- [x] 设计基线 `docs/_design-baseline.md` 冻结为唯一事实来源（含 ADR-001–020）

### Sprint 0 第一批（TASK-001～TASK-004）— 全部 DONE

- [x] **TASK-001** 仓库初始化与 Monorepo 目录骨架
  - `git init -b main` 完成，首次提交 `4801240`；目录树与基线 §3 一致（`apps/desktop`、`apps/server`、`packages/shared`、`scripts`、`docs`）
  - `.gitignore`（12 类忽略规则经 `git check-ignore` 逐项验证）、`.editorconfig`、`.gitattributes`、`README.md`
- [x] **TASK-002** 工程规范与协作约定
  - `CONTRIBUTING.md`（分支模型、Conventional Commits + `Refs: TASK-0xx`、PR 流程、审查清单、红线）
  - `.github/pull_request_template.md`、`.github/ISSUE_TEMPLATE/task.md`、`docs/README.md`（文档索引）
  - `.prettierrc` + `.prettierignore`、`eslint.config.mjs`（ESLint 9 flat config）
- [x] **TASK-003** 根工作区与依赖锁定
  - 根 `package.json`（`private`、`workspaces:["apps/*","packages/*"]`、`engines`、11 个基线脚本 + 2 个补充脚本）
  - `apps/desktop/package.json`、`packages/shared/package.json`、`.nvmrc`(24.18.0)
  - `npm ci` 干净环境 13s 通过；`package-lock.json`（lockfileVersion 3）已提交
- [x] **TASK-004** 环境自检脚本
  - `scripts/check-env.ps1`（PS 5.1 兼容、UTF-8 BOM、只读、`-Json` 输出）
  - 实测：`16 PASS / 3 WARN / 0 FAIL / 1 INFO`，退出码 0，耗时 2.6s；失败场景退出码 1

### TASK-005 后端 Maven 骨架 + Spring Boot 启动 + `/health` — DONE

- [x] `apps/server/pom.xml`：Spring Boot 3.5.16 父工程、Java 21（`maven.compiler.release=21`）、web/validation/test 依赖、spring-boot-maven-plugin、jacoco 0.8.16
- [x] Maven Wrapper **3.10.0**（`mvnw` / `mvnw.cmd` / `.mvn/wrapper/maven-wrapper.properties`，`distributionType=only-script`）
- [x] `InterviewCopilotApplication` 启动类；`HealthController` 提供 `GET /api/v1/health`
- [x] `application.yml`：`server.address=127.0.0.1`、`server.port=${ICP_PORT:18765}`、`server.servlet.context-path=/api/v1`、`spring.threads.virtual.enabled=true`、日志输出到 `${ICP_LOG_DIR:./logs}/server.log`
- [x] 测试 11 个全绿（上下文加载 1 / 配置 6 / 端点 4，含虚拟线程执行器运行时断言）
- [x] 实测：jar 21.6 MB、`/api/v1/health` 200、`ICP_PORT=18766` 生效且 18765 不可达、仅 127.0.0.1 监听、无残留进程
- 决策：前缀用 `context-path`（非 Controller 内拼 `/api/v1`）；`@MapperScan` 推迟到 TASK-007；health 响应体已由 TASK-006 包裹为统一信封

### TASK-006 后端统一基础设施 — DONE

- [x] 统一信封 `ApiResponse/ApiError/PageResult`（成功无 `error`、失败无 `data`），`TraceIdResponseAdvice` 自动补 `traceId`
- [x] `ErrorCode` 22 项（逐项对应 API.md §3.1）、`BusinessException`、`GlobalExceptionHandler`（业务/校验/未捕获三分支）
- [x] `TraceIdFilter`（MDC + 响应头 `X-Trace-Id`）、`LogMasker` + logback `%maskedMsg` 脱敏、滚动日志（10MB×7）
- [x] `AppProperties`（`app.ai.*` 超时/重试、`app.chat.*`）+ `@ConfigurationPropertiesScan`
- [x] 测试 38 个全绿；运行时验证：health 信封、404 统一错误、日志含 traceId 且密文被脱敏

### 尚未开始（Sprint 0 剩余）

- [ ] **TASK-007** SQLite + Flyway V1/V2 + MyBatis 接入
- [x] **TASK-008** 本地令牌安全过滤器 + CORS（DONE 2026-12-02）
- [x] **TASK-009** Electron + Vue3 工程骨架（DONE 2026-12-02）
- [x] **TASK-010** 前端基础（Element Plus + Tailwind + 路由 + 布局 + 主题）（DONE 2026-12-02）
- [x] **TASK-011** Electron 托管 Java 服务（DONE 2026-12-02）
- [x] **TASK-012** 打包骨架（DONE 2026-12-02）（jar/JRE 构建、electron-builder、首次安装包）
- [x] **TASK-013** 冒烟脚本与 `verify.ps1`（DONE 2026-12-02）
- [ ] **TASK-014** Sprint 0 验收

---

## 进行中

- 无

---

## 阻塞问题

- 无（截至本快照）

> 已知环境约束（非阻塞，但影响实现方式）：
> 1. 本机**未安装 pnpm** → 已决策使用 npm workspaces（ADR-001）。
> 2. 本机**未安装 VS Build Tools / Windows SDK** → 禁止引入需本地编译的 Node 原生模块；凭据管理走 Java 侧 JNA（ADR-006）。
> 3. 安装包**未签名**（无证书）→ SmartScreen 提示属预期（ADR-011）。
> 4. PowerShell 5.1 执行策略为 Restricted → 统一使用 `npm.cmd`，脚本不修改系统策略。
> 5. **`ELECTRON_RUN_AS_NODE=1` 在本环境被预设** → 启动 Electron 前必须清除，否则 Electron 以纯 Node 运行、不出现窗口。

---

## 下一步

1. **TASK-010**：前端基础（Element Plus + Tailwind + 路由 + 布局）— 依赖 TASK-009，已满足
2. **TASK-011**：Electron 托管 Java 进程 — 依赖 TASK-005/008/009，均已满足
3. **TASK-009**：Electron + Vue3 工程骨架 — 依赖 TASK-003，**环境阻塞已解除**（Electron 二进制就绪）

> 执行顺序以 `docs/TASK-PLAN.md` 的依赖关系为准；TASK-008（令牌过滤器）可与 TASK-006/007 并行。
> 遗留观察项（已在批次 2 报告登记）：Mockito self-attach 警告、企业 Maven 仓库 metadata 告警。

---

## 状态更新记录

| 日期 | 变更 | 操作人 |
|---|---|---|
| 2026-12-02 | TASK-005 完成并转 DONE（后端骨架 + `/api/v1/health`，11 测试全绿）；TASK-009 环境检查完成（Electron 45.5.0 二进制就绪，记录 `ELECTRON_RUN_AS_NODE` 坑）；报告追加「批次 2」 | Lead |
| 2026-12-01 | TASK-001～TASK-004 完成并转 DONE；新建 `docs/reports/TEST-REPORT-V0.1.md`；首次提交 `4801240` | Lead |
| 2026-11-30 | 建立本文件；登记第一阶段文档完成、Sprint 0 未开工 | Lead |
