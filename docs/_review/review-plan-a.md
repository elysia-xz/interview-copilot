# 计划组文档审查报告（TASK-PLAN / TEST-PLAN）

> 审查对象：`docs/TASK-PLAN.md`（3073 行）、`docs/TEST-PLAN.md`（807 行；UTF-8 无 BOM，行数用 `[System.IO.File]::ReadAllLines` 统计）
> 事实来源：`docs/_design-baseline.md`（559 行）
> 审查快照：2026-11-30 12:19；SHA-256：TASK-PLAN `5134…B22858`、TEST-PLAN `B03A…EE5868`、baseline `D33B…09B71`
> 并发说明：审查期间文档仍在并行写入（TASK-PLAN 于 12:11:48 重写 §4.3；baseline 于 12:18:27 更新）。本报告行号按上述快照定位，若文档再变更需按同法复核。
> 审查方式：先 grep 定位再精读关键章节（基线 §12/§13/§15、TASK-PLAN §2/§3/§4/§5–§10/§11.3/§12/§14、TEST-PLAN §0–§13）；脚本核验编号/字段/依赖/状态。**未修改任何被审文档**。

## 1. 结论

**FAIL**。TASK-PLAN 结构达标（64 任务、9 字段齐全、状态全 TODO、Sprint 划分与依赖全部合规），TEST-PLAN 内容与基线基本一致；但存在 **1 项 P0 基线冲突** 与 **1 项 P1 跨文档可追溯缺口**，另有 11 项 P2 事实/引用问题，需修订后复审。

## 2. 问题表

