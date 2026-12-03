# Interview Copilot V0.1 最终验收报告

> 版本：**0.1.0**　发布日期：2026-12-03
> 交付物：`InterviewCopilot-0.1.0-x64-setup.exe`（186.3 MB）
> SHA-256：`f4efb2614e5a3da54d07c8f5c2e5d8e769fe98f9ce465d7d68fec994604f2fb0`
> 对应任务：TASK-064（发布检查单、交付归档与已知问题清单）
> 交付状态判定：**可交付（V0.1 发布就绪）**，限定条件见 §10。

---

## 1. 交付结论

| 维度 | 结论 |
|---|---|
| 任务完成度 | **64 / 64 全部 DONE**（Sprint 0–4） |
| 自动化测试 | 后端 459 / 前端 448 / E2E 31（+1 可选真实供应商）全部通过 |
| 质量门禁 | `npm run verify` **8/8 PASS**；`smoke -Installed` 16 PASS / 0 FAIL |
| 端到端验收 | 基线 §11 冒烟清单 **15/15 PASS**，红线核验通过 |
| 缺陷 | **P0 = 0，P1 = 0**（全部关闭）；P2/P3 已登记（见 §8） |
| 文档一致性 | 基线 §15 的 12 项核验完成；审查报告 P0/P1 关闭率 **100%（9/9）** |
| 安装/卸载/重装 | 实测通过，卸载保留用户数据（DB 哈希不变） |
| 发布结论 | **可发布**（限定：仅 Windows 11 实测、安装包未签名、真实供应商仅验证 OPENAI_COMPATIBLE） |

---

## 2. 产品实际具备的功能

### 2.1 桌面与窗口
- 主窗口（自绘标题栏、三窗口按钮、双击最大化、最大化状态事件同步）
- 本地启动画面（CSP 默认拒绝远程资源），后端就绪后自动关闭
- 悬浮窗：无边框、可拖拽、可缩放（380×260–900×720，默认 520×420）、默认置顶、关闭即隐藏、几何持久化
- 系统托盘：显示主窗口 / 显示悬浮窗 / 退出；可关闭
- 全局快捷键：`Ctrl+Shift+Space`、`Ctrl+Shift+Enter`，可在设置页录制修改、冲突回滚、恢复默认
- 主题三态（跟随系统 / 浅色 / 深色），即时生效、重启保持、系统切换自动跟随
- 单实例运行；二次启动聚焦已有窗口
- 后端状态条与全局离线横幅，支持重试与打开日志目录

### 2.2 AI 能力
- 统一 Provider 适配层：`OPENAI_COMPATIBLE`、`ANTHROPIC`、`GEMINI`
- 供应商管理：CRUD、连通性测试、模型同步、模型 CRUD、默认模型
- 内置 5 个供应商种子（OpenAI / DeepSeek / Anthropic / Gemini / 自定义兼容端点）
- 流式问答（SSE 六类事件）、取消生成、超时策略、重试（≤2 次退避 + 抖动）
- 多轮上下文（可配置条数）、提示词模板（3 个）、会话与消息持久化

### 2.3 界面
- 问答页：流式渲染（24 字符 / 50 ms 批量、Markdown 80 ms 节流）、停止、推理折叠
- Markdown：代码高亮（10 语言）、代码块复制、XSS 三层防护
- 历史页：列表、搜索（300 ms 防抖）、置顶/归档/改名/删除/清空、增量加载、自动滚动
- 一键复制回答（剪贴板 API + 主进程降级）
- 设置页 8 个分区（主题/语言/对话/托盘与隐私/悬浮窗/快捷键/关于/数据目录）
- 关于页：版本与运行时、数据与日志路径、R-01–R-06 红线摘要

---

## 3. 系统架构

