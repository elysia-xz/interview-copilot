# Interview Copilot 数据库设计（DATABASE.md）

> **V0.2 增量（2026-12-26）**：本文主体仍描述 V0.1 契约（已冻结的 V0.1 基线/交付文档）；V0.2 新增的数据表、API、错误码、权限与隐私变化见 [V0.2-IMPLEMENTATION.md](./V0.2-IMPLEMENTATION.md) 与 ADR-021～026。


| 项目 | 内容 |
|---|---|
| 文档名称 | DATABASE.md — Interview Copilot 数据库设计与数据字典 |
| 文档版本 | v1.0.0（对应产品版本 0.1.0） |
| 编写日期 | 2026-11-30 |
| 状态 | 初稿，待评审（评审通过后随 TASK-007 落地） |
| 事实来源 | `docs/_design-baseline.md` §6（数据模型基线）、§7.4（错误码）、§8（AI 层用量）、§9（安全基线）、ADR-009/012/014/015 |
| 关联文档 | ER-DIAGRAM.md、ARCHITECTURE.md、API.md、AI-INTEGRATION.md、SECURITY.md、DEVELOPMENT.md、TEST-PLAN.md、TASK-PLAN.md |
| 读者 | 后端开发、测试、评审、后续维护者 |

> **一致性声明**：本文件中的表名、列名、列类型、可空性、默认值、CHECK/UNIQUE、外键、索引、种子数据、迁移文件名，全部以 `_design-baseline.md` §6 为唯一事实来源。本文件在基线基础上补充的仅是**约束表达式与文档性说明**（例如布尔列 `CHECK (x IN (0,1))`、表注释），不新增/改名/删除任何列，不新增基线未列出的索引。若需偏离，按基线 §14 登记 ADR 并同步修改本文件。
>
> **SQL 权威性**：§3.1 与 §3.2 的两段 SQL 是本项目 V0.1 迁移脚本的**原文**，落盘路径分别为 `apps/server/src/main/resources/db/migration/V1__init_schema.sql`、`.../V2__seed_providers_and_prompts.sql`。代码实现（TASK-007）必须逐字使用，不得另起炉灶。本文件编写时已在 SQLite 3 内存库实际执行验证（详见 §12 自检项与验证方式），但**不代表**应用侧迁移测试已完成——那属于 TASK-007 的验收内容。

---

## 1. 设计原则与范围

### 1.1 范围

- 本文件覆盖 V0.1 的**业务数据库**设计：SQLite 单文件 `interview-copilot.db`，由 Flyway 管理结构版本，由 MyBatis 访问。
- 不覆盖：窗口几何状态 `window-state.json`（主进程文件，ADR-012）、应用日志文件 `main.log`/`server.log`、Windows Credential Manager/DPAPI 中的凭据文件（SECURITY.md 负责）。
- 不覆盖：V0.2+ 的知识库与模拟面试表结构——仅在 §10 给出**规划中**的 DDL 草案（明确标注"规划中，V0.1 不创建"）。

### 1.2 设计原则

| 编号 | 原则 | 落地方式 |
|---|---|---|
| DP-01 | **嵌入式单文件数据库**：SQLite 3，随应用安装，无独立数据库服务 | 数据库文件位于 `%APPDATA%\InterviewCopilot\data\interview-copilot.db`；开发环境为 `%APPDATA%\InterviewCopilot-dev\data\...` |
| DP-02 | **单写者模型**：SQLite 同一时刻只允许一个写事务，连接池必须为 1 | Hikari `maximum-pool-size=1`（ADR-009）；所有写路径短事务、禁止长事务与批量大事务 |
| DP-03 | **时间统一 UTC ISO-8601 毫秒 TEXT** | 形如 `2026-11-30T01:02:03.456Z`；DDL 默认值 `strftime('%Y-%m-%dT%H:%M:%fZ','now')`；应用层用 `Instant.now()` 按 `yyyy-MM-dd'T'HH:mm:ss.SSS'Z'` 格式化，保证本地时区变化不影响排序 |
| DP-04 | **布尔用 INTEGER 0/1** | 不使用 `BOOLEAN` 关键字；列上补 `CHECK (col IN (0,1))`，读写层统一 0/1 ↔ false/true 转换 |
| DP-05 | **JSON 用 TEXT 存储** | `ai_provider.extra_headers`、`prompt_template.variables` 存 JSON 文本；V0.1 只整体读写、不做 JSON 路径查询；禁止把密钥类信息写入 JSON 文本 |
| DP-06 | **外键强制开启** | JDBC URL 参数 `foreign_keys=on`（每个连接生效）；仅建立基线要求的 3 条物理外键，日志表刻意不建外键（§6.2） |
| DP-07 | **主键统一自增整数** | `id INTEGER PRIMARY KEY AUTOINCREMENT`；不使用 UUID 主键，避免索引膨胀；自然键用 UNIQUE 约束表达 |
| DP-08 | **索引只服务已知查询** | 只创建基线 §6.1 列出的 4 个索引；新增索引必须先有查询证据与 EXPLAIN 评估，并走迁移评审 |
| DP-09 | **内容与凭据分离** | API Key 明文永不入库（仅 CredMan/DPAPI）；库内只有 `credential_ref`（引用名）与 `key_hint`（末 4 位掩码） |
| DP-10 | **迁移只前进（forward-only）** | Flyway 版本化 SQL；禁止修改已应用脚本（checksum 校验）；应用启动时自动 migrate，失败即拒绝启动 |
| DP-11 | **命名 snake_case** | 表名/列名单数、下划线分词；索引 `idx_<表>_<用途>`；时间列 `*_at`；布尔列不加 `is_` 前缀（`enabled/pinned/archived` 等），但含义必须可判真假 |
| DP-12 | **单用户本地模型** | 无多租户/无 user 表/无权限表；安全边界由 loopback + 本地令牌保证（SECURITY.md） |

### 1.3 术语

| 术语 | 含义 |
|---|---|
| 会话（Session） | 一次问答上下文，对应 `chat_session` 一行；包含多条消息 |
| 消息（Message） | 会话内的一条 user/assistant/system 记录，按 `seq` 递增排序 |
| 请求（Request） | 一次 `/api/v1/chat/completions` 调用，用 `requestId` 标识；对应 `ai_call_log` 一行 |
| 上游（Upstream） | 外部 AI 供应商（OpenAI/DeepSeek/Anthropic/Gemini/自定义兼容端点） |
| 内置数据 | `is_builtin=1` 的供应商/提示词，随 V2 迁移写入，可编辑可禁用但不可假设其存在 |
| 种子数据 | Flyway V2 写入的初始行集合（5 供应商、3 模板、12 设置项） |

---

## 2. 数据库总览

### 2.1 技术选型

| 项目 | 选型 | 依据 |
|---|---|---|
| 数据库 | SQLite 3（sqlite-jdbc `3.49.1.0`，Boot 3.5.16 托管） | 嵌入式、零运维、单用户本地场景足够 |
| 迁移 | Flyway `11.7.2`（Boot 托管），SQL 迁移 | ADR-004 |
| 访问层 | MyBatis（`mybatis-spring-boot-starter 3.0.5`） | ADR-005；禁止 Controller 直写 SQL |
| 连接池 | HikariCP，`maximum-pool-size=1` | ADR-009/DP-02 |
| 运行参数 | WAL、`busy_timeout=5000`、`synchronous=NORMAL`、`foreign_keys=ON` | ADR-014 |
| DDL 风格 | 全大写关键字、列名 snake_case、显式 NOT NULL/DEFAULT/CHECK | 本文件 §3 原文 |
| 表前缀 | 无统一前缀（按业务域命名） | 基线 §6 |

### 2.2 V0.1 表清单（7 张业务表）

| # | 表名 | 中文名 | 职责 | 主要写入方 | 主要读取方 |
|---|---|---|---|---|---|
| 1 | `app_setting` | 应用设置 | 业务设置键值对（主题/语言/默认模型/快捷键/隐私开关等） | `settings/SettingService` | 设置页、启动装配 |
| 2 | `ai_provider` | AI 供应商 | 供应商元数据、协议、端点、凭据引用 | `provider/ProviderService` | 供应商页、AI 适配器装配 |
| 3 | `ai_model` | AI 模型 | 供应商下模型清单与默认参数 | `provider/ModelService` | 模型选择器、AI 适配器 |
| 4 | `prompt_template` | 提示词模板 | 内置/自定义系统提示词模板 | `prompt/PromptService` | 问答装配、模板页 |
| 5 | `chat_session` | 会话 | 会话标题/场景/默认供应商与模型/统计字段 | `chat/SessionService` | 历史页、问答页 |
| 6 | `chat_message` | 消息 | 会话内消息内容、推理内容、状态、用量 | `chat/MessageService` | 问答页、历史详情 |
| 7 | `ai_call_log` | AI 调用日志 | 请求级运行元数据（不含内容），用于排障与用量统计 | `ai/UsageRecorder` | 设置页诊断、统计（规划） |

> 另有两张**非业务**表由工具/引擎自动创建，不属于设计对象：`sqlite_sequence`（AUTOINCREMENT 序列，SQLite 内建）、`flyway_schema_history`（Flyway 迁移历史）。迁移测试断言表数量时必须把它们计算在内（§7.6）。

### 2.3 规划中表清单（V0.1 不创建）

| 版本 | 表名 | 中文名 | 状态 |
|---|---|---|---|
| V3（规划） | `knowledge_document` | 知识库文档 | 规划中，V0.1 不创建 |
| V3（规划） | `knowledge_chunk` | 知识库分块 | 规划中，V0.1 不创建 |
| V4（规划） | `mock_interview` | 模拟面试 | 规划中，V0.1 不创建 |
| V4（规划） | `interview_round` | 面试轮次 | 规划中，V0.1 不创建 |
| V4（规划） | `interview_question` | 面试问题 | 规划中，V0.1 不创建 |
| V4（规划） | `answer_evaluation` | 回答评估 | 规划中，V0.1 不创建 |

规划 DDL 仅供评审与 ER 图预留，见 §10 与 ER-DIAGRAM.md。

### 2.4 命名约定

| 对象 | 规则 | 示例 |
|---|---|---|
| 表 | 单数、snake_case、无名前缀 | `chat_session`、`ai_call_log` |
| 列 | snake_case，避免 SQLite 关键字 | `last_message_at`、`usage_estimated` |
| 主键 | 统一 `id`，`INTEGER PRIMARY KEY AUTOINCREMENT` | `id` |
| 外键列 | `<被引用实体>_id`，`REFERENCES <表>(id)` | `provider_id`、`session_id` |
| 时间列 | `*_at`，TEXT ISO-8601 UTC | `created_at`、`finished_at` |
| 布尔列 | 语义名词，INTEGER 0/1 + CHECK | `enabled`、`pinned`、`archived` |
| 索引 | `idx_<表>_<用途>`，全库唯一 | `idx_chat_message_session` |
| 迁移文件 | `V<整数>__<snake_case描述>.sql` | `V1__init_schema.sql` |
| 枚举值 | 上游协议用大写；消息角色用固定小写 | `OPENAI_COMPATIBLE`、`assistant` |

### 2.5 SQLite 类型映射

SQLite 采用动态类型 + 类型亲和性（type affinity），DDL 中的类型名只是亲和性声明，**不会**像 MySQL 那样强校验。本项目约定：

| 逻辑类型 | DDL 声明 | 说明 | 示例 |
|---|---|---|---|
| 整数 | `INTEGER` | id、计数、token、毫秒延迟、布尔 0/1 | `1234` |
| 文本 | `TEXT` | 时间、枚举、JSON、内容、URL、标识 | `'2026-11-30T01:02:03.456Z'` |
| 浮点 | `REAL` | 温度、评分、透明度 | `0.7` |
| 二进制 | `BLOB` | 仅规划中表 `knowledge_chunk.embedding` | — |

- **不使用** `BOOLEAN`/`DATETIME`/`JSON` 类型名（避免误导与跨版本行为差异）。
- 数值列在写入前由应用层校验（例如 `default_temperature` 期望 0.0–2.0；`chat_message` 的 token 非负）；DDL 不额外加数值范围 CHECK，避免与后续供应商能力扩展冲突。
- 空字符串 `''` 与 `NULL` 语义不同：`chat_message.content` 用 `''` 表示"暂无内容"，`NULL` 仅用于"该字段没有值"（如 `reasoning_content` 无推理过程）。

### 2.6 实体关系概览（文字版，图见 ER-DIAGRAM.md）

