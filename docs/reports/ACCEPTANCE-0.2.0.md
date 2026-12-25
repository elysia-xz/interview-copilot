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