| ID | 等级 | 文件:行号 | 问题 | 依据 | 修复建议 |
|---|---|---|---|---|---|
| C-01 | **P0** | TASK-PLAN.md:692、1378、1805 | 三处写“13 个默认设置项/默认键”，把种子设置数量写错 | 基线 §6.2（_design-baseline.md:268）明确 12 项；DATABASE.md:966 断言 `app_setting` 12 行；TEST-PLAN.md:113、384 亦为“12 个”；基线写作要求“**禁止**：…与基线冲突”（_design-baseline.md:516） | 三处统一改为 12，并按基线键名（app.theme…tray.enabled）逐项核对；同步检查 TASK-007/025 验收标准可执行性 |
| C-02 | **P1** | TASK-PLAN.md:335、407-408、2566、2597；TEST-PLAN.md:71-76、727 | TASK-PLAN 任务卡使用 178 个“任务归属编号”（`UT-/IT-/E2E-<模块码>-<序号>`），TEST-PLAN 使用 186 个全局顺序编号（UT-001..069、IT-001..030、E2E-001..011、ST-001..034），两者交集为 0，文档内无任何映射表；TASK-060 验收要求“§4 用例编号与 TEST-PLAN.md 一致”、TASK-059 要求“映射完整（无悬空编号）”，当前无法自证 | TASK-PLAN §4.3 自述“执行以 TEST-PLAN 编号为准、映射由任务责任人在任务报告维护”；TEST-PLAN §0.7 编号规则与 §13.1 计划数量；Sprint 3/4 出口依赖的 `E2E-REG-*`、`E2E-ACCEPT-*`、`E2E-USER-*` 在 TEST-PLAN 无对应用例 | 在 TASK-PLAN 附录或 TASK-060 产物中落“任务卡编号 ↔ TEST-PLAN 编号”全量映射表；把 REG/ACCEPT/USER 等流程用例补入 TEST-PLAN，或在 TEST-PLAN §13.3 显式登记为 TASK-060 前必须关闭的缺口 |
| C-03 | P2 | TASK-PLAN.md:2554、2559；TEST-PLAN.md:26、190、588 | 执行/报告归属自相矛盾：TASK-059 计划“修改 TEST-PLAN 仅补充执行记录/已知问题”，而 TEST-PLAN 规定“计划与执行分离，执行结果只写入 TASK-040/TASK-064 报告，禁止混写”；报告路径亦不一致（TASK-PLAN `test-results/` vs TEST-PLAN `docs/reports/TEST-REPORT-<version>.md`） | TEST-PLAN §0.2/§2.4/§10.3；TASK-PLAN TASK-059 卡 | 统一执行记录归属与报告路径：建议报告落 `docs/reports/TEST-REPORT-<version>.md`、TEST-PLAN 只回填状态/编号；同步 TASK-040/059/064 分工 |
| C-04 | P2 | TASK-PLAN.md:848 | 环境变量拼写 `ICPC_DATA_DIR` | 基线 §4 环境变量为 `ICP_DATA_DIR`（_design-baseline.md:203） | 改为 `ICP_DATA_DIR` |
| C-05 | P2 | TASK-PLAN.md:678 | 笔误“为民宿（7 张表）建立实体” | 上下文为 7 张业务表（基线 §6.1） | 改为“为 7 张表建立实体…” |
| C-06 | P2 | TASK-PLAN.md:458、466 | `.gitignore` 忽略 `dist/`（:458），却新增 `dist/.gitkeep` 占位（:466），后者不可能被跟踪 | 基线 §3 标注 `dist/` 为构建产物（gitignore）（_design-baseline.md:158）；TASK-001 验收“目录树与基线 §3 一致” | 删除 `dist/.gitkeep`，或改为不跟踪 dist；如需保留目录用 `!dist/.gitkeep` 负向规则并说明 |
| C-07 | P2 | TASK-PLAN.md:2429 | `E2E-EMPTY-001` 的流程码 `EMPTY` 未在 §4.2 流程码表登记 | TASK-PLAN §4.2 流程码表（:385-403）无 `EMPTY`；§4.2 规则“新增模块/流程码必须先更新 §4.2 与 §13”（:338、:409） | 改挂已登记流程码（如 `E2E-UI-00x`），或在 §4.2 登记 `EMPTY` |
| C-08 | P2 | TEST-PLAN.md:789 | 自检称“已完整读取 `docs/_design-baseline.md`（555 行）”，实际 559 行 | 基线当前 559 行（12:18:27）；行数随文档更新已变 | 删除行数或改为“以基线版本号/章节为准”，避免用行数作事实 |
| C-09 | P2 | TEST-PLAN.md:491 | ST-030 写“全库检索基线 §12.2 关键词”，基线 §12 无 12.2 子节 | 基线 §12 为任务编号与 Sprint 计划基线（表格式，无子节）；产品红线在基线 §0，日志/内容安全在 §9 | 改为“基线 §0 产品红线关键词 + §9.8”，并核对 ST-030 与 SECURITY.md 对应条目 |
| C-10 | P2 | TEST-PLAN.md:586 | Playwright 报告“以 TASK-040 配置为准”任务号错误 | E2E 基础设施与报告由 TASK-042 交付（TASK-PLAN.md:1945-1964）；TASK-040 为覆盖率门禁 | 改为“以 TASK-042 配置为准” |
| C-11 | P2 | TEST-PLAN.md:20、26、190 | 执行/报告归属只写 TASK-040、TASK-064，遗漏测试收口任务 TASK-059 | TASK-PLAN TASK-059（:2544-2571）承担全量测试执行、覆盖率汇总、测试报告与缺陷登记 | 执行依据与执行记录归属补入 TASK-059 |
| C-12 | P2 | TEST-PLAN.md:196-209 | 环境/版本表只有 Electron/Boot/SQLite/Flyway/JDK/Node/npm，缺 TS 5.9.3、Tailwind 3.4.19、MyBatis 3.0.5、ESLint 9.39.5 等 | 基线 §15 第 8 项要求版本矩阵在 TEST-PLAN 一致（_design-baseline.md:555） | 补版本矩阵（可引用基线 §2 并逐项列出），或声明“版本以基线 §2 为准、测试工具版本见本表” |
| C-13 | P2 | TASK-PLAN.md:2576-2603 | TASK-060（文档终稿/一致性检查）未把 `docs/_review/` 下并行评审报告（含本报告）列为输入与复验项 | 本次审查产物为 review-*.md；TASK-060 输出 CONSISTENCY-REPORT.md，应消费这些结论 | 在 TASK-060“技术实现/验收标准”中加入：读取 docs/_review 报告，逐条复验 P0/P1 关闭并在 CONSISTENCY-REPORT 中引用 |

## 3. A–D 核对表

### A. TASK-PLAN（结构/范围/依赖/可执行性）