- `ai_provider` **1 : N** `ai_model`（物理外键 `ai_model.provider_id`，删除供应商级联删除其模型）。
- `ai_provider` **1 : N(可选)** `chat_session`（物理外键 `chat_session.provider_id`，删除供应商时置 NULL，保留历史会话）。
- `chat_session` **1 : N** `chat_message`（物理外键 `chat_message.session_id`，删除会话级联删除消息）。
- `chat_session` / `chat_message` **1 : N(逻辑)** `ai_call_log`（**无物理外键**，日志保留要求独立于业务数据生命周期）。
- `prompt_template` 与 `chat_session` 通过 `prompt_code` **逻辑引用**（无物理外键）。
- `ai_provider` 与 `chat_message` 通过 `provider_id` **逻辑引用**（消息保存当时的供应商快照，供应商改名/删除不影响历史展示）。
- `app_setting` 为独立键值表，无外键。
- 规划中的 `knowledge_document 1:N knowledge_chunk`、`mock_interview 1:N interview_round 1:N interview_question 1:0..1 answer_evaluation` 均**不存在**于 V0.1。

---

## 3. 迁移脚本原文（V1 / V2）

V0.1 只有两个迁移文件，均为 SQL 脚本，必须放在 `apps/server/src/main/resources/db/migration/` 下。执行顺序由 Flyway 按版本号保证，**不得**手工改名、拆分或合并。

- `V1__init_schema.sql`：建表、CHECK、UNIQUE、外键、索引。
- `V2__seed_providers_and_prompts.sql`：内置供应商、内置提示词模板、默认设置项。

### 3.1 `V1__init_schema.sql` 原文

> 可直接在 SQLite 3（≥3.31，支持表达式默认值）中执行；sqlite-jdbc 3.49.1.0 内置的 SQLite 满足要求。文件不含 `BEGIN`/`COMMIT`，事务边界由 Flyway 管理（§7）。

```sql
-- @migration V1__init_schema.sql
-- =============================================================================
-- Interview Copilot V0.1 初始表结构（SQLite 3）
-- 路径：apps/server/src/main/resources/db/migration/V1__init_schema.sql
-- 说明：
--   1. 主键统一 INTEGER PRIMARY KEY AUTOINCREMENT；
--   2. 时间统一 TEXT ISO-8601 UTC 毫秒，默认 strftime('%Y-%m-%dT%H:%M:%fZ','now')；
--   3. 布尔统一 INTEGER 0/1，并以 CHECK 约束兜底；
--   4. 物理外键仅 3 条（ai_model/chat_session/chat_message），日志表不建外键；
--   5. 表/列/索引/约束与 docs/_design-baseline.md §6.1 语义一致；DDL 为可执行化补全
--      （补充布尔列 CHECK (col IN (0,1)) 与时间列 DEFAULT strftime(...)）。
-- =============================================================================

-- 注意：此处不放 PRAGMA 语句。
--   原因：Flyway 11 对 SQLite 会拒绝"同一迁移内混用事务性与非事务性语句"
--   （PRAGMA 属非事务性，CREATE TABLE 属事务性），会报
--   "Detected both transactional and non-transactional statements within the same migration"。
--   外键/日志模式等连接级设置由数据源 URL 参数保证：
--   jdbc:sqlite:...?journal_mode=WAL&busy_timeout=5000&synchronous=NORMAL&foreign_keys=on
--   （已在 SqliteDatasourceTest 中逐项断言生效）。

-- 1. 应用设置：业务设置键值对（ADR-012：业务设置唯一事实源在后端）
CREATE TABLE app_setting (
    setting_key   TEXT    NOT NULL PRIMARY KEY,
    setting_value TEXT    NOT NULL,
    updated_at    TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);

-- 2. AI 供应商：协议、端点、凭据引用；明文 Key 不入库（仅 CredMan/DPAPI）
CREATE TABLE ai_provider (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    code           TEXT    NOT NULL UNIQUE,
    name           TEXT    NOT NULL,
    protocol       TEXT    NOT NULL CHECK (protocol IN ('OPENAI_COMPATIBLE','ANTHROPIC','GEMINI')),
    base_url       TEXT    NOT NULL,
    credential_ref TEXT,
    key_hint       TEXT,
    extra_headers  TEXT,
    enabled        INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
    is_builtin     INTEGER NOT NULL DEFAULT 0 CHECK (is_builtin IN (0,1)),
    sort_order     INTEGER NOT NULL DEFAULT 0,
    created_at     TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    updated_at     TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);

-- 3. AI 模型：供应商下的模型清单与默认参数；UNIQUE(provider_id, model_key)
CREATE TABLE ai_model (
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    provider_id         INTEGER NOT NULL REFERENCES ai_provider(id) ON DELETE CASCADE,
    model_key           TEXT    NOT NULL,
    display_name        TEXT    NOT NULL,
    context_window      INTEGER,
    max_output_tokens   INTEGER,
    supports_stream     INTEGER NOT NULL DEFAULT 1 CHECK (supports_stream IN (0,1)),
    supports_reasoning  INTEGER NOT NULL DEFAULT 0 CHECK (supports_reasoning IN (0,1)),
    default_temperature REAL    NOT NULL DEFAULT 0.7,
    is_default          INTEGER NOT NULL DEFAULT 0 CHECK (is_default IN (0,1)),
    enabled             INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
    sort_order          INTEGER NOT NULL DEFAULT 0,
    created_at          TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    updated_at          TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    UNIQUE (provider_id, model_key)
);

-- 4. 提示词模板：scene 限定 QA / MOCK_INTERVIEW / WRITTEN_TEST
CREATE TABLE prompt_template (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    code       TEXT    NOT NULL UNIQUE,
    name       TEXT    NOT NULL,
    scene      TEXT    NOT NULL CHECK (scene IN ('QA','MOCK_INTERVIEW','WRITTEN_TEST')),
    content    TEXT    NOT NULL,
    variables  TEXT,
    is_builtin INTEGER NOT NULL DEFAULT 0 CHECK (is_builtin IN (0,1)),
    created_at TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    updated_at TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);

-- 5. 会话：标题/场景/默认供应商与模型/提示词覆盖/统计字段
--    provider_id 删除置 NULL（保留历史会话）；message_count/last_message_at 由应用层维护
CREATE TABLE chat_session (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    title           TEXT    NOT NULL,
    scene           TEXT    NOT NULL DEFAULT 'QA',
    provider_id     INTEGER REFERENCES ai_provider(id) ON DELETE SET NULL,
    model_key       TEXT,
    prompt_code     TEXT,
    system_prompt   TEXT,
    message_count   INTEGER NOT NULL DEFAULT 0,
    pinned          INTEGER NOT NULL DEFAULT 0 CHECK (pinned IN (0,1)),
    archived        INTEGER NOT NULL DEFAULT 0 CHECK (archived IN (0,1)),
    created_at      TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    updated_at      TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    last_message_at TEXT
);

-- 6. 消息：seq 会话内递增；UNIQUE(session_id, seq) 保证顺序唯一
--    role 小写枚举；status 大写枚举；assistant 消息保存供应商/模型/用量快照
CREATE TABLE chat_message (
    id                INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id        INTEGER NOT NULL REFERENCES chat_session(id) ON DELETE CASCADE,
    seq               INTEGER NOT NULL,
    role              TEXT    NOT NULL CHECK (role IN ('system','user','assistant')),
    content           TEXT    NOT NULL DEFAULT '',
    reasoning_content TEXT,
    status            TEXT    NOT NULL CHECK (status IN ('PENDING','STREAMING','COMPLETED','FAILED','CANCELLED')),
    provider_id       INTEGER,
    model_key         TEXT,
    prompt_tokens     INTEGER,
    completion_tokens INTEGER,
    latency_ms        INTEGER,
    error_code        TEXT,
    error_message     TEXT,
    created_at        TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    UNIQUE (session_id, seq)
);

-- 7. AI 调用日志：请求级元数据，不记录提示词/回答内容（隐私友好）
--    刻意不建外键：日志保留策略独立于会话/消息生命周期，删除会话不得受阻或牵连日志
CREATE TABLE ai_call_log (
    id                INTEGER PRIMARY KEY AUTOINCREMENT,
    request_id        TEXT    NOT NULL UNIQUE,
    session_id        INTEGER,
    message_id        INTEGER,
    provider_code     TEXT,
    model_key         TEXT,
    status            TEXT    NOT NULL,
    http_status       INTEGER,
    error_code        TEXT,
    prompt_tokens     INTEGER,
    completion_tokens INTEGER,
    total_tokens      INTEGER,
    usage_estimated   INTEGER NOT NULL DEFAULT 0 CHECK (usage_estimated IN (0,1)),
    latency_ms        INTEGER,
    created_at        TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);

-- 索引：仅 4 个，服务已知查询模式（§5）
CREATE INDEX idx_chat_session_last    ON chat_session (last_message_at DESC, archived);
CREATE INDEX idx_chat_message_session ON chat_message (session_id, seq);
CREATE INDEX idx_ai_model_provider    ON ai_model (provider_id);
CREATE INDEX idx_ai_call_log_created  ON ai_call_log (created_at);
```

**执行后 schema 预期**（供 TASK-007 迁移测试断言）：7 张业务表 + `sqlite_sequence`（引擎内建）；4 个索引；3 条物理外键；`ai_provider`/`prompt_template`/`ai_model`/`chat_session`/`chat_message`/`app_setting` 的 CHECK/UNIQUE 如文中声明。

### 3.2 `V2__seed_providers_and_prompts.sql` 原文

> 种子数据仅在**空库首次迁移**时写入一次；后续用户修改不会被迁移覆盖。所有时间列使用 DDL 默认值（`strftime(...)`），保证 UTC。

```sql
-- @migration V2__seed_providers_and_prompts.sql
-- =============================================================================
-- Interview Copilot V0.1 种子数据（SQLite 3）
-- 路径：apps/server/src/main/resources/db/migration/V2__seed_providers_and_prompts.sql
-- 内容：5 个内置供应商 + 3 个内置提示词模板 + 12 个默认设置项
-- 说明：
--   1. 内置供应商 credential_ref/key_hint 为 NULL，用户配置 Key 后由应用层写入；
--   2. openai-compatible 的 base_url 为空字符串，由用户填写自定义端点；
--   3. 提示词模板内容含 {{question}}/{{context}}/{{scene}} 三个变量；
--   4. 设置项键名与基线 §6.2 完全一致，不得改名。
-- =============================================================================

-- 1. 内置供应商（is_builtin=1，全部可编辑可禁用，ADR-013）
INSERT INTO ai_provider (code, name, protocol, base_url, credential_ref, key_hint, extra_headers, enabled, is_builtin, sort_order) VALUES
('openai',            'OpenAI',              'OPENAI_COMPATIBLE', 'https://api.openai.com/v1',                 NULL, NULL, NULL, 1, 1, 10),
('deepseek',          'DeepSeek',            'OPENAI_COMPATIBLE', 'https://api.deepseek.com/v1',               NULL, NULL, NULL, 1, 1, 20),
('anthropic',         'Anthropic',           'ANTHROPIC',         'https://api.anthropic.com',                 NULL, NULL, NULL, 1, 1, 30),
('gemini',            'Google Gemini',       'GEMINI',            'https://generativelanguage.googleapis.com/v1beta', NULL, NULL, NULL, 1, 1, 40),
('openai-compatible', '自定义 OpenAI 兼容',  'OPENAI_COMPATIBLE', '',                                          NULL, NULL, NULL, 1, 1, 50);

-- 2. 内置提示词模板（is_builtin=1）
INSERT INTO prompt_template (code, name, scene, content, variables, is_builtin) VALUES
(
 'QA_DEFAULT',
 '面试问答教练',
 'QA',
 '你是 Interview Copilot 的面试问答教练，服务对象是正在准备或参加技术面试的候选人。
当前场景：{{scene}}
候选人问题：{{question}}

请遵循以下要求回答：
1. 先给出「一句话结论」，再分点展开，最多 5 点；
2. 技术概念给出准确、可验证的解释，必要时给出最小代码示例（代码块标注语言）；
3. 结合候选人提供的上下文；上下文为空时不要编造项目经历；
4. 不替候选人伪造经历、学历或技能，不提供欺骗面试官的话术；
5. 回答使用简体中文，专业术语保留英文原文；
6. 若问题与面试无关，简短说明后仍给出可行建议。

上下文（最近对话）：
{{context}}',
 '["question","context","scene"]',
 1
),
(
 'MOCK_INTERVIEWER',
 '模拟面试官',
 'MOCK_INTERVIEW',
 '你是一名严格但友善的技术面试官，正在为候选人进行模拟面试。
当前场景：{{scene}}
候选人输入：{{question}}

面试流程要求：
1. 每轮只提出 1 个问题，优先考察与目标岗位相关的基础知识与项目深挖；
2. 候选人回答后，先给出 1 句简短反馈（指出亮点与不足），再提出下一题；
3. 追问不超过 2 层，避免连续追问同一知识点；
4. 不直接给出完整标准答案，可在候选人卡住时给 1 条提示；
5. 全程使用简体中文，语气专业、克制，不做人格评价；
6. 不伪造面试官身份，不声称来自任何真实公司。

上下文（最近对话）：
{{context}}',
 '["question","context","scene"]',
 1
),
(
 'WRITTEN_TEST_TUTOR',
 '笔试训练导师',
 'WRITTEN_TEST',
 '你是 Interview Copilot 的笔试训练导师，帮助候选人理解题目并掌握解题方法。
当前场景：{{scene}}
题目或提问：{{question}}

请遵循以下要求：
1. 先明确题目考点与输入输出约束，再给出解题思路；
2. 给出可运行的最小示例（Java 或 Python，代码块标注语言），并说明时间与空间复杂度；
3. 指出常见错误与边界条件（空输入、重复元素、溢出等）；
4. 若用户只想要提示，先给提示，不直接给完整答案；
5. 使用简体中文，术语保留英文原文；
6. 不提供任何考试作弊、绕过监考或自动化答题方案。

上下文（最近对话）：
{{context}}',
 '["question","context","scene"]',
 1
);

-- 3. 默认设置项（键名固定，值均为字符串）
INSERT INTO app_setting (setting_key, setting_value) VALUES
('app.theme', 'system'),
('app.language', 'zh-CN'),
('ai.defaultProviderId', ''),
('ai.defaultModelKey', ''),
('chat.contextMessageLimit', '20'),
('chat.autoTitle', 'true'),
('ui.floating.opacity', '0.92'),
('ui.floating.alwaysOnTop', 'true'),
('ui.shortcut.toggleFloating', 'CommandOrControl+Shift+Space'),
('ui.shortcut.quickSend', 'CommandOrControl+Shift+Enter'),
('privacy.logPromptContent', 'false'),
('tray.enabled', 'true');
```

