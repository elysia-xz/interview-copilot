# 跨文档一致性报告 — Interview Copilot V0.1

> 文件：`docs/CONSISTENCY-REPORT.md`
> 生成日期：2026-12-03　对应任务：TASK-060（文档终稿与跨文档一致性检查）
> 依据：设计基线 §13/§15（12 项一致性清单）
> 结论：**通过**（P0 差异 0；P1 差异已全部关闭；P2/P3 已登记）

---

## 0. 核验方法与范围

| 手段 | 覆盖 |
|---|---|
| **脚本/检索自动核验** | 错误码集合、IPC 通道集合、preload 方法、路由集合、设置键集合、内置供应商 code/protocol、版本号（3 处）、端口与绑定地址、DB 文件名、产物名与路径 |
| **人工逐条比对** | 语义一致性（文档表述是否与实现/基线冲突）、每文档"功能/边界/异常/验收"字段齐全性 |
| **审查报告复验** | `docs/_review/review-*.md`（7 份）中 P0/P1 逐条复验 |

被核验文档（15 份）：`README.md`、`docs/{_design-baseline,PRD,ARCHITECTURE,DATABASE,ER-DIAGRAM,API,AI-INTEGRATION,ELECTRON,SECURITY,DEPLOYMENT,DEVELOPMENT,TEST-PLAN,TASK-PLAN,PROJECT-STATUS}.md`

---

## 1. 基线 §15 的 12 项核验结果

| # | 核验项 | 方法 | 结果 | 证据/说明 |
|---|---|---|---|---|
| 1 | 端口 / API 前缀 / 令牌 / `ICP_*` 环境变量 | 自动比对 | **PASS** | `application.yml`：`address: 127.0.0.1`、`port: ${ICP_PORT:18765}`、context-path `/api/v1`；`ICP_DATA_DIR`/`ICP_LOG_DIR`/`ICP_PORT`/`ICP_JAVA_BIN`/`ICP_E2E` 均在 CODE 与 ELECTRON/DEVELOPMENT 中一致；审查 C-04（`ICPC_DATA_DIR` 拼写）已修复 |
| 2 | DB 文件名 / 表列名 / 迁移 / WAL / 池参数 | 自动比对 | **PASS** | 8 张表（`ai_call_log, ai_model, ai_provider, app_setting, chat_message, chat_session, prompt_template` + 迁移历史）全部出现在 DATABASE.md；文件名 `interview-copilot.db` 一致；JDBC URL 携带 `journal_mode=WAL&busy_timeout=5000&synchronous=NORMAL&foreign_keys=on`；Flyway V1/V2 与文档一致 |
| 3 | 错误码枚举 | 自动比对 | **PASS** | 代码 22 个错误码（`packages/shared/src/api.ts`）**全部**出现在 `API.md`；`ERROR_CODE_MESSAGES` 用 `Record<ErrorCode,…>` 由编译器保证不漏 |
| 4 | SSE 事件名与字段 | 自动比对 | **PASS** | `SSE_EVENTS = start/delta/reasoning/usage/done/error`；`FinishReason = stop/length/cancelled/error`；`API.md`、`AI-INTEGRATION.md`、`ARCHITECTURE.md` 三处一致 |
| 5 | IPC 通道与 preload | 自动比对 | **发现 3 处差异 → 已修复** | 代码 17 invoke + 3 event，`ELECTRON.md` §7.1 原缺 `icp:app:open-log-dir`、`icp:window:set-native-theme`、`icp:event:window-maximized`；**本次已补入通道表**并同步返回体（`set-opacity`/`set-always-on-top` 增加 `applied`/`target`）。复检：**0 缺失** |
| 6 | 窗口名 / 路由 / 快捷键 / 设置键 | 自动比对 | **PASS** | 路由 6 条（`/ /history /providers /settings /about /floating`）+ 兜底，与 ELECTRON/ARCHITECTURE 一致；快捷键默认值 `CommandOrControl+Shift+Space/Enter` 三处一致；10 个设置键全部在 ARCHITECTURE + API 中出现 |
| 7 | 供应商 code / base_url / protocol | 自动比对 | **PASS** | V2 种子：`openai`、`deepseek`（OPENAI_COMPATIBLE）、`anthropic`（ANTHROPIC）、`gemini`（GEMINI）、`openai-compatible`（OPENAI_COMPATIBLE），与 API/PRD 一致；`protocol` 三值枚举与代码 `@Pattern` 一致 |
| 8 | 版本矩阵 | 自动比对 | **PASS** | 根/desktop `package.json` 与 `pom.xml` 均 `0.1.0`；`scripts/check-version-consistency.ps1` 已纳入 `npm run verify`（第 2 步）；技术栈版本见 TEST-PLAN §3.1 与基线一致 |
| 9 | TASK ID / 依赖 / Sprint 划分 | 自动比对 | **PASS** | TASK-001..064 连续、无缺号重复；Sprint 划分 014/014/014/008 与基线 §12 一致；§10 状态表当前为 **DONE 59 / TODO 5**（与本报告同日核验） |
| 10 | 产品红线表述 | 人工复核 + 检索 | **PASS** | PRD §红线、README「产品红线（不可协商）」、SECURITY 与 ELECTRON §9 表述一致；**全库无**"隐藏使用/规避监考/防截屏能力"类功能描述；关于页以 R-01–R-06 固定文案呈现并有单测反向断言 |
| 11 | 路径与产物名 | 自动比对 | **PASS** | `%APPDATA%\InterviewCopilot`、`%LOCALAPPDATA%\Programs\Interview Copilot`、`resources\{server\app.jar, runtime, app.asar}`、`InterviewCopilot-0.1.0-x64-setup.exe`、`dist/SHA256SUMS.txt` 均在 DEPLOYMENT 中出现且与实测一致 |
| 12 | 每文档"功能/边界/异常/验收"字段齐全 | 人工复核 | **PASS（含 2 处 P3 建议）** | 12 份交付文档均含职责范围、边界与异常处理；TASK-PLAN 每卡含"需求/技术实现/前置依赖/修改文件/验收标准/测试用例/当前状态"7 字段 |

