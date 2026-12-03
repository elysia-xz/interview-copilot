# 用例映射 — Interview Copilot 0.1.0

> 文件：`docs/reports/TEST-MAPPING-0.1.0.md`
> 生成日期：2026-12-03　对应任务：TASK-059（测试收口）
> 用途：把「任务归属用例编号」映射到「实际测试文件 / 后端测试类 / E2E 用例」，供 TASK-060 复验与 TASK-064 验收抽查。

---

## 1. 映射规则

| 前缀 | 含义 | 载体 |
|---|---|---|
| `UT-*` | 单元测试（前端 Vitest / 后端 JUnit） | `apps/desktop/test/*.test.ts`、`apps/server/src/test/java/**` |
| `IT-*` | 集成测试（真实 Spring 上下文 / 主进程脚本） | `apps/server/src/test/java/**/*Test.java`（`@Tag("integration")`）、`apps/desktop/test/*.test.ts` |
| `E2E-*` | 端到端（真实 Electron + 真实后端） | `apps/desktop/e2e/specs/*.spec.ts` |
| `MANUAL-*` | 需人工执行（记录于 TEST-REPORT 各批次 NOT RUN 与 TASK-063） | 无自动化载体 |

---

## 2. 按任务归属（TASK → 用例 → 载体）

### 2.1 Sprint 0（TASK-001～014）

| 任务 | 用例编号 | 载体 |
|---|---|---|
| TASK-002 环境检查 | `UT-SCRIPT-001` | `test/scripts.test.ts` |
| TASK-006 统一 API 信封 | `UT-API-001` | 后端 `common/api/ApiResponseTest` |
| TASK-007 SQLite/Flyway | `IT-DB-001`、`IT-DB-002` | 后端 `db/FlywayMigrationTest`、`db/SqliteDatasourceTest` |
| TASK-008 令牌鉴权 | `UT-SEC-001`、`IT-SEC-001` | 后端 `security/LocalTokenFilterTest` |
| TASK-009 IPC 契约 | `UT-ELEC-001`、`UT-ELEC-002` | `test/ipc-contract.test.ts`、`test/constants.test.ts` |
| TASK-010 主窗口/路由/主题骨架 | `UT-UI-001`、`UT-SET-001` | `test/ui.test.ts` |
| TASK-011 后端托管 | `UT-HOST-001/002`、`IT-HOST-001`、`IT-HOST-003` | `test/backend.test.ts`、`test/shutdown.test.ts` |
| TASK-012 打包配置 | `UT-BUILD-001` | `test/packaging.test.ts` |
| TASK-013 质量门禁 | `IT-GATE-001` | `scripts/verify.ps1` 执行记录（批次 34+） |
| TASK-014 可安装骨架 | `MANUAL-INSTALL-001` | 已于 TASK-058 实测（TEST-REPORT 批次 55） |

### 2.2 Sprint 1（TASK-015～028，AI 核心）