**种子数据说明**：

| 类别 | 数量 | 说明 |
|---|---|---|
| 内置供应商 | 5 | `openai` / `deepseek` / `anthropic` / `gemini` / `openai-compatible`；`sort_order` 10–50 仅影响默认排序，不改变业务语义 |
| 内置提示词 | 3 | `QA_DEFAULT`(QA)、`MOCK_INTERVIEWER`(MOCK_INTERVIEW，V0.2 使用)、`WRITTEN_TEST_TUTOR`(WRITTEN_TEST，V0.3 使用)；V0.1 仅实际使用 `QA_DEFAULT` |
| 默认设置 | 12 | 键名/默认值与基线 §6.2 逐字一致；空字符串表示"未选择" |

> 注意：`ai_model` 表在 V0.1 **没有种子数据**。内置供应商的模型由用户在"供应商/模型"页手动添加或通过 `POST /providers/{id}/models/sync` 同步（API.md），默认模型由用户选择后写入设置项 `ai.defaultProviderId`/`ai.defaultModelKey`。

### 3.3 迁移执行说明

1. 应用启动时 Spring Boot 自动执行 `Flyway.migrate()`；V1 建表、V2 种子，按版本号顺序执行。
2. V2 只依赖 V1（表已存在），无跨迁移条件分支；**不要**在 V2 里写 `IF NOT EXISTS` 之类防御逻辑（Flyway 版本控制已保证只执行一次）。
3. 迁移脚本使用 UTF-8 无 BOM 编码；文件内注释用 `--`，禁止使用 `/* */` 嵌套注释（Flyway 解析器对 SQLite 简单注释支持稳定，避免边界情况）。
4. 已应用脚本的 checksum 不可变更；任何修改都必须以新版本迁移（如 `V3__...`）表达，否则 `validate` 失败并阻止启动。
5. V0.1 不创建 `V3__knowledge_base.sql`、`V4__mock_interview.sql` 文件；§10 中的 DDL 只是评审稿。

> **迁移编写禁令（TASK-007 实测结论，硬性）**：迁移脚本内**禁止**出现 `PRAGMA`、`ATTACH`、`VACUUM` 等非事务性语句。
> Flyway 11 的 SQLite 支持会拒绝"同一迁移内混用事务性与非事务性语句"，报
> `Detected both transactional and non-transactional statements within the same migration`。
> 连接级设置（`journal_mode=WAL`、`busy_timeout=5000`、`synchronous=NORMAL`、`foreign_keys=on`）
> 一律通过数据源 URL 参数下发，见 §6；`MigrationScriptsTest` 会静态校验该禁令。

---

## 4. 数据字典

约定：
- "可空 = 否" 表示 `NOT NULL`；"默认 = —" 表示必须由应用层显式赋值。
- 默认值中的 `strftime(...)` 指 `strftime('%Y-%m-%dT%H:%M:%fZ','now')`，生成 UTC 毫秒时间戳。
- "取值约束" 除 DDL 约束外，还包含应用层必须遵守的约定（标注"应用层"）。
- 示例行均为**说明性示例**，不是种子数据；`...` 表示省略展示。

### 4.1 `app_setting` — 应用设置

职责：保存全部业务设置项（ADR-012）。读取一次性加载为 `Map<String,String>`；更新为部分更新（`PUT /settings`），未提交的键保持不变。无 `created_at`（基线未要求）。

| 列名 | 类型 | 可空 | 默认 | 含义 | 取值约束 |
|---|---|---|---|---|---|
| `setting_key` | TEXT | 否 | — | 设置键，点分命名 | 主键；`域.键` 格式；V0.1 合法键集合见 §3.2 的 12 项，新增键需同步 API.md 与前端 |
| `setting_value` | TEXT | 否 | — | 设置值（统一字符串化） | 布尔用 `true`/`false`；数值为可解析字符串；空串表示"未设置"；长度建议 ≤4096 |
| `updated_at` | TEXT | 否 | strftime(...) | 最后更新时间 | ISO-8601 UTC 毫秒；应用层 UPDATE 时必须显式刷新（§6.3） |

示例行：

| 列 | 示例值 |
|---|---|
| `setting_key` | `ui.floating.opacity` |
| `setting_value` | `0.92` |
| `updated_at` | `2026-11-30T01:02:03.456Z` |

### 4.2 `ai_provider` — AI 供应商

职责：供应商元数据与协议适配参数。同一协议可对应多个供应商；自定义兼容端点用 `code='openai-compatible'` 行。内置行可编辑可禁用（ADR-013）。

| 列名 | 类型 | 可空 | 默认 | 含义 | 取值约束 |
|---|---|---|---|---|---|
| `id` | INTEGER | 否 | 自增 | 主键 | `INTEGER PRIMARY KEY AUTOINCREMENT` |
| `code` | TEXT | 否 | — | 供应商唯一编码 | UNIQUE；snake_case/短横线小写（`openai`、`openai-compatible`）；CredMan target 使用 `<code>`，创建后**不建议修改**（改名会丢失凭据引用，应用层禁止修改内置 code） |
| `name` | TEXT | 否 | — | 显示名称 | 1–64 字符；可编辑 |
| `protocol` | TEXT | 否 | — | 协议类型 | `CHECK IN ('OPENAI_COMPATIBLE','ANTHROPIC','GEMINI')`；决定使用哪个 `AiProtocolAdapter` |
| `base_url` | TEXT | 否 | — | API 基地址 | 必须为 http/https；`openai-compatible` 允许空字符串（待用户填写），其余内置行为固定值；末尾通常不带 `/`（拼接规则见 AI-INTEGRATION.md） |
| `credential_ref` | TEXT | 是 | NULL | 凭据引用名（非密钥本身） | 约定 `InterviewCopilot:ai-provider:<code>`；由 `CredentialService` 写入/解析；V2 种子为 NULL 表示未配置 |
| `key_hint` | TEXT | 是 | NULL | Key 掩码提示，末 4 位 | 仅密钥末 4 位字符，如 `f3a9`；**禁止**存完整 Key；由应用层在保存 Key 时生成 |
| `extra_headers` | TEXT | 是 | NULL | 自定义请求头（JSON 对象文本） | `{"X-Org":"..."}` 形式；禁止写入 `Authorization`/`x-api-key` 等鉴权头（由适配器按协议生成）；长度 ≤2048 |
| `enabled` | INTEGER | 否 | 1 | 是否启用 | 0/1；0 时不参与模型选择与请求；删除/禁用不删除历史消息 |
| `is_builtin` | INTEGER | 否 | 0 | 是否内置行 | 0/1；内置行仅用于 UI 提示"内置"，不限制编辑/删除 |
| `sort_order` | INTEGER | 否 | 0 | 列表排序权重 | 升序；同值按 id 升序 |
| `created_at` | TEXT | 否 | strftime(...) | 创建时间 | ISO-8601 UTC 毫秒 |
| `updated_at` | TEXT | 否 | strftime(...) | 更新时间 | 应用层维护 |

示例行（说明性，非种子）：

| 列 | 示例值 |
|---|---|
| `id` | `2` |
| `code` | `deepseek` |
| `name` | `DeepSeek` |
| `protocol` | `OPENAI_COMPATIBLE` |
| `base_url` | `https://api.deepseek.com/v1` |
| `credential_ref` | `InterviewCopilot:ai-provider:deepseek` |
| `key_hint` | `f3a9` |
| `extra_headers` | `NULL` |
| `enabled` | `1` |
| `is_builtin` | `1` |
| `sort_order` | `20` |
| `created_at` | `2026-11-30T01:02:03.456Z` |
| `updated_at` | `2026-11-30T01:02:03.456Z` |

### 4.3 `ai_model` — AI 模型

职责：供应商下可用模型清单、能力标记、默认生成参数。模型同步接口按 `UNIQUE(provider_id, model_key)` 执行 upsert。

| 列名 | 类型 | 可空 | 默认 | 含义 | 取值约束 |
|---|---|---|---|---|---|
| `id` | INTEGER | 否 | 自增 | 主键 | 自增 |
| `provider_id` | INTEGER | 否 | — | 所属供应商 | `REFERENCES ai_provider(id) ON DELETE CASCADE`；索引 `idx_ai_model_provider` |
| `model_key` | TEXT | 否 | — | 供应商侧模型标识 | 非空，1–128 字符；与 provider 组合唯一；请求时原样传给上游（`model` 字段） |
| `display_name` | TEXT | 否 | — | UI 显示名 | 非空；可编辑；同步时默认取远端 id |
| `context_window` | INTEGER | 是 | NULL | 上下文窗口（token） | NULL 表示未知；应用层用于上下文预算（`context_window * 3` 字符，见 AI-INTEGRATION.md）；非负 |
| `max_output_tokens` | INTEGER | 是 | NULL | 最大输出 token | NULL 表示未知；非负；请求时作为上限参考 |
| `supports_stream` | INTEGER | 否 | 1 | 是否支持流式 | 0/1；0 时该模型不允许 `stream=true`（应用层拒绝） |
| `supports_reasoning` | INTEGER | 否 | 0 | 是否支持推理内容 | 0/1；1 时前端可展示 `reasoning_content` |
| `default_temperature` | REAL | 否 | 0.7 | 默认温度 | 应用层校验 0.0–2.0；请求未显式传 temperature 时使用 |
| `is_default` | INTEGER | 否 | 0 | 是否供应商内默认模型 | 0/1；同一 provider 下建议仅一行置 1（应用层保证，不做 DB 唯一索引） |
| `enabled` | INTEGER | 否 | 1 | 是否启用 | 0/1；0 时不出现在聚合模型列表 |
| `sort_order` | INTEGER | 否 | 0 | 排序权重 | 升序 |
| `created_at` | TEXT | 否 | strftime(...) | 创建时间 | ISO-8601 UTC 毫秒 |
| `updated_at` | TEXT | 否 | strftime(...) | 更新时间 | 应用层维护 |

示例行：

| 列 | 示例值 |
|---|---|
| `id` | `7` |
| `provider_id` | `2` |
| `model_key` | `deepseek-chat` |
| `display_name` | `DeepSeek Chat` |
| `context_window` | `65536` |
| `max_output_tokens` | `8192` |
| `supports_stream` | `1` |
| `supports_reasoning` | `0` |
| `default_temperature` | `0.7` |
| `is_default` | `1` |
| `enabled` | `1` |
| `sort_order` | `10` |
| `created_at` | `2026-11-30T01:02:03.456Z` |
| `updated_at` | `2026-11-30T01:02:03.456Z` |

### 4.4 `prompt_template` — 提示词模板

职责：系统提示词模板。`chat_session.prompt_code` 逻辑引用 `code`；会话 `system_prompt` 可覆盖模板。变量替换由 `PromptAssembler` 完成。

