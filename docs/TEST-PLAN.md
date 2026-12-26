# Interview Copilot 测试计划（TEST-PLAN）

> **V0.2 增量（2026-12-26）**：本文主体仍描述 V0.1 契约（已冻结的 V0.1 基线/交付文档）；V0.2 新增的数据表、API、错误码、权限与隐私变化见 [V0.2-IMPLEMENTATION.md](./V0.2-IMPLEMENTATION.md) 与 ADR-021～026。


> **文档编号**：ICP-DOC-TEST-PLAN-001
> **版本**：v0.1.0
> **日期**：2026-11-30
> **文档状态**：计划（PLANNED，尚未执行）
> **测试对象**：Interview Copilot V0.1（桌面端 + 本地 Java 服务），版本 `0.1.0`
> **事实来源**：`docs/_design-baseline.md` v0.1.0（唯一事实来源，Single Source of Truth）
> **关联文档**：`PRD.md`、`ARCHITECTURE.md`、`API.md`、`DATABASE.md`、`AI-INTEGRATION.md`、`SECURITY.md`、`ELECTRON.md`、`DEVELOPMENT.md`、`DEPLOYMENT.md`、`TASK-PLAN.md`
> **维护人**：测试负责人（QA）
> **审批人**：技术负责人（Lead）
> **适用范围**：V0.1 全部功能与非功能测试；V0.2+ 功能不在本计划内。

---

## 0. 文档说明与范围

### 0.1 目的

本文档定义 Interview Copilot V0.1 的测试目标、质量门禁、测试策略、测试环境与数据、单元/集成/E2E/安全/性能/兼容性测试用例、执行与 CI 流程、手工验收清单、缺陷分级与测试报告模板，作为 TASK-040、TASK-042、TASK-059、TASK-063、TASK-064 及发布验收的执行依据。

### 0.2 状态声明（必读）

1. 截至本计划编制时，仓库尚处于基线冻结与文档并行撰写阶段，**被测实现代码、测试代码与构建产物尚未完成**。
2. 本文档是**测试计划**，不是测试报告。文中所有“预期结果”“判定标准”均为待执行验收判据，**不表示任何用例已经执行或通过**。
3. TASK-059 负责全量测试执行、覆盖率汇总、测试报告与缺陷登记；执行记录/报告统一归档为 `docs/reports/TEST-REPORT-<version>.md`。TASK-040/TASK-042 只负责各自单测/覆盖率门禁与 E2E 基础设施的阶段结果；TEST-PLAN 只回填用例状态/已知问题，不混写执行结果，不得将计划文本回填为“已通过”。
4. 任何与 `docs/_design-baseline.md` 冲突的描述以基线为准；若确需偏离，先在基线 §14 登记 ADR，并同步修订本文档。
5. TASK-059 对本文档的修订仅限用例状态回填与已知问题登记，不改变测试策略、门禁与编号体系，也不将执行结果混写进本计划。

### 0.3 与设计基线的逐字对齐项

| 对齐项 | 本计划采用的口径（不得改写） | 基线位置 |
|---|---|---|
| 模块 | `ProviderService`、`ModelService`、`CredentialService`、`OpenAiCompatibleAdapter`、`AnthropicAdapter`、`GeminiAdapter`、`PromptAssembler`、`TokenEstimator`、`SettingService`、`AiStreamService`、`SseStreamWriter` | §3.1、§8 |
| API | Base `http://127.0.0.1:<port>/api/v1`；核心端点 `POST /chat/completions`、`POST /chat/requests/{requestId}/cancel`、`POST /admin/shutdown`、`GET /health`；鉴权头 `X-ICP-Token` | §7 |
| 错误码 | `OK`、`COMMON_INTERNAL_ERROR`、`COMMON_VALIDATION_FAILED`、`COMMON_NOT_FOUND`、`COMMON_CONFLICT`、`COMMON_DB_BUSY`、`SECURITY_UNAUTHORIZED`、`SECURITY_FORBIDDEN`、`AI_PROVIDER_NOT_FOUND`、`AI_PROVIDER_DISABLED`、`AI_PROVIDER_AUTH_FAILED`、`AI_PROVIDER_RATE_LIMITED`、`AI_PROVIDER_TIMEOUT`、`AI_PROVIDER_CONNECT_FAILED`、`AI_PROVIDER_BAD_RESPONSE`、`AI_PROVIDER_CONTEXT_TOO_LONG`、`AI_STREAM_INTERRUPTED`、`AI_CANCELLED`、`CONFIG_KEY_UNAVAILABLE`、`CONFIG_CREDENTIAL_WRITE_FAILED`、`CONFIG_CREDENTIAL_DELETE_FAILED`、`DB_MIGRATION_FAILED` | §7.4 |
| SSE 事件 | `start`、`delta`、`reasoning`、`usage`、`done`、`error`；`finishReason` 为 `stop`/`length`/`cancelled`/`error` | §7.3 |
| SSE 客户端 | 采用 **fetch+ReadableStream**（`fetch` + `ReadableStream`）解析，支持 `AbortController`，**不使用 `EventSource`**（ADR-007） | §7.3、§10 |
| 测试工具 | JUnit 5.12.2/Mockito 5.17.0/Vitest 5.1.2/Playwright 1.65.1/JDK HttpServer stub | §2.2、§2.1 |
| 覆盖率工具 | 后端 JaCoCo 0.8.16；前端使用 Vitest 5.1.2 的 coverage 能力 | §2.2 |
| 任务编号 | `TASK-001` 至 `TASK-064`；Sprint 0=`TASK-001..TASK-014`，Sprint 1=`TASK-015..TASK-028`，Sprint 2=`TASK-029..TASK-042`，Sprint 3=`TASK-043..TASK-056`，Sprint 4=`TASK-057..TASK-064` | §12 |

### 0.4 测试范围（V0.1）

1. 功能需求 FR-001 至 FR-018：工程与构建、主窗口与单实例、路由、本地 HTTP 服务、SQLite、Flyway、托管 Java 服务、AI 适配器、供应商/模型管理、Windows 凭据、AI 问答、SSE 流式回答、悬浮窗、全局快捷键、历史会话、Markdown 渲染、复制、Windows 安装包。
2. 非功能：安全基线、性能与稳定性、Windows 兼容性、安装/卸载、日志与隐私。
3. 测试层级：单元测试、集成测试、Electron E2E、安全测试、性能测试、兼容性测试、手工验收。

### 0.5 不在本计划范围

1. V0.2+ 的 AI 模拟面试、知识库 RAG、笔试专项、云同步、账号体系、多语言 UI、macOS/Linux、自动更新、代码签名。
2. 真实第三方 AI 供应商的付费问答回归（仅由人工在明确授权且使用用户自有 Key 时抽测；自动化一律使用本地 stub）。
3. 监考软件、屏幕录制、OCR、键鼠注入等产品红线能力（**永久禁止测试或实现**）。
4. 安装包代码签名与 SmartScreen 白名单（ADR-011：V0.1 不签名；只验证提示与哈希校验流程）。

### 0.6 术语与缩写

| 术语 | 含义 |
|---|---|
| SUT | System Under Test，被测系统 |
| SSOT | Single Source of Truth，即 `docs/_design-baseline.md` |
| stub | 测试替身；本计划特指用 JDK 自带 `com.sun.net.httpserver.HttpServer` 模拟 AI 供应商 |
| `RANDOM_PORT` | `@SpringBootTest(webEnvironment=RANDOM_PORT)`，避免测试端口冲突 |
| `ICP_DATA_DIR` | Java 服务数据目录环境变量，测试必须指向临时目录 |
| P0/P1/P2/P3 | 缺陷严重度，定义见 §1.4 与 §12 |
| flaky | 同一代码、同一环境重复执行结果不稳定的用例 |
| DPI | Windows 显示缩放百分比（100%/125%/150%） |
| 证据 | 命令输出、JUnit/Playwright 报告、覆盖率 XML、日志、截图或录屏 |

### 0.7 用例编号规则

1. 单元测试：`UT-001` 起三位递增，全局唯一。
2. 集成测试：`IT-001` 起三位递增，全局唯一。
3. E2E 测试：`E2E-001` 起三位递增，全局唯一。
4. 安全测试：`ST-001` 起三位递增，与 `SECURITY.md` §13 保持同号同义。
5. 性能与稳定性：`PF-001` 起；兼容性：`COMP-001` 起；质量门禁：`G-01`；必过项：`M-01`。
6. 用例编号一经发布不得复用或重排；删除用例保留编号并标注“作废”，在追溯矩阵中说明替代用例。
7. TASK-PLAN 使用任务归属编号（如 `UT-CRED-001`、`E2E-APP-001`），本计划使用全局顺序编号；两套编号的映射由 TASK-059 产出 `docs/reports/TEST-MAPPING-0.1.0.md`。流程类 E2E 编号段见 §13.4。

---

## 1. 测试目标与质量门禁

### 1.1 测试目标

1. 证明 V0.1 的 18 项功能需求在 Windows 10/11 x64 上可完成端到端业务闭环。
2. 证明三种 AI 协议（`OPENAI_COMPATIBLE`、`ANTHROPIC`、`GEMINI`）在正常、慢速、分片、429、超时、断流、取消场景下的事件归一化与错误映射正确。
3. 证明凭据只存在于用户输入、Java 进程内存与 Windows Credential Manager（失败时 DPAPI），不进入渲染进程、主进程、SQLite、日志、API 响应。
4. 证明 Electron 托管 Java 的启动、健康检查、退出清理、崩溃恢复与端口回退可靠，退出后无 `java.exe` 残留。
5. 证明 Flyway 在空库、重复启动、校验和不一致、迁移 SQL 失败时的行为符合 `DB_MIGRATION_FAILED` 与“启动拒绝”约定。
6. 证明 AI 输出经 Markdown 渲染前完成清洗，XSS、远程图片、外链、导航劫持均被阻断。
7. 建立可重复、可追溯、可自动化的测试资产，为 TASK-040 覆盖率门禁、TASK-042 E2E 基础设施、TASK-059 全量收口与 TASK-064 发布验收提供证据。

### 1.2 质量门禁（Release Gate）

| 门禁 ID | 门禁项 | 通过标准 | 证据 |
|---|---|---|---|
| G-01 | 后端单元测试覆盖率 | 行覆盖率 ≥70%，分支覆盖率 ≥60%；核心包（`security/credential`、`provider`、`ai/adapter`、`ai` SSE 归一化、`chat` 状态机、`common/error`）行覆盖率 ≥85% | JaCoCo HTML + XML（`jacoco.xml`） |
| G-02 | 前端单元测试覆盖率 | 行覆盖率 ≥70%，分支覆盖率 ≥60%；`sse-parser.ts`、`useSseChat.ts`、`useMarkdown.ts`、错误文案映射行覆盖率 ≥85% | Vitest coverage HTML/JSON |
| G-03 | P0 用例 | P0 级 UT/IT/E2E/ST 用例 100% 执行且 100% 通过，不允许跳过 | 测试报告 + 执行日志 |
| G-04 | 安全门禁 | ST-001..ST-034 全部执行；其中 ST-002、ST-003、ST-006、ST-007、ST-017、ST-022、ST-024、ST-030、ST-031、ST-034 必须通过 | 安全测试记录 + 证据 |
| G-05 | 缺陷门禁 | 无未关闭 P0、P1 缺陷；P2 缺陷 ≤5 个且均有修复计划与责任人；P3 可进入后续迭代 | 缺陷列表 |
| G-06 | E2E 冒烟 | E2E-001..E2E-011 全部通过；其中安装/启动、退出无残留、历史持久化为必过项 | Playwright HTML 报告 + trace |
| G-07 | 性能门禁 | PF-001..PF-012 达到 §8 阈值，或在报告中记录经 Lead 批准的偏差与风险 | 性能记录表 |
| G-08 | 稳定性门禁 | flaky 率 <2%；同一用例连续两次执行不得出现相反结果；无 P0 级 flaky | CI 历史记录 |
| G-09 | 可追溯性 | 每个 FR-001..FR-018 至少映射到一个手工验收项，且映射到 UT/IT/E2E/ST 中至少两类证据 | 追溯矩阵 §13 |
| G-10 | 文档与命令 | `mvnw test`、`npm test`、`npm run test:e2e`、`npm run verify` 在干净环境可执行；报告路径固定 | CI 日志 |

> 覆盖率统计范围：后端仅统计 `apps/server/src/main/java`，排除 DTO、entity、config、纯常量、`InterviewCopilotApplication` 入口与 Flyway SQL；前端仅统计 `apps/desktop/src` 与主进程被单测覆盖的纯逻辑文件，排除类型声明、样式、`main.ts` 入口。排除项必须在 JaCoCo/Vitest 配置中显式登记，不得用排除规则规避核心逻辑覆盖。

