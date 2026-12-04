-- V3：V0.2 个人资料与岗位 JD 数据模型（ADR-021）
--
-- 原则：
--   1. 只新增表/索引与**可空**列，不改写 V1 的任何既有结构或数据；
--   2. 必备要求与加分要求在存储层分离（job_requirement.category）；
--   3. FTS5 虚表**不在此创建**——它依赖 SQLite 编译选项，迁移失败会导致应用无法启动。
--      改由 EvidenceIndexInitializer 启动时探测能力后创建（可用 FTS5 / 回退普通索引表）。

-- ---------- 1. 用户档案 ----------
CREATE TABLE user_profile (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    display_name TEXT,
    target_role TEXT,
    city        TEXT,
    years       REAL,
    summary     TEXT,
    created_at  TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    updated_at  TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);

-- ---------- 2. 简历文档 ----------
CREATE TABLE resume_document (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    profile_id   INTEGER REFERENCES user_profile(id) ON DELETE SET NULL,
    title        TEXT    NOT NULL,
    source_type  TEXT    NOT NULL CHECK (source_type IN ('TEXT','PDF','DOCX','TXT')),
    file_name    TEXT,
    file_size    INTEGER,
    content_text TEXT    NOT NULL DEFAULT '',
    parse_status TEXT    NOT NULL DEFAULT 'PENDING'
                         CHECK (parse_status IN ('PENDING','PARSED','FAILED')),
    parse_error  TEXT,
    is_active    INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0,1)),
    created_at   TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    updated_at   TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);
CREATE INDEX idx_resume_active ON resume_document (is_active, created_at DESC);

