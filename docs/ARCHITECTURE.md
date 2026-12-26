# Interview Copilot 架构设计

> **V0.2 增量（2026-12-26）**：本文主体仍描述 V0.1 契约（已冻结的 V0.1 基线/交付文档）；V0.2 新增的数据表、API、错误码、权限与隐私变化见 [V0.2-IMPLEMENTATION.md](./V0.2-IMPLEMENTATION.md) 与 ADR-021～026。


> 本文档描述 Interview Copilot V0.1 的总体架构、模块边界、关键时序、数据流、技术选型、扩展点、质量属性与部署形态。
> 本文档的全部事实（端口、路径、标识、版本、表结构、错误码、IPC 通道）以 `docs/_design-baseline.md`（v0.1.0 基线）为唯一事实来源；如有表述差异，以基线为准。

| 项 | 内容 |
|---|---|
| 文档编号 | ARCH-001 |
| 文档版本 | v0.1.0 |
| 对应产品版本 | 0.1.0 |
| 日期 | 2026-11-30 |
| 状态 | 待评审确认 |
| 维护人 | 技术负责人（Lead） |
| 事实来源 | `docs/_design-baseline.md`（v0.1.0 基线，558 行） |
| 适用范围 | 目标平台 Windows 10 21H2+ / Windows 11 x64（项目首发要求）；当前实测环境为 Windows 11 x64，Windows 10 兼容性验证列入 `docs/TEST-PLAN.md` 兼容性矩阵，实测前不得宣称已验证。V0.1 功能：问答/历史/供应商与模型/设置/悬浮窗 |
| 读者 | 后端、前端、测试、交付工程师与架构评审人 |
| 写作约束 | 不虚构已完成状态；未覆盖细节以 `> 设计补充：` 标注；与基线冲突时以基线为准 |

## 关联文档

文档矩阵按基线 §13 分工执行，以下文档与本文件并行撰写，内容以基线为共同锚点。

| 文档 | 与本文件的关系 | 引用方式 |
|---|---|---|
| `docs/_design-baseline.md` | 唯一事实来源（内部，不对外交付） | 全部具体标识逐字取自本文件 |
| `docs/PRD.md` | 产品目标、FR 编号、产品红线 | 架构目标与红线约束对齐 |
| `docs/DATABASE.md` | 完整 DDL、字段字典、Flyway 策略 | 本文 §5.3/§7.5 引用表清单，不重复 DDL |
| `docs/ER-DIAGRAM.md` | 实体关系与基数 | 本文仅描述数据所有权 |
| `docs/API.md` | 全部端点、SSE 协议、错误码表 | 本文 §4.2/§7.4 引用端点与事件名 |
| `docs/AI-INTEGRATION.md` | 适配器实现、协议细节、提示词全文 | 本文 §3.4/§7.1 定义模块边界 |
| `docs/ELECTRON.md` | 进程模型、IPC 契约、窗口/托盘/CSP | 本文 §3.2/§4 定义架构视图 |
| `docs/SECURITY.md` | 威胁模型（STRIDE）、密钥生命周期 | 本文 §8.3 只做架构级引用 |
| `docs/DEVELOPMENT.md` | 环境搭建、代码规范、调试与测试命令 | 本文 §6.2 版本矩阵为权威来源之一 |
| `docs/TEST-PLAN.md` | 测试策略、用例编号、覆盖率目标 | 本文 §8.5 定义测试接缝 |
| `docs/DEPLOYMENT.md` | 构建流水线、安装包目录、发布检查单 | 本文 §9 为架构视图，细节以 DEPLOYMENT 为准 |
| `docs/TASK-PLAN.md` | TASK-001..TASK-064、Sprint 划分 | 本文 §9.5 引用构建任务编号 |
| `CHANGELOG.md` | 版本变更记录 | 架构变更须同步登记 |

> 阅读顺序建议：先读本文 §1、§2 建立整体认知，再按角色阅读 §3（模块）或 §4（时序），最后以 §11 一致性检查表做评审核对。

> 引用约定：`基线 §x` 指 `docs/_design-baseline.md` 的对应条款，`本文 §x` 或 `§x（本文）` 指本文件；正文中未加"基线"前缀的 `§x` 默认指本文，跨文档引用一律带文档名/编号前缀（如 `PRD §3.2`、`TEST-PLAN NFR-PERF-01`）。

---

## 1. 架构目标与原则

### 1.1 架构目标

| 目标 | 含义 | 可验证判据 |
|---|---|---|
| 本地优先 | 除用户显式配置的外部 AI 供应商调用外，全部业务在本机完成；无账号、无云同步、无遥测上报 | 断网时应用可启动、可浏览历史、可管理供应商；仅问答返回 `AI_PROVIDER_CONNECT_FAILED` |
| 模块化单体 | 后端是一个 Spring Boot 进程，但按业务模块分包，模块间以接口和单向依赖隔离 | 包依赖检查无环；`ai` 不依赖 `chat`；Controller 不直接访问 Mapper |
| 进程隔离 | UI（Electron）与业务/密钥（Java）运行在不同进程，权限与崩溃域分离 | 渲染进程无 Node 能力；明文 Key 与 SQLite 句柄只在 Java 进程内 |
| 单一事实源 | 业务数据以 Java + SQLite 为唯一权威；窗口几何等前置状态由主进程持有；文档以基线为唯一来源 | 同一数据只有一处权威写入者（§5.3 矩阵） |
| 可测试 | 每个边界都有可替换接缝：AI 适配器接口、HTTP 契约、IPC 契约、Flyway 迁移 | 单测无需外网；E2E 可驱动 Electron；迁移可重复执行 |
| 可扩展 | 新供应商、新场景、新 IPC、新表在既有边界内扩展，不推翻架构 | 按 §7 扩展点清单可在不改动既有模块内部的前提下增量实现 |

### 1.2 核心原则

1. **P1 本机即信任边界的最小化**：应用只服务本机单一用户；服务端仅绑定 `127.0.0.1`，监听端口默认 **18765**（占用时依次尝试 **18766–18774**，最多 10 次），不对外提供任何网络服务。
2. **P2 一个 Java 进程 = 一个后端**：所有业务、数据访问、凭据读写、AI 调用都在同一 JVM 内，避免分布式事务与跨进程一致性问题。
3. **P3 进程间仅两条通道**：Electron 主进程 ↔ 渲染进程走 preload 白名单 IPC（`window.icp`）；渲染进程 ↔ Java 走 HTTP/SSE（`http://127.0.0.1:<port>/api/v1`）。禁止其他隐式通道（如共享文件传业务数据）。
4. **P4 权威数据只有一份**：业务设置与业务数据在 SQLite（`app_setting` 及各业务表）；窗口尺寸与悬浮窗位置在主进程 `window-state.json`（ADR-012）；令牌只在主进程内存中生存。任何"双写"都是缺陷。
5. **P5 依赖单向**：跨层 `controller → service → repository`；跨模块只允许声明的方向（§3.5），禁止反向依赖与循环依赖。
6. **P6 显式失败**：错误码为稳定枚举（`ErrorCode`），失败必须可见——Flyway 迁移失败则应用拒绝启动（`DB_MIGRATION_FAILED`），Java 崩溃必须弹窗并落盘日志，流式错误保留已生成内容，不静默吞异常。
7. **P7 契约先行**：IPC 通道名、请求/响应 DTO、常量放 `packages/shared`（`ipc.ts`、`api.ts`、`constants.ts`），前后端各自引用同一份类型定义。
8. **P8 隐私默认关闭**：提示词与回答默认不写日志（`privacy.logPromptContent=false`）；`ai_call_log` 不记录内容；渲染进程、主进程、SQLite、日志中均无明文 API Key。

### 1.3 明确不采用的架构

#### 1.3.1 不采用微服务

**判断**：V0.1 是单机、单用户、离线可用的桌面应用，后端只有"一个业务进程 + 一个 SQLite 文件"。

| 维度 | 微服务方案 | 本项目实际需要 |
|---|---|---|
| 部署单元 | 多个进程/容器 + 注册中心/网关 | 一个 `java.exe -jar app.jar`，由 Electron 主进程托管 |
| 数据一致性 | 分布式事务或最终一致 | 单库事务 + SQLite WAL 即足够 |
| 故障面 | 网络分区、服务发现、链路追踪基建 | 只需进程级健康检查与重启 |
| 运维成本 | 需要容器编排与监控平台 | 用户双击安装包即用，无运维 |
| 安全边界 | 服务间鉴权 | 只有"本机进程 ↔ 本机进程"一条边界 |

**代价与保留**：模块化单体要求更严格的包依赖纪律（用 §3.5 规则与 §10.4 适应度检查补偿）。若未来出现多端同步、团队规模扩大、单机资源不足等情况，再评估拆分；拆分点已预埋在模块边界（`chat`/`ai`/`provider` 各自独立）。**V0.1 不做微服务。**

#### 1.3.2 不采用云端业务服务器

**判断**：产品边界是"面试方明确允许下的本地 AI 辅助"，且 V0.1 明确排除账号体系与云同步（基线 §0 非目标）。

- **隐私**：提示词、回答、简历片段属高敏感数据。一旦上云，就产生数据留存、跨境传输、合规与泄露责任；本地化把数据面缩到"用户机器 + 用户自己选择且已付费的 AI 供应商"。
- **可用性**：面试场景对延迟与可用性敏感；本地 Java 服务无公网依赖，避免"服务端挂了不能用"。
- **成本与合规**：无服务器与带宽成本；无账号体系即无个人信息收集面。
- **边界**：仅**用户配置的外部 AI 供应商**经 HTTPS 出站（OpenAI/DeepSeek/Anthropic/Gemini/自定义兼容端点），这是唯一的外部依赖，且用户知情可选。
- **保留**：未来若需云同步，只能以"用户显式开启的加密备份"形态出现，且须重新评审产品红线，不作为本文档的既定扩展。

#### 1.3.3 不采用微前端

**判断**：单仓库、单团队、单宿主（Electron 一个渲染进程 + 两个窗口）、共享同一套 Pinia 与会话状态。

- 微前端解决的是"多团队独立发布、技术栈异构"的组织问题；本项目只有一个前端团队，引入 qiankun/Module Federation 只会增加运行时加载、样式隔离、共享依赖版本冲突与调试成本。
- 渲染进程是**本地 file:// 资源 + 严格 CSP**（`script-src 'self'`），远程/动态子应用与安全基线冲突。
- 前端按 `views / components / stores / services / composables` 分层即可满足内聚；跨窗口复用通过共享组件与共享 store 实现，而不是子应用。

### 1.4 架构约束与环境基线（不可违反）

| 约束 | 来源 | 架构影响 |
|---|---|---|
| 目标平台（项目首发要求） | PRD §4.5/§6.3 G8（非基线约束） | 目标平台 Windows 10 21H2+ / Windows 11 x64；当前实测环境为 Windows 11 x64；Windows 10 兼容性验证列入 TEST-PLAN 兼容性矩阵，实测前不得宣称已验证。实现依赖 Windows 专项能力：Credential Manager（JNA）、NSIS、`taskkill`、`%APPDATA%` 路径 |
| 无 VS Build Tools / Windows SDK | 基线 §1 | 禁止任何需要本地编译的 Node 原生模块；凭据用 JNA（自带 win32 原生库） |
| 无 pnpm | 基线 §1 | 使用 npm workspaces（ADR-001），提交 `package-lock.json` |
| 无代码签名证书 | 基线 §1/ADR-011 | 安装包不签名，SmartScreen 提示为预期行为，文档必须说明 |
| JDK 21（Temurin 21.0.12.1） | 基线 §1 | 使用虚拟线程、`HttpClient`、sealed interface；`maven.compiler.release=21` |
| 网络仅能访问 npm/Maven 仓库 | 基线 §1 | 构建期可拉依赖；运行期只允许到用户配置的 AI 供应商 HTTPS |
| 产品红线（禁止隐藏/欺骗/规避监考） | 基线 §0 | 绝不实现 `setContentProtection`、进程注入、OCR 截屏、键鼠模拟、窗口伪装 |
| V0.1 单机单用户 | 基线 §0 | 无需多租户、权限模型、并发写优化；SQLite 单写者足够 |

### 1.5 架构决策索引

完整 ADR 见 §6.1（ADR-001..ADR-019）。与架构形态强相关的六条：ADR-006（凭据由 Java 侧经 JNA 写 CredMan）、ADR-008（Java 21 `HttpClient` 而非 WebFlux）、ADR-009（Hikari `maximum-pool-size=1`）、ADR-012（设置分域）、ADR-017（崩溃恢复重新探测端口/令牌）、ADR-019（CredMan 失败默认不保存，明确确认后才降级 DPAPI）。

---

## 2. 系统上下文与容器

### 2.1 系统上下文图（C4 Level 1）

```mermaid
flowchart TB
  U["用户（求职者 / 面试者）"]
  IC["Interview Copilot 桌面应用<br/>Windows 10 21H2+ / Windows 11 x64 · 本地安装"]
  AI["外部 AI 供应商<br/>OpenAI / DeepSeek / Anthropic / Gemini / 自定义兼容端点"]
  OS["Windows 操作系统服务<br/>Credential Manager / DPAPI / 文件系统 / 进程管理"]
  PKG["NSIS 安装包<br/>InterviewCopilot-0.1.0-x64-setup.exe"]

  U -->|"提问、查看历史、配置供应商与快捷键"| IC
  IC -->|"HTTPS 出站（用户配置的 Base URL）"| AI
  IC -->|"JNA 读写凭据；读写 %APPDATA%\InterviewCopilot；spawn java.exe"| OS
  PKG -.->|"安装/卸载"| IC
  U -.->|"双击安装"| PKG
```

**外部系统说明**：

