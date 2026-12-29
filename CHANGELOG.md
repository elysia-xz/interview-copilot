# 更新日志（Changelog）

本文件记录 Interview Copilot 的版本变更，格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，
版本号遵循[语义化版本](https://semver.org/lang/zh-CN/)（`主版本.次版本.修订号`）。

> 只记录**已经交付并通过验收**的内容。计划中的能力（模拟面试全流程、知识库 RAG、笔试专项、云同步、账号体系、
> 自动更新、代码签名、macOS/Linux）**不在任何已发布版本中**，不得当作已完成。

---

## [Unreleased] — 计划 0.2.0（代码已收口，未发布）

> 2026-12-25 收口说明：TASK-065～091 的代码与自动化门禁通过（verify 8/8、后端 726、前端 486、全量 E2E 37 passed / 1 skipped）。
> 2026-12-26 发布前只读审查整改：修复 AUD-01 发送竞态、补 STT 供应商设置界面（AUD-02）、加固 E2E 等待条件；第二轮补文档增量同步（AUD-04）、V0.1→V10 升级迁移测试（AUD-05）、强杀 Electron 后 Java 残留守护（AUD-06）。verify 8/8、后端 730、前端 492（44 文件）；全量 E2E 结果见 `docs/reports/TEST-REPORT-V0.1.md` 批次 87/88。
> **尚未发布 0.2.0**：真实 STT 供应商验证/数据政策（D10）与打包环境真实麦克风手工验收待执行；版本号尚未提升，安装包未构建。
> 详见 `docs/reports/ACCEPTANCE-0.2.0.md`。

### Added（新增）

- **V0.3 技术验证：Electron 悬浮窗点击穿透与生命周期（TASK-092，2026-12-29，未发布、人工验收待执行）**：新增受限 IPC icp:window:set-ignore-mouse-events（boolean 入参、仅悬浮窗、默认关闭、不持久化）、preload 白名单 window.icp.window.setIgnoreMouseEvents 与设置页「点击穿透（技术验证）」开关；窗口创建/显示时套用；ignore:false 恢复鼠标交互。新增主进程状态单测 3、界面/拖拽区/IPC 契约单测 4 与 E2E loating-v03.spec.ts 3（单实例+隐藏恢复、点击穿透契约、主窗口关闭后悬浮窗存活并可重建主窗口）。真实鼠标拖动、真实系统级点击穿透与置顶为 Windows 人工验收项（见 docs/reports/TASK-092-FLOATING-VALIDATION.md）。无 Java 后端改动、无新依赖。

- **V0.2 实现增量文档（AUD-04，2026-12-26）**：新增 `docs/V0.2-IMPLEMENTATION.md`，汇总 V0.2 的迁移 V3～V10、新表/列、全部新 API 与错误码、设置/系统属性、前端路由与组件、STT 隐私边界。11 份 V0.1 交付文档（API/DATABASE/SECURITY/ARCHITECTURE/PRD/ELECTRON/DEVELOPMENT/DEPLOYMENT/AI-INTEGRATION/ER-DIAGRAM/TEST-PLAN）顶部加「V0.2 增量」指引；README 与 `使用说明.txt` 标注 V0.2 未发布。冻结基线 `_design-baseline.md` 未改。
- **STT 语音供应商设置界面（AUD-02 / 2026-12-26）**：设置页新增「STT 语音供应商」区（`SttProviderSettings.vue`）：列表只显示 Key 是否已配置与末 4 位、新增/编辑（code 创建后只读、Key 留空不覆盖）/测试连通/启用停用/删除（确认后调用 DELETE，凭据与供应商一并清理）；测试只调用 `/stt/providers/{id}/test`（上游 `GET /models`，不上传音频、不产生转写费用）；保存后立即清除表单中的明文 Key。复用既有 `/stt/providers` API，无新增后端接口。
- **历史训练记录与对比（TASK-090）**：后端新增 `GET /interview/sessions`（按开始时间倒序的训练历史，含角色、评价轮次、是否已有报告）与 `GET /interview/sessions/compare?left&right`（并列返回两份报告 + “不计算分数差值、不绘制进步曲线”说明；缺失/已删除记录 404）。前端新增 `/training-history`「训练记录」页：历史列表、生成评价、查看单场报告、选择训练 A/B 并列对比（两列展示盲区/缺口/建议/下一轮主题及原话）。删除会话后历史不残留，评价级联删除。
- **训练报告与建议（TASK-089）**：新增 `GET /interview/sessions/{id}/report`，基于已保存评价与回答原话确定性生成单场报告：分组评价；盲区仅来自实际低分（≤2）维度并带原话证据；缺口来自拒评维度或未覆盖岗位要求；按顺序给出具体主题+动作+原因的建议；下一轮主题优先岗位要求技能（MUST→NICE 顺序）。空场次/有回答未评价给出明确提示且不编造；无总分、百分比或趋势。评价引擎基线校准（项目表达/逻辑基础分 2→1）使低分可达，同时保持“有分必有原话引用”。
- **双角色证据化评价（TASK-088）**：V10 给 `interview_evaluation` 增加 `user_role` 快照列；新增 `POST /interview/sessions/{id}/evaluations`，确定性评价最近一条“候选人式回答”（CANDIDATE → `user` 消息/我（候选人）；INTERVIEWER → `assistant` 消息/AI（模拟我））。五维度（技术准确性/技术深度/项目表达/逻辑清晰/JD 覆盖）各给 1–5 分或拒评（null）；每个有分数的维度必须带**逐字来自回答的原话 `quote`**，无依据不给分；全部无依据时 `refused=true`。不调用模型、不输出总分或百分比；同题重复评价全量替换（幂等）；无回答 400、面试不存在 404。迁移脚本排序测试改为按版本号数值排序以兼容 V10。
- **语音隐私与留存（TASK-087）**：V9 新增设置 `privacy.voiceInputEnabled`（默认关闭），设置页「语音输入总开关」默认关；关闭时不列出 STT 供应商、不显示录音入口、不请求麦克风；创建表单新增「语音发送范围」说明（录音仅发给所选 STT 供应商转写、确认后的文字才发给当前 AI 供应商、不发送整份简历/JD、“本地不保存音频 ≠ 供应商不保存音频”）。留存联动：仅 SAVE 写 `voice_utterance`，DISCARD 结束删除 `chat_session` 并级联删除转写/消息/面试记录；音频零落盘、权限最小化沿用 TASK-085/086。新增 `docs/reports/VOICE-MANUAL-ACCEPTANCE.md` 打包环境真实麦克风手工验收清单（待执行）。
- **语音输入工作台（TASK-086）**：新增 `VoiceInput` 组件嵌入模拟面试工作台：仅用户点击「开始录音」才 `getUserMedia({audio:true})`；录音/暂停/继续/停止并转写；转写文本显示为可编辑草稿，只有点击「确认使用」才填入输入框（仍由用户点击提交/发送），重录/丢弃不提交；权限拒绝、无设备、STT 失败均有可读提示并可继续文字输入。录音期间工作台与标题栏同时显示「正在录音」（不可隐藏）。主进程新增权限处理器：只放行自身源（生产 `file://`、开发仅渲染服务 origin）的纯音频 `media` 权限，摄像头/混合请求及其他权限一律拒绝。创建面试表单可选已启用且有凭据的 STT 供应商（默认纯文字）；新增 `listSttProviders`/`transcribeVoice` 前端 API。
- **STT 适配器与转写接口（TASK-085）**：新增独立 STT SPI（`SttProtocolAdapter` / `OpenAiSttAdapter`：`POST {baseUrl}/audio/transcriptions`，multipart `model=whisper-1`，Bearer Key，默认 30s 超时）与 `POST /voice/stt`（multipart `audio`，可选 `interviewId`/`providerId`/`speaker`）。音频上传 ≤5 MB：超限 413、不支持格式 415、损坏/魔数不符 422；无凭据 409、供应商禁用 409、未指定供应商 400、面试不存在 404、已结束 409；上游 401→502、429、500/坏 JSON→502、超时→504。转写的网络调用在数据库事务之外（ADR-009）；仅当面试留存策略为 `SAVE` 时把转写文本写入 `voice_utterance`，`DISCARD` 不落库；音频不写数据库、不写文件、不进日志（multipart 阈值改为 6MB 以保持内存处理）。本任务不含前端录音 UI（属 TASK-086）。
- **STT 供应商配置（TASK-084，V8）**：新增 `stt_provider` 表（独立于 `ai_provider`，协议仅 `OPENAI_STT`）、`interview_session.stt_provider_id` 可空外键与 `voice_utterance`（转写文本，无音频列，随 `chat_session` 级联删除）。新增 `/stt/providers` CRUD 与 `/stt/providers/{id}/test`：连通性测试仅 `GET {baseUrl}/models`（Bearer Key，不上传音频、不产生转写费用）；无 Key → 409 `CONFIG_KEY_UNAVAILABLE`、伪 Key → 502 `AI_PROVIDER_AUTH_FAILED`；响应只返回 `hasCredential`/末 4 位 `keyHint`，不回显 Key 或 `credentialRef`；远程 Base URL 强制 HTTPS（回环例外）。新增 STT 凭据前缀 `InterviewCopilot:stt-provider:<code>`（`CredentialService.saveStt/loadStt/existsStt/deleteStt`，与 AI 前缀隔离，DPAPI 分目录存放，孤儿清理不枚举 STT 前缀）。面试会话可绑定已存在的 STT 供应商，删除供应商时置 NULL、不删除面试记录。**未完成**：真实 STT 供应商验证记录（接口/费用/延迟/数据政策）——无已批准真实 Key 且 D10 未确认，未用本地桩冒充。
- **双角色文本工作台 UI（TASK-083）**：新增 `/interview` 路由与侧栏「模拟面试」。创建时可选择角色（我（候选人）/我（面试官））、简历/岗位、计划题数与留存策略（默认不保存）。候选人模式提供面试计划预览、逐题作答、四维判定展示、追问/纠偏、计划完成提示与结束；面试官模式复用流式问答（携带 `resumeId`/`jobId`/`answerMode` 的证据化链路），AI 只扮演用户本人。所有消息标签由后端 `user_role` 反推的 `roleLabels` 显示。DISCARD 结束清空消息/计划并提示删除；SAVE 结束保留记录。本地仅保存 `interviewId/chatSessionId/userRole` 用于中途退出恢复（切页/重启后经 `GET /interview/sessions/{id}` 恢复，失效指针自动清理），不保存转写内容。后端补充 `GET /interview/sessions/{id}` 会话详情。
- **面试计划与动态追问（TASK-082）**：新增 `POST /interview/sessions/{id}/next` 与 `POST /interview/sessions/{id}/answers`，面向候选人（`user_role=CANDIDATE`）的 AI 面试官对话引擎。计划为确定性生成（简历+岗位时按匹配面试重点优先级取前 `plannedTurns` 题、MUST 优先、不机械按分类、去重；仅岗位/仅简历/无上下文均有降级计划；`MatchingService.preview` 只算不落库）。回答按正确性/深度/真实性/取舍四维确定性判定为 `CLEAR`/`VAGUE`/`WRONG`：含糊触发追问、否认已确认事实触发纠偏并引用事实原文、清晰则推进下一题；同一主问题追问 ≤3 次并按主问题重置，题目文本去重，计划耗尽返回 `FINISHED`。进度从 `chat_message` 推导（不新增表），退出后可恢复；仅候选人角色可用，已结束返回 `INTERVIEW_SESSION_CLOSED`。
- **面试会话与角色模型（TASK-081）**：V7 迁移在 `interview_session` 增加 `user_role`（CANDIDATE/INTERVIEWER）、`ai_persona`（仅 `SELF`，CHECK 拒绝 `IDEAL`）、`transcript_retention`（默认 `DISCARD`）、`voice_enabled`（默认 0）。新增 `POST /interview/sessions`（创建 `chat_session`+`interview_session` 1:1 绑定，校验角色/模式/留存/难度/转数/answerMode 与简历/岗位存在性）与 `POST /interview/sessions/{id}/finish`（SAVE 保留消息并置 FINISHED；DISCARD 物理删除会话、消息与面试记录，DB 无残留；重复结束返回 409 `INTERVIEW_SESSION_CLOSED`）。响应携带由 `user_role` 反推的四组合 `roleLabels`（未知 role 直接报错、不猜测）；`sttProviderId` 在 TASK-084 之前保持拒绝。新增 `INTERVIEW_SESSION_CLOSED` 错误码（前后端共享文案同步）。删除 `chat_session` 级联删除 `interview_session`；删除简历/岗位外键置 NULL。`stt_provider_id` 列留待 V8/TASK-084 与 `stt_provider` 表一起创建（SQLite 不允许外键指向不存在的表）。
- **实时证据化问答（TASK-080）**：`POST /chat/completions` 新增可选字段 `resumeId`/`jobId`/`answerMode`（全部省略时行为与 V0.1 完全一致）。提供 `resumeId` 时：检索证据集 → 三区 Prompt → 缓冲模型结构化输出 → C1–C5 核查并把引用写入 `answer_evidence` → 以 `delta` 分块发送核查后的 `answerMarkdown`；`start` 事件携带 `answerMode` 与 `sendScope`（本次实际发送的事实/岗位要求/覆盖信息），`done` 事件携带 `answerStatus`、`degraded`、`usedFactIds`、`gaps`、`followUps`、`claims`、`evidence`。结构化输出无法解析/核查失败时降级为纯文本并标记 `UNSUPPORTED`，绝不冒充已校验。`preflight` 在 SSE 开始前校验模式、简历/岗位存在性与 `jobId` 依赖。前端问答页新增简历/岗位/回答模式选择与证据面板（状态徽标、证据原文与引用标记、缺口、追问、逐条核查、「本次发送内容」查看）；`AnswerEvidence` 采用纯文本渲染。
- **五种回答模式（TASK-079）**：新增 `AnswerMode`（`CONCISE`/`STANDARD`/`DEEP`/`STAR`/`PRINCIPLE`），三区 Prompt 的 `{{answer_mode}}` 渲染模式名称与该模式的结构/长度约束；`AnswerVerifier` 按模式核验，原理模式（`PRINCIPLE`）禁止并剥离第一人称个人经历陈述，保留通用知识；`AnswerVerificationService` 提供带模式的核查/落库重载。未知模式统一回退 `STANDARD`（严格入口 `parse` 拒绝非法值）。
- **事实核查器（TASK-078）**：新增 `AnswerPayloadParser` 解析结构化回答（`answerMarkdown`/`claims`/`gaps`/`followUps`）；新增纯 Java 确定性 `AnswerVerifier`（C1–C5）：缺 factId/未知/其他简历/已拒绝/已删除/AI 推断的个人经历会被剥离并降级，数字无对应证据时标注「资料中无此数据」，动作强度不足（如证据仅「参与」而 claim 写「主导」）、泛化表述、未确认证据均不得标记为 `SUPPORTED`；通用知识单独归为 `GENERAL_KNOWLEDGE`。核查结果按 assistant 消息全量写入 `answer_evidence`（`support_level`/`fact_id`/`reason`/`claim_excerpt`），重复核查不重复。另修复匹配/核查中英文 token 边界对中英混排的误判。
- **三区 Prompt 与回答状态机（TASK-077）**：新增内置 `QA_EVIDENCE` 模板（V6 迁移）与 `EvidencePromptAssembler`，把证据集按「区1 用户事实 / 区2 岗位要求 / 区3 通用知识」固定隔离渲染，动态数据中的分区标记会被清洗，空证据有显式降级文本；新增 `AnswerStateMachine`，按逐条 claim 核验结果判定 `SUPPORTED`/`PARTIALLY_SUPPORTED`/`UNSUPPORTED`/`GENERAL_KNOWLEDGE` 四态，无法验证的声明不会被当作已支持。
- **证据检索（TASK-076）**：新增内部 `EvidenceRetrievalService`（FTS5 主召回 + 中文/异常 LIKE 兜底 + FTS5 不可用时的回退索引），严格按 `resume_id` 与确认/来源状态过滤（`CONFIRMED` 或 `PENDING + RESUME_EXTRACTED`；排除 `REJECTED`/`DELETED`/`AI_INFERRED`/`GENERAL_KNOWLEDGE`），支持 TopK（默认 8）、`context_window × 35%` 预算裁剪（至少 3 条）、空证据降级与 1k 事实 <50ms 检索；同时返回岗位要求与覆盖统计。不读取简历全文（不查询 `content_text`）。回退索引补上同步触发器与启动补灌。
- **面试重点生成（TASK-075）**：`POST /matching/analyze` 与 `GET /matching` 响应新增 `focus`（按类别与匹配状态排序的面试重点，每项可追溯到 `job_requirement` 的 `requirementId` 与 `factIds`）和 `focusNotice`（无 JD/无可用要求时的明确提示）；矩阵页新增「面试重点」区，展示优先级、原因、建议准备问题与对应要求编号；不调用模型、不展示百分比。
- **匹配结果持久化与矩阵 UI（TASK-074）**：新增 `GET /matching?resumeId&jobId` 读取最近结果（无结果返回 `MATCH_NOT_READY`）；`POST /matching/analyze` 改为按 `(resumeId, jobId)` 在单事务内全量替换 `profile_job_match`，重算后不残留旧证据/旧要求。新增 `/match`「匹配分析」页面：简历/岗位选择、开始/重新匹配、五状态计数与矩阵、证据 chip 点开显示事实原文与出处、编辑事实后重新匹配即可更新结果。前端只展示状态与证据，不展示百分比/分数。
- **简历 × JD 匹配引擎（TASK-073）**：新增 `POST /matching/analyze`，以确定性关键词/同义词与场景判定计算五状态（`MATCHED`/`PARTIALLY_MATCHED`/`NOT_EVIDENCED`/`NEEDS_CONFIRMATION`/`USER_CONFIRMED_GAP`）、证据 `fact_id` 与缺口问题。不调用模型、不输出百分比；`DELETED`/`AI_INFERRED`/`GENERAL_KNOWLEDGE` 不参与，`NOT_EVIDENCED` 文案不断言"不具备"；无证据时不出证据强度。分析只读不落库（持久化属 TASK-074）。
- **岗位 JD 管理界面（TASK-072）**：新增 `/jobs` 页面——上传或粘贴 JD、保存并解析、按必备/加分/经验/领域/软技能分列复核，逐条修改类别/内容并保存、确认/拒绝/删除、手动添加要求、多岗位切换与设为当前目标；新增 `POST /jobs/import` 文件导入（复用 PDF/DOCX/TXT 安全校验）；用户可把 AI 误判的「加分」改成「必备」并持久化生效。
- **岗位 JD 智能解析（TASK-071）**：新增 `POST /jobs/{id}/parse`，从 JD 原文抽取必备/加分/经验/领域/软技能五类要求，并回填年限、职级、领域；结果先经严格 JSON schema 校验，失败置 `parse_status=FAILED` 且不写半成品；重解析只替换待确认要求，保留用户已确认/已拒绝项；不写入任何个人资料表。新增内置提示词 `JD_PARSE`（V5 迁移）。

### Fixed（修复）

- **Electron 崩溃/被强杀后 Java 后端成为孤儿进程（AUD-06，2026-12-26）**：正常退出走 `before-quit → /admin/shutdown → taskkill`，异常退出则无清理。Electron spawn 后端时注入 `ICP_PARENT_PID`（`electron/main/backend/java-process.ts`）；后端启动类在 `SpringApplication.run` 后启动 `ParentProcessWatchdog`（2s 轮询 `ProcessHandle.of(pid).isAlive()`；父进程消失 → `System.exit(0)` 触发 Spring shutdown hook 释放 SQLite/端口）；独立 `java -jar` 无该变量，行为不变。新增 `ParentProcessWatchdogTest`（3）与 `e2e/specs/process-lifecycle.spec.ts` E2E-PROC-001（强杀真实 Electron 主进程后 Java 在 15s 内退出；实测 8.9s passed）。
- **V0.1.0 数据库升级到 V10 的迁移未验证（AUD-05，2026-12-26）**：`FlywayMigrationTest.upgradesFromV010DatabasePreservingExistingData`：先把临时库迁到 `target=2`（= V0.1.0 的 V1+V2）→ 写入旧 chat_session/chat_message 并修改 app.theme=dark → 迁移到最新 V10 → 断言旧会话/消息/用户设置保留、app_setting 恰 13 项且 `privacy.voiceInputEnabled='false'`、旧 chat_session 新列为 NULL、`interview_session` 5 个新列、`interview_evaluation.user_role`、新表可写入、升级后新面试会话默认 `DISCARD`、`voice_enabled=0`。
- **启动/刷新后立即发送会丢掉提问（AUD-01，P1）**：模型列表尚在加载时 `ChatView.onSend` 看到 `selection=null`，只弹“请先在供应商页配置…”并 `return`，而 `ChatInput` 已在 emit 前清空输入框，问题静默丢失。现 `onSend` 会等待首屏供应商/模型加载完成后再判定，仍无可用模型时用 `restoreText()` 把未被受理的提问回填输入框（不覆盖用户新输入）；新增 `views.test.ts` 2 个确定性回归测试（延迟 `/models`、无模型回填）与 `e2e/specs/send-readiness.spec.ts`（延迟首个 `/models` 1.5s 后立即发送仍成功）。
- **E2E 偶发失败加固（AUD-03）**：`stub-ai` 对“长回答测试”以 ~120ms 间隔保持流打开约 6 秒（E2E-CHAT-002 停止按钮才可稳定观察）；`floating-ipc` 的置顶断言改为 `expect.poll`；新增 `E2E-SEND-001` 覆盖 AUD-01。
- **渲染层 bundle 总预算 1900 → 1910 KB（显式调整，2026-12-26）**：AUD-02 的 STT 设置界面使合计 1905.2 KB。单文件预算不变，合计预算 +10 KB（+0.5%）并记录于 `docs/reports/ACCEPTANCE-0.2.0.md`；后续前端新增功能须先做体积优化。

- **前端测试配置在 Vitest 5 下失效导致偶发超时**（D-145）：`test.poolOptions` 已被移除，并发限制未生效，Windows 慢机下一次 `verify` 会因 37 个 worker 启动高峰让动态 import 页面测试超时；改用顶层 `maxWorkers/minWorkers` 并把 `testTimeout` 上调到 30s。
- **简历/JD 解析报「尚未设置默认模型」**（D-143）：通过供应商页配置供应商、模型并设为默认（`ai_model.is_default=1`）后，解析仍要求手工写入 `app_setting` 的 `ai.defaultProviderId`/`ai.defaultModelKey`，而界面从未写入这两个设置项，导致正常用户配置后无法解析。现新增默认模型选择：全局设置均未配置时，回退到启用模型（优先 `is_default`，否则首个可用模型），与问答页选择链一致；简历解析与 JD 解析共用。
- **SSE 端点错误无法读到真实原因**（D-122）：供应商未配置 API Key 等可预期错误发生时，界面只显示 `COMMON_INTERNAL_ERROR / 请求失败（HTTP 500）`。原因是 SSE 客户端只声明 `Accept: text/event-stream`，后端返回 JSON 错误信封时内容协商失败、退化为容器级 500 空响应体。现由后端在写出 SSE 响应头前**直接写 JSON 错误信封**，前端同时接受 `application/json`；界面会准确显示如「该供应商尚未配置 API Key」与错误码 `CONFIG_KEY_UNAVAILABLE`。
- **API Key 会被测试运行清空**（D-124，数据丢失）：启动时的"孤儿凭据清理"会枚举**全局** Windows 凭据库，
  删除"当前数据库里不存在的供应商"凭据；而后端测试用临时数据目录启动、供应商列表为空，
  于是把真实安装环境保存的 Key 一并删除（表现为"密钥莫名消失、每次跑完测试都要重配"）。
  现改为**默认干跑**（只记录不删除），真正清理需显式设置 `icp.credential.orphan-cleanup-delete=true`。- **单元测试偶发 worker 崩溃**（D-123）：Windows + Node 24 下 jsdom 偶发 `0xC0000005`，表现为 `Worker exited unexpectedly`。测试改用 `forks` 池并限制并发，连续多轮全绿。

---

## [0.1.0] - 2026-12-03

首个公开版本（V0.1）。定位：**Windows 本地优先、透明合规的 AI 面试辅助桌面工具**。

### Added（新增）

- **V0.3 技术验证：Electron 悬浮窗点击穿透与生命周期（TASK-092，2026-12-29，未发布、人工验收待执行）**：新增受限 IPC icp:window:set-ignore-mouse-events（boolean 入参、仅悬浮窗、默认关闭、不持久化）、preload 白名单 window.icp.window.setIgnoreMouseEvents 与设置页「点击穿透（技术验证）」开关；窗口创建/显示时套用；ignore:false 恢复鼠标交互。新增主进程状态单测 3、界面/拖拽区/IPC 契约单测 4 与 E2E loating-v03.spec.ts 3（单实例+隐藏恢复、点击穿透契约、主窗口关闭后悬浮窗存活并可重建主窗口）。真实鼠标拖动、真实系统级点击穿透与置顶为 Windows 人工验收项（见 docs/reports/TASK-092-FLOATING-VALIDATION.md）。无 Java 后端改动、无新依赖。

**桌面与窗口**
- 主窗口（自绘标题栏、最小化/最大化/关闭、双击标题栏切换、最大化状态事件同步）
- 本地启动画面（`splash.html`，CSP 默认拒绝一切远程资源），后端就绪/失败后自动关闭
- 悬浮窗：无边框、可拖拽、可缩放（380×260–900×720，默认 520×420）、默认置顶、关闭即隐藏、几何持久化
- 系统托盘：`显示主窗口` / `显示悬浮窗` / `退出`；可通过设置关闭
- 全局快捷键：`Ctrl+Shift+Space`（显隐悬浮窗）、`Ctrl+Shift+Enter`（聚焦悬浮窗输入）；可在设置页录制修改、冲突回滚、恢复默认、退出自动注销
- 主题三态：跟随系统 / 浅色 / 深色；即时生效、重启保持、系统切换自动跟随
- 单实例运行；二次启动聚焦已有窗口
- 后端状态条与全局离线横幅（STARTING / FAILED / STOPPED），失败时可重试并打开日志目录

**AI 能力**
- 统一 Provider 适配层，支持三种协议：`OPENAI_COMPATIBLE`、`ANTHROPIC`、`GEMINI`
- 供应商管理：新增/编辑/删除、连通性测试（延迟 + 模型数）、模型列表同步、模型 CRUD、默认模型
- 内置 5 个供应商种子（OpenAI、DeepSeek、Anthropic、Gemini、自定义兼容端点）
- 流式问答（SSE）：`start` / `delta` / `reasoning` / `usage` / `done` / `error` 六类事件
- 取消生成、超时策略（连接 10 s / 首字节 30 s / 空闲 60 s / 总时长 300 s）、重试（≤2 次，退避 + 抖动）
- 多轮上下文（可配置条数）、提示词模板、会话与消息持久化

**界面**
- 问答页：流式渲染（24 字符 / 50 ms 批量刷新，Markdown 80 ms 节流）、停止生成、推理内容默认折叠
- Markdown 渲染：代码高亮（10 种常用语言）、代码块复制、XSS 三层防护
- 历史页：会话列表、搜索（300 ms 防抖）、置顶/归档/改名/删除/清空、增量加载与自动滚动
- 一键复制回答（`navigator.clipboard` + Electron 主进程降级通道）
- 设置页：主题、语言（zh-CN）、上下文条数、自动标题、隐私开关、悬浮窗透明度/置顶、托盘、快捷键、数据目录
- 关于页：版本/平台/Electron/Chromium/Node、数据与日志路径、**R-01–R-06 产品红线摘要**、开源许可说明

**工程与交付**
- Windows x64 NSIS 安装包：`InterviewCopilot-0.1.0-x64-setup.exe`（约 186 MB）
- 内置裁剪 JRE（jlink）与后端 `app.jar`，安装后无需用户自备 Java
- 数据目录 `%APPDATA%\InterviewCopilot`（SQLite + WAL + 日志 + 窗口状态）
- 一键质量门禁 `npm run verify`（lint / 版本一致性 / 后端测试 / 前端测试 / 覆盖率 / 构建 / 体积预算）
- Playwright E2E（真实 Electron + 真实后端，AI 上游用本地桩）：31 个用例
- 构建脚本：干净构建、版本一致性校验、SHA-256 校验和、产物体积门禁

### Changed（调整）

- 流式渲染参数集中到 `packages/shared/src/constants.ts`，消除三处魔法值
- 渲染产物按 `vendor-vue` / `vendor-element` / `vendor-markdown` 拆包；首屏主 chunk 从 524 KB 降至 **25.1 KB**
- 安装包加固：`files` 显式排除 `node_modules`（仅放行运行时依赖 `electron-log`），asar 从 77.78 MB 降至 **1.81 MB**，产物中第三方 `.map` 归零
- 启动期设置读取合并为一次请求，统一驱动托盘、原生主题与悬浮窗偏好

### Fixed（修复）

- 历史会话消息未桥接到问答页视图，导致"打开历史会话内容为空"
- 主窗口与悬浮窗标题相同（页面 `<title>` 覆盖），无法区分
- 主窗口保存窗口状态时覆盖 `floating` 几何，导致悬浮窗位置无法恢复
- 设置页调整悬浮窗透明度/置顶时**静默无效**（IPC 载荷字段与共享契约不一致）
- 主题初始化只尝试一次读取设置，后端就绪稍慢即"重启后丢失主题"
- 代码块「复制」按钮因注入时序问题从未出现
- `ErrorNotice` 的「重试」按钮因 Boolean prop 缺省值为 `false` 而从未显示
- 重复注册同一 IPC 通道导致主窗口不出现（启动即中断）
- **打包版启动即退出**：`splash.html` 未随构建产物复制
- 主题/供应商/历史等页面在慢速环境下偶发的测试竞态

### Security（安全）

- **API Key 仅存于 Windows 凭据管理器**（不可用时降级为 DPAPI 加密文件，需用户明确确认）；
  数据库只保存 `credential_ref` 与 `key_hint`（末四位），界面与日志均无明文
- 前端表单 Key 输入为 `type=password` 且**永不回填**；留空提交表示"不更换凭据"
- 后端仅绑定 `127.0.0.1`，除 `GET /health` 外所有请求必须携带 `X-ICP-Token`（每次启动/后端重启轮换）
- 生产 CSP 默认拒绝远程资源；Markdown 采用 `html:false` + DOMPurify 白名单 + 禁用图片外链
- 日志默认不记录提示词与回答内容（可在设置中显式开启，并提示泄露风险）
- **安装包未签名（ADR-011）**：首次运行 Windows SmartScreen 可能提示"未知发布者"，属预期行为；
  可用发布方提供的 `SHA256SUMS.txt` 校验完整性
- **产品红线**：不实现隐藏 AI 使用痕迹、规避监考、后台截屏/OCR、键鼠注入、窗口对录屏隐身等能力；
  不启用 `setContentProtection`；窗口标题与「AI 辅助」标识不可通过设置隐藏
- 默认卸载**不删除**用户数据（`deleteAppDataOnUninstall: false`）

### Known Issues（已知问题）

- **Windows 10 未实测**：仅在 Windows 11（10.0.26300）验证；Win10 21H2 为兼容目标
- **SmartScreen 实际拦截未实测**：本机未触发提示，"更多信息 → 仍要运行"路径未验证
- 仅 `OPENAI_COMPATIBLE` 做过**真实供应商**验证（探测/同步/流式问答）；`ANTHROPIC`、`GEMINI` 仅本地桩验证
- 凭据降级状态（CredMan vs DPAPI）在界面不可见（后端未提供状态端点）
- 日志目录暂无"一键打开"入口（需新增 IPC 通道并登记 ADR）
- 安装包约 186 MB（Electron + JRE + jar 固有体积）
- 两次构建的 SHA-256 不同（含构建时间戳），不做字节级可复现
- 无自动更新；跨版本回滚需手动卸载后安装旧包（用户数据保留）
- 真人键鼠操作、长时运行内存曲线未量化验证

### Upgrade Notes（升级说明）

- **V0.1 为首个版本**，无历史版本可升级；后续版本请遵循本节说明。
- **数据保留**：卸载默认保留 `%APPDATA%\InterviewCopilot`（数据库、日志、窗口状态）；
  重装后可继续使用原有会话与设置。如需彻底清理，请手动删除该目录。
- **数据库迁移**：由 Flyway 在启动时自动执行，无需手工操作；升级前建议备份上述数据目录。
- **回滚方式（V0.1 语义）**：卸载当前版本 → 安装旧版安装包 → 数据目录保持不变。
  V0.1 不含自动更新与降级迁移脚本，跨版本回滚的数据兼容性**未实测**。
- **凭据**：API Key 存于 Windows 凭据管理器（目标名形如 `InterviewCopilot:ai-provider:<code>`）；
  变更机器或用户账户后需重新输入 Key。

---

## 版本对照

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1.0 | 2026-12-03 | 首个公开版本 |
