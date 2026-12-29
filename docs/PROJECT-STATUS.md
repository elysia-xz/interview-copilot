# 项目状态（PROJECT-STATUS）

> **单一状态看板**：本文件是 Interview Copilot 的项目进度唯一登记处。
> **维护规则**：每完成一个功能/任务（TASK-xxx 转 DONE）后 **必须** 更新本文件，与 `docs/TASK-PLAN.md` 的状态字段保持一致；冲突时以 TASK-PLAN 的任务卡为准，但本文件需在当次提交内同步。
> **禁止**：把"计划中""进行中"的任务标记为已完成；本文件不记录测试结果细节（见 `docs/reports/TEST-REPORT-<version>.md`）。

---

## 当前快照

| 项目 | 内容 |
|---|---|
| 项目 | Interview Copilot |
| 当前版本 | V0.1 |
| 当前阶段 | **Sprint 4 已完成** —— **V0.1 交付就绪**（TASK-001～064 全部 DONE） |
| 已完成阶段 | 技术文档设计 + 架构一致性审查 + **Sprint 0–4 全部 64 个任务** |
| 更新时间 | 2026-12-03 |
| 代码状态 | **可安装、可使用、可卸载的 Windows 桌面应用**（v0.1.0）：Electron + Vue 3 + Spring Boot + SQLite，含 AI 流式问答、悬浮窗、快捷键、托盘、主题、供应商管理、历史会话 |
| 任务进度 | **DONE 64 / 64**（Sprint 0–4 全部完成；无 TODO） |
| 验收结论 | `verify` **8/8 PASS**；后端 459 / 前端 448 / E2E 31（+1 可选）；`smoke -Installed` 16 PASS；基线 §11 冒烟清单 **15/15 PASS**；P0/P1 = 0；**V0.1 可发布**（限定条件见 FINAL-REPORT-0.1.0.md） |

---

## 已完成

### 第一阶段：技术文档设计（12 份交付文档）

- [x] `docs/PRD.md`、`ARCHITECTURE.md`、`DATABASE.md`、`ER-DIAGRAM.md`、`API.md`、`AI-INTEGRATION.md`
- [x] `docs/ELECTRON.md`、`SECURITY.md`、`DEVELOPMENT.md`、`TEST-PLAN.md`、`DEPLOYMENT.md`、`TASK-PLAN.md`
- [x] 五组独立审查报告（`docs/_review/`）与设计基线 `_design-baseline.md`（含 ADR-001–020）

### Sprint 0（TASK-001～TASK-014）— 全部 DONE

| 任务 | 交付 | 提交 |
|---|---|---|
| TASK-001 | 仓库初始化与 Monorepo 骨架（git、目录、.gitignore/.editorconfig/.gitattributes、README） | `4801240` |
| TASK-002 | 工程规范（CONTRIBUTING、PR/Issue 模板、docs 索引、Prettier、ESLint flat config） | `4801240` |
| TASK-003 | npm workspaces + 依赖锁定（lockfileVersion 3，`npm ci` 15s） | `4801240` |
| TASK-004 | 环境自检脚本 `check-env.ps1`（17 PASS / 0 FAIL） | `4801240` |
| TASK-005 | Spring Boot 3.5.16 骨架 + `/api/v1/health`（虚拟线程、仅 127.0.0.1） | `325ac32` |
| TASK-006 | 统一信封 / 22 错误码 / 全局异常 / traceId / 日志脱敏 / AppProperties | `d70a5a8` |
| TASK-007 | SQLite + Flyway V1/V2 + MyBatis（7 表/4 索引/种子 5-3-12） | `2522f38` |
| TASK-008 | `X-ICP-Token` 鉴权 + CORS 白名单 | `ddda535` |
| TASK-009 | Electron + Vue3 骨架（主窗口、几何持久化、preload 契约、CSP） | `72b8ae5` |
| TASK-010 | 前端基础（Element Plus + Tailwind + 六路由 + 布局 + 双主题） | `fda4530` |
| TASK-011 | 进程托管（端口回退、令牌、健康轮询、崩溃恢复、优雅退出） | `7642d04` |
| TASK-012 | packaging（jar + jlink JRE 48.9 MB + NSIS 192.9 MB） | `df6db3e` |
| TASK-013 | 质量门禁 `verify.ps1` + 冒烟 `smoke.ps1` | `b175704` |
| TASK-014 | Sprint 0 全链路验收（干净环境 → 安装 → 运行 → 卸载） | 见下 |