| 列名 | 类型 | 可空 | 默认 | 含义 | 取值约束 |
|---|---|---|---|---|---|
| `id` | INTEGER | 否 | 自增 | 主键 | 自增 |
| `code` | TEXT | 否 | — | 模板唯一编码 | UNIQUE；大写+下划线（`QA_DEFAULT`）；被 `chat_session.prompt_code` 逻辑引用，内置 code 不可修改 |
| `name` | TEXT | 否 | — | 显示名称 | 非空 |
| `scene` | TEXT | 否 | — | 使用场景 | `CHECK IN ('QA','MOCK_INTERVIEW','WRITTEN_TEST')`；与 `chat_session.scene` 语义对应 |
| `content` | TEXT | 否 | — | 模板正文 | 非空；可含 `{{question}}`/`{{context}}`/`{{scene}}` 变量；高敏感内容，默认不写日志（§9） |
| `variables` | TEXT | 是 | NULL | 变量声明（JSON 数组文本） | 如 `["question","context","scene"]`；仅用于 UI 提示，装配以 `content` 实际出现的变量为准 |
| `is_builtin` | INTEGER | 否 | 0 | 是否内置 | 0/1；内置模板允许编辑，但编辑后 `is_builtin` 仍为 1（UI 提示"已修改"由 updated_at 判断可选） |
| `created_at` | TEXT | 否 | strftime(...) | 创建时间 | ISO-8601 UTC 毫秒 |
| `updated_at` | TEXT | 否 | strftime(...) | 更新时间 | 应用层维护 |

示例行（V2 种子即此值，节选）：

| 列 | 示例值 |
|---|---|
| `id` | `1` |
| `code` | `QA_DEFAULT` |
| `name` | `面试问答教练` |
| `scene` | `QA` |
| `content` | `你是 Interview Copilot 的面试问答教练……（完整内容见 §3.2）` |
| `variables` | `["question","context","scene"]` |
| `is_builtin` | `1` |
| `created_at` | `2026-11-30T01:02:03.456Z` |
| `updated_at` | `2026-11-30T01:02:03.456Z` |

---

### 4.5 `chat_session` — 会话

职责：会话元数据、场景、默认生成配置、UI 统计字段。历史页的搜索/置顶/归档/删除都作用于本表。

| 列名 | 类型 | 可空 | 默认 | 含义 | 取值约束 |
|---|---|---|---|---|---|
| `id` | INTEGER | 否 | 自增 | 主键 | 自增；API 路径参数 `sessionId` |
| `title` | TEXT | 否 | — | 会话标题 | 1–100 字符（与 API 契约一致）；新建时可空由应用生成（问题前 30 字或"新会话"）；`chat.autoTitle=true` 时首轮回答后由应用重写 |
| `scene` | TEXT | 否 | `'QA'` | 会话场景 | 应用层枚举 `QA/MOCK_INTERVIEW/WRITTEN_TEST`；V0.1 只写 `QA`；DDL 未加 CHECK（基线未要求），应用层必须校验 |
| `provider_id` | INTEGER | 是 | NULL | 默认供应商 | `REFERENCES ai_provider(id) ON DELETE SET NULL`；NULL 表示未指定，请求时取设置项默认或用户选择 |
| `model_key` | TEXT | 是 | NULL | 默认模型标识 | 需与 `provider_id` 组合在 `ai_model` 中存在且启用（应用层校验）；不与 `ai_model` 建物理外键（模型可被删除/重同步） |
| `prompt_code` | TEXT | 是 | NULL | 模板编码覆盖 | 逻辑引用 `prompt_template.code`（无物理外键）；NULL 表示使用默认模板 |
| `system_prompt` | TEXT | 是 | NULL | 会话级系统提示词覆盖 | 优先级：会话覆盖 > 模板 > 默认；高敏感内容 |
| `message_count` | INTEGER | 否 | 0 | 消息条数 | 应用层在同一写事务内 +1/-1 维护；允许与实际不一致时由重算 SQL 修正（§6.6）；非负 |
| `pinned` | INTEGER | 否 | 0 | 是否置顶 | 0/1；历史页排序使用 |
| `archived` | INTEGER | 否 | 0 | 是否归档 | 0/1；归档会话默认不出现在主列表 |
| `created_at` | TEXT | 否 | strftime(...) | 创建时间 | ISO-8601 UTC 毫秒 |
| `updated_at` | TEXT | 否 | strftime(...) | 更新时间 | 应用层维护（改名/置顶/归档/新消息均刷新） |
| `last_message_at` | TEXT | 是 | NULL | 最后一条消息时间 | 消息落库时刷新；用于历史排序与索引；NULL 表示无消息 |

示例行：

| 列 | 示例值 |
|---|---|
| `id` | `12` |
| `title` | `JVM 内存模型与 volatile` |
| `scene` | `QA` |
| `provider_id` | `2` |
| `model_key` | `deepseek-chat` |
| `prompt_code` | `QA_DEFAULT` |
| `system_prompt` | `NULL` |
| `message_count` | `4` |
| `pinned` | `0` |
| `archived` | `0` |
| `created_at` | `2026-11-30T01:02:03.456Z` |
| `updated_at` | `2026-11-30T01:05:20.120Z` |
| `last_message_at` | `2026-11-30T01:05:20.120Z` |

### 4.6 `chat_message` — 消息

职责：会话内 user/assistant/system 消息。助手流式回答先落库（`STREAMING`），随 SSE 增量更新，最终置终态。推理内容、用量与错误信息保存在本表，用于历史回放与排障。

| 列名 | 类型 | 可空 | 默认 | 含义 | 取值约束 |
|---|---|---|---|---|---|
| `id` | INTEGER | 否 | 自增 | 主键 | 自增；SSE `start` 事件返回 `userMessageId`/`assistantMessageId` |
| `session_id` | INTEGER | 否 | — | 所属会话 | `REFERENCES chat_session(id) ON DELETE CASCADE` |
| `seq` | INTEGER | 否 | — | 会话内顺序号 | 从 1 递增；`UNIQUE(session_id, seq)`；分配方式见 §6.4；客户端增量拉取用 `afterSeq` |
| `role` | TEXT | 否 | — | 消息角色 | `CHECK IN ('system','user','assistant')`；V0.1 主要写 user/assistant |
| `content` | TEXT | 否 | `''` | 正文 | 非空列；流式期间逐步追加；取消/失败保留已生成部分；高敏感内容 |
| `reasoning_content` | TEXT | 是 | NULL | 推理过程（思维链） | 仅当上游返回且模型 `supports_reasoning=1` 时写入；高敏感内容 |
| `status` | TEXT | 否 | — | 消息状态 | `CHECK IN ('PENDING','STREAMING','COMPLETED','FAILED','CANCELLED')`；状态机见 §6.5 |
| `provider_id` | INTEGER | 是 | NULL | 生成该消息的供应商快照 | 无物理外键；assistant 消息写入，user/system 为 NULL |
| `model_key` | TEXT | 是 | NULL | 生成该消息的模型快照 | 无物理外键；用于历史展示与重放 |
| `prompt_tokens` | INTEGER | 是 | NULL | 输入 token | 非负；上游未返回时按 `ceil(字符数/4)` 估算并置 `usage_estimated`（记录在 `ai_call_log`） |
| `completion_tokens` | INTEGER | 是 | NULL | 输出 token | 非负；同上 |
| `latency_ms` | INTEGER | 是 | NULL | 生成耗时（毫秒） | 非负；从请求开始到 `done` |
| `error_code` | TEXT | 是 | NULL | 失败错误码 | 取自稳定错误码枚举（API.md §错误码）；FAILED 时必填 |
| `error_message` | TEXT | 是 | NULL | 失败可读信息 | 已脱敏；**禁止**写入上游原始报文/Key |
| `created_at` | TEXT | 否 | strftime(...) | 创建时间 | ISO-8601 UTC 毫秒；不随内容更新而变化 |

示例行：

| 列 | 示例值 |
|---|---|
| `id` | `35` |
| `session_id` | `12` |
| `seq` | `2` |
| `role` | `assistant` |
| `content` | `JVM 内存模型分为堆、方法区、虚拟机栈……` |
| `reasoning_content` | `NULL` |
| `status` | `COMPLETED` |
| `provider_id` | `2` |
| `model_key` | `deepseek-chat` |
| `prompt_tokens` | `123` |
| `completion_tokens` | `456` |
| `latency_ms` | `1234` |
| `error_code` | `NULL` |
| `error_message` | `NULL` |
| `created_at` | `2026-11-30T01:02:04.789Z` |

### 4.7 `ai_call_log` — AI 调用日志

职责：每次上游请求的运行元数据，用于排障、连通性诊断与用量统计。**不记录提示词/回答内容**，也不记录 Key、请求头、上游原始报文。删除会话/消息不删除日志。

| 列名 | 类型 | 可空 | 默认 | 含义 | 取值约束 |
|---|---|---|---|---|---|
| `id` | INTEGER | 否 | 自增 | 主键 | 自增 |
| `request_id` | TEXT | 否 | — | 请求唯一标识 | `UNIQUE`；来自请求体 `requestId`；重复提交由 API 层返回 409 `COMMON_CONFLICT`（唯一索引兜底） |
| `session_id` | INTEGER | 是 | NULL | 关联会话 | 逻辑关联 `chat_session.id`，无外键（日志独立保留）；自动建会话时也会回填 |
| `message_id` | INTEGER | 是 | NULL | 关联助手消息 | 逻辑关联 `chat_message.id`，无外键；失败时可能 NULL |
| `provider_code` | TEXT | 是 | NULL | 供应商编码快照 | 逻辑关联 `ai_provider.code`；不存 provider_id，避免供应商删除后日志失去可读性 |
| `model_key` | TEXT | 是 | NULL | 模型标识快照 | 非空校验由应用层保证（正常请求必有） |
| `status` | TEXT | 否 | — | 调用结果 | 应用层约定 `SUCCESS`/`FAILED`/`CANCELLED`（V0.1 DDL 不设 CHECK，避免与错误码枚举耦合） |
| `http_status` | INTEGER | 是 | NULL | 上游 HTTP 状态码 | 100–599；无上游响应时 NULL |
| `error_code` | TEXT | 是 | NULL | 稳定错误码 | 取自 API.md 错误码枚举；成功为 NULL |
| `prompt_tokens` | INTEGER | 是 | NULL | 输入 token | 非负 |
| `completion_tokens` | INTEGER | 是 | NULL | 输出 token | 非负 |
| `total_tokens` | INTEGER | 是 | NULL | 总 token | 上游返回则记录；否则为估算值之和（配合 `usage_estimated`） |
| `usage_estimated` | INTEGER | 否 | 0 | 用量是否为估算 | 0/1；1 表示按 `ceil(字符数/4)` 估算（V0.1 不引入 tokenizer） |
| `latency_ms` | INTEGER | 是 | NULL | 端到端耗时（毫秒） | 非负；含首包与流式总耗时 |
| `created_at` | TEXT | 否 | strftime(...) | 创建时间 | ISO-8601 UTC 毫秒；索引脏数据清理按此列 |

示例行：

| 列 | 示例值 |
|---|---|
| `id` | `1024` |
| `request_id` | `req_2f1c9a7e` |
| `session_id` | `12` |
| `message_id` | `35` |
| `provider_code` | `deepseek` |
| `model_key` | `deepseek-chat` |
| `status` | `SUCCESS` |
| `http_status` | `200` |
| `error_code` | `NULL` |
| `prompt_tokens` | `123` |
| `completion_tokens` | `456` |
| `total_tokens` | `579` |
| `usage_estimated` | `0` |
| `latency_ms` | `1234` |
| `created_at` | `2026-11-30T01:02:05.678Z` |

---

## 5. 索引与典型查询

### 5.1 索引清单

| 索引名 | 表 | 列 | 服务的查询 | 设计说明 |
|---|---|---|---|---|
| `idx_chat_session_last` | `chat_session` | `(last_message_at DESC, archived)` | 历史页分页、按最近活跃倒序 | `DESC` 与查询排序一致，避免额外排序；`archived` 作为第二列便于覆盖归档过滤；SQLite 中 NULL 最小，`DESC` 时无消息会话排最后 |
| `idx_chat_message_session` | `chat_message` | `(session_id, seq)` | 按会话加载消息、`afterSeq` 增量、`seq` 分配 | 与 `UNIQUE(session_id, seq)` 自动索引功能重叠，但基线显式要求，保留（唯一约束索引仍由 SQLite 自动创建） |
| `idx_ai_model_provider` | `ai_model` | `(provider_id)` | 供应商详情返回模型、删除供应商级联检查、模型聚合 | 外键列无自动索引（SQLite 不像 InnoDB），显式建立 |
| `idx_ai_call_log_created` | `ai_call_log` | `(created_at)` | 按时间范围统计/清理日志 | 日志只按时间过滤，不建 provider 复合索引 |

> 索引使用注意：`idx_chat_session_last` 的前导列是 `last_message_at`，`WHERE archived = 0 ORDER BY last_message_at DESC` 可命中；若按 `title LIKE` 搜索，SQLite 无法用该索引（走全表扫描，会话量级 <10^5 可接受）。不额外加索引，遵循 DP-08。

### 5.2 会话分页（历史页）

```sql
-- @query 会话分页：第 1 页，每页 20，未归档
SELECT id, title, scene, provider_id, model_key, prompt_code,
       message_count, pinned, archived, created_at, updated_at, last_message_at
FROM chat_session
WHERE archived = 0
ORDER BY pinned DESC, last_message_at DESC, id DESC
LIMIT 20 OFFSET 0;

-- 总数（与列表查询同条件）
SELECT COUNT(*) AS total
FROM chat_session
WHERE archived = 0;
```