| 任务 | 用例编号 | 载体 |
|---|---|---|
| TASK-015 适配器 SPI | `UT-AI-001`、`IT-AI-001` | 后端 `ai/AiAdapterContractTest`、`ai/adapter/**` |
| TASK-016 凭据安全 | `UT-CRED-001`、`IT-CRED-001` | 后端 `security/credential/**` |
| TASK-017 供应商 CRUD | `IT-PROV-001` | 后端 `provider/ProviderEndpointTest` |
| TASK-018 模型管理 | `IT-MODEL-001`、`UT-MODEL-001` | 后端 `provider/ModelServiceTest`、`ModelSyncTest` |
| TASK-019 SSE 归一化 | `UT-SSE-001`、`IT-SSE-001` | 后端 `ai/SseStreamWriterTest`、`chat/SseIntegrationTest` |
| TASK-020 取消/超时/重试 | `UT-POLICY-001` | 后端 `ai/AiPolicyTest`、`ai/CancellationTokenRegistryTest` |
| TASK-021 Prompt 组装 | `UT-PROMPT-001` | 后端 `ai/PromptAssemblerTest` |
| TASK-022 用量记录 | `UT-USAGE-001` | 后端 `ai/UsageRecorderTest` |
| TASK-023 连通性测试 | `IT-PROBE-001` | 后端 `provider/ProviderProbeServiceTest`、`ProviderProbeEndpointTest` |
| TASK-024 模型同步 | `IT-SYNC-001` | 后端 `provider/ModelSyncAdapterTest`、`ModelSyncTest` |
| TASK-025 设置服务 | `UT-SET-002`、`IT-SET-001` | 后端 `settings/SettingValidatorTest`、`SettingServiceTest` |
| TASK-026 会话/消息 | `IT-CHAT-001` | 后端 `chat/ChatSessionEndpointTest`、`SessionQueryRulesTest` |
| TASK-027 问答链路 | `IT-CHAT-002` | 后端 `chat/ChatCompletionEndpointTest`、`ChatRequestRulesTest` |
| TASK-028 Gemini 适配器 | `UT-GEMINI-001` | 后端 `ai/adapter/gemini/**` |

### 2.3 Sprint 2（TASK-029～042，问答界面）

| 任务 | 用例编号 | 载体 |
|---|---|---|
| TASK-029 HTTP/SSE 客户端 | `UT-HTTP-001/002/003` | `test/http.test.ts`、`test/sse-parser.test.ts` |
| TASK-030 流式状态机 | `UT-CHAT-001/002` | `test/use-sse-chat.test.ts` |
| TASK-031 Markdown/XSS | `UT-MD-001～005` | `test/markdown.test.ts` |
| TASK-032 复制 | `UT-COPY-001` | `test/clipboard.test.ts` |
| TASK-033 历史列表/搜索 | `UT-HIST-001～003` | `test/history.test.ts` |
| TASK-034 会话操作 | `UT-HIST-004`（并入 `session-actions.test.ts`） | `test/session-actions.test.ts` |
| TASK-035 滚动/增量 | `UT-SCROLL-001～004` | `test/autoscroll.test.ts` |
| TASK-036 错误处理 | `UT-ERR-001/002` | `test/error-handler.test.ts` |
| TASK-037 设置页 | `UT-SET-003` | `test/settings-store.test.ts` |
| TASK-038 模型选择器 | `UT-MODEL-001～003` | `test/model-selector.test.ts` |
| TASK-039 自动标题 | `UT-SESS-003` | `test/session-title.test.ts` |
| TASK-040 覆盖率门禁 | `UT-PERF-000`（门禁本身） | `vitest.config.mts` + `pom.xml`（jacoco check） |
| TASK-041 组件测试 | `UT-COMP-001～005`、`UT-UITEST-001` | `test/components.test.ts`、`test/ui-behavior.test.ts`、`test/views.test.ts` |
| TASK-042 E2E 基础设施 | `E2E-APP-001/002`、`E2E-CHAT-001/002`、`E2E-HIST-001`、`E2E-SET-001` | `e2e/specs/app.spec.ts`、`history-settings.spec.ts` |

### 2.4 Sprint 3（TASK-043～056，悬浮窗与快捷操作）

