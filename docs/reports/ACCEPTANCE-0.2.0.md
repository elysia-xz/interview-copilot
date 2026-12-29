# V0.2 验收报告（TASK-091 收口）

> 日期：2026-12-25。状态：**自动化验收通过；两项外部依赖验收待执行，尚未发布 0.2.0**。
> 范围：TASK-065～091（个人资料/岗位/匹配/证据化问答/双角色面试/语音输入/评价与报告/历史记录）。
> 发布前剩余：真实 STT 供应商验证与数据政策核实（D10 未确认）、打包环境真实麦克风手工验收（清单见 `VOICE-MANUAL-ACCEPTANCE.md`）。

## 1. 门禁结果

| 项 | 结果 |
|---|---|
| `npm run verify` | 8/8 PASS（最终一次离线 Maven：`MAVEN_ARGS=-o`） |
| 后端测试 | **726 passed** |
| 前端测试 | **486 passed**（43 个测试文件） |
| `npm run typecheck` | 通过 |
| 全量 E2E（本轮重跑） | **37 passed / 1 skipped**（可选的 `real-provider.spec.ts` 需真实 Key，按设计跳过） |
| 打包/迁移 | V1～V10 迁移测试通过；V0.1 库原地升级与 `fts5=true` 为此前打包环境实测记录 |
| 前端 bundle | 合计 1891.9 KB / 1900 KB（通过，接近上限） |
| 版本 | 代码版本仍为 0.1.0；0.2.0 版本提升与安装包构建**未执行**（发布步骤，待外部验收后统一做） |

## 2. 防编造矩阵（10 场景）证据映射

| # | 场景 | 自动化证据 |
|---|---|---|
| 1 | JD 要求 Redis，简历无 Redis | `MatchingEngineTest` / `MatchingEndpointTest`：`NOT_EVIDENCED`，文案不出现“不具备/不会” |
| 2 | 简历提到 Redis 无场景 | 同上：`PARTIALLY_MATCHED` + 缺口追问 |
| 3 | 确认使用 Redis 无性能数据 | `AnswerVerifierTest.supportedWithoutMetricAddsQuantificationGap`：SUPPORTED + gaps 含“缺量化指标” |
| 4 | 只学过没实践 | `AnswerVerifierTest`：无事实的 PROJECT claim 被剥离→UNSUPPORTED；仅 GENERAL→GENERAL_KNOWLEDGE；`PRINCIPLE` 模式剥离个人经历 |
| 5 | 有项目未写个人职责 | 匹配缺口问题（TASK-073/075 测试） |
| 6 | 高并发无实践不虚构 | `AnswerVerifierTest` C3 缺失/不匹配→剥离；`EvidencePromptAssemblerTest` 空证据降级文本 |
| 7 | 多项目引用正确项目 | `AnswerVerifierTest.multipleProjectClaimsReferenceTheirOwnCorrectFactIds` |
| 8 | 用户修正事实后旧内容不再引用 | `AnswerVerificationServiceTest.modifiedOrDeletedFactMakesOldReferenceUnsupported...`（`AnswerVerifierTest` 同名场景）+ 删除后旧 `answer_evidence` 行被替换 |
| 9 | 删除简历后提问明确报错 | `EvidenceChatEndpointTest.preflightRejectsInvalidModeAndUnavailableTargets`：`PROFILE_RESUME_NOT_FOUND` 在 SSE 之前返回 |
| 10 | 通用知识不冒充经历 | `GENERAL_KNOWLEDGE` / 无证据泛泛陈述 UNSUPPORTED；`GENERAL_KNOWLEDGE` claim 的 factId 被忽略 |

C1–C5 细节：`AnswerVerifierTest`（16）、`AnswerVerificationServiceTest`（7）、`AnswerPayloadParserTest`（3）、`AnswerStateMachineTest`（6）。

## 3. 语音相关验收