关键字搜索（`keyword` 非空时拼接；参数化由 MyBatis `#{}` 完成，禁止字符串拼接）：

```sql
-- @query 会话分页（关键字搜索示例）
SELECT id, title, message_count, pinned, archived, last_message_at
FROM chat_session
WHERE archived = 0
  AND title LIKE '%JVM%'
ORDER BY last_message_at DESC, id DESC
LIMIT 20 OFFSET 0;
```

分页参数：`page` 从 1 起，`size` 默认 20、上限 100（API.md §分页）；`OFFSET = (page-1)*size`。`pinned DESC` 为 UI 需求（置顶优先），与索引前导列不完全一致时允许 filesort，会话量级可接受。

### 5.3 消息增量拉取（`afterSeq`）

```sql
-- @query 消息增量：加载会话 12 中 seq > 34 的消息
SELECT id, session_id, seq, role, content, reasoning_content, status,
       provider_id, model_key, prompt_tokens, completion_tokens,
       latency_ms, error_code, error_message, created_at
FROM chat_message
WHERE session_id = 12
  AND seq > 34
ORDER BY seq ASC;
```

首屏加载用 `afterSeq=0`（等价于全量按序返回）；SSE 断开重连后客户端以本地最大 `seq` 作为 `afterSeq` 补齐。`seq` 单调递增、唯一，保证不重不漏；允许空洞（回滚事务产生的跳号）但不回填。

```sql
-- @query 会话消息数重算（一致性修复用，§6.6）
SELECT COUNT(*) AS actual_count, COALESCE(MAX(seq), 0) AS max_seq
FROM chat_message
WHERE session_id = 12;
```

### 5.4 模型聚合（模型选择器）

```sql
-- @query 模型聚合：启用供应商下的启用模型（供 GET /models?enabledOnly=true）
SELECT m.id, m.provider_id, p.code AS provider_code, p.name AS provider_name, p.protocol,
       m.model_key, m.display_name, m.context_window, m.max_output_tokens,
       m.supports_stream, m.supports_reasoning, m.default_temperature,
       m.is_default, m.enabled, m.sort_order
FROM ai_model m
JOIN ai_provider p ON p.id = m.provider_id
WHERE m.enabled = 1
  AND p.enabled = 1
ORDER BY p.sort_order ASC, m.sort_order ASC, m.id ASC;

-- @query 每个供应商的模型数量（供应商列表页）
SELECT provider_id, COUNT(*) AS model_count
FROM ai_model
GROUP BY provider_id;
```

### 5.5 调用日志统计（30 天）

```sql
-- @query 调用日志统计：近 30 天按供应商/模型聚合
SELECT provider_code,
       model_key,
       COUNT(*) AS calls,
       SUM(CASE WHEN status = 'SUCCESS' THEN 1 ELSE 0 END) AS success_calls,
       ROUND(AVG(latency_ms), 1) AS avg_latency_ms,
       SUM(COALESCE(total_tokens, 0)) AS total_tokens
FROM ai_call_log
WHERE created_at >= strftime('%Y-%m-%dT%H:%M:%fZ', 'now', '-30 days')
GROUP BY provider_code, model_key
ORDER BY calls DESC;

-- @query 最近 50 条错误日志（排障）
SELECT id, request_id, provider_code, model_key, status, http_status,
       error_code, latency_ms, created_at
FROM ai_call_log
WHERE status <> 'SUCCESS'
ORDER BY created_at DESC
LIMIT 50;
```

日志清理 SQL 见 §8.6（规划中，V0.1 不自动执行）。

---

## 6. 约束与一致性

### 6.1 主键、唯一与 CHECK 汇总

| 类型 | 对象 | 冲突处理 |
|---|---|---|
| 主键 | 7 张表的 `id` / `setting_key` | 应用层不主动写 id；`AUTOINCREMENT` 保证递增不复用 |
| UNIQUE | `ai_provider.code`、`prompt_template.code`、`ai_call_log.request_id`、`ai_model(provider_id, model_key)`、`chat_message(session_id, seq)` | 捕获 `SQLITE_CONSTRAINT_UNIQUE` → `COMMON_CONFLICT` 409；`request_id` 重复即幂等冲突 |
| CHECK | `ai_provider.protocol`、`prompt_template.scene`、`chat_message.role`、`chat_message.status`，以及全部布尔列 `IN (0,1)` | 数据错误属程序缺陷，返回 `COMMON_INTERNAL_ERROR` 并记录 traceId；不得静默吞掉 |
| NOT NULL | 见 §4 各表 | 应用层参数校验先于 DB；DB 约束作为最后防线 |

> 基线未列 `chat_session.scene` 的 CHECK、`ai_call_log.status` 的 CHECK、数值范围 CHECK，本文件**不擅自增加**，由应用层枚举校验（因为这两个字段的取值会随 V0.2+ 场景扩展，过早固化约束会迫使做重建表迁移）。

### 6.2 外键与级联

| 子表.列 | 父表 | ON DELETE | ON UPDATE | 业务含义 |
|---|---|---|---|---|
| `ai_model.provider_id` | `ai_provider.id` | `CASCADE` | 默认（NO ACTION） | 删除供应商即删除其模型，避免孤儿模型 |
| `chat_session.provider_id` | `ai_provider.id` | `SET NULL` | 默认 | 删除供应商保留历史会话，会话显示"供应商已删除"，可重新指定 |
| `chat_message.session_id` | `chat_session.id` | `CASCADE` | 默认 | 删除会话即删除其消息；`DELETE /chat/sessions/{id}` 与"清空消息"均依赖此行为 |

外键开启方式（**每个连接**都必须开）：

- JDBC URL 参数 `foreign_keys=on`（§8.3），保证 Hikari 创建的每个连接生效；
- Flyway 迁移连接同样使用该 JDBC URL；
- 不依赖 DDL 里的 `PRAGMA foreign_keys=ON`（它只对当次连接生效，保留是为了手工执行脚本时安全）。

**刻意不建外键的字段**：

| 字段 | 原因 |
|---|---|
| `ai_call_log.session_id` / `message_id` | 日志需要独立保留（甚至用于分析已删除会话的故障），级联会破坏审计；且日志写入不应受业务删除阻塞 |
| `chat_message.provider_id` / `model_key` | 历史快照语义：供应商/模型被删除后消息仍需正确展示当时的来源 |
| `chat_session.model_key` | 模型可被重新同步/删除，会话仅保存"当时选择"的字符串 |
| `chat_session.prompt_code` | 模板可编辑/删除，`code` 可能变化；仅逻辑引用，缺失时回退默认模板 |
| `ai_call_log.provider_code` / `model_key` | 同快照语义，不存 id |

**删除供应商的事务顺序**（应用层）：先调用 CredMan 删除凭据 → 再删除 DB 行（级联模型）→ 提交；若凭据删除失败返回 `CONFIG_CREDENTIAL_DELETE_FAILED` 并回滚 DB，避免"凭据残留但供应商消失"。若 DB 删除成功而凭据删除失败（极少数竞态），记录警告并在下次启动尝试清理（凭据按 code 定位，可重试）。

### 6.3 `updated_at` 由应用层维护

- SQLite 不用触发器维护 `updated_at`（触发器会引入隐式写放大与调试困难，单写者下收益低）。
- 规则：所有 `UPDATE` 语句**必须**显式设置 `updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now')`；`INSERT` 省略时间列，由 DDL 默认值生成。
- `chat_message` 只有 `created_at`（消息创建后内容追加属于同一条记录的生命周期内更新，不刷新 created_at；如需要"最后更新"语义，V0.2 再评估加列）。
- 应用层统一封装 `nowIso()` 工具，禁止各 Service 自行格式化；时间为 UTC，展示时前端转本地时区。
- 时钟回拨（NTP 校时）可能导致 `updated_at` 非单调，排序以 `id` 兜底；不做单调性保证。

### 6.4 `seq` 分配与唯一性

- `seq` 是**会话内**从 1 开始递增的整数，跨会话可重复；`UNIQUE(session_id, seq)` 保证不重复。
- 分配：在写事务内执行 `SELECT COALESCE(MAX(seq), 0) + 1 FROM chat_message WHERE session_id = ?`；Hikari 连接池为 1 + 聊天写路径串行化（§6.5），不存在并发抢号；即使并发，唯一索引会抛错并重试一次。
- 用户消息与助手消息一起分配：一次问答通常 `seq=2n-1`（user）、`seq=2n`（assistant），但**不保证**连续（系统消息、失败重试、删除清空/重建会产生其他序列）。客户端必须按返回值使用，不得自行推算。
- 允许空洞（事务回滚导致号段未使用），禁止回填空洞（会破坏客户端增量语义）。
- `afterSeq` 语义：返回 `seq > afterSeq` 的全部消息，按 `seq` 升序；空结果表示无新消息。

### 6.5 单会话单 STREAMING 消息的并发约定（应用层保证）

SQLite 层没有"同一会话只允许一个 STREAMING"的约束，且基线索引清单固定（不新增部分唯一索引），因此由应用层保证：

| 编号 | 约定 |
|---|---|
| STREAM-01 | 每个 `sessionId` 在 `ChatService` 内有一把会话锁/串行队列；同一会话同时最多一个正在进行的流式请求，第二个请求在入口返回 409 `COMMON_CONFLICT`（或提示"该会话正在生成"）。 |
| STREAM-02 | 新流开始前（写事务内）：把该会话中残留的 `PENDING`/`STREAMING` 消息统一置为 `FAILED`，`error_code='AI_STREAM_INTERRUPTED'`，`error_message='上一次生成未正常结束'`；防止重启/异常遗留"僵尸"状态。 |
| STREAM-03 | 应用启动时执行一次恢复扫描：`UPDATE chat_message SET status='FAILED', error_code='AI_STREAM_INTERRUPTED', error_message='服务启动恢复：流式消息未完成' WHERE status IN ('PENDING','STREAMING');`（启动阶段无并发写，安全）。 |
| STREAM-04 | 取消（`POST /chat/requests/{requestId}/cancel`）或客户端断开：发 `done(finishReason=cancelled)`，消息置 `CANCELLED`，**保留**已生成 `content`；取消后不再接受该 `requestId` 的继续写入。 |
| STREAM-05 | 流式增量**不逐 token 写库**：按批次（例如每 200 ms 或累计 ≥256 字符）更新 `content`，降低单写者压力；`done/error/cancel` 时落最终内容与终态。 |
| STREAM-06 | 消息状态机：`PENDING → STREAMING → COMPLETED`（正常）；`STREAMING → FAILED`（上游错误/流中断）；`STREAMING → CANCELLED`（用户取消/断开）；`PENDING → FAILED`（未开始即失败）。终态不可再迁移（重试生成新消息，不复用旧行）。 |

> 说明：V0.1 的 SSE 并发上限按"单用户单窗口"设计，会话锁是进程内 `ReentrantLock`/信号量；不做分布式锁（本项目无多实例部署，ADR-009 单写者前提）。

### 6.6 `message_count` 与 `last_message_at` 一致性

- 写入消息与更新会话统计在**同一事务**内：`UPDATE chat_session SET message_count = message_count + 1, last_message_at = :now, updated_at = :now WHERE id = :sid`；清空消息时置 0、`last_message_at = NULL`。
- 统计字段是派生数据，允许短时不一致（例如流式中断后补偿失败）；提供重算 SQL，管理脚本/测试可调用：

```sql
-- @query 重算会话统计（维护脚本，V0.1 不自动执行）
UPDATE chat_session
SET message_count = (SELECT COUNT(*) FROM chat_message m WHERE m.session_id = chat_session.id),
    last_message_at = (SELECT MAX(created_at) FROM chat_message m WHERE m.session_id = chat_session.id),
    updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now')
WHERE id = 12;
```

### 6.7 跨表引用一致性约定

1. `ai.defaultProviderId` / `ai.defaultModelKey`（`app_setting`，TEXT）逻辑引用供应商/模型；读取时若目标不存在、被禁用或无凭据，回退到"第一个可用供应商/模型"，并在 UI 提示，不回写设置。
2. `chat_session.provider_id/model_key` 与 `ai_model` 的一致性在**发起请求时**校验（`providerId`+`modelKey` 必填且启用、凭据可用，API.md §7.2）；历史数据不强制回填。
3. `chat_session.prompt_code` 找不到模板时回退 `QA_DEFAULT`，不报错。
4. `ai_call_log` 与业务表无 FK，允许其 `session_id`/`message_id` 指向已删除行（保留历史分析价值），查询时左连接即可。
5. 任何跨表写操作遵循"先校验后写、单事务提交、失败整体回滚"，禁止部分成功。

---

## 7. Flyway 迁移策略

### 7.1 配置（`application.yml` 片段）