### Sprint 1（TASK-015～TASK-028）

- [x] **TASK-015** 凭据服务与 Windows Credential Manager（JNA）— DONE 2026-12-02
  - `CredentialService`（save/load/exists/delete/backend）+ `WindowsCredentialManager`（按 code 分锁、幂等删除、错误码映射）
  - `WinCredApi`：JNA 直接声明 advapi32 `Cred*`（JNA 5.19.1 无内置 `WinCred`，已修正基线表述）
  - `MaskUtil`：target/keyHint(code 长度 ≥8 取末 4 位)/脱敏
  - 实测：106 后端用例全绿（含 5 个真机 CredMan 用例 + 结构断言 type=1/persist=2/userName）
- [x] **TASK-016** DPAPI 降级、启动自检与密钥掩码 — DONE 2026-12-02（降级需用户确认、启动自检不阻塞、孤儿清理、可迁移回 CredMan）
- [ ] TASK-017～TASK-028（供应商/模型 CRUD、AI 三协议适配器、提示词/设置/会话消息、SSE 服务端）
- [ ] Sprint 2～4（TASK-029～TASK-064）

---

## 进行中

- 无

---

## 阻塞问题

- 无

> 环境约束（非阻塞，已记录在 DEVELOPMENT.md）：
> 1. 未安装 pnpm → 使用 npm workspaces（ADR-001）。
> 2. 未安装 VS Build Tools → 禁止本地编译的 Node 原生模块（ADR-006 走 JNA）。
> 3. 安装包未签名（ADR-011）→ SmartScreen 提示属预期。
> 4. PowerShell 5.1 执行策略 Restricted → 统一 `npm.cmd` / `-ExecutionPolicy Bypass`。
> 5. `ELECTRON_RUN_AS_NODE=1` 为环境预设 → 启动 Electron 前须清除（§9.13）。
> 6. Electron 45 无 postinstall → 首次需 `node node_modules/electron/install.js`（配镜像 18s 完成）。

---

## 下一步

**Sprint 1 剩余（按依赖）**：

1. **TASK-059**：全量测试执行与缺陷汇总
2. Sprint 2 起点 TASK-029（问答交互界面）
3. **TASK-019～023**：AI 适配器接口与三协议实现
4. **TASK-024～028**：提示词、设置、会话/消息、SSE 服务端与集成测试

> 执行顺序以 `docs/TASK-PLAN.md` 依赖关系为准；不得跳过验收。

---

## 状态更新记录

| 日期 | 变更 | 操作人 |
|---|---|---|
| 2026-12-02 | **TASK-015 完成**（凭据服务 + CredMan + JNA 绑定；修正基线 JNA API 事实性错误；修复 MapperScan 误扫普通接口的缺陷） | Lead |
| 2026-12-02 | **TASK-014 完成，Sprint 0 全部 14 项 DONE**；干净环境全链路验收通过；修复优雅关闭双前缀缺陷（退出 5.2s→293ms） | Lead |
| 2026-12-02 | TASK-013 完成（verify/smoke 质量门禁）；TASK-010 完成（前端基础） | Lead |
| 2026-12-02 | TASK-011（进程托管）、TASK-012（打包与安装包）完成 | Lead |
| 2026-12-02 | TASK-006～TASK-009 完成（统一基础设施、SQLite/Flyway、令牌鉴权、Electron 骨架） | Lead |
| 2026-12-01 | TASK-001～TASK-004 完成；首次提交 `4801240` | Lead |
| 2026-11-30 | 建立本文件；登记第一阶段文档完成、Sprint 0 未开工 | Lead |

---

## Sprint 1 阶段验收（2026-12-03）

### 任务完成情况

| 任务 | 名称 | 状态 |
|---|---|---|
| TASK-015 | 凭据服务与 Windows Credential Manager（JNA） | DONE |
| TASK-016 | DPAPI 降级、启动自检与掩码/脱敏 | DONE |
| TASK-017 | 供应商 CRUD 服务与 REST 端点 | DONE |
| TASK-018 | 模型 CRUD、同步与聚合端点 | DONE |
| TASK-019 | AI 适配器接口与运行时装配 | DONE |
| TASK-020 | OpenAI 兼容协议适配器 | DONE |
| TASK-021 | Anthropic 协议适配器 | DONE |
| TASK-022 | Gemini 协议适配器 | DONE |
| TASK-023 | 供应商连通性测试与模型列表探针 | DONE |
| TASK-024 | 提示词模板、上下文装配与 Token 估算 | DONE |
| TASK-025 | 设置服务与默认设置项校验 | DONE |
| TASK-026 | 会话/消息服务与 REST 端点 | DONE |
| TASK-027 | SSE 流式问答服务端 | DONE |
| TASK-028 | AI 适配器与 SSE 服务端集成测试 | DONE |