| 核对项 | 结论 | 说明 |
|---|---|---|
| TASK-001..064 连续、无缺号/重复/065+ | PASS | 64 个 `### TASK-0xx` 标题，脚本核验 001–064 全覆盖，全文 TASK 编号最大 064 |
| 每条 9 个固定字段 | PASS | 脚本逐卡检查，缺失 0；每卡验收条目 ≥5、测试用例 ≥1 |
| 当前状态全部 TODO | PASS | 64/64 TODO；§10.6 汇总 64 TODO / 0 其他（:2827-2831） |
| Sprint 严格 S0 001–014 / S1 015–028 / S2 029–042 / S3 043–056 / S4 057–064 | PASS | 章节标题与每卡“> Sprint n”标签逐一比对全部吻合 |
| 依赖指向前序存在任务、无环 | PASS | 全部前置依赖编号 < 自身且存在（001–064），严格递增故无环；Sprint 0 依赖与基线 §12 表一致 |
| Sprint 0 逐条可执行（路径/命令具体） | PASS | TASK-001–014 均给出具体文件路径、命令（npm/mvnw/jlink/electron-builder）、退出码与验证步骤；TASK-014 全链路可执行 |
| V0.1 18 项 FR 全部映射任务 | PASS | §2.1 表 FR-001..FR-018 共 18 行（:149-166），每项给出主责 Sprint 与 TASK 编号 |
| 备注 | 缺陷 | C-01（P0）、C-04~C-06（P2）为任务卡事实性错误，不改变结构结论 |

### B. TEST-PLAN（编号/覆盖/环境/计划属性）

| 核对项 | 结论 | 说明 |
|---|---|---|
| UT/IT/E2E/ST 编号连续 | PASS | UT 001–069（69）、IT 001–030（30）、E2E 001–011（11）、ST 001–034（34）、PF 001–012、COMP 001–010，均无缺号/重复 |
| 可追溯、与 TASK-PLAN 用例引用一致 | **FAIL（C-02）** | 本文件内可追溯（§13.2 模块→用例矩阵）；与 TASK-PLAN 的 178 个任务归属编号无映射，交集 0 |
| SSE 覆盖（正常/取消/上游 401/429/超时/断流） | PASS | UT-021..030、IT-019..026 逐场景覆盖，含 `AI_STREAM_INTERRUPTED`、`AI_PROVIDER_*` |
| 凭据 / Flyway / Java 进程管理 / XSS 覆盖 | PASS | 凭据 UT-015..020、ST-001..006；Flyway IT-002..005；Java 托管 E2E-003/011、IT-029、PF-010；XSS UT-064..066、ST-017/018 |
| 覆盖率目标 | PASS | G-01/G-02：行 ≥70%、分支 ≥60%，核心包 ≥85%，且与 TASK-040 “按 TEST-PLAN 设置”一致 |
| 明确“计划”、无虚构执行结果 | PASS | §0.2 状态声明、§2.4 计划与执行分离、§12.4 模板空白要求；未发现“已通过/已执行”式结论 |
| 测试环境与基线一致 | PASS | 临时目录 `%TEMP%\icp-test-*`（§3.2）、JDK HttpServer stub（§3.3）、每测试独立 SQLite（§3.2.4）均与基线 §2.2/§9 一致 |
| Win10 兼容性用例 | PASS | COMP-001（Win10 21H2）、COMP-002（22H2），§13.3 给出不可得时的虚拟化/标注处理 |
| 备注 | 缺陷 | C-08~C-12 为引用/归属/矩阵类 P2，不影响用例覆盖结论 |

### C. 两文档之间

| 核对项 | 结论 | 说明 |
|---|---|---|
| TASK 验收标准 ↔ TEST-PLAN 用例 | PARTIAL | 主题覆盖可对应（SSE/凭据/Flyway/托管/XSS/覆盖率均有），但两套编号无映射（C-02），且验收→用例无法脚本核对；C-03 报告归属冲突 |
| Sprint 出口标准 ↔ 测试门禁 | PARTIAL | S0（verify/smoke）、S1（三协议桩测+SSE 6 事件）、S2（单测+E2E）可对应 G-06/G-10；但 S3 出口“回归矩阵”对应 `E2E-REG-*`、S4 验收对应 `E2E-ACCEPT-*`，TEST-PLAN 无这些用例（仅 E2E-001..011）→ 并入 C-02 |
| TASK-060 与本次审查产物 | FAIL（C-13） | TASK-060 只按基线 §15 核验，未消费 `docs/_review/review-*.md`；本次审查的 P0/P1 结论应作为其输入并在 CONSISTENCY-REPORT 复验关闭 |

