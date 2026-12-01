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
| 当前阶段 | Sprint 0（**未开工**：基础设施编码尚未开始） |
| 已完成阶段 | 第一阶段：技术文档设计 + 架构一致性审查 |
| 更新时间 | 2026-11-30 |
| 代码状态 | 仓库中**无任何源码**，仅有 `docs/` 文档 |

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

### Sprint 0 功能（尚未开始，全部未勾选）

- [ ] 项目初始化（Monorepo 骨架、git init、工程规范）
- [ ] Electron 主窗口
- [ ] Spring Boot 服务
- [ ] SQLite
- [ ] Flyway

> 说明：以上 5 项对应 Sprint 0 的 TASK-001/TASK-009/TASK-005/TASK-007，状态均为 **TODO**，尚未编码。勾选条件是对应任务卡验收标准全部通过且测试实际执行通过。

---

## 进行中

- 无

> 注：文档复审子任务（recheck 组）仍在收尾，不影响代码开工；其结论将并入 Sprint 0 开工前的文档冻结记录。

---

## 阻塞问题

- 无

> 已知环境约束（非阻塞，但影响实现方式）：
> 1. 本机**未安装 pnpm** → 已决策使用 npm workspaces（ADR-001）。
> 2. 本机**未安装 VS Build Tools / Windows SDK** → 禁止引入需本地编译的 Node 原生模块；凭据管理走 Java 侧 JNA（ADR-006）。
> 3. 安装包**未签名**（无证书）→ SmartScreen 提示属预期（ADR-011）。
> 4. PowerShell 5.1 默认执行策略为 Restricted → 脚本执行需 `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned` 或使用 `npm.cmd`。

---

## 下一步

1. 初始化 Monorepo（TASK-001–TASK-004：目录骨架、工程规范、工作区与依赖锁定、环境自检脚本）。
2. 建立前后端启动机制（TASK-005 后端骨架 + `/health`，TASK-009 Electron 骨架，TASK-011 托管 Java 进程）。
3. 打通 SQLite + Flyway 迁移（TASK-007），并完成 Sprint 0 验收（TASK-014）。

---

## 状态更新记录

| 日期 | 变更 | 操作人 |
|---|---|---|
| 2026-11-30 | 建立本文件；登记第一阶段文档完成、Sprint 0 未开工 | Lead |