### 质量门禁

| 项 | 结果 |
|---|---|
| 后端测试 | **459 通过 / 0 失败**（连跑 5 次无 flaky，单次 ≈47 s） |
| 前端测试 | 47 通过 |
| `npm run verify` | 5/5 PASS（lint / 后端测试 / 前端测试 / jar / 前端构建） |
| 集成用例 | `-Dgroups=integration` → 49 例通过 |

### 主要架构变化

- 新增 `security.credential`（CredMan + DPAPI 降级）、`provider`（供应商/模型 CRUD 与探针）、`prompt`、`settings`、`chat`（会话/消息/SSE 编排）、`ai.adapter`（三协议 SPI 与实现）六个模块。
- 统一错误码链路：适配器 `AiProviderException` → `BusinessException` → HTTP 状态与 `details.fields`。
- 凭据只存 Windows CredMan / DPAPI 文件；DB 仅 `credential_ref` + `key_hint`。

### 遗留问题与技术债

| # | 问题 | 影响 | 处置 |
|---|---|---|---|
| R-61 | 三协议均为本地桩验证，无真实账号联调 | 交付状态须如实披露 | V0.1 验收报告"尚未完成的验证" |
| R-58/59/60 | 阻塞式流写、结束一次性落库、每请求一个心跳调度器 | 单机可接受 | 观察；必要时改异步 Servlet / 增量落库 / 共享调度器 |
| R-52 | `setting`（实体）与 `settings`（服务）包并存 | 命名不够整齐 | 记入技术债，避免无谓重构 |
| R-49 | 上下文预算按 `model_key` 全局取首条 | 重名模型时预算略偏 | 仅影响截断宽松度 |

### 安全风险

- 明文 Key 仅存在于内存与 CredMan/DPAPI，DB/日志零明文（多轮运行时检索 0 命中）。
- 服务仅绑定 `127.0.0.1`，`X-ICP-Token` 全端点校验，CORS 白名单。
- `ai_call_log` 结构上不含提示词/回答内容。

### 下一阶段依赖

- Sprint 2（TASK-029～042）依赖：`GET /settings`、`GET /prompts`、`/chat/sessions`、`POST /chat/completions`（SSE）、`POST /chat/requests/{id}/cancel` 均已就绪。
- 前端需新增：SSE 客户端封装（EventSource/fetch 流读取）、问答页、会话侧边栏、设置页。

---

## Sprint 2 阶段验收（2026-12-03）

### 任务完成情况

| 任务 | 名称 | 状态 |
|---|---|---|
| TASK-029 | 前端 HTTP 客户端与 SSE 解析器 | DONE |
| TASK-030 | 流式问答状态机与问答页主界面 | DONE |
| TASK-031 | Markdown 渲染、代码高亮与 XSS 清洗 | DONE |
| TASK-032 | 答案复制（主/降级通道）与操作反馈 | DONE |
| TASK-033 | 历史会话列表与搜索 | DONE |
| TASK-034 | 会话置顶/归档/改名/删除/清空 | DONE |
| TASK-035 | 消息增量加载与自动滚动 | DONE |
| TASK-036 | 统一错误处理与中文文案映射 | DONE |
| TASK-037 | 设置页与设置读写 UI | DONE |
| TASK-038 | 模型选择器与默认模型联动 | DONE |
| TASK-039 | 会话自动标题与新建对话 | DONE |
| TASK-040 | 前端单测与覆盖率门禁 | DONE |
| TASK-041 | 前端关键组件测试 | DONE |
| TASK-042 | Electron E2E 基础设施与关键链路 | DONE |

### 质量门禁

| 项 | 结果 |
|---|---|
| 前端单测 | **280 通过 / 0 失败**，Vue warn = 0 |
| 前端覆盖率 | 行 83.11% / 分支 71.73% / 函数 72.93% / 语句 83.24%（门槛 70/60） |
| 后端单测 | **459 通过**，行 86.61% / 分支 70.44%（JaCoCo 门禁通过） |
| E2E（Playwright） | **6/6 通过（33 s）** |
| `npm run verify` | 默认 **6/6**；`-IncludeE2E` **7/7** |

