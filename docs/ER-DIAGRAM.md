# Interview Copilot ER 图（ER-DIAGRAM.md）

> **V0.2 增量（2026-12-26）**：本文主体仍描述 V0.1 契约（已冻结的 V0.1 基线/交付文档）；V0.2 新增的数据表、API、错误码、权限与隐私变化见 [V0.2-IMPLEMENTATION.md](./V0.2-IMPLEMENTATION.md) 与 ADR-021～026。


| 项目 | 内容 |
|---|---|
| 文档名称 | ER-DIAGRAM.md — Interview Copilot 实体关系图 |
| 文档版本 | v1.0.0（对应产品版本 0.1.0） |
| 编写日期 | 2026-11-30 |
| 状态 | 初稿，待评审 |
| 事实来源 | `docs/_design-baseline.md` §6（数据模型基线）与 `docs/DATABASE.md`（V1/V2 迁移原文、数据字典、§10 规划 DDL） |
| 关联文档 | DATABASE.md、ARCHITECTURE.md、PRD.md、API.md、AI-INTEGRATION.md、SECURITY.md、TASK-PLAN.md |
| 读者 | 后端开发、测试、评审 |

> **一致性声明**：本文件是 `DATABASE.md` 的图形化投影。实体名 = 表名（大写化展示），字段名/类型/唯一约束以外键关系**逐一对应 `DATABASE.md` §4（V0.1 数据字典）与 §10.2/§10.3（规划 DDL）**。若两文件冲突，以 `DATABASE.md` 为准并立即修订本文件（§10 维护规则）。本文件不引入任何 `DATABASE.md` 中不存在的表/列/关系。
>
> **范围**：V0.1 真实存在的 7 张业务表 + 规划中（V0.1 **不创建**）的 6 张表。规划中实体在图中使用**虚线关系（`..`）**并在关系标签/实体注释中标注"规划中"。

---

## 1. 图例与约定

### 1.1 关系线含义

| 图形 | Mermaid 写法 | 含义 |
|---|---|---|
| 实线 | `||--o{` | **物理外键**关系（DDL 中有 `REFERENCES ...`），删除行为由 `ON DELETE` 决定 |
| 实线（可选） | `\|o--o{` | 物理外键但子表外键列可空（`SET NULL`） |
| 虚线 | `|o..o{` / `||..o{` | **无物理外键**：逻辑引用（应用层保证）**或**规划中关系（V0.1 不创建） |
| 虚线（规划） | `|o..o{` / `||..o{` | 规划中实体之间的关系（父侧可为 0..1 或恰好 1），V0.1 不创建 |

### 1.2 基数读法

Mermaid 关系按 `父实体 <符号> 子实体` 书写，符号两端描述"子实体一侧可对应多少个父实体 / 父实体一侧可对应多少个子实体"：

| 基数符号 | 含义 | 本项目示例 |
|---|---|---|
| `||` | 恰好 1 | 每条 `ai_model` 必须属于 1 个 `ai_provider` |
| `\|o` | 0 或 1 | `chat_session.provider_id` 可空：会话可关联 0 或 1 个供应商 |
| `o{` | 0 或 N | 1 个供应商可有 0..N 个模型 |
| `\|o`（右端） | 0 或 1 | 1 个问题最多 1 条评估（规划中） |

### 1.3 字段标记

| 标记 | 含义 |
|---|---|
| `PK` | 主键（`INTEGER PRIMARY KEY AUTOINCREMENT`，`app_setting.setting_key` 为 TEXT 主键） |
| `FK` | 物理外键列（DDL 中声明 `REFERENCES`） |
| `UK` | 单列唯一约束（`UNIQUE`）；复合唯一在字段注释中标注 |
| `"注释"` | 字段语义、可空性、默认值、枚举/复合约束说明（完整约束见 DATABASE.md §4/§6） |

> 图中不重复标注"可空/非空"：以 DATABASE.md 数据字典的"可空"列为准；图中关键可空列在注释里以"可空"标出。

---

## 2. 全局 ER 图（V0.1 实体 + 规划中实体）

> 实线 = V0.1 物理外键；虚线 = 逻辑引用或规划中关系。规划中实体在实体注释中标注"规划中"。

