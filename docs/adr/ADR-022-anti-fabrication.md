# ADR-022：V0.2 防编造机制（语义级证据校验）

- 状态：**已批准**（2026-12-04，决策 D4；并纳入用户补充约束 1–4）
- 追加位置：ADR-021 之后（追加式，不改冻结基线）
- 关联：ADR-021（数据模型与证据链）、ADR-023（文档解析与隐私）
- 影响文档：AI-INTEGRATION.md、PRD.md（V0.2 补充）、SECURITY.md

---

## 1. 背景

V0.2 的最大产品风险不是"答不出来"，而是**编造用户经历**：把 JD 要求写成"我做过"、把通用方案写成"我实施过"、凭空生成性能指标。
只靠提示词约束（"不要编造"）无法作为质量保证——必须由**代码**兜底。

用户明确追加了四条约束（本 ADR 全文吸收）：

1. 事实核查器不能只校验 `factId` 是否存在，还要判断 **Claim 与证据之间是否存在真实的语义支持关系**；"引用合法"≠"语义真实"。
2. 无法通过确定性规则验证的个人经历陈述，**不得**自动标记为 `SUPPORTED`，必须降级为 `PARTIALLY_SUPPORTED` 或 `UNSUPPORTED`。
3. **个人职责、技术使用场景、业务成果、性能指标**四类内容，没有用户确认的证据一律不得编造。
4. 用户修正或删除事实后，旧事实必须失效，不得继续被检索或引用。

## 2. 决策：五层机制

### L1 数据层：来源与状态

`source_type`：`USER_CONFIRMED` / `RESUME_EXTRACTED` / `USER_ADDED` / `AI_INFERRED` / `GENERAL_KNOWLEDGE`。
`confirm_status`：`PENDING` / `CONFIRMED` / `REJECTED` / `DELETED`。

- 仅 `USER_CONFIRMED`、`USER_ADDED(已确认)`、`RESUME_EXTRACTED + PENDING` 可进入证据集；
- `AI_INFERRED` / `GENERAL_KNOWLEDGE` **永不**作为"用户做过"的依据。

### L2 检索层：证据集，不是全文

关键词 + 技术词典 → FTS5 召回 TopK（默认 8）→ 结构化过滤（`resume_id`、状态）→ 预算裁剪（≤ context_window 的 35%，至少 3 条）。
**禁止**把简历全文注入 Prompt。

### L3 组装层：三区物理隔离

`[区1 用户事实]`（逐条带 `fact_id` 与来源）、`[区2 岗位要求]`（标注 MUST/NICE）、`[区3 通用知识]`（明确不得表述为用户经历）。
模板变量：`{{user_facts}}`、`{{job_requirements}}`、`{{evidence_coverage}}`、`{{answer_mode}}`。

### L4 生成层：结构化输出

模型返回 JSON：`answerMarkdown`、`usedFactIds[]`、`claims[]{text, factId, kind: PROJECT|GENERAL}`、`gaps[]`、`followUps[]`。
schema 校验失败 → 重试 1 次 → 仍失败则纯文本降级并标注 `DEGRADED`。

### L5 校验层：**语义支持校验器**（纯 Java 确定性代码，不二次调用模型）

按顺序执行：

| 步骤 | 规则 | 判定结果 |
|---|---|---|
| C1 | `kind=PROJECT` 但 `factId` 缺失/不存在 | 剥离该句 → `UNSUPPORTED` |
| C2 | `factId` 属于其它简历，或状态为 `REJECTED/DELETED` | 剥离 → `UNSUPPORTED`（越权+失效双防） |
| C3 | **语义支持校验**：Claim 的关键要素必须能在证据文本中找到支撑 | 见下 |
| C4 | 数字型指标（`\d+%`、QPS、TPS、ms、人数、金额）在证据中无对应数值 | 不删句，强制标注"资料中无此数据" → 最高只能 `PARTIALLY_SUPPORTED` |
| C5 | 四类敏感内容（个人职责/使用场景/业务成果/性能指标）无确认证据 | 一律降级，禁止 `SUPPORTED` |

**C3 语义支持校验的具体规则（确定性、可单测）**

对每条 `PROJECT` claim 抽出要素：`{技术实体, 动作/角色, 场景/对象, 量化值}`。

| 要素 | 校验方式 |
|---|---|
| 技术实体 | 必须出现在所引 `factId` 的 `content` 或该简历的 `tech_terms` 中（词典归一：Redis/缓存、JVM/GC、MySQL/数据库） |
| 动作/角色 | 必须能在证据中匹配动作词典（"负责/主导/参与/实现/优化/设计/排查"）或其同义表述；**证据只写"参与"而 claim 写"主导"→ 不通过** |
| 场景/对象 | claim 中的业务对象（如"订单""支付""风控"）必须出现在证据文本中 |
| 量化值 | 证据文本中必须出现相同或可推导的数值；否则触发 C4 |

**判定为"无法确定性验证"的情形**（按用户约束 2）：claim 含修辞性/泛化表述（"大幅提升""显著优化""深度参与"）、含四类敏感内容、或要素无法与证据对齐。此时**一律不得 `SUPPORTED`**，取 `PARTIALLY_SUPPORTED`（有部分要素支撑）或 `UNSUPPORTED`（无支撑）。

### 回答状态

| 状态 | 条件 |
|---|---|
| `SUPPORTED` | 全部 PROJECT claim 通过 C1–C5 |
| `PARTIALLY_SUPPORTED` | 存在通过 C1/C2 但未通过 C3/C4/C5 的 claim |
| `UNSUPPORTED` | 存在被 C1/C2 剥离的 claim，或 PROJECT claim 全部无法支撑 |
| `GENERAL_KNOWLEDGE` | 无 PROJECT claim，仅通用知识 |

状态与引用写入 `answer_evidence`（`answer_message_id`、`fact_id`、`support_level`、`reason`），前端展示徽标 + 证据 + 缺口。

## 3. 后果

**正面**：编造由代码拦截而非"祈祷模型听话"；每条个人陈述都可追溯；修正/删除立即生效。
**代价**：需维护技术/动作/场景词典与归一化；C3 是启发式，**会有假阴性**（把真实陈述降级）——这是有意选择：**宁可少说，不可编造**。

## 4. 被否决的方案

| 方案 | 否决原因 |
|---|---|
| 只用提示词约束 | 无法验证，无法回归测试 |
| 只校验 factId 存在性 | 用户明确否决：引用合法 ≠ 语义真实 |
| 再调一次模型做"事实核查" | 非确定性，无法单测，成本翻倍 |
| 无法验证时默认 `SUPPORTED` | 违反用户约束 2，等于放行编造 |