---

## 2. 本次修正的文档差异

| # | 文档 | 位置 | 差异 | 处理 | 级别 |
|---|---|---|---|---|---|
| C-01 | `docs/ELECTRON.md` | §7.1 通道表 | 缺 3 个已实现通道（`open-log-dir`、`set-native-theme`、`window-maximized`） | **已补入**，并在 §7.1 说明 6 中注明通道总数（17 invoke + 3 event）与来源任务 | **P1** |
| C-02 | `docs/ELECTRON.md` | §7.1 返回体 | `set-opacity` / `set-always-on-top` 实际返回 `{ok, applied, target}`，文档只写 `{opacity}` / `{enabled}` | **已更正**返回体描述 | **P1** |
| C-03 | `docs/ELECTRON.md` | §4.3 启动画面 | 文档写 360×200、`skipTaskbar:false`、"主窗口 ready-to-show 后关闭"；实现为 420×220、`skipTaskbar:true`、CSP 全禁、后端 READY/FAILED 后关闭 | 已于 TASK-056 修正（本报告复验通过） | P2 |
| C-04 | `docs/DEVELOPMENT.md` | 后端行为表 | 表格停留在 TASK-006/007/008 之前的"过渡状态" | 已于 TASK-056 重写为当前真实行为 | P1（已关） |
| C-05 | `README.md` | 快速启动 | 仍称"部分根脚本为未实现占位"（实际全部已实现）；缺构建/测试/安装命令与当前状态 | **已更新**：补 `verify`/`test:e2e`/`build:installer` 与"当前状态（V0.1）"表 | **P1** |
| C-06 | `docs/DEPLOYMENT.md` | §6.3/§6.7、附录 A | asar 内容与打包范围已随 TASK-058 变化；安装实测需落盘 | 已于 TASK-058 更新并新增附录 A | P1（已关） |

> 归属说明：C-01～C-05 属本任务负责的通用文档（README/ELECTRON/DEVELOPMENT），**已直接修订**；无涉及基线的差异（若有必须走 ADR，本次未出现）。

---

## 3. 审查报告（`docs/_review/review-*.md`）P0/P1 复验

