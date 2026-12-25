-- V7：V0.2 双角色面试会话模型（TASK-081 / ADR-024 / ADR-026）
--
-- 在 V3 已建的 interview_session 上追加 4 列（只增列，不重建表）：
--   user_role             CANDIDATE / INTERVIEWER（用户角色）
--   ai_persona            仅允许 SELF（不提供 IDEAL 等“更优虚构候选人”）
--   transcript_retention  DISCARD（默认）/ SAVE
--   voice_enabled         0/1（默认 0）
--
-- 第 5 列 stt_provider_id（可空外键）由 V8（TASK-084）与 stt_provider 表一起新增：
-- SQLite 不允许外键指向尚不存在的表（否则删除 chat_session 级联时会报
-- "no such table: main.stt_provider"），因此拆到 V8。
--
-- 既有行无需改写：新列可为空（retention/voice 有默认值）。

ALTER TABLE interview_session ADD COLUMN user_role TEXT
    CHECK (user_role IS NULL OR user_role IN ('CANDIDATE','INTERVIEWER'));

ALTER TABLE interview_session ADD COLUMN ai_persona TEXT
    CHECK (ai_persona IS NULL OR ai_persona = 'SELF');

ALTER TABLE interview_session ADD COLUMN transcript_retention TEXT NOT NULL DEFAULT 'DISCARD'
    CHECK (transcript_retention IN ('SAVE','DISCARD'));

ALTER TABLE interview_session ADD COLUMN voice_enabled INTEGER NOT NULL DEFAULT 0
    CHECK (voice_enabled IN (0,1));