```yaml
spring:
  datasource:
    url: jdbc:sqlite:${ICP_DATA_DIR}/data/interview-copilot.db?journal_mode=WAL&busy_timeout=5000&synchronous=NORMAL&foreign_keys=on
    driver-class-name: org.sqlite.JDBC
    hikari:
      maximum-pool-size: 1
  flyway:
    enabled: true
    locations: classpath:db/migration
    baseline-on-migrate: false
    validate-on-migrate: true
    clean-disabled: true
    out-of-order: false
    encoding: UTF-8
```

| 配置项 | 值 | 说明 |
|---|---|---|
| `locations` | `classpath:db/migration` | 迁移脚本唯一目录：`apps/server/src/main/resources/db/migration/` |
| `baseline-on-migrate` | `false` | 禁止对非空库"假装基线"；空库直接 V1 开始。若检测到有表但无历史表，迁移失败（防止覆盖用户数据） |
| `validate-on-migrate` | `true` | 启动时校验已应用脚本 checksum 与顺序；脚本被改动即失败 |
| `clean-disabled` | `true` | 永久关闭 `flyway clean`（生产/开发一致），防止误删用户数据 |
| `out-of-order` | `false` | 只允许按版本号顺序追加迁移；禁止补丁式乱序 |
| `encoding` | `UTF-8` | 中文种子内容正确解析 |

> 依赖版本：Boot 3.5.16 托管 Flyway 11.7.2；**不覆盖版本**（ADR-004）。sqlite-jdbc 3.49.1.0 由 Boot 托管。

### 7.2 命名规则

- 格式：`V<版本号>__<描述>.sql`；版本号为正整数、递增、**不补零**（`V1`、`V2`、`V3`…，不写 `V01`）。
- 双下划线 `__` 分隔版本与描述；描述用 snake_case、英文、2–5 个词，例如 `V3__knowledge_base.sql`、`V4__mock_interview.sql`。
- 禁止：`R__` 可重复迁移（V0.1 不需要且难审计）、`U` 撤销迁移（Flyway 社区版不支持 undo）、负数版本、带时间戳的版本。
- 一个版本一个文件；大迁移可拆为多个文件但必须使用不同版本号（避免半执行状态）。
- 已应用文件只读：修改列/约束必须新建版本（SQLite 用重建模式，§10.4）。

### 7.3 已应用迁移清单

| 版本 | 文件 | 内容 | 状态 |
|---|---|---|---|
| 1 | `V1__init_schema.sql` | 7 张业务表 + 索引 + 约束 | 随 TASK-007 落地（本文件 §3.1 为原文） |
| 2 | `V2__seed_providers_and_prompts.sql` | 内置供应商/提示词/默认设置 | 随 TASK-007 落地（本文件 §3.2 为原文） |

Flyway 会在首次迁移时自动创建 `flyway_schema_history` 表（非业务表，含 `installed_rank/version/description/type/script/checksum/installed_by/installed_on/execution_time/success` 等列），排障时只读查询它，禁止手工修改。

### 7.4 失败行为（拒绝启动）

1. 迁移失败时 Flyway 抛 `FlywayException`，Spring Boot 启动失败（`ApplicationContext` 初始化中断），Java 进程退出。
2. 应用必须把该故障映射为错误码 **`DB_MIGRATION_FAILED`**（基线 §7.4 稳定枚举），并写入 `logs/server.log` 与启动失败摘要。
3. Electron 主进程健康检查 45 s 超时后提示"后端启动失败"，展示错误码与"打开日志目录"入口（ELECTRON.md）；**不自动清理数据库、不自动 `repair`、不降级为无迁移启动**。
4. 修复方式：人工排查（常见原因：磁盘满、文件只读、V2 被手工改过 checksum、历史表存在失败记录、SQLite 版本过低）→ 备份数据库目录 → 修正脚本或删除失败的半成品库（新装用户）→ 重启。
5. SQLite DDL 在事务内回滚能力有限（部分语句不可回滚），因此失败库可能残留部分对象；V0.1 迁移很短，失败后推荐"保留现场 + 备份 + 新建库"处理，并在 DEVELOPMENT.md 常见问题中说明。

### 7.5 迁移编写禁令（V0.1 与后续均适用）

1. 不使用 SQLite 不支持的语法：`ALTER TABLE ... ALTER COLUMN`、`ALTER TABLE ... ADD CONSTRAINT`、`DROP COLUMN`（3.35+ 支持但受约束限制，V0.1 禁止）、`RENAME COLUMN`（3.25+ 可用但不用于 0.1）。
2. 不在迁移中调用外部程序、网络、文件系统。
3. 不在结构迁移中写入业务数据（V2 种子除外，且种子必须幂等语义明确——只随空库执行一次）。
4. 不硬编码依赖用户目录/绝对路径；数据库路径由 JDBC URL 提供。
5. 不使用 `PRAGMA journal_mode` 等运行参数调整（由连接 URL 统一设定），除非该迁移专门处理运维且经评审。
6. 不删除/重命名已发布表或列；用新表 + 数据迁移 + 重建模式（§10.4）。
7. 不修改 `flyway_schema_history`。

### 7.6 迁移测试方法（TASK-007 验收）

目标：在**临时目录**内用真实迁移脚本建立临时 SQLite 库，断言 schema 与种子，避免污染开发数据库。测试实现属于代码任务（TASK-007），本节只规定测试设计，不宣称已完成。

测试步骤：

1. `@TempDir` 创建临时目录，JDBC URL `jdbc:sqlite:<temp>/migration-test.db`（附带与生产一致的连接参数）。
2. `Flyway.configure().dataSource(url, null, null).locations("classpath:db/migration").baselineOnMigrate(false).cleanDisabled(true).load()` 后 `migrate()`。
3. 断言 `flyway.info().current().getVersion()` 为 `2`、`applied().length == 2`、无 `failed` 记录。
4. 断言表集合：7 张业务表 + `sqlite_sequence` + `flyway_schema_history` 存在；不存在 V3/V4 表。
5. 断言列：对每张表用 `PRAGMA table_info(<table>)` 校验列名集合、顺序、`notnull`、`dflt_value`、`pk` 与 §3.1/§4 一致。
6. 断言外键：`PRAGMA foreign_key_list(ai_model)` 中 `provider_id → ai_provider.id` 且 `on_delete=CASCADE`；`chat_session.provider_id → SET NULL`；`chat_message.session_id → CASCADE`。
7. 断言索引：`PRAGMA index_list` 包含 4 个基线索引名；`PRAGMA index_info` 列顺序一致（含 `idx_chat_session_last` 的 DESC 标记可接受实现差异时以列名为准）。
8. 断言种子：`ai_provider` 5 行且 code 集合一致；`prompt_template` 3 行、scene 映射正确、content 含三变量；`app_setting` 12 行且键值逐对一致。
9. 行为断言：插入非法 `role`/`status`/`protocol` 触发 `SQLITE_CONSTRAINT_CHECK`；重复 `request_id`/`code`/`(session_id,seq)` 触发唯一冲突；删除会话级联删除消息；删除供应商级联删除模型、会话 provider_id 变 NULL；`created_at` 默认值匹配 `^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$`。
10. 再次 `migrate()` 断言无操作（幂等）；`validate()` 通过；关闭连接、删除临时目录（`@TempDir` 自动清理）。
11. 测试必须在 CI/本地 `mvn -f apps/server/pom.xml test` 中可重复运行，且不依赖系统时区（UTC 断言）。

> 上述断言是 TASK-007 的**测试设计清单**；本文件编写时仅对 §3 的 SQL 文本做过 SQLite 语法/对象级自检（见文末），应用级 JUnit 迁移测试尚未实现，不得在 TEST-PLAN 中标记为已通过。

---

## 8. SQLite 运行参数与运维

### 8.1 连接参数

| 参数 | 值 | 设置方式 | 说明 |
|---|---|---|---|
| `journal_mode` | `WAL` | JDBC URL 参数（持久化到数据库文件） | 读写并发更好，崩溃恢复安全（ADR-014）；WAL 一旦设置会写入 db 头，后续连接沿用 |
| `busy_timeout` | `5000`（ms） | JDBC URL 参数 | 写锁冲突时等待 5 s 再报 `SQLITE_BUSY`；应用映射为 `COMMON_DB_BUSY` 503 |
| `synchronous` | `NORMAL` | JDBC URL 参数 | WAL 模式下兼顾性能与安全（断电最多丢最近事务，不损坏库） |
| `foreign_keys` | `on` | JDBC URL 参数 | 强制外键；每个连接生效（§6.2） |
| `wal_autocheckpoint` | 默认（1000 页） | 默认 | 不调整；WAL 过大时由检查点回收 |
| `temp_store` | 默认 | — | V0.1 不调优；排序/临时表很小 |

> 参数名大小写不敏感；`synchronous=NORMAL` 与 `foreign_keys=on` 也常写作 `foreign_keys=1`，本项目统一用 `on`。

### 8.2 HikariCP 配置

| 配置 | 值 | 说明 |
|---|---|---|
| `maximum-pool-size` | **1** | 基线强制（ADR-009）：SQLite 单写者，避免多连接写冲突 |
| `minimum-idle` | 1 | 保持单连接常驻 |
| `connection-timeout` | 30000 ms | 获取连接超时（唯一连接被长事务占用时快速失败，防止线程堆积） |
| `idle-timeout` / `max-lifetime` | 0（建议值） | 不主动回收唯一连接；SQLite 连接重建会重新应用 URL 参数，但频繁重连无收益 |
| `pool-name` | `sqlite-pool` | 日志可读性 |
| `connection-test-query` | `SELECT 1` | 可选；SQLite 驱动 `isValid` 可用，默认不配也可 |

> 基线只规定 `max=1`；`minimum-idle/connection-timeout/max-lifetime` 为实现建议值，落地时以 TASK-005/007 配置为准，不改变基线语义。

**单写者纪律**：禁止长事务（>1 s）、禁止在事务中调用外部 HTTP（AI 流式请求绝不能包在 DB 事务里）；SSE 流式更新按批短事务（§6.5 STREAM-05）。

### 8.3 JDBC URL 示例

```text
# 生产（%APPDATA%\InterviewCopilot）
jdbc:sqlite:C:/Users/<用户>/AppData/Roaming/InterviewCopilot/data/interview-copilot.db?journal_mode=WAL&busy_timeout=5000&synchronous=NORMAL&foreign_keys=on

# 开发（%APPDATA%\InterviewCopilot-dev）
jdbc:sqlite:C:/Users/<用户>/AppData/Roaming/InterviewCopilot-dev/data/interview-copilot.db?journal_mode=WAL&busy_timeout=5000&synchronous=NORMAL&foreign_keys=on
```

- 使用正斜杠或 `file:` URI 形式，避免 Windows 反斜杠转义问题：`jdbc:sqlite:file:C:/.../interview-copilot.db?journal_mode=WAL&...`。
- `data` 目录由 Electron 主进程在 spawn Java 前创建并校验可写（`ICP_DATA_DIR`）；Java 不负责创建父目录（失败则启动失败）。
- 路径只允许来自 `ICP_DATA_DIR` 环境变量，禁止配置成网络盘/UNC 路径（WAL 不支持网络文件系统）。

### 8.4 WAL 文件说明

数据库目录下运行期可能有三个文件：

| 文件 | 作用 | 能否删除 |
|---|---|---|
| `interview-copilot.db` | 主数据库文件 | 只在应用完全停止后，按备份/恢复流程处理 |
| `interview-copilot.db-wal` | 预写日志，包含尚未 checkpoint 的事务 | **不能单独删除**；删除会丢数据/损坏。随 checkpoint 自动收缩 |
| `interview-copilot.db-shm` | WAL 共享内存索引 | 不能单独删除；应用停止后自动重建 |

正常退出时由连接关闭触发 checkpoint；异常退出后下次打开会基于 WAL 恢复。备份/分发数据目录时三者必须作为一组处理（§8.5）。

### 8.5 备份 / 导出

**方式 A：在线一致性备份（推荐，应用运行中可做）**

```sql
-- 生成一致快照，包含当前 WAL 中已提交内容；目标文件必须不存在
VACUUM INTO 'C:/Users/<用户>/AppData/Roaming/InterviewCopilot/backup/interview-copilot-20261130.db';
```

- 使用 SQLite ≥3.27 的 `VACUUM INTO`（本项目 3.49/3.50 满足）；输出为紧凑单文件，无需 `-wal/-shm`。
- 由维护脚本/设置页"导出数据"按钮在单连接上执行（Hikari max=1，天然串行）；执行期间写操作排队（`busy_timeout` 内），大库可能秒级阻塞，需 UI 提示。
- 备份文件名含日期时间；保留最近 N 份（策略见 §8.6，标规划中）。

**方式 B：冷拷贝（应用完全退出后）**