### D. 事实错误

| 检查 | 结论 | 说明 |
|---|---|---|
| 错误版本号 | PASS | TASK-PLAN/TEST-PLAN 的 Electron 45.5.0、Boot 3.5.16、Flyway 11.7.2、MyBatis 3.0.5、TS 5.9.3、Tailwind 3.4.19 等与基线一致（TEST-PLAN 矩阵缺项见 C-12） |
| 错误命令 | PASS | TASK-005 的 `mvnw.cmd -DskipTests package`、TASK-012 的 jlink/electron-builder、TEST-PLAN §10.1 命令与基线 §11 一致（`test:e2e` 属 TASK-042 新增，建议说明，见非阻塞 3） |
| 错误路径 | 部分 FAIL | `ICPC_DATA_DIR`（C-04）、`dist/.gitkeep`（C-06）；其余路径（`%APPDATA%\InterviewCopilot`、`data/interview-copilot.db`、`apps/server/target/...jar`）正确 |
| 把计划写成已完成 | PASS | 两文档头部与多处声明“全部 TODO/未开工/待验证”，未发现虚构完成或测试结果 |
| 引用不存在的文档/编号 | 部分 FAIL | `基线 §12.2`（C-09）、基线行数 555（C-08）、`TASK-040` 配置（C-10）、`E2E-EMPTY` 流程码未登记（C-07）；未发现引用不存在文档 |
| 默认设置数量 | FAIL（P0） | C-01：13 vs 基线/DB/TEST-PLAN 的 12 |

## 4. 非阻塞建议

1. **映射表前置**：把“任务归属编号 ↔ TEST-PLAN 编号”映射表提前到 TASK-059/060 之前落盘（可放 TASK-PLAN 附录），并让门禁脚本可解析；否则执行期由任务报告维护会持续漂移（C-02 的根治）。
2. **弱依赖显式化**：§3.2 图中 `T014 -.-> T042` 已在正文说明，但 TASK-042 卡“前置依赖”未标注该环境前提；建议在 TASK-042 卡加“环境前提：TASK-014（弱依赖）”。
3. **根脚本清单关系**：TASK-042 新增 `test:e2e`（第 12 个根脚本），而基线 §11 根脚本为 11 个、TASK-003 验收只校验 11 个；建议在 TASK-PLAN 说明“`test:e2e` 为 TASK-042 追加的测试脚本，不改变基线 11 个根脚本集合”。
4. **TASK-060/064 闭环**：TASK-060 的 CONSISTENCY-REPORT 应逐条引用 `docs/_review/review-core/ai/data/plan-a` 的 P0/P1 与关闭证据；TASK-064 发布检查单把“审查报告 P0/P1 关闭率 100%”列为归档项。
5. **TEST-PLAN 版本矩阵**：按基线 §15 第 8 项补全 TS/Tailwind/MyBatis/ESLint 版本，便于 TASK-060 自动比对。
6. **文件交付**：`docs/TASK-PLAN.md` §14 G 项写“单文件交付、未创建/修改其他仓库文件”，而本次审查将产生 `docs/_review/review-plan-a.md`；该自检项应理解为“交付时”，建议加时间限定词避免歧义（非缺陷）。

## 5. 审查范围与限制

- 已读：基线 §12/§13/§15（及 §0/§1/§2/§3/§4/§5/§6/§7/§8/§9/§11 关键段）；TASK-PLAN 头部/§1–§4/§5 全部 14 卡/§6–§9 入口与关键卡（007/011/019/027/040/042/059/060/063/064）/§10/§11.3/§12/§13/§14；TEST-PLAN 全文（807 行）。
- 未逐行通读 TASK-PLAN 其余任务卡正文（按“先 grep 后精读”要求），但 64 卡的 9 字段/状态/编号/依赖/验收条目/测试用例已脚本全量核验。
- 行号均按文中快照实际定位；未使用推测行号。
- 复查入口：`docs/_review/review-plan-a.md` 本文件；建议在 TASK-060 完成前按本表逐条复验 C-01~C-13。