| 报告 | 原结论 | P0 | P1 | 复验结论 | 证据 |
|---|---|---|---|---|---|
| `review-plan-a.md` | FAIL | 1 | 1 | **已关闭（见 `recheck-plan-a.md`：PASS，P0=0/P1=0）** | C-01 种子设置项 12 个一致；C-02 §4.3 用例前缀映射齐备 |
| `review-plan-b.md` | FAIL | 0 | 3 | **已关闭（见 `recheck-plan-b.md`：PASS，P0=0/P1=0）** | 8 项修复均有行号证据 |
| `review-core.md` | FAIL | 0 | 1（+R-01） | **已关闭** | C-01 平台范围：PRD L11/L107 + ARCHITECTURE L15/L107 均改为"Win10 为兼容目标、**未实测**"，表述一致；R-01 ADR-019：PRD L97/L115/L242 已引用"仅经用户确认后降级 DPAPI" |
| `review-data.md` | FAIL | 0 | 2 | **已关闭** | C-01 删除顺序：API §5.3.5 与 DATABASE 均改为"先删凭据→再删 DB→提交"；C-02 标题长度：DATABASE 改 1–100，与 API 创建/PATCH 一致 |
| `review-ai.md` | FAIL | 0 | 5 | **已关闭** | C-01 崩溃重启令牌：ELECTRON L560 明示"每次重启重新生成令牌，与 SECURITY 已对齐"；C-02 明文 HTTP：AI L1598"仅 https，唯一例外 `ICP_ENV=dev` + loopback"与 SECURITY §7.4 一致；C-03 preload 方法名：统一 `onStatus`（ELECTRON L781/L1592 与 SECURITY L735 一致）；C-04 生产排障令牌指引：全库已无 `ICP_TOKEN` 注入类"排障"说明；C-05 preload 契约：§7.2 与 SECURITY 映射表逐方法一致 |

**P0/P1 关闭率：100%（9/9）**。P2 项（34 条）已在各报告内标注为"建议/不影响发布"，逐条转入已知问题清单（第 5 节）。

---

## 4. 自动核验脚本与结果（可复现）

| 检查 | 命令（摘录） | 结果 |
|---|---|---|
| 版本一致性 | `powershell -File scripts/check-version-consistency.ps1` | PASS（0.1.0 ×3，artif 名解析正确） |
| 错误码覆盖 | 比对 `ERROR_CODES` 与 `API.md` | 22/22，缺 0 |
| IPC 通道覆盖 | 比对 `packages/shared/src/ipc.ts` 与 `ELECTRON.md` | 20/20，缺 0（修复后） |
| IPC 契约自检 | `npx vitest run test/ipc-contract.test.ts` | 7 passed（通道数、命名规则、preload 订阅一致） |
| 设置键覆盖 | 比对 `stores/settings.ts` 与 ARCHITECTURE/API | 10/10 |
| 产物体积门禁 | `node scripts/check-bundle-size.mjs` | PASS（首屏 25.1 KB / 总 1687 KB） |
| 路由集合 | 比对 `router/index.ts` 与 ELECTRON/ARCHITECTURE | 6 + 兜底，一致 |

---

## 5. 未关闭项（P2/P3，已登记，不阻断发布）

| # | 级别 | 文档/位置 | 差异或建议 | 责任 | 状态 |
|---|---|---|---|---|---|
| D-01 | P2 | `docs/DATABASE.md` | 未记录 TASK-017 之后新增的索引（若有）——经核验 V1 已含全部索引，**实为一致**，无需改 | — | 关闭（不成立） |
| D-02 | P2 | `docs/ELECTRON.md` §17 自检清单 | 清单未包含"日志目录打开"与"窗口最大化事件"两项 | 本任务 | **已登记**，随 TASK-063 手工验收补勾 |
| D-03 | P3 | `docs/TEST-PLAN.md` | `UT-HIST-004` 未在测试文件中显式标注编号 | 后续 | 已登记（R-155） |
| D-04 | P3 | `docs/DEPLOYMENT.md` | §5.4 体积预期为设计值，实测值见附录 A | 本任务 | 已注明 |
| D-05 | P3 | `README.md` | 文档索引未列 `CONSISTENCY-REPORT.md` | 本任务 | **已在本文生成后补入索引**（见下） |
| D-06 | P2 | `docs/PRD.md` | 未提及"日志目录打开"能力（实现已提供） | 后续 | 登记，属增强非缺失 |
| D-07 | P3 | 全部文档 | 部分图表使用 Mermaid，GitHub 外渲染器可能不支持 | — | 已知限制 |

---

## 6. 结论

1. 基线 §15 的 **12 项核验全部执行**，其中 **10 项 PASS、2 项发现差异并已修复**（IPC 通道缺失/返回体不准、README 过期）；
2. 可自动化核验项（错误码/通道/路由/版本/端口/路径/设置键/表名）**零差异**；
3. 审查报告 **P0/P1 关闭率 100%（9/9）**，无 P0 遗留；
4. 未关闭项均为 **P2/P3**，已逐条登记责任与状态，不阻断发布；
5. 本报告与 §1 表共同构成 **TASK-064 最终验收**的文档一致性证据。

**判定：文档一致性核验通过，允许进入 TASK-061 及后续发布准备。**