```mermaid
erDiagram
    AI_PROVIDER ||--o{ AI_MODEL : "拥有 1:N"
    AI_PROVIDER |o--o{ CHAT_SESSION : "默认供应商 1:N"
    CHAT_SESSION ||--o{ CHAT_MESSAGE : "包含 1:N"
    AI_PROVIDER |o..o{ CHAT_MESSAGE : "消息供应商快照 逻辑引用"
    PROMPT_TEMPLATE |o..o{ CHAT_SESSION : "prompt_code 逻辑引用"
    CHAT_SESSION |o..o{ AI_CALL_LOG : "session_id 逻辑引用"
    CHAT_MESSAGE |o..o{ AI_CALL_LOG : "message_id 逻辑引用"
    AI_PROVIDER |o..o{ MOCK_INTERVIEW : "规划中 1:N"
    MOCK_INTERVIEW ||..o{ INTERVIEW_ROUND : "规划中 1:N"
    INTERVIEW_ROUND ||..o{ INTERVIEW_QUESTION : "规划中 1:N"
    INTERVIEW_QUESTION ||..o| ANSWER_EVALUATION : "规划中 1:0..1"
    KNOWLEDGE_DOCUMENT ||..o{ KNOWLEDGE_CHUNK : "规划中 1:N"

    APP_SETTING {
        TEXT setting_key PK "设置键，点分命名"
        TEXT setting_value "字符串化设置值"
        TEXT updated_at "UTC ISO-8601 毫秒"
    }

    AI_PROVIDER {
        INTEGER id PK "自增主键"
        TEXT code UK "供应商唯一编码"
        TEXT name "显示名称"
        TEXT protocol "枚举 OPENAI_COMPATIBLE/ANTHROPIC/GEMINI"
        TEXT base_url "API 基地址，自定义兼容可为空串"
        TEXT credential_ref "凭据引用名，可空，不含密钥"
        TEXT key_hint "Key 末 4 位掩码，可空"
        TEXT extra_headers "自定义请求头 JSON，可空"
        INTEGER enabled "0/1，默认 1"
        INTEGER is_builtin "0/1，默认 0"
        INTEGER sort_order "排序权重，默认 0"
        TEXT created_at "UTC ISO-8601 毫秒"
        TEXT updated_at "UTC ISO-8601 毫秒"
    }

    AI_MODEL {
        INTEGER id PK "自增主键"
        INTEGER provider_id FK "REFERENCES ai_provider(id) ON DELETE CASCADE"
        TEXT model_key "供应商侧模型标识，UNIQUE(provider_id, model_key)"
        TEXT display_name "UI 显示名"
        INTEGER context_window "上下文窗口 token，可空"
        INTEGER max_output_tokens "最大输出 token，可空"
        INTEGER supports_stream "0/1，默认 1"
        INTEGER supports_reasoning "0/1，默认 0"
        REAL default_temperature "默认温度，默认 0.7"
        INTEGER is_default "0/1，默认 0"
        INTEGER enabled "0/1，默认 1"
        INTEGER sort_order "排序权重，默认 0"
        TEXT created_at "UTC ISO-8601 毫秒"
        TEXT updated_at "UTC ISO-8601 毫秒"
    }

    PROMPT_TEMPLATE {
        INTEGER id PK "自增主键"
        TEXT code UK "模板唯一编码"
        TEXT name "显示名称"
        TEXT scene "枚举 QA/MOCK_INTERVIEW/WRITTEN_TEST"
        TEXT content "模板正文，含 question/context/scene 变量"
        TEXT variables "变量 JSON 数组，可空"
        INTEGER is_builtin "0/1，默认 0"
        TEXT created_at "UTC ISO-8601 毫秒"
        TEXT updated_at "UTC ISO-8601 毫秒"
    }

    CHAT_SESSION {
        INTEGER id PK "自增主键"
        TEXT title "会话标题"
        TEXT scene "场景，默认 QA"
        INTEGER provider_id FK "REFERENCES ai_provider(id) ON DELETE SET NULL，可空"
        TEXT model_key "默认模型标识，可空"
        TEXT prompt_code "模板编码覆盖，可空，逻辑引用"
        TEXT system_prompt "会话级系统提示词覆盖，可空"
        INTEGER message_count "消息条数，默认 0，应用层维护"
        INTEGER pinned "0/1，默认 0"
        INTEGER archived "0/1，默认 0"
        TEXT created_at "UTC ISO-8601 毫秒"
        TEXT updated_at "UTC ISO-8601 毫秒"
        TEXT last_message_at "最后消息时间，可空"
    }

    CHAT_MESSAGE {
        INTEGER id PK "自增主键"
        INTEGER session_id FK "REFERENCES chat_session(id) ON DELETE CASCADE"
        INTEGER seq "会话内顺序，UNIQUE(session_id, seq)"
        TEXT role "枚举 system/user/assistant"
        TEXT content "正文，默认空串"
        TEXT reasoning_content "推理内容，可空"
        TEXT status "枚举 PENDING/STREAMING/COMPLETED/FAILED/CANCELLED"
        INTEGER provider_id "供应商快照，可空，无外键"
        TEXT model_key "模型快照，可空"
        INTEGER prompt_tokens "输入 token，可空"
        INTEGER completion_tokens "输出 token，可空"
        INTEGER latency_ms "耗时毫秒，可空"
        TEXT error_code "错误码，可空"
        TEXT error_message "脱敏错误信息，可空"
        TEXT created_at "UTC ISO-8601 毫秒"
    }

    AI_CALL_LOG {
        INTEGER id PK "自增主键"
        TEXT request_id UK "请求唯一标识"
        INTEGER session_id "逻辑关联会话，可空，无外键"
        INTEGER message_id "逻辑关联消息，可空，无外键"
        TEXT provider_code "供应商编码快照，可空，无外键"
        TEXT model_key "模型标识快照，可空"
        TEXT status "SUCCESS/FAILED/CANCELLED"
        INTEGER http_status "上游 HTTP 状态码，可空"
        TEXT error_code "稳定错误码，可空"
        INTEGER prompt_tokens "输入 token，可空"
        INTEGER completion_tokens "输出 token，可空"
        INTEGER total_tokens "总 token，可空"
        INTEGER usage_estimated "0/1，默认 0"
        INTEGER latency_ms "耗时毫秒，可空"
        TEXT created_at "UTC ISO-8601 毫秒"
    }

    KNOWLEDGE_DOCUMENT {
        INTEGER id PK "规划中，V0.1 不创建"
        TEXT title "文档标题"
        TEXT source_type "枚举 TEXT/MARKDOWN/PDF/DOCX/URL"
        TEXT source_uri "来源地址，可空"
        TEXT content_hash "内容哈希，可空"
        INTEGER file_size "文件大小，可空"
        INTEGER chunk_count "分块数，默认 0"
        TEXT status "枚举 PENDING/PARSING/READY/FAILED"
        TEXT error_message "错误信息，可空"
        TEXT created_at "UTC ISO-8601 毫秒"
        TEXT updated_at "UTC ISO-8601 毫秒"
    }

    KNOWLEDGE_CHUNK {
        INTEGER id PK "规划中，V0.1 不创建"
        INTEGER document_id FK "REFERENCES knowledge_document(id) ON DELETE CASCADE"
        INTEGER chunk_index "分块序号，UNIQUE(document_id, chunk_index)"
        TEXT content "分块正文"
        INTEGER token_count "token 数，可空"
        BLOB embedding "向量，可空"
        TEXT embedding_model "向量模型，可空"
        TEXT created_at "UTC ISO-8601 毫秒"
    }

    MOCK_INTERVIEW {
        INTEGER id PK "规划中，V0.1 不创建"
        TEXT title "面试标题"
        TEXT job_role "目标岗位，可空"
        TEXT difficulty "枚举 JUNIOR/MID/SENIOR，默认 MID"
        INTEGER provider_id FK "REFERENCES ai_provider(id) ON DELETE SET NULL，可空"
        TEXT model_key "模型标识，可空"
        TEXT prompt_code "模板编码，可空"
        TEXT status "枚举 CREATED/IN_PROGRESS/COMPLETED/CANCELLED"
        INTEGER question_count "问题数，默认 0"
        REAL overall_score "综合评分，可空"
        TEXT started_at "开始时间，可空"
        TEXT finished_at "结束时间，可空"
        TEXT created_at "UTC ISO-8601 毫秒"
        TEXT updated_at "UTC ISO-8601 毫秒"
    }

    INTERVIEW_ROUND {
        INTEGER id PK "规划中，V0.1 不创建"
        INTEGER mock_interview_id FK "REFERENCES mock_interview(id) ON DELETE CASCADE"
        INTEGER round_no "轮次号，UNIQUE(mock_interview_id, round_no)"
        TEXT round_type "枚举 SELF_INTRO/TECH/PROJECT/BEHAVIOR"
        TEXT topic "主题，可空"
        TEXT status "枚举 PENDING/IN_PROGRESS/COMPLETED"
        TEXT started_at "开始时间，可空"
        TEXT finished_at "结束时间，可空"
        TEXT created_at "UTC ISO-8601 毫秒"
    }

    INTERVIEW_QUESTION {
        INTEGER id PK "规划中，V0.1 不创建"
        INTEGER round_id FK "REFERENCES interview_round(id) ON DELETE CASCADE"
        INTEGER question_no "问题序号，UNIQUE(round_id, question_no)"
        TEXT content "问题正文"
        TEXT question_type "枚举 OPEN/SINGLE_CHOICE/MULTIPLE_CHOICE/CODE"
        TEXT expected_points "期望要点 JSON，可空"
        TEXT asked_at "提问时间，可空"
        TEXT created_at "UTC ISO-8601 毫秒"
    }

    ANSWER_EVALUATION {
        INTEGER id PK "规划中，V0.1 不创建"
        INTEGER question_id FK "UNIQUE，REFERENCES interview_question(id) ON DELETE CASCADE"
        TEXT answer_content "候选回答，可空"
        REAL score "评分 0-100，CHECK"
        TEXT dimensions "维度评分 JSON，可空"
        TEXT feedback "反馈文本，可空"
        TEXT model_key "评估模型，可空"
        TEXT created_at "UTC ISO-8601 毫秒"
        TEXT updated_at "UTC ISO-8601 毫秒"
    }
```