- **外部 AI 供应商**：唯一的业务外部依赖。协议限定为 `OPENAI_COMPATIBLE`、`ANTHROPIC`、`GEMINI` 三类；`base_url` 由用户可编辑（内置 5 家，其中 `openai-compatible` 供自定义端点）。调用经 HTTPS，超时与重试受 §8.1 约束。
- **Windows Credential Manager / DPAPI**：API Key 的唯一持久化位置。Java 进程通过 JNA `Advapi32Util.credRead/credWrite/credDelete` 访问；CredMan 写入失败时默认不保存，仅在用户明确确认后降级 DPAPI 加密文件（ADR-019）。
- **文件系统**：SQLite 数据库、日志、窗口状态；数据目录生产为 `%APPDATA%\InterviewCopilot`，开发为 `%APPDATA%\InterviewCopilot-dev`。

### 2.2 容器图（C4 Level 2）

```mermaid
flowchart TB
  subgraph HOST["本机（Windows 10 21H2+ / Windows 11 x64）"]
    subgraph APP["Interview Copilot 桌面应用（Electron）"]
      MAIN["Electron 主进程<br/>Node 24 · 单实例锁 · 端口/令牌 · Java 托管<br/>窗口管理 · 全局快捷键 · 托盘 · 日志(main.log)"]
      PRE["preload<br/>contextBridge 白名单 window.icp"]
      REN["渲染进程<br/>Vue 3 + Pinia + Element Plus<br/>主窗口 / 悬浮窗（sandbox:true）"]
    end
    JAVA["Java 21 Spring Boot 服务<br/>127.0.0.1:18765 · /api/v1<br/>Tomcat + MyBatis + Flyway + JNA"]
    DB[("SQLite 3<br/>data/interview-copilot.db<br/>WAL · 单写者")]
    CRED[("Windows Credential Manager<br/>InterviewCopilot:ai-provider:{providerCode}")]
    FS["数据目录<br/>%APPDATA%\InterviewCopilot<br/>logs/ · window-state.json · secrets/"]
  end
  AI["外部 AI 供应商（HTTPS）"]
  NSIS["NSIS 安装包<br/>app.asar + server/app.jar + runtime(JRE)"]

  MAIN -->|"spawn java.exe -jar app.jar<br/>env: ICP_DATA_DIR/ICP_PORT/ICP_LOCAL_TOKEN/ICP_LOG_DIR/ICP_ENV"| JAVA
  MAIN -->|"健康轮询 GET /api/v1/health（250 ms，≤45 s）"| JAVA
  MAIN -->|"POST /api/v1/admin/shutdown（退出）"| JAVA
  PRE -->|"contextBridge（白名单方法）"| REN
  REN -->|"ipcRenderer.invoke / on"| PRE
  MAIN -->|"IPC 事件 icp:event:backend-status"| PRE
  REN -->|"HTTP /api/v1 + X-ICP-Token"| JAVA
  REN -->|"POST /api/v1/chat/completions（text/event-stream）"| JAVA
  JAVA -->|"MyBatis / JDBC"| DB
  JAVA -->|"JNA Advapi32 / DPAPI"| CRED
  JAVA -->|"日志 server.log"| FS
  MAIN -->|"electron-log main.log / window-state.json"| FS
  JAVA -->|"HTTPS（AI_PROVIDER_* 错误码归一化）"| AI
  NSIS -.->|"安装后展开"| APP
```

### 2.3 容器清单

| 容器 | 技术 | 主要职责 | 对外接口 | 信任级别 |
|---|---|---|---|---|
| Electron 主进程 | Electron 45.5.0（内置 Node 24 / Chromium） | 单实例锁、数据目录解析、端口选择、令牌生成、Java spawn/健康检查/优雅退出/崩溃重启、窗口与托盘、全局快捷键、CSP 注入、`main.log` | 对 Java：进程与 HTTP；对渲染进程：IPC handler；对 OS：文件/进程/注册表（间接） | 高（可操作本机），但不持有明文 Key |
| preload | Electron preload（`sandbox:true`） | 用 `contextBridge` 暴露**白名单** `window.icp` 方法；不暴露 `ipcRenderer` 原始对象 | `window.icp.*`（§3.7） | 中（桥接层，最小逻辑） |
| 渲染进程 | Vue 3 `<script setup>` + TS + Pinia + Element Plus + Tailwind 3.4 | UI 渲染、SSE 解析、Markdown 安全渲染、状态展示、表单交互 | 无直接系统权限；经 IPC 或 HTTP 访问能力 | 低（按不可信内容处理 AI 输出） |
| Java 服务 | Java 21 + Spring Boot 3.5.16（Tomcat，`server.address=127.0.0.1`） | 业务逻辑、数据访问、Flyway 迁移、凭据加解密、AI 适配与流式转发、设置与提示词 | `/api/v1/**`（除 `GET /health` 外均需 `X-ICP-Token`） | 高（业务与密钥的唯一持有者） |
| SQLite | SQLite 3（`sqlite-jdbc` 3.49.1.0，WAL） | 会话/消息/供应商/模型/提示词/设置/调用日志持久化 | 仅 Java 进程内 JDBC | 高（用户隐私数据） |
| Windows Credential Manager | Windows API（JNA 5.19.1） | API Key 持久化（`CRED_TYPE_GENERIC`，`Persist=LOCAL_MACHINE`） | 仅 Java 进程内 JNA 调用 | 高（系统级凭据存储） |
| 外部 AI 供应商 | HTTPS REST + SSE | 模型推理 | 出站 `https://<base_url>` | 外部不可信（响应必须校验与归一化） |
| NSIS 安装包 | electron-builder 26.18.0 + NSIS | 交付 `app.asar`、`server/app.jar`、`runtime/`（jlink JRE） | 安装/卸载 | 交付物（未签名，ADR-011） |

### 2.4 网络与端口边界

| 连接 | 方向 | 地址/端口 | 鉴权 | 备注 |
|---|---|---|---|---|
| 渲染进程 → Java | 本机回环 | `http://127.0.0.1:<port>/api/v1`，默认 **18765**，回退 **18766–18774** | `X-ICP-Token`（除 `GET /health`） | 端口由主进程选定后经 `ICP_PORT` 注入 |
| 主进程 → Java 健康检查 | 本机回环 | `GET /api/v1/health` | 公开（仅用于就绪探测） | 间隔 250 ms，超时 45 s |
| Java → 外部 AI 供应商 | 出站 HTTPS | 用户配置的 `base_url` | 供应商协议鉴权（`Authorization: Bearer` / `x-api-key` / `x-goog-api-key`） | 唯一外部网络依赖 |
| 渲染进程 → 主进程 | 进程内 IPC | `icp:*` 通道 | Electron contextBridge 白名单 | 无网络暴露 |
| 其他入站 | — | — | — | **全部禁止**：无监听公网地址、无本地 HTTP 服务对外、无远程调试端口（生产） |

**主进程 → Java 环境变量**（启动 Java 时注入）：

| 环境变量 | 必填 | 说明 |
|---|---|---|
| `ICP_DATA_DIR` | 是 | 数据目录（生产 `%APPDATA%\InterviewCopilot`，开发 `%APPDATA%\InterviewCopilot-dev`） |
| `ICP_PORT` | 是 | 主进程选定的端口（默认 18765，回退 18766–18774） |
| `ICP_LOCAL_TOKEN` | 是 | `crypto.randomBytes(32).toString('hex')` 生成的令牌，仅内存传递、不落盘 |
| `ICP_LOG_DIR` | 否 | 日志目录（未提供时由 Java 在数据目录下推导） |
| `ICP_ENV` | 否 | 可选，缺省 `prod`；`dev` 时放宽日志级别与开发期行为（与 PRD FR-007 一致） |
| `ICP_JAVA_BIN` | 否 | 仅开发/测试用于覆盖 `java` 可执行文件路径 |

> 设计补充：`ICP_LOG_DIR` 与 `ICP_ENV` 均由 Java 侧兜底（缺省 `ICP_LOG_DIR=<ICP_DATA_DIR>\logs`、`ICP_ENV=prod`），与上表"可选"一致；主进程启动时仍显式传递，避免两侧默认值漂移。

> 设计补充：端口选择的实现建议为"先尝试 `net.createServer().listen(port, '127.0.0.1')` 探测可用性，成功后立即释放并记录，再交给 Java 绑定"，以缩小竞态窗口；最终绑定失败由 Java 启动失败路径处理（记录 `logs/server.log`，主进程弹窗）。此细节不改变基线的端口序列。

---

## 3. 模块边界

### 3.1 仓库与工作区

```text
interview-copilot/                      # 仓库根 = C:\Users\Lenovo\Desktop\ms
├─ package.json                         # 私有根包，workspaces: ["apps/*", "packages/*"]
├─ apps/
│  ├─ desktop/                          # @interview-copilot/desktop（Electron + Vue 3）
│  └─ server/                           # interview-copilot-server（Spring Boot，groupId com.interviewcopilot）
├─ packages/
│  └─ shared/                           # @interview-copilot/shared（IPC 契约、API DTO 类型、常量）
├─ scripts/                             # check-env / build-server / build-jre / build-installer / verify / smoke
├─ docs/                                # 12 份交付文档 + 一致性报告（本目录）
└─ dist/                                # 构建产物（gitignore）
```

| 工作区 | 包名/坐标 | 构建工具 | 产物 |
|---|---|---|---|
| `apps/desktop` | `@interview-copilot/desktop` | electron-vite 6.0.0 + electron-builder 26.18.0 | `out/**` → `app.asar` → NSIS 安装包 |
| `apps/server` | `com.interviewcopilot:interview-copilot-server:0.1.0`（主类 `com.interviewcopilot.InterviewCopilotApplication`） | Maven 3.10.0 + Maven Wrapper | `apps/server/target/interview-copilot-server-0.1.0.jar` |
| `packages/shared` | `@interview-copilot/shared` | TypeScript（无运行时依赖） | 类型与常量，被 desktop 引用 |
| 根工作区 | 私有根包 | npm workspaces（ADR-001） | 统一脚本与锁文件 |

### 3.2 前端：主进程模块边界

| 模块 | 路径 | 职责 | 对外接口 | 禁止 |
|---|---|---|---|---|
| 主进程入口 | `electron/main/index.ts` | 应用生命周期编排：单实例锁 → 数据目录 → 端口 → 令牌 → spawn Java → 显示独立本地 splash → 健康检查 → 就绪后创建主窗口并销毁 splash → 快捷键 → 托盘；`before-quit` 拦截 | 无（入口） | 不承载业务规则、不直接读业务 DB |
| 窗口 | `electron/main/windows/{main-window.ts,floating-window.ts,tray.ts}` | 主窗口（1280×820，最小 1024×680，frameless 自绘标题栏）；悬浮窗（520×420，范围 380×260–900×720，alwaysOnTop、可拖拽、关闭即隐藏）；启动画面为独立本地 splash `BrowserWindow`（健康就绪前显示，就绪后销毁，不加载远程内容）；托盘菜单 | 由 IPC `window.*` 调用 | 不启用 `setContentProtection`（产品红线）；不加载远程内容 |
| 后端托管 | `electron/main/backend/{java-process.ts,port-picker.ts,token.ts,health.ts,backend-client.ts}` | spawn `java.exe -jar app.jar`；端口选择；32B 令牌生成；健康轮询；崩溃重启（≤3 次，退避 2 s/5 s/10 s）；退出时 `POST /api/v1/admin/shutdown` + `taskkill /PID <pid> /T /F` | 向 IPC 层提供 `{apiBase, token, status}` 与状态事件 | 不写业务数据；不持久化令牌 |
| IPC | `electron/main/ipc/{index.ts,app.ts,backend.ts,window.ts,shortcut.ts,clipboard.ts}` | 注册 `ipcMain.handle/on`；参数校验；按域拆分；统一错误包装 | `window.icp` 白名单方法 | 不暴露任意文件/进程能力；不转发未校验参数 |
| 安全 | `electron/main/security/{csp.ts,navigation.ts}` | 注入 CSP；拦截 `will-navigate`；`setWindowOpenHandler` 一律 deny；外链走 `shell.openExternal`（仅 http/https 且非 file） | 应用到 `session.defaultSession` | 不放宽 `script-src`；不引入远程脚本 |
| 状态 | `electron/main/store/window-state.ts` | 主窗口/悬浮窗几何持久化到 `window-state.json`（服务就绪前即可用，ADR-012） | 窗口模块读写 | 不存业务设置与密钥 |

**preload 边界**：`electron/preload/index.ts` 仅用 `contextBridge.exposeInMainWorld('icp', ...)` 暴露 §3.7 表格中的方法/事件订阅；不暴露 `ipcRenderer`、`require`、`process` 原始对象。渲染进程按"无 Node 能力"设计。

### 3.3 前端：渲染进程分层

| 层 | 路径 | 职责 | 依赖方向 |
|---|---|---|---|
| 入口/路由 | `src/main.ts`、`src/App.vue`、`src/router/index.ts`（hash） | 应用挂载；路由 `/`、`/history`、`/providers`、`/settings`、`/about`、`/floating` | 依赖 layouts/views |
| 布局 | `src/layouts/{MainLayout.vue,FloatingLayout.vue}` | 主窗口壳（侧边栏/标题栏）与悬浮窗壳 | 依赖 components |
| 视图 | `src/views/{ChatView,HistoryView,ProvidersView,SettingsView,AboutView,FloatingView}.vue` | 页面级编排与交互 | 依赖 stores/services/composables/components |
| 组件 | `src/components/{chat,provider,common}/` | 展示型与受控交互组件（消息气泡、Markdown、模型选择器、表单） | 只依赖 props/emit 与公共工具，**不直接发 HTTP** |
| 状态 | `src/stores/{session.ts,provider.ts,settings.ts,ui.ts}` | Pinia：会话/消息视图状态、供应商与模型缓存、设置视图、UI 瞬态（侧栏、滚动、加载） | 依赖 services；不直接访问 IPC 以外系统能力 |
| 服务 | `src/services/{http.ts,sse-parser.ts,chat-api.ts,provider-api.ts,settings-api.ts}` | `http.ts` 统一封装 `baseUrl + X-ICP-Token + ApiError`；`sse-parser.ts` 用 `fetch + ReadableStream` 解析 SSE（ADR-007）；各 `*-api.ts` 为端点薄封装 | 依赖 shared 类型与 `window.icp` |
| 组合式 | `src/composables/{useSseChat.ts,useMarkdown.ts,useAutoScroll.ts}` | 流式问答编排（批量 flush、取消）、Markdown 渲染与 DOMPurify 清洗、自动滚动策略 | 依赖 services/stores |
| 样式/类型 | `src/styles/{tailwind.css,element-theme.css}`、`src/types/` | Tailwind 3.4（`preflight:false`）与 Element Plus 主题；前端类型引用 shared | — |