-- ---------- 3. 工作经历 ----------
CREATE TABLE work_experience (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    resume_id   INTEGER NOT NULL REFERENCES resume_document(id) ON DELETE CASCADE,
    company     TEXT,
    position    TEXT,
    start_date  TEXT,
    end_date    TEXT,
    description TEXT,
    highlight   TEXT,
    sort_order  INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX idx_work_resume ON work_experience (resume_id, sort_order);

-- ---------- 4. 项目经历 ----------
CREATE TABLE project_experience (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    resume_id      INTEGER NOT NULL REFERENCES resume_document(id) ON DELETE CASCADE,
    name           TEXT    NOT NULL,
    role           TEXT,
    period         TEXT,
    background     TEXT,
    responsibility TEXT,
    tech_stack     TEXT,
    difficulty     TEXT,
    solution       TEXT,
    result         TEXT,
    sort_order     INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX idx_project_resume ON project_experience (resume_id, sort_order);

-- ---------- 5. 事实原子单元（证据最小粒度）----------
CREATE TABLE project_fact (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    resume_id      INTEGER NOT NULL REFERENCES resume_document(id) ON DELETE CASCADE,
    project_id     INTEGER REFERENCES project_experience(id) ON DELETE CASCADE,
    category       TEXT    NOT NULL CHECK (category IN
                       ('RESPONSIBILITY','TECH_USAGE','DIFFICULTY','SOLUTION','RESULT','METRIC','OTHER')),
    content        TEXT    NOT NULL,
    tech_terms     TEXT,
    source_type    TEXT    NOT NULL CHECK (source_type IN
                       ('USER_CONFIRMED','RESUME_EXTRACTED','USER_ADDED','AI_INFERRED','GENERAL_KNOWLEDGE')),
    confirm_status TEXT    NOT NULL DEFAULT 'PENDING'
                           CHECK (confirm_status IN ('PENDING','CONFIRMED','REJECTED','DELETED')),
    confidence     REAL,
    created_at     TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    updated_at     TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);
CREATE INDEX idx_fact_resume_status ON project_fact (resume_id, confirm_status);
CREATE INDEX idx_fact_category      ON project_fact (resume_id, category);

-- ---------- 6. 事实来源（可回溯）----------
CREATE TABLE project_fact_source (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    fact_id     INTEGER NOT NULL REFERENCES project_fact(id) ON DELETE CASCADE,
    source_kind TEXT    NOT NULL CHECK (source_kind IN ('RESUME_EXCERPT','USER_INPUT','USER_EDIT','AI_PARSE')),
    source_ref  TEXT,
    excerpt     TEXT,
    created_at  TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);
CREATE INDEX idx_fact_source_fact ON project_fact_source (fact_id);

-- ---------- 7. 岗位档案 ----------
CREATE TABLE job_profile (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    title          TEXT    NOT NULL,
    company        TEXT,
    raw_text       TEXT    NOT NULL DEFAULT '',
    seniority      TEXT,
    years_required REAL,
    domain         TEXT,
    is_active      INTEGER NOT NULL DEFAULT 0 CHECK (is_active IN (0,1)),
    parse_status   TEXT    NOT NULL DEFAULT 'PENDING'
                           CHECK (parse_status IN ('PENDING','PARSED','FAILED')),
    created_at     TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    updated_at     TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);
CREATE INDEX idx_job_active ON job_profile (is_active, created_at DESC);

-- ---------- 8. 岗位要求（必备/加分在存储层分离）----------
CREATE TABLE job_requirement (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    job_id         INTEGER NOT NULL REFERENCES job_profile(id) ON DELETE CASCADE,
    category       TEXT    NOT NULL CHECK (category IN ('MUST','NICE','EXPERIENCE','DOMAIN','SOFT')),
    skill          TEXT    NOT NULL,
    level          TEXT,
    evidence_hint  TEXT,
    confirm_status TEXT    NOT NULL DEFAULT 'PENDING'
                           CHECK (confirm_status IN ('PENDING','CONFIRMED','REJECTED','DELETED')),
    sort_order     INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX idx_req_job_category ON job_requirement (job_id, category, sort_order);

-- ---------- 9. 匹配结果（五状态，不含百分比）----------
CREATE TABLE profile_job_match (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    resume_id      INTEGER NOT NULL REFERENCES resume_document(id) ON DELETE CASCADE,
    job_id         INTEGER NOT NULL REFERENCES job_profile(id) ON DELETE CASCADE,
    requirement_id INTEGER NOT NULL REFERENCES job_requirement(id) ON DELETE CASCADE,
    status         TEXT    NOT NULL CHECK (status IN
                       ('MATCHED','PARTIALLY_MATCHED','NOT_EVIDENCED','USER_CONFIRMED_GAP','NEEDS_CONFIRMATION')),
    fact_ids       TEXT,
    evidence_score REAL,
    gap_question   TEXT,
    updated_at     TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);
CREATE UNIQUE INDEX uq_match_pair ON profile_job_match (resume_id, job_id, requirement_id);

-- ---------- 10. 面试/实时辅助元信息 ----------
CREATE TABLE interview_session (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id    INTEGER NOT NULL UNIQUE REFERENCES chat_session(id) ON DELETE CASCADE,
    resume_id     INTEGER REFERENCES resume_document(id) ON DELETE SET NULL,
    job_id        INTEGER REFERENCES job_profile(id) ON DELETE SET NULL,
    mode          TEXT    NOT NULL CHECK (mode IN ('LIVE_ASSIST','MOCK_INTERVIEW')),
    answer_mode   TEXT    CHECK (answer_mode IN ('CONCISE','STANDARD','DEEP','STAR','PRINCIPLE')),
    difficulty    TEXT    CHECK (difficulty IN ('JUNIOR','MID','SENIOR')),
    planned_turns INTEGER,
    status        TEXT    NOT NULL DEFAULT 'ACTIVE'
                          CHECK (status IN ('ACTIVE','FINISHED','CANCELLED')),
    started_at    TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    ended_at      TEXT
);
CREATE INDEX idx_interview_status ON interview_session (status, started_at DESC);

-- ---------- 11. 回答证据关联（防编造的落库证据）----------
CREATE TABLE answer_evidence (
    id                 INTEGER PRIMARY KEY AUTOINCREMENT,
    assistant_message_id INTEGER NOT NULL REFERENCES chat_message(id) ON DELETE CASCADE,
    fact_id            INTEGER REFERENCES project_fact(id) ON DELETE SET NULL,
    support_level      TEXT    NOT NULL CHECK (support_level IN
                           ('SUPPORTED','PARTIAL','UNSUPPORTED','GENERAL')),
    reason             TEXT,
    claim_excerpt      TEXT,
    created_at         TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);
CREATE INDEX idx_answer_evidence_msg ON answer_evidence (assistant_message_id);

-- ---------- 12. chat_session 扩展（仅可空列，不重建表）----------
ALTER TABLE chat_session ADD COLUMN resume_id   INTEGER REFERENCES resume_document(id) ON DELETE SET NULL;
ALTER TABLE chat_session ADD COLUMN job_id      INTEGER REFERENCES job_profile(id) ON DELETE SET NULL;
ALTER TABLE chat_session ADD COLUMN answer_mode TEXT;

-- ---------- 13. 会话训练评价（P6 用，先建表避免后续再迁移）----------
CREATE TABLE interview_evaluation (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    interview_id INTEGER NOT NULL REFERENCES interview_session(id) ON DELETE CASCADE,
    turn_no      INTEGER,
    dimension    TEXT    NOT NULL CHECK (dimension IN
                     ('TECH_ACCURACY','TECH_DEPTH','PROJECT_EXPRESSION','LOGIC','JD_COVERAGE')),
    score        INTEGER CHECK (score BETWEEN 1 AND 5),
    rationale    TEXT,
    quote        TEXT,
    created_at   TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);
CREATE INDEX idx_eval_interview ON interview_evaluation (interview_id, turn_no);