> 读图提示：`APP_SETTING` 与 `PROMPT_TEMPLATE` 在 V0.1 没有被物理外键引用（`PROMPT_TEMPLATE` 仅通过 `chat_session.prompt_code` 逻辑引用），因此它们在全局图中是"孤岛实体"——这不代表无用，而是由应用层保证引用一致性（§6.3）。

---

## 3. V0.1 核心域子图

### 3.1 供应商与模型域

```mermaid
erDiagram
    AI_PROVIDER ||--o{ AI_MODEL : "1 个供应商拥有 0..N 个模型"
    AI_PROVIDER |o--o{ CHAT_SESSION : "1 个供应商被 0..N 个会话引用"
    PROMPT_TEMPLATE |o..o{ CHAT_SESSION : "prompt_code 逻辑引用 无外键"
    AI_PROVIDER |o..o{ CHAT_MESSAGE : "provider_id 快照 无外键"

    AI_PROVIDER {
        INTEGER id PK
        TEXT code UK
        TEXT protocol
    }
    AI_MODEL {
        INTEGER id PK
        INTEGER provider_id FK
        TEXT model_key "UNIQUE(provider_id, model_key)"
    }
    PROMPT_TEMPLATE {
        INTEGER id PK
        TEXT code UK
        TEXT scene
    }
    CHAT_SESSION {
        INTEGER id PK
        INTEGER provider_id FK "可空 SET NULL"
        TEXT prompt_code "逻辑引用"
    }
    CHAT_MESSAGE {
        INTEGER id PK
        INTEGER provider_id "快照，无外键"
        TEXT model_key
    }
```

要点：删除供应商 → `ai_model` 级联删除、`chat_session.provider_id` 置 NULL、`chat_message.provider_id` 不变（历史快照）。内置供应商只是 `is_builtin=1`，与自定义供应商无结构差异。

### 3.2 问答与会话域

```mermaid
erDiagram
    CHAT_SESSION ||--o{ CHAT_MESSAGE : "1 个会话包含 0..N 条消息"
    CHAT_SESSION |o..o{ AI_CALL_LOG : "session_id 逻辑引用"
    CHAT_MESSAGE |o..o{ AI_CALL_LOG : "message_id 逻辑引用"
    AI_CALL_LOG }o..|| CHAT_SESSION : "日志独立保留 无外键"

    CHAT_SESSION {
        INTEGER id PK
        TEXT title
        INTEGER message_count
        TEXT last_message_at
    }
    CHAT_MESSAGE {
        INTEGER id PK
        INTEGER session_id FK
        INTEGER seq "UNIQUE(session_id, seq)"
        TEXT status
    }
    AI_CALL_LOG {
        INTEGER id PK
        TEXT request_id UK
        INTEGER session_id "逻辑引用"
        INTEGER message_id "逻辑引用"
    }
```

要点：`ai_call_log` 与业务表之间**没有**物理外键，因此删除会话/消息不会被日志阻塞，日志可独立保留（30 天清理策略见 DATABASE.md §8.6，规划中）。`CHAT_SESSION.message_count` 是派生字段，应用层在同一事务内维护。