### 3.4 后端模块边界（模块化单体）

包根 `com.interviewcopilot`，主类 `InterviewCopilotApplication`。MyBatis Mapper 接口放各模块 `repository` 包，XML 放 `src/main/resources/mapper/<module>/*.xml`，`@MapperScan("com.interviewcopilot")`（按 `@Mapper` 注解）。

| 模块 | 包 | 职责 | 对外接口 | 允许依赖 | 禁止 |
|---|---|---|---|---|---|
| 公共 | `common/{api,config,error,logging,util}` | `ApiResponse`/`PageResult`/`ErrorCode`/`GlobalExceptionHandler`/`TraceIdFilter`/`AppProperties`/工具 | 被所有模块使用的横切类型与过滤器 | 仅 JDK/Spring/Jackson | 不依赖任何业务模块；不写业务 SQL |
| 安全 | `security/{LocalTokenFilter,LocalTokenService}` | `X-ICP-Token` 常量时间校验（`MessageDigest.isEqual`）、CORS 允许列表、`/health` 放行 | Servlet Filter；`LocalTokenService` 校验接口 | `common` | 不依赖业务模块；不打印令牌 |
| 凭据 | `security/credential/{CredentialService,WindowsCredentialManager,DpapiFallback,MaskUtil}` | Key 写入/读取/删除；CredMan 主路径；写入失败默认不保存，用户明确确认后才降级 DPAPI（ADR-019）；掩码（末 4 位）；明文只在内存短暂存在 | `CredentialService`：`write/read/delete/hasCredential/mask` | `common`、JNA | 不把明文返回给 Controller/日志/DTO；不缓存明文超期（≤5 min 可缓存并支持失效）；不静默降级 |
| 供应商 | `provider/{ProviderController,ProviderService,ProviderRepository,ModelController,ModelService,ModelRepository,entity,dto}` | 供应商与模型 CRUD、启停、连通性测试、远端模型同步、凭据引用管理 | REST `/providers/**`、`/models/**`；对内 `ProviderService` 提供运行时配置解析 | `common`、`security.credential` | 不依赖 `chat`/`prompt`；不直接返回明文 Key（仅 `hasCredential`、`keyHint`） |
| AI | `ai/{adapter/*,AiStreamService,SseStreamWriter,PromptAssembler,TokenEstimator,UsageRecorder}` | 协议适配（`OPENAI_COMPATIBLE`/`ANTHROPIC`/`GEMINI`）、流式归一化、超时/重试/取消、用量估算、上下文装配、SSE 写出；通过调用方（`chat`）注入的回调上报流事件与消息状态，不直接操作 `chat_message` | `AiProtocolAdapter` 接口（§3.4.1）；`AiStreamService.stream(...)`；`SseStreamWriter` | `common`、`provider`、`prompt`（只读模板） | **不依赖 `chat`**；不直接操作 `chat_message` 表；不向 Controller 泄露上游原始报文 |
| 会话 | `chat/{ChatController,ChatService,SessionService,MessageService,SessionRepository,MessageRepository,entity,dto}` | 会话 CRUD、消息查询/清空、SSE 端点编排、消息状态机落库（接收 `ai` 回调后由 `MessageService` 写入）、取消注册表 | REST `/chat/**`；对内 `ChatService` 供控制器调用；向 `ai` 注入落库回调 | `common`、`ai`、`provider`、`prompt` | 不直接调用适配器（经 `ai`）；不在 Controller 写 SQL；不在长事务中持有上游流 |
| 设置 | `settings/{SettingController,SettingService,SettingRepository}` | `app_setting` 键值读写、默认值种子、批量部分更新 | REST `/settings`；对内 `get(key)`/`getAll()` | `common` | 不依赖业务模块；不存窗口几何（ADR-012） |
| 提示词 | `prompt/{PromptService,PromptRepository,PromptController}` | 模板查询（内置 + 后续自定义）、变量占位、场景映射 | REST `/prompts`；对内 `PromptService` 只读接口 | `common` | 不依赖 `chat`/`ai` |
| 健康 | `health/HealthController` | `GET /health`：`{status:'UP',version,db:'UP',startedAt}` | 公开端点 | `common` | 不做业务；不泄露路径/密钥 |
| 管理 | `admin/ShutdownController` | `POST /admin/shutdown` 触发优雅关闭（主进程退出时调用） | 受令牌保护 | `common` | 不暴露其他管理能力；不返回敏感信息 |

#### 3.4.1 AI 适配器接口（模块对外契约）

```java
public interface AiProtocolAdapter {
    ProviderProtocol protocol();                       // OPENAI_COMPATIBLE | ANTHROPIC | GEMINI
    void streamChat(ProviderRuntimeConfig cfg, AiChatRequest req,
                    Consumer<AiStreamEvent> sink, CancellationToken ct);
    ProbeResult testConnection(ProviderRuntimeConfig cfg);
    List<RemoteModel> listModels(ProviderRuntimeConfig cfg);
}
```

- `ProviderRuntimeConfig` = provider 行 + 解密后的 key + 模型参数（仅在内存中）。
- `AiStreamEvent` 为 sealed interface：`TextDelta`、`ReasoningDelta`、`Usage(prompt, completion, estimated)`、`Completed(finishReason)`。
- 异常统一为 `AiProviderException(errorCode, retryable, upstreamStatus)`，由 `GlobalExceptionHandler` 映射为稳定 `ErrorCode`。
- 新增协议 = 新增 `AiProtocolAdapter` 实现并注册，不修改 `ChatController`/`chat` 模块（§7.1）。
- 落库解耦（C-02）：`chat` 调用 `AiStreamService` 时注入生命周期回调（如 `Consumer<AiStreamEvent>` 与 onStreaming/onCompleted/onCancelled 回调接口，抽象定义在 `ai` 模块）；`ai` 只依赖该抽象、不 import `chat`，消息状态与内容的落库始终由 `chat.MessageService` 执行。

### 3.5 依赖方向规则

**分层规则（后端单模块内）**：

```text
controller  →  service  →  repository  →  MyBatis Mapper / XML
     │            │
     │            └──→ 其他模块的 service / 领域接口（仅限允许方向）
     └──→ 只允许调用同模块 service，禁止调用 repository / 其他模块 controller
```

**跨模块允许方向**（实线为允许，虚线为禁止）：

```mermaid
flowchart LR
  WEB["controller 层"] --> SVC["service 层"]
  SVC --> REPO["repository 层"]
  REPO --> DB[("SQLite")]
  CHAT["chat"] --> AI["ai"]
  AI --> PROV["provider"]
  AI --> PROMPT["prompt"]
  CHAT --> PROMPT
  CHAT --> PROV
  CRED["security.credential"] --> COMMON["common"]
  ALL["security / provider / ai / chat / settings / prompt / health / admin"] --> COMMON
  AI -.->|"禁止"| CHAT
  PROV -.->|"禁止"| AI
  PROMPT -.->|"禁止"| CHAT
  SET["settings"] -.->|"禁止"| CHAT
  REPO -.->|"禁止"| SVC
```

| 编号 | 规则 | 违反示例 |
|---|---|---|
| D1 | `controller → service → repository`，禁止跨层调用 | Controller 直接注入 `SessionRepository` |
| D2 | 同模块内 service 可调用本模块 repository；跨模块访问必须经对方 service | 直接调用 `MessageRepository` 从 `ai` 写消息 |
| D3 | `ai` 不依赖 `chat`，`chat → ai` 单向 | `AiStreamService` 注入 `ChatService` |
| D4 | `provider` 不依赖 `ai`/`chat`；`ai` 通过 `ProviderRuntimeConfig` 消费 provider 能力 | `ProviderService` 调 `AiStreamService` |
| D5 | `common` 不依赖任何业务模块；`security` 只依赖 `common` | `ErrorCode` 里写 `chat` 实体 |
| D6 | 禁止模块循环依赖；构建期以包依赖检查与代码评审双重约束 | `chat ↔ ai` 互相注入 |
| D7 | Controller 不写 SQL；所有表访问统一走 MyBatis | Controller 内拼 SQL 字符串 |
| D8 | DTO/entity 不跨越进程边界：REST 用 `dto`，IPC 用 `packages/shared` 类型 | 把 MyBatis entity 直接序列化为 API 响应 |

> 设计补充：建议在 `apps/server` 增加一个基于类文件扫描的测试（或 `ArchUnit` 风格的轻量自研检查）验证 D1/D3/D4/D5/D6；如不引入新依赖，则用 `scripts/verify.ps1` 做文本级检查（禁止 `import com.interviewcopilot.chat` 出现在 `ai` 包）。检查手段不改变本节的规则语义。

**前端依赖规则**：

| 编号 | 规则 |
|---|---|
| F1 | `views → stores → services → shared` 单向；`components` 不直接调用 `services` 发请求 |
| F2 | 渲染进程不直接使用 Node/Electron 能力，必须经 `window.icp` |
| F3 | preload 只暴露白名单，禁止透传 `ipcRenderer` 与任意 channel |
| F4 | `packages/shared` 无运行时依赖（只含类型与常量），不得引入 Vue/Electron |
| F5 | 密钥绝不进入渲染进程内存；前端只见 `hasCredential` / `keyHint` |

### 3.6 IPC 契约（`window.icp`）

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

> 设计补充：`get-endpoint` 返回的 `token` 只用于渲染进程构造 `X-ICP-Token` 请求头，禁止写入 Pinia 持久化、日志、`localStorage`；建议存于模块级闭包变量并在应用退出时丢弃。此约束不改变 IPC 载荷结构。

### 3.7 跨端共享契约

| 文件 | 内容 | 消费方 |
|---|---|---|
| `packages/shared/src/ipc.ts` | IPC 通道常量、请求/响应与事件类型、`window.icp` 类型声明 | desktop 主进程/preload/渲染进程 |
| `packages/shared/src/api.ts` | REST DTO 类型（会话、消息、供应商、模型、设置、SSE 事件载荷）、分页结构 | 渲染进程 services 与后端 DTO 对齐（手工保持一致，接口契约以 `docs/API.md` 为准） |
| `packages/shared/src/constants.ts` | 端口默认值、SSE 事件名、错误码→中文文案表、快捷键默认值、设置键名 | 渲染进程与主进程 |

**默认快捷键与设置键名**（种子值与基线 §5/§6.2 逐字一致；业务设置由 `settings` 模块持久化到 `app_setting`，窗口几何由主进程 `window-state.json` 持有，ADR-012）：

| 设置键 | 默认值 | 说明 |
|---|---|---|
| `ui.shortcut.toggleFloating` | `CommandOrControl+Shift+Space` | 显示/隐藏悬浮窗（`toggle_floating`） |
| `ui.shortcut.quickSend` | `CommandOrControl+Shift+Enter` | 快速发送（`quick_send`） |
| `ui.floating.opacity` | `0.92` | 悬浮窗透明度（范围 0.6–1.0，IPC `icp:window:set-opacity`） |
| `ui.floating.alwaysOnTop` | `true` | 悬浮窗置顶（IPC `icp:window:set-always-on-top`） |
| `app.theme` | `system` | 主题：`system`/`light`/`dark`；路由与窗口名不受影响 |
| `app.language` | `zh-CN` | V0.1 仅中文 |
| `ai.defaultProviderId` | （空） | 默认供应商；为空时由 UI 引导选择 |
| `ai.defaultModelKey` | （空） | 默认模型 |
| `chat.contextMessageLimit` | `20` | 上下文装配最近 `COMPLETED` 消息条数 |
| `chat.autoTitle` | `true` | 新会话自动标题（取问题前 30 字） |
| `privacy.logPromptContent` | `false` | 是否记录提示词/回答内容（默认关闭） |
| `tray.enabled` | `true` | 启用托盘 |

### 3.8 边界禁止清单

1. 渲染进程直接 `require('fs')`/访问 SQLite/读凭据文件。
2. 主进程解析业务响应或做业务校验（业务只属于 Java）。
3. 主进程或渲染进程持久化 API Key 明文。
4. Java 服务绑定 `0.0.0.0` 或对外暴露端口。
5. Controller 直接写 SQL 或注入 Mapper。
6. `ai` 包 import `chat` 包；任何模块循环依赖。
7. 主进程启动远程 URL 作为主窗口内容。
8. 使用 `EventSource` 替代 `fetch` 流（ADR-007）。
9. 任何 `setContentProtection`、进程注入、截屏 OCR、键鼠模拟实现（产品红线）。
10. 在 `@Transactional` 内发起上游 AI 流式 HTTP 调用（会占满 `maximum-pool-size=1` 的唯一连接，§8.1）。

---

## 4. 关键时序

### 4.1 应用冷启动

