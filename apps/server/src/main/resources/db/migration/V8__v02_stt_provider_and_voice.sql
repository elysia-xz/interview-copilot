-- V8：V0.2 STT 供应商与转写记录（TASK-084 / TASK-085 / ADR-025 / ADR-026）
--
-- 只增表、只增可空列，不重建既有表：
--   1. stt_provider：STT 供应商配置（独立于 ai_provider，避免污染 LLM 逻辑）；
--   2. interview_session.stt_provider_id：本场使用的 STT 供应商（可空外键；与 stt_provider 同版创建）；
--   3. voice_utterance：转写文本（**不含音频、不含供应商原始响应体**），随 chat_session 级联删除。
--
-- 说明：STT 凭据不在数据库中保存明文，credential_ref 只记录存储后端标识；key_hint 仅末 4 位。

CREATE TABLE stt_provider (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    code           TEXT    NOT NULL UNIQUE,
    name           TEXT    NOT NULL,
    protocol       TEXT    NOT NULL CHECK (protocol IN ('OPENAI_STT')),
    base_url       TEXT    NOT NULL DEFAULT '',
    language       TEXT,
    enabled        INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
    is_builtin     INTEGER NOT NULL DEFAULT 0 CHECK (is_builtin IN (0,1)),
    sort_order     INTEGER NOT NULL DEFAULT 0,
    credential_ref TEXT,
    key_hint       TEXT,
    created_at     TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    updated_at     TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);
CREATE INDEX idx_stt_provider_sort ON stt_provider (sort_order, id);

ALTER TABLE interview_session ADD COLUMN stt_provider_id INTEGER
    REFERENCES stt_provider(id) ON DELETE SET NULL;

CREATE INDEX idx_interview_stt_provider ON interview_session (stt_provider_id);

CREATE TABLE voice_utterance (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id  INTEGER NOT NULL REFERENCES chat_session(id) ON DELETE CASCADE,
    speaker     TEXT    NOT NULL CHECK (speaker IN ('USER','AI')),
    started_at  TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    text        TEXT    NOT NULL DEFAULT '',
    duration_ms INTEGER,
    edited      INTEGER NOT NULL DEFAULT 0 CHECK (edited IN (0,1)),
    created_at  TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);
CREATE INDEX idx_voice_utterance_session ON voice_utterance (session_id, started_at);