---

## 4. 规划域 ER 图（V0.1 不创建）

> **以下实体在 V0.1 中不存在**：无迁移文件、无表、无接口。仅用于 V0.2/V0.3 评审与预研，关系全部为虚线并标注"规划中"。

### 4.1 知识库（V3 规划）

```mermaid
erDiagram
    KNOWLEDGE_DOCUMENT ||..o{ KNOWLEDGE_CHUNK : "规划中 1:N"

    KNOWLEDGE_DOCUMENT {
        INTEGER id PK "规划中"
        TEXT title
        TEXT source_type "枚举"
        INTEGER chunk_count
        TEXT status "PENDING/PARSING/READY/FAILED"
    }
    KNOWLEDGE_CHUNK {
        INTEGER id PK "规划中"
        INTEGER document_id FK "CASCADE"
        INTEGER chunk_index "UNIQUE(document_id, chunk_index)"
        TEXT content
        BLOB embedding "可空"
    }
```

### 4.2 模拟面试（V4 规划）

```mermaid
erDiagram
    AI_PROVIDER |o..o{ MOCK_INTERVIEW : "规划中，默认供应商"
    MOCK_INTERVIEW ||..o{ INTERVIEW_ROUND : "规划中 1:N"
    INTERVIEW_ROUND ||..o{ INTERVIEW_QUESTION : "规划中 1:N"
    INTERVIEW_QUESTION ||..o| ANSWER_EVALUATION : "规划中 1:0..1"

    MOCK_INTERVIEW {
        INTEGER id PK "规划中"
        TEXT title
        TEXT status "CREATED/IN_PROGRESS/COMPLETED/CANCELLED"
        REAL overall_score "可空"
    }
    INTERVIEW_ROUND {
        INTEGER id PK "规划中"
        INTEGER mock_interview_id FK "CASCADE"
        INTEGER round_no "UNIQUE(mock_interview_id, round_no)"
    }
    INTERVIEW_QUESTION {
        INTEGER id PK "规划中"
        INTEGER round_id FK "CASCADE"
        INTEGER question_no "UNIQUE(round_id, question_no)"
        TEXT content
    }
    ANSWER_EVALUATION {
        INTEGER id PK "规划中"
        INTEGER question_id FK "UNIQUE，CASCADE"
        REAL score "0-100"
    }
```

> 规划域与 V0.1 的唯一连接点是 `mock_interview.provider_id → ai_provider.id`；知识库域与 V0.1 无结构耦合（若未来用于问答，可在 `chat_session` 增加 `knowledge_enabled` 列，届时走重建表迁移）。

---

## 5. 实体说明

> 每个实体一节：职责、主键、外键、唯一约束、生命周期/写入方、在 DATABASE.md 中的依据。字段级语义（可空/默认/取值约束）以 DATABASE.md 数据字典为准，本节不重复。

### 5.1 `APP_SETTING` — 应用设置（V0.1）

| 项 | 内容 |
|---|---|
| 职责 | 业务设置键值对：主题、语言、默认供应商/模型、上下文条数、自动标题、悬浮窗透明度/置顶、快捷键、隐私开关、托盘开关（12 项） |
| 主键 | `setting_key`（TEXT，主键即唯一） |
| 物理外键 | 无 |
| 唯一约束 | 主键 |
| 关系 | 无物理关系；`ai.defaultProviderId`/`ai.defaultModelKey` 的值逻辑指向供应商/模型（应用层校验、失败回退） |
| 写入方 | `settings/SettingService`（PUT 部分更新） |
| 依据 | DATABASE.md §4.1、§3.2、§6.7 |

### 5.2 `AI_PROVIDER` — AI 供应商（V0.1）

| 项 | 内容 |
|---|---|
| 职责 | 供应商元数据：编码、名称、协议、端点、凭据引用/掩码、额外请求头、启停、内置标记、排序 |
| 主键 | `id` |
| 物理外键 | 无（被引用方） |
| 唯一约束 | `code` UNIQUE |
| 关系 | 1:N `AI_MODEL`（CASCADE）；1:N(可选) `CHAT_SESSION`（SET NULL）；逻辑：`CHAT_MESSAGE.provider_id`、`MOCK_INTERVIEW.provider_id`（规划） |
| 写入方 | `provider/ProviderService`；Key 由 `security/credential/CredentialService` 写 CredMan |
| 依据 | DATABASE.md §4.2、§3.2、§9.3 |

### 5.3 `AI_MODEL` — AI 模型（V0.1）

| 项 | 内容 |
|---|---|
| 职责 | 供应商下模型清单、能力标记（流式/推理）、上下文/输出上限、默认温度、默认模型、启停、排序 |
| 主键 | `id` |
| 物理外键 | `provider_id → ai_provider.id`（`ON DELETE CASCADE`） |
| 唯一约束 | `UNIQUE(provider_id, model_key)` |
| 关系 | N:1 `AI_PROVIDER`；被 `chat_session`/`chat_message` 以 `model_key` 字符串逻辑引用（无外键） |
| 写入方 | `provider/ModelService`（手工新增、同步 upsert） |
| 依据 | DATABASE.md §4.3、§6.2 |

### 5.4 `PROMPT_TEMPLATE` — 提示词模板（V0.1）

| 项 | 内容 |
|---|---|
| 职责 | 系统提示词模板：编码、名称、场景、正文、变量声明、内置标记 |
| 主键 | `id` |
| 物理外键 | 无 |
| 唯一约束 | `code` UNIQUE |
| 关系 | 被 `chat_session.prompt_code` 逻辑引用（无外键；找不到时回退 `QA_DEFAULT`） |
| 写入方 | `prompt/PromptService`；V2 写入 3 个内置模板 |
| 依据 | DATABASE.md §4.4、§3.2、§6.7 |