```
┌──────────────────────── Electron 主进程（Node 22 / Electron 45） ────────────────────────┐
│  main/index.ts                                                                           │
│   ├─ windows/{main-window, floating-window, splash-window, tray}.ts                       │
│   ├─ backend/{backend-client, java-process}.ts   ← 端口探测/令牌/健康检查/优雅退出          │
│   ├─ security/{navigation, csp}.ts               ← 导航白名单 / CSP 注入                    │
│   ├─ shortcut-manager.ts                          ← globalShortcut 注册/冲突回滚/注销       │
│   ├─ ipc/{app, backend, window, shortcut, clipboard}.ts                                   │
│   └─ preload/index.ts → contextBridge 暴露 window.icp（唯一桥）                            │
└───────────────┬──────────────────────────────────────────────────────────────────────────┘
                │ HTTP + SSE（X-ICP-Token，仅 127.0.0.1）
┌───────────────▼──────────── 渲染进程（Vue 3 + Element Plus）──────────────────────────────┐
│  views/{Chat, History, Providers, Settings, About, Floating}                              │
│  composables/{useSseChat, useMarkdown, useAutoScroll, useErrorHandler, useTheme*}          │
│  services/{http, sse-parser, clipboard, provider-api, session-title, shortcut-recorder}    │
│  stores/{session, settings, provider, ui}                                                 │
└───────────────┬──────────────────────────────────────────────────────────────────────────┘
                │ HTTP + SSE
┌───────────────▼──────────── Java 21 / Spring Boot 3.5.16 后端 ────────────────────────────┐
│  Controller → Service → Mapper → SQLite(WAL)                                              │
│  ai/{AiStreamService, AiAdapterFactory, PromptAssembler, SseStreamWriter, UsageRecorder}   │
│  ai/adapter/{openai, anthropic, gemini}  ← 三协议适配（JDK HttpClient，无 WebFlux）         │
│  provider/ · model/ · chat/ · prompt/ · settings/ · security/ · health/ · admin/          │
│  Flyway V1（8 表）+ V2（种子：5 供应商 / 12 设置 / 3 提示词）                                │
└──────────────────────────────────────────────────────────────────────────────────────────┘
```

**关键设计决策**
| 决策 | 理由 |
|---|---|
| 后端作为受管子进程（非内嵌 Node） | Java 侧适配器/流式/事务更成熟；Electron 只负责生命周期 |
| SSE 用 `fetch + ReadableStream` 而非 `EventSource` | 需要自定义请求头（令牌）与 `AbortController`（ADR-007） |
| 凭据存 CredMan / DPAPI，DB 只存引用 | 明文零落库（ADR-019） |
| 单端口动态探测 18765–18774 + 每次启动轮换令牌 | 避免端口冲突与长期有效令牌 |
| 前端不引入虚拟列表 | 实测长回答（1.7k 字符）流畅；超 10k 预留分段优化点 |

---

## 4. 技术栈与版本

| 层 | 技术 | 版本 |
|---|---|---|
| 桌面壳 | Electron | 45.5.0 |
| 前端框架 | Vue | 3.5.46 |
| UI 组件 | Element Plus | 2.14.9 |
| 状态/路由 | Pinia / Vue Router | 4.1.0 / 5.5.3 |
| 构建 | Vite | 8.4.0 |
| 样式 | Tailwind CSS | 3.4.19（`preflight:false`） |
| 前端测试 | Vitest / Playwright | 5.1.2 / 1.65.1 |
| 后端 | Spring Boot | 3.5.16（Java 21） |
| 持久层 | MyBatis / SQLite JDBC / Flyway | 3.0.5 / 内置 / 内置 |
| 凭据 | JNA → Windows CredMan；DPAPI 文件降级 | 5.19.1 |
| 覆盖率 | JaCoCo / v8 | 0.8.16 / vitest v8 |
| 打包 | electron-builder（NSIS x64）+ jlink JRE | 26.18.0 |

代码规模：前端 134 文件 / 约 17k 行（含测试）；后端主代码 111 文件 / 8551 行、测试 55 文件 / 7467 行；shared 5 文件 / 560 行。

---

## 5. AI Provider 支持情况

| 协议 | 适配器 | 验证级别 | 说明 |
|---|---|---|---|
| `OPENAI_COMPATIBLE` | `OpenAiCompatibleAdapter` | **真实账号已验证**（2026-12-03） | 探测 287 ms、同步 2 模型、真实流式回答 1704 字符 |
| `ANTHROPIC` | `AnthropicAdapter` | 本地桩验证 | 无可用账号，**未做真实验证** |
| `GEMINI` | `GeminiAdapter` | 本地桩验证 | 无可用账号，**未做真实验证** |

统一能力：流式、用量统计、错误码归一化（22 个错误码）、超时/重试/取消、代理与自定义请求头。

---

## 6. 安装与使用

**安装**（未签名，属预期）
1. 运行 `InterviewCopilot-0.1.0-x64-setup.exe`；
2. SmartScreen 提示时「更多信息 → 仍要运行」；
3. 按用户安装（无需管理员），可自定义目录；
4. 校验：`Get-FileHash .\InterviewCopilot-0.1.0-x64-setup.exe -Algorithm SHA256` 与 `SHA256SUMS.txt` 比对。