```mermaid
sequenceDiagram
  autonumber
  actor U as 用户
  participant M as Electron 主进程
  participant PP as port-picker.ts
  participant TK as token.ts
  participant J as java.exe (app.jar)
  participant S as Spring Boot /api/v1
  participant R as 渲染进程

  U->>M: 双击桌面/开始菜单快捷方式
  M->>M: app.requestSingleInstanceLock()
  alt 未获得锁（已有实例）
    M-->>U: 聚焦已有主窗口（或退出）
  else 获得锁
    M->>M: app.setPath('userData', %APPDATA%\InterviewCopilot)
    M->>M: 解析 data/、logs/、window-state.json 路径
    M->>M: 显示独立本地 splash（本地资源，不加载远程内容）
    M->>PP: 选择端口（18765，占用则 18766–18774）
    PP-->>M: ICP_PORT
    M->>TK: crypto.randomBytes(32).toString('hex')
    TK-->>M: ICP_LOCAL_TOKEN
    M->>J: spawn java.exe -jar app.jar（env: ICP_DATA_DIR, ICP_PORT, ICP_LOCAL_TOKEN, ICP_LOG_DIR, ICP_ENV）
    J->>S: Flyway migrations (validate-on-migrate=true)
    alt 迁移失败
      J-->>M: 进程退出（DB_MIGRATION_FAILED，拒绝启动）
      M-->>U: 弹窗提示 + 打开日志目录（logs/server.log）
    else 迁移成功
      S->>S: 绑定 127.0.0.1:ICP_PORT，等待就绪
      loop 每 250 ms，超时 45 s
        M->>S: GET /api/v1/health
        S-->>M: {"status":"UP","version":"0.1.0","db":"UP","startedAt":"..."}
      end
      M->>R: 创建主窗口 1280×820（本地资源）
      M->>M: 销毁 splash
      M->>M: 注册全局快捷键 + 托盘
      M-->>R: icp:event:backend-status {status:'READY'}
      R->>M: icp:backend:get-endpoint
      M-->>R: {apiBase:"http://127.0.0.1:18765/api/v1", token, status:'READY'}
      R->>S: 首次业务请求（携带 X-ICP-Token）
    end
  end
```

**关键约束**：

- 启动期先显示**独立本地 splash**（不加载远程内容）；`GET /api/v1/health` 就绪后才创建主窗口并销毁 splash；Java 未就绪前不发业务请求。
- 健康检查失败超时 45 s 视为启动失败，splash 转为失败提示：日志必须落盘（`logs/main.log` + `logs/server.log`），弹窗提示并提供"打开日志目录"。
- 开发模式 `npm run dev` 先 `mvn -DskipTests package` 构建 jar，再 `electron-vite dev`；主进程在 dev 下同样 spawn 系统 `java` + 本地 jar（与生产同一代码路径，仅替换 java 路径与 jar 位置）；`ICP_JAVA_BIN` 可覆盖 java 路径（测试用）。

### 4.2 SSE 问答全流程（含持久化与取消）

```mermaid
sequenceDiagram
  autonumber
  actor U as 用户
  participant V as ChatView / useSseChat
  participant H as services/http.ts + sse-parser.ts
  participant C as ChatController
  participant CS as ChatService
  participant AI as AiStreamService + SseStreamWriter
  participant AD as AiProtocolAdapter
  participant P as 外部 AI 供应商 (HTTPS)
  participant DB as SQLite (MyBatis)

  U->>V: 输入问题并发送
  V->>H: POST /api/v1/chat/completions（X-ICP-Token, requestId）
  H->>C: HTTP 请求（JSON body）
  C->>CS: 校验 requestId 唯一 / provider+model 启用且有凭据
  alt requestId 重复
    C-->>H: 409 COMMON_CONFLICT
  else 校验通过
    CS->>DB: 必要时创建 chat_session（标题取问题前 30 字）
    CS->>DB: 插入 user message（COMPLETED）
    CS->>DB: 插入 assistant message（PENDING）
    CS-->>C: SseEmitter + 消息 ID
    C-->>H: 200 text/event-stream（start 事件）
    H-->>V: event: start {requestId, sessionId, userMessageId, assistantMessageId}
    Note over AI: 异步执行（虚拟线程），不持有 DB 事务
    AI->>AD: streamChat(ProviderRuntimeConfig, AiChatRequest, sink, ct)
    AD->>P: POST（协议对应端点，HTTPS）
    loop 上游数据块
      P-->>AD: SSE/JSON 增量
      AD->>AI: AiStreamEvent(TextDelta / ReasoningDelta / Usage)
      AI->>CS: 首个事件回调 onStreaming（chat 注入的 Consumer，仅首块触发状态迁移）
      CS->>DB: 更新 chat_message 状态 → STREAMING
      AI->>H: event: delta / reasoning / usage
      H-->>V: 增量回调
      V->>V: 50 ms 或 24 字符批量 flush；Markdown 节流 80 ms
    end
    P-->>AD: 流结束（finishReason）
    AD->>AI: Completed(finishReason)
    AI->>CS: 回调 onCompleted（content、tokens、latency_ms）
    CS->>DB: 更新 chat_message → COMPLETED
    AI->>DB: ai_call_log 写入（ai 模块自有表，不含提示词/回答内容）
    AI-->>H: event: done {assistantMessageId, finishReason, latencyMs}
    H-->>V: 结束流，解锁输入区
  end
  Note over U,AI: 取消路径见下方
  U->>V: 点击"停止生成"或断开
  V->>H: AbortController.abort() / POST /api/v1/chat/requests/{requestId}/cancel
  H->>C: 连接关闭或 cancel 请求
  C->>AI: CancellationToken.cancel()（requestId → token 注册表）
  AI->>AD: 关闭底层上游流
  AI-->>H: event: done {finishReason:"cancelled"}（保留已生成内容）
  AI->>CS: 回调 onCancelled
  CS->>DB: 更新 chat_message → CANCELLED
```

**持久化与状态约定**：

- 事件协议严格为 `start` / `delta` / `reasoning` / `usage` / `done` / `error`（基线 §7.3），不新增事件名；每 15 s 发送注释心跳 `: ping`。
- 落库职责单一：`ai` 只通过 `chat` 注入的回调上报状态与内容，`chat_message` 始终由 `chat.MessageService` 写入（`ai` 不依赖 `chat`、不写 `chat` 表）；`ai_call_log` 属 `ai` 模块自有表，由 `UsageRecorder` 写入。
- 流内错误只发 `error` 后立即结束，不再发 `done`；`error.retryable` 表示"未产生 delta 前重试可能成功"。
- 取消：服务端发 `done` 且 `finishReason=cancelled`，消息状态 `CANCELLED`，**保留已生成内容**；客户端断开（`SseEmitter.onCompletion/onError`）同样取消上游并标记 `CANCELLED`。
- 重试只在尚未产生任何 delta 且错误可重试（连接失败/超时/429/5xx）时进行，最多 2 次（退避 500 ms、1500 ms + 抖动）；流中断不自动重试，避免重复内容；429 尊重 `Retry-After`（上限 10 s）。
- 上游超时：连接 10 s、首包 30 s、流空闲 60 s、整体上限 300 s（`AppProperties` 可调）。

> 设计补充：为避免进程崩溃导致长回答全部丢失，建议对 `assistant` 消息内容做"节流落库"（如每 500 ms 或每累计 2 KB 更新一次 `chat_message.content`，完成时再终态写入），并保证节流写不与终态写并发冲突（以状态字段做条件更新）。该策略只影响写频率，不改变状态机与 SSE 协议。

### 4.3 应用退出

```mermaid
sequenceDiagram
  autonumber
  actor U as 用户
  participant M as Electron 主进程
  participant J as Java 服务
  participant SH as ShutdownHook
  participant W as Windows

  U->>M: 关闭窗口 / 托盘退出 / 系统关机
  M->>M: 拦截 before-quit
  M->>J: POST /api/v1/admin/shutdown（X-ICP-Token）
  J->>SH: 触发优雅关闭
  SH->>SH: 关闭 Hikari、HttpClient、日志
  J-->>M: 200 / 进程自行退出
  M->>M: 等待进程退出（≤5 s）
  alt 5 s 内退出
    M->>M: 正常退出
  else 超时
    M->>W: taskkill /PID {pid} /T /F（强制结束进程树）
  end
  M->>M: 释放全局快捷键、托盘与端口状态，app.quit()
  M-->>U: 进程无残留（下次启动重新选端口、生成新令牌）
```

**约定**：令牌与端口不持久化，每次启动重新生成/选择；退出超时后由主进程执行 `taskkill /PID <pid> /T /F` 强制结束进程树。退出前必须等待 Java 释放 SQLite 句柄，避免 WAL 未 checkpoint 的异常退出风险（WAL 本身可恢复，但优雅退出保证日志完整）。

### 4.4 Java 崩溃恢复

```mermaid
sequenceDiagram
  autonumber
  participant M as Electron 主进程
  participant J as Java 进程
  participant R as 渲染进程
  actor U as 用户

  J--xM: 进程异常退出（exit code ≠ 0）
  M->>M: 记录 logs/main.log（含退出码、时间、最近输出）
  M-->>R: icp:event:backend-status {status:'FAILED', message}
  M->>M: 自动重启计数 attempt = 1..3
  loop attempt ≤ 3，退避 2 s / 5 s / 10 s
    M->>J: spawn（新进程，新端口与新令牌，同一 ICP_DATA_DIR；ADR-017）
    M->>J: GET /api/v1/health（250 ms 间隔）
    alt 就绪
      J-->>M: 200 {"status":"UP"}
      M-->>R: {status:'READY', endpoint 更新}
      Note over M,R: 渲染进程重新获取 endpoint 并恢复可用
    else 仍失败
      M->>M: attempt++
    end
  end
  alt 3 次均失败
    M-->>U: 弹窗"服务启动失败" + 提供"打开日志目录"
    M-->>R: {status:'FAILED'}（UI 展示不可用状态与重试入口）
  end
```

**约束**：重启沿用同一数据目录与数据库；每次重启重新执行端口探测并生成新令牌，渲染层收到 `READY` 后重新调用 `icp:backend:get-endpoint` 刷新 `apiBase/token`（ADR-017）；Flyway 迁移失败不属于"可自动恢复"场景（`DB_MIGRATION_FAILED` 拒绝启动，需人工处理，避免反复重启放大故障）。

### 4.5 供应商 Key 保存流程

```mermaid
sequenceDiagram
  autonumber
  actor U as 用户
  participant V as ProvidersView
  participant A as provider-api.ts
  participant C as ProviderController
  participant S as ProviderService
  participant CR as CredentialService
  participant W as WindowsCredentialManager (JNA)
  participant D as DpapiFallback
  participant DB as SQLite

  U->>V: 填写 API Key 并保存
  V->>A: PUT /api/v1/providers/{id} {apiKey, baseUrl, ...}
  A->>C: HTTP（X-ICP-Token）
  C->>C: 参数校验（baseUrl 格式、protocol 合法）
  C->>S: updateProvider(id, dto)
  S->>CR: write(providerCode, apiKey)
  alt CredMan 可用
    CR->>W: Advapi32Util.credWrite（CRED_TYPE_GENERIC, Persist=LOCAL_MACHINE, target=InterviewCopilot:ai-provider:{providerCode}, user=interview-copilot）
    W-->>CR: 成功
    CR-->>S: credential_ref = credman 引用
  else CredMan 写入失败
    CR-->>S: 失败（ADR-019：默认不保存，不静默降级）
    S-->>C: CONFIG_CREDENTIAL_WRITE_FAILED（details 提示可显式选择降级）
    C-->>A: 500 错误（DB 不落半成品）
    U->>V: 用户明确确认"保存到本机加密文件"（降级）
    Note over V,CR: 确认后的降级路径：经用户显式确认后写入 DPAPI；确认入口与字段细节见 SECURITY.md/API.md，不新增错误码
    S->>CR: write(providerCode, apiKey, userConfirmed=true)
    CR->>D: CryptProtectData → %APPDATA%\InterviewCopilot\secrets\{providerCode}.bin
    D-->>CR: 成功（降级状态标记）
    CR-->>S: credential_ref = dpapi 引用
  end
  S->>DB: 更新 ai_provider（credential_ref, key_hint=末4位, updated_at）；不写明文
  S-->>C: 掩码结果 {hasCredential:true, keyHint:"****abcd", degraded:true|false}
  C-->>A: 200 ApiResponse（无明文）
  A-->>V: 显示"已保存（****abcd）"；降级时设置页持续展示"降级存储"状态
  Note over S,CR: 失败路径：credWrite 与 DPAPI 均失败 → 500 CONFIG_CREDENTIAL_WRITE_FAILED，DB 不落半成品
```

**安全约定**：明文 Key 只出现在 (a) 用户输入端 (b) Java 进程内存 (c) Windows Credential Manager；渲染进程/主进程/SQLite/日志均无明文。GET 接口仅返回 `hasCredential` 与 `keyHint`。删除供应商时同步 `credDelete` 并清理 `secrets/*.bin`，失败返回 `CONFIG_CREDENTIAL_DELETE_FAILED`。

---

## 5. 数据流与状态

### 5.1 会话/消息生命周期状态机

消息状态由 `chat_message.status` 承载，取值固定为 `PENDING`、`STREAMING`、`COMPLETED`、`FAILED`、`CANCELLED`。

```mermaid
stateDiagram-v2
  [*] --> PENDING: 创建 assistant 消息（SSE 会话开始）
  PENDING --> STREAMING: 首个上游 delta 到达 / 开始写流
  PENDING --> FAILED: 供应商不可用或首包失败（无可重试机会）
  PENDING --> CANCELLED: 用户取消或客户端断开（尚无内容）
  STREAMING --> COMPLETED: done，finishReason=stop 或 length
  STREAMING --> FAILED: 流内 error（AI_STREAM_INTERRUPTED 等）
  STREAMING --> CANCELLED: done(finishReason=cancelled)
  COMPLETED --> [*]
  FAILED --> [*]
  CANCELLED --> [*]
```