### 5.5 `CHAT_SESSION` — 会话（V0.1）

| 项 | 内容 |
|---|---|
| 职责 | 会话标题、场景、默认供应商/模型、提示词覆盖、消息统计、置顶/归档 |
| 主键 | `id` |
| 物理外键 | `provider_id → ai_provider.id`（`ON DELETE SET NULL`，可空） |
| 唯一约束 | 无（主键除外） |
| 关系 | 1:N `CHAT_MESSAGE`（CASCADE）；N:1(可选) `AI_PROVIDER`；逻辑：`prompt_code`、`model_key`、`ai_call_log.session_id` |
| 写入方 | `chat/SessionService`、`chat/ChatService`（自动建会话） |
| 依据 | DATABASE.md §4.5、§6.2、§6.6 |

### 5.6 `CHAT_MESSAGE` — 消息（V0.1）

| 项 | 内容 |
|---|---|
| 职责 | user/assistant/system 消息正文、推理内容、状态机、供应商/模型快照、token/延迟/错误 |
| 主键 | `id` |
| 物理外键 | `session_id → chat_session.id`（`ON DELETE CASCADE`） |
| 唯一约束 | `UNIQUE(session_id, seq)` |
| 关系 | N:1 `CHAT_SESSION`；`provider_id` 指向供应商仅快照（无外键）；逻辑：`ai_call_log.message_id` |
| 写入方 | `chat/MessageService`（流式分批更新，§6.5 STREAM-05） |
| 依据 | DATABASE.md §4.6、§6.4、§6.5 |

### 5.7 `AI_CALL_LOG` — AI 调用日志（V0.1）

| 项 | 内容 |
|---|---|
| 职责 | 请求级运行元数据：requestId、会话/消息引用、供应商/模型快照、结果、HTTP 状态、错误码、token、耗时、估算标记 |
| 主键 | `id` |
| 物理外键 | **无**（刻意：日志独立保留，不受会话/消息删除影响） |
| 唯一约束 | `request_id` UNIQUE（重复请求 409 的兜底） |
| 关系 | 逻辑 N:1 `CHAT_SESSION`、N:1 `CHAT_MESSAGE`（均可空，无外键） |
| 写入方 | `ai/UsageRecorder`（每次上游请求结束/失败/取消时写） |
| 依据 | DATABASE.md §4.7、§6.2、§8.6、§9.2 |

### 5.8 `KNOWLEDGE_DOCUMENT` — 知识库文档（V3 规划）

| 项 | 内容 |
|---|---|
| 职责 | 知识库文档元数据：标题、来源类型、来源 URI、内容哈希、大小、分块数、解析状态 |
| 主键 | `id` |
| 物理外键 | 无（被引用方，规划） |
| 唯一约束 | 无（V0.3 可考虑 `content_hash` 唯一，待评审） |
| 关系 | 1:N `KNOWLEDGE_CHUNK`（规划，CASCADE） |
| 状态 | **规划中，V0.1 不创建** |
| 依据 | DATABASE.md §10.2 |

### 5.9 `KNOWLEDGE_CHUNK` — 知识库分块（V3 规划）

| 项 | 内容 |
|---|---|
| 职责 | 文档分块正文、token 数、向量与向量模型 |
| 主键 | `id` |
| 物理外键 | `document_id → knowledge_document.id`（规划，CASCADE） |
| 唯一约束 | `UNIQUE(document_id, chunk_index)` |
| 关系 | N:1 `KNOWLEDGE_DOCUMENT` |
| 状态 | **规划中，V0.1 不创建** |
| 依据 | DATABASE.md §10.2 |

### 5.10 `MOCK_INTERVIEW` — 模拟面试（V4 规划）

| 项 | 内容 |
|---|---|
| 职责 | 模拟面试会话：标题、岗位、难度、默认供应商/模型/模板、状态、问题数、综合评分、开始/结束时间 |
| 主键 | `id` |
| 物理外键 | `provider_id → ai_provider.id`（规划，SET NULL，可空） |
| 唯一约束 | 无（主键除外） |
| 关系 | 1:N `INTERVIEW_ROUND`（规划，CASCADE）；N:1(可选) `AI_PROVIDER` |
| 状态 | **规划中，V0.1 不创建** |
| 依据 | DATABASE.md §10.3 |

### 5.11 `INTERVIEW_ROUND` — 面试轮次（V4 规划）

| 项 | 内容 |
|---|---|
| 职责 | 轮次号、轮次类型、主题、状态、开始/结束时间 |
| 主键 | `id` |
| 物理外键 | `mock_interview_id → mock_interview.id`（规划，CASCADE） |
| 唯一约束 | `UNIQUE(mock_interview_id, round_no)` |
| 关系 | N:1 `MOCK_INTERVIEW`；1:N `INTERVIEW_QUESTION`（规划） |
| 状态 | **规划中，V0.1 不创建** |
| 依据 | DATABASE.md §10.3 |

### 5.12 `INTERVIEW_QUESTION` — 面试问题（V4 规划）

| 项 | 内容 |
|---|---|
| 职责 | 问题序号、正文、题型、期望要点、提问时间 |
| 主键 | `id` |
| 物理外键 | `round_id → interview_round.id`（规划，CASCADE） |
| 唯一约束 | `UNIQUE(round_id, question_no)` |
| 关系 | N:1 `INTERVIEW_ROUND`；1:0..1 `ANSWER_EVALUATION`（规划） |
| 状态 | **规划中，V0.1 不创建** |
| 依据 | DATABASE.md §10.3 |

### 5.13 `ANSWER_EVALUATION` — 回答评估（V4 规划）