### 1.3 必过用例（Mandatory Cases）

| 必过项 | 覆盖内容 | 关联用例 | 判定 |
|---|---|---|---|
| M-01 | 空库迁移 + 种子数据 | IT-002 | 7 张表、5 个内置供应商、3 个内置提示词、12 个默认设置全部存在 |
| M-02 | 本地令牌过滤 | IT-006、ST-007、ST-033 | 缺失/伪造 401，合法 200，Origin 不能替代令牌 |
| M-03 | SSE 正常流 | IT-019、UT-021、UT-040 | 事件顺序 `start → delta* → usage? → done`，消息 `COMPLETED` |
| M-04 | SSE 取消 | IT-022、UT-042、UT-061 | `done.finishReason=cancelled`，消息 `CANCELLED` 且保留内容 |
| M-05 | 凭据不出明文 | UT-015、IT-009、ST-002、ST-003、ST-006 | API/DB/日志均无明文 Key |
| M-06 | XSS 清洗 | UT-064、ST-017 | 恶意 AI 输出不执行脚本、不保留事件属性 |
| M-07 | 退出无残留 | E2E-011、ST-013、ST-034 | `java.exe` 退出、端口释放、快捷键注销 |
| M-08 | 历史持久化 | E2E-010 | 重启后会话/消息仍可读，顺序与状态一致 |
| M-09 | 迁移失败拒绝启动 | IT-004、IT-005 | 应用不监听端口，日志/启动提示含 `DB_MIGRATION_FAILED` |
| M-10 | 安装包冒烟 | E2E-001 | NSIS 安装、桌面/开始菜单快捷方式、首次启动成功 |

### 1.4 缺陷分级（摘要，完整定义见 §12）

| 级别 | 定义 | 示例 | 响应/修复 SLA |
|---|---|---|---|
| P0 | 阻断发布、数据丢失、安全红线、凭据明文泄露、应用不可启动 | 迁移失败仍启动；Key 出现在日志；XSS 可窃取令牌；退出残留 java 进程 | 4 小时内响应，24 小时内修复或提供阻断规避 |
| P1 | 核心功能不可用、主要路径错误、集成中断 | SSE 无法结束；取消后消息卡在 STREAMING；供应商 CRUD 失败；历史丢失 | 8 小时内响应，3 个工作日内修复 |
| P2 | 次要功能异常、边界错误、有绕行方案 | 快捷键冲突提示缺失；分页边界错误；错误文案不准确 | 2 个工作日内响应，10 个工作日内修复 |
| P3 | 体验/文案/样式问题，不影响功能正确性 | 对齐偏差、提示语错别字、动画卡顿 | 5 个工作日内响应，排入后续迭代 |

### 1.5 门禁判定规则

1. 门禁由 QA 汇总、Lead 审批；任何门禁豁免必须书面记录豁免项、原因、风险、补偿措施与截止日期。
2. 覆盖率数值以 CI 生成的报告为准，不以人工统计或“抽样通过”替代。
3. 未执行（Not Run）不等于通过；SKIP 用例必须标注原因，P0 用例禁止 SKIP。
4. 安全用例未全部执行时，不得发布；P0/P1 缺陷未关闭时，不得发布。

---

## 2. 测试策略

### 2.1 测试金字塔与比例

| 层级 | 用例占比目标 | 执行耗时占比 | 主要工具 | 关注点 |
|---|---|---|---|---|
| 单元测试（UT） | ≥60%，约 63% | 约 25% | JUnit 5.12.2、Mockito 5.17.0、Vitest 5.1.2、@vue/test-utils 2.6.0、jsdom 31.0.1 | 纯逻辑、边界、异常映射、协议解析、状态机、组件节流 |
| 集成测试（IT） | 25%–30%，约 27% | 约 55% | `@SpringBootTest(webEnvironment=RANDOM_PORT)`、JDK `HttpServer` stub、SQLite 临时库、TestRestTemplate/`java.net.http.HttpClient` | Spring 装配、MyBatis、Flyway、真实 HTTP/SSE、令牌/CORS、事务 |
| E2E（Electron） | ≤10%，约 10% | 约 20% | Playwright 1.65.1 `_electron` | 安装/启动、窗口、悬浮窗、快捷键、进程生命周期、持久化 |
| 手工验收 | 不计入自动化比例 | 发布前一次 | 手工 + 检查单 | 视觉/交互、安装包、DPI、多显示器、安全人工核查 |

**比例理由**：

1. 本项目的核心风险集中在 AI 协议解析、SSE 状态机、错误码映射与凭据边界，这些适合用快速、确定性的单元测试覆盖。
2. SQLite 单写者、Flyway、Spring Security Filter、SSE 输出、HTTP 状态码必须经过真实 Spring 上下文与真实 HTTP 才能证明，因此集成层占比高于普通 CRUD 应用。
3. Electron E2E 启动慢、依赖桌面会话、容易受 DPI/窗口焦点影响，只保留生命周期与关键用户旅程，避免把业务正确性押在脆弱的 UI 脚本上。
4. 与经典 70/20/10 相比，本计划把集成层提高到约 27%，是**风险驱动的有意右移**；单元层仍为最大层。

### 2.2 测试层级定义

| 层级 | 边界 | 进入条件 | 退出条件 |
|---|---|---|---|
| L1 单元 | 单个类/函数/组件；外部依赖 mock；无网络、无数据库、无 Electron | 代码可编译；接口冻结到可 mock | P0 用例全绿；覆盖率达标；无未解释的 flaky |
| L2 集成 | 真实 Spring Boot + 真实 SQLite + 真实 HTTP/SSE + stub 上游；不启动 Electron | Flyway 脚本可用；stub 可用；临时数据目录可写 | 迁移、鉴权、CORS、CRUD、SSE、状态机用例全绿 |
| L3 E2E | 真实 Electron 安装包/开发构建 + 真实 Java 子进程；不访问外网 | 安装包或 `out/` 构建产物可用；Windows 桌面会话可交互 | 安装、启动、窗口、快捷键、退出用例全绿 |
| L4 手工验收 | 真实用户操作、安装/卸载、DPI、多显示器、安全人工核查 | 自动化门禁通过；发布候选版本冻结 | 手工清单全部勾选；遗留风险获批 |

### 2.3 风险驱动测试重点

| 风险 ID | 风险 | 影响 | 优先级 | 主要测试 |
|---|---|---|---|---|
| R-01 | SSE 流式协议解析、分片、乱序、心跳、断流、取消 | 回答卡死、重复内容、消息状态错误 | 极高 | UT-021..UT-042、UT-053..UT-063、IT-019..IT-028 |
| R-02 | 凭据泄露到 API/DB/日志/渲染进程 | 安全事件、用户 Key 失窃 | 极高 | UT-015..UT-020、IT-009..IT-012、ST-001..ST-006、ST-027、ST-031 |
| R-03 | Flyway 迁移失败或重复执行 | 应用无法启动或数据损坏 | 极高 | IT-001..IT-005、ST-024、E2E-003 |
| R-04 | Java 子进程/端口/退出清理 | 残留进程、端口占用、无法再次启动 | 极高 | E2E-001、E2E-003、E2E-011、ST-012、ST-013、ST-034、PF-010 |
| R-05 | AI 输出 XSS / 远程图片 / 外链劫持 | 令牌被窃取、隐私外泄 | 极高 | UT-064..UT-066、ST-014..ST-018、ST-022 |
| R-06 | SQLite 单写者与并发 | `SQLITE_BUSY`、请求失败、数据不一致 | 高 | IT-009..IT-018、PF-006、PF-011 |
| R-07 | 上游 401/429/超时/错误报文透传 | 错误提示错误、泄漏上游敏感信息 | 高 | UT-025..UT-029、UT-034、IT-012、IT-023..IT-026 |
| R-08 | 取消/客户端断开的资源回收 | 线程/连接泄漏、上游持续计费 | 高 | UT-042、UT-061、IT-022、PF-008 |
| R-09 | DPI/多显示器布局 | 控件截断、悬浮窗越界、点击偏移 | 中 | COMP-001..COMP-008、E2E-002、E2E-007 |
| R-10 | NSIS 安装/卸载与数据保留 | 安装失败、快捷方式缺失、数据误删 | 中 | E2E-001、ST-029、手工 FR-018 |

### 2.4 测试设计原则

1. **确定性优先**：所有自动化测试不访问真实 AI 供应商、不使用真实用户 Key、不依赖当前时间/随机端口/网络抖动。
2. **独立隔离**：每个测试用例使用独立临时数据目录与独立 SQLite 文件；stub 使用随机端口并随测试销毁。
3. **黑盒断言优先**：优先断言 API 响应、SSE 事件、数据库状态、进程状态；避免对私有实现细节过度耦合。
4. **失败可诊断**：失败时保存请求/事件序列、脱敏后的日志、SQLite 副本（脱敏）、Playwright trace/截图。
5. **计划与执行分离**：本文档只定义判据；执行结果由 TASK-059 统一写入 `docs/reports/TEST-REPORT-<version>.md` 并登记缺陷，TASK-040/TASK-042 只输出各自阶段门禁结果；本文档只回填状态/已知问题，禁止混写。

---

## 3. 测试环境与数据

### 3.1 参考环境（必须记录到测试报告）

| 项目 | 基线要求 | 本计划使用 |
|---|---|---|
| 操作系统 | Windows 11/10 x64 | Windows 11 专业版 10.0.26300（开发参考机）+ §9 兼容矩阵 |
| JDK | Temurin 21.0.12.1 LTS | 与基线一致，`JAVA_HOME` 指向 JDK 21 |
| Maven | 3.10.0 + Maven Wrapper 3.10.0 | 使用仓库 `mvnw`/`mvnw.cmd` |
| Node.js / npm | 24.18.0 / 11.16.0 | 与基线一致 |
| TypeScript | 5.9.3 | 与基线一致；本计划不升级 7.x（ADR-002） |
| Vue | 3.5.46 | 与基线一致 |
| Vite / electron-vite | 8.4.0 / 6.0.0 | 与基线一致 |
| Tailwind CSS | 3.4.19 | 与基线一致；不升级 v4（ADR-003） |
| Electron | 45.5.0 | E2E 使用构建后的 Electron |
| Spring Boot | 3.5.16 | 集成测试真实版本 |
| MyBatis Spring Boot Starter | 3.0.5 | 与基线一致（ADR-005） |
| SQLite JDBC | 3.49.1.0 | 集成测试真实版本 |
| Flyway | 11.7.2 | 集成测试真实版本（ADR-004） |
| JNA / JNA Platform | 5.19.1 | 凭据管理与 DPAPI 相关单元/手工测试 |
| ESLint | 9.39.5 | 静态检查；与 typescript-eslint 8.74.0 组合（ADR-016） |
| 测试框架 | JUnit 5.12.2 / Mockito 5.17.0 / Vitest 5.1.2 / Playwright 1.65.1 | 与基线 §2.1/§2.2 一致 |
| 覆盖率 | JaCoCo 0.8.16（后端）、Vitest coverage（前端） | 与 §1.2 门禁配套 |
| 显示环境 | 桌面会话，支持窗口置顶/快捷键 | E2E 使用自托管 Windows 交互式 Runner 或本机桌面 |
| 网络 | 自动化测试禁网（依赖已预装） | 无外网依赖；stub 监听 `127.0.0.1` |

> 完整版本矩阵以基线 §2 为准；上表列出测试需核对/记录的关键锁版项，TASK-060 按基线 §15 第 8 项逐项比对。

### 3.2 测试数据目录与隔离

