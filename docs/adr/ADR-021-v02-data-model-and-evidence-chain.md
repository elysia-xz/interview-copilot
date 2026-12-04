# ADR-021：V0.2 个人资料与岗位数据的模型与证据链

- 状态：**已批准**（2026-12-04，决策 D4）
- 追加位置：ADR-020 之后（**追加式**；`docs/_design-baseline.md` §14 的 ADR 表为冻结内容，不修改）
- 关联：ADR-012（设置分域）、ADR-014（SQLite WAL）、ADR-019（凭据）、ADR-022（防编造）、ADR-023（文档解析）
- 影响文档：DATABASE.md、ER-DIAGRAM.md、API.md、ARCHITECTURE.md

---

## 1. 背景

V0.2 需要同时理解「用户真实经历」与「目标岗位要求」，并在回答中给出**可追溯的来源**。
V0.1 只有 `chat_session/chat_message` 等 7 张表，没有任何"事实"与"要求"的原子存储，也没有检索能力。

若直接把简历与 JD 全文拼进 Prompt：
- 无法区分"用户做过"与"岗位要求"，必然产生"把 JD 写成经历"的编造；
- 无法在用户修正/删除后让旧内容失效；
- 无法给出引用依据。

因此必须建立**结构化的证据链**。

## 2. 决策

### 2.1 数据模型（新增 10 张表，只增不改）

| 表 | 作用 | 关键点 |
|---|---|---|
| `user_profile` | 单用户档案 | V0.2 不做多账号 |
| `resume_document` | 简历原文与解析状态 | 原文仅存本地库；`is_active` 控制当前使用哪份 |
| `work_experience` | 工作经历 | 级联删除于 resume |
| `project_experience` | 项目经历 | 级联删除于 resume |
| `project_fact` | **事实原子单元**（证据最小粒度） | `source_type` + `confirm_status` 双维度 |
| `project_fact_source` | 事实来源留痕 | 可回溯到简历片段/用户补充 |
| `job_profile` | 岗位档案 | 原始 JD 文本 + 结构化字段 |
| `job_requirement` | 岗位要求 | **`category ∈ {MUST, NICE, EXPERIENCE, DOMAIN, SOFT}`**，必备与加分在存储层就分离 |
| `profile_job_match` | 匹配结果 | 五状态 + `fact_ids` + 证据分 |
| `interview_session` | 面试/实时辅助元信息 | 关联 `chat_session.id` |

### 2.2 复用而非新建

- `chat_session` 通过 `ALTER TABLE ADD COLUMN` 增加**可空**列（`resume_id`、`job_id`、`answer_mode`）——不重建表、不改既有行；
- `chat_session.scene` 已允许 `MOCK_INTERVIEW`，直接复用；
- 消息、SSE、取消、超时、凭据、`ai_call_log` 全部沿用 V0.1。

### 2.3 检索：SQLite FTS5 + 结构化过滤（不引入向量库）

- 事实落库后写入 FTS5 虚表 `project_fact_fts(fact_id, content, tech_terms)`；
- 触发器保持同步（insert/update/delete）；
- 检索必须**同时**带 `resume_id` 与 `confirm_status` 过滤，禁止只靠 FTS 召回；
- **禁止**把 `resume_document.content_text` 整份拼进 Prompt（见 ADR-022）。

### 2.4 FTS5 可用性必须运行时探测（不假设）

SQLite 的 FTS5 依赖编译选项。应用分发的 `sqlite-jdbc` 自带本地库，**开发机可用不代表打包环境可用**。

因此：
- **不在 Flyway 迁移里创建 FTS5 虚表**（迁移失败会导致整个应用起不来且难以回退）；
- 改为**启动时能力探测**：执行 `CREATE VIRTUAL TABLE temp.__fts5_probe USING fts5(x)`；
  - 成功 → 创建正式虚表 `project_fact_fts` 与触发器，能力记为 `fts5=true`；
  - 失败 → 创建普通表 `project_fact_index(fact_id, terms)` 作为回退，检索走 `LIKE` + 词表匹配，能力记为 `fts5=false`；
- 能力通过 `GET /health` 的 `data.features.fts5` 暴露，并在启动日志记录一次；
- **两条路径都必须有自动化测试**，且 `fts5=false` 时功能语义不变（仅召回率下降）。

### 2.5 修正与删除必须"立即失效"

- `confirm_status ∈ {PENDING, CONFIRMED, REJECTED, DELETED}`；
- 检索 SQL 显式排除 `REJECTED/DELETED`；
- 用户修正事实时：旧行标记 `DELETED`（保留审计），新行 `USER_CONFIRMED`，并**同步删除 FTS/索引行**；
- 删除简历/岗位：级联删除事实与索引；引用它的会话再次请求返回 `PROFILE_RESUME_NOT_FOUND` / `JOB_NOT_FOUND`，不得回退到旧缓存。

## 3. 后果

**正面**：证据可追溯、可失效、可审计；JD 与经历在存储层就分离；检索成本低（无模型下载）。
**代价**：表数量增加（7 → 17）；需要维护 FTS 触发器与能力分支；`fts5=false` 时召回率下降，需要在文档与界面标注。

## 4. 被否决的方案

| 方案 | 否决原因 |
|---|---|
| 只加大字段存 JSON（单表搞定） | 无法做状态过滤与检索，无法保证"删除即失效" |
| 引入向量库/Embedding | V0.3 再评估；V0.2 数据量（单用户 <100 事实）用 FTS5 足够 |
| 迁移里直接建 FTS5 | 打包环境若不支持会导致启动失败且难回退 |
| JD 要求与用户事实共用一张表 | 无法在存储层阻止"把 JD 写成经历" |