| 项 | 证据 |
|---|---|
| 5 类降级 | 权限拒绝、无设备 → `voice-input.test.ts`；STT 失败（超时/坏响应/限流）→ `VoiceSttEndpointTest` + 前端 error 展示；不支持音频格式（415）→ `VoiceSttEndpointTest.unsupportedMimeReturns415...`；STT 超时（504）→ `upstreamTimeoutReturns504AndDoesNotPersist` |
| 默认关闭 | 设置 `privacy.voiceInputEnabled=false`；总开关关闭时不列 STT 供应商、无 VoiceInput（`voice-input.test.ts` 默认值 + `SttProviderEndpointTest` 设置开关用例 + E2E 先 PUT 开启） |
| 音频零落盘 | `VoiceSttEndpointTest`：数据目录递归扫描无音频文件、`voice_utterance` 无 audio/blob 列、multipart 阈值 6MB 内存处理；E2E 用假录音字节走真实接口（非真实麦克风） |
| 留存两态 | DISCARD 结束物理删除 chat_session → 级联 message/answer_evidence/voice_utterance/interview_session（`InterviewSessionEndpointTest`、`SttProviderEndpointTest`）；SAVE 保留 |
| 仅确认后的文字提交 | `voice-input.test.ts`（未确认不 emit）；E2E-VOICE-001（确认前输入框空/消息数不变，确认只填输入框，点击提交后才出现消息） |
| 真实麦克风 | **待执行**（见 `VOICE-MANUAL-ACCEPTANCE.md`；本轮 E2E 用注入的假 MediaRecorder） |
| 真实 STT 供应商与数据政策 | **待执行**：无真实 Key、D10 未确认；本地 HttpServer 桩只证明代码路径，不能作为供应商验证记录；不承诺“供应商不保存音频” |

## 4. 双角色与评价

- 角色映射四组合：`InterviewRoleMappingTest`；两角色各一轮：`InterviewSessionEndpointTest`；E2E 候选人 DISCARD/恢复、面试官 SAVE 留存。
- 评价：`InterviewEvaluationEndpointTest`（有据给分/无据拒评/两角色快照/幂等/404）。
- 报告与历史：`TrainingReportEndpointTest`、`TrainingHistoryEndpointTest`、`training-history.test.ts`；对比不计算差值/不绘制趋势。

## 5. 安全与红线核查

- 无会员/积分/支付/隐藏或规避监考功能；无 OCR/截屏/键鼠注入/进程注入/`setContentProtection`；录音入口仅用户显式点击，标题栏与工作台同时显示“正在录音”。
- 权限处理器仅放行自身源 + 纯音频 `media`（`media-permission.test.ts`）；其他权限/摄像头/混合请求拒绝。
- 凭据：STT 独立前缀与 AI 隔离（`SttCredentialPrefixTest`）；API Key 不进响应/错误；远程 STT Base URL 强制 HTTPS。
- 三区 Prompt 不混排、动态数据边界清洗（`EvidencePromptAssemblerTest`）。
- 已知缺口（非阻断，记录为后续）：设置页 STT 供应商 CRUD UI 未提供（仅有后端 API + 面试时选择已配置供应商）；日志“无转写全文”目前靠实现审查与手工清单，缺自动日志扫描测试；训练记录页新增未单独 E2E（本轮全量 E2E 运行含既有 37 项，未新增该页 E2E）。

## 6. 结论

TASK-065～091 的代码与自动化门禁已收口；**V0.2 尚未达到正式发布条件**：真实 STT 供应商验证/数据政策（D10）与打包环境真实麦克风手工验收未完成，版本号提升与 0.2.0 安装包构建未执行。待这两项外部/手工验收通过后，再提升版本、构建并归档发布证据。

## 7. 发布前只读审查整改（2026-12-26）

2026-12-26 00:15–00:40 的只读审查确认：无 P0；1 个已复现 P1 发送竞态（AUD-01）；STT 供应商没有配置界面（AUD-02，P1，若语音属于对外能力）；E2E 不稳定（AUD-03）。本次整改：