| 项 | 内容 |
|---|---|
| 职责 | 候选回答、0–100 评分、维度评分 JSON、反馈、评估模型 |
| 主键 | `id` |
| 物理外键 | `question_id → interview_question.id`（规划，CASCADE） |
| 唯一约束 | `question_id` UNIQUE（表达 1:0..1） |
| 关系 | 1:1(可选) `INTERVIEW_QUESTION` |
| 状态 | **规划中，V0.1 不创建** |
| 依据 | DATABASE.md §10.3 |

---

## 6. 关系说明

| 编号 | 父实体 | 子实体 | 基数 | 物理外键 | 外键列 | ON DELETE | 说明 |
|---|---|---|---|---|---|---|---|
| R-01 | `AI_PROVIDER` | `AI_MODEL` | 1:N | 是 | `ai_model.provider_id` | CASCADE | 删除供应商即删除其模型，不允许孤儿模型（`idx_ai_model_provider`） |
| R-02 | `AI_PROVIDER` | `CHAT_SESSION` | 1:N（子侧可选） | 是 | `chat_session.provider_id` | SET NULL | 删除供应商保留历史会话；会话可重新指定供应商 |
| R-03 | `CHAT_SESSION` | `CHAT_MESSAGE` | 1:N | 是 | `chat_message.session_id` | CASCADE | 删除会话即删除消息；`DELETE /chat/sessions/{id}` 依赖此行为 |
| R-04 | `AI_PROVIDER` | `CHAT_MESSAGE` | 1:N（逻辑） | 否 | `chat_message.provider_id` | — | 消息保存生成时的供应商 id 快照；供应商删除/改名不影响历史展示 |
| R-05 | `PROMPT_TEMPLATE` | `CHAT_SESSION` | 1:N（子侧可选，逻辑） | 否 | `chat_session.prompt_code` | — | 模板编码逻辑引用；模板缺失时回退 `QA_DEFAULT` |
| R-06 | `CHAT_SESSION` | `AI_CALL_LOG` | 1:N（逻辑） | 否 | `ai_call_log.session_id` | — | 日志独立保留；允许 session 已删除后日志仍存在 |
| R-07 | `CHAT_MESSAGE` | `AI_CALL_LOG` | 1:N（逻辑） | 否 | `ai_call_log.message_id` | — | 失败/取消请求可能没有 message_id（NULL） |
| R-08 | `AI_PROVIDER` | `MOCK_INTERVIEW` | 1:N（规划） | 计划中 | `mock_interview.provider_id` | SET NULL | **规划中**，V0.1 不创建；删除供应商保留面试记录 |
| R-09 | `MOCK_INTERVIEW` | `INTERVIEW_ROUND` | 1:N（规划） | 计划中 | `interview_round.mock_interview_id` | CASCADE | **规划中**；删除面试即删除轮次 |
| R-10 | `INTERVIEW_ROUND` | `INTERVIEW_QUESTION` | 1:N（规划） | 计划中 | `interview_question.round_id` | CASCADE | **规划中**；删除轮次即删除问题 |
| R-11 | `INTERVIEW_QUESTION` | `ANSWER_EVALUATION` | 1:0..1（规划） | 计划中 | `answer_evaluation.question_id`（UNIQUE） | CASCADE | **规划中**；每个问题最多一条评估 |
| R-12 | `KNOWLEDGE_DOCUMENT` | `KNOWLEDGE_CHUNK` | 1:N（规划） | 计划中 | `knowledge_chunk.document_id` | CASCADE | **规划中**；删除文档即删除分块 |

> "计划中"表示该关系在 V0.1 的 DDL 中**不存在**，仅出现在 DATABASE.md §10 规划稿；不得据此编写 V0.1 外键代码或测试断言存在。

---

## 7. 基数与唯一性汇总

### 7.1 全部 UNIQUE 约束（V0.1）

| 表 | 唯一键 | 类型 | 冲突语义 |
|---|---|---|---|
| `app_setting` | `setting_key` | 主键 | 设置键唯一 |
| `ai_provider` | `code` | 单列 UNIQUE | 供应商编码全局唯一 |
| `ai_model` | `(provider_id, model_key)` | 复合 UNIQUE | 同一供应商下模型标识唯一 |
| `prompt_template` | `code` | 单列 UNIQUE | 模板编码全局唯一 |
| `chat_message` | `(session_id, seq)` | 复合 UNIQUE | 会话内顺序号唯一 |
| `ai_call_log` | `request_id` | 单列 UNIQUE | 请求 ID 全局唯一（幂等兜底） |

### 7.2 全部外键（V0.1）

| 子表 | 外键列 | 父表 | 删除动作 | 是否可空 | 索引 |
|---|---|---|---|---|---|
| `ai_model` | `provider_id` | `ai_provider` | CASCADE | 否 | `idx_ai_model_provider` |
| `chat_session` | `provider_id` | `ai_provider` | SET NULL | 是 | 无（会话量小，全表可接受） |
| `chat_message` | `session_id` | `chat_session` | CASCADE | 否 | `idx_chat_message_session` |

### 7.3 关系基数一览

| 关系 | 基数 | 说明 |
|---|---|---|
| 供应商 → 模型 | 1 : 0..N | 供应商可无模型（`openai-compatible` 初始为空） |
| 供应商 → 会话 | 1 : 0..N（会话侧 0..1 供应商） | 供应商删除后会话仍存在 |
| 会话 → 消息 | 1 : 0..N | 新会话无消息；`last_message_at` 为 NULL |
| 会话/消息 → 调用日志 | 1 : 0..N（日志侧 0..1） | 日志无物理外键 |
| 模板 → 会话 | 1 : 0..N（会话侧 0..1） | 无物理外键 |
| 文档 → 分块（规划） | 1 : 0..N | V0.1 不创建 |
| 面试 → 轮次 → 问题 → 评估（规划） | 1 : N : N : 0..1 | V0.1 不创建 |

---

## 8. 关键业务约束（ER 视角）