1. 单次测试运行根目录：`%TEMP%\icp-test-<runId>\`；`runId` 使用 CI 构建号或本地 `yyyyMMddTHHmmss`。
2. 每个用例目录：`%TEMP%\icp-test-<runId>\<UT|IT|E2E|ST>-<caseId>-<shortUuid>\`。
3. Java 集成测试设置 `ICP_DATA_DIR` 指向该用例目录，数据库文件固定为 `data\interview-copilot.db`；同时设置独立的 `ICP_LOG_DIR=logs\`。
4. **每个测试用例独占一个 SQLite 文件**：通过 `@DirtiesContext(AFTER_EACH_TEST_METHOD)` + 每方法新建临时目录实现；禁止多个 IT 用例共用同一数据库文件。
5. 单元测试不创建 SQLite、不启动 Spring；面向数据库的 mock 必须显式验证“未发生真实连接”。
6. 禁止使用生产目录 `%APPDATA%\InterviewCopilot` 与开发目录 `%APPDATA%\InterviewCopilot-dev`；测试启动脚本必须在最前面断言 `ICP_DATA_DIR` 位于 `%TEMP%\icp-test-*` 下。
7. 清理策略：成功用例立即删除临时目录；失败用例保留至缺陷关闭后 7 天，归档前删除令牌、Key、用户文本等敏感内容。CI 工作区不得保留真实凭据。

### 3.3 AI 供应商 stub 设计（JDK HttpServer）

1. 使用 JDK 自带 `com.sun.net.httpserver.HttpServer` 创建 stub，**不引入 mockwebserver**（与基线 §2.2 一致）。
2. 绑定 `127.0.0.1` 与随机端口：`HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)`；测试通过 `server.getAddress().getPort()` 拼出供应商 `baseUrl`。
3. 脚本化响应对象 `StubScript` 至少支持：HTTP 状态码、响应头、响应体分片、分片间延迟、是否发送 `[DONE]`、是否在指定字节后断开、是否返回畸形 JSON、是否返回错误报文。
4. 必须覆盖的响应剧本：
   - OpenAI 兼容：正常 SSE、`usage` 在末尾、`reasoning_content`、无 `usage`、`stream_options` 不被识别、401、429（带 `Retry-After`）、500、首包超时、流中途断开、畸形 `data:`。
   - Anthropic：`message_start`、`content_block_delta`（`text_delta`/`thinking_delta`）、`message_delta.usage`、`message_stop`、错误事件。
   - Gemini：`candidates[0].content.parts[].text`、`usageMetadata`、`finishReason`、`alt=sse` 分片。
   - 模型列表：`GET /models`、`GET /v1/models`、不支持模型列表的错误响应。
5. stub 记录请求（方法、路径、头、请求体）供断言；测试 Key 使用固定假值（如 `sk-test-000000000000`），不得使用真实 Key。
6. 慢速/分片/断流必须可控：`chunkDelayMs`（如 50/500/2000）、`splitAtBytes`（在 UTF-8 多字节字符边界拆包）、`disconnectAfterChunks`；测试结束调用 `server.stop(0)`。
7. 超时类测试优先缩短 `AppProperties` 的连接/首包/空闲超时，不在 CI 中真实等待 30/60/300 秒。
8. stub 断言失败信息必须包含实际收到的请求头/路径，但不得输出真实凭据。

### 3.4 凭据测试隔离

1. 单元测试使用 Mockito 5.17.0 mock `CredentialService`/`WindowsCredentialManager`，验证调用参数、返回值与异常映射，不触碰真实 CredMan。
2. 集成测试使用 `test` profile 下的 `FakeCredentialStore`（内存 Map，接口与 `CredentialService` 一致），禁止在 CI 中写入真实 Windows Credential Manager。
3. 与真实 CredMan/DPAPI 的集成用例标记 `@Tag("manual")`，默认不进入 CI；执行者必须使用**测试专用 Windows 账户/自建假 Key**，执行后清理 target 与 DPAPI 文件。
4. `ST-001`、`ST-005`、`ST-025`、`ST-026` 为人工/可选真实环境用例；其余凭据相关自动化用例使用 fake 实现。
5. 必须验证“不存在”路径：`GET /api/v1/providers`、`/{id}`、SQLite 文件（含 `-wal`/`-shm`）、`main.log`、`server.log`、Playwright 网络记录中均无明文 Key。
6. 测试夹具中的 Key 统一为 `sk-test-<随机后缀>` 或 `test-key-<uuid>`，不得从用户环境变量读取真实 Key。

### 3.5 测试数据与夹具

| 夹具 | 内容 | 使用处 |
|---|---|---|
| F-PROVIDER | 5 个内置供应商 + 1 个自定义 stub 供应商（随机端口、假 Key） | IT-002、IT-009..IT-012、IT-019..IT-026 |
| F-MODEL | 每个供应商 1–3 个模型，含默认/禁用/推理模型 | UT-010..UT-014、IT-013..IT-015 |
| F-SESSION | 100 个会话，标题含中英文/特殊字符，含置顶/归档 | IT-016、IT-017、PF-006 |
| F-MESSAGE | 正常、5000 字长回答、含 XSS、含代码块、失败/取消状态 | UT-064..UT-066、IT-018、PF-005 |
| F-SETTING | V2 的 12 个默认设置 + 自定义覆盖值 | UT-052..UT-054 |
| F-STREAM | 正常/usage/reasoning/慢速/分片/断流/取消/429/401 剧本 | UT-021..UT-042、IT-019..IT-026 |
| F-XSS | `<script>`、`<img onerror>`、`<iframe>`、`<svg onload>`、`javascript:` 链接、远程图片 | UT-064、ST-017、ST-018 |

---

## 4. 单元测试用例（UT）

> 工具：后端 JUnit 5.12.2 + Mockito 5.17.0；前端 Vitest 5.1.2 + @vue/test-utils 2.6.0 + jsdom 31.0.1。所有 UT 不启动 Spring、不启动 Electron、不访问网络、不使用真实凭据。

### 4.1 ProviderService / ModelService

| ID | 被测对象 | 场景 | 输入 | 预期 | 优先级 |
|---|---|---|---|---|---|
| UT-001 | ProviderService | 列表脱敏 | 供应商含 `credential_ref` 与 `key_hint="****1234"` | DTO 仅含 `hasCredential=true`、`keyHint="****1234"`；无 `apiKey`/密文/完整 Key | P0 |
| UT-002 | ProviderService | 创建带 Key | `code=stub`、`apiKey=sk-test-1234`、合法 baseUrl | 调用 `CredentialService.write`；返回 `hasCredential=true`、`keyHint` 末 4 位；DB 行不含明文 | P0 |
| UT-003 | ProviderService | 创建不带 Key | `apiKey` 为空 | 创建成功、`hasCredential=false`、不调用 CredentialService | P1 |
| UT-004 | ProviderService | 更新覆盖 Key | 已有 Key，PUT 新 `apiKey` | `CredentialService.write` 被调用一次；旧值被覆盖；`keyHint` 更新 | P0 |
| UT-005 | ProviderService | 更新保留 Key | 已有 Key，PUT 不含/空 `apiKey` | 不写凭据；`hasCredential` 与 `keyHint` 保持不变 | P0 |
| UT-006 | ProviderService | 删除清理 | 存在供应商、模型、凭据 | 调用 `CredentialService.delete`；模型级联删除；返回删除结果 | P0 |
| UT-007 | ProviderService | 唯一键冲突 | 重复 `code` | 抛 `BusinessException(COMMON_CONFLICT)` 或映射为 409；不产生第二次写 | P1 |
| UT-008 | ProviderService | 不存在 | `id=999999` | `AI_PROVIDER_NOT_FOUND`（404），响应不含数据库细节 | P1 |
| UT-009 | ProviderService | 连通性测试委托 | mock adapter `testConnection` 返回 `{ok,latencyMs,models}` | 使用正确 provider 配置；返回原结果；不写 `ai_call_log` | P1 |
| UT-010 | ModelService | 创建唯一约束 | 同供应商重复 `model_key` | `COMMON_CONFLICT`；仅一条记录 | P1 |
| UT-011 | ModelService | 创建默认值 | 仅 `model_key`/`display_name` | `enabled=true`、`supports_stream=true`、`default_temperature=0.7`、`is_default=false` | P1 |
| UT-012 | ModelService | 设置默认模型 | 同供应商两个模型，设置 B 为默认 | B `is_default=true`，A 被重置为 false，单事务完成 | P0 |
| UT-013 | ModelService | 聚合列表 | 供应商/模型分别启用、禁用 | `enabledOnly=true` 仅返回启用供应商的启用模型；排序按供应商 `sort_order`、模型 `sort_order`、`id` | P1 |
| UT-014 | ModelService | 参数边界 | `temperature=-0.1`、`temperature=2.1`、`maxOutputTokens=0` | 均 `COMMON_VALIDATION_FAILED` 且 `details.fields` 指出字段 | P1 |

### 4.2 CredentialService（mock）

| ID | 被测对象 | 场景 | 输入 | 预期 | 优先级 |
|---|---|---|---|---|---|
| UT-015 | CredentialService | 写入成功 | providerCode=`openai`、secret=`sk-test-1234` | 调用 CredMan `credWrite`；target 为 `InterviewCopilot:ai-provider:openai`；用户名 `interview-copilot`；返回值不含明文 | P0 |
| UT-016 | CredentialService | 读取并掩码 | 已存在凭据 | 返回内存字符串供适配器使用；对外仅 `keyHint="****1234"`；不缓存到静态字段 | P0 |
| UT-017 | CredentialService | 更新/删除 | 更新新 Key；删除供应商 | 更新 target 覆盖；删除调用 `credDelete`；重复删除按 API 约定返回 404 或幂等，不产生孤儿 | P0 |
| UT-018 | CredentialService | CredMan 不可用降级 | mock `credWrite` 抛异常 | 降级 DPAPI 写 `%APPDATA%\...\secrets\<providerCode>.bin`；返回降级状态；不阻塞应用启动 | P0 |
| UT-019 | CredentialService | 双写失败 | CredMan 与 DPAPI 均失败 | `CONFIG_CREDENTIAL_WRITE_FAILED`（500）；异常 message 不含 Win32 原始报文/Key | P0 |
| UT-020 | CredentialService | 缓存 TTL | 读取后 4 分钟、6 分钟；更新后立即读 | 5 分钟内可复用缓存；超时或更新后失效并重新读取；缓存不写日志 | P1 |

### 4.3 AI 适配器：OpenAI 兼容协议

| ID | 被测对象 | 场景 | 输入 | 预期 | 优先级 |
|---|---|---|---|---|---|
| UT-021 | OpenAiCompatibleAdapter | 正常流 | stub 发送多条 `data: {"choices":[{"delta":{"content":"JVM"}}]}` | 依次产生 `TextDelta("JVM")` 等；顺序稳定；无重复 | P0 |
| UT-022 | OpenAiCompatibleAdapter | `[DONE]` 与 usage | 末尾 `usage` 帧 + `[DONE]` | 先产生 `Usage(prompt,completion,estimated=false)`，再 `Completed(stop)`；不把 `[DONE]` 当正文 | P0 |
| UT-023 | OpenAiCompatibleAdapter | reasoning 增量 | `delta.reasoning_content` | 产生 `ReasoningDelta`；与 `TextDelta` 可交错；不拼入正文 | P0 |
| UT-024 | OpenAiCompatibleAdapter | 不支持 include_usage | 上游忽略 `stream_options`，无 usage 帧 | 正常完成；usage 由 TokenEstimator 估算，`usage_estimated=1` | P1 |
| UT-025 | OpenAiCompatibleAdapter | 上游 401 | stub 返回 401 + 含 Key 的错误体 | 抛 `AiProviderException(AI_PROVIDER_AUTH_FAILED, retryable=false, 401)`；异常 message 不含上游原始报文/Key | P0 |
| UT-026 | OpenAiCompatibleAdapter | 429 限流 | 429 + `Retry-After: 7` | 产生 `AI_PROVIDER_RATE_LIMITED`；退避不超过 7 秒（上限 10 秒）；未产生 delta 时可重试 | P1 |
| UT-027 | OpenAiCompatibleAdapter | 首包超时 | stub 接受连接但不发响应 | 达到首包超时阈值后抛 `AI_PROVIDER_TIMEOUT`，`retryable=true`；取消底层请求 | P0 |
| UT-028 | OpenAiCompatibleAdapter | 流中断 | 已收到 1 个 delta 后断开 | 抛 `AI_STREAM_INTERRUPTED`，不自动重试；已产生 delta 由上层保留 | P0 |
| UT-029 | OpenAiCompatibleAdapter | 畸形响应 | `data: {bad json}`、缺少 `choices` | `AI_PROVIDER_BAD_RESPONSE`；不抛空指针；不泄漏原始报文 | P1 |
| UT-030 | OpenAiCompatibleAdapter | 重试策略 | 前两次连接失败、第三次成功；已产生 delta 后失败 | 未产生 delta 时最多重试 2 次（500 ms/1500 ms + 抖动）；已产生 delta 时不重试 | P0 |

### 4.4 AI 适配器：Anthropic / Gemini

| ID | 被测对象 | 场景 | 输入 | 预期 | 优先级 |
|---|---|---|---|---|---|
| UT-031 | AnthropicAdapter | 文本增量 | `message_start` + `content_block_delta(text_delta)` | 产生 `TextDelta`；忽略 `message_start` 的非文本元数据 | P0 |
| UT-032 | AnthropicAdapter | 推理与用量 | `thinking_delta` + `message_delta.usage.output_tokens` | `ReasoningDelta` 独立；产生 `Usage`；输入 token 取上游字段或估算 | P0 |
| UT-033 | AnthropicAdapter | 正常结束 | `message_stop` | `Completed(stop)`；HTTP 头含 `x-api-key` 与 `anthropic-version: 2023-06-01`，不含 Bearer | P0 |
| UT-034 | AnthropicAdapter | 错误事件 | `event: error` 或 HTTP 401/429/畸形 JSON | 映射为对应 `AI_PROVIDER_*`；无 delta 时可重试，有 delta 时不重试 | P1 |
| UT-035 | GeminiAdapter | SSE 解析 | `alt=sse` 流含 `candidates[0].content.parts[].text` | 依次产生 `TextDelta`；多 parts 顺序正确 | P0 |
| UT-036 | GeminiAdapter | 用量与结束 | `usageMetadata` + `finishReason=STOP` | `Usage` 数值正确；`Completed(stop)`；`MAX_TOKENS` 映射 `length` | P0 |
| UT-037 | GeminiAdapter | 异常响应 | 缺少 candidates、非 SSE JSON、404 模型不存在 | `AI_PROVIDER_BAD_RESPONSE` 或对应上游错误；提示可手工添加模型 | P1 |

### 4.5 AI 请求契约 / SSE 归一化

| ID | 被测对象 | 场景 | 输入 | 预期 | 优先级 |
|---|---|---|---|---|---|
| UT-038 | 三个 Adapter | 鉴权头与端点契约 | 各协议配置 | OpenAI/DeepSeek/自定义：`Authorization: Bearer` + `{baseUrl}/chat/completions`；Anthropic：`x-api-key`+`anthropic-version` + `/v1/messages`；Gemini：`x-goog-api-key` + `/models/{model}:streamGenerateContent?alt=sse` | P0 |
| UT-039 | 三个 Adapter | 请求体映射 | `temperature=0.7`、`maxOutputTokens=2048`、`stream=true` | 字段名按协议转换；OpenAI 带 `stream_options.include_usage=true`；不发送凭据到 URL | P0 |
| UT-040 | SSE 归一化 | 三协议统一事件 | 同一语义的三种上游响应 | 均归一化为 `TextDelta`/`ReasoningDelta`/`Usage`/`Completed`；事件顺序与 `finishReason` 一致 | P0 |
| UT-041 | SSE 归一化 | 结束原因映射 | `stop`、长度截断、取消、错误 | 分别映射 `Completed(stop)`、`Completed(length)`、取消、`AiProviderException`；不出现未登记 `finishReason` | P0 |
| UT-042 | 取消令牌 | 取消上游 | `CancellationToken` 在流中取消；重复取消 | 关闭底层流；停止产生 delta；上游请求被关闭；重复取消幂等 | P0 |

### 4.6 PromptAssembler / TokenEstimator

| ID | 被测对象 | 场景 | 输入 | 预期 | 优先级 |
|---|---|---|---|---|---|
| UT-043 | PromptAssembler | 系统提示优先级 | 会话 `systemPrompt`、模板、默认值三者均存在 | 会话覆盖 > 模板 > 默认；只装配一个 system 消息 | P0 |
| UT-044 | PromptAssembler | 上下文选择 | 25 条消息，其中 5 条非 `COMPLETED` | 只取最近 `chat.contextMessageLimit=20` 条 `COMPLETED`；排除失败/取消/流式中消息 | P0 |
| UT-045 | PromptAssembler | 字符预算截断 | 超长历史 + `context_window` 预算 | 按字符预算截断最旧消息，保留最新消息与当前问题；记录截断日志；不静默超限 | P1 |
| UT-046 | PromptAssembler | 模板变量 | 模板含 `{{question}}`、`{{context}}`、`{{scene}}` | 全部替换；未知变量保留原样并记录告警；不执行模板表达式 | P1 |
| UT-047 | TokenEstimator | 字符估算 | 空串、4 字符、5 字符、中文/emoji | 空串 0；ASCII 按 `ceil(字符数/4)`；多字节按 Unicode 字符计数；无负数 | P1 |
| UT-048 | TokenEstimator | 估算标记 | 上游返回 usage / 未返回 | 上游有 usage 时 `estimated=false` 且以供应商值为准；无 usage 时估算并 `usage_estimated=1` | P0 |

### 4.7 错误码 / SettingService / 前端纯逻辑

| ID | 被测对象 | 场景 | 输入 | 预期 | 优先级 |
|---|---|---|---|---|---|
| UT-049 | ErrorCode | HTTP 映射全覆盖 | §0.3 中全部 22 个错误码 | 每个错误码的 HTTP 状态与基线 §7.4 完全一致；`AI_CANCELLED=499` 仅内部使用 | P0 |
| UT-050 | GlobalExceptionHandler | 未知异常 | 未预期 `RuntimeException` | 500 `COMMON_INTERNAL_ERROR`；message 不含堆栈/内部路径；`traceId` 存在于响应与日志 | P0 |
| UT-051 | GlobalExceptionHandler | 业务异常 details | 校验失败、唯一键冲突、凭据缺失 | `details.fields`/`details.requestId` 等结构化字段保留；不把上游报文放入 message | P1 |
| UT-052 | SettingService | 部分更新 | 仅 `app.theme=dark` | 仅更新该键；其他键保持不变；返回全量设置 | P0 |
| UT-053 | SettingService | 默认值与类型 | 空表启动/读取 | 返回 V2 的 12 个默认设置；数值型键 `ui.floating.opacity=0.92` 等类型正确 | P1 |
| UT-054 | SettingService | 隐私开关 | `privacy.logPromptContent=false/true` | false 时日志不输出提示词/回答；true 时仍按脱敏规则处理；不得输出 Key | P0 |
| UT-055 | sse-parser.ts | 基本解析 | `event: delta\ndata: {...}\n\n`、CRLF | 解析出事件名与 JSON data；一个帧只产生一个事件 | P0 |
| UT-056 | sse-parser.ts | 分片与多行 | 一个事件跨多个 chunk；`data:` 多行 | 跨 chunk 正确拼接；多行 data 按规范合并；不产生半截 JSON | P0 |
| UT-057 | sse-parser.ts | 心跳/注释 | `: ping`、`: keep-alive` | 全部忽略，不更新 UI、不触发错误、不计入事件 | P1 |
| UT-058 | sse-parser.ts | 畸形事件 | `data: {bad}`、未知事件名、空 data | 返回可识别的 error/unknown 事件；不抛出未捕获异常；不崩溃 | P1 |
| UT-059 | sse-parser.ts | 未知事件容忍 | `event: future_event` | 跳过或记录但不崩溃；不误当 `delta` | P2 |
| UT-060 | useSseChat | 节流刷新 | 1 秒内 100 个 1 字 delta | 按 50 ms 或累计 24 字符批量 flush；不逐字符触发渲染；最终内容完整 | P0 |
| UT-061 | useSseChat | 取消/卸载 | AbortController 取消；组件卸载 | `abort()` 被调用；不发新请求；状态为 `CANCELLED`；保留已生成内容 | P0 |
| UT-062 | useSseChat | 流错误 | 已收到部分 delta 后 error | 保留部分内容；状态 `FAILED`；展示错误码/供应商/重试三要素；不显示原始上游报文 | P0 |
| UT-063 | useSseChat | 状态机 | start/delta/usage/done/error 顺序 | `PENDING→STREAMING→COMPLETED/FAILED/CANCELLED`；不重复 done；不把 usage 当正文 | P0 |
| UT-064 | Markdown 清洗 | XSS 样本 | `<script>`、`<img onerror>`、`<iframe>`、`<svg onload>`、`javascript:` 链接 | 无脚本执行；危险标签/属性被移除；仅安全文本/链接渲染 | P0 |
| UT-065 | Markdown 清洗 | 远程图片 | `![x](https://tracker.example/pixel)` | 不生成可发请求的 `<img src>`；转为链接/alt；无网络请求 | P0 |
| UT-066 | Markdown 渲染 | 代码块与链接 | 带语言标记的代码块、外链 | highlight.js 正确高亮；外链带安全属性且点击前确认；不自动打开 | P1 |
| UT-067 | 错误文案映射 | 全部错误码 | 22 个错误码 + 未知码 | 每个码有中文文案；未知码走通用兜底；不暴露英文堆栈 | P1 |
| UT-068 | 错误文案映射 | 上游错误三要素 | `AI_PROVIDER_AUTH_FAILED`、429、timeout | 文案含供应商、错误码、是否可重试；不以“未知错误”笼统覆盖 | P1 |
| UT-069 | 错误文案映射 | 兜底与空值 | `code=null`、`message=null`、空对象 | 使用通用中文提示；不崩溃；不显示 `undefined`/`null` | P2 |

---

## 5. 集成测试用例（IT）

### 5.1 集成测试约定

1. 统一使用组合注解 `@IcpIntegrationTest`，其定义为 `@SpringBootTest(webEnvironment=RANDOM_PORT)` + `@ActiveProfiles("test")` + `@DirtiesContext(classMode=AFTER_EACH_TEST_METHOD)`。
2. 每个用例通过 `IcpTestDataDirExtension` 生成独立 `%TEMP%\icp-test-IT-xxx-<uuid>`，注入 `ICP_DATA_DIR`/`ICP_LOG_DIR`；**每个测试用例独立 SQLite 文件**。
3. HTTP 客户端使用 `TestRestTemplate`（普通 JSON）与 `java.net.http.HttpClient`（SSE/取消/断流）；SSE 断言按 `event:`/`data:` 逐帧解析，保留原始序列用于失败诊断。
4. AI 上游使用 §3.3 的 `com.sun.net.httpserver.HttpServer` stub；禁止访问真实供应商。
5. 每个用例结束校验：无 `java.exe` 残留（由测试 JVM 管理）、stub 已停止、数据目录路径位于 `%TEMP%\icp-test-*`。

### 5.2 迁移、启动与安全基础

| ID | 场景 | 前置/输入 | 步骤 | 预期 | 优先级 |
|---|---|---|---|---|---|
| IT-001 | 上下文加载与健康检查 | 临时空数据目录、RANDOM_PORT | 启动 Spring；`GET /api/v1/health` | 启动成功；HTTP 200；`data.status=UP`、`db=UP`、`version=0.1.0`；DB 文件位于该用例临时目录 | P0 |
| IT-002 | 空库迁移至 V2 | 全新 SQLite 文件 | 启动；查询 `flyway_schema_history`、表、种子 | 迁移到 V2；7 张业务表存在；5 个内置供应商、3 个内置提示词、12 个默认设置存在；`success=true` | P0 |
| IT-003 | 重复启动幂等 | 复用 IT-002 同结构数据库（新用例独立文件） | 连续启动两次 | 第二次不重复执行迁移；`validate-on-migrate=true` 通过；数据不重复 | P0 |
| IT-004 | 校验和不一致拒绝启动 | 先迁移，再篡改 `flyway_schema_history` 校验和 | 再次启动 | 应用启动失败；错误 `DB_MIGRATION_FAILED`；不监听 HTTP 端口；日志含失败原因 | P0 |
| IT-005 | 迁移 SQL 失败拒绝启动 | 测试资源中放置故意失败的迁移脚本（独立 location） | 启动 | 应用拒绝启动；`DB_MIGRATION_FAILED`；无半迁移业务表被当作可用库 | P0 |
| IT-006 | 令牌过滤 | 无令牌、错误令牌、合法令牌 | 请求 `GET /api/v1/providers` | 前两者 401 `SECURITY_UNAUTHORIZED`；合法令牌 200；缺失与错误响应不区分；响应体不含令牌 | P0 |
| IT-007 | CORS（开发） | `Origin: http://localhost:5173` | 预检 + 实际请求 | 返回允许的 `Access-Control-Allow-Origin`；允许 `X-ICP-Token` 头；其余 Origin 被拒 | P0 |
| IT-008 | CORS（生产/伪造） | `Origin: null`、`Origin: http://evil.example`、伪造 localhost 但无令牌 | 预检 + 带/不带令牌请求 | `null` 在 file:// 场景按基线允许；evil 无允许头；Origin 不能替代令牌 | P0 |
| IT-009 | 供应商 CRUD 与掩码 | 已有 Key 的供应商 | 创建/列表/详情/更新 | 响应仅 `hasCredential`/`keyHint`；无完整 Key/密文；创建返回 ID；列表排序稳定 | P0 |
| IT-010 | 凭据更新/删除清理 | 已配置 Key、含模型 | PUT 新 Key；DELETE 供应商；查询 CredentialStore 与 DB | 新 Key 覆盖、`keyHint` 更新；删除后凭据 target 清理、供应商/模型删除、会话 `providerId` 置空 | P0 |
| IT-011 | 连通性测试（stub） | stub 返回 200 + 模型列表 | `POST /providers/{id}/test` | 200；`{ok:true,latencyMs>=0,models}`；不写对话内容；stub 收到正确鉴权头 | P1 |
| IT-012 | 连通性测试（上游 401） | stub 返回 401 | `POST /providers/{id}/test` | 错误码 `AI_PROVIDER_AUTH_FAILED`；HTTP 502；message 已脱敏 | P1 |

### 5.3 模型、会话与消息

| ID | 场景 | 前置/输入 | 步骤 | 预期 | 优先级 |
|---|---|---|---|---|---|
| IT-013 | 模型 CRUD 与唯一约束 | 供应商存在 | 新增/更新/列表/删除；重复 `(provider_id,model_key)` | 唯一冲突 409 `COMMON_CONFLICT`；更新字段生效；删除不影响其他模型 | P1 |
| IT-014 | 模型同步（stub） | stub `/models` 返回 3 个模型，其中 1 个已存在 | `POST /providers/{id}/models/sync` 两次 | 首次 `imported=3`；第二次 `updated=3` 或结果收敛；无重复行；返回 `items` | P1 |
| IT-015 | 模型同步不支持 | stub 返回 404/非 JSON | 调用同步 | `AI_PROVIDER_BAD_RESPONSE`；提示手工添加模型；不写脏数据 | P2 |
| IT-016 | 会话 CRUD 与分页 | 创建 100 条会话 | 创建/列表/详情/删除；`page=1&size=20`、`size=100`、`size=101` | 默认 `size=20`；`size=100` 合法；`size=101` 返回 400 `COMMON_VALIDATION_FAILED`；`items` 恒为数组 | P0 |
| IT-017 | 搜索/置顶/归档 | 标题含关键词、置顶/归档标记 | `keyword`、`pinned`、`archived` 过滤 | 关键词匹配标题；过滤组合正确；`total` 为过滤后总数；分页正确 | P1 |
| IT-018 | 消息列表与清空 | 会话含多条消息、`seq` 连续 | `GET .../messages`、`afterSeq`、`DELETE` | 按 `seq` 升序；`afterSeq` 只返回更大 `seq`；清空后 `deletedCount` 正确、`message_count=0` | P0 |

### 5.4 SSE 与核心问答（stub）

| ID | 场景 | 前置/输入 | 步骤 | 预期 | 优先级 |
|---|---|---|---|---|---|
| IT-019 | SSE 正常完整流 | stub 发送 `start` 语义 delta + done | `POST /chat/completions`，`stream=true` | HTTP 200、`Content-Type: text/event-stream;charset=UTF-8`、`Cache-Control: no-cache`、`X-Accel-Buffering: no`；事件 `start→delta*→usage?→done`；assistant 消息 `COMPLETED`；内容拼接正确 | P0 |
| IT-020 | usage 与调用日志 | stub 返回 usage | 完成一次问答 | 发送 `usage` 事件；`ai_call_log` 记录 prompt/completion/total/latency；`usage_estimated=0`；日志不含提示词/回答 | P0 |
| IT-021 | reasoning 事件 | stub 返回 reasoning 增量 | 完成问答 | 独立 `reasoning` 事件；正文只含 `delta`；消息 `reasoning_content` 正确落库 | P0 |
| IT-022 | 取消进行中的流 | stub 慢速持续输出 | 收到首个 delta 后 `POST /chat/requests/{requestId}/cancel` | 停止 delta；发 `done.finishReason=cancelled`；消息 `CANCELLED` 且保留已生成内容；再次取消返回 `cancelled=false`/不报错 | P0 |
| IT-023 | 上游 401 | stub 返回 401 + 带 Key 错误体 | 发起问答 | 流内 `error` 码 `AI_PROVIDER_AUTH_FAILED`；无 `done`；消息 `FAILED`；错误 message 不含上游原文/Key | P0 |
| IT-024 | 上游 429 | stub 返回 429 + `Retry-After` | 发起问答 | `AI_PROVIDER_RATE_LIMITED`；未产生 delta 时按策略重试，尊重上限；最终错误可重试 | P1 |
| IT-025 | 上游超时 | stub 接受连接不返回/首包超时 | 发起问答（缩短超时配置） | `AI_PROVIDER_TIMEOUT`；`error.retryable=true`；无长期悬挂线程/连接 | P0 |
| IT-026 | 上游断流 | stub 发送部分 delta 后断开 | 发起问答 | 已生成内容保留；流内 `error.code=AI_STREAM_INTERRUPTED`；消息 `FAILED`；不自动重试导致重复 | P0 |
| IT-027 | requestId 冲突 | 相同 `requestId` 提交两次 | 第二次提交 | HTTP 409 `COMMON_CONFLICT`；`details.requestId` 存在；不产生重复消息/调用日志 | P0 |
| IT-028 | 消息状态机 | 构造 PENDING/STREAMING/COMPLETED/FAILED/CANCELLED | 合法/非法状态转换 | 允许 `PENDING→STREAMING→COMPLETED/FAILED/CANCELLED`、`STREAMING→CANCELLED`；禁止反向/终态再转换；非法转换被拒绝并记录；不出现 `STREAMING` 永久卡死 | P0 |
| IT-029 | 优雅关闭 | 应用运行中 | `POST /api/v1/admin/shutdown`（带令牌） | 返回 `{ok:true}`；Spring 上下文关闭；Hikari/HttpClient/日志清理；端口释放 | P0 |
| IT-030 | 非流式请求 | `stream=false` | 发起问答 | 返回普通 JSON `{message:{...}}`；消息状态 `COMPLETED`；不使用 SSE；`sessionId` 为空时自动建会话并按问题前 30 字命名 | P1 |

> 说明：IT-004/IT-005 已覆盖“迁移失败启动拒绝”；`DB_MIGRATION_FAILED` 发生在启动阶段，不应通过 HTTP 返回，测试以进程退出码、日志和端口未监听断言。

---

## 6. E2E 测试用例（E2E）

### 6.1 E2E 约定

1. 工具：Playwright 1.65.1，通过 `_electron.launch({ executablePath, args })` 启动 Electron；不启动远程服务器替代应用。
2. 构建产物：E2E-001 使用 NSIS 安装包；其余用例使用与发布同样的 `out/` 构建产物，确保主进程代码路径一致。
3. **不依赖外网**：E2E 不访问真实 AI 供应商、不下载远程资源；需要消息/历史数据时使用测试夹具或本地 stub，AI 协议正确性由 §5 集成测试判定。
4. 数据隔离：每个用例传入独立 `ICP_DATA_DIR=%TEMP%\icp-test-E2E-xxx-<uuid>`；`ICP_ENV=test` 仅用于测试构建，不得改变生产安全策略。
5. 每个用例失败时保留 Playwright trace、截图、Electron 主进程 stdout/stderr 与 Java `server.log`（脱敏后）。

| ID | 场景 | 前置/输入 | 步骤 | 预期 | 优先级 |
|---|---|---|---|---|---|
| E2E-001 | 安装与首次启动 | 未安装环境；NSIS 安装包、SHA-256 | 安装到自定义目录；启动；检查快捷方式 | 安装成功；桌面/开始菜单快捷方式可见产品名；应用启动；无签名导致 SmartScreen 提示符合 ADR-011 文档说明 | P0 |
| E2E-002 | 主窗口渲染 | 首次启动完成 | 断言窗口尺寸、标题、路由、启动画面消失 | 主窗口 1280×820（最小 1024×680）；`/` 问答页渲染；标题/产品名可见；无空白页/JS 错误 | P0 |
| E2E-003 | Java 自动启动与健康 | 应用启动 | 读取 `icp:backend:get-endpoint`；观察健康轮询 | Java 子进程启动；端口为 18765 或回退端口；`/health` 返回 UP；渲染进程获得 `apiBase` 与令牌；状态从 STARTING→READY | P0 |
| E2E-004 | 单实例 | 已有一个实例 | 再次启动可执行文件 | 不创建第二个主窗口/Java 进程；已有窗口被聚焦；单实例锁生效 | P1 |
| E2E-005 | 窗口控制 | 主窗口 | 最小化、最大化、还原、关闭 | 操作作用于当前窗口；最大化状态查询正确；关闭后按退出流程退出（非静默残留） | P1 |
| E2E-006 | 窗口几何持久化 | 调整窗口位置/尺寸 | 退出后重启 | 恢复上次几何；不超出屏幕可用区域；窗口状态存 `window-state.json` | P2 |
| E2E-007 | 悬浮窗显示/隐藏/置顶/透明度 | 主窗口 READY | 切换悬浮窗；设置 always-on-top；设置 opacity 0.6/1.0/越界值 | 显示/隐藏正确；置顶生效；透明度范围 0.6–1.0，越界被拒绝；关闭仅隐藏不退出应用；无 `setContentProtection` | P0 |
| E2E-008 | 全局快捷键 | 默认快捷键已注册 | 按 `CommandOrControl+Shift+Space`、`CommandOrControl+Shift+Enter`；测试冲突场景 | 切换悬浮窗/快速发送生效；冲突时设置页可见提示；按键不触发系统其他应用异常 | P0 |
| E2E-009 | 复制答案 | 已有一条 AI 消息 | 点击复制按钮；模拟 `icp.clipboard.writeText` 失败后降级 `navigator.clipboard` | 文本进入系统剪贴板；有成功反馈；降级路径可用；不复制 HTML/令牌 | P1 |
| E2E-010 | 历史持久化 | 通过本地 stub 或夹具产生会话/消息 | 重启应用后打开 `/history` 与详情 | 会话、消息、状态、时间顺序保持；搜索/置顶/归档可用；无重复/丢失 | P0 |
| E2E-011 | 退出无残留 | 应用运行中 | 触发退出；检查进程、端口、快捷键 | `java.exe` 退出；应用进程退出；18765/回退端口无监听；快捷键注销；无后台残留；再次启动成功 | P0 |

> E2E 不判定真实第三方 AI 的回答质量、费用、模型能力；真实问答链路由 IT-019..IT-030 使用本地 stub 验证。“真实供应商抽测”只作为发布后人工可选验证，不属于 V0.1 准出门禁。

---

## 7. 安全测试用例（ST）

> 编号与 `SECURITY.md` §13 一一对应，期望结果以 `SECURITY.md` 为准。自动化层级中“手工”表示发布前必须人工执行并留证据；“代码审查”表示由安全评审人核对实现。

| ID | 类别 | 验证方法 | 期望结果 | 自动化层级 | 优先级 |
|---|---|---|---|---|---|
| ST-001 | 密钥存储 | 保存 Key 后打开 Windows 凭据管理器检索 target | 存在 `InterviewCopilot:ai-provider:<providerCode>`，用户名 `interview-copilot`，类型“通用凭据” | 手工（可选真实环境） | P0 |
| ST-002 | 密钥暴露面 | 请求 `GET /api/v1/providers` 与详情 | 仅 `hasCredential`/`keyHint`；无完整 Key、前缀或密文 | IT-009 | P0 |
| ST-003 | 密钥泄露面 | 检索 DB（含 WAL/SHM）与 `main.log`/`server.log` | 无 `sk-`、Key 原文、`Bearer `；`ai_provider` 仅 `credential_ref/key_hint` | IT + 脚本 | P0 |
| ST-004 | 密钥删除 | 删除供应商后查 CredMan target 与 DB 行 | target 删除；DB 行删除；无孤儿凭据 | IT-010 + 手工 | P0 |
| ST-005 | 密钥更新 | 填新 Key 保存后查 CredMan 与列表 | target 覆盖为新值；`keyHint` 更新；旧值不可读 | 手工/IT | P0 |
| ST-006 | 日志脱敏 | 构造含 `sk-abc123456789`、`Bearer xyz`、`x-api-key: v`、64 位 hex 的日志 | 均替换为 `***`；无明文；无 `X-ICP-Token` 值 | UT-054 + 日志捕获 | P0 |
| ST-007 | 本地鉴权 | 无令牌请求 providers/chat | 401 `SECURITY_UNAUTHORIZED`；错误体不含令牌信息 | IT-006 | P0 |
| ST-008 | 本地鉴权 | 错误/过期令牌；比较响应耗时 | 401；不区分缺失/错误；常量时间比较（代码评审 + 计时粗测） | IT + 代码审查 | P1 |
| ST-009 | 网络边界 | 从另一台机器访问 `http://<本机IP>:18765/api/v1/health` | 连接被拒/超时；`netstat` 仅 `127.0.0.1` 监听 | 手工 | P0 |
| ST-010 | CORS | 从 `http://evil.example` 发起跨域；非法 Origin 预检 | 无允许头；带令牌仍拒绝 | IT-007/IT-008 | P0 |
| ST-011 | CORS | 生产模式从 `file://` 页面请求 | `Origin: null` 允许且携带令牌成功；其他 Origin 被拒 | IT-008 + E2E | P0 |
| ST-012 | 端口回退 | 手动占用 18765 启动 | 绑定 18766；`apiBase` 指向 18766；功能正常 | E2E-003 + 手工 | P0 |
| ST-013 | 端口释放 | 退出后检查端口 | 端口无监听；无 `java.exe` 残留 | E2E-011 | P0 |
| ST-014 | 导航拦截 | `window.open`、点击外链 | 不创建新窗口；外链经确认后系统浏览器打开 | E2E | P0 |
| ST-015 | 导航拦截 | `location.href='https://evil.example'`、`target=_blank` | 导航被拦截，页面不跳转 | E2E | P0 |
| ST-016 | 外链协议 | `open-external` 传 `javascript:`、`file:///C:/`、`data:text/html` | 返回 `{ok:false}`；无系统调用；拒绝原因日志不含敏感 URL | UT + E2E | P0 |
| ST-017 | XSS | `<img onerror>`、`<script>`、`<iframe>`、`<svg onload>`、`javascript:` 链接走完整渲染管线 | 无脚本执行；危险标签/属性移除；仅安全内容渲染 | UT-064 + E2E | P0 |
| ST-018 | 远程图片 | AI 输出含 `![x](https://tracker.example/pixel)` | 不发出远程请求；显示链接/alt；Network 无请求 | UT-065 + E2E | P0 |
| ST-019 | preload 暴露面 | 检查 `Object.keys(window.icp)` 与 `window.require/process/module` | 与 §5 白名单完全一致；后三者为 `undefined` | E2E | P0 |
| ST-020 | webPreferences | 读取窗口配置；渲染进程尝试 `require('fs')` | `contextIsolation/sandbox/nodeIntegration/webviewTag/webSecurity` 符合基线；`require` 不存在 | 代码审查 + E2E | P0 |
| ST-021 | 渲染进程能力 | 尝试 `require('child_process')`、`process.exit()` | 不可用；应用不崩溃 | E2E | P1 |
| ST-022 | CSP | 生产构建检查响应头 | 与基线 §9.5 生产字符串完全一致；无远程来源；`script-src` 无 `unsafe-inline/eval` | E2E | P0 |
| ST-023 | IPC 校验 | `setOpacity({opacity:2})`、`opacity:'0.9'`、`openExternal(file:)`、超长 clipboard | 全部拒绝 `{ok:false}`；无副作用 | UT + E2E | P1 |
| ST-024 | 令牌不落盘 | 退出后检索数据目录、`window-state.json`、日志、localStorage | 无令牌明文；重启后旧令牌 401 | 手工/IT | P0 |
| ST-025 | CredMan 降级 | 模拟 CredMan 不可用 | 应用正常启动；保存禁用或确认走 DPAPI；设置页显示降级 | 手工 | P1 |
| ST-026 | DPAPI 用户级 | 另一 Windows 用户/账户解密 `.bin` | 解密失败；提示重填；不泄露明文 | 手工 | P0 |
| ST-027 | 调用日志隐私 | 多次问答后查 `ai_call_log` 全字段 | 无提示词/回答/请求头/Key；仅元数据与用量 | IT-020 + SQL 检查 | P0 |
| ST-028 | DB 无令牌 | 检索 DB（含 WAL/SHM）中令牌与 64 位 hex | 无命中 | IT + 脚本 | P0 |
| ST-029 | 安装包校验 | `Get-FileHash` 对比发布页 SHA-256；校验篡改包 | 一致才安装；不一致提示“不要安装”；未签名符合 ADR-011 | 手工/发布检查 | P1 |
| ST-030 | 红线扫描 | 全库检索基线 §0 产品红线 + §9 第 8 条关键词；检查窗口可见性 | 零命中；无 `setContentProtection`；托盘/快捷键可唤出悬浮窗 | 静态扫描 + 代码审查 | P0 |
| ST-031 | 提示词不落日志 | `privacy.logPromptContent=false` 下问答后检索日志 | 日志无提示词/回答文本；仅请求元数据 | IT + 日志检查 | P0 |
| ST-032 | 供应链一致性 | 干净环境 `npm ci` 后 `git status`；比对 lock | 无 lock 变更；无未登记脚本；`npm ls --depth=0` 无 extraneous | CI + 手工 | P1 |
| ST-033 | Origin 伪造 | curl 伪造 `Origin: http://localhost:5173` 但无令牌 | 401；Origin 不能替代令牌 | IT-006/IT-007 | P0 |
| ST-034 | 退出清理 | 触发退出，观察进程/端口/快捷键 | `java.exe` 退出；端口释放；快捷键注销；无残留 | E2E-011 | P0 |

---

## 8. 性能与稳定性测试（PF）

> 基准环境为 §3.1 参考环境；执行时必须记录 CPU/内存/磁盘/显示器配置。以下阈值为 V0.1 发布门槛，TASK-013 冒烟环境可校准一次并记录理由，但不得放宽 P0 安全/正确性相关项。

| ID | 场景 | 方法 | 通过标准 | 优先级 |
|---|---|---|---|---|
| PF-001 | 冷启动到主窗口 | 清空缓存/无 Java 进程，启动应用并计时 | P95 ≤10 s，最大 ≤15 s；启动画面可见，不加载远程内容 | P1 |
| PF-002 | Java 就绪时间 | 从 spawn 到 `/health` UP | P95 ≤8 s；健康轮询 250 ms；45 s 超时后进入失败提示 | P1 |
| PF-003 | SSE 首字延迟（本地 stub） | stub 立即返回首个 delta；记录从请求到首个 `delta` 的时间 | P95 ≤500 ms；不含真实供应商网络时延 | P1 |
| PF-004 | 心跳 | 上游静默 20 s | 每 15 s 收到 `: ping`；客户端 30 s 无字节可判定假死并 abort | P1 |
| PF-005 | 5000 字长回答渲染 | 渲染 5000 中文字符（含 Markdown/代码块） | 首屏 ≤1.5 s；完整渲染 ≤3 s；无长任务 >200 ms 连续阻塞；滚动可用 | P1 |
| PF-006 | 100 会话分页 | 100 条会话，`page=1&size=20`、`size=100` | 查询 P95 ≤200 ms / ≤500 ms；`total` 正确；无 N+1 查询 | P1 |
| PF-007 | 连续 20 次问答无泄漏 | 本地 stub 连续 20 轮完整问答；采样 Java 堆/线程、Electron 内存、文件句柄 | 无单调增长趋势；Java 堆增长 ≤50 MB；线程数回到基线±10%；无句柄泄漏；无临时文件堆积 | P0 |
| PF-008 | 取消后资源回收 | 20 次“发起→取消” | 每次 1 s 内停止上游；无连接/线程/`SseEmitter` 泄漏；消息均为 `CANCELLED` | P0 |
| PF-009 | 整体超时上限 | stub 持续慢速输出超过 300 s（用短配置模拟） | 达到整体上限后取消上游并发 `error`/`done`；不永久挂起；日志有耗时 | P1 |
| PF-010 | Java 崩溃恢复 | 任务管理器结束 `java.exe` | 主进程提示；按 2 s/5 s/10 s 最多重启 3 次；成功恢复 ≤30 s；仍失败提供“打开日志目录” | P1 |
| PF-011 | 数据库增长与 WAL | 1000 条消息、100 次会话写入 | DB 增长在预期范围；WAL 可 checkpoint；无 `SQLITE_BUSY` 持续错误；`busy_timeout=5000` 生效 | P1 |
| PF-012 | 长时/睡眠恢复 | 应用空闲 8 h、系统睡眠/唤醒 | 健康检查恢复；SSE 无悬挂；窗口/托盘可唤出；日志无异常风暴 | P2 |

---

## 9. 兼容性矩阵（COMP）

### 9.1 操作系统与硬件

| 组合 ID | 操作系统 | 架构 | 重点验证 | 结果记录 |
|---|---|---|---|---|
| COMP-001 | Windows 10 21H2 | x64 | 安装/启动/Java 托管/悬浮窗 | 待执行 |
| COMP-002 | Windows 10 22H2 | x64 | 安装/启动/历史持久化/退出 | 待执行 |
| COMP-003 | Windows 11 23H2 | x64 | 全量 E2E + 安全抽查 | 待执行 |
| COMP-004 | Windows 11 24H2+ | x64 | 全量 E2E + 安全抽查 | 待执行 |
| COMP-005 | Windows 11 专业版 10.0.26300 | x64 | 开发参考环境全量 | 待执行 |

> 说明：Windows 10 21H2/22H2 已进入或接近生命周期尾声，仍按基线要求列入兼容性验证；若实际设备不可得，使用受控虚拟机并记录虚拟化差异。

### 9.2 DPI、多显示器与窗口

| 组合 ID | 显示环境 | 验证方法 | 预期 | 优先级 |
|---|---|---|---|---|
| COMP-006 | 100% DPI 单显示器 | 主窗口/悬浮窗截图与点击命中 | 无模糊/截断；按钮可点击；坐标正确 | P1 |
| COMP-007 | 125% DPI 单显示器 | 同上；检查 1024×680 最小窗口 | 布局不溢出；文本可读；窗口尺寸符合物理/逻辑像素预期 | P1 |
| COMP-008 | 150% DPI 单显示器 | 同上；检查 Element Plus 弹窗/下拉 | 无遮挡；弹窗定位正确；悬浮窗不超出工作区 | P1 |
| COMP-009 | 双显示器（不同缩放） | 主窗口和悬浮窗跨屏移动、置顶、重启恢复 | 坐标不丢失；不落到屏幕外；置顶在当前屏生效 | P1 |
| COMP-010 | 4K 显示器 | 全路由页面、Markdown 代码块、历史列表 | 清晰可读；无布局错位；性能满足 PF-005 | P2 |

---

## 10. 执行与 CI

### 10.1 本地执行命令

| 目的 | 命令（仓库根目录） | 说明 |
|---|---|---|
| 后端单元 + 集成 | `apps\server\mvnw.cmd test`（或 `mvnw test`） | JUnit 5.12.2；Surefire 报告；集成测试使用 RANDOM_PORT 与临时目录 |
| 后端单测（指定类） | `apps\server\mvnw.cmd test -Dtest=OpenAiCompatibleAdapterTest` | 调试单类；不得替代全量门禁 |
| 前端单元 | `npm test` | Vitest 5.1.2；含 sse-parser、useSseChat、Markdown 清洗、错误文案 |
| 前端单测（watch） | `npm run test:desktop -- --watch` | 开发调试；不用于门禁 |
| E2E | `npm run test:e2e` | Playwright 1.65.1 `_electron`；需 Windows 交互式桌面 |
| 全量验证 | `npm run verify` | 汇总 lint、类型检查、单测、构建、冒烟；以根脚本实际定义为准 |
| 覆盖率 | `npm run test -- --coverage` / JaCoCo 随 `test` 生成 | 后端 `target/site/jacoco/`；前端 `coverage/` |
| 静态检查 | `npm run lint` | ESLint 9.39.5；不替代测试 |

> 命令中的路径与脚本名以 TASK-003/TASK-013 的 `package.json` 为准；若脚本名调整，必须同步 TASK-PLAN/DEVELOPMENT 与本文档。

### 10.2 CI 流水线

| 阶段 | 内容 | 失败处理 |
|---|---|---|
| S1 环境准备 | Windows Runner、JDK 21、Node 24.18.0、`npm ci`、Maven Wrapper | 阻断后续 |
| S2 静态检查 | `npm run lint`、类型检查、依赖锁一致性 | 阻断合并 |
| S3 后端单元 | `mvnw test`（UT 优先） | P0 失败阻断；flaky 记录 |
| S4 后端集成 | 真实 SQLite + stub；每个用例独立临时目录与 DB | 失败必须附 Surefire 日志与 DB 快照 |
| S5 覆盖率门禁 | JaCoCo XML 与 V8 coverage 汇总；G-01/G-02 判定 | 未达标阻断 |
| S6 构建 | `npm run build:server`、`npm run build`（Electron 产物） | 阻断 E2E |
| S7 E2E | 自托管 Windows 交互式 Runner；`npm run test:e2e`；不联网 | 失败保存 trace/截图/日志 |
| S8 安全与打包 | ST 自动化子集、`npm run verify`、安装包哈希 | P0 安全项失败阻断发布 |
| S9 报告归档 | Surefire、JaCoCo、Vitest coverage、Playwright HTML、测试报告 | 缺失视为未完成 |

> E2E 的 Chromium/Electron 需要桌面会话；GitHub 托管 Runner 的 Windows 服务会话可能无法稳定创建窗口。CI 应使用自托管 Windows Runner 或本机交互式执行，并记录会话类型。

### 10.3 报告与证据路径

| 报告 | 路径 | 内容 |
|---|---|---|
| Surefire | `apps/server/target/surefire-reports/` | 每个测试类的 XML/TXT；失败堆栈 |
| JaCoCo | `apps/server/target/site/jacoco/index.html`、`jacoco.xml` | 行/分支覆盖率、包/类明细 |
| Vitest coverage | `apps/desktop/coverage/index.html`、`coverage-final.json` | 前端行/分支/函数覆盖率 |
| Playwright HTML | `apps/desktop/playwright-report/`（以 TASK-042 配置为准） | 用例、截图、trace、视频 |
| Playwright 原始结果 | `apps/desktop/test-results/` | 失败附件；CI 归档 |
| 测试报告 | `docs/reports/TEST-REPORT-<version>.md`（由 TASK-059 执行并生成，作为唯一执行记录汇总；TEST-PLAN 只回填状态/已知问题） | 门禁、结果、缺陷、风险、结论 |
| 测试映射 | `docs/reports/TEST-MAPPING-0.1.0.md`（TASK-059 产出） | TASK-PLAN 任务归属编号 ↔ TEST-PLAN 全局编号全量映射；无悬空编号 |

> 执行结果归属：TASK-059 负责全量执行、缺陷登记与报告归档；TASK-040/TASK-042 只提交阶段门禁/基础设施结果。`docs/reports/TEST-REPORT-<version>.md` 是唯一执行记录汇总入口。

### 10.4 flaky 用例策略

1. 单元/集成测试：门禁执行不允许自动重试；失败即视为失败。
2. E2E：PR 门禁 `retries=0`；夜间回归可 `retries=2`，但**需要重试才通过**的用例必须登记 flaky，不得直接算通过。
3. flaky 率 = 出现非确定性结果的用例数 / 总用例数；目标 <2%。
4. 发现 flaky 后 2 个工作日内定位根因；无法修复的用例进入隔离清单（quarantine），最多挂起 3 个，且 P0 用例禁止隔离。
5. 隔离用例必须有负责人、缺陷 ID、复核日期；超过 2 周未修复则升级到 Lead。
6. 禁止通过放宽断言、删除等待、盲目 `sleep`、随机跳过来“消除” flaky；必须修复竞态或改为确定性测试。

### 10.5 准入与准出

**准入（Entry）**：

1. 被测代码可构建；数据库迁移脚本与种子数据可用。
2. stub、测试夹具、临时目录扩展、测试 Token 机制可用。
3. 测试环境满足 §3.1；E2E Runner 具备交互式桌面。
4. 测试数据不含真实凭据；自动化环境断网或仅访问本地 stub。
5. 已知失败/未实现项已在任务板标注，不以“测试通过”掩盖。

**准出（Exit）**：

1. G-01..G-10 全部满足，或豁免经 Lead 书面批准并附风险。
2. 无未关闭 P0/P1；P2 有明确计划。
3. 所有 P0 用例执行且通过；无 P0 用例 SKIP。
4. 测试报告含覆盖率、缺陷、性能、兼容性、安全结论与签署人。
5. 安装包哈希、版本号三处一致、CHANGELOG 与发布候选版本一致。

---

## 11. 手工验收清单（映射 PRD FR-001..FR-018）

> 执行方式：在发布候选安装包上按顺序逐项勾选；每项记录证据（截图/日志/命令输出）。未勾选项不得发布。

- [ ] **FR-001 Monorepo 工程与构建骨架**：`npm ci` 成功；根脚本可执行；目录与锁版符合基线 §3；`git status` 无意外改动。
- [ ] **FR-002 主窗口与单实例**：首次启动按“单实例→数据目录→端口→令牌→Java→健康→窗口”顺序；1280×820；重复启动聚焦已有实例；关闭执行退出流程。
- [ ] **FR-003 页面结构与路由**：`/`、`/history`、`/providers`、`/settings`、`/about`、`/floating` 均可通过 hash 路由到达；无空白页。
- [ ] **FR-004 本地 HTTP 服务**：仅监听 `127.0.0.1`；`/api/v1/health` 公开；其余 `/api/**` 需 `X-ICP-Token`；统一响应含 `traceId`；错误码符合 §7.4。
- [ ] **FR-005 SQLite 本地存储**：7 张表可用；重启数据不丢；WAL/SHM 行为符合预期；数据库位于 `data/interview-copilot.db`。
- [ ] **FR-006 Flyway 数据库迁移**：空库执行 V1/V2；第二次启动跳过；篡改校验和/坏脚本时拒绝启动并提示 `DB_MIGRATION_FAILED`。
- [ ] **FR-007 自动启动/托管 Java**：冷启动显示本地启动画面；健康检查 250 ms 轮询、45 s 超时；端口占用回退 18766–18774；退出无残留；崩溃可重启。
- [ ] **FR-008 AI Provider Adapter**：三种协议可接入本地 stub；流式归一化、重试、取消、超时符合 §8；错误不泄漏上游原始报文。
- [ ] **FR-009 多供应商/多模型配置**：5 个内置供应商可见；供应商/模型 CRUD、测试、同步、默认模型、启停均可用；Key 掩码正确。
- [ ] **FR-010 Windows 安全密钥管理**：Key 仅存 CredMan（失败 DPAPI）；API/DB/日志/渲染进程无明文；设置页显示降级状态；删除清理无孤儿。
- [ ] **FR-011 AI 问答**：空问题禁用发送；无可用供应商时引导配置；提问→会话→消息→错误映射闭环；自动标题生效。
- [ ] **FR-012 SSE 流式回答**：6 类事件正确；首字/增量渲染；取消/客户端断开后消息 `CANCELLED` 且保留内容；错误后保留部分内容。
- [ ] **FR-013 悬浮窗**：显示/隐藏、拖拽、置顶、透明度 0.6–1.0、关闭隐藏；无“幽灵模式”；不启用 `setContentProtection`。
- [ ] **FR-014 全局快捷键**：默认 `CommandOrControl+Shift+Space` 与 `CommandOrControl+Shift+Enter` 可用；可修改；冲突提示可见；快捷键可在设置查看。
- [ ] **FR-015 历史会话**：搜索、置顶、归档、删除、清空消息可用；重启后数据仍在；分页正确；删除会话级联消息。
- [ ] **FR-016 Markdown 渲染**：标题/列表/表格/代码块/高亮正确；XSS 样本不执行；远程图片不发起请求；外链确认后系统浏览器打开。
- [ ] **FR-017 复制答案**：优先 Electron clipboard，失败降级 `navigator.clipboard`；有成功反馈；复制内容为纯文本答案。
- [ ] **FR-018 Windows 安装包**：NSIS 非一键安装、可改目录、桌面/开始菜单快捷方式、产品名可见、未签名提示有文档、卸载默认保留数据。

---

## 12. 缺陷分级、SLA 与测试报告

### 12.1 缺陷严重度定义

| 级别 | 判定标准 | 典型示例 | 响应 SLA | 修复 SLA | 发布影响 |
|---|---|---|---|---|---|
| P0 | 阻断发布/数据丢失/安全红线/凭据泄露/应用不可启动 | 迁移失败仍启动；Key 出现在日志或 API；XSS 可窃取令牌；退出残留 `java.exe`；数据库损坏 | 4 小时 | 24 小时（或立即回滚/规避） | 必须阻断 |
| P1 | 核心功能不可用或主要路径错误 | SSE 不结束；取消后卡在 `STREAMING`；供应商 CRUD 失败；历史丢失；健康检查误判 | 8 小时 | 3 个工作日 | 阻断 |
| P2 | 次要功能异常/边界错误，有绕行方案 | 分页边界错误；快捷键冲突无提示；错误文案不准确；悬浮窗透明度边界 | 2 个工作日 | 10 个工作日 | 可带风险发布（需批准） |
| P3 | 体验/文案/样式/性能小问题 | 对齐偏差、错别字、动画卡顿、非关键日志噪音 | 5 个工作日 | 排入后续迭代 | 不阻断 |

**严重度与优先级区分**：严重度描述影响，优先级描述修复顺序；P0 必为最高优先级；P1 可因发布窗口调整顺序，但不得降级为 P2 规避门禁。

### 12.2 缺陷生命周期

1. New：测试执行发现，附环境、步骤、实际/预期、证据、复现率。
2. Triaged：QA + 开发确认严重度/优先级/负责人；争议由 Lead 裁决。
3. In Progress：修复分支关联缺陷 ID；不得夹带无关改动。
4. Fixed：开发自测 + 提交说明；进入待验证。
5. Verified：QA 在原始环境与至少一个兼容环境复验；回归相关 UT/IT/E2E。
6. Closed：验证通过；若复发则 Reopen 并升级严重度评估。

### 12.3 缺陷记录必填字段

`缺陷 ID`、`标题`、`严重度`、`优先级`、`发现阶段`、`环境`（OS/DPI/版本）、`前置条件`、`复现步骤`、`实际结果`、`预期结果`、`复现率`、`关联用例 ID`、`证据链接`、`负责人`、`修复版本`、`验证结果`。

### 12.4 测试报告模板

> 以下模板仅用于 TASK-059 生成 `docs/reports/TEST-REPORT-<version>.md`，不得作为本计划的执行记录；TEST-PLAN 只回填状态/已知问题。

```markdown
# Interview Copilot V0.1 测试报告

## 1. 基本信息
- 版本/构建号：
- 测试周期：
- 测试环境（OS/架构/DPI/JDK/Node/Electron）：
- 执行人/审批人：
- 关联计划：docs/TEST-PLAN.md v0.1.0

## 2. 执行摘要
- 用例总数 / 执行数 / 通过数 / 失败数 / 跳过数：
- P0 用例通过率：
- 覆盖率（后端行/分支；前端行/分支）：
- 缺陷统计（P0/P1/P2/P3，新增/关闭/遗留）：
- flaky 统计：

## 3. 分层结果
| 层级 | 计划数 | 执行数 | 通过 | 失败 | 跳过 | 通过率 |
|---|---|---|---|---|---|---|
| UT | | | | | | |
| IT | | | | | | |
| E2E | | | | | | |
| ST | | | | | | |
| PF/COMP | | | | | | |

## 4. 门禁判定
| 门禁 | 目标 | 实际 | 结论 | 证据 |
|---|---|---|---|---|
| G-01 | | | 通过/不通过 | |
| ... | | | | |

## 5. 缺陷与风险
- P0/P1 列表（ID/标题/状态/影响/计划）：
- 已知风险与豁免：
- 未覆盖项与原因：

## 6. 结论
- 是否建议发布：
- 条件/限制：
- 签署：QA / Lead / 产品
```

> 报告模板中的空白必须在执行时填写真实数据；**禁止将模板或计划文字当作执行结果**。

---

## 13. 追溯矩阵与覆盖缺口

### 13.1 用例数量与覆盖分布

| 类别 | 编号范围 | 计划数量 | 主要覆盖 |
|---|---|---|---|
| 单元 UT | UT-001..UT-069 | 69 | 服务、适配器、解析、状态机、前端纯逻辑 |
| 集成 IT | IT-001..IT-030 | 30 | Flyway、鉴权、CORS、CRUD、SSE、消息状态 |
| E2E | E2E-001..E2E-011 | 11 | 安装、窗口、Java 托管、悬浮窗、快捷键、持久化、退出 |
| 安全 ST | ST-001..ST-034 | 34 | 凭据、令牌、CSP、XSS、日志、外链、供应链、红线 |
| 性能 PF | PF-001..PF-012 | 12 | 启动、SSE、渲染、分页、泄漏、恢复 |
| 兼容 COMP | COMP-001..COMP-010 | 10 | OS、DPI、多显示器 |
| 手工 FR | FR-001..FR-018 | 18 | 发布前人工验收 |

> 上表不含流程类 E2E 编号段；`E2E-REG-*`、`E2E-ACCEPT-*`、`E2E-USER-*` 在 §13.4 单独登记，由 TASK-042 落地、TASK-059 收口。

### 13.2 模块 / 需求 / 用例追溯

| 模块或需求 | 关键 API | 重点用例 | 说明 |
|---|---|---|---|
| ProviderService / ModelService | `/providers`、`/models` | UT-001..UT-014、IT-009..IT-015 | FR-009 |
| CredentialService | 无独立 API，经供应商端点 | UT-015..UT-020、ST-001..ST-006、ST-025/026 | FR-010、安全基线 §9.1/§9.2 |
| OpenAiCompatibleAdapter | `/chat/completions` | UT-021..UT-030、UT-038/039、IT-019..IT-026 | FR-008/012 |
| AnthropicAdapter / GeminiAdapter | 对应协议端点 | UT-031..UT-037、UT-038/039 | FR-008 |
| SSE 输出 / 取消 | `/chat/completions`、`/chat/requests/{id}/cancel` | UT-040..UT-042、IT-019..IT-028 | FR-012 |
| PromptAssembler / TokenEstimator | `/chat/completions` 内部 | UT-043..UT-048 | AI-INTEGRATION §8 |
| ErrorCode / 异常处理 | 全部 API | UT-049..UT-051、UT-067..UT-069、IT-004/005/027 | FR-004 |
| SettingService | `/settings` | UT-052..UT-054、IT-002 | FR-003 |
| 前端 SSE 客户端 | `/chat/completions` | UT-055..UT-063、E2E-010 | fetch + ReadableStream（ADR-007） |
| Markdown/XSS | 渲染层 | UT-064..UT-066、ST-017/018 | FR-016 |
| 会话/消息/历史 | `/chat/sessions` | IT-016..IT-018、IT-028、E2E-010 | FR-015 |
| Java 进程 / 窗口 / 快捷键 | IPC 与主进程 | E2E-001..E2E-011、ST-012/013/034、PF-001/002/010 | FR-002/007/013/014/018 |

### 13.3 已知覆盖缺口与处理

| 缺口 | 原因 | 处理 |
|---|---|---|
| 真实第三方供应商问答 | 需真实 Key、付费、网络不确定 | 不进自动化门禁；发布后可人工抽测并记录环境/费用 |
| Windows 10 实体机 | 设备可能不可得 | 使用受控虚拟机并记录差异；COMP-001/002 至少执行一次 |
| 多显示器极端组合 | 设备/驱动差异 | 至少双屏不同缩放组合执行 COMP-009；其余记录未覆盖风险 |
| 代码签名/SmartScreen | ADR-011 不签名 | 只验证提示与哈希校验；不列为缺陷 |
| 安装包卸载数据保留 | 需要真实安装/卸载 | 手工 FR-018 覆盖；记录数据目录残留行为 |
| V0.2+ 功能 | 非 V0.1 范围 | 不测试；接口预留不构成验收依据 |
| TASK-PLAN 任务归属编号 ↔ TEST-PLAN 全局编号映射 | 两套编号并存，执行前尚无全量映射 | TASK-059 产出 `docs/reports/TEST-MAPPING-0.1.0.md`；TASK-060 前关闭，确保无悬空编号/未登记用例 |

### 13.4 流程类 E2E 用例登记（TASK-042 落地 / TASK-059 收口）

> 本节登记的 `E2E-REG-*`、`E2E-ACCEPT-*`、`E2E-USER-*` 是流程类编号段，与 §6 的全局顺序编号 `E2E-001..E2E-011` 并存：前者用于跨 Sprint 回归、V0.1 验收与用户旅程，不重复占用后者编号。TASK-042 在 E2E 基础设施中预留并落地编号段，TASK-059 收口时核验执行结果与两套编号映射。

| 编号段 | 语义 | 最小覆盖 | 落地/执行 | 收口 |
|---|---|---|---|---|
| `E2E-REG-001..E2E-REG-099` | 跨 Sprint 回归矩阵 | Sprint 0–3 关键链路（启动、问答、历史、悬浮窗、快捷键、设置、供应商）的组合回归 | TASK-042 落地编号段；TASK-056/TASK-059 扩充执行 | TASK-059 核对覆盖与稳定性 |
| `E2E-ACCEPT-001..E2E-ACCEPT-099` | V0.1 验收冒烟 | 基线 §11 冒烟清单：安装→启动→健康→迁移→配置 Key→提问→复制→历史→悬浮窗/快捷键→退出→卸载保留数据 | TASK-042 落地编号段；TASK-063 执行 | TASK-059 登记结果并核验门禁 |
| `E2E-USER-001..E2E-USER-099` | 用户旅程 | 问答主路径、历史回看、首次配置供应商、设置调整、悬浮窗辅助等用户视角链路 | TASK-042 落地编号段；TASK-062 对齐用户说明 | TASK-059 收口 |

规则：

1. 具体用例编号在编号段内顺序分配；完整清单与 TASK-PLAN 任务归属编号（如 `E2E-APP-001`）的映射由 TASK-059 产出 `docs/reports/TEST-MAPPING-0.1.0.md`，TASK-042 任务报告先登记已落地子集。
2. 流程类用例不替代 §6 的 `E2E-001..E2E-011`；内容重叠时执行记录同时标注全局顺序编号与流程类编号，不允许出现两套互相矛盾的预期。
3. TASK-059 收口前必须确认三组编号段均已在 TASK-042 的任务报告登记，且 `docs/reports/TEST-MAPPING-0.1.0.md` 无悬空编号；否则 TASK-059 不得关闭。
4. 这些编号段是跨文档可追溯的补充登记，不改变 §6 已冻结的 E2E-001..E2E-011 含义与数量。

---

## 14. 假设、依赖与变更控制

### 14.1 假设

1. 实现严格遵循基线 §3/§4/§5/§7/§8/§9；若接口或行为变化，先更新基线并登记 ADR，再更新本计划。
2. 端口、数据目录、环境变量、IPC 通道名、错误码、SSE 事件名与基线一致。
3. E2E 可在 Windows 交互式桌面执行；CI 提供自托管 Windows Runner。
4. 测试环境可预装依赖；自动化执行期间不依赖外网。
5. 测试人员可使用测试专用假 Key；真实凭据不得进入仓库/CI。

### 14.2 依赖

1. TASK-005/TASK-007 提供可启动的 Spring Boot 与 Flyway；TASK-008 提供令牌过滤器；TASK-009/TASK-011 提供 Electron 与 Java 托管；TASK-015..TASK-028 提供适配器与凭据；TASK-029..TASK-042 提供 UI 与测试基础设施；TASK-057..TASK-064 提供安装包、测试收口与发布验证。
2. stub 与临时目录扩展由测试代码提供，不进入生产依赖。
3. Playwright/Electron 的版本必须与基线锁版一致；升级需回归本文档全部 P0 用例。

### 14.3 变更控制

1. 基线变更 → 评估受影响用例（UT/IT/E2E/ST）→ 更新本计划版本与追溯矩阵 → 重新评审。
2. 新增/删除用例保持编号稳定；删除用例标注“作废”并给出替代 ID。
3. 覆盖率目标、SLA、门禁的调整必须由 Lead 审批并记录原因；不得在测试执行后为“凑通过”而下调门禁。

---

## 验收自检清单

- [ ] 已完整读取 `docs/_design-baseline.md`（以基线版本号 v0.1.0 与章节为准）并逐字对齐模块、API、错误码、SSE 事件、SSE 客户端方式、测试工具、覆盖率工具与任务编号。
- [ ] 文档头包含版本、日期、状态、测试对象、事实来源、关联文档、维护人与审批人。
- [ ] §1 包含测试目标、覆盖率门禁、必过用例、缺陷分级摘要与门禁判定规则。
- [ ] §2 说明测试金字塔比例（UT ≥60%、IT 25%–30%、E2E ≤10%）与理由，并覆盖单元/集成/E2E/手工验收层级。
- [ ] §2.3 覆盖 SSE 流式、凭据、Flyway、Java 进程管理、XSS 等风险驱动重点。
- [ ] §3 覆盖 Windows 11/10、DPI 100/125/150%、`%TEMP%\icp-test-*`、每测试独立 SQLite、JDK HttpServer stub（随机端口/脚本化/慢速/分片/断开）、Credential Manager 隔离与 manual 标注。
- [ ] §4 含 UT-001..UT-069，覆盖 ProviderService、ModelService、CredentialService、三种 Adapter、SSE 解析/归一化、PromptAssembler、TokenEstimator、ErrorCode、SettingService、sse-parser、useSseChat、Markdown 清洗、错误文案映射，每条含 ID/对象/场景/输入/预期/优先级。
- [ ] §5 含 IT-001..IT-030，覆盖空库迁移、幂等、401/200、CORS、供应商/模型/会话/消息、SSE 正常/usage/reasoning/取消/401/429/超时/断流、状态机、requestId 409、admin/shutdown、迁移失败拒启；标注 `@SpringBootTest(webEnvironment=RANDOM_PORT)` 与临时目录。
- [ ] §6 含 E2E-001..E2E-011，覆盖安装/启动、主窗口、Java 启动与健康、窗口控制、悬浮窗、快捷键、复制、历史持久化、退出无残留；说明不依赖外网且真实问答由集成测试 stub 覆盖。
- [ ] §7 含 ST-001..ST-034，与 `SECURITY.md` 编号对齐，覆盖令牌、CSP、XSS、日志脱敏、凭据不出现在 API/DB/日志、外链拦截。
- [ ] §8 含冷启动、Java 就绪、SSE 首字延迟、5000 字渲染、100 会话分页、20 次问答无泄漏、崩溃恢复等 PF 用例。
- [ ] §9 含 Win10 21H2/22H2、Win11 23H2/24H2+、x64、DPI 100/125/150%、多显示器兼容矩阵。
- [ ] §10 含 `mvnw test`、`npm test`、`npm run test:e2e`、`npm run verify`、报告路径、flaky 策略、准入准出。
- [ ] §11 按 FR-001..FR-018 逐条可勾选，映射 PRD 手工验收。
- [ ] §12 含 P0–P3 缺陷分级、修复 SLA、生命周期与测试报告模板。
- [ ] §13 用例编号自洽、可追溯（UT/IT/E2E/ST/PF/COMP），并列出覆盖缺口；§13.4 已登记 `E2E-REG-*`、`E2E-ACCEPT-*`、`E2E-USER-*` 流程类编号段及 TASK-059 收口要求。
- [ ] 执行记录/报告路径统一为 `docs/reports/TEST-REPORT-<version>.md`，TASK-059 负责全量执行与缺陷登记；TEST-PLAN 只回填状态/已知问题，TASK-059 另产出 `docs/reports/TEST-MAPPING-0.1.0.md`。
- [ ] 全文明确本文档为“计划”，未虚构任何已执行结果或“已通过”结论；仅写入 `docs/TEST-PLAN.md`，未创建/修改其他文件。

> **文档结束**。执行时请由 TASK-059 按 §12.4 模板生成 `docs/reports/TEST-REPORT-<version>.md` 记录真实结果；计划文本不得作为验收证据。

---

# 附：执行记录与已知问题（TASK-059 回填）

> 本节**仅**回填执行状态与已知问题，不改变本计划的测试策略、门禁与用例编号体系。
> 详细执行数据见 `docs/reports/TEST-REPORT-0.1.0.md`，逐条映射见 `docs/reports/TEST-MAPPING-0.1.0.md`。

## 1. 用例执行状态（截至 2026-12-03）

| 层级 | 计划 | 已实现 | 已执行 | 通过 | 未执行（人工） |
|---|---|---|---|---|---|
| 后端单元/集成 | — | 459 | 459 | **459** | — |
| 前端单元/组件 | — | 448 | 448 | **448** | — |
| E2E | — | 32 | 32 | **31 + 1 跳过** | — |
| 手工验收（`MANUAL-*`） | — | — | — | — | 见 §2 |

## 2. 尚未执行的用例类别（不得视为通过）

| 类别 | 说明 |
|---|---|
| 真人键鼠/快捷键实按 | 全局快捷键需在真实桌面按键，自动化用 `globalShortcut.isRegistered` 间接验证 |
| Windows 10 兼容性 | 本机仅 Windows 11，**未实测** |
| SmartScreen 实际拦截 | 本机未触发提示，路径未实测 |
| 真实 Anthropic / Gemini 供应商 | 无可用账号；仅 OPENAI_COMPATIBLE 做过真实验证 |
| 长时运行/内存浸泡 | 未执行 |
| 跨版本回滚 | 无历史安装包 |

## 3. 已知问题（P2/P3，不阻塞 V0.1 发布）

| 编号 | 级别 | 问题 | 处置 |
|---|---|---|---|
| R-124 | P2 | 凭据降级状态界面不可见 | 后续版本补后端端点 |
| R-129 | P2 | 日志目录无一键打开 | 需新增 IPC 通道并登记 ADR |
| R-143 | P2 | 六页三态未完全收敛 | 后续统一组件 |
| R-149/R-153 | P2 | 安装包 186 MB | 属 Electron+JRE 固有体积 |
| R-151 | P2 | Windows 10 未实测 | 最终报告披露 |
| R-152 | P2 | SmartScreen 未实测 | DEPLOYMENT 附录说明 |
| R-154 | P3 | 后端覆盖率较 TASK-040 微降 0.19/0.36 pt | 已说明（平台相关分支） |
| R-155 | P3 | `UT-HIST-004` 缺用例编号注释 | 后续补注释 |

## 4. flaky 处理记录

| 编号 | 现象 | 修复 | 复验 |
|---|---|---|---|
| D-90 / D-94 | 快捷键注册状态竞态 | 断言改为 `action=accelerator` + `expect.poll` | 连续 3 轮无 flaky |
| D-106 | 满载时设置加载超时导致主题丢失 | 重试上限 5 s → 30 s | 同上 |
| **D-117** | **修好 splash 资源后，E2E 夹具的 `firstWindow()` 拿到启动画面，页面销毁导致大量 "browser closed"** | 夹具改为等待**主窗口**（URL 不含 `splash.html`）并对窗口关闭重试 | 全量 3 轮通过 |