### 主要架构变化

- 新增前端服务层：`http.ts`（信封/鉴权/错误归一化）、`sse-parser.ts`（fetch+ReadableStream）、`clipboard.ts`、`debounce.ts`、`session-title.ts`。
- 新增 composables：`useSseChat`（流式状态机 + 批量 flush）、`useMarkdown`（渲染/清洗/节流）、`useAutoScroll`、`useErrorHandler`。
- 主进程新增 `ICP_DATA_DIR` 覆盖（E2E 隔离/便携模式）与更稳健的仓库根推导。

### 关键缺陷（E2E 发现）

| 编号 | 级别 | 问题 | 状态 |
|---|---|---|---|
| D-79 | **P0** | `http.ts` 期望 `baseUrl`，preload 返回 `apiBase` → 真实应用所有 API 失败 | 已修复 + 回归单测 |
| D-80 | **P1** | 历史会话消息未桥接到问答页视图 → 打开历史会话为空 | 已修复 + 4 条单测 |
| D-71 | P1 | `ErrorNotice` 的 `showRetry` Boolean prop 缺省为 false → 重试按钮永不显示 | 已修复 |
| D-75 | P2 | 代码块复制按钮因 `watch(immediate)` 时序问题永不注入 | 已修复 |

### 遗留问题与技术债

| # | 问题 | 处置 |
|---|---|---|
| R-97 | 组件测试用 Element Plus 轻量桩 | 逻辑为组件自身代码，覆盖有效 |
| R-103 | E2E 依赖已构建产物 + Electron 二进制 | `test:e2e` 自动构建；二进制缺失需手动 `install.js` |
| R-104 | 前端/后端契约字段（apiBase vs baseUrl）易漂移 | 已补回归用例 |
| — | 剪贴板内容、残留进程未做强断言 | 记入 TASK-063 最终验收清单 |

### 安全结论

- API Key 不入库/不入日志；E2E 用占位 Key。
- Markdown 三层防护（`html:false` + 规则收口 + DOMPurify），XSS 载荷 DOM 断言通过。
- 服务仅绑定 `127.0.0.1`，E2E 断言页面仅加载 `file://`。

### 下一阶段依赖

Sprint 3（TASK-043～056）：悬浮窗多窗口管理、全局快捷键、窗口生命周期。前端 `useSseChat`/`http`/`sse-parser` 可直接复用到悬浮窗。

---

## V0.2 进行中（2026-12-04 起）