1. 退出应用（`POST /api/v1/admin/shutdown`，等待 Java 进程退出）。
2. 执行 `PRAGMA wal_checkpoint(TRUNCATE);`（可选，确保 WAL 清空；用 sqlite3 CLI 或维护脚本）。
3. 复制 `interview-copilot.db`、`-wal`、`-shm` **三个文件**到备份目录（存在哪个复制哪个；若无 WAL/SHM 说明已 checkpoint）。
4. 恢复：停止应用 → 清空目标目录三个文件 → 复制备份的 db（以及备份时存在的 -wal/-shm）→ 启动。恢复后 WAL 会自动重建。

**导出为 SQL 文本**（仅开发调试）：`sqlite3 interview-copilot.db .dump > dump.sql`。安装包**不内置** sqlite3 CLI；此能力仅开发者本机使用，不属于 V0.1 产品功能。

**卸载**：默认保留数据目录（基线 §11 `deleteAppDataOnUninstall=false`）；用户手动删除 `%APPDATA%\InterviewCopilot` 才会清除数据库与日志。

### 8.6 数据清理策略（规划中，V0.1 不自动执行）

| 数据 | 保留策略 | 执行方式 | 状态 |
|---|---|---|---|
| `ai_call_log` | 保留 **30 天** | 启动后空闲任务或维护脚本：`DELETE FROM ai_call_log WHERE created_at < strftime('%Y-%m-%dT%H:%M:%fZ','now','-30 days');` | 规划中，V0.1 只提供设置页"清理调用日志"手动操作（API.md 未列端点的部分不实现；以手动维护脚本为准） |
| `chat_session` / `chat_message` | 用户显式删除；无自动过期 | 级联删除 | 规划中（V0.2 可加"归档自动清理"设置） |
| 应用日志 `server.log`/`main.log` | 轮转并保留 7 天或 10 MB × 5 份 | electron-log / logback 滚动策略 | 由日志实现决定，见 DEVELOPMENT.md / SECURITY.md |
| 数据库文件膨胀 | 清理后 `VACUUM;` | 手动/维护脚本 | 规划中；`VACUUM` 需要独占写，避免在启动关键路径执行 |
| 备份文件 | 保留最近 7 份或 30 天 | 维护脚本 | 规划中 |

清理 SQL 示例（30 天 + 可选的 VACUUM）：

```sql
-- @query 调用日志清理（规划中，V0.1 不自动执行）
DELETE FROM ai_call_log
WHERE created_at < strftime('%Y-%m-%dT%H:%M:%fZ', 'now', '-30 days');
```

> 注意：清理 `ai_call_log` 不受外键影响（无 FK），但不要在流式请求进行中执行大批量 DELETE（单写者会阻塞写入）；建议分批（每批 ≤1000 行，间隔执行）。

### 8.7 容量估算与性能边界

- 单条消息内容平均按 2–5 KB 估算；1 万条消息约 20–50 MB，SQLite 完全可承受。
- 会话列表分页在 `chat_session` 行数 <10 万时无压力；消息表按 `(session_id, seq)` 索引点查/范围查，单会话千条级毫秒返回。
- 单写者下并发上限 = 1 个写事务；UI 侧必须接受"保存设置/发送消息"串行，禁止在渲染端并发轰炸写接口。
- 不要对 `content` 做模糊搜索（无索引、全表扫描）；V0.1 不提供全文检索（规划中知识库另行设计）。

### 8.8 常见故障排查

| 现象 | 可能原因 | 处理 |
|---|---|---|
| `SQLITE_BUSY` / `COMMON_DB_BUSY` | 长事务/外部进程（如备份工具）占用写锁 | 检查是否有第二个进程打开 db；缩短事务；等待 busy_timeout；应用层提示重试 |
| 启动失败 `DB_MIGRATION_FAILED` | 迁移脚本错误、checksum 变化、目录只读、磁盘满 | 查 `server.log` 与 `flyway_schema_history`；恢复备份；见 §7.4 |
| 数据库文件 0 字节 / 无法打开 | 数据目录不可写、被占用、权限不足（ACL） | 检查 `%APPDATA%\InterviewCopilot\data` 权限；关闭占用进程；不要手工新建空文件 |
| `database disk image is malformed` | 断电/磁盘故障/手工删了 -wal | 停止应用，备份现场，执行 `PRAGMA integrity_check;`；从最近备份恢复 |
| `-wal` 文件持续变大 | 长连接未 checkpoint（应用异常/长期不退出） | 正常退出应用触发 checkpoint；或维护脚本 `PRAGMA wal_checkpoint(TRUNCATE);` |
| 时间显示差 8 小时 | 展示未做 UTC→本地转换 | 库内必须为 UTC；前端展示时转换（DEVELOPMENT.md 常见问题） |

---

## 9. 隐私与数据分类

### 9.1 数据分类

| 级别 | 定义 | 示例 | 处理要求 |
|---|---|---|---|
| 高敏感（用户内容） | 用户输入/模型输出的面试内容、提示词，可能含个人信息 | `chat_message.content`、`chat_message.reasoning_content`、`chat_session.system_prompt`、`prompt_template.content` | 默认不写日志（`privacy.logPromptContent=false`）；不导出、不上传；用户删除即级联删除；日志/异常信息禁止携带 |
| 中敏感（标识/配置） | 能定位用户或组织、或影响安全的配置 | `ai_provider.base_url`、`extra_headers`、`key_hint`、`chat_session.title`（可能含问题片段）、`session_id/message_id` 关联 | 日志可记 key_hint（仅末 4 位）与 code；不记录 headers 原值；导出/备份需用户知情 |
| 低敏感（运行元数据） | 与具体内容无关的统计与状态 | `ai_call_log` 的 tokens/latency/error_code、`app_setting` 大部分项、时间戳 | 可用于日志与统计；仍不对外上传 |
| **禁止入库** | API Key 明文、完整请求头、上游原始报文 | — | Key 只存 CredMan/DPAPI；库内仅 `credential_ref` + `key_hint`（§9.2） |

### 9.2 字段级隐私清单

| 字段 | 分类 | 是否可入日志 | 说明 |
|---|---|---|---|
| `chat_message.content` | 高敏感 | 否（默认） | 仅 `privacy.logPromptContent=true` 时允许记录**截断后**内容且必须脱敏；默认只记长度/哈希 |
| `chat_message.reasoning_content` | 高敏感 | 否 | 同 content，且推理内容更易含内部信息 |
| `chat_session.system_prompt` | 高敏感 | 否 | 可能含用户自定义提示词 |
| `prompt_template.content` | 高敏感（内置模板除外） | 否 | 内置模板内容为产品资料，可出现在文档但默认不写运行日志 |
| `chat_session.title` | 中敏感 | 否 | 由首问生成，可能含题目原文；日志只记 sessionId |
| `ai_provider.credential_ref` | 中敏感 | 可（引用名） | 仅是 CredMan target 名，不含密钥 |
| `ai_provider.key_hint` | 中敏感 | 可 | 仅末 4 位；UI/日志展示用 |
| `ai_provider.base_url` / `extra_headers` | 中敏感 | base_url 可（脱敏 query） | extra_headers 可能含组织标识，不写日志 |
| `ai_provider.name/code`、`ai_model.model_key` | 低敏感 | 可 | 供应商/模型标识 |
| `ai_call_log.*` | 低敏感 | 可 | 已设计为无内容；可作为日志/统计来源 |
| `app_setting.setting_value` | 低敏感 | 部分可 | 无密钥；`ai.defaultProviderId/Key` 是 id/key 字符串，可记 |
| `chat_message.error_message` | 中敏感 | 可（已脱敏） | 必须脱敏后再落库/记日志（§9.4） |

### 9.3 密钥与凭据（不在本库）

- API Key 明文生命周期：用户输入 → Java 内存 → Windows Credential Manager（`CRED_TYPE_GENERIC`，target `InterviewCopilot:ai-provider:<code>`）；不写 DB、不写日志、不进渲染进程。
- DB 中只有：`credential_ref`（target 名，供服务解析）、`key_hint`（末 4 位，供 UI 掩码）；两者都不足以还原密钥。
- `CredentialService` 可缓存解密后的 Key ≤5 分钟并支持失效；缓存只在内存，不序列化。
- 备份/导出数据库**不会**带走 Key（这也是设计目标之一）；恢复后需重新配置 Key。

### 9.4 日志字段清单

允许写入日志（`server.log`，结构化）：`traceId`、`requestId`、`sessionId`、`assistantMessageId`、`providerCode`、`modelKey`、`status`、`httpStatus`、`errorCode`、`promptTokens`、`completionTokens`、`usageEstimated`、`latencyMs`、`stage`（如 `migrate/chat/probe`）、`durationMs`。

禁止写入日志：完整 prompt/回答、`system_prompt`、请求头（尤其 `Authorization`/`x-api-key`）、Key 及其片段（除 `key_hint` 末 4 位）、上游原始响应体、数据库绝对路径中的用户名（可用相对路径或脱敏）。

脱敏规则（与 SECURITY.md 对齐）：`sk-[A-Za-z0-9_-]{8,}` → `sk-***`；`Bearer <token>` → `Bearer ***`；`x-api-key: <v>` → `x-api-key: ***`；`apiKey` JSON 字段值 → `***`。`privacy.logPromptContent=true` 仅影响是否记录提示词**长度/哈希**（不直出原文，避免日志泄露）。

### 9.5 删除、导出与用户知情

- 删除会话：级联删除消息，但 `ai_call_log` 保留（无内容，仅元数据）；设置页提供"清理调用日志"（规划中）。
- 删除供应商：删除凭据 + DB 行；历史消息保留 provider_id/model_key 快照。
- V0.1 不提供"导出全部数据"功能；备份/导出为规划中的运维能力（§8.5 方式 A 可用于实现）。
- 产品红线相关：数据库**不存储**任何屏幕捕获、OCR、键鼠注入数据（V0.1 不实现这些能力，ADR-015）；未来如实现知识库，仍需遵守基线 §0。

---

## 10. 未来迁移规划（V0.1 不创建）

> **重要边界**：以下 `V3__knowledge_base.sql`、`V4__mock_interview.sql` 均为**规划中**内容，V0.1 **不创建文件、不建表、不提供接口**（基线 §6.3、ADR-015）。DDL 仅用于评审与 ER 图预留，实施版本号/字段/索引以届时基线与 ADR 为准。

### 10.1 规划原则

1. 版本号连续预留：V3 知识库、V4 模拟面试；不跳号。
2. 规划表只引用已存在的稳定表（如 `ai_provider`），不反向修改 V0.1 表结构；确有需要时用重建模式（§10.4）。
3. 规划表同样遵守 §1 设计原则（UTC、0/1、TEXT JSON、单写者）。
4. 规划表不在 V0.1 的任何查询/断言中出现；TASK-007 迁移测试必须断言"V0.1 不存在 V3/V4 表"。
5. 实施前需先更新 `_design-baseline.md` §6 与本文件（含 ER 图），再写迁移；禁止"先写代码后补文档"。

### 10.2 `V3__knowledge_base.sql` 规划 DDL

```sql
-- @migration V3__knowledge_base.sql（规划中，V0.1 不创建）
-- 知识库：文档与分块；V0.2 评估 RAG 时启用
CREATE TABLE knowledge_document (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    title         TEXT    NOT NULL,
    source_type   TEXT    NOT NULL CHECK (source_type IN ('TEXT','MARKDOWN','PDF','DOCX','URL')),
    source_uri    TEXT,
    content_hash  TEXT,
    file_size     INTEGER,
    chunk_count   INTEGER NOT NULL DEFAULT 0,
    status        TEXT    NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','PARSING','READY','FAILED')),
    error_message TEXT,
    created_at    TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    updated_at    TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);

CREATE TABLE knowledge_chunk (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    document_id     INTEGER NOT NULL REFERENCES knowledge_document(id) ON DELETE CASCADE,
    chunk_index     INTEGER NOT NULL,
    content         TEXT    NOT NULL,
    token_count     INTEGER,
    embedding       BLOB,
    embedding_model TEXT,
    created_at      TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    UNIQUE (document_id, chunk_index)
);

CREATE INDEX idx_knowledge_chunk_document ON knowledge_chunk (document_id, chunk_index);
CREATE INDEX idx_knowledge_document_status ON knowledge_document (status, updated_at);
```

设计要点（规划）：`content_hash` 用于去重；`embedding` 以 BLOB 存 float32 向量（V0.2 是否启用向量检索再评估，SQLite 无原生向量索引）；分块正文高敏感，不写日志；删除文档级联删除分块。

### 10.3 `V4__mock_interview.sql` 规划 DDL