| 编号 | 约束 | ER/DB 表达 | 保证方 |
|---|---|---|---|
| BC-01 | 同一会话内消息按 `seq` 严格递增且唯一 | `UNIQUE(session_id, seq)`；应用层分配 `MAX(seq)+1` | DB 唯一索引 + 应用层 |
| BC-02 | 同一会话同一时刻最多一条 `STREAMING` 消息 | 无 DB 约束（基线索引固定）；会话锁 + 启动恢复扫描 | 应用层（DATABASE.md §6.5） |
| BC-03 | 删除会话必须删除其全部消息 | `chat_message.session_id` FK CASCADE | DB |
| BC-04 | 删除供应商：模型级联删、会话置空、历史消息快照保留 | R-01/R-02/R-04 | DB + 应用层（先删凭据后删行） |
| BC-05 | 调用日志不随会话/消息删除 | `ai_call_log` 无物理外键 | DB 设计 |
| BC-06 | 会话的 `prompt_code` 失效时回退默认模板 | R-05 逻辑关系 + 应用层回退 | 应用层 |
| BC-07 | 默认供应商/模型设置可失效但不阻断启动 | 逻辑引用 + 应用层回退到可用项 | 应用层 |
| BC-08 | `message_count`/`last_message_at` 是派生数据，可重算 | 无 DB 约束；提供重算 SQL | 应用层（DATABASE.md §6.6） |
| BC-09 | 外键必须每个连接开启，否则 RESTRICT/CASCADE 不生效 | JDBC URL `foreign_keys=on` | 配置 + 测试 |
| BC-10 | 规划中实体不得出现在 V0.1 的 schema/查询/断言 | 无表；迁移测试断言不存在 | 迁移测试（TASK-007） |
| BC-11 | 所有时间列写 UTC ISO-8601 毫秒 | TEXT + DDL 默认 `strftime` | DB 默认 + 应用层 |
| BC-12 | 所有布尔列只能为 0/1 | `CHECK (col IN (0,1))` | DB |

**删除链路全景（V0.1）**：

```text
DELETE ai_provider (id=2)
  ├─ ai_model.provider_id=2            → CASCADE 删除
  ├─ chat_session.provider_id=2        → SET NULL（会话保留）
  ├─ chat_message.provider_id=2        → 不变（无外键，历史快照）
  └─ ai_call_log.provider_code='deepseek' → 不变（无外键，日志保留）

DELETE chat_session (id=12)
  ├─ chat_message.session_id=12        → CASCADE 删除
  └─ ai_call_log.session_id=12         → 不变（无外键，日志保留）
```

> 完整删除事务与凭据清理顺序见 DATABASE.md §6.2；删除链路不得逆序（先凭据后 DB）。

---

## 9. 与 DATABASE.md 字段对应核对表

> 核对方式：以 `DATABASE.md` §4 数据字典/§3.1 DDL 为基准，逐表比对 ER 图中实体的字段集合与顺序（§2 全局图）。下表为核对结果记录；两文件由同一作者在同一基线会话内维护，任何字段变更必须同时改两处（§10）。
>
> 列名以 DATABASE.md 顺序列出；ER 图中字段顺序与之一致。

### 9.1 V0.1 实体核对

| 实体（ER） | 对应表 | 列数 | 字段（顺序） | DATABASE.md 依据 | 结论 |
|---|---|---|---|---|---|
| `APP_SETTING` | `app_setting` | 3 | `setting_key`, `setting_value`, `updated_at` | §4.1 / §3.1 | 一致 |
| `AI_PROVIDER` | `ai_provider` | 13 | `id`, `code`, `name`, `protocol`, `base_url`, `credential_ref`, `key_hint`, `extra_headers`, `enabled`, `is_builtin`, `sort_order`, `created_at`, `updated_at` | §4.2 / §3.1 | 一致 |
| `AI_MODEL` | `ai_model` | 14 | `id`, `provider_id`, `model_key`, `display_name`, `context_window`, `max_output_tokens`, `supports_stream`, `supports_reasoning`, `default_temperature`, `is_default`, `enabled`, `sort_order`, `created_at`, `updated_at` | §4.3 / §3.1 | 一致 |
| `PROMPT_TEMPLATE` | `prompt_template` | 9 | `id`, `code`, `name`, `scene`, `content`, `variables`, `is_builtin`, `created_at`, `updated_at` | §4.4 / §3.1 | 一致 |
| `CHAT_SESSION` | `chat_session` | 13 | `id`, `title`, `scene`, `provider_id`, `model_key`, `prompt_code`, `system_prompt`, `message_count`, `pinned`, `archived`, `created_at`, `updated_at`, `last_message_at` | §4.5 / §3.1 | 一致 |
| `CHAT_MESSAGE` | `chat_message` | 15 | `id`, `session_id`, `seq`, `role`, `content`, `reasoning_content`, `status`, `provider_id`, `model_key`, `prompt_tokens`, `completion_tokens`, `latency_ms`, `error_code`, `error_message`, `created_at` | §4.6 / §3.1 | 一致 |
| `AI_CALL_LOG` | `ai_call_log` | 15 | `id`, `request_id`, `session_id`, `message_id`, `provider_code`, `model_key`, `status`, `http_status`, `error_code`, `prompt_tokens`, `completion_tokens`, `total_tokens`, `usage_estimated`, `latency_ms`, `created_at` | §4.7 / §3.1 | 一致 |

### 9.2 规划实体核对（V0.1 不创建）