| 项 | 内容 |
|---|---|
| 版本目标 | **0.2.0**（当前代码版本仍为 0.1.0，发布时统一提升） |
| 范围 | 简历 × JD 的个性化面试辅助与模拟面试（见 `docs/V0.2-ASSESSMENT.md`） |
| 决策 | D1=A（Java PDFBox+POI）、D2=批准（实测 +19.3 MB）、D3=不新增 IPC、D4=ADR-021～023、D5=A/B、D6=做；**D7=云端 STT（无 TTS）、D9=stt-provider 前缀、D13=按 070–091 重排** |
| 进度 | **TASK-065～091 DONE（代码/自动化收口，27/27）**；**尚未发布 0.2.0**：真实 STT 供应商验证/数据政策（D10）、真实麦克风手工验收、0.2.0 版本提升与安装包构建待执行 |
| 已落地 | V3 迁移（12 张表 + `chat_session` 三列）；证据索引"FTS5 探测 + 回退"；`/health` 暴露 `features.fts5`；PDF/DOCX/TXT 解析与 multipart 上传（令牌/来源/魔数/5MB/文件名清洗/正文截断）；简历 AI 结构化解析（严格校验 + 原文 excerpt 定位 + 只写 PENDING）；事实确认/修正/删除与来源留痕；**个人资料中心界面**（导入/解析/逐条确认）；**岗位 JD 管理**（档案 CRUD、必备/加分分列、当前岗位互斥、要求确认状态）；**JD 智能解析**（`POST /jobs/{id}/parse`，五类要求 + 年限/职级/领域 + 严格 schema 校验 + 失败置 `FAILED` + 只替换待确认要求 + 不写个人资料表；内置 `JD_PARSE` 提示词，V5 迁移）；**岗位 JD 管理界面**（`/jobs`，粘贴/上传 JD、保存并解析、五类分列编辑、确认/拒绝/删除、多岗位切换）；**解析默认模型回退**（未设置全局默认时取启用模型，优先 `is_default`；简历/JD 共用，避免界面配置后解析报未设置默认模型）；**匹配引擎**（`POST /matching/analyze`：确定性五状态 + 证据 `fact_id` + 缺口问题，不调用模型、不输出百分比、无证据不出证据强度；`DELETED`/`AI_INFERRED`/`GENERAL_KNOWLEDGE` 不参与）；**匹配持久化与矩阵 UI**（`GET /matching` 最近结果与 `MATCH_NOT_READY`；按 `(resume_id, job_id)` 单事务全量替换 `profile_job_match`；`/match` 矩阵、证据 chip 打开事实原文/出处、编辑事实后重新匹配；不展示百分比/分数）；**面试重点生成**（`focus` 按类别/状态/requirementId 排序，每项带 `requirementId` 与 `factIds`；`focusNotice` 对无 JD/无可用要求给出明确提示；矩阵页展示优先级、原因、建议问题与对应要求编号）；**证据检索**（`EvidenceRetrievalService`：FTS5 主召回 + 中文/异常 LIKE 兜底 + FTS5 不可用回退索引；按 resume/状态/来源过滤；TopK 默认 8；`context_window × 35%` 预算裁剪、至少 3 条；空证据降级；不读取 `content_text`；1k 事实 <50ms；回退索引补同步触发器与启动补灌）；**三区 Prompt 与回答状态机**（`QA_EVIDENCE` 模板 + `EvidencePromptAssembler` 固定区1/区2/区3 隔离并清洗伪分区标记；`AnswerStateMachine` 四态：SUPPORTED/PARTIALLY_SUPPORTED/UNSUPPORTED/GENERAL_KNOWLEDGE；本任务未新增 HTTP 端点）；**事实核查器**（`AnswerPayloadParser` + `AnswerVerifier` C1–C5：无依据/其他简历/已失效/AI 推断 claim 剥离并降级，数字缺失标「资料中无此数据」，动作强度不足/泛化表述降级，未确认证据不能支撑敏感经历；`AnswerEvidenceWriter` 按 assistant 消息全量替换 `answer_evidence`；`AnswerVerificationService` 提供解析/核验/落库）；**五种回答模式**（`AnswerMode`：CONCISE/STANDARD/DEEP/STAR/PRINCIPLE，Prompt 注入模式约束；PRINCIPLE 模式由核查器兜底剥离所有个人经历陈述；未知模式回退 STANDARD）；**实时证据化问答**（`/chat/completions` 可选 `resumeId`/`jobId`/`answerMode`，未提供保持 V0.1；提供时检索证据集 → 三区 Prompt → 缓冲结构化输出 → 核查/引用落库 → 分块发送核查后 Markdown；`start` 附 `sendScope`，`done` 附状态/证据/缺口/追问；解析失败降级为纯文本并标记 UNSUPPORTED；前端 `/` 问答页新增简历/岗位/回答模式选择与证据面板（状态徽标、证据原文/引用标记、缺口、追问、逐条核查、「本次发送内容」查看）；preflight 在 SSE 前校验模式/简历/岗位，非法参数返回 400/404）；**面试会话与角色模型**（V7 迁移：`interview_session` 加 `user_role`/`ai_persona`（仅 SELF，CHECK 拒 IDEAL）/`transcript_retention`（默认 DISCARD）/`voice_enabled`；`POST /interview/sessions` 创建 `chat_session`+`interview_session` 1:1 绑定，`POST /interview/sessions/{id}/finish` 结束；角色标签由 `user_role` 反推四组合并随响应返回；SAVE 保留、DISCARD 物理删除会话/消息/面试行；删除 `chat_session` 级联删除面试行；新增 `INTERVIEW_SESSION_CLOSED`（409）；`stt_provider_id` 列留待 V8/TASK-084 与 `stt_provider` 一起创建）；**面试计划与动态追问**（`MatchingService.preview` 只算不落库；`InterviewPlanService` 按面试重点优先级取前 `plannedTurns` 题（MUST 优先、不机械按分类）、仅岗位/仅简历/无上下文均有降级计划并去重；`InterviewAnswerAnalyzer` 确定性四维判定（正确性/深度/真实性/取舍）输出 CLEAR/VAGUE/WRONG；`InterviewDialogService` 维护“追问≤3、按主问题重置、不重复同题、用尽返回 FINISHED”，状态从 `chat_message` 推导可恢复；`POST /interview/sessions/{id}/next`、`POST /interview/sessions/{id}/answers`；否认已确认事实→纠偏并引用事实原文，PENDING/AI 推断不算矛盾；仅 CANDIDATE 角色可用）；**双角色文本工作台 UI**（`/interview` 路由与「模拟面试」导航；创建表单选择角色/简历/岗位/题数/留存；候选人有计划预览、追问/纠偏、四维判定展示与结束；面试官复用 SSE 证据化问答并显示「我（面试官）/AI（模拟我）」；角色标签统一取后端 `roleLabels`；DISCARD 结束清空消息/计划并提示删除、SAVE 保留；本地仅保存 `interviewId/chatSessionId/userRole` 用于中途退出恢复，失效指针自动清理；新增 `GET /interview/sessions/{id}`）；**STT 供应商配置（V8）**（`stt_provider` 表 + `interview_session.stt_provider_id` + `voice_utterance` 无音频列；`/stt/providers` CRUD + `/test` 仅探测 `GET /models` 不发送音频；无 Key 409，伪 Key 401→502 `AI_PROVIDER_AUTH_FAILED`；响应/错误不回显 Key；凭据独立前缀 `InterviewCopilot:stt-provider:` 与 AI 凭据隔离，Dpapi 分目录，孤儿清理不枚举 STT 前缀；远程 Base URL 强制 HTTPS；面试会话可绑定已存在 STT 供应商，删除置 NULL）；**STT 转写接口**（`OpenAiSttAdapter` 独立 SPI：`POST {baseUrl}/audio/transcriptions` multipart，model=whisper-1，默认超时 30s；`POST /voice/stt` 接收 multipart `audio`（≤5 MB，MIME/魔数校验：超限 413、不支持 415、损坏 422），可选 `interviewId`/`providerId`/`speaker`；无凭据 409、禁用 409、上游 401→502/429/500/坏 JSON/超时→504/已结束→409；转写网络调用在事务外；仅 SAVE 会话写入 `voice_utterance`，DISCARD 不落库；multipart 阈值改为 6MB 保持内存，音频不落数据目录；无前端录音 UI）；**语音输入工作台**（`VoiceInput`：显式点击才 `getUserMedia({audio:true})`；录音→暂停/继续→停止并转写→可编辑草稿→「确认使用」才填入输入框，仍需用户点击提交/发送；重录/丢弃不提交；权限拒绝/无设备/STT 失败可读提示并可继续文字输入；工作台与标题栏「正在录音」可见指示；创建面试可选已启用且有凭据的 STT 供应商（默认无语音）；主进程权限处理器只放行自身源 + 纯音频 media，其他一律拒绝；无新增 IPC/无迁移）；**语音隐私与留存**（V9 设置 `privacy.voiceInputEnabled` 默认 false；设置页「语音输入总开关」；关闭时不列 STT 供应商、无 VoiceInput/不请求麦克风；创建表单「语音发送范围」说明；DISCARD 结束级联删除 `voice_utterance`（随 chat_session），SAVE 保留；音频零落盘见 TASK-085；手工验收清单 `docs/reports/VOICE-MANUAL-ACCEPTANCE.md` 待执行）；**双角色证据化评价**（V10 `interview_evaluation.user_role` 快照；`POST /interview/sessions/{id}/evaluations` 确定性评价最近“候选人式回答”（CANDIDATE→user 消息、INTERVIEWER→assistant 消息），五维度 TECH_ACCURACY/TECH_DEPTH/PROJECT_EXPRESSION/LOGIC/JD_COVERAGE 各给 1–5 分或 null；有分维度必须带逐字原话 quote；无依据拒评；无总分/百分比；同题替换幂等；无回答 400/不存在 404）；**训练报告与建议**（`GET /interview/sessions/{id}/report` 确定性报告：分组评价、盲区仅来自实际低分（≤2）并带原话、缺口来自拒评/未覆盖岗位要求、按顺序的具体建议（主题+动作+原因）、下一轮主题优先岗位要求技能；空场次/未评价有明确提示且不编造；无总分/百分比/趋势；评价引擎基线校准使低分可达）；**历史训练记录与对比 UI**（后端 `GET /interview/sessions` 倒序历史（评价轮次/是否已有报告）、`GET /interview/sessions/compare?left&right` 返回两份报告与“不计算差值/不绘制进步曲线”说明；前端 `/training-history`「训练记录」页：列表、生成评价、查看报告、选择训练 A/B 并列对比；已删除会话从历史消失、评价级联删除、对比 404）；**审查整改（2026-12-26）**：AUD-01 发送竞态修复（等待首屏模型加载完成；未受理问题回填输入框；2 单测 + E2E-SEND-001）、AUD-02 设置页 STT 供应商管理界面（CRUD/测试连通/启停/删除，Key 仅显示末 4 位）、E2E 稳定性加固（桩保持流、置顶轮询）；**第二轮整改（2026-12-26 下午）**：V0.2 实现增量文档 `docs/V0.2-IMPLEMENTATION.md` + 11 份交付文档顶部指引（AUD-04）、V0.1.0→V10 升级迁移测试（AUD-05）、`ParentProcessWatchdog`（`ICP_PARENT_PID`，强杀 Electron 后 Java 自行退出；AUD-06，E2E-PROC-001） |
| 验证 | 后端 **730 passed**；前端 **492 passed**（44 文件）；typecheck 通过；verify **8/8**（MAVEN_ARGS=-o）；**全量 E2E 39 passed / 1 skipped（6.0m，2026-12-26 下午，桌面空闲、前台 Program Manager）**（含 E2E-SEND-001、E2E-PROC-001；跳过项为需真实 Key 的 real-provider；游戏占前台时的 FLOAT-003/004 失败为环境性，游戏退出后通过）；前端 bundle 1905.2 KB / 1910 KB（总预算显式 +10 KB，见 ACCEPTANCE 第 7 节）；升级迁移测试 FlywayMigrationTest（含 V0.1.0→V10）5 passed；ParentProcessWatchdogTest 3 passed；**打包环境实测 fts5=true（历史记录）**；验收报告 docs/reports/ACCEPTANCE-0.2.0.md |
| 下一步 | **发布前外部/手工验收（待用户）**：真实 STT 供应商验证与数据政策确认（D10）、`docs/reports/VOICE-MANUAL-ACCEPTANCE.md` 真实麦克风清单；通过后提升版本到 0.2.0、构建安装包并做安装/升级/卸载冒烟、打 tag。审查整改 AUD-01/02/04/05/06 已完成；剩余 AUD-09 日志自动扫描测试/训练记录页专属 E2E |