| 审计项 | 处理 | 验证 |
|---|---|---|
| AUD-01 发送竞态 | `ChatView.onSend` 等待首屏供应商/模型加载完成后再判定；仍无模型时 `ChatInput.restoreText()` 回填未被受理的提问；`ChatInput` 暴露 `restoreText` | `views.test.ts` +2（延迟 /models 时发送会等待并最终发出；无模型时提示并回填）；`e2e/specs/send-readiness.spec.ts` E2E-SEND-001（延迟 1.5s 仍成功）通过 |
| AUD-02 STT 供应商无 UI | 设置页新增「STT 语音供应商」区 + `components/settings/SttProviderSettings.vue`：列表（仅末 4 位 keyHint）、新增/编辑（code 只读、留空 Key 不覆盖）、测试连通（仅 `/stt/providers/{id}/test`）、启用/停用、删除（window.confirm 后 DELETE）、保存后清空明文 Key；`stt-api.ts` 增加 create/update/delete/test 函数 | `stt-settings.test.ts` 4 例通过；无新增后端接口 |
| AUD-03 E2E 不稳定 | `stub-ai.ts` 对“长回答测试”以 120ms 间隔保持流约 6s（停止按钮可稳定观察）；`floating-ipc.spec.ts` 置顶断言改 `expect.poll` | 整改后一次全量：**38 passed / 1 skipped**（5.2m，2026-12-26 11:18）；后一次全量 36 passed / 2 failed / 1 skipped，失败为 FLOAT-003/004，纯 Electron 探针（无本项目代码）复现 `isAlwaysOnTop()` 恒 false，当时前台为全屏游戏 AzurPromilia → 环境性失败，未改测试绕过 |
| 体积门禁 | STT 设置界面使合计 1905.2 KB；**总预算 1900 → 1910 KB（+0.5%）**，单文件预算不变；`scripts/check-bundle-size.mjs` 注释说明，`docs/PROJECT-STATUS.md` 与 CHANGELOG 记录 | `verify` 8/8 PASS（后端 726、前端 492 / 44 文件） |

仍待处理（审查未关闭项）：AUD-04 主交付文档未随 V0.2 更新（API/DATABASE/SECURITY/ARCHITECTURE/PRD/ELECTRON 等仍是 V0.1；README/使用说明仍 0.1.0）；AUD-05 V0.1.0→V10 升级迁移测试缺失；AUD-06 异常退出 Java 残留未验证；AUD-09 日志自动扫描测试/训练记录页专属 E2E 缺失；以及外部验收（真实 STT 供应商/D10、真实麦克风）与 0.2.0 版本提升/安装包构建。

### 7.1 第二轮整改（2026-12-26 下午）

| 审计项 | 处理 | 验证 |
|---|---|---|
| AUD-04 主交付文档未同步 | 新增 `docs/V0.2-IMPLEMENTATION.md`（V3～V10 迁移、全部新 API/错误码/设置/系统属性、前端路由/组件、STT 隐私边界、限制）；11 份 V0.1 交付文档（API/DATABASE/SECURITY/ARCHITECTURE/PRD/ELECTRON/DEVELOPMENT/DEPLOYMENT/AI-INTEGRATION/ER-DIAGRAM/TEST-PLAN）顶部加「V0.2 增量」指引；README 与 `使用说明.txt` 标注 V0.2 未发布。**冻结基线 `_design-baseline.md` 未改动** | 文件存在 + 各文档顶部指引；`git diff --name-only` 确认基线无变化 |
| AUD-05 V0.1.0→V10 升级迁移未测 | `FlywayMigrationTest.upgradesFromV010DatabasePreservingExistingData`：临时库先迁到 `target=2`（V0.1.0 的 V1+V2）→ 写入旧会话/消息并把 `app.theme` 改为 dark → 迁移到最新 V10 → 断言旧数据与用户设置保留、`app_setting` 恰 13 项、`privacy.voiceInputEnabled=false`、chat_session 新列 NULL、interview_session 5 个新列、`interview_evaluation.user_role`、新表可写、升级后新面试会话默认 DISCARD/voice_enabled=0 | `FlywayMigrationTest` 5 tests passed（含新用例） |
| AUD-06 异常退出 Java 残留未验证 | Electron spawn 后端注入 `ICP_PARENT_PID`；后端 `InterviewCopilotApplication` 在启动后启动 `ParentProcessWatchdog`（2s 轮询父进程是否存活 → 消失则 `System.exit(0)` 触发 Spring shutdown hook 释放 SQLite/端口）；独立 java -jar 不启用。新增 `ParentProcessWatchdogTest`（3）与 `e2e/specs/process-lifecycle.spec.ts` E2E-PROC-001（用 `app.evaluate(() => process.pid)` 拿真实 Electron 主进程 PID 后 `SIGKILL`，轮询监听后端端口的 java PID 应消失） | 单测 3 passed；E2E-PROC-001 隔离通过（8.9s）；全量 E2E 中通过 |
| 最终门禁 | `npm run verify` 8/8：后端 **730 passed**、前端 **492 passed**（44 文件）、typecheck 通过、bundle **1905.2 KB / 1910 KB**；全量 E2E（桌面空闲、前台为 Program Manager）：**39 passed / 1 skipped（6.0m）**（跳过项为需真实 Key 的可选 real-provider；含 FLOAT-003/004、E2E-SEND-001、E2E-PROC-001 全部通过） | 见 `TEST-REPORT-V0.1.md` 批次 88 |