| 实体（ER） | 规划表 | 列数 | 字段（顺序） | DATABASE.md 依据 | 结论 |
|---|---|---|---|---|---|
| `KNOWLEDGE_DOCUMENT` | `knowledge_document` | 11 | `id`, `title`, `source_type`, `source_uri`, `content_hash`, `file_size`, `chunk_count`, `status`, `error_message`, `created_at`, `updated_at` | §10.2 | 一致（规划） |
| `KNOWLEDGE_CHUNK` | `knowledge_chunk` | 8 | `id`, `document_id`, `chunk_index`, `content`, `token_count`, `embedding`, `embedding_model`, `created_at` | §10.2 | 一致（规划） |
| `MOCK_INTERVIEW` | `mock_interview` | 14 | `id`, `title`, `job_role`, `difficulty`, `provider_id`, `model_key`, `prompt_code`, `status`, `question_count`, `overall_score`, `started_at`, `finished_at`, `created_at`, `updated_at` | §10.3 | 一致（规划） |
| `INTERVIEW_ROUND` | `interview_round` | 9 | `id`, `mock_interview_id`, `round_no`, `round_type`, `topic`, `status`, `started_at`, `finished_at`, `created_at` | §10.3 | 一致（规划） |
| `INTERVIEW_QUESTION` | `interview_question` | 8 | `id`, `round_id`, `question_no`, `content`, `question_type`, `expected_points`, `asked_at`, `created_at` | §10.3 | 一致（规划） |
| `ANSWER_EVALUATION` | `answer_evaluation` | 9 | `id`, `question_id`, `answer_content`, `score`, `dimensions`, `feedback`, `model_key`, `created_at`, `updated_at` | §10.3 | 一致（规划） |

### 9.3 关系/约束核对

| 检查项 | ER-DIAGRAM.md | DATABASE.md | 结论 |
|---|---|---|---|
| 物理外键数量 | 3（R-01/R-02/R-03） | §6.2 表 3 行 | 一致 |
| 逻辑关系 | R-04/R-05/R-06/R-07 | §6.2 "刻意不建外键"表、§6.7 | 一致 |
| 规划关系 | R-08..R-12（虚线、标注规划中） | §10.2/§10.3 | 一致 |
| 4 个索引 | 未在 ER 图重复画索引 | §5.1 | 一致（索引属于物理实现，不进入 ER 图） |
| 布尔 0/1 | 图中注释标注 | §1.2 DP-04、§4 | 一致 |
| 时间 UTC | 图中注释标注 | §1.2 DP-03、§4 | 一致 |

> 本核对表是**文档级核对**记录，不是自动化测试结果；ER 图不参与运行时校验。

---

## 10. 维护规则

1. **单一事实源**：字段/类型/约束以 `DATABASE.md`（其上游是 `_design-baseline.md` §6）为准；本文件只做关系表达。发现不一致时先修 DATABASE.md（若确属基线变更，先更新基线并登记 ADR），再同步本文件。
2. **新增表/字段**：必须同时在 `DATABASE.md`（数据字典 + 迁移原文/规划）与 `ER-DIAGRAM.md`（实体字段块 + 关系 + §9 核对表）落地，并在两文件"变更记录"登记。
3. **规划转实施**：V3/V4 落地时，把 §4 规划图从虚线改为实线、移除"规划中"标注、把 §10.2/§10.3 的 DDL 移入 `DATABASE.md` §3 迁移原文；同步更新 ER 图实体说明。
4. **图的可读性**：全局图 ≤ 13 实体；超过时拆子图；关系数量增长时补充 §6 关系表编号（R-xx 只增不改）。
5. **禁止**：在 ER 图中出现基线/DATABASE.md 未定义的实体或字段；用 ER 图替代 DDL；把规划实体画成实线。
6. **评审点**：评审 DATABASE.md 时同步检查本文件 §9 核对表是否仍为"一致"。

---

## 11. 变更记录

| 版本 | 日期 | 作者 | 变更说明 |
|---|---|---|---|
| v1.0.0 | 2026-11-30 | 数据库设计（子任务） | 初稿：图例、全局 ER 图（V0.1 7 实体 + 规划 6 实体）、核心子图、实体说明、关系表、基数/唯一汇总、业务约束、与 DATABASE.md 字段核对表、维护规则 |

---

## 12. 验收自检清单

### 12.1 覆盖与一致性

- [x] mermaid `erDiagram` 覆盖 V0.1 全部 7 个实体：`APP_SETTING`、`AI_PROVIDER`、`AI_MODEL`、`PROMPT_TEMPLATE`、`CHAT_SESSION`、`CHAT_MESSAGE`、`AI_CALL_LOG`
- [x] 覆盖 V0.1 全部 3 条物理外键关系（供应商→模型、供应商→会话、会话→消息），并标注 1:N 基数与 ON DELETE 动作
- [x] 覆盖全部逻辑引用关系（消息供应商快照、模板 prompt_code、日志 session/message），并说明无外键原因
- [x] 规划中 6 个实体全部以虚线关系（`..`）呈现，实体/关系/字段注释均标注"规划中/规划中，V0.1 不创建"
- [x] 每个实体标注 PK/FK/UK；复合唯一在字段注释中标注
- [x] 实体字段集合/顺序与 DATABASE.md §4/§10 一致（§9 核对表，13 实体全部核对）
- [x] 未出现 DATABASE.md 未定义的实体/字段/关系
- [x] 未把规划实体画成实线，未声称规划功能已实现
- [x] 文档头含版本/日期/状态/事实来源/关联文档
- [x] 含图例与基数读法说明
- [x] 含实体说明、关系说明、关键业务约束、删除链路
- [x] 含与 DATABASE.md 的字段对应核对表
- [x] 含维护规则
- [x] 文末附验收自检清单

### 12.2 已知限制

- [x] 本文件是文档级 ER 表达，不是可执行 schema；真实 DDL 以 DATABASE.md §3 为准
- [x] ER 图不表达索引、触发器、连接池等物理实现细节（在 DATABASE.md §5/§8 说明）
- [x] mermaid 渲染结果依赖读者环境；文本结构已按 mermaid `erDiagram` 语法书写（实线 `--` / 虚线 `..` / 基数符号）
- [x] 规划实体信息来自基线 §6.3 的版本规划与 DATABASE.md §10 草案，实施前须重新评审

---

*（本文件结束）*