| 迁移 | 触发 | 执行方 | 持久化动作 |
|---|---|---|---|
| `— → PENDING` | 收到 `POST /chat/completions` 且校验通过 | `chat.MessageService` | 插入 assistant 消息，`seq` 递增，`created_at` 写入 |
| `PENDING → STREAMING` | 上游连接建立并产生首块数据 | `ai` 回调 → `chat.MessageService` | 由 `MessageService` 更新 `chat_message.status`（可与首次内容落库合并） |
| `PENDING → FAILED` | 重试耗尽仍无 delta | `ai` 回调 → `chat.MessageService` | 由 `MessageService` 写 `error_code`/`error_message`（脱敏）；`ai` 另写 `ai_call_log` |
| `STREAMING → COMPLETED` | 上游正常结束 | `ai` 回调 → `chat.MessageService` | 由 `MessageService` 写全量 `content`、`reasoning_content`、`prompt_tokens`/`completion_tokens`、`latency_ms` |
| `STREAMING → FAILED` | 流中断/上游错误 | `ai` 回调 → `chat.MessageService` | 保留已生成内容；由 `MessageService` 写 `error_code`/`error_message` |
| `STREAMING → CANCELLED` | 用户取消 / 客户端断开 | `chat.MessageService`（取消注册表触发，`ai` 回调 onCancelled） | 保留已生成内容；`finishReason=cancelled` 由 SSE done 告知前端 |
| `PENDING → CANCELLED` | 建流前取消 | `chat` | 空内容 + `CANCELLED` |

**会话生命周期**：`chat_session` 有"活跃/置顶/归档/删除"四种视图状态（`pinned`、`archived` 标记 + 删除），`message_count` 与 `last_message_at` 随消息写入更新，用于历史列表排序（索引 `idx_chat_session_last(last_message_at DESC, archived)`）。消息 `seq` 在会话内唯一（`UNIQUE(session_id, seq)`），保证增量拉取（`afterSeq`）稳定。

### 5.2 数据所有权矩阵

| 数据 | 权威来源 | 唯一写入者 | 缓存/副本 | 备注 |
|---|---|---|---|---|
| 会话与消息 | `chat_session` / `chat_message`（SQLite） | Java `chat` 模块 | 渲染进程 Pinia `session.ts`（视图态） | 前端缓存可随时丢弃并重拉 |
| 供应商与模型 | `ai_provider` / `ai_model` | Java `provider` 模块 | Pinia `provider.ts` | Key 不在 DB，仅 `credential_ref`/`key_hint` |
| API Key | Windows Credential Manager（降级 DPAPI 文件） | Java `CredentialService` | 仅 Java 内存短暂持有（≤5 min，可失效） | 渲染/主进程/SQLite/日志均无明文 |
| 业务设置 | `app_setting` | Java `settings` 模块 | Pinia `settings.ts`（视图态） | ADR-012 |
| 提示词模板 | `prompt_template` | Java `prompt` 模块 | 渲染进程按需加载 | 内置模板 `is_builtin=1` |
| 调用日志 | `ai_call_log` | Java `ai.UsageRecorder` | 无 | 不含提示词/回答内容 |
| 窗口几何/悬浮窗位置 | 主进程 `window-state.json` | Electron 主进程 | 无 | 服务就绪前即可用（ADR-012） |
| 本地令牌 | 主进程内存 | Electron 主进程（每次启动生成） | 渲染进程内存（经 IPC 获取） | 不落盘、不写日志 |
| 端口 | 主进程运行期决策 | Electron 主进程 | 渲染进程经 `get-endpoint` 获取 | 不持久化 |
| 运行日志 | `logs/main.log` / `logs/server.log` | Electron `electron-log` / 后端滚动日志 | 无 | 脱敏后写入 |

### 5.3 前端 Pinia 与后端职责划分

| 关注点 | 前端（Pinia/Composables） | 后端（Java） |
|---|---|---|
| 业务数据完整性 | 不做权威校验，只做展示约束 | 权威校验、事务、状态机 |
| 会话/消息 | 当前会话消息列表、流式临时内容、滚动位置、发送状态 | 持久化、`seq` 分配、状态迁移、上下文装配 |
| 供应商/模型 | 表单草稿、列表展示、`hasCredential`/`keyHint` | 凭据写入 CredMan/DPAPI、远端模型同步、启停校验 |
| 设置 | 读取展示与提交 `{items:{key:value}}` 部分更新 | 读写 `app_setting`、默认值、合法性校验 |
| 窗口/悬浮窗 | 触发 IPC，不改几何真相 | 不参与（主进程 `window-state.json`） |
| 错误呈现 | `ApiError` → 中文文案（shared 常量） | 稳定 `ErrorCode` + 脱敏 `message` + `traceId` |

**约束**：仅业务数据经后端；窗口尺寸、悬浮窗位置存主进程 `window-state.json`；不使用 `localStorage` 保存任何密钥。前端 store 可以乐观更新（如发送后立即插入用户消息），但必须以后端返回/重拉结果为准。

### 5.4 一次问答的数据流转（分层视角）

1. `ChatView` 读取 Pinia 的当前会话与模型选择，生成 `requestId`。
2. `services/chat-api.ts` 通过 `http.ts` 注入 `X-ICP-Token`，发 `POST /chat/completions`。
3. Java `LocalTokenFilter` 校验令牌 → `ChatController` 参数校验 → `ChatService` 幂等检查（`requestId` 全局唯一，重复返回 409 `COMMON_CONFLICT`）。
4. `SessionService` 在 `sessionId` 为空时自动建会话（标题取问题前 30 字）；`MessageService` 插入 user 消息与 assistant 消息（`PENDING`）。
5. `PromptAssembler` 装配上下文：`systemPrompt`（会话覆盖 > 模板 > 默认）+ 最近 `chat.contextMessageLimit`（默认 20）条 `COMPLETED` 消息 + 当前问题；按字符预算 `model.context_window * 3` 截断最旧消息并记录日志（不静默超限）。
6. `AiStreamService` 解析运行时配置（provider 行 + 解密 Key + 模型参数），选 `AiProtocolAdapter`，以虚拟线程发起流式请求。
7. 适配器把三种协议归一化为 `AiStreamEvent`；`SseStreamWriter` 输出 `start`/`delta`/`reasoning`/`usage`/`done`/`error`。
8. 前端 `sse-parser.ts` 解析事件 → `useSseChat` 批量 flush（50 ms 或 24 字符）→ Markdown 节流渲染（80 ms）→ `DOMPurify.sanitize` 后 `v-html`。
9. 结束：`ai` 通过回调通知 `chat.MessageService` 落库 `COMPLETED`/`FAILED`/`CANCELLED`，`ai.UsageRecorder` 写 `ai_call_log`；前端更新 Pinia 并解锁输入。
10. 用户上滚时暂停自动滚动并显示"回到底部"；复制走 `window.icp.clipboard.writeText`，失败降级 `navigator.clipboard`。

### 5.5 事务与并发边界

- **单写者**：Hikari `maximum-pool-size=1`（ADR-009），任何时刻只有一个 JDBC 连接；因此**禁止长事务**、禁止在事务内进行网络调用/等待上游流（否则健康检查、历史查询会被阻塞）。
- **短事务原则**：消息状态更新、会话计数更新、`ai_call_log` 写入各自为独立短事务；流式过程不持有事务。
- **取消注册表**：`requestId → CancellationToken` 在内存中维护，`cancel` 接口与连接关闭回调都走同一取消入口，保证状态只迁移一次（幂等）。
- **写冲突处理**：`SQLITE_BUSY` 映射为 `COMMON_DB_BUSY`（503，提示重试）；`busy_timeout=5000` 由连接参数兜底。

### 5.6 可观测性数据流

- 每个非 SSE 响应含 `traceId`（`TraceIdFilter` 生成 UUID，贯穿日志与响应体）；失败响应为 `{"success":false,"error":{"code","message","details"},"traceId"}`。
- SSE 链路以 `requestId` 作为关联键（不新增 SSE 事件字段），日志中同时记录 `traceId` 与 `requestId`。
- 日志：主进程 `logs/main.log`（electron-log，记录启动/端口/令牌生命周期摘要、Java 退出码、IPC 错误）；Java `logs/server.log`（请求、迁移、上游状态、重试/取消、错误码）。
- `ai_call_log(request_id, session_id, message_id, provider_code, model_key, status, http_status, error_code, prompt_tokens, completion_tokens, total_tokens, usage_estimated, latency_ms, created_at)` 用于用量与失败分析，**不记录提示词/回答内容**。

---

## 6. 技术选型与依据

### 6.1 ADR 摘要表（ADR-001..ADR-019）

| ADR | 决策 | 理由 | 架构影响 |
|---|---|---|---|
| ADR-001 | npm workspaces，不用 pnpm | 本机无 pnpm；npm 11 原生支持 workspaces，Electron 打包链路成熟 | 根 `package.json` 声明 workspaces；CI 用 `npm ci` |
| ADR-002 | TypeScript 锁 5.9.3，不升 7.x | typescript-eslint 8.74 要求 `typescript <6.1.0`；vue-tsc 生态按 5.x 验证 | TS 7 列入技术债（§10.2） |
| ADR-003 | Tailwind CSS 3.4.19，不用 v4 | Element Plus 与 Tailwind v4 preflight/层叠存在已知冲突风险；V0.1 求稳 | 后续单独评估 v4 迁移 |
| ADR-004 | Flyway 用 Boot 托管 11.7.2 + `flyway-core` | 实测 `flyway-core` 11.7.2 内含 SQLite 支持类，无需额外模块 | 不覆盖 Flyway 版本 |
| ADR-005 | MyBatis starter 3.0.5 | 4.x 面向 Spring Boot 4；技术方案限定 Boot 3.x | 锁 3.0.x |
| ADR-006 | 凭据由 Java 侧经 JNA 写 CredMan | 无 VS Build Tools，避免 Node 原生模块；密钥只在消费进程内解密，暴露面最小 | 渲染/主进程永不接触明文 Key |
| ADR-007 | SSE 客户端用 fetch + ReadableStream | `EventSource` 不支持 POST/自定义头/`AbortController` | 前端实现 `sse-parser.ts` 并单测 |
| ADR-008 | AI 适配器用 Java 21 `HttpClient`（非 WebFlux） | 与 Spring MVC/MyBatis 阻塞栈一致；不引入响应式复杂度；支持流式 `ofLines` | 适配器异步回调 + 虚拟线程 |
| ADR-009 | Hikari 连接池 `maximum-pool-size=1` | SQLite 单写者；避免 `SQLITE_BUSY`；本地单用户足够 | 禁止长事务与事务内网络调用 |
| ADR-010 | 内置 JRE 用 jlink 裁剪 | 安装包体积（约 60 MB vs 180 MB）；Temurin 含 jmods | 需验证模块完整性，失败回退完整 JRE |
| ADR-011 | V0.1 安装包不签名 | 无代码签名证书；签名属后续发布工程 | SmartScreen 提示需在文档说明 |
| ADR-012 | 设置分域：业务设置在后端 `app_setting`，窗口几何在主进程 `window-state.json` | 后端为业务唯一事实源；窗口状态需在服务就绪前可用 | 两类配置分别读写 |
| ADR-013 | 内置供应商全部可编辑、可禁用；Key 按 provider 粒度 | 多供应商/多模型统一管理 | 自定义兼容端点用 `openai-compatible` 行 |
| ADR-014 | SQLite WAL + `busy_timeout=5000` + `synchronous=NORMAL` | 读写并发与崩溃安全折中 | 备份/迁移文档需说明 WAL 文件 |
| ADR-015 | V0.1 不做截屏/OCR/知识库/模拟面试 | 产品红线 + 范围控制 | 表结构与接口预留规划 |
| ADR-016 | ESLint 9.39.5（非 10.x） | 兼容 typescript-eslint 与 eslint-plugin-vue 的成熟组合 | 升级需整体验证 |
| ADR-017 | 后端每次重启（含崩溃恢复）重新执行端口探测并重新生成 32B 令牌；渲染层收到 `READY` 后重新调用 `icp:backend:get-endpoint` 刷新 `apiBase/token` | 令牌不跨进程生命周期复用，缩小泄漏窗口；与"每启动轮换"一致 | 主进程 `backend-status` 事件与渲染层 endpoint 刷新（§4.4） |
| ADR-018 | 供应商端点生产仅允许 `https://`；仅 `ICP_ENV=dev` 且目标为 loopback（127.0.0.1/localhost）的测试桩允许 `http://`，生产构建不得存在该分支 | 防止 API Key 经明文 HTTP 传输；自建局域网端点需自行提供 HTTPS | 供应商 `base_url` 校验与 AI 适配器连接（§7.1） |
| ADR-019 | CredMan 写入失败时默认不保存；仅在用户明确确认后降级 DPAPI，并在设置页持续展示"降级存储"状态 | 降低静默降级带来的密钥保护弱化风险 | 凭据写入流程与设置页状态（§4.5） |

### 6.2 版本矩阵

**前端（npm，`apps/desktop`，全部精确版本，提交 `package-lock.json`）**

| 包 | 版本 |
|---|---|
| electron | 45.5.0 |
| electron-builder | 26.18.0 |
| electron-vite | 6.0.0 |
| vite | 8.4.0 |
| @vitejs/plugin-vue | 6.0.11 |
| vue | 3.5.46 |
| vue-router | 5.5.3 |
| pinia | 4.1.0 |
| element-plus | 2.14.9 |
| @element-plus/icons-vue | 2.3.2 |
| tailwindcss | 3.4.19（不升 v4，ADR-003） |
| postcss / autoprefixer | 8.5.34 / 10.7.1 |
| typescript | 5.9.3（不升 7.x，ADR-002） |
| vue-tsc | 3.3.14 |
| markdown-it / highlight.js / dompurify | 15.0.3 / 11.12.0 / 3.5.0 |
| electron-log | 5.4.4 |
| concurrently / wait-on / cross-env | 10.0.7 / 9.5.1 / 10.1.0 |
| vitest / @vue/test-utils / jsdom | 5.1.2 / 2.6.0 / 31.0.1 |
| @playwright/test | 1.65.1 |
| eslint / typescript-eslint / eslint-plugin-vue / vue-eslint-parser | 9.39.5 / 8.74.0 / 10.12.1 / 10.4.2 |
| prettier / @types/node / globals | 3.10.1 / 24.19.4 / 17.14.0 |

