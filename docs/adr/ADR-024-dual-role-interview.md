# ADR-024：V0.2 双角色面试与角色映射

- 状态：**已批准**（2026-12-04，第二轮决策）
- 追加位置：ADR-023 之后（**追加式**；`docs/_design-baseline.md` §14 的 ADR 表为冻结内容，不修改）
- 关联：ADR-015（V0.1 范围）、ADR-021（数据模型）、ADR-022（防编造）、ADR-025（STT）
- 影响文档：PRD.md、ARCHITECTURE.md、DATABASE.md、API.md、AI-INTEGRATION.md

---

## 1. 背景

V0.2 需要支持两种角色：

1. **AI 面试官**：AI 提问，用户（候选人）回答；
2. **AI 被面试人**：用户（面试官）提问，**AI 扮演用户本人**回答。

已确认：AI 被面试人**只模拟用户本人**，不提供"理想候选人"选项；无相关经历时按 C 方案（先声明无经历 → 再讲通用原理），不得冒充。

ADR-015 原文为"**V0.1 不做**截屏/OCR/知识库/模拟面试"——约束的是 V0.1 范围；V0.2 实现模拟面试属既定演进，**不修改 ADR-015 原文**，由本 ADR 承接。

## 2. 决策

### 2.1 数据模型（只增可空列，V5 迁移）

在 V3 已建的 `interview_session` 上追加：

| 列 | 取值 | 说明 |
|---|---|---|
| `user_role` | `CANDIDATE` / `INTERVIEWER` | 用户在面试中的角色 |
| `ai_persona` | `SELF`（当前唯一值） | AI 扮演对象；**不提供 IDEAL 选项**（约束写在 CHECK 里） |
| `transcript_retention` | `SAVE` / `DISCARD` | 是否保留本场文字记录（默认 `DISCARD`） |
| `voice_enabled` | 0/1 | 本场是否使用语音输入（STT） |
| `stt_provider_id` | 可空外键 | 使用的 STT 供应商（见 ADR-025） |

**不新增会话表**：一场面试 = 一条 `chat_session`（`scene='MOCK_INTERVIEW'`）+ 一条 `interview_session`（V3 已建 `session_id UNIQUE`，天然 1:1）。

### 2.2 角色映射（本 ADR 的核心）

`chat_message.role` 是 **Chat API 视角**（`user` = 调用方 = 界面操作者），**不是**"人类/候选人"视角：

| `user_role` | 用户动作 | `chat_message.role` | UI 标签 | Prompt 视角 |
|---|---|---|---|---|
| `CANDIDATE` | 用户回答 | `user` | 我（候选人） | 候选人发言 |
| `CANDIDATE` | AI 提问/追问 | `assistant` | AI 面试官 | 面试官发言 |
| `INTERVIEWER` | **用户提问** | **`user`** | **我（面试官）** | 面试官发言 |
| `INTERVIEWER` | AI 以用户身份回答 | `assistant` | AI（模拟我） | 候选人（本人）发言 |

**硬规则**：

1. 展示层必须用 `interview_session.user_role` 反推标签，**禁止**直接按 `role` 猜身份；
2. 任何导出/评价/报告必须同时携带 `user_role` 快照，否则语义会颠倒；
3. 两种角色**共用同一套防编造规则**（ADR-022）——角色只改变"谁问谁答"，不改变事实约束。

### 2.3 AI 被面试人的身份约束

- 系统提示固定：扮演**这位候选人本人**，不得变成更优秀的虚构候选人；
- 三区隔离不变：`[用户事实]` / `[岗位要求]` / `[通用知识]`；
- **无相关经历时的 C 方案**：结构化输出新增 `segments[]`，每段必须标注：

| segment | 允许内容 | 校验 |
|---|---|---|
| `PERSONAL_EXPERIENCE` | 用户确实做过的事 | 必须有 `factId` 且通过语义支持校验（ADR-022 C1–C5） |
| `GENERAL_KNOWLEDGE` | 通用原理 | 不得出现第一人称经历动词（"我负责/主导/实现/落地"） |
| `JOB_REQUIREMENT` | 岗位要求 | 只能陈述"岗位要求 X"，不得写成"我具备 X" |

- 若既无 `PERSONAL_EXPERIENCE` 支撑、用户又未确认具备该能力：输出必须**先声明**"我在这块没有可直接引用的项目经历"，再给 `GENERAL_KNOWLEDGE`；**不得**静默用通用答案冒充经历。
- 该判定由**服务端确定性校验**完成（字符串模式 + 事实引用），不依赖模型自查。

### 2.4 输出形态

V0.2 **只输出文字**（无 TTS，见 ADR-025 §2.4）。双角色的差异只在"谁提问、谁回答"与 UI 标签。

## 3. 后果

**正面**：复用现有会话/消息/SSE 链路，无需新表；两种角色共用一套证据与核查，质量可控。
**代价**：`role` 语义与 UI 语义不一致，是全项目最容易出错的地方，必须靠单测锁死映射；`interview_session` 需新增 5 列并补迁移测试。

## 4. 被否决的方案

| 方案 | 否决原因 |
|---|---|
| 新增 `interview_message` 表 | 与 `chat_message` 重复，破坏"问答与面试同一套会话模型"的既有设计 |
| 扩展 `role` 枚举为 `interviewer/candidate` | 会破坏 V0.1 全部消息与 `UNIQUE(session_id,seq)` 语义，且与 Chat API 契约冲突 |
| 允许 AI 扮演"理想候选人" | 用户已明确否决：会诱导编造 |