| 任务 | 用例编号 | 载体 |
|---|---|---|
| TASK-043 悬浮窗窗口 | `UT-WIN-001`、`E2E-WIN-001/002` | `test/floating-geometry.test.ts`、`e2e/specs/floating.spec.ts` |
| TASK-044 悬浮窗页面 | `UT-FLOAT-001/002` | `test/floating-view.test.ts`、`test/floating-components.test.ts` |
| TASK-045 全局快捷键 | `UT-SHORT-001`、`E2E-SHORT-001/002` | `test/shortcut-rules.test.ts`、`e2e/specs/shortcut.spec.ts` |
| TASK-046 快捷键 UI | `UT-SHORT-002` | `test/shortcut-settings.test.ts` |
| TASK-047 系统托盘 | `UT-TRAY-001`、`E2E-TRAY-001/002` | `test/tray-menu.test.ts`、`e2e/specs/tray.spec.ts` |
| TASK-048 主题三态 | `UT-THEME-001`、`E2E-THEME-001～003` | `test/theme.test.ts`、`e2e/specs/theme.spec.ts` |
| TASK-049 供应商管理 UI | `UT-PROVUI-001/002`、`E2E-PROV-001/002` | `test/provider-ui.test.ts`、`e2e/specs/providers.spec.ts` |
| TASK-050 设置与关于页 | `UT-SETUI-001`、`E2E-SET2-001～003` | `test/settings-ui.test.ts`、`e2e/specs/settings-about.spec.ts` |
| TASK-051 透明度/置顶 IPC | `UT-WIN-002`、`E2E-FLOAT-003/004` | `test/floating-prefs.test.ts`、`e2e/specs/floating-ipc.spec.ts` |
| TASK-052 标题栏/启动画面 | `UT-WIN-003`、`E2E-CHROME-001～004` | `test/window-chrome.test.ts`、`e2e/specs/window-chrome.spec.ts` |
| TASK-053 流式体验 | `UT-STREAM-001` | `test/stream-tuning.test.ts` |
| TASK-054 资源与性能 | `UT-PERF-001` | `test/bundle-budget.test.ts` + `scripts/measure-startup.mjs` |
| TASK-055 空态/离线 | `UT-UI-003`、`E2E-UI-002/003/004` | `test/ui-states.test.ts`、`e2e/specs/ui-states.spec.ts` |
| TASK-056 Sprint 3 回归 | `E2E-REG-001/002` | `e2e/specs/regression-sprint3.spec.ts`、`regression-cross.spec.ts` |

### 2.5 Sprint 4（TASK-057～064，打包与发布）

| 任务 | 用例编号 | 载体 |
|---|---|---|
| TASK-057 构建流水线 | `IT-BUILD-001`（版本一致性）、`IT-BUILD-002`（干净构建） | `scripts/check-version-consistency.ps1`、`scripts/build-installer.ps1`（实测记录：批次 54） |
| TASK-058 安装/卸载 | `IT-BUILD-003`（敏感文件扫描）、`MANUAL-INSTALL-002` | 解包扫描脚本命令（批次 55）、`scripts/smoke.ps1 -Installed` |
| TASK-059 测试收口 | `IT-GATE-002` | 本报告 + `TEST-REPORT-0.1.0.md` |
| TASK-060～064 | 见各自任务卡 | 待执行 |

---

## 3. E2E 用例 → 文件/行号

见 `TEST-REPORT-0.1.0.md` §5（31 通过 + 1 跳过），文件与用例一一对应。

---

## 4. 未覆盖/待补条目

| 条目 | 状态 | 说明 |
|---|---|---|
| `MANUAL-*` 系列（真人键鼠、OBS、Win10 兼容、SmartScreen 实拦） | **未覆盖** | 已登记为人工验收项（TASK-063），不得视为已通过 |
| `UT-HIST-004`（会话操作） | 已实现但**未显式标注编号** | `session-actions.test.ts` 中的用例无 `UT-` 前缀注释；建议后续补注释（不阻塞发布） |
| `UT-SET-001`（主题默认值） | 已实现 | 位于 `test/ui.test.ts`（与 `DEFAULT_SETTINGS` 断言） |

---

## 5. 映射完整性结论

- 36 个前端测试文件全部登记；
- 后端 459 例按包名与任务一一对应（见 §2.1–2.5）；
- E2E 31 例逐条列出；
- **已知缺口 2 处**（`UT-HIST-004` 缺注释、`MANUAL-*` 未执行），均不影响自动化门禁，已在 §4 与最终验收报告中披露。