---

## V0.3 进行中（2026-12-29 起）

| 项 | 内容 |
|---|---|
| 方向 | 双模式（Training Mode 模拟面试 + Copilot Mode 实时辅助）；首要突破点：桌面体验；技术栈 Electron + Vue 3 + TypeScript、Java 21 + Spring Boot 不变 |
| 版本 | 未定（代码版本仍 0.1.0；V0.2 未发布，STT D10/真实麦克风待验收） |
| 进度 | **TASK-092 Electron 悬浮窗技术验证：DONE（2026-12-29）** — 自动化验证通过（本机辅助 20 PASS / 1 NOT_VERIFIED，报告 §10）+ 用户本人 2026-12-29 确认完成 Windows 人工验收（逐项细节/截图未提供，待补；报告 §11）；**TASK-093 草案（未开工、待评审）** |
| 已落地 | 复用既有独立悬浮窗（BrowserWindow、alwaysOnTop、setOpacity、拖拽 CSS region、关闭即隐藏/隐藏恢复、几何持久化、退出清理）；本次新增**点击穿透**：`ICP.windowSetIgnoreMouseEvents`（`icp:window:set-ignore-mouse-events`，boolean 校验、仅悬浮窗、默认关闭、不持久化、可从主窗口设置恢复）+ preload 白名单 + `FloatingSettings` 开关；`floatingWindowState()` 带 `ignoreMouseEvents`；创建/显示时套用。无 Java 后端改动、无新依赖/迁移 |
| 验证 | `npm run verify` **8/8**（后端 **730 passed**、前端 **499 passed / 45 文件**、typecheck 通过、bundle **1907 KB / 1910 KB**）；`floating-ignore-mouse.test.ts` 3、`settings-ui` +2、`floating-components` +1、`ipc-contract` 通道 17→18；E2E `floating-v03.spec.ts` **3 passed**；全量 E2E **42 passed / 1 skipped（6.1m）**（第一次 41 passed/1 failed/1 skipped 为既有的 `history-settings` HIST-001 偶发 `AI_STREAM_INTERRUPTED`，隔离重跑 2/2 通过，非本次改动引入） |
| 人工验收归档 | 用户本人 2026-12-29 确认「Windows 人工验收已由用户完成」（报告 §11）；本会话另有自动化 + Win32 只读探针 20 PASS / 1 NOT_VERIFIED（报告 §10：真实鼠标拖动/物理点击滚动穿透当时未验证，已由用户确认完成覆盖）。用户未提供逐项结果、环境、截图/日志 → 逐项证据待补（不编造）。 |
| 文档冲突（未改基线/ADR） | （1）新 IPC 不在 V0.1 冻结基线 §5 表 → 按 ARCHITECTURE §7.3 在 `docs/ELECTRON.md` 增量登记（先例：TASK-048/052 新通道）；（2）主窗口关闭语义：PRD FR-002/TASK-PLAN:2151 说退出整机，ELECTRON.md:637/640 说托盘时隐藏不退出；实际代码销毁主窗口、有悬浮窗时应用继续（E2E-V03-003 验证）；TASK-092 未改行为；（3）ELECTRON.md 说 set-always-on-top/set-opacity 发起窗口必须悬浮窗，实际设置页（主窗口）可调用——既有文档偏差；（4）V0.1 ELECTRON.md「不设鼠标穿透」→ TASK-092 默认关闭、用户显式开启的验证开关 |
| 工程审查（2026-12-29） | 报告 `docs/reports/V0.3-ENGINEERING-AUDIT-2026-12-29.md`：TASK-092 归档关闭；主窗口关闭语义冲突（草案 `docs/adr/ADR-027-window-close-semantics.md`，未批准）；点击穿透恢复缺口（含主窗口重开后开关状态不同步）；bundle 复核 1907/1910 KB；HIST-001 根因（测试等待 + SSE 客户端断开分类错误，`FAILED/AI_STREAM_INTERRUPTED` 而非 `CANCELLED`）；ELECTRON 文档已修正 set-always-on-top/set-opacity 等说明；双顶栏建议；TASK-093 草案已登记未开工 |
| 下一步 | 评审 `docs/reports/V0.3-ENGINEERING-AUDIT-2026-12-29.md` 与 TASK-093 草案；由 Lead 决策主窗口关闭语义（建议新增 ADR-027）与点击穿透恢复方案。TASK-093 未开工，不得提前实现。V0.2 发布外部验收（STT D10 / 真实麦克风）仍待用户；bundle 余量约 3 KB |
| TASK-096-A 本地实时 STT 验证（第一阶段，2026-12-29） | **STAGE-1 REVIEW PENDING（等待审核）**：报告 `docs/reports/TASK-096-A-LOCAL-STT-VALIDATION.md`；已完成仓库/编号检查、官方 sherpa-onnx 研究、本机环境检查、首选模型与许可证初筛、建议验证方案。**未下载模型/wheel、未安装依赖、未运行识别、未用真实麦克风** → 所有运行/性能/离线项 NOT TESTED。首选 `csukuangfj/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20`（Apache-2.0 声明，release 归档 487.6 MiB）；官方 server 默认 `host=""` 非回环，阶段 2 必须改仅 127.0.0.1；GPU 未验证（有 RTX 3060 Laptop，无 CUDA Toolkit）。 |
| TASK-096-A 需决策/风险 | 本任务方向（独立 Python Sidecar + 本机 WebSocket + 本地 sherpa-onnx 流式模型）与 **ADR-025**（排除 WebSocket/本地模型）冲突 → 建议新增 ADR-028 由 Lead 批准（本轮未改旧 ADR/基线）；原仓库检索 `TASK-096`/`096-A`/`LOCAL-STT` 0 命中（原有 TASK-096 记录缺失，编号归属待确认）；阶段 2 需审核批准后才可下载/安装/运行；真实麦克风须用户本人参与；模型训练数据来源与完整依赖许可证需后续复核 |
| 下一步 | 评审 `docs/reports/V0.3-ENGINEERING-AUDIT-2026-12-29.md` 与 TASK-093 草案；由 Lead 决策主窗口关闭语义（建议新增 ADR-027）与点击穿透恢复方案。TASK-093 未开工，不得提前实现。V0.2 发布外部验收（STT D10 / 真实麦克风）仍待用户；bundle 余量约 3 KB |