**后端（Maven，`apps/server`，父版本由 Spring Boot BOM 托管）**

| 依赖 | 版本 |
|---|---|
| Java | 21（Temurin 21.0.12.1，`maven.compiler.release=21`） |
| spring-boot-starter-parent | 3.5.16 |
| spring-boot-starter-web / validation / test | 3.5.16 |
| mybatis-spring-boot-starter | 3.0.5 |
| sqlite-jdbc | 3.49.1.0（Boot 托管，不覆盖） |
| flyway-core | 11.7.2（Boot 托管） |
| jna / jna-platform | 5.19.1 |
| jackson | 2.21.4（Boot 托管） |
| junit-jupiter / mockito | 5.12.2 / 5.17.0（Boot 托管） |
| jacoco-maven-plugin | 0.8.16 |
| springdoc | 不引入（接口文档以 `docs/API.md` 为准） |

**运行时与构建**

| 项 | 版本 |
|---|---|
| 操作系统 | Windows 11 专业版 10.0.26300，64 位（实测环境；兼容目标见 §1.4） |
| PowerShell | 5.1.26100 |
| JDK / JRE | Temurin 21.0.12.1 LTS；`jlink` 裁剪运行时 |
| Maven | 3.10.0 + Maven Wrapper 3.10.0（提交 `mvnw`/`mvnw.cmd`） |
| Node.js / npm | 24.18.0 / 11.16.0；`.nvmrc` = 24.18.0 |
| Git | 2.53.0.windows.3 |
| 打包 | electron-builder → NSIS，不签名（ADR-011） |
| 测试桩 | JDK 自带 `com.sun.net.httpserver.HttpServer`（不引入 mockwebserver） |

### 6.3 选型补充与边界

- **Electron 而非 Tauri**：Tauri 需要 Rust 工具链与系统 WebView，且 Windows 上 WebView2 依赖系统组件；Electron 45.5.0 使用 Node 24，与 electron-vite/electron-builder 链路成熟，能满足悬浮窗、托盘、全局快捷键与 `sandbox` 需求。代价是安装包与内存占用更高（§10.1）。
- **Spring Boot 3.5.16 而非轻量框架**：复用 Spring MVC 的 SSE（`SseEmitter`）、校验、异常处理、Flyway/MyBatis/JDBC 生态；虚拟线程降低阻塞式流式处理的线程成本。代价是冷启动与内存开销（内置 JRE 缓解）。
- **SQLite 而非嵌入式 KV/文件**：需要事务、外键级联、索引与增量查询；单写者正合单用户场景。代价是写并发受限，用"短事务 + 单连接"规避。
- **SSE 而非 WebSocket**：问答是单向流式响应，SSE 更简单（HTTP 语义、代理友好、后端 `SseEmitter` 原生支持）；POST + 自定义头 + `AbortController` 由 `fetch` 实现（ADR-007）。
- **不使用 springdoc/Swagger UI**：本地服务无外部调用方，接口契约以 `docs/API.md` 为准，减少运行时依赖与暴露面。

> 设计补充：以上框架选型不改变基线锁定的版本；若未来评估替代（如 Tauri、WebFlux、PostgreSQL），必须先登记 ADR 并同步基线。

---

## 7. 扩展点设计

### 7.1 新增 AI 供应商

**判定**：供应商 `base_url` 兼容既有三种协议之一时，**无需写代码**，通过 `POST /api/v1/providers`（或内置行编辑）新增即可。V0.1 种子（`V2__seed_providers_and_prompts.sql`，`is_builtin=1`，`credential_ref`/`key_hint` 初始为空，用户配置后写入）如下，新增前先核对：

| code | name | protocol | base_url |
|---|---|---|---|
| `openai` | OpenAI | `OPENAI_COMPATIBLE` | `https://api.openai.com/v1` |
| `deepseek` | DeepSeek | `OPENAI_COMPATIBLE` | `https://api.deepseek.com/v1` |
| `anthropic` | Anthropic | `ANTHROPIC` | `https://api.anthropic.com` |
| `gemini` | Google Gemini | `GEMINI` | `https://generativelanguage.googleapis.com/v1beta` |
| `openai-compatible` | 自定义 OpenAI 兼容 | `OPENAI_COMPATIBLE` | （空字符串，用户填写） |

仅新增一个兼容端点时，复用 `openai-compatible` 行即可，不需要新的 seed 与代码；只有新增**协议**时才按以下步骤：

**端点安全（ADR-018）**：生产环境的供应商 `base_url` 仅允许 `https://`；仅当 `ICP_ENV=dev` 且目标为 loopback（`127.0.0.1`/`localhost`）的测试桩允许 `http://`，生产构建不得存在该分支。自建局域网端点须自行提供 HTTPS。

1. 在 `packages/shared`/`docs/API.md` 与基线的 `protocol` 枚举登记新值（`ai_provider.protocol` 当前 CHECK 为 `OPENAI_COMPATIBLE`/`ANTHROPIC`/`GEMINI`，SQLite 修改 CHECK 需重建表，须走 §7.5 流程）。
2. 在 `ai/adapter/` 新增 `XxxAdapter implements AiProtocolAdapter`：实现 `protocol()`、`streamChat`、`testConnection`、`listModels`；把协议数据归一化为 `AiStreamEvent`（`TextDelta`/`ReasoningDelta`/`Usage`/`Completed`）。
3. 注册适配器（工厂按 `protocol()` 选择），复用 `AiStreamService` 的超时/重试/取消/用量/SSE 写出逻辑，不复制。
4. 增加该供应商的模型列表解析与错误码映射（HTTP 401/403→`AI_PROVIDER_AUTH_FAILED`，429→`AI_PROVIDER_RATE_LIMITED`，超时→`AI_PROVIDER_TIMEOUT`，不可解析→`AI_PROVIDER_BAD_RESPONSE`）。
5. 测试：用 JDK `HttpServer` 桩覆盖流式分片、`[DONE]`/结束事件、usage 缺失时的估算（`ceil(字符数/4)` 且 `usage_estimated=1`）、错误与取消。
6. 文档：`docs/AI-INTEGRATION.md` 增加协议细节与接入指南；`docs/API.md` 增加 `protocol` 取值说明。

**不改动点**：`ChatController`、`chat` 模块、SSE 协议、前端 `sse-parser.ts`、数据库主结构。

### 7.2 新增业务场景

基线已预留 `scene` 枚举 `QA`、`MOCK_INTERVIEW`、`WRITTEN_TEST`（`prompt_template.scene` 的 CHECK 与 `chat_session.scene` 默认 `'QA'`）。V0.1 仅实现 `QA` 的 UI 流程。

| 场景 | 版本规划 | 复用点 | 需新增 |
|---|---|---|---|
| 模拟面试（`MOCK_INTERVIEW`） | V0.2（PRD §6.4 路线图，规划中） | AI 适配器、SSE、会话/消息、提示词模板（内置 `MOCK_INTERVIEWER` 已种子） | `mock_interview`/`interview_round`/`interview_question`/`answer_evaluation` 表（基线 §6.3 `V4__mock_interview.sql`，规划中）；`/interviews/**` 端点；前端路由与视图 |
| 个人面试知识库（RAG，规划中） | V0.3（PRD §6.4 路线图，规划中） | 设置、提示词、供应商 | `knowledge_document`/`knowledge_chunk` 表（基线 §6.3 `V3__knowledge_base.sql`，规划中）；`/knowledge/**`；检索与上下文注入；**知识库不属于 chat scene**，不扩展 `scene` 枚举 |

**架构约束**：新场景只能通过新增模块/表/端点扩展，不得把场景分支写进 `AiStreamService` 的协议层；场景差异收敛在提示词模板与 `chat`/新模块的编排层。`scene` 枚举严格限定为 `QA`/`MOCK_INTERVIEW`/`WRITTEN_TEST`（基线 §6.1 `CHECK`），知识库不是 chat scene，**不得**为其虚构新的 scene 枚举值或复用既有值；如未来确需新增场景枚举，必须先按基线 §14 登记 ADR 并新增迁移。V0.1 **不创建** V3/V4 表，文档中须标注"规划中"。

### 7.3 新增 IPC 通道

1. 在 `packages/shared/src/ipc.ts` 定义通道常量与请求/响应类型（命名 `icp:<domain>:<action>` 或 `icp:event:<name>`）。
2. 在 `electron/main/ipc/<domain>.ts` 注册 `ipcMain.handle`/`ipcMain.on`，校验入参（类型、范围、URL 白名单）。
3. 在 `electron/preload/index.ts` 加入白名单方法/事件订阅，**不得**透传 `ipcRenderer`。
4. 主进程实现能力时遵守 §3.2 边界（窗口/后端/安全/状态）；涉及敏感能力须在 `docs/SECURITY.md` 评估。
5. 补充类型测试与 E2E/单测；同步 `docs/ELECTRON.md` 的 IPC 契约表。

> 设计补充：IPC 通道新增后建议在 `packages/shared` 维护一张"通道 → 处理模块 → 权限级别"的常量化注册表，供 preload 生成白名单，避免通道名散落在多个 switch 中。

### 7.4 新增 REST 端点

1. 在对应模块 `controller` 增加方法，仅做参数校验与调用 service；返回统一 `ApiResponse`。
2. `service` 承载业务规则与事务边界（短事务）；`repository`/Mapper 承载 SQL。
3. 错误用 `BusinessException(ErrorCode, message, details)`；**新错误码必须先登记基线 §7.4 与 `docs/API.md`**，不得随意新增。
4. 端点清单同步 `docs/API.md`（请求/响应示例、鉴权、分页、幂等）。
5. 测试：Controller 层校验、Service 单测、SQLite 集成测试（Flyway 迁移后真实库）。
6. 单写者约束：端点内不得长事务、不得在事务中调用上游 AI。

### 7.5 数据库演进（V3/V4 规划）

- 已应用：`V1__init_schema.sql`、`V2__seed_providers_and_prompts.sql`。
- 规划中（**V0.1 不创建**）：`V3__knowledge_base.sql`（`knowledge_document` / `knowledge_chunk`）、`V4__mock_interview.sql`（`mock_interview` / `interview_round` / `interview_question` / `answer_evaluation`）。
- Flyway 配置固定：`locations=classpath:db/migration`、`baseline-on-migrate=false`、`validate-on-migrate=true`、`clean-disabled=true`、`out-of-order=false`；迁移失败 → `DB_MIGRATION_FAILED` → 应用拒绝启动。
- SQLite 不支持大量 `ALTER`：结构变更使用"建新表 → 复制数据 → 删旧表 → 改名"重建模式，并在迁移注释说明；`PRAGMA foreign_keys=ON` 需在重建期间正确处理（建议迁移内 `PRAGMA foreign_keys=OFF` 后恢复，需在 DATABASE.md 明确）。
- 迁移不可回滚（无 `undo`）：发布前以备份与测试库验证；WAL 文件与 `-shm` 需一并考虑备份/恢复（ADR-014）。
- 版本号只增不改：已发布迁移文件禁止修改（Flyway checksum 校验会失败）。

### 7.6 替换存储层的边界

- **边界位置**：`repository` 接口 + MyBatis Mapper XML。业务层只依赖 repository 接口（方法签名使用 entity/DTO），不感知 JDBC/SQL 方言。
- **可替换范围**：换 PostgreSQL/MySQL 时，需要（1）替换 `sqlite-jdbc` 依赖与连接参数；（2）重写 Mapper XML 中的方言相关部分（自增主键、`strftime` 默认值、`INSERT OR REPLACE` 等）；（3）重写 Flyway 迁移脚本（不兼容 SQLite 语法部分）；（4）调整 Hikari 池大小（不再受单写者限制）；（5）评估 `PRAGMA` 相关初始化。
- **不可渗透**：Controller 不写 SQL；`ai`/`chat` 不直接使用 JDBC；迁移脚本之外的 DDL 不得散落在代码中；JSON 字段以 TEXT 存储并集中在 entity 转换层，避免业务层假设 JSON 函数。
- **保留 SQLite 的理由**：单机单用户、零运维、文件即备份；换库属于明确的架构变更，须登记 ADR 并重评 ADR-009/ADR-014。

### 7.7 其他扩展点

| 扩展点 | 边界 | 说明 |
|---|---|---|
| 主题/外观 | `src/styles/*`、`element-theme.css`、`tailwind.config.ts` | 设置项 `app.theme=system`；不改变业务模块 |
| 快捷键动作 | `main/ipc/shortcut.ts` + 设置键 `ui.shortcut.*` | 新增动作需注册白名单与冲突检测 |
| 托盘行为 | `main/windows/tray.ts` | 保持"产品可见、无幽灵模式" |
| 提示词模板 | `prompt_template` + `prompt` 模块 | 内置模板 `is_builtin=1`；自定义模板后续版本评估 |
| 导出/备份 | 规划中，无 V0.1 实现 | 若增加，必须本地加密且用户显式触发 |

**明确不提供的扩展点（产品红线）**：任何隐藏 AI 痕迹、规避监考/录屏、后台截屏 OCR、进程注入、模拟键鼠、窗口伪装的"扩展"一律拒绝；架构上不留接口、不写开关。

---

## 8. 质量属性设计

