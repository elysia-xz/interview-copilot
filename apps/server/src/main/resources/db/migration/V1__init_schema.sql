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