**首次配置**：供应商 → 填 Base URL + API Key → 测试连通性 → 同步模型 → 设为默认 → 回问答提问。

**数据位置**：`%APPDATA%\InterviewCopilot`（`data\interview-copilot.db`、`logs\`、`window-state.json`）；卸载默认保留。

完整说明见安装目录 `使用说明.txt` 与 [README 用户指南](../README.md#用户指南v01)。

---

## 7. 测试覆盖情况

| 层级 | 数量 | 结果 |
|---|---|---|
| 后端单元/集成（JUnit 5 + Mockito） | 459 | 全通过 |
| 前端单元/组件（Vitest + jsdom） | 448（36 文件） | 全通过 |
| E2E（Playwright + 真实 Electron + 真实后端） | 31（+1 可选） | 全通过，连续 3 轮无 flaky |
| 冒烟（`smoke.ps1 -Installed`） | 16 项检查 | 全通过 |
| 端到端验收（基线 §11） | 15 环节 | 全通过 |

**覆盖率**：后端行 **86.42%** / 分支 **70.08%**；前端行 **82.68%** / 分支 **73.63%** / 函数 **71.1%** / 语句 **81.76%**（门槛 70/60）。
较 TASK-040 基线：前端行 +4.90 pt、分支 +5.52 pt；后端行 −0.19 pt、分支 −0.36 pt（平台相关分支不可单测，仍远高于门槛）。

**稳定性**：E2E 连续 3 轮全绿；前端覆盖率模式连续 3 轮 448/448。

详见 [TEST-REPORT-0.1.0.md](TEST-REPORT-0.1.0.md) 与 [TEST-MAPPING-0.1.0.md](TEST-MAPPING-0.1.0.md)。

---

## 8. 安全设计

| 面向 | 措施 |
|---|---|
| API Key 存储 | 仅 Windows 凭据管理器（目标名 `InterviewCopilot:ai-provider:<code>`）；不可用时降级 DPAPI 加密文件；DB 只存 `credential_ref` + `key_hint`（末四位） |
| Key 暴露面 | 界面 `type=password` 且永不回填；留空=不更换；日志与会话内容不含 Key；单测与 E2E 断言正文不含明文 |
| 本地服务 | 仅绑定 `127.0.0.1`；除 `GET /health` 外全部要求 `X-ICP-Token`；令牌每次启动/后端重启轮换，退出即失效 |
| 渲染进程 | `contextIsolation:true`、`nodeIntegration:false`、`sandbox:true`、无 `webviewTag`；仅通过 preload 白名单 IPC |
| 内容安全 | 生产 CSP 默认拒绝远程资源；Markdown `html:false` + DOMPurify 白名单 + 禁止图片外链；导航白名单 |
| 日志隐私 | 默认不记录提示词与回答内容（可在设置中显式开启并提示风险） |
| 产品红线 | 无 `setContentProtection`、无屏幕录制/OCR/截屏、无键鼠注入、无隐藏/隐身入口；标题与「AI 辅助」标识不可隐藏（静态检索 + 单测反向断言 + 验收核验） |
| 安装包 | 未签名（ADR-011）；产物内无 `.map`/`.env`/证书/明文 Key（扫描 0 命中）；asar 仅含 `out/**`、`package.json` 与 `electron-log` |
| 用户数据 | 卸载默认保留（`deleteAppDataOnUninstall: false`）；实测卸载后 DB 哈希不变 |

---

## 9. 发布检查单（逐项勾选）

| # | 检查项 | 结果 |
|---|---|---|
| 1 | 版本 0.1.0 三处一致（root/desktop/pom） | ✅ `check-version-consistency.ps1` 纳入 verify |
| 2 | 安装包命名符合 `artifactName` | ✅ `InterviewCopilot-0.1.0-x64-setup.exe` |
| 3 | SHA-256 校验和已生成并归档 | ✅ `dist/SHA256SUMS.txt`（`f4efb261…`） |
| 4 | `CHANGELOG.md` 就绪（6 段 + Known Issues） | ✅ |
| 5 | 用户说明随安装包提供 | ✅ `使用说明.txt`（安装目录根部） |
| 6 | 一致性报告就绪 | ✅ `docs/CONSISTENCY-REPORT.md` |
| 7 | 已知问题清单完整且与 TASK-059/061 一致 | ✅ 见 §8 与 CHANGELOG |
| 8 | 文档交付清单完整（基线 §13 的 12 份 + 一致性报告） | ✅ 见 §9.1 |
| 9 | 安全与红线复核 | ✅ 见 §8 与 [ACCEPTANCE-0.1.0.md](ACCEPTANCE-0.1.0.md) §2 |
| 10 | 审查报告 P0/P1 关闭率 100% | ✅ 9/9（无未解释遗留） |
| 11 | Windows 10 覆盖状态已声明 | ✅ **未实测**，已在多处登记 |
| 12 | Git tag `v0.1.0` | ✅ 已创建（附注标签） |
| 13 | 工作区干净、提交历史清晰 | ✅ 每任务独立 Conventional Commit |
| 14 | 无 P0/P1 未关闭缺陷 | ✅ |

### 9.1 文档交付清单

| # | 文档 | 路径 | 状态 |
|---|---|---|---|
| 1 | 设计基线 | `docs/_design-baseline.md` | ✅（冻结，未修改） |
| 2 | PRD | `docs/PRD.md` | ✅ |
| 3 | 架构设计 | `docs/ARCHITECTURE.md` | ✅ |
| 4 | 数据库设计 | `docs/DATABASE.md` | ✅ |
| 5 | ER 图 | `docs/ER-DIAGRAM.md` | ✅ |
| 6 | API 规范 | `docs/API.md` | ✅ |
| 7 | AI 集成 | `docs/AI-INTEGRATION.md` | ✅ |
| 8 | Electron 设计 | `docs/ELECTRON.md` | ✅（TASK-056/060 修正） |
| 9 | 安全设计 | `docs/SECURITY.md` | ✅ |
| 10 | 部署与发布 | `docs/DEPLOYMENT.md` | ✅（含附录 A 安装实测） |
| 11 | 开发指南 | `docs/DEVELOPMENT.md` | ✅（TASK-056 修正后续） |
| 12 | 测试计划 | `docs/TEST-PLAN.md` | ✅（仅回填执行状态） |
| 13 | 任务计划 | `docs/TASK-PLAN.md` | ✅（64/64 DONE） |
| 14 | 项目状态 | `docs/PROJECT-STATUS.md` | ✅ |
| 15 | **一致性报告** | `docs/CONSISTENCY-REPORT.md` | ✅（新增） |
| 16 | 测试报告 | `docs/reports/TEST-REPORT-0.1.0.md` | ✅ |
| 17 | 用例映射 | `docs/reports/TEST-MAPPING-0.1.0.md` | ✅ |
| 18 | 验收记录 | `docs/reports/ACCEPTANCE-0.1.0.md` | ✅ |
| 19 | 更新日志 | `CHANGELOG.md` | ✅ |
| 20 | 用户说明 | `apps/desktop/resources/使用说明.txt` | ✅（随安装包） |

---

## 10. 已知问题与遗留技术债务

### 10.1 P0 / P1
**无**。全部 P0/P1 缺陷已修复并回归（关键项：D-79 `apiBase` 契约、D-89 IPC 重复注册、D-101 载荷字段、D-115 打包版 splash 缺失、D-116 asar 过肥、D-80 历史消息未渲染、D-92 主题丢失）。

### 10.2 P2（有影响，可规避）

| ID | 问题 | 影响 | 规避 | 计划 |
|---|---|---|---|---|
| R-124 | 凭据降级状态界面不可见 | 用户不知当前用 CredMan 还是 DPAPI | 后端无端点，V0.1 不新增接口 | V0.2 补状态接口 |
| R-129 | 日志目录无一键打开 | 需手动进数据目录 | 错误横幅提供「查看日志」 | 需新增 IPC 通道并登记 ADR |
| R-143 | 六页三态未完全收敛 | 视觉一致但实现分散 | 无功能影响 | 后续统一组件 |
| R-149/R-153 | 安装包 186 MB | 下载/安装偏慢 | 无法规避（Electron+JRE+jar 固有） | 后续评估按需下载运行时 |
| **R-151** | **Windows 10 未实测** | Win10 用户兼容性未知 | 声明为兼容目标 | 后续在 Win10 环境补测 |
| **R-152** | **SmartScreen 实际拦截未实测** | 用户可能遇到提示 | 文档给出「更多信息→仍要运行」与哈希校验 | 后续在干净环境补测 |

### 10.3 P3（建议项）

| ID | 问题 | 计划 |
|---|---|---|
| R-148 | 两次构建 SHA-256 不同（时间戳） | 若需可复现构建，需固定 `SOURCE_DATE_EPOCH` 并归一化文件时间 |
| R-150 | 构建失败提示分支未逐项实测 | 后续补异常注入测试 |
| R-154 | 后端覆盖率较 TASK-040 微降 0.19/0.36 pt | 已说明（平台相关分支） |
| R-155 | `UT-HIST-004` 缺用例编号注释 | 后续补注释 |
| R-156 | `使用说明.txt` 为 UTF-8 无 BOM | 极旧版记事本可能乱码；后续可改带 BOM 或提供 HTML |
| R-157 | README 用户指南与 txt 有摘要/全文两份 | 已注明以安装包内文件为准 |

---

## 11. 尚未完成的验证（明确披露）

| 项 | 状态 | 说明 |
|---|---|---|
| **Windows 10 21H2** | **未实测** | 本机为 Windows 11（10.0.26300）；不得据此宣称 Win10 已验证 |
| **SmartScreen 拦截路径** | **未实测** | 本机未触发提示 |
| **真实 Anthropic / Gemini** | **未验证** | 无可用账号，仅本地桩 |
| **真人键鼠操作** | **未验证** | 快捷键用 `globalShortcut.isRegistered` 间接证明；拖拽/右键菜单未人工操作 |
| **长时运行（内存/泄漏）** | **未验证** | 未做浸泡测试 |
| **跨版本回滚** | **未验证** | 无历史版本安装包，仅验证同版本覆盖与卸载重装 |
| **截图/录屏留档** | **未留档** | 验收为命令行驱动，UI 行为由 E2E 覆盖 |
| **低配机性能** | **未验证** | 仅本机测量 |
| **多显示器 DPI** | **未验证** | 单屏 100% 缩放 |

---

## 12. 发布产物与版本信息

| 项 | 值 |
|---|---|
| 版本 | `0.1.0` |
| 安装包 | `InterviewCopilot-0.1.0-x64-setup.exe`（186.3 MB，205,766,505 B 级） |
| SHA-256 | `f4efb2614e5a3da54d07c8f5c2e5d8e769fe98f9ce465d7d68fec994604f2fb0` |
| 校验文件 | `dist/SHA256SUMS.txt`（构建产物，不入库） |
| 内部组件 | `resources\server\app.jar`（42.23 MB）、`resources\runtime\`（jlink JRE，48.9 MB）、`resources\app.asar`（1.81 MB） |
| 安装体积 | 约 186 MB；安装后约 250 MB |
| 签名 | **未签名**（ADR-011） |
| Git tag | `v0.1.0`（附注标签） |
| 平台 | Windows x64（实测 Windows 11；Win10 为兼容目标） |

---

## 13. 后续版本建议（**不在 V0.1 范围**）

| 版本 | 方向 | 说明 |
|---|---|---|
| V0.2 | 模拟面试全流程 | 多轮追问、评分与反馈（当前仅有 `MOCK_INTERVIEWER` 提示词模板） |
| V0.3 | 个人知识库 RAG | 文档入库、检索增强（当前**无**向量库/嵌入能力） |
| V0.4 | 笔试专项与复盘 | 题目分类、错题本（当前**无**） |
| 后续 | 自动更新、代码签名、云同步、账号体系、多语言、macOS/Linux | 均**未实现** |

> 以上仅为路线建议，**均不属于 V0.1 交付内容**，不得在发布说明中表述为已具备。

---

## 14. 附录：验证入口

| 用途 | 命令 |
|---|---|
| 全量门禁 | `npm run verify`（8 步） |
| 含 E2E 门禁 | `npm run verify -- -IncludeE2E` |
| 后端测试 | `npm run test:server` |
| 前端测试 | `npm run test:desktop` |
| 覆盖率 | `npm run test:coverage` |
| E2E | `npm run test:e2e` |
| 冒烟（含安装布局） | `powershell -File scripts/smoke.ps1 -Installed` |
| 干净构建安装包 | `powershell -File scripts/build-installer.ps1 -Clean` |
| 启动/内存基线 | `node scripts/measure-startup.mjs --runs=3` |
| 产物体积检查 | `node scripts/check-bundle-size.mjs` |
| 版本一致性 | `powershell -File scripts/check-version-consistency.ps1` |

---

**报告结束。** 本报告描述的是 2026-12-03 仓库与产物的真实状态；所有"已通过"均有对应命令输出或自动化用例支撑，所有"未验证"均已明确列出。