### 8.1 性能

| 场景 | 目标/约束 | 机制 |
|---|---|---|
| 冷启动 | 引用 PRD NFR-PERF-01（冷启动到主窗口可交互 ≤10 s，P95）与 NFR-PERF-03（后端就绪 ≤15 s，P95）；硬上限 45 s（基线 §4 健康检查超时） | 并行准备（数据目录/端口/令牌）；独立本地 splash；仅 `/health` 轮询 |
| 流式首字延迟 | 受上游影响；本地不额外阻塞 | `SseEmitter` 直写；适配器不缓冲整包；首包超时 30 s |
| 流式渲染 | 主线程不卡顿 | 前端 50 ms 或 24 字符批量 flush；Markdown 增量渲染节流 80 ms |
| DB 写入 | 单写者不排队过长 | Hikari `maximum-pool-size=1`；短事务；`WAL` + `busy_timeout=5000`；禁止事务内网络调用 |
| 并发请求 | 单用户场景下多个流可并存 | Java 21 虚拟线程承载阻塞式上游调用；每流独立 `CancellationToken` |
| 历史列表 | 分页默认 20、最大 100 | 索引 `idx_chat_session_last(last_message_at DESC, archived)`、`idx_chat_message_session(session_id, seq)` |
| 心跳 | 15 s 注释 `: ping` | 防止代理/中间层空闲断连 |
| 内存 | 明文 Key 不长期驻留 | 凭据缓存 ≤5 min 且支持失效；`ai_call_log` 不存内容 |

### 8.2 可靠性

| 机制 | 设计 |
|---|---|
| 单实例 | `app.requestSingleInstanceLock()`；第二实例聚焦已有窗口后退出，避免双写 SQLite 与端口竞争 |
| 崩溃恢复 | Java 异常退出 → 弹窗 + 最多 3 次自动重启（退避 2 s/5 s/10 s）；仍失败提供"打开日志目录"；启动失败日志必须落盘 |
| 迁移失败 | Flyway `validate-on-migrate=true`；失败 → `DB_MIGRATION_FAILED` → 拒绝启动（不自动重试，避免放大故障） |
| 优雅退出 | 拦截 `before-quit` → `POST /api/v1/admin/shutdown` → 等待 ≤5 s → `taskkill /PID <pid> /T /F`；Java `ShutdownHook` 关闭 Hikari/HttpClient/日志 |
| 数据安全 | SQLite `journal_mode=WAL`、`synchronous=NORMAL`、`foreign_keys=ON`；关键表外键级联（`ON DELETE CASCADE`/`SET NULL`） |
| 流式容错 | 仅"无 delta 且可重试"时重试 ≤2 次；流中断不重试；客户端断开取消上游；错误保留已生成内容 |
| 幂等 | `requestId` 全局唯一，重复请求 `409 COMMON_CONFLICT`；取消/完成状态迁移幂等 |
| 卸载 | `deleteAppDataOnUninstall=false`，默认保留用户数据 |

### 8.3 安全（架构级）

完整威胁模型、密钥生命周期、CSP、日志脱敏与安全验收清单见 `docs/SECURITY.md`；本节只列架构落点。

- **进程隔离即安全边界**：明文 Key 只进入 Java 进程；渲染进程（不可信内容环境）与主进程均不接触。凭据经 CredMan（`CRED_TYPE_GENERIC`，`Persist=LOCAL_MACHINE`，target `InterviewCopilot:ai-provider:<providerCode>`，用户 `interview-copilot`）保存；CredMan 写入失败默认不保存，仅在用户明确确认后降级 DPAPI 并在设置页持续展示"降级存储"（ADR-019）。
- **本地 API 防护**：仅 `127.0.0.1`；32B 随机令牌每次启动轮换，常量时间比较（`MessageDigest.isEqual`）；除 `GET /health` 外全部 `/api/**` 需 `X-ICP-Token`；CORS 仅允许 `http://localhost:5173`（dev）与 `Origin: null`（file:// prod）。
- **Electron 加固**：`contextIsolation:true`、`nodeIntegration:false`、`sandbox:true`、`webviewTag:false`、`webSecurity:true`；preload 白名单；`setWindowOpenHandler` deny；`will-navigate` 拦截；禁用 `remote`。
- **内容安全**：AI 输出必须 `DOMPurify.sanitize` 后再 `v-html`；不渲染远程图片；CSP `script-src 'self'`、`object-src 'none'`、`frame-src 'none'`。
- **隐私**：提示词/回答默认不写日志；日志脱敏 `sk-...`、`Bearer ...`、`x-api-key`；`ai_call_log` 不存内容。
- **授权前置与用户责任（对应 PRD §2.1/§2.7）**：使用实时面试/考试辅助前，用户须获得面试方/考试方的明确授权并自行举证；产品无法验证授权真实性，授权确认责任在用户。产品只通过"常显 AI 辅助标识、可见窗口、不做隐藏能力"降低隐瞒使用的可能性；首次启动问答页展示一次可关闭的授权提示条（仅会话内 UI 状态，不新增持久化设置键），"关于"页与安装包用户说明展示完整授权与红线声明。
- **产品红线**：不实现 `setContentProtection`、不隐藏进程、不改窗口标题伪装、不注入其他进程；工具栏常显产品名与"AI 辅助"标识。

### 8.4 可观测性

| 通道 | 内容 | 保留/说明 |
|---|---|---|
| `logs/main.log` | 启动阶段、端口、令牌生成（仅长度/指纹）、Java PID/退出码、IPC 错误、重启尝试 | electron-log；asar 外目录 |
| `logs/server.log` | 请求摘要、迁移、上游状态、重试/取消、错误码与 `traceId` | 后端滚动日志；不含提示词内容 |
| 响应 `traceId` | 非 SSE 响应体统一携带；日志关联 | `TraceIdFilter` |
| `ai_call_log` | 调用维度：`request_id`、provider/model、状态、HTTP 状态、错误码、tokens、估算标记、延迟 | 不存内容；索引 `idx_ai_call_log_created(created_at)` |
| 前端错误 | `ApiError` → 中文文案 + `traceId` 展示（可复制） | 便于用户反馈定位 |

### 8.5 可测试性

| 接缝 | 手段 | 覆盖 |
|---|---|---|
| AI 适配器 | `AiProtocolAdapter` 接口 + JDK `HttpServer` 桩 | 流式分片/结束事件/超时/重试/取消/usage 缺失 |
| SSE 协议 | 后端集成测试（MockMvc/真实端口）+ 前端 `sse-parser` 单测 | 事件顺序、心跳、异常结束 |
| IPC | 主进程 handler 单测（mock Electron）+ preload 白名单校验 | 通道契约、入参校验 |
| REST | Controller 校验测试 + Service 单测 + SQLite 集成测试 | 错误码、分页、幂等 |
| 迁移 | Flyway 在临时库执行 V1/V2，快照校验表结构 | `validate-on-migrate` 语义 |
| E2E | `@playwright/test` 驱动 Electron | 安装后启动→提问→持久化→退出 |

**测试金字塔**：前端 Vitest 单测 > E2E（少量关键路径）；后端 JUnit 单测 + SQLite 集成测试 + 少量 SSE 端到端；`jacoco-maven-plugin` 出覆盖率报告。Mock 策略：外部供应商一律用 `HttpServer` 桩，不使用真实 Key。

### 8.6 可维护性与可访问性

- 模块化单体 + 明确依赖规则（§3.5）使改动局部化；共享契约集中在 `packages/shared`，契约变更一次完成。
- 版本全部锁定（§6.2），`npm ci` 与 Maven 托管版本保证可复现构建。
- 可访问性：快捷键可在设置查看；关键操作有确认；悬浮窗始终可被用户感知（无"幽灵模式"）；错误提示可读、可复制 `traceId`。

---

## 9. 部署架构

### 9.1 构建产物关系

```mermaid
flowchart LR
  SRC["源码<br/>apps/server + apps/desktop + packages/shared"]
  JAR["server/app.jar<br/>interview-copilot-server-0.1.0.jar"]
  JRE["build/jre<br/>jlink 裁剪运行时"]
  OUT["out/**<br/>electron-vite 产物（main/preload/renderer）"]
  ASAR["app.asar"]
  SETUP["InterviewCopilot-0.1.0-x64-setup.exe<br/>NSIS 安装包（未签名）"]

  SRC -->|"mvn -DskipTests package"| JAR
  SRC -->|"jlink（Temurin 21 jmods）"| JRE
  SRC -->|"electron-vite build"| OUT
  OUT -->|"electron-builder files: out/**，asar:true"| ASAR
  JAR -->|"extraResources: server/app.jar"| SETUP
  JRE -->|"extraResources: runtime/**"| SETUP
  ASAR --> SETUP
```

### 9.2 安装包组成

| 组成 | 来源 | 说明 |
|---|---|---|
| Electron 应用代码 | `out/**` → `app.asar`（`asar:true`） | 主进程/preload/渲染进程；主进程日志目录在 asar 外 |
| 后端 JAR | `apps/server/target/interview-copilot-server-0.1.0.jar` → `server/app.jar` | 由内置 JRE 启动 |
| 内置 JRE | `jlink` 产物 → `runtime/**` | 模块：`java.base,java.logging,java.naming,java.management,java.sql,java.net.http,jdk.crypto.ec,jdk.unsupported,java.security.jgss`；`--strip-debug --no-header-files --no-man-pages --compress=2` |
| 图标等资源 | `resources/{icon.ico,icon.png,tray.png}` | 应用/托盘/快捷方式 |
| NSIS 安装器 | electron-builder 26.18.0 | `appId=com.interviewcopilot.desktop`、`productName=Interview Copilot`、`artifactName=InterviewCopilot-${version}-${arch}-setup.${ext}`、非一键安装、`perMachine=false`、允许改安装目录、桌面+开始菜单快捷方式、`deleteAppDataOnUninstall=false` |

**JRE 验收**：`jlink` 产物必须通过"用内置 `java.exe` 启动 `app.jar` 且 `/health` 返回 200"验证（TASK-012）；若 `jlink` 失败则回退复制完整 JRE 并在文档记录（安装包体积上升，ADR-010）。

### 9.3 安装目录布局

> 设计补充：以下为 electron-builder 默认安装根下的逻辑布局，具体文件夹名以 `docs/DEPLOYMENT.md` 与 `electron-builder.yml` 为准；本文只固定"必须包含 app.asar / server/app.jar / runtime/ 三部分"这一架构事实。

```text
%LOCALAPPDATA%\Programs\Interview Copilot\        # perMachine=false 的用户级安装
├─ Interview Copilot.exe                          # Electron 入口
├─ resources\
│  ├─ app.asar                                    # out/**（main/preload/renderer）
│  ├─ server\app.jar                              # 后端 jar
│  └─ runtime\                                    # jlink 裁剪的 JRE
│     ├─ bin\java.exe
│     └─ ...
├─ locales\  *.dll  ...                           # Electron 运行时文件
└─ Uninstall Interview Copilot.exe                # NSIS 卸载器
```

### 9.4 数据目录布局

```text
%APPDATA%\InterviewCopilot\                       # 生产（开发为 %APPDATA%\InterviewCopilot-dev）
├─ data\
│  └─ interview-copilot.db                        # SQLite 主库（WAL 模式，伴随 -wal/-shm）
├─ logs\
│  ├─ main.log                                    # Electron 主进程日志（electron-log）
│  └─ server.log                                  # Java 服务日志
├─ window-state.json                              # 主窗口/悬浮窗几何（主进程写入，ADR-012）
└─ secrets\                                       # 可选：DPAPI 降级时的加密文件
   └─ <providerCode>.bin
```

- 主进程通过 `app.setPath('userData', …)` 显式指定数据目录；`ICP_DATA_DIR` 注入 Java，`ICP_LOG_DIR` 可选注入。
- 卸载默认保留该目录（`deleteAppDataOnUninstall=false`）；用户可在设置页"打开数据目录"。删除数据目录等价于重置应用。
- 备份提示：WAL 模式下备份需包含 `-wal`/`-shm` 或在应用退出后复制主库文件。

### 9.5 构建与交付流水

| 步骤 | 命令/脚本 | 产物 | 对应任务 |
|---|---|---|---|
| 环境自检 | `npm run check:env`（`scripts/check-env.ps1`） | 环境报告 | TASK-004 |
| 构建后端 | `mvn -f apps/server/pom.xml -DskipTests package` | `apps/server/target/interview-copilot-server-0.1.0.jar` | TASK-005/012 |
| 构建前端/桌面 | `electron-vite build` | `out/**` | TASK-009/012 |
| 构建 JRE | `build-jre.ps1`（jlink） | `build/jre` | TASK-012 |
| 打包 | `build-installer.ps1`（electron-builder） | `dist/InterviewCopilot-0.1.0-x64-setup.exe` | TASK-012 |
| 测试 | `npm run test` / `npm run test:server` / `npm run test:desktop` | 测试报告与覆盖率 | Sprint 2/4 |
| 校验 | `npm run lint` / `npm run verify` | 静态检查与一致性 | TASK-013 |
| 冒烟 | `scripts/smoke.ps1` | 安装→启动→提问→退出链路结果 | TASK-013/014 |

**版本一致性门禁**：打包前 `0.1.0` 必须在三处一致——根 `package.json`、`apps/desktop/package.json`、`apps/server/pom.xml`；`CHANGELOG.md` 遵循 Keep a Changelog。

### 9.6 运行期部署形态

- 无 Windows 服务、无计划任务、无开机自启（V0.1 不做自动更新）；用户双击快捷方式启动，退出即结束。
- 单实例运行；Java 子进程生命周期由主进程托管，退出时 `taskkill /T` 清理整个进程树。
- 端口与令牌每次启动重新生成，不写注册表、不写配置文件。
- 安装包**未签名**（ADR-011）：SmartScreen 提示属预期，`docs/DEPLOYMENT.md` 必须写明；签名与自动更新属后续版本（§10.2 技术债）。

