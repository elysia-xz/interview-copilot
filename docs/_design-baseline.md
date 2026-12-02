# Interview Copilot 设计基线（内部单一事实来源）

> **版本**：v0.1.0 基线（冻结候选）
> **日期**：2026-11-30
> **维护人**：技术负责人（Lead）
> **状态**：待评审确认
> **适用性**：本文件是 `docs/` 下 12 份交付文档的唯一事实来源（Single Source of Truth）。
> 任何交付文档与本文件冲突时，以本文件为准；确有必要偏离时，必须在本文件 §14 登记 ADR 编号，并同步修改受影响文档。
> 本文件不属于对外交付文档，但随仓库保留用于追溯与一致性检查。

---

## 0. 产品边界（硬约束，任何文档与实现不得违反）

**允许**：AI 模拟面试；在面试方**明确允许** AI 辅助的前提下提供实时辅助；AI 笔试训练；个人面试知识库；透明、可控、用户可知的桌面窗口交互。

**禁止（永久性产品红线）**：
1. 隐藏 AI 使用痕迹、伪装人类作答、欺骗考官；
2. 规避监考、绕过考试检测、对抗屏幕录制/监考软件（包括 `setContentProtection(true)` 等使窗口对录屏/共享不可见的能力）；
3. 隐蔽后台截屏、OCR 窃取题目、注入其他进程、模拟键鼠代替用户操作；
4. 任何"阅后即焚""对考官隐藏"类功能。

**V0.1 非目标**：AI 模拟面试流程、知识库 RAG、笔试专项、云同步、账号体系、多语言 UI、macOS/Linux、自动更新、代码签名。上述排期见 TASK-PLAN.md。

---

## 1. 实测环境（2026-11-30 本机）

