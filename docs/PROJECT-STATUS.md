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
| 进度 | **TASK-065～070 DONE**；TASK-071～091 TODO（共 22 项，完成 6 项） |
| 已落地 | V3 迁移（12 张表 + `chat_session` 三列）；证据索引"FTS5 探测 + 回退"；`/health` 暴露 `features.fts5`；PDF/DOCX/TXT 解析与 multipart 上传（令牌/来源/魔数/5MB/文件名清洗/正文截断）；简历 AI 结构化解析（严格校验 + 原文 excerpt 定位 + 只写 PENDING）；事实确认/修正/删除与来源留痕；**个人资料中心界面**（导入/解析/逐条确认）；**岗位 JD 管理**（档案 CRUD、必备/加分分列、当前岗位互斥、要求确认状态） |
| 验证 | 后端 **471 passed**；前端 448；`verify` **8/8**；**打包环境实测 `fts5=true`** 且 V0.1 库原地升级 2→3 成功 |
| 下一步 | TASK-071 JD 智能解析（P2）；**语音仅 STT，TTS 已排除** |