# 文档索引（docs/README.md）

Interview Copilot 的全部技术文档入口。**唯一事实来源为 [`_design-baseline.md`](_design-baseline.md)**：任何文档与之冲突时以基线为准；确需偏离必须先在基线 §14 登记 ADR。

---

## 1. 交付文档（12 份）

| # | 文档 | 内容 | 状态 | 维护人 |
|---|---|---|---|---|
| — | [_design-baseline.md](_design-baseline.md) | 设计基线：版本矩阵、数据模型、API、ADR-001–020 | **已冻结** | Lead |
| 1 | [PRD.md](PRD.md) | 产品需求：定位、场景、FR-001–FR-018、非功能需求、红线 | 已评审 | 产品/Lead |
| 2 | [ARCHITECTURE.md](ARCHITECTURE.md) | 架构：模块边界、依赖方向、时序图、扩展点 | 已评审 | 架构/Lead |
| 3 | [DATABASE.md](DATABASE.md) | 数据库：V1/V2 DDL、数据字典、索引、Flyway 策略 | 已评审 | 后端 |
| 4 | [ER-DIAGRAM.md](ER-DIAGRAM.md) | ER 图与实体关系、基数、规划中实体 | 已评审 | 后端 |
| 5 | [API.md](API.md) | 本地 API：26 端点、SSE 协议、22 错误码、示例 | 已评审 | 后端 |
| 6 | [AI-INTEGRATION.md](AI-INTEGRATION.md) | AI 集成：三协议适配、流式归一化、重试/取消、模板 | 已评审 | AI |
| 7 | [ELECTRON.md](ELECTRON.md) | 桌面端：进程模型、IPC、窗口/快捷键/托盘、CSP、打包 | 已评审 | 桌面端 |
| 8 | [SECURITY.md](SECURITY.md) | 安全：威胁模型、密钥生命周期、CredMan/DPAPI、红线落地 | 已评审 | 安全/Lead |
| 9 | [DEVELOPMENT.md](DEVELOPMENT.md) | 开发指南：环境、脚本、规范、调试、常见问题 | 已评审 | Lead |
| 10 | [TEST-PLAN.md](TEST-PLAN.md) | 测试计划：UT/IT/E2E/ST 用例、覆盖率门禁 | 已评审 | QA |
| 11 | [DEPLOYMENT.md](DEPLOYMENT.md) | 部署：构建流水线、jlink、electron-builder、发布检查单 | 已评审 | 发布 |
| 12 | [TASK-PLAN.md](TASK-PLAN.md) | 任务计划：TASK-001–TASK-064、Sprint 0–4、验收标准 | 执行中 | Lead |

## 2. 项目管理

| 文档 | 说明 |
|---|---|
| [PROJECT-STATUS.md](PROJECT-STATUS.md) | 项目状态看板（每完成任务必须更新） |
| [TASK-PLAN.md](TASK-PLAN.md) | 任务卡唯一登记处；状态字段与 PROJECT-STATUS 保持一致 |
| [reports/](reports/) | 测试报告与映射表（`TEST-REPORT-<version>.md`、`TEST-MAPPING-<version>.md`） |

## 3. 审查记录（`_review/`）

第一阶段架构一致性检查的独立审查报告，作为 TASK-060 的输入：

| 报告 | 范围 |
|---|---|
| [_review/review-core.md](_review/review-core.md) | PRD × ARCHITECTURE |
| [_review/review-ai.md](_review/review-ai.md) | AI-INTEGRATION × ELECTRON × SECURITY |
| [_review/review-data.md](_review/review-data.md) | DATABASE × ER-DIAGRAM × API |
| [_review/review-plan-a.md](_review/review-plan-a.md) | TASK-PLAN × TEST-PLAN |
| [_review/review-plan-b.md](_review/review-plan-b.md) | DEVELOPMENT × DEPLOYMENT |
| [_review/recheck-plan-a.md](_review/recheck-plan-a.md) | 计划组复审结论 |
| [_review/recheck-plan-b.md](_review/recheck-plan-b.md) | 工程组复审结论 |

## 4. 维护约定

1. **每完成一个任务**：更新 `TASK-PLAN.md` 对应任务状态 → 更新 `PROJECT-STATUS.md` → 本索引的"状态"列如变化同步。
2. **新增文档**：必须在本索引登记，并在文档头部标注版本/日期/关联文档。
3. **删除/重命名**：先在本索引与所有引用处更新，禁止留下悬空链接。
4. **报告产物**：测试报告放 `reports/`，审查报告放 `_review/`，不得与交付文档混放。