| 项目 | 实测结果 | 结论 |
|---|---|---|
| 操作系统 | Windows 11 专业版 10.0.26300，64 位 | 满足 |
| PowerShell | 5.1.26100 | 脚本使用 pwsh/cmd 兼容语法 |
| JDK | Temurin 21.0.12.1 LTS，`JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\` | 满足 |
| Maven | 3.10.0（`C:\Users\Lenovo\.workbuddy-ai\binaries\maven\apache-maven-3.10.0`） | 满足，仓库提交 mvnw |
| Node.js | v24.18.0 | 满足（Vite 8 要求 ≥22.12） |
| npm | 11.16.0 | 满足 |
| pnpm | **未安装** | 不使用 pnpm，改用 npm workspaces（ADR-001） |
| Git | 2.53.0.windows.3，user 已配置 | 满足 |
| VS Build Tools / Windows SDK | **未安装**（无 cl.exe） | 禁止引入需本地编译的 Node 原生模块；JNA 自带 win32 原生库可用；不做代码签名 |
| 磁盘 | C: 剩余 43 GB；D: 剩余 198 GB | 构建（Electron + JRE + 安装包）预计占用 3–5 GB，C 盘可用 |
| 网络 | 可访问 registry.npmjs.org 与 repo.maven.apache.org | 可安装依赖 |

仓库现状：`C:\Users\Lenovo\Desktop\ms` 为**空目录，无 Git 仓库、无任何代码或文档**。首次 `git init` 在 TASK-001 执行。

---

## 2. 版本基线与锁版策略

### 2.1 桌面端 / 前端（npm，`apps/desktop`；全部精确版本，提交 `package-lock.json`）

| 包 | 版本 | 说明 |
|---|---|---|
| electron | 45.5.0 | 运行时（内置 Node 24 / Chromium） |
| electron-builder | 26.18.0 | NSIS 打包 |
| electron-vite | 6.0.0 | main/preload/renderer 三端构建 |
| vite | 8.4.0 | 构建 |
| @vitejs/plugin-vue | 6.0.11 | |
| vue | 3.5.46 | |
| vue-router | 5.5.3 | 要求 vue ^3.5.34，已满足 |
| pinia | 4.1.0 | |
| element-plus | 2.14.9 | |
| @element-plus/icons-vue | 2.3.2 | |
| tailwindcss | **3.4.19** | 不升级 v4（ADR-003） |
| postcss | 8.5.34 | |
| autoprefixer | 10.7.1 | |
| typescript | **5.9.3** | 不升级 7.x（ADR-002） |
| vue-tsc | 3.3.14 | peer typescript >=5.0 |
| markdown-it | 15.0.3 | Markdown 渲染 |
| highlight.js | 11.12.0 | 代码高亮 |
| dompurify | 3.5.0 | XSS 清洗 |
| electron-log | 5.4.4 | 主进程文件日志 |
| concurrently | 10.0.7 | 根脚本并行 |
| wait-on | 9.5.1 | dev 等待服务 |
| cross-env | 10.1.0 | 跨平台环境变量 |
| vitest | 5.1.2 | 单测（peer vite ^8 满足） |
| @vue/test-utils | 2.6.0 | |
| jsdom | 31.0.1 | |
| @playwright/test | 1.65.1 | Electron E2E |
| eslint | **9.39.5** | 兼容 typescript-eslint 与 eslint-plugin-vue（ADR-016） |
| typescript-eslint | 8.74.0 | peer typescript `<6.1.0`，故 TS 锁 5.9.3 |
| eslint-plugin-vue | 10.12.1 | |
| vue-eslint-parser | 10.4.2 | |
| prettier | 3.10.1 | |
| @types/node | 24.19.4 | 与 Node 24 对齐 |
| globals | 17.14.0 | |

`@types/markdown-it` 等纯类型包在 TASK-009 按 markdown-it 15 的匹配版本锁定并记录。electron-vite 的 `@swc/core` 为 optional peer，V0.1 不安装。

### 2.2 后端（Maven，`apps/server`；父版本由 Spring Boot BOM 托管）

| 依赖 | 版本 | 说明 |
|---|---|---|
| Java | 21（Temurin 21.0.12.1） | `maven.compiler.release=21`；`spring.threads.virtual.enabled=true` |
| spring-boot-starter-parent | 3.5.16 | 固定 3.x 最新补丁 |
| spring-boot-starter-web / validation / test | 3.5.16 | |
| mybatis-spring-boot-starter | **3.0.5** | 面向 Boot 3.x；4.x 面向 Boot 4，不可用 |
| sqlite-jdbc | 3.49.1.0 | **Boot 3.5.16 托管版本**，不覆盖 |
| flyway-core | 11.7.2 | **Boot 托管**；已实测 `flyway-core` 11.7.2 内含 `org.flywaydb.core.internal.database.sqlite.*`，无需额外模块（ADR-004） |
| jna / jna-platform | 5.19.1 | Windows Credential Manager / DPAPI（ADR-006） |
| jackson | 2.21.4 | Boot 托管 |
| junit-jupiter | 5.12.2 | Boot 托管 |
| mockito | 5.17.0 | Boot 托管 |
| jacoco-maven-plugin | 0.8.16 | 覆盖率 |
| springdoc | 不引入 | 接口文档以 API.md 为准；不做运行时 Swagger UI |

测试中模拟 AI 供应商使用 **JDK 自带 `com.sun.net.httpserver.HttpServer`**，不引入 mockwebserver（减少 Kotlin 依赖）。

### 2.3 构建工具链
Maven 3.10.0 + Maven Wrapper 3.10.0；Node 24.18.0 / npm 11.16.0；Git 2.53.0。Electron Builder 通过 NSIS/二进制下载完成打包，**不签名**（ADR-011）。

---

## 3. 仓库结构（Monorepo，npm workspaces）

```
interview-copilot/                      # 仓库根 = C:\Users\Lenovo\Desktop\ms
├─ package.json                         # 私有根包，workspaces: ["apps/*", "packages/*"]
├─ package-lock.json                    # 提交
├─ .nvmrc                               # 24.18.0
├─ .editorconfig  .gitignore  .prettierrc  eslint.config.js
├─ README.md                            # 项目说明与快速启动（启动说明的正式文档为 docs/DEVELOPMENT.md）
├─ CHANGELOG.md                         # 版本变更记录（Sprint 4 交付）
├─ apps/
│  ├─ desktop/                          # Electron + Vue3（@interview-copilot/desktop）
│  │  ├─ electron/
│  │  │  ├─ main/index.ts               # 主进程入口
│  │  │  ├─ main/windows/{main-window.ts,floating-window.ts,tray.ts}
│  │  │  ├─ main/backend/{java-process.ts,port-picker.ts,token.ts,health.ts,backend-client.ts}
│  │  │  ├─ main/ipc/{index.ts,app.ts,backend.ts,window.ts,shortcut.ts,clipboard.ts}
│  │  │  ├─ main/security/{csp.ts,navigation.ts}
│  │  │  ├─ main/store/window-state.ts
│  │  │  └─ preload/index.ts
│  │  ├─ src/                           # 渲染进程（Vue 3 + TS）
│  │  │  ├─ main.ts  App.vue
│  │  │  ├─ router/index.ts             # hash 路由
│  │  │  ├─ layouts/{MainLayout.vue,FloatingLayout.vue}
│  │  │  ├─ views/{ChatView.vue,HistoryView.vue,ProvidersView.vue,SettingsView.vue,AboutView.vue,FloatingView.vue}
│  │  │  ├─ components/{chat,provider,common}/
│  │  │  ├─ stores/{session.ts,provider.ts,settings.ts,ui.ts}
│  │  │  ├─ services/{http.ts,sse-parser.ts,chat-api.ts,provider-api.ts,settings-api.ts}
│  │  │  ├─ composables/{useSseChat.ts,useMarkdown.ts,useAutoScroll.ts}
│  │  │  ├─ styles/{tailwind.css,element-theme.css}
│  │  │  └─ types/
│  │  ├─ resources/{icon.ico,icon.png,tray.png}
│  │  ├─ electron.vite.config.ts  tsconfig.json  tsconfig.node.json  tsconfig.web.json
│  │  ├─ tailwind.config.ts  postcss.config.cjs  vitest.config.ts
│  │  ├─ electron-builder.yml
│  │  └─ package.json
│  └─ server/                           # Spring Boot（interview-copilot-server）
│     ├─ pom.xml  mvnw  mvnw.cmd  .mvn/wrapper/maven-wrapper.properties
│     └─ src/main/java/com/interviewcopilot/...
├─ packages/
│  └─ shared/                           # @interview-copilot/shared：IPC 契约、API DTO 类型、常量
│     └─ src/{ipc.ts,api.ts,constants.ts,index.ts}
├─ scripts/
│  ├─ check-env.ps1  build-server.ps1  build-jre.ps1  build-installer.ps1  verify.ps1  smoke.ps1
├─ docs/                                # 本目录 12 份交付文档 + 一致性报告
└─ dist/                                # 构建产物（gitignore）
```

约定：包名 `@interview-copilot/desktop`、`@interview-copilot/shared`；服务端 groupId `com.interviewcopilot`，artifactId `interview-copilot-server`，主类 `com.interviewcopilot.InterviewCopilotApplication`。

### 3.1 后端包结构（模块化单体）

```
com.interviewcopilot
├─ InterviewCopilotApplication
├─ common/{api,config,error,logging,util}      # ApiResponse/PageResult/ErrorCode/GlobalExceptionHandler/TraceIdFilter/AppProperties
├─ security/{LocalTokenFilter,LocalTokenService}
├─ security/credential/{CredentialService,WindowsCredentialManager,DpapiFallback,MaskUtil}
├─ provider/{ProviderController,ProviderService,ProviderRepository,ModelController,ModelService,ModelRepository,entity,dto}
├─ ai/{adapter/*,AiStreamService,SseStreamWriter,PromptAssembler,TokenEstimator,UsageRecorder}
├─ chat/{ChatController,ChatService,SessionService,MessageService,SessionRepository,MessageRepository,entity,dto}
├─ settings/{SettingController,SettingService,SettingRepository}
├─ prompt/{PromptService,PromptRepository,PromptController}
├─ health/HealthController
└─ admin/ShutdownController
```

MyBatis：Mapper 接口放各模块 `repository` 包，XML 放 `src/main/resources/mapper/<module>/*.xml`；`@MapperScan("com.interviewcopilot")`（按 `@Mapper` 注解）。所有表访问统一走 MyBatis，禁止在 Controller 直接写 SQL。

---

## 4. 运行时拓扑与生命周期

```
┌──────────────────────── Electron 主进程 (Node) ────────────────────────┐
│ 单实例锁 / 端口选择 / 32B 令牌 / 窗口管理 / 全局快捷键 / 系统托盘      │
│ 启动子进程: java.exe -jar app.jar  (env: ICP_DATA_DIR/ICP_PORT/...)    │
└───────┬──────────────────────────────────────────────┬─────────────────┘
        │ spawn / health 轮询 / 优雅关闭               │ IPC（contextBridge）
┌───────▼───────────────────────┐              ┌───────▼──────────────────┐
│ Java 21 Spring Boot (127.0.0.1)│◄── HTTP/SSE ─┤ 渲染进程 Vue 3 (sandbox) │
│ MyBatis + SQLite + Flyway      │              │ 主窗口 / 悬浮窗          │
│ Credential Manager (JNA)       │              └──────────────────────────┘
│ AI 适配器 → 外部供应商 HTTPS   │
└────────────────────────────────┘
```

- **监听**：仅 `server.address=127.0.0.1`；默认端口 **18765**，被占用时 Electron 依次尝试 18766–18774（最多 10 次），选定后通过 `ICP_PORT` 传给 Java。
- **令牌**：主进程用 `crypto.randomBytes(32).toString('hex')` 生成，经环境变量 `ICP_LOCAL_TOKEN` 注入 Java；渲染进程经 preload 获取；所有 `/api/**`（除 health）带 `X-ICP-Token`。
- **数据目录**：生产 `%APPDATA%\InterviewCopilot`（主进程显式 `app.setPath('userData', …)`）；开发 `%APPDATA%\InterviewCopilot-dev`。结构：`data/interview-copilot.db`、`logs/main.log`、`logs/server.log`、`window-state.json`。
- **环境变量**（主进程 → Java）：`ICP_DATA_DIR`（必填）、`ICP_PORT`（必填）、`ICP_LOCAL_TOKEN`（必填）、`ICP_LOG_DIR`（可选）、`ICP_ENV`=`prod|dev`。
- **启动顺序**：单实例锁 → 解析数据目录 → 选端口 → 生成令牌 → spawn Java → 轮询 `GET /api/v1/health`（间隔 250 ms，超时 45 s）→ 就绪后创建主窗口（启动期显示本地启动画面，不加载远程内容）→ 注册快捷键 → 托盘。
- **退出顺序**：拦截 `before-quit` → `POST /api/v1/admin/shutdown`（带令牌）→ 等待进程退出 ≤5 s → 超时 `taskkill /PID <pid> /T /F` → 释放端口/快捷键。Java 侧 `ShutdownHook` 关闭 Hikari、HttpClient、日志。
- **崩溃恢复**：Java 异常退出时主进程弹窗提示 + 最多 3 次自动重启（指数退避 2 s/5 s/10 s），仍失败则提供"打开日志目录"。启动失败日志必须落盘。
- **开发模式**：`npm run dev` = 先 `mvn -DskipTests package` 构建 jar，再 `electron-vite dev`；主进程在 dev 下同样 spawn 系统 `java` + 本地 jar（与生产同一代码路径，只替换 java 路径与 jar 位置，便于真实验证 TASK-011）。`ICP_JAVA_BIN` 可覆盖 java 路径（测试用）。

---

## 5. IPC 契约（`window.icp`，preload 仅暴露白名单方法）

命名规则：请求 `icp:<domain>:<action>`（invoke/handle）；事件 `icp:event:<name>`（send/on）。类型定义放 `packages/shared/src/ipc.ts`。

| 通道 | 方向 | 入参 | 返回/载荷 |
|---|---|---|---|
| `icp:app:get-info` | invoke | — | `{version, platform:'win32', dataDir, isDev}` |
| `icp:app:open-external` | invoke | `{url}` | `{ok}`，仅 http/https |
| `icp:app:open-data-dir` | invoke | — | `{ok}` |
| `icp:backend:get-endpoint` | invoke | — | `{apiBase, token, status, message?}` |
| `icp:event:backend-status` | event | — | `{status:'STARTING'\|'READY'\|'FAILED'\|'STOPPED', message?}` |
| `icp:window:minimize` / `maximize` / `close` | invoke | — | `{ok}`（作用于发起窗口） |
| `icp:window:is-maximized` | invoke | — | `{maximized}` |
| `icp:window:toggle-floating` | invoke | — | `{visible}` |
| `icp:window:open-main` | invoke | — | `{ok}` |
| `icp:window:set-always-on-top` | invoke | `{enabled}` | `{enabled}`（仅悬浮窗） |
| `icp:window:set-opacity` | invoke | `{opacity}` | `{opacity}`，范围 0.6–1.0 |
| `icp:shortcut:list` | invoke | — | `{items:[{action,accelerator,registered}]}` |
| `icp:shortcut:update` | invoke | `{action,accelerator}` | `{ok, conflict?:string}` |
| `icp:event:shortcut-triggered` | event | — | `{action:'toggle_floating'\|'quick_send'}` |
| `icp:clipboard:write-text` | invoke | `{text}` | `{ok}` |

窗口：主窗口 1280×820（最小 1024×680，frameless 自绘标题栏）；悬浮窗 frameless、alwaysOnTop、可拖拽（`-webkit-app-region: drag`）、尺寸 520×420（范围 380×260–900×720）、`skipTaskbar:false`、关闭即隐藏。**两窗口均不启用 `setContentProtection`（产品红线）**。桌面/开始菜单快捷方式可见产品名。

路由（hash）：`/`（问答）、`/history`、`/providers`、`/settings`、`/about`、`/floating`（悬浮窗专用）。

---

## 6. 数据模型基线（SQLite 3，Flyway 管理）

数据库文件 `interview-copilot.db`。主键统一 `INTEGER PRIMARY KEY AUTOINCREMENT`；时间统一 TEXT ISO-8601 UTC（`2026-11-30T01:02:03.456Z`；SQL DDL 默认 `strftime('%Y-%m-%dT%H:%M:%fZ','now')`）；布尔 INTEGER 0/1；JSON 字段 TEXT。外键 `PRAGMA foreign_keys=ON`（JDBC 连接参数）。**SQLite 单写者**：Hikari `maximum-pool-size=1`，`journal_mode=WAL`，`busy_timeout=5000`，`synchronous=NORMAL`（ADR-009/014）。

### 6.1 V0.1 表（`V1__init_schema.sql`）

1. `app_setting(setting_key PK TEXT, setting_value TEXT NOT NULL, updated_at TEXT NOT NULL)`
2. `ai_provider(id PK, code TEXT UNIQUE NOT NULL, name TEXT NOT NULL, protocol TEXT NOT NULL CHECK IN ('OPENAI_COMPATIBLE','ANTHROPIC','GEMINI'), base_url TEXT NOT NULL, credential_ref TEXT, key_hint TEXT, extra_headers TEXT, enabled INTEGER NOT NULL DEFAULT 1, is_builtin INTEGER NOT NULL DEFAULT 0, sort_order INTEGER NOT NULL DEFAULT 0, created_at TEXT NOT NULL, updated_at TEXT NOT NULL)`
3. `ai_model(id PK, provider_id INTEGER NOT NULL REFERENCES ai_provider(id) ON DELETE CASCADE, model_key TEXT NOT NULL, display_name TEXT NOT NULL, context_window INTEGER, max_output_tokens INTEGER, supports_stream INTEGER NOT NULL DEFAULT 1, supports_reasoning INTEGER NOT NULL DEFAULT 0, default_temperature REAL NOT NULL DEFAULT 0.7, is_default INTEGER NOT NULL DEFAULT 0, enabled INTEGER NOT NULL DEFAULT 1, sort_order INTEGER NOT NULL DEFAULT 0, created_at, updated_at, UNIQUE(provider_id, model_key))`
4. `prompt_template(id PK, code TEXT UNIQUE NOT NULL, name TEXT NOT NULL, scene TEXT NOT NULL CHECK IN ('QA','MOCK_INTERVIEW','WRITTEN_TEST'), content TEXT NOT NULL, variables TEXT, is_builtin INTEGER NOT NULL DEFAULT 0, created_at, updated_at)`
5. `chat_session(id PK, title TEXT NOT NULL, scene TEXT NOT NULL DEFAULT 'QA', provider_id INTEGER REFERENCES ai_provider(id) ON DELETE SET NULL, model_key TEXT, prompt_code TEXT, system_prompt TEXT, message_count INTEGER NOT NULL DEFAULT 0, pinned INTEGER NOT NULL DEFAULT 0, archived INTEGER NOT NULL DEFAULT 0, created_at, updated_at, last_message_at TEXT)`
6. `chat_message(id PK, session_id INTEGER NOT NULL REFERENCES chat_session(id) ON DELETE CASCADE, seq INTEGER NOT NULL, role TEXT NOT NULL CHECK IN ('system','user','assistant'), content TEXT NOT NULL DEFAULT '', reasoning_content TEXT, status TEXT NOT NULL CHECK IN ('PENDING','STREAMING','COMPLETED','FAILED','CANCELLED'), provider_id INTEGER, model_key TEXT, prompt_tokens INTEGER, completion_tokens INTEGER, latency_ms INTEGER, error_code TEXT, error_message TEXT, created_at TEXT NOT NULL, UNIQUE(session_id, seq))`
7. `ai_call_log(id PK, request_id TEXT UNIQUE NOT NULL, session_id INTEGER, message_id INTEGER, provider_code TEXT, model_key TEXT, status TEXT NOT NULL, http_status INTEGER, error_code TEXT, prompt_tokens INTEGER, completion_tokens INTEGER, total_tokens INTEGER, usage_estimated INTEGER NOT NULL DEFAULT 0, latency_ms INTEGER, created_at TEXT NOT NULL)`（不记录提示词/回答内容，隐私友好）

索引：`idx_chat_session_last(last_message_at DESC, archived)`、`idx_chat_message_session(session_id, seq)`、`idx_ai_model_provider(provider_id)`、`idx_ai_call_log_created(created_at)`。

### 6.2 种子数据（`V2__seed_providers_and_prompts.sql`）

内置供应商（`is_builtin=1`；`credential_ref/key_hint` 为空，用户配置后写入）：
| code | name | protocol | base_url |
|---|---|---|---|
| openai | OpenAI | OPENAI_COMPATIBLE | https://api.openai.com/v1 |
| deepseek | DeepSeek | OPENAI_COMPATIBLE | https://api.deepseek.com/v1 |
| anthropic | Anthropic | ANTHROPIC | https://api.anthropic.com |
| gemini | Google Gemini | GEMINI | https://generativelanguage.googleapis.com/v1beta |
| openai-compatible | 自定义 OpenAI 兼容 | OPENAI_COMPATIBLE | （空字符串，用户填写） |

内置提示词（`is_builtin=1`）：`QA_DEFAULT`（面试问答教练，scene=QA）、`MOCK_INTERVIEWER`（模拟面试官，scene=MOCK_INTERVIEW，V0.2 使用）、`WRITTEN_TEST_TUTOR`（笔试训练，scene=WRITTEN_TEST，V0.3 使用）。

默认设置项（`app_setting`）：`app.theme=system`、`app.language=zh-CN`、`ai.defaultProviderId=`、`ai.defaultModelKey=`、`chat.contextMessageLimit=20`、`chat.autoTitle=true`、`ui.floating.opacity=0.92`、`ui.floating.alwaysOnTop=true`、`ui.shortcut.toggleFloating=CommandOrControl+Shift+Space`、`ui.shortcut.quickSend=CommandOrControl+Shift+Enter`、`privacy.logPromptContent=false`、`tray.enabled=true`。

### 6.3 迁移与未来版本
- 已应用：`V1__init_schema.sql`、`V2__seed_providers_and_prompts.sql`。
- 规划（**V0.1 不创建**，文档中须标注"规划中"）：`V3__knowledge_base.sql`（knowledge_document / knowledge_chunk）、`V4__mock_interview.sql`（mock_interview / interview_round / interview_question / answer_evaluation）。
- Flyway 配置：`locations=classpath:db/migration`、`baseline-on-migrate=false`、`validate-on-migrate=true`、`clean-disabled=true`、`out-of-order=false`。SQLite 不支持大量 ALTER，未来变更使用"建新表→复制→删旧表→改名"重建模式并在迁移注释说明。

---

## 7. API 基线

- Base：`http://127.0.0.1:<port>/api/v1`；JSON UTF-8；时间 ISO-8601 UTC。
- 鉴权：`X-ICP-Token: <token>`（除 `GET /health`）；失败 401 `SECURITY_UNAUTHORIZED`。仅接受 loopback 来源（Tomcat 已绑定 127.0.0.1）。
- 统一响应（非 SSE）：
  - 成功：`{"success":true,"data":<T>,"traceId":"<uuid>"}`
  - 失败：`{"success":false,"error":{"code":"AI_PROVIDER_TIMEOUT","message":"...","details":{}},"traceId":"<uuid>"}`
- 分页参数 `page`（1 起）/`size`（默认 20，最大 100）；响应 `data={items,total,page,size}`。
- SSE：`POST /api/v1/chat/completions`，`Content-Type: text/event-stream;charset=UTF-8`，`Cache-Control: no-cache`，`X-Accel-Buffering: no`；每 15 s 发送注释心跳 `: ping`。

### 7.1 端点清单

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | /health | 公开，`{status:'UP',version,db:'UP',startedAt}` |
| GET | /settings | 全量设置 `{key:value}` |
| PUT | /settings | 部分更新，body `{items:{key:value}}` |
| GET | /providers | 供应商列表（含模型数与 `hasCredential/keyHint`，永不含明文 Key） |
| POST | /providers | 创建，body 含 `apiKey`（可选）；服务端写 CredMan 后返回掩码信息 |
| GET | /providers/{id} | 详情 |
| PUT | /providers/{id} | 更新；`apiKey` 非空则覆盖凭据 |
| DELETE | /providers/{id} | 删除并清理凭据 |
| POST | /providers/{id}/test | 连通性测试 `{ok,latencyMs,models?}`，不产生对话费用优先走模型列表 |
| POST | /providers/{id}/models/sync | 拉取远端模型并 upsert `{imported,updated,items}` |
| GET | /providers/{id}/models | 该供应商模型 |
| POST | /providers/{id}/models | 手工新增模型 |
| PUT | /models/{id} | 更新模型（显示名、默认、启用、温度等） |
| DELETE | /models/{id} | 删除模型 |
| GET | /models?enabledOnly=true | 聚合模型（供选择器） |
| GET | /prompts | 提示词模板列表 |
| POST | /chat/sessions | 新建会话 `{title?,scene?,providerId?,modelKey?,promptCode?}` |
| GET | /chat/sessions | 分页/搜索 `page,size,keyword,archived` |
| GET | /chat/sessions/{id} | 详情（含最近消息条数） |
| PATCH | /chat/sessions/{id} | 改名/置顶/归档 |
| DELETE | /chat/sessions/{id} | 删除（级联消息） |
| GET | /chat/sessions/{id}/messages | 消息列表（`afterSeq` 增量可选） |
| DELETE | /chat/sessions/{id}/messages | 清空消息 |
| POST | /chat/completions | **SSE 流式问答**（核心接口） |
| POST | /chat/requests/{requestId}/cancel | 取消进行中的流 |
| POST | /admin/shutdown | 优雅关闭（主进程退出时调用） |

规划中（V0.2+，V0.1 不实现）：`/knowledge/**`、`/interviews/**`、`/written-tests/**`、`/stats/**`。

### 7.2 `POST /chat/completions` 请求体

```json
{
  "requestId": "req_2f1c9a7e",
  "sessionId": 12,
  "question": "请解释 JVM 内存模型，并说明 volatile 的作用。",
  "providerId": 2,
  "modelKey": "deepseek-chat",
  "scene": "QA",
  "promptCode": "QA_DEFAULT",
  "systemPrompt": null,
  "temperature": 0.7,
  "maxOutputTokens": 2048,
  "stream": true
}
```
约束：`requestId` 必填且全局唯一（重复→409 `COMMON_CONFLICT`）；`sessionId` 可空（为空则自动建会话，标题取问题前 30 字）；`providerId`+`modelKey` 必填且须启用、有可用凭据；`stream=false` 时返回普通 JSON `{message:{...}}`。

### 7.3 SSE 事件协议

```text
event: start
data: {"requestId":"req_2f1c9a7e","sessionId":12,"userMessageId":34,"assistantMessageId":35}

event: delta
data: {"content":"JVM"}

event: reasoning
data: {"content":"先拆解问题..."}

event: usage
data: {"promptTokens":123,"completionTokens":45,"totalTokens":168}

event: done
data: {"assistantMessageId":35,"finishReason":"stop","latencyMs":1234}

event: error
data: {"code":"AI_PROVIDER_TIMEOUT","message":"供应商响应超时","retryable":true}
```
- `finishReason`：`stop | length | cancelled | error`；取消时服务端发 `done` 且 `finishReason=cancelled`，消息状态 `CANCELLED`（保留已生成内容）。
- 流内错误只发 `error` 后立即结束，不再发 `done`；`error.retryable` 表示"在未产生 delta 前重试可能成功"。
- 客户端断开（`SseEmitter.onCompletion/onError`）→ 取消上游请求，消息标记 `CANCELLED`。
- 客户端使用 `fetch` + `ReadableStream` 解析 SSE（不用 `EventSource`：需 POST + 自定义头，ADR-007），支持 `AbortController`。

### 7.4 错误码（稳定枚举，禁止随意新增）

| code | HTTP | 说明 |
|---|---|---|
| OK | 200 | 成功（仅内部使用） |
| COMMON_INTERNAL_ERROR | 500 | 未预期异常 |
| COMMON_VALIDATION_FAILED | 400 | 参数校验失败（`details.fields`） |
| COMMON_NOT_FOUND | 404 | 资源不存在 |
| COMMON_CONFLICT | 409 | 唯一键/重复请求 |
| COMMON_DB_BUSY | 503 | SQLite 忙（重试提示） |
| SECURITY_UNAUTHORIZED | 401 | 令牌缺失/无效 |
| SECURITY_FORBIDDEN | 403 | 非本机来源/越权 |
| AI_PROVIDER_NOT_FOUND | 404 | 供应商不存在 |
| AI_PROVIDER_DISABLED | 409 | 供应商/模型已禁用 |
| AI_PROVIDER_AUTH_FAILED | 502 | 上游 401/403（Key 错误） |
| AI_PROVIDER_RATE_LIMITED | 429 | 上游 429 |
| AI_PROVIDER_TIMEOUT | 504 | 上游超时（连接/首包/空闲） |
| AI_PROVIDER_CONNECT_FAILED | 502 | 网络不可达/DNS 失败 |
| AI_PROVIDER_BAD_RESPONSE | 502 | 上游返回无法解析 |
| AI_PROVIDER_CONTEXT_TOO_LONG | 413 | 上下文超限 |
| AI_STREAM_INTERRUPTED | 502 | 流中断 |
| AI_CANCELLED | 499 | 用户取消（内部） |
| CONFIG_KEY_UNAVAILABLE | 409 | 凭据缺失 |
| CONFIG_CREDENTIAL_WRITE_FAILED | 500 | CredMan/DPAPI 写入失败 |
| CONFIG_CREDENTIAL_DELETE_FAILED | 500 | 凭据删除失败 |
| DB_MIGRATION_FAILED | 500 | 启动迁移失败（应用拒绝启动） |

异常处理原则：Controller 只抛业务异常（`BusinessException(code, message, details)`）；`GlobalExceptionHandler` 统一转换；`traceId` 贯穿日志与响应；上游异常不得把供应商原始报文（可能含敏感信息）直接透传，需脱敏。

---

## 8. AI 层基线

```java
public interface AiProtocolAdapter {
    ProviderProtocol protocol();                       // OPENAI_COMPATIBLE | ANTHROPIC | GEMINI
    void streamChat(ProviderRuntimeConfig cfg, AiChatRequest req,
                    Consumer<AiStreamEvent> sink, CancellationToken ct);
    ProbeResult testConnection(ProviderRuntimeConfig cfg);
    List<RemoteModel> listModels(ProviderRuntimeConfig cfg);
}
```
`ProviderRuntimeConfig` = provider 行 + 解密后的 key + 模型参数；`AiStreamEvent` 为 sealed interface：`TextDelta`、`ReasoningDelta`、`Usage(prompt,completion,estimated)`、`Completed(finishReason)`；异常统一 `AiProviderException(errorCode, retryable, upstreamStatus)`。

| protocol | 实现 | 端点 | 鉴权 | 解析要点 |
|---|---|---|---|---|
| OPENAI_COMPATIBLE | OpenAiCompatibleAdapter（OpenAI/DeepSeek/自定义共用） | `POST {baseUrl}/chat/completions` | `Authorization: Bearer` | `data:` 行；`[DONE]`；`choices[0].delta.content` / `delta.reasoning_content`；末尾 `usage`（请求带 `stream_options.include_usage=true`，供应商不支持则忽略） |
| ANTHROPIC | AnthropicAdapter | `POST {baseUrl}/v1/messages` | `x-api-key` + `anthropic-version: 2023-06-01` | `message_start` / `content_block_delta`（`text_delta`、`thinking_delta`）/ `message_delta.usage.output_tokens` / `message_stop` |
| GEMINI | GeminiAdapter | `POST {baseUrl}/models/{model}:streamGenerateContent?alt=sse` | `x-goog-api-key` | `candidates[0].content.parts[].text`；`usageMetadata`；结束 `finishReason` |

- 模型列表：OpenAI/DeepSeek `GET /models`；Anthropic `GET /v1/models`；Gemini `GET /models`；不支持时返回 `AI_PROVIDER_BAD_RESPONSE` 并提示手工添加。
- 超时：连接 10 s，首包 30 s，流空闲 60 s，整体上限 300 s（均可在 `AppProperties` 调整）。
- 重试：仅在**尚未产生任何 delta** 且错误可重试（连接失败/超时/429/5xx）时重试 ≤2 次（退避 500 ms、1500 ms + 抖动）；流中断不自动重试，避免重复内容。429 尊重 `Retry-After`（上限 10 s）。
- 取消：`requestId → CancellationToken` 注册表；`cancel` 关闭底层流；SSE 发 `done(cancelled)`，消息 `CANCELLED`。
- 用量：供应商返回则记录；否则按 `ceil(字符数/4)` 估算并置 `usage_estimated=1`（V0.1 不引入 tokenizer）。
- 上下文装配：`systemPrompt(会话覆盖 > 模板 > 默认)` + 最近 `chat.contextMessageLimit`(默认 20) 条 `COMPLETED` 消息 + 当前问题；按字符预算 `model.context_window * 3` 截断最旧消息并记录日志；不静默超限。
- 提示词模板变量：`{{question}}`、`{{context}}`、`{{scene}}`；内置模板内容由 PRD/AI-INTEGRATION 文档给出完整文本。
- 凭据：由 `CredentialService` 在真正发请求前解析为内存字符串，用后不缓存明文（可缓存 ≤5 min 并支持失效）；不进入日志、不进入异常 message。

---

## 9. 安全基线

1. **API Key 生命周期**：明文只存在于 (a) 用户输入端 (b) Java 进程内存 (c) Windows Credential Manager（`CRED_TYPE_GENERIC`, `Persist=LOCAL_MACHINE`，target `InterviewCopilot:ai-provider:<providerCode>`，用户名 `interview-copilot`）。渲染进程/主进程/DB/日志均无明文；GET 接口仅返回 `hasCredential` 与 `keyHint`（末 4 位）。
2. **CredMan 实现**：Java + JNA 直接声明 advapi32 的 `CredReadW/CredWriteW/CredDeleteW/CredFree`（JNA 5.19.1 的 `jna-platform` 未内置 `WinCred`/`Advapi32Util.cred*`，故在 `WinCredApi` 中自声明等价绑定，依赖仍为 JNA）；写入失败时**默认不保存**，仅在用户明确确认后降级 DPAPI（`CryptProtectData`，用户级）写 `%APPDATA%\InterviewCopilot\secrets\<providerCode>.bin`，并在设置页持续展示"降级存储"状态（ADR-019）。启动时如 CredMan 不可用不阻塞应用，禁用保存并提示。
3. **本地 API 防护**：仅 127.0.0.1；32B 随机令牌每启动轮换；常量时间比较（`MessageDigest.isEqual`）；令牌不落盘、不写日志；CORS 允许 `http://localhost:5173`（dev）与 `Origin: null`（file:// prod），其余拒绝；无 CSRF token（本地无浏览器 cookie 会话，靠自定义头 + Origin 校验）。
4. **Electron 加固**：`contextIsolation:true`、`nodeIntegration:false`、`sandbox:true`、`webviewTag:false`、`webSecurity:true`；preload 仅暴露 §5 白名单；`setWindowOpenHandler` 一律 deny，外链走 `shell.openExternal`（仅 http/https 且非 file）；拦截 `will-navigate` 到非应用 origin；禁用 `remote` 模块。
5. **CSP**（生产通过 `session.defaultSession.webRequest.onHeadersReceived` 注入）：`default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self' data:; connect-src 'self' http://127.0.0.1:*; object-src 'none'; frame-src 'none'; base-uri 'none'`。开发模式放宽 `connect-src` 以支持 Vite HMR，但不得引入远程脚本。
6. **内容安全**：AI 输出必须先 `DOMPurify.sanitize` 再 `v-html`；禁止渲染远程图片（Markdown 图片默认转链接）；外链二次确认。防止 XSS 通过 AI 输出窃取本地令牌。
7. **敏感数据**：提示词/回答属用户隐私，默认不写日志（`privacy.logPromptContent=false`）；日志脱敏（`sk-...`、`Bearer ...`、`x-api-key` 值）；`ai_call_log` 不存内容。
8. **产品红线的安全落地**：不实现窗口对录屏/共享隐藏、不隐藏进程、不改窗口标题伪装、不注入其他进程；工具栏常显产品名与"AI 辅助"标识；悬浮窗用户可随时用快捷键显示/隐藏。
9. **供应链**：提交 lock 文件；`npm ci`；Maven 版本全部显式/托管；不引入来源不明的原生模块；安装包未签名，文档必须提示 SmartScreen 风险与本机安装校验方式。
10. **更新与卸载**：V0.1 无自动更新；卸载默认保留用户数据（`deleteAppDataOnUninstall=false`）并在卸载页说明。

---

## 10. 前端基线

- 技术：Vue 3 `<script setup>` + TS + Pinia + vue-router（hash）+ Element Plus（按需自动导入 `unplugin-vue-components`/`unplugin-auto-import`，Sprint 0 锁定） + Tailwind 3.4（`preflight:false` 避免与 Element Plus 冲突，保留自写 reset）+ markdown-it/highlight.js/DOMPurify。
- 页面：问答（会话列表 + 消息流 + 输入区 + 模型选择）、历史（搜索/置顶/归档/删除）、供应商与模型（CRUD、测试、同步模型、Key 掩码）、设置（主题、快捷键、悬浮窗透明度/置顶、隐私开关、数据目录/日志）、关于。
- 流式渲染：`useSseChat` 用 fetch 读取流，按 50 ms 或 24 字符批量 flush 到响应式变量；Markdown 增量渲染节流 80 ms；用户上滚时暂停自动滚动并显示"回到底部"。
- 复制：优先 `window.icp.clipboard.writeText`（Electron clipboard），失败降级 `navigator.clipboard`。
- 错误展示：统一 `ApiError` 映射为中文提示（`error-code` → 文案表放 shared 常量）；上游错误显示"供应商/错误码/重试"三要素；流错误保留已生成内容。
- 状态：仅业务数据经后端；窗口尺寸、悬浮窗位置存主进程 `window-state.json`；不使用 localStorage 保存任何密钥。
- 可访问性：快捷键可在设置中查看；关键操作有确认；悬浮窗始终可被用户感知（无"幽灵模式"）。

---

## 11. 构建与交付基线

- 根脚本：`npm run check:env`、`dev`、`build`、`build:server`、`build:jre`、`build:installer`、`test`、`test:server`、`test:desktop`、`lint`、`verify`。
- 脚本组合语义（ADR-020）：`build` **仅**执行 electron-vite 三端构建（main/preload/renderer）；`build:installer` = `build:server` → `build:jre` → `build` → electron-builder 一次成包；`dev` = 先构建后端 jar 再启动 electron-vite dev（见 §4）。`build:installer` 执行前必须清理 `apps/server/target/`、`build/`、`dist/`、`apps/desktop/out/`，保证从干净产物出包（可复现）。
- 后端构建：`mvn -f apps/server/pom.xml -DskipTests package` → `apps/server/target/interview-copilot-server-0.1.0.jar`。
- 内置 JRE：`jlink`（Temurin 21 的 jmods）构建最小运行时到 `build/jre`，模块：`java.base,java.logging,java.naming,java.management,java.sql,java.net.http,jdk.crypto.ec,jdk.unsupported,java.security.jgss,java.xml,java.desktop,java.instrument`；`--strip-debug --no-header-files --no-man-pages --compress=2`；产物需通过"用内置 java 启动 jar + /health 200"验证（TASK-012）。若 jlink 失败则回退复制完整 JRE 并在文档记录（安装包体积上升）。
- electron-builder：`appId=com.interviewcopilot.desktop`、`productName=Interview Copilot`、`artifactName=InterviewCopilot-${version}-${arch}-setup.${ext}`、NSIS 非一键安装、`perMachine=false`、允许改安装目录、桌面+开始菜单快捷方式、`deleteAppDataOnUninstall=false`；`extraResources` 映射 `server/app.jar` 与 `runtime/**`；`files` 仅 `out/**`；`asar:true`（主进程日志目录在 asar 外）。
- 未签名安装包：SmartScreen 提示属预期，DEPLOYMENT.md 必须写明；解决 winCodeSign/符号链接失败的方法（启用开发者模式或使用 `--config.win.signAndEditExecutable=false` 并接受图标/版本资源限制，首选前者）。
- 版本：`0.1.0`；`CHANGELOG.md` 遵循 Keep a Changelog；打包前版本号三处一致（root package.json、apps/desktop/package.json、apps/server/pom.xml）。
- 验收冒烟：安装 → 启动 → 主窗口显示 → `/health` UP → DB 迁移成功 → 配置供应商 Key → 提问流式回答 → 复制 → 历史持久化 → 悬浮窗/快捷键 → 退出无残留进程 → 卸载保留数据。

---

## 12. 任务编号与 Sprint 计划基线

编号：`TASK-001` 起三位递增；字段固定为：任务 ID、名称、需求描述、技术实现、前置依赖、修改文件、验收标准、测试用例、当前状态（TODO/IN_PROGRESS/BLOCKED/DONE）。

| Sprint | 任务范围 | 目标 |
|---|---|---|
| Sprint 0 | TASK-001 → TASK-014 | 仓库/环境/后端骨架/Flyway/Electron 骨架/托管 Java/打包骨架/冒烟 |
| Sprint 1 | TASK-015 → TASK-028 | 凭据管理、供应商与模型 CRUD、AI 适配器 + 测试桩、SSE 服务端、设置/提示词 |
| Sprint 2 | TASK-029 → TASK-042 | 问答 UI、Markdown/复制、历史会话、错误处理、单测/E2E 覆盖 |
| Sprint 3 | TASK-043 → TASK-056 | 悬浮窗、快捷键、托盘、主题、供应商 UI、性能与体验优化 |
| Sprint 4 | TASK-057 → TASK-064 | 打包与安装验证、测试收口、文档更新、CHANGELOG、用户使用说明、V0.1 验收 |

**Sprint 0 任务清单（固定，TASK-PLAN.md 必须逐条展开）**：

| ID | 名称 | 依赖 | 预估 |
|---|---|---|---|
| TASK-001 | 仓库初始化与 Monorepo 目录骨架（git init、目录、.gitignore/.editorconfig、README） | — | 1d |
| TASK-002 | 工程规范与协作约定（分支模型、提交规范、审查清单、文档索引） | 001 | 0.5d |
| TASK-003 | 根工作区与依赖锁定（npm workspaces、engines、.nvmrc、lock） | 001 | 0.5d |
| TASK-004 | 环境自检脚本 `scripts/check-env.ps1` | 001 | 0.5d |
| TASK-005 | 后端 Maven 骨架 + Spring Boot 启动 + `/health` | 003 | 1d |
| TASK-006 | 后端统一基础设施（ApiResponse/ErrorCode/异常处理/traceId/日志） | 005 | 1d |
| TASK-007 | SQLite + Flyway V1/V2 + MyBatis 接入 + 迁移测试 | 006 | 1.5d |
| TASK-008 | 本地令牌安全过滤器 + CORS | 005 | 0.5d |
| TASK-009 | Electron + Vue3 工程骨架（electron-vite、主窗口、preload 契约） | 003 | 1.5d |
| TASK-010 | 前端基础（Element Plus + Tailwind + 路由 + 布局 + 主题） | 009 | 1d |
| TASK-011 | Electron 托管 Java 服务（端口/令牌/启动/健康检查/优雅退出/崩溃恢复） | 005,008,009 | 1.5d |
| TASK-012 | 打包骨架（jar/JRE 构建脚本、electron-builder 配置、首次安装包） | 011 | 1.5d |
| TASK-013 | 冒烟脚本 `scripts/smoke.ps1` 与 `scripts/verify.ps1` | 011 | 0.5d |
| TASK-014 | Sprint 0 验收（安装→启动→健康→迁移→退出全链路） | 全部 | 0.5d |

---

## 13. 文档分工与写作约束（供撰写子任务执行）

| 文档 | 必须覆盖 | 关键约束 |
|---|---|---|
| PRD.md | 用户画像/场景/功能清单（FR 编号）/非功能需求/产品红线/验收标准/V0.1 范围 | 功能编号 `FR-xx`，与 TASK-PLAN 呼应；含授权场景声明 |
| ARCHITECTURE.md | 架构图（mermaid）、模块边界、依赖方向、数据流（问答/流式/启动/退出）、技术决策、扩展点、风险 | 与基线 §3/§4 一致；说明"为何不用微服务/云端" |
| DATABASE.md | 完整 DDL（V1/V2 原文级）、字段数据字典、索引、Flyway 策略、SQLite 约束与未来迁移 | SQL 必须可直接执行；表/列名与 §6 完全一致 |
| ER-DIAGRAM.md | mermaid ER 图、实体关系说明、基数、规划中实体（虚线/标注） | 与 DATABASE.md 字段一致 |
| API.md | 全部端点、请求/响应 JSON 示例、SSE 协议、错误码表、异常处理、鉴权、分页、幂等 | 与 §7 完全一致；每个端点给示例 |
| AI-INTEGRATION.md | 适配器接口/类图、三种协议细节、流式归一化、重试/超时/取消、用量、上下文装配、提示词模板全文、供应商接入指南 | 与 §8 一致；含接入新供应商步骤 |
| ELECTRON.md | 进程模型、启动/退出时序图、IPC 契约表、窗口/悬浮窗、快捷键、托盘、CSP、打包、目录结构 | 与 §4/§5/§11 一致 |
| SECURITY.md | 威胁模型（STRIDE 简表）、密钥生命周期、CredMan/DPAPI、令牌、CSP、日志脱敏、产品红线落地、供应链、漏洞处置 | 与 §9 一致；含安全验收清单 |
| DEVELOPMENT.md | 环境要求（引用实测表）、安装/启动步骤、目录说明、代码规范、分支/提交、调试、常见问题、测试命令 | 可直接照做；含 Windows 特有坑 |
| TEST-PLAN.md | 测试策略金字塔、单元/集成/E2E 用例表（ID：UT/IT/E2E-xxx）、覆盖率目标、Mock 策略、验收测试清单、缺陷分级 | 用例与验收标准可执行 |
| DEPLOYMENT.md | 构建流水线、JRE 打包、安装包结构、签名策略、安装/卸载/升级/回滚、数据目录、故障排查、发布检查单 | 与 §11 一致 |
| TASK-PLAN.md | TASK-001..TASK-064 全量任务（字段齐全）、依赖图/里程碑、Sprint 0 可直接开工清单、状态表 | ID/依赖与 §12 一致；Sprint 0 逐条展开验收标准与测试用例 |

写作要求：中文；专业、可执行、无空话；mermaid 图用 ` ```mermaid `；SQL 用 ` ```sql `；JSON 示例用 ` ```json `；文档头部含版本/日期/状态/关联文档；每篇末尾附"验收自检清单"（勾选项）。**禁止**：编造已完成的开发/测试结果；与基线冲突；擅自升级/替换技术栈；写入产品红线功能。

---

## 14. 决策记录（ADR）

| ADR | 决策 | 理由 | 影响 |
|---|---|---|---|
| ADR-001 | 使用 npm workspaces，不用 pnpm | 本机无 pnpm（corepack 可装但增加环境变量）；npm 11 原生支持 workspaces，Electron 打包链路成熟 | 根 `package.json` 声明 workspaces；CI 用 `npm ci` |
| ADR-002 | TypeScript 锁 5.9.3，不升 7.0.2 | typescript-eslint 8.74 要求 `typescript <6.1.0`；vue-tsc 生态按 5.x 验证 | 升级 TS 7 需等 typescript-eslint 9 + vue-tsc 适配，列入后续技术债 |
| ADR-003 | Tailwind CSS 3.4.19，不用 v4 | Element Plus 与 Tailwind v4 preflight/层叠存在已知冲突风险；V0.1 求稳 | 后续单独评估 v4 迁移 |
| ADR-004 | Flyway 用 Boot 托管的 11.7.2 + flyway-core | 实测 flyway-core 11.7.2 已内置 SQLite 支持类，无需额外模块；Boot 自动配置兼容 | 不覆盖 Flyway 版本 |
| ADR-005 | MyBatis starter 3.0.5 | 4.x 面向 Spring Boot 4；技术方案限定 Boot 3.x | 锁 3.0.x |
| ADR-006 | 凭据由 Java 侧经 JNA 写 Windows Credential Manager | 本机无 VS Build Tools，避免 Node 原生模块；密钥只在消费进程（Java）内解密，暴露面最小 | 渲染/主进程永不接触明文 Key |
| ADR-007 | SSE 客户端用 fetch + ReadableStream | EventSource 不支持 POST/自定义头/AbortController | 前端实现 `sse-parser.ts` 并单测 |
| ADR-008 | AI 适配器使用 Java 21 `HttpClient`（非 WebFlux） | 与 Spring MVC/MyBatis 阻塞栈一致；不引入响应式复杂度；支持流式 `ofLines` | 适配器用异步回调 + 虚拟线程 |
| ADR-009 | Hikari 连接池 max=1 | SQLite 单写者；避免 SQLITE_BUSY；本地单用户足够 | 长事务禁止；查询需快 |
| ADR-010 | 内置 JRE 用 jlink 裁剪 | 安装包体积（约 60 MB vs 180 MB）；Temurin 含 jmods | 需验证模块完整性，失败回退完整 JRE |
| ADR-011 | V0.1 安装包不签名 | 无代码签名证书；签名属后续发布工程 | SmartScreen 提示需在文档说明 |
| ADR-012 | 设置分域：业务设置在后端 `app_setting`，窗口几何在主进程 `window-state.json` | 后端为业务唯一事实源；窗口状态需在服务就绪前可用 | 两类配置分别读写 |
| ADR-013 | 内置供应商全部可编辑、可禁用；Key 按 provider 粒度 | 多供应商/多模型统一管理 | 自定义兼容端点用 `openai-compatible` 行 |
| ADR-014 | SQLite WAL + busy_timeout=5000 + synchronous=NORMAL | 读写并发与崩溃安全折中 | 备份/迁移文档需说明 WAL 文件 |
| ADR-015 | V0.1 不做截屏/OCR/知识库/模拟面试 | 产品红线 + 范围控制 | 表结构与接口预留规划 |
| ADR-016 | ESLint 9.39.5（非 10.16） | 兼容 typescript-eslint 与 eslint-plugin-vue 的成熟组合 | 升级需整体验证 |
| ADR-017 | 后端进程每次重启（含崩溃恢复）重新执行端口探测并重新生成 32B 令牌；渲染层收到 `READY` 事件后重新调用 `icp:backend:get-endpoint` 刷新 `apiBase/token` | 令牌不跨进程生命周期复用，缩小泄漏窗口；与"每启动轮换"一致 | ELECTRON.md / SECURITY.md 已按此对齐 |
| ADR-018 | 供应商端点生产仅允许 `https://`；仅当 `ICP_ENV=dev` 且目标为 loopback（127.0.0.1/localhost）的测试桩允许 `http://`，生产构建不得存在该分支 | 防止 API Key 经明文 HTTP 传输；自建局域网端点需自行提供 HTTPS | AI-INTEGRATION.md / SECURITY.md 已按此对齐 |
| ADR-019 | CredMan 写入失败时默认不保存；仅在用户明确确认后降级 DPAPI，并在设置页持续展示"降级存储"状态 | 降低静默降级带来的密钥保护弱化风险 | SECURITY.md / AI-INTEGRATION.md 已按此对齐 |

---

## 15. 一致性检查清单（供审查子任务逐项核验）

1. 端口 18765（+10 回退）、`/api/v1`、`X-ICP-Token`、`ICP_*` 环境变量在各文档一致。
2. DB 文件名、表名/列名、迁移文件名、WAL/连接池参数在 DATABASE/ER/ARCHITECTURE/API 一致。
3. 错误码枚举在 API/AI/PRD/TEST-PLAN 一致且无新增未登记项。
4. SSE 事件名与字段在 API/AI/ELECTRON/TEST-PLAN 一致（start/delta/reasoning/usage/done/error）。
5. IPC 通道名与 preload API 在 ELECTRON/SECURITY/DEVELOPMENT 一致。
6. 窗口名、路由、快捷键默认值、设置键名在各文档一致。
7. 供应商 code/base_url/protocol 与 AI-INTEGRATION/PRD/API 一致。
8. 版本矩阵（含 TS 5.9.3、Tailwind 3.4.19、Flyway 11.7.2、MyBatis 3.0.5、Boot 3.5.16）在 ARCHITECTURE/DEVELOPMENT/DEPLOYMENT/TEST-PLAN 一致。
9. TASK ID、依赖、Sprint 划分在 TASK-PLAN/TEST-PLAN/DEVELOPMENT 一致；Sprint 0 = TASK-001..014。
10. 产品红线在 PRD/SECURITY/ELECTRON/ARCHITECTURE 均有明确表述且无违规功能描述。
11. 路径（`%APPDATA%\InterviewCopilot`、`data/interview-copilot.db`）与打包产物名一致。
12. 每个文档均包含：功能/边界/异常/验收；TASK-PLAN 每个任务字段齐全。