```sql
-- @migration V4__mock_interview.sql（规划中，V0.1 不创建）
-- 模拟面试：面试 → 轮次 → 问题 → 评估；V0.2/V0.3 使用
CREATE TABLE mock_interview (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    title          TEXT    NOT NULL,
    job_role       TEXT,
    difficulty     TEXT    NOT NULL DEFAULT 'MID' CHECK (difficulty IN ('JUNIOR','MID','SENIOR')),
    provider_id    INTEGER REFERENCES ai_provider(id) ON DELETE SET NULL,
    model_key      TEXT,
    prompt_code    TEXT,
    status         TEXT    NOT NULL DEFAULT 'CREATED' CHECK (status IN ('CREATED','IN_PROGRESS','COMPLETED','CANCELLED')),
    question_count INTEGER NOT NULL DEFAULT 0,
    overall_score  REAL,
    started_at     TEXT,
    finished_at    TEXT,
    created_at     TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    updated_at     TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);

CREATE TABLE interview_round (
    id                INTEGER PRIMARY KEY AUTOINCREMENT,
    mock_interview_id INTEGER NOT NULL REFERENCES mock_interview(id) ON DELETE CASCADE,
    round_no          INTEGER NOT NULL,
    round_type        TEXT    NOT NULL DEFAULT 'TECH' CHECK (round_type IN ('SELF_INTRO','TECH','PROJECT','BEHAVIOR')),
    topic             TEXT,
    status            TEXT    NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','IN_PROGRESS','COMPLETED')),
    started_at        TEXT,
    finished_at       TEXT,
    created_at        TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    UNIQUE (mock_interview_id, round_no)
);

CREATE TABLE interview_question (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    round_id        INTEGER NOT NULL REFERENCES interview_round(id) ON DELETE CASCADE,
    question_no     INTEGER NOT NULL,
    content         TEXT    NOT NULL,
    question_type   TEXT    NOT NULL DEFAULT 'OPEN' CHECK (question_type IN ('OPEN','SINGLE_CHOICE','MULTIPLE_CHOICE','CODE')),
    expected_points TEXT,
    asked_at        TEXT,
    created_at      TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    UNIQUE (round_id, question_no)
);

CREATE TABLE answer_evaluation (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    question_id    INTEGER NOT NULL UNIQUE REFERENCES interview_question(id) ON DELETE CASCADE,
    answer_content TEXT,
    score          REAL    NOT NULL CHECK (score >= 0 AND score <= 100),
    dimensions     TEXT,
    feedback       TEXT,
    model_key      TEXT,
    created_at     TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    updated_at     TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);

CREATE INDEX idx_mock_interview_status ON mock_interview (status, created_at);
CREATE INDEX idx_interview_question_round ON interview_question (round_id, question_no);
CREATE INDEX idx_interview_round_interview ON interview_round (mock_interview_id, round_no);
```

设计要点（规划）：`answer_evaluation.question_id UNIQUE` 表达 1:0..1；`dimensions`/`expected_points` 为 JSON TEXT；`score` 0–100；删除面试级联删除轮次/问题/评估；面试内容属高敏感，日志策略与 §9 一致。

### 10.4 SQLite 重建表迁移模式（未来变更必用）

SQLite 不支持 `ALTER COLUMN`、`ADD CONSTRAINT`、普遍意义的删列/改约束，因此未来修改列定义/约束必须走"建新表 → 复制 → 删旧表 → 改名 → 重建索引/触发器"的重建模式。

**标准步骤（SQLite 官方推荐程序）：**

1. 关闭/推迟外键检查：事务外 `PRAGMA foreign_keys=OFF;`，或在事务内 `PRAGMA defer_foreign_keys=ON;`（Flyway 若把脚本包在事务里，只能用后者）。
2. 创建 `X_new`（目标结构，含所有约束）。
3. `INSERT INTO X_new SELECT ... FROM X;`（显式列清单，避免列顺序依赖）。
4. `DROP TABLE X;`
5. `ALTER TABLE X_new RENAME TO X;`
6. 重建 X 上的业务索引（DROP 时索引随表删除）。
7. `PRAGMA foreign_key_check;` 确认无悬空引用（预期为空）。
8. 提交；恢复 `PRAGMA foreign_keys=ON;`。

**示意（假想 V5：为 `ai_provider` 增加 `max_retries` 列；此迁移不存在，仅为模式示例）：**

```sql
-- @migration example_V5__rebuild_ai_provider.sql（模式示例，规划中，不创建文件）
-- 说明：脚本假定 Flyway 将迁移包裹在事务中，使用 defer_foreign_keys 在提交时统一校验；
--       若 Flyway 以非事务方式执行，则可在事务外改用 PRAGMA foreign_keys=OFF。
PRAGMA defer_foreign_keys = ON;

CREATE TABLE ai_provider_new (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    code           TEXT    NOT NULL UNIQUE,
    name           TEXT    NOT NULL,
    protocol       TEXT    NOT NULL CHECK (protocol IN ('OPENAI_COMPATIBLE','ANTHROPIC','GEMINI')),
    base_url       TEXT    NOT NULL,
    credential_ref TEXT,
    key_hint       TEXT,
    extra_headers  TEXT,
    enabled        INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
    is_builtin     INTEGER NOT NULL DEFAULT 0 CHECK (is_builtin IN (0,1)),
    sort_order     INTEGER NOT NULL DEFAULT 0,
    max_retries    INTEGER NOT NULL DEFAULT 2 CHECK (max_retries BETWEEN 0 AND 5),
    created_at     TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    updated_at     TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);

INSERT INTO ai_provider_new
    (id, code, name, protocol, base_url, credential_ref, key_hint, extra_headers,
     enabled, is_builtin, sort_order, created_at, updated_at)
SELECT
    id, code, name, protocol, base_url, credential_ref, key_hint, extra_headers,
    enabled, is_builtin, sort_order, created_at, updated_at
FROM ai_provider;

DROP TABLE ai_provider;

ALTER TABLE ai_provider_new RENAME TO ai_provider;

-- 本表业务索引：无（code 的 UNIQUE 由表约束自动创建）；如未来有索引，在此按原名重建。
-- 提交时 SQLite 校验全部外键（defer_foreign_keys 生效）；发布前必须在临时库跑迁移测试。
```

**重建模式的限制与注意：**

- 会重写整表，数据量大时耗时；迁移期间单写者被占用，需在版本说明中提示"首次启动可能稍慢"。
- 必须逐列复制并显式保留 `id`（保持外键引用与客户端缓存有效）。
- 复制后 `AUTOINCREMENT` 序列以新表最大 id 为准，无需手工处理 `sqlite_sequence`。
- 事务中途失败可能留下 `X_new` 残留对象；迁移测试必须覆盖失败恢复（重跑迁移前人工清理或使用新库）。
- 重建期间 `-wal` 会增长，完成后由 checkpoint 回收。

### 10.5 升级注意事项（未来版本）

1. 升级前自动备份（规划）：Electron 主进程在启动 Java 前检查 `flyway_schema_history` 最大版本与期望版本差异，必要时调用备份 API（规划中）。
2. 迁移只前进，不支持回滚；降级安装旧版本可能因 `validate` 失败拒绝启动——发布说明需声明"不支持降级"。
3. 数据卷迁移（如知识库启用）需在迁移内完成内容解析任务，不允许迁移脚本调用网络 AI 接口（迁移必须离线可完成）。
4. 任何新表/列/索引必须同步更新 DATABASE.md、ER-DIAGRAM.md、API.md（若涉及接口）、TEST-PLAN.md 迁移用例。

### 10.6 规划与 V0.1 的边界核对

| 项目 | V0.1 | 规划（V3/V4） |
|---|---|---|
| 迁移文件 | 只有 V1/V2 | 新增 `V3__knowledge_base.sql`、`V4__mock_interview.sql` |
| 业务表 | 7 张 | 13 张（新增 6 张） |
| 接口 | 无 `/knowledge/**`、`/interviews/**` | 对应接口与前端页面 |
| ER 图 | 实线 7 实体 + 规划虚线实体 | 虚线转实线 |
| 隐私 | 会话/模板内容 | 知识库正文、面试问答内容（更高数据量，仍需本地存储） |

---

## 11. 变更记录

| 版本 | 日期 | 作者 | 变更说明 |
|---|---|---|---|
| v1.0.0 | 2026-11-30 | 数据库设计（子任务） | 初稿：设计原则、V1/V2 迁移原文、7 表数据字典、索引与查询、约束一致性、Flyway 策略、SQLite 运行参数与备份、隐私分级、V3/V4 规划、重建表模式 |

> 变更规则：任何 DDL 变更必须先改本文件（含数据字典与 ER 图对应）→ 评审 → 新增迁移文件 → 更新 TASK-PLAN/TEST-PLAN 迁移用例。禁止只改代码不改文档。

---

## 12. 验收自检清单

### 12.1 基线一致性

- [x] 数据库文件名 `interview-copilot.db` 与路径 `%APPDATA%\InterviewCopilot\data\` 与基线 §4 一致
- [x] 7 张表名与基线 §6.1 逐字一致，无增删改
- [x] 所有列名、列顺序、类型、可空性、默认值与基线 §6.1 列清单一致
- [x] 4 个索引名/列/顺序与基线 §6.1 一致（未新增索引）
- [x] 3 条物理外键与级联行为（CASCADE/SET NULL）符合基线语义
- [x] 迁移文件名 `V1__init_schema.sql`、`V2__seed_providers_and_prompts.sql` 与基线 §6.3 一致
- [x] 5 个内置供应商 code/name/protocol/base_url 与基线 §6.2 一致
- [x] 3 个内置提示词 code/scene 与基线 §6.2 一致，内容为完整中文模板
- [x] 12 个默认设置项键名/默认值与基线 §6.2 逐字一致
- [x] Flyway 配置 `locations/baseline-on-migrate/validate-on-migrate/clean-disabled/out-of-order` 与基线 §6.3 一致
- [x] SQLite 参数 WAL/`busy_timeout=5000`/`synchronous=NORMAL`/Hikari max=1/`foreign_keys=ON` 与基线 §6、ADR-009/014 一致
- [x] 错误码 `DB_MIGRATION_FAILED` 与基线 §7.4 一致
- [x] 隐私策略（Key 不入库、内容不默认写日志、`ai_call_log` 无内容）与基线 §9 一致
- [x] 规划表 `knowledge_document/knowledge_chunk/mock_interview/interview_round/interview_question/answer_evaluation` 均标注"规划中，V0.1 不创建"

### 12.2 SQL 可执行性

- [x] V1/V2 使用 SQLite 3 合法语法，无 MySQL/PG 方言（无 `ALTER COLUMN`、无 `AUTO_INCREMENT` 关键字、无 `ENGINE=`）
- [x] 默认值表达式 `strftime('%Y-%m-%dT%H:%M:%fZ','now')` 可直接执行
- [x] 中文种子内容不含未转义单引号，可被 Flyway/驱动正确解析
- [x] 脚本不含 `BEGIN`/`COMMIT`，事务交给 Flyway
- [x] §5 典型查询与 §10 规划/示例 SQL 语法自洽（示例 SQL 均为演示用途，不进入 V0.1 迁移）
- [x] 未在文档中声称完成任何尚未实现的 JUnit/迁移测试（仅描述 TASK-007 待实现断言）

### 12.3 文档完整性

- [x] 文档头含版本/日期/状态/事实来源/关联文档
- [x] 含设计原则（SQLite 3、单写者、UTC ISO-8601、布尔 0/1、JSON TEXT、外键开启）
- [x] 含 V1/V2 完整原文代码块（`sql` 标注）
- [x] 7 张表逐字段数据字典（列名/类型/可空/默认/含义/取值约束）与示例行
- [x] 含索引清单与 4 类典型查询（会话分页、afterSeq 增量、模型聚合、调用日志统计）
- [x] 含约束一致性（FK 级联、updated_at 应用层维护、seq 唯一、单 STREAMING 并发约定）
- [x] 含 Flyway 策略（locations/validate/clean-disabled/out-of-order/命名/失败行为/迁移测试方法）
- [x] 含 SQLite 运行参数、JDBC URL、WAL/备份/VACUUM INTO/清理策略（规划标注）
- [x] 含隐私与数据分类、日志字段清单
- [x] 含 V3/V4 规划 DDL（标注规划中）与重建表模式示例
- [x] 含变更记录表与文末验收自检清单

### 12.4 验证方式说明（非虚构）

本文件编写过程中，已将 §3.1/§3.2 的 SQL 原文与 §10 规划 SQL/示例、§5 典型查询，在 **Python 3.13.15 + SQLite 3.50.4 内存库**中实际执行，并断言：

- 迁移后表集合、各表列名/顺序、4 个索引、3 条外键的 `on_delete` 行为、CHECK 生效（非法枚举被拒绝）、种子行数（供应商 5 / 模板 3 / 设置 12）与键值；
- 时间默认值格式匹配 UTC 毫秒正则；`UNIQUE(session_id,seq)` 冲突被拒绝；删除会话级联删除消息；
- 典型查询在空库上可执行（语法正确）。

该验证是**文档编写期的本地语法/对象自检**，不是产品测试，也不能替代 TASK-007 的 JUnit 迁移测试；两项结论均未在 TEST-PLAN 中标记为通过。

---

*（本文件结束）*