### 9.7 卸载、升级、回滚

- **卸载**：NSIS 卸载器移除程序文件；默认保留 `%APPDATA%\InterviewCopilot`（用户数据、日志、凭据文件）；卸载页说明保留行为。CredMan 中的凭据条目在删除供应商时清理，卸载不强制清理（用户可通过 Windows 凭据管理器手动删除）。
- **升级（V0.1 无自动更新）**：重新运行新版本安装包覆盖安装；数据目录不变，Flyway 自动执行增量迁移（只增不改）；升级前建议退出应用并备份数据库。
- **回滚**：V0.1 不提供自动回滚；若新版本迁移已应用，降级旧版本可能因 schema 校验失败而拒绝启动，因此回滚必须连同数据备份一起恢复（在 DEPLOYMENT 的发布检查单中约束）。

---

## 10. 架构风险与权衡

### 10.1 风险登记

| 编号 | 风险 | 概率/影响 | 缓解 | 残留 |
|---|---|---|---|---|
| R1 | SQLite 单写者导致写等待 | 中/中 | Hikari max=1 + 短事务 + WAL + `busy_timeout=5000`；禁止事务内网络调用；`COMMON_DB_BUSY` 重试提示 | 极端并发下仍可能 503 |
| R2 | Java 启动慢或被安全软件拦截 | 中/高 | 45 s 健康检查预算、独立本地 splash、日志落盘、崩溃重启；文档说明白名单 | 用户机器策略差异无法完全消除 |
| R3 | 端口 18765–18774 全被占用 | 低/中 | 10 次回退 + 启动失败明确提示 | 需用户手工排查 |
| R4 | 安装包未签名触发 SmartScreen | 高/低 | 文档说明预期行为与本机校验方式；后续签名（技术债） | 首次安装体验受损 |
| R5 | AI 供应商协议漂移/字段变更 | 中/中 | 适配器隔离 + `AI_PROVIDER_BAD_RESPONSE` 归一化 + 桩测试 | 需随供应商更新适配器 |
| R6 | CredMan 不可用 | 低/中 | 启动检测 → 默认不保存并提示；用户明确确认后才降级 DPAPI（ADR-019），设置页持续展示"降级存储" | DPAPI 文件安全依赖用户账户 |
| R7 | Electron + JRE 体积与内存占用 | 高/低 | jlink 裁剪（约 60 MB vs 180 MB）；`asar` 打包 | 体积仍显著大于原生应用 |
| R8 | 企业代理/中间层断开 SSE | 中/高 | 15 s 心跳、首包/空闲超时、`X-Accel-Buffering: no`、错误保留内容 | 强制代理环境下可能不可用 |
| R9 | 日志泄露隐私 | 低/高 | `privacy.logPromptContent=false`、脱敏规则、`ai_call_log` 不存内容、日志分级 | 需测试持续校验脱敏 |
| R10 | 无自动更新导致版本碎片 | 高/中 | 手动覆盖安装 + 版本号三处一致；后续引入更新机制需重新评审安全 | V0.1 内难以避免 |

### 10.2 技术债

| 技术债 | 现状 | 偿还触发条件 | 影响面 |
|---|---|---|---|
| TypeScript 7 | 锁 5.9.3（ADR-002），typescript-eslint 8.74 要求 `<6.1.0` | typescript-eslint 9 + vue-tsc 适配后整体升级 | 前端构建、lint、类型检查 |
| Tailwind 4 | 锁 3.4.19（ADR-003），与 Element Plus 的 preflight/层叠冲突风险 | Element Plus 官方兼容 v4 或完成隔离方案验证 | 样式构建与主题 |
| MyBatis 4 | 锁 3.0.5（ADR-005），4.x 面向 Spring Boot 4 | Spring Boot 4 升级时 | 数据访问层、Mapper 配置 |
| 代码签名 | V0.1 不签名（ADR-011） | 获得证书或进入正式分发 | 安装体验、SmartScreen |
| 自动更新 | V0.1 无 | 发布流程稳定后，需先设计签名与更新源校验 | 主进程启动、DEPLOYMENT |
| Tokenizer 精度 | 用量按 `ceil(字符数/4)` 估算并标记 `usage_estimated=1` | 需要精确计费/配额时引入轻量 tokenizer | 用量统计、上下文预算 |
| Windows 专项依赖 | 凭据/打包/退出依赖 CredMan、NSIS、`taskkill`、`%APPDATA%`；兼容目标 Win10 21H2+/Win11 x64（见 §1.4） | 产品扩展 macOS/Linux 时 | 凭据、打包、退出逻辑 |
| 模拟面试 | V0.1 不做（ADR-015） | V0.2 排期（PRD §6.4 路线图） | 表结构 V4、端点、前端 |
| 知识库 RAG | V0.1 不做（ADR-015） | V0.3 排期（PRD §6.4 路线图） | 表结构 V3、检索与会话注入 |

### 10.3 关键权衡记录

| 权衡 | 选择 | 代价 | 备选 |
|---|---|---|---|
| 单进程单体 vs 多进程 | 模块化单体（一个 Java 进程） | 模块纪律靠规则与检查保障 | 微服务（§1.3.1 否决） |
| SQLite vs 嵌入式 KV/文件 | SQLite + Flyway + MyBatis | 写并发受限、迁移需重建表 | H2/JSON 文件（事务与查询能力不足） |
| SSE vs WebSocket | SSE（POST + fetch 流） | 单向、需自行解析 | WebSocket（复杂、无必要） |
| Electron vs Tauri | Electron | 体积/内存更高 | Tauri（工具链与 WebView 依赖风险） |
| 内置 JRE vs 依赖系统 JDK | jlink 裁剪内置 | 包体增大、需模块验证 | 要求用户装 JDK（不可接受） |
| 后端设置 vs 主进程设置 | 分域（ADR-012） | 两套配置读写路径 | 全部后端（窗口状态需服务就绪，启动期不可用） |

### 10.4 架构适应度检查（设计补充）

建议把架构规则做成可自动执行的检查，防止随迭代腐化：

| 检查 | 方式 | 频率 |
|---|---|---|
| 依赖方向（D1/D3/D4/D5/D6） | 包依赖扫描/禁止 import 规则 | 每次构建 |
| 错误码枚举稳定性 | 与基线 §7.4 清单比对快照 | PR 评审 + CI |
| 版本矩阵一致性 | 比对 `package.json`/`pom.xml` 与本文 §6.2 | 发布前 |
| 产品红线 | 全仓检索 `setContentProtection`、`desktopCapturer`、`robotjs` 等禁用 API | CI + 评审 |
| 端口/令牌/环境变量 | 检索字面量 `18765`、`ICP_`、`X-ICP-Token` 一致性 | CI |
| 禁止事务内网络调用 | 代码评审 + 静态规则 | 评审 |
| SSE 事件名 | shared 常量唯一来源，禁止字符串散落 | 单测 |

### 10.5 风险接受

- R4（未签名）与 R10（无自动更新）为 V0.1 **明确接受**的发布工程风险，须在 `docs/DEPLOYMENT.md` 与用户说明中披露。
- R7（体积）接受，以 jlink 裁剪缓解。
- 其余风险在 Sprint 4 验收前复核；新增高风险须登记 ADR 并同步基线。

---

## 11. 架构一致性检查表（与基线 §15 对齐）

说明：本表用于评审时逐项核验。评审状态栏中的"待评审"表示本文档自检对齐、但尚未经过独立审查确认；不得视为已完成验收。

| # | 检查项（基线 §15） | 基线条款 | 本文档落点 | 关联文档 | 状态 |
|---|---|---|---|---|---|
| 1 | 端口 18765（+10 回退）、`/api/v1`、`X-ICP-Token`、`ICP_*` 环境变量一致 | §4 | §1.2、§2.2、§2.4、§4.1 | ELECTRON、DEVELOPMENT、API | 已对齐，待评审 |
| 2 | DB 文件名、表名/列名、迁移文件名、WAL/连接池参数一致 | §6 | §5.2、§5.5、§7.5、§8.1 | DATABASE、ER-DIAGRAM、API | 已对齐，待评审 |
| 3 | 错误码枚举一致且无新增未登记项 | §7.4 | §3.4、§4.5、§8.4 | API、AI-INTEGRATION、PRD、TEST-PLAN | 已对齐，待评审 |
| 4 | SSE 事件名与字段一致（start/delta/reasoning/usage/done/error） | §7.3 | §4.2 | API、AI-INTEGRATION、ELECTRON、TEST-PLAN | 已对齐，待评审 |
| 5 | IPC 通道名与 preload API 一致 | §5 | §3.6、§7.3 | ELECTRON、SECURITY、DEVELOPMENT | 已对齐，待评审 |
| 6 | 窗口名、路由、快捷键默认值、设置键名一致 | §5/§6.2 | §3.2、§3.3、§3.7、§4.1 | ELECTRON、DEVELOPMENT、PRD | 已对齐，待评审 |
| 7 | 供应商 code/base_url/protocol 一致 | §6.2/§8 | §1.3.2、§7.1 | AI-INTEGRATION、PRD、API | 已对齐，待评审 |
| 8 | 版本矩阵（TS 5.9.3、Tailwind 3.4.19、Flyway 11.7.2、MyBatis 3.0.5、Boot 3.5.16）一致 | §2 | §6.2 | DEVELOPMENT、DEPLOYMENT、TEST-PLAN | 已对齐，待评审 |
| 9 | TASK ID/依赖/Sprint 划分一致；Sprint 0 = TASK-001..014 | §12 | §9.5（仅引用构建相关任务） | TASK-PLAN、TEST-PLAN、DEVELOPMENT | 待 TASK-PLAN 对齐 |
| 10 | 产品红线在 PRD/SECURITY/ELECTRON/ARCHITECTURE 明确且无违规功能 | §0、§9 第 8 条 | §1.3.2、§3.2、§7.7、§8.3 | PRD、SECURITY、ELECTRON | 已对齐，待评审 |
| 11 | 路径（`%APPDATA%\InterviewCopilot`、`data/interview-copilot.db`）与打包产物名一致 | §4/§11 | §2.2、§9.2、§9.4 | DEPLOYMENT、ELECTRON | 已对齐，待评审 |
| 12 | 每篇文档含功能/边界/异常/验收；TASK-PLAN 字段齐全 | §13 | 全文结构 + 文末验收自检清单 | 全部文档 | 本文档结构自检满足，待评审；他篇并行中 |

**评审结论填写的边界**：本文件为架构设计文档，不能代替 TEST-PLAN 的测试结论、DEPLOYMENT 的安装验证、TASK-PLAN 的完成状态。凡涉及"是否已实现/已测试/已打包"的判断，均以对应文档与实测记录为准，本文档不虚构完成状态。

---

## 验收自检清单

- [ ] 文档头包含文档编号、版本 `v0.1.0`、日期 `2026-11-30`、状态"待评审确认"、唯一事实来源 `docs/_design-baseline.md` 与关联文档表。
- [ ] §1 覆盖架构目标（本地优先、模块化单体、进程隔离、单一事实源、可测试、可扩展）与原则，并明确论证不采用微服务、云端业务服务器、微前端。
- [ ] §2 含 mermaid 系统上下文图与容器图，标明 Electron 主进程、preload、渲染进程、Java 服务、SQLite、Windows Credential Manager、外部 AI 供应商（HTTPS）、NSIS 安装包。
- [ ] §3 覆盖前端三端（主进程/preload/渲染进程）与后端 `common/security/provider/ai/chat/settings/prompt/health/admin` 的职责、对外接口、禁止依赖，并给出 `controller→service→repository` 与禁止反向依赖规则。
- [ ] §4 含五张 mermaid `sequenceDiagram`：冷启动（端口/令牌/Java spawn/健康检查）、SSE 问答（含持久化与取消）、退出、Java 崩溃恢复、Key 保存。
- [ ] §5 含消息状态机 `PENDING→STREAMING→COMPLETED/FAILED/CANCELLED`、迁移表、数据所有权矩阵、Pinia 与后端职责划分。
- [ ] §6 含 ADR-001..019 摘要表与前端/后端/测试/构建版本矩阵，且版本号与基线逐字一致。
- [ ] §7 覆盖新增 AI 供应商、新增业务场景（模拟面试/知识库，标注规划中）、新增 IPC、新增 REST、数据库演进 V3/V4（规划中）、替换存储层边界。
- [ ] §8 覆盖性能（SQLite 单写者、Hikari max=1、虚拟线程、SSE 节流）、可靠性（单实例锁、崩溃恢复、Flyway 失败拒绝启动）、安全（引用 `docs/SECURITY.md`）、可观测性（`traceId`、日志分层、`ai_call_log`）。
- [ ] §8.3 含授权前置/用户责任声明，与 PRD §2.1/§2.7 对应，且不新增持久化设置键。
- [ ] §9 含安装包组成（electron app + jre + jar）、安装目录布局、数据目录布局、构建流水线与卸载/升级约定。
- [ ] §10 含风险登记、技术债（TS 7、Tailwind 4、MyBatis 4、签名、自动更新）与权衡记录。
- [ ] §11 一致性检查表覆盖基线 §15 全部 12 项，且未把"待评审/未实现"表述为已完成。
- [ ] 所有具体标识（端口 18765、`/api/v1`、`X-ICP-Token`、`ICP_*`、版本矩阵、包结构、数据目录、模块名）与基线逐字一致。
- [ ] 未写入产品红线功能（`setContentProtection`、截屏 OCR、进程注入、键鼠模拟、隐藏痕迹等）。
- [ ] 未覆盖的细节均以 `> 设计补充：` 标注，且不与基线冲突；未创建/修改 `docs/ARCHITECTURE.md` 以外的任何文件。