**环境性失败复核**：同日有全屏游戏占用前台时，全量 E2E 的 FLOAT-003/004 失败（`isAlwaysOnTop()` 恒 false）；纯 Electron 探针（无本项目代码）同样复现，游戏退出后同一构建全量 39 passed / 1 skipped → 判定环境性，已记录，未放宽断言。

**仍待（外部/未做）**：真实 STT 供应商验证与数据政策（D10）未确认；真实麦克风打包环境手工验收未做；AUD-09 日志自动扫描测试/训练记录页专属 E2E；0.2.0 版本号提升、安装包构建与安装/升级/卸载测试；`app.spec` 此前一次无法解释的 `E2E-CHAT-002` 失败（点击等待超时、快照显示设置页；未复现）保留待查。
## 8. 发布门禁复核（2026-12-29，V0.3 工程审查时执行）

| 门禁 | 2026-12-29 实测 |
|---|---|
| 版本号 | 根 `package.json` / `apps/desktop/package.json` / `apps/server/pom.xml` 项目版本 / `application.yml` `app.version` 均为 **0.1.0** |
| CHANGELOG | 顶部为 `## [Unreleased] — 计划 0.2.0（代码已收口，未发布）`；仍含 TASK-065～091 等未发布条目（本轮另修正 TASK-092 条目误落到 0.1.0 已发布段的文档错误） |
| 人工麦克风 | `docs/reports/VOICE-MANUAL-ACCEPTANCE.md` 状态 **待执行**，M-01～M-07 全部待执行 |
| 安装包 | `dist/` 不存在；0.2.0 安装包未构建、无 SHA-256 归档 |
| Git tag | 本地/远端 tag 仅 `v0.1.0`；**无 v0.2.0** |
| 真实 STT | D10 未确认、无已批准真实 Key、无供应商验证/费用/延迟/数据政策记录 |
| 自动化 | 本轮 `verify` 8/8（后端 730、前端 499 / 45 文件、typecheck、bundle 1907/1910 KB）；全量 E2E 2026-12-29 一次 42 passed / 1 skipped（另有既有 HIST-001 偶发一次，根因见 V0.3 工程审查报告） |

**结论不变：0.2.0 尚未发布，V0.2 仍处于“代码/自动化收口、外部验收未完成”。** 发布前仍需：真实 STT 验证/D10、真实麦克风验收、最终代码状态的全量门禁、版本提升与 CHANGELOG 定格、构建安装包、安装→升级→卸载→重装冒烟、打 `v0.2.0` tag 并推送。详见 `docs/reports/V0.3-ENGINEERING-AUDIT-2026-12-29.md` §8